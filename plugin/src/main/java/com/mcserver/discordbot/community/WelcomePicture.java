package com.mcserver.discordbot.community;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Draws the welcome picture: a blocky landscape, the member's avatar, a title, their name and a last line. An owner's
 * own {@code welcome/background.png} in the plugin folder is used by the style {@code own}. Pure drawing, any thread.
 */
public final class WelcomePicture {

    public static final int WIDTH = 960;
    public static final int HEIGHT = 360;
    public static final String OWN = "own";

    private record Style(Color skyTop, Color skyBottom, Color grass, Color dirt, Color accent, Color light) { }

    public static final List<String> STYLES = List.of("grass", "night", "nether", "end", OWN);

    private static Style style(String name) {
        return switch (name) {
            case "night" -> new Style(rgb(0x0b1026), rgb(0x243b6b), rgb(0x3f7d3a), rgb(0x5a4030), rgb(0x8fd3ff), rgb(0xfff4c2));
            case "nether" -> new Style(rgb(0x2b0505), rgb(0x8a1f0e), rgb(0x8b2f2f), rgb(0x4a1414), rgb(0xffb347), rgb(0xffd27f));
            case "end" -> new Style(rgb(0x07040f), rgb(0x2a1740), rgb(0xdfe3a3), rgb(0xb9bd7e), rgb(0xd59bff), rgb(0xffffff));
            default -> new Style(rgb(0x4f9be8), rgb(0xbfe3ff), rgb(0x5da83a), rgb(0x7a5236), rgb(0xffe25a), rgb(0xffffff));
        };
    }

    private static Color rgb(int value) {
        return new Color(value);
    }

    private WelcomePicture() { }

    /**
     * @param avatar     may be null
     * @param background the owner's picture file, used by the style {@code own} when it can be read
     * @return a PNG
     */
    public static byte[] png(String styleName, String title, String name, String footer, BufferedImage avatar, File background)
            throws IOException {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            String wanted = styleName.toLowerCase(Locale.ROOT);
            Style style = style(wanted);
            BufferedImage own = OWN.equals(wanted) && background != null && background.isFile()
                    && background.length() < 8_000_000 ? ImageIO.read(background) : null;
            if (own != null) cover(g, own);
            else landscape(g, style);

            // A dark panel keeps the words readable on any background.
            g.setColor(new Color(0, 0, 0, 120));
            g.fillRect(32, 48, WIDTH - 64, 240);
            face(g, avatar, style);
            int x = 288;
            int room = WIDTH - 32 - x - 24;
            line(g, title, x, 90, 9, room, style.accent());
            line(g, name, x, 182, 6, room, style.light());
            line(g, footer, x, 242, 3, room, new Color(0xcfd6dd));
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    /** One line, made smaller until it fits, then cut. */
    private static void line(Graphics2D g, String text, int x, int y, int size, int room, Color colour) {
        String shown = PixelFont.drawable(text);
        while (size > 2 && PixelFont.width(shown, size) > room) size--;
        while (!shown.isEmpty() && PixelFont.width(shown, size) > room) shown = shown.substring(0, shown.length() - 1);
        g.setColor(new Color(0, 0, 0, 180));
        PixelFont.draw(g, shown, x + Math.max(2, size / 2), y + Math.max(2, size / 2), size);
        g.setColor(colour);
        PixelFont.draw(g, shown, x, y, size);
    }

    private static void face(Graphics2D g, BufferedImage avatar, Style style) {
        int size = 184;
        int x = 64;
        int y = 76;
        g.setColor(style.accent());
        g.fillRect(x - 8, y - 8, size + 16, size + 16);
        g.setColor(new Color(0x2b2f36));
        g.fillRect(x, y, size, size);
        if (avatar != null) g.drawImage(avatar, x, y, size, size, null);
    }

    private static void cover(Graphics2D g, BufferedImage picture) {
        double scale = Math.max((double) WIDTH / picture.getWidth(), (double) HEIGHT / picture.getHeight());
        int w = (int) Math.ceil(picture.getWidth() * scale);
        int h = (int) Math.ceil(picture.getHeight() * scale);
        g.drawImage(picture, (WIDTH - w) / 2, (HEIGHT - h) / 2, w, h, null);
    }

    private static void landscape(Graphics2D g, Style style) {
        int block = 24;
        for (int y = 0; y < HEIGHT; y += block) {
            float t = (float) y / HEIGHT;
            g.setColor(mix(style.skyTop(), style.skyBottom(), t));
            g.fillRect(0, y, WIDTH, block);
        }
        Random random = new Random(7);
        g.setColor(new Color(style.light().getRed(), style.light().getGreen(), style.light().getBlue(), 150));
        for (int i = 0; i < 40; i++) g.fillRect(random.nextInt(WIDTH), random.nextInt(HEIGHT / 2), 6, 6);
        for (int x = 0; x < WIDTH; x += block) {
            int top = HEIGHT - block * (2 + (int) Math.round(Math.sin(x / 130.0) + 1));
            for (int y = top; y < HEIGHT; y += block) {
                Color base = y == top ? style.grass() : style.dirt();
                g.setColor(mix(base, Color.BLACK, random.nextFloat() * 0.18f));
                g.fillRect(x, y, block, block);
            }
        }
    }

    private static Color mix(Color a, Color b, float t) {
        return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * t), Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }
}
