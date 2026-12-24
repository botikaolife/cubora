package com.mcserver.discordbot.game.worlds;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipException;

/**
 * A building that somebody made elsewhere: WorldEdit's {@code .schem} (versions 1 to 3) or a {@code .nbt} from
 * Minecraft's structure blocks. Only blocks are read; what is written on signs or lies in chests is not. The file may
 * come from a stranger, so every size in it is checked before anything is made that big. Pure.
 */
public final class BuildFile {

    /** Told to the person who chose the file. */
    public static final class Unreadable extends IOException {
        private static final long serialVersionUID = 1L;

        Unreadable(String message) {
            super(message);
        }
    }

    static final int MAX_SIDE = 1024;
    static final int MAX_BLOCKS = 40_000_000;
    private static final int MAX_BYTES = 200_000_000;
    private static final int MAX_DEPTH = 64;
    private static final int MAX_TAGS = 60_000_000;
    private static final int END = 0, BYTE = 1, SHORT = 2, INT = 3, LONG = 4, FLOAT = 5, DOUBLE = 6, BYTES = 7, STRING = 8, LIST = 9, COMPOUND = 10, INTS = 11, LONGS = 12;

    public final int width;
    public final int height;
    public final int length;
    /** Names as in {@code /setblock}, without {@code minecraft:} where it was missing. */
    public final List<String> palette;
    /** Where the person stood who saved it, measured from the lowest corner, or null. */
    public final int[] stood;
    /** Index into the palette, or -1 for a place the building says nothing about. */
    private final int[] blocks;

    private BuildFile(int width, int height, int length, List<String> palette, int[] blocks, int[] stood) {
        this.width = width;
        this.height = height;
        this.length = length;
        this.palette = palette;
        this.blocks = blocks;
        this.stood = stood;
    }

    /** The place in the palette of a block, or -1. */
    public int at(int x, int y, int z) {
        return blocks[(y * length + z) * width + x];
    }

    // ---- reading

    public static BuildFile read(InputStream file) throws IOException {
        Map<String, Object> root;
        try (DataInputStream in = new DataInputStream(new Limited(new BufferedInputStream(new GZIPInputStream(file), 1 << 16)))) {
            if (in.readUnsignedByte() != COMPOUND) throw new Unreadable("This is not a building Cubora can read. Use a .schem or .nbt file.");
            in.readUTF();
            root = new Reader(in).compound(0);
        } catch (ZipException | EOFException e) {
            throw new Unreadable("This file is damaged, or it is not a .schem or .nbt file.");
        }
        try {
            if (root.get("Schematic") instanceof Map<?, ?> inner) return schem(map(inner));
            if (root.containsKey("Palette") || root.containsKey("BlockData")) return schem(root);
            if (root.containsKey("Materials")) throw new Unreadable("This is an old .schematic file from before Minecraft 1.13. Load it with WorldEdit and save it as .schem first.");
            if (root.containsKey("size") && root.containsKey("blocks")) return structure(root);
        } catch (ClassCastException | NullPointerException | IndexOutOfBoundsException e) {
            throw new Unreadable("This file is damaged, or it is not a .schem or .nbt file.");
        }
        throw new Unreadable("This is not a building Cubora can read. Use a .schem or .nbt file.");
    }

    private static int volume(int w, int h, int l) throws Unreadable {
        if (w < 1 || h < 1 || l < 1) throw new Unreadable("This building is empty.");
        if (w > MAX_SIDE || l > MAX_SIDE || h > MAX_SIDE || (long) w * h * l > MAX_BLOCKS) throw new Unreadable("This building is too big: " + w + " x " + h + " x " + l + " blocks.");
        return w * h * l;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return (Map<String, Object>) o;
    }

    private static int number(Object o) {
        return ((Number) o).intValue();
    }

    private static BuildFile schem(Map<String, Object> s) throws IOException {
        // Sizes are written as signed shorts but meant without a sign.
        int w = number(s.get("Width")) & 0xFFFF;
        int h = number(s.get("Height")) & 0xFFFF;
        int l = number(s.get("Length")) & 0xFFFF;
        int[] blocks = new int[volume(w, h, l)];
        boolean three = s.get("Blocks") instanceof Map<?, ?>;
        Map<String, Object> from = three ? map(s.get("Blocks")) : s;
        Map<Integer, String> names = new TreeMap<>();
        map(from.get("Palette")).forEach((name, id) -> names.put(number(id), name));
        Map<Integer, Integer> places = new HashMap<>();
        List<String> palette = new ArrayList<>();
        names.forEach((id, name) -> {
            places.put(id, palette.size());
            palette.add(name);
        });
        byte[] data = (byte[]) from.get(three ? "Data" : "BlockData");
        int at = 0;
        for (int i = 0; i < blocks.length; i++) {
            int value = 0;
            for (int shift = 0; ; shift += 7) {
                byte b = data[at++];
                value |= (b & 0x7F) << shift;
                if (b >= 0) break;
                if (shift > 21) throw new Unreadable("This file is damaged, or it is not a .schem or .nbt file.");
            }
            blocks[i] = places.getOrDefault(value, -1);
        }
        int[] stood = null;
        if (three && s.get("Offset") instanceof int[] o && o.length == 3) stood = new int[] {-o[0], -o[1], -o[2]};
        else if (s.get("Metadata") instanceof Map<?, ?> meta && meta.get("WEOffsetX") instanceof Number x && meta.get("WEOffsetY") instanceof Number y && meta.get("WEOffsetZ") instanceof Number z) {
            stood = new int[] {-x.intValue(), -y.intValue(), -z.intValue()};
        }
        if (stood != null && (stood[0] < 0 || stood[0] >= w || stood[1] < 0 || stood[1] > h || stood[2] < 0 || stood[2] >= l)) stood = null;
        return new BuildFile(w, h, l, palette, blocks, stood);
    }

    private static BuildFile structure(Map<String, Object> s) throws IOException {
        List<?> size = (List<?>) s.get("size");
        int w = number(size.get(0));
        int h = number(size.get(1));
        int l = number(size.get(2));
        int[] blocks = new int[volume(w, h, l)];
        Arrays.fill(blocks, -1);
        List<?> states = (List<?>) (s.containsKey("palette") ? s.get("palette") : ((List<?>) s.get("palettes")).get(0));
        List<String> palette = new ArrayList<>();
        for (Object state : states) {
            Map<String, Object> one = map(state);
            StringBuilder name = new StringBuilder((String) one.get("Name"));
            if (one.get("Properties") instanceof Map<?, ?> p && !p.isEmpty()) {
                List<String> parts = new ArrayList<>();
                p.forEach((k, v) -> parts.add(k + "=" + v));
                name.append('[').append(String.join(",", parts)).append(']');
            }
            palette.add(name.toString());
        }
        for (Object b : (List<?>) s.get("blocks")) {
            Map<String, Object> one = map(b);
            List<?> pos = (List<?>) one.get("pos");
            int x = number(pos.get(0));
            int y = number(pos.get(1));
            int z = number(pos.get(2));
            int state = number(one.get("state"));
            if (x < 0 || y < 0 || z < 0 || x >= w || y >= h || z >= l || state < 0 || state >= palette.size()) continue;
            if (!palette.get(state).endsWith("structure_void")) blocks[(y * l + z) * w + x] = state;
        }
        return new BuildFile(w, h, l, palette, blocks, null);
    }

    /** Stops a small file that unpacks to something huge. */
    private static final class Limited extends InputStream {
        private final InputStream in;
        private long left = MAX_BYTES;

        Limited(InputStream in) {
            this.in = in;
        }

        private void count(int n) throws Unreadable {
            left -= Math.max(0, n);
            if (left < 0) throw new Unreadable("This building is too big.");
        }

        @Override
        public int read() throws IOException {
            count(1);
            return in.read();
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int n = in.read(b, off, len);
            count(n);
            return n;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }

    /** Minecraft's file format, as maps, lists, arrays and numbers. */
    private static final class Reader {
        private final DataInputStream in;
        private int tags;

        Reader(DataInputStream in) {
            this.in = in;
        }

        Map<String, Object> compound(int depth) throws IOException {
            Map<String, Object> out = new HashMap<>();
            for (int type = in.readUnsignedByte(); type != END; type = in.readUnsignedByte()) {
                String name = in.readUTF();
                out.put(name, value(type, depth + 1));
            }
            return out;
        }

        private int size(int each) throws IOException {
            int n = in.readInt();
            if (n < 0 || (long) n * each > MAX_BYTES) throw new Unreadable("This building is too big.");
            return n;
        }

        private Object value(int type, int depth) throws IOException {
            if (depth > MAX_DEPTH || ++tags > MAX_TAGS) throw new Unreadable("This building is too big.");
            switch (type) {
                case BYTE: return in.readByte();
                case SHORT: return in.readShort();
                case INT: return in.readInt();
                case LONG: return in.readLong();
                case FLOAT: return in.readFloat();
                case DOUBLE: return in.readDouble();
                case STRING: return in.readUTF();
                case COMPOUND: return compound(depth);
                case BYTES: {
                    byte[] out = in.readNBytes(size(1));
                    return out;
                }
                case INTS: {
                    int[] out = new int[size(4)];
                    for (int i = 0; i < out.length; i++) out[i] = in.readInt();
                    return out;
                }
                case LONGS: {
                    in.skipNBytes(size(8) * 8L); // nothing we need is kept in these
                    return new long[0];
                }
                case LIST: {
                    int of = in.readUnsignedByte();
                    int n = in.readInt();
                    if (n > MAX_TAGS) throw new Unreadable("This building is too big.");
                    List<Object> out = new ArrayList<>();
                    if (of == END) return out;
                    for (int i = 0; i < n; i++) out.add(value(of, depth + 1));
                    return out;
                }
                default: throw new Unreadable("This file is damaged, or it is not a .schem or .nbt file.");
            }
        }
    }
}
