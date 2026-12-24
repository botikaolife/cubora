package com.mcserver.discordbot.community;

import java.awt.Graphics2D;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.Map;

/**
 * A blocky 5x7 font drawn with rectangles. Server computers often have no fonts installed, and Java cannot draw text
 * there, so the welcome picture brings its own letters. Accented Latin letters get their accent above the base letter;
 * anything else it does not know is left out.
 */
final class PixelFont {

    private static final Map<Character, String[]> GLYPHS = new HashMap<>();

    private PixelFont() { }

    private static void glyph(char c, String rows) {
        GLYPHS.put(c, rows.split("/"));
    }

    static {
        glyph('A', ".###./#...#/#...#/#####/#...#/#...#/#...#");
        glyph('B', "####./#...#/#...#/####./#...#/#...#/####.");
        glyph('C', ".###./#...#/#..../#..../#..../#...#/.###.");
        glyph('D', "####./#...#/#...#/#...#/#...#/#...#/####.");
        glyph('E', "#####/#..../#..../####./#..../#..../#####");
        glyph('F', "#####/#..../#..../####./#..../#..../#....");
        glyph('G', ".###./#...#/#..../#.###/#...#/#...#/.###.");
        glyph('H', "#...#/#...#/#...#/#####/#...#/#...#/#...#");
        glyph('I', ".###./..#../..#../..#../..#../..#../.###.");
        glyph('J', "..###/...#./...#./...#./...#./#..#./.##..");
        glyph('K', "#...#/#..#./#.#../##.../#.#../#..#./#...#");
        glyph('L', "#..../#..../#..../#..../#..../#..../#####");
        glyph('M', "#...#/##.##/#.#.#/#.#.#/#...#/#...#/#...#");
        glyph('N', "#...#/##..#/#.#.#/#..##/#...#/#...#/#...#");
        glyph('O', ".###./#...#/#...#/#...#/#...#/#...#/.###.");
        glyph('P', "####./#...#/#...#/####./#..../#..../#....");
        glyph('Q', ".###./#...#/#...#/#...#/#.#.#/#..#./.##.#");
        glyph('R', "####./#...#/#...#/####./#.#../#..#./#...#");
        glyph('S', ".####/#..../#..../.###./....#/....#/####.");
        glyph('T', "#####/..#../..#../..#../..#../..#../..#..");
        glyph('U', "#...#/#...#/#...#/#...#/#...#/#...#/.###.");
        glyph('V', "#...#/#...#/#...#/#...#/#...#/.#.#./..#..");
        glyph('W', "#...#/#...#/#...#/#.#.#/#.#.#/##.##/#...#");
        glyph('X', "#...#/#...#/.#.#./..#../.#.#./#...#/#...#");
        glyph('Y', "#...#/#...#/.#.#./..#../..#../..#../..#..");
        glyph('Z', "#####/....#/...#./..#../.#.../#..../#####");
        glyph('0', ".###./#...#/#..##/#.#.#/##..#/#...#/.###.");
        glyph('1', "..#../.##../..#../..#../..#../..#../.###.");
        glyph('2', ".###./#...#/....#/...#./..#../.#.../#####");
        glyph('3', "####./....#/....#/.###./....#/....#/####.");
        glyph('4', "...#./..##./.#.#./#..#./#####/...#./...#.");
        glyph('5', "#####/#..../####./....#/....#/#...#/.###.");
        glyph('6', ".###./#..../#..../####./#...#/#...#/.###.");
        glyph('7', "#####/....#/...#./..#../.#.../.#.../.#...");
        glyph('8', ".###./#...#/#...#/.###./#...#/#...#/.###.");
        glyph('9', ".###./#...#/#...#/.####/....#/....#/.###.");
        glyph(' ', "...../...../...../...../...../...../.....");
        glyph('_', "...../...../...../...../...../...../#####");
        glyph('-', "...../...../...../.###./...../...../.....");
        glyph('.', "...../...../...../...../...../.##../.##..");
        glyph(',', "...../...../...../...../.##../..#../.#...");
        glyph('!', "..#../..#../..#../..#../..#../...../..#..");
        glyph('?', ".###./#...#/....#/...#./..#../...../..#..");
        glyph('#', ".#.#./.#.#./#####/.#.#./#####/.#.#./.#.#.");
        glyph('\'', "..#../..#../...../...../...../...../.....");
    }

    /** The text as this font can show it: capitals, with unknown characters left out. */
    static String drawable(String text) {
        StringBuilder out = new StringBuilder();
        text.toUpperCase(java.util.Locale.ROOT).codePoints().forEach(c -> {
            if (c < 0x10000 && GLYPHS.containsKey(base((char) c))) out.append((char) c);
        });
        return out.toString().replaceAll(" +", " ").strip();
    }

    private static char base(char c) {
        if (GLYPHS.containsKey(c)) return c;
        return Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD).charAt(0);
    }

    /** Width in pixels of a drawable text at this pixel size. */
    static int width(String text, int size) {
        return text.isEmpty() ? 0 : text.length() * 6 * size - size;
    }

    /** Draws in the current colour. {@code y} is the top of the capitals; accents reach two pixels higher. */
    static void draw(Graphics2D g, String text, int x, int y, int size) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            int left = x + i * 6 * size;
            String[] rows = GLYPHS.get(base(c));
            for (int row = 0; row < rows.length; row++) {
                for (int col = 0; col < 5; col++) {
                    if (rows[row].charAt(col) == '#') g.fillRect(left + col * size, y + row * size, size, size);
                }
            }
            accent(g, Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD), left, y - 2 * size, size);
        }
    }

    private static void accent(Graphics2D g, String parts, int x, int y, int size) {
        for (int i = 1; i < parts.length(); i++) {
            switch (parts.charAt(i)) {
                case '\u0301' -> dots(g, x, y, size, 3, 0, 2, 1);
                case '\u0300' -> dots(g, x, y, size, 1, 0, 2, 1);
                case '\u0308' -> dots(g, x, y, size, 1, 1, 3, 1);
                case '\u030b' -> dots(g, x, y, size, 2, 0, 1, 1, 4, 0, 3, 1);
                default -> dots(g, x, y, size, 1, 1, 2, 0, 3, 1);
            }
        }
    }

    /** Pairs of column and row. */
    private static void dots(Graphics2D g, int x, int y, int size, int... at) {
        for (int i = 0; i < at.length; i += 2) g.fillRect(x + at[i] * size, y + at[i + 1] * size, size, size);
    }
}
