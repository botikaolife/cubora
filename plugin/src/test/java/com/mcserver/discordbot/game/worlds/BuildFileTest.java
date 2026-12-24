package com.mcserver.discordbot.game.worlds;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;

class BuildFileTest {

    private static Map<String, Object> tag(Object... pairs) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) out.put((String) pairs[i], pairs[i + 1]);
        return out;
    }

    private static int type(Object o) {
        if (o instanceof Short) return 2;
        if (o instanceof Integer) return 3;
        if (o instanceof byte[]) return 7;
        if (o instanceof String) return 8;
        if (o instanceof Collection<?>) return 9;
        return o instanceof int[] ? 11 : 10;
    }

    private static void write(DataOutputStream out, Object o) throws IOException {
        if (o instanceof Short s) out.writeShort(s);
        else if (o instanceof Integer i) out.writeInt(i);
        else if (o instanceof String s) out.writeUTF(s);
        else if (o instanceof byte[] b) {
            out.writeInt(b.length);
            out.write(b);
        } else if (o instanceof int[] all) {
            out.writeInt(all.length);
            for (int i : all) out.writeInt(i);
        } else if (o instanceof List<?> l) {
            out.writeByte(l.isEmpty() ? 0 : type(l.get(0)));
            out.writeInt(l.size());
            for (Object one : l) write(out, one);
        } else {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) {
                out.writeByte(type(e.getValue()));
                out.writeUTF((String) e.getKey());
                write(out, e.getValue());
            }
            out.writeByte(0);
        }
    }

    private static BuildFile read(Map<String, Object> root) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeByte(10);
            out.writeUTF("");
            write(out, root);
        }
        return BuildFile.read(new ByteArrayInputStream(bytes.toByteArray()));
    }

    @Test
    void readsBothVersionsOfWorldEditsFormat() throws IOException {
        Map<String, Object> palette = tag("minecraft:air", 0, "minecraft:stone", 200);
        byte[] data = {0, (byte) 0xC8, 1}; // 200 takes two bytes
        BuildFile two = read(tag("Version", 2, "Width", (short) 2, "Height", (short) 1, "Length", (short) 1, "Palette", palette, "BlockData", data,
                "Metadata", tag("WEOffsetX", -1, "WEOffsetY", 0, "WEOffsetZ", 0)));
        BuildFile three = read(tag("Schematic", tag("Version", 3, "Width", (short) 2, "Height", (short) 1, "Length", (short) 1, "Offset", new int[] {-1, 0, 0},
                "Blocks", tag("Palette", palette, "Data", data))));
        for (BuildFile b : List.of(two, three)) {
            assertEquals("minecraft:air", b.palette.get(b.at(0, 0, 0)));
            assertEquals("minecraft:stone", b.palette.get(b.at(1, 0, 0)));
            assertArrayEquals(new int[] {1, 0, 0}, b.stood);
        }
    }

    @Test
    void readsStructureFiles() throws IOException {
        BuildFile b = read(tag("size", List.of(1, 2, 1), "palette", List.of(tag("Name", "minecraft:oak_log", "Properties", tag("axis", "x"))),
                "blocks", List.of(tag("pos", List.of(0, 1, 0), "state", 0))));
        assertEquals(-1, b.at(0, 0, 0));
        assertEquals("minecraft:oak_log[axis=x]", b.palette.get(b.at(0, 1, 0)));
    }

    @Test
    void refusesWhatItCanNotUse() {
        assertThrows(BuildFile.Unreadable.class, () -> BuildFile.read(new ByteArrayInputStream("hello".getBytes())));
        assertTrue(assertThrows(BuildFile.Unreadable.class, () -> read(tag("Materials", "Alpha", "Width", (short) 1))).getMessage().contains(".schem"));
        assertTrue(assertThrows(BuildFile.Unreadable.class, () -> read(tag("Width", (short) 1000, "Height", (short) 1000, "Length", (short) 1000,
                "Palette", tag(), "BlockData", new byte[0]))).getMessage().contains("too big"));
        assertThrows(BuildFile.Unreadable.class, () -> read(tag("Width", (short) 5, "Height", (short) 1, "Length", (short) 1, "Palette", tag("a", 0), "BlockData", new byte[2])));
    }
}
