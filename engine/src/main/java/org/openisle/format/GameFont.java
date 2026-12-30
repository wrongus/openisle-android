package org.openisle.format;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** The game's own lettering, from a .met file (sizes) and the .fnt beside it (shapes). See docs/FONT_FORMAT.md. */
public final class GameFont {
    private static final class Glyph {
        int width;
        float before, black, after;
        boolean[] ink;
    }

    public final String name;
    public final int height;
    private final Map<Character, Glyph> glyphs = new HashMap<>();
    private final Map<String, BufferedImage> ready = new LinkedHashMap<String, BufferedImage>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> e) { return size() > 200; }
    };

    private GameFont(String name, int height) { this.name = name; this.height = height; }

    public static GameFont read(Path met, Path fnt) throws IOException {
        ByteBuffer m = ByteBuffer.wrap(Files.readAllBytes(met)).order(ByteOrder.LITTLE_ENDIAN);
        byte[] shapes = Files.readAllBytes(fnt);
        try {
            int high = m.getInt(0), n = m.getInt(260);
            if (high < 8 || high > 512 || n < 1 || 264 + n * 28L > m.capacity()) throw new IOException("not a font");
            GameFont f = new GameFont(new String(m.array(), 4, 256, StandardCharsets.UTF_16LE).trim(), high);
            for (int i = 0; i < n; i++) {
                int o = 264 + i * 28;
                Glyph g = new Glyph();
                g.width = m.getShort(o + 2) & 0xFFFF;
                g.before = m.getFloat(o + 8);
                g.black = m.getFloat(o + 12);
                g.after = m.getFloat(o + 16);
                g.ink = shape(shapes, m.getInt(o + 20), m.getInt(o + 24), g.width * high);
                f.glyphs.put((char) m.getShort(o), g);
            }
            return f;
        } catch (RuntimeException e) {
            throw new IOException("a damaged font", e);
        }
    }

    /** Lengths of clear and inked runs in turn; 255 means the length follows in two bytes. */
    private static boolean[] shape(byte[] b, int from, int length, int size) {
        boolean[] ink = new boolean[size];
        boolean on = false;
        for (int o = from, at = 0; o < from + length; on = !on) {
            int run = b[o++] & 255;
            if (run == 255) { run = b[o] & 255 | (b[o + 1] & 255) << 8; o += 2; }
            for (; run > 0 && at < size; run--) ink[at++] = on;
        }
        return ink;
    }

    /** How wide a line is when it is this many units high. */
    public float width(String s, float size) {
        float w = 0;
        for (char c : s.toCharArray()) { Glyph g = glyph(c); w += g.before + g.black + g.after; }
        return w * size / height;
    }

    private Glyph glyph(char c) {
        Glyph g = glyphs.get(c);
        return g != null ? g : glyphs.getOrDefault('?', glyphs.values().iterator().next());
    }

    /** Draws a line whose top left corner is here. */
    public void draw(Graphics2D g, String s, float x, float y, float size, Color c) {
        if (s.trim().isEmpty() || size < 4) return;
        double fine = g.getTransform().getScaleX(); // drawn as finely as the screen can show
        int px = (int) Math.round(size * fine);
        BufferedImage im;
        synchronized (ready) { im = ready.computeIfAbsent(px + "/" + c.getRGB() + "/" + s, k -> line(s, px, c)); }
        if (fine == 1) g.drawImage(im, Math.round(x), Math.round(y), null);
        else g.drawImage(im, Math.round(x), Math.round(y), (int) Math.round(im.getWidth() / fine), (int) Math.round(im.getHeight() / fine), null);
    }

    private BufferedImage line(String s, int px, Color c) {
        int w = 8;
        for (char k : s.toCharArray()) { Glyph g = glyph(k); w += Math.ceil(Math.abs(g.before) + g.black + Math.abs(g.after)); }
        BufferedImage big = new BufferedImage(w, height, BufferedImage.TYPE_INT_ARGB);
        float x = 0;
        for (char k : s.toCharArray()) {
            Glyph g = glyph(k);
            int at = Math.max(0, Math.round(x + g.before));
            for (int i = 0; i < g.ink.length; i++) if (g.ink[i] && at + i % g.width < w) big.setRGB(at + i % g.width, i / g.width, c.getRGB());
            x += g.before + g.black + g.after;
        }
        int out = Math.max(1, Math.round(w * px / (float) height));
        if (px >= height) return big;
        BufferedImage im = new BufferedImage(out, px, BufferedImage.TYPE_INT_ARGB);
        Graphics2D d = im.createGraphics();
        d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        Image soft = big.getScaledInstance(out, px, Image.SCALE_AREA_AVERAGING);
        d.drawImage(soft, 0, 0, null);
        d.dispose();
        return im;
    }
}
