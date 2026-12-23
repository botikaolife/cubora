package com.mcserver.discordbot.game.arena;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.BitSet;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** Which blocks of an arena are its breakable floor, all of one material, so the floor can always be put back. Pure. */
public final class Floor {

    public final String material;
    private final Region region;
    private final BitSet blocks;

    public Floor(String material, Region region, BitSet blocks) {
        this.material = material;
        this.region = region;
        this.blocks = blocks;
    }

    public boolean has(int x, int y, int z) {
        return region.hasBlock(x, y, z) && blocks.get(region.index(x, y, z));
    }

    public int size() {
        return blocks.cardinality();
    }

    /** Text for the database: the material, then the packed blocks. */
    public String write() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (DeflaterOutputStream zip = new DeflaterOutputStream(out)) {
            zip.write(blocks.toByteArray());
        } catch (IOException e) {
            throw new IllegalStateException(e); // memory streams do not fail
        }
        return material + ":" + Base64.getEncoder().encodeToString(out.toByteArray());
    }

    /** Null when the text is damaged. The region must be the one it was written for. */
    public static Floor read(String text, Region region) {
        int colon = text == null ? -1 : text.indexOf(':');
        if (colon < 1 || region == null) return null;
        try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(text.substring(colon + 1))))) {
            return new Floor(text.substring(0, colon), region, BitSet.valueOf(in.readAllBytes()));
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }
}
