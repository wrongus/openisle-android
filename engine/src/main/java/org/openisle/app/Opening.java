package org.openisle.app;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.openisle.audio.Sounds;
import org.openisle.format.GameFont;
import org.openisle.start.Swarm;

/** What is on screen while there is no land to see: the maker's picture, the loading screen and the splash. */
final class Opening {
    private enum Part { LOGO, LOADING, SPLASH, OVER }
    private static final float LOGO = 3.2f, FADE = 0.7f;

    private final Library library;
    private final Sounds sounds;
    private Part part;
    private final boolean first;
    private float clock, bar;
    private BufferedImage logo, tip, blur, canvas, badge;
    private Swarm swarm;
    /** The map is ready. */
    boolean loaded;
    private float left = FADE;                     // of the loading screen, once the map is ready

    /** first: the whole of it, as when the game is started; otherwise only the loading screen. */
    Opening(Library library, Sounds sounds, boolean first) {
        this.library = library;
        this.sounds = sounds;
        this.first = first;
        if (first) logo = library.picture("Data/logo1.jpg");
        part = logo == null ? Part.LOADING : Part.LOGO;
        int start = (int) (Math.random() * 19);
        for (int i = 0; i < 19 && tip == null; i++) tip = library.picture("Data/Tips/tips" + (1 + (start + i) % 19) + ".jpg");
        if (tip != null) {
            blur = new BufferedImage(24, 14, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = blur.createGraphics();
            g.drawImage(tip.getScaledInstance(24, 14, java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null);
            g.dispose();
        }
        if (first) try {
            Path p = library.find("Data/lhlogo.raw");
            if (p != null) swarm = new Swarm(Files.readAllBytes(p), System.nanoTime());
            badge = library.texture("p4");
        } catch (IOException | IllegalArgumentException e) { /* no splash, then */ }
    }

    boolean over() { return part == Part.OVER; }
    void cursor(int x, int y) { if (swarm != null) swarm.cursor(x, y); }

    /** On to the next part. Loading can't be hurried. */
    void skip() {
        if (part == Part.LOGO) clock = Math.max(clock, LOGO - FADE);
        if (part == Part.SPLASH) { swarm.skip(); sounds.hush(); }
    }

    void step(float dt, int w, int h) {
        clock += dt;
        if (part == Part.LOGO && clock >= LOGO) { part = Part.LOADING; clock = 0; }
        else if (part == Part.LOADING) {
            bar += (1 - bar) * (1 - (float) Math.exp(-dt * (loaded ? 9 : 0.55f)));
            if (loaded && clock > (first ? 1.6f : 0.3f)) left -= dt;
            if (left <= 0) {
                part = swarm == null ? Part.OVER : Part.SPLASH;
                clock = 0;
                if (swarm != null) sounds.file("Data/intro.wav");
            }
        } else if (part == Part.SPLASH) {
            swarm.step(dt, w, h);
            if (swarm.over()) part = Part.OVER;
        }
    }

    void draw(Graphics2D g, int w, int h, GameFont font) {
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, w, h);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        if (part == Part.LOGO) {
            g.drawImage(logo, 0, 0, w, h, null);
            shade(g, w, h, Math.max(0, (clock - LOGO + FADE) / FADE));
        } else if (part == Part.LOADING) {
            loading(g, w, h, font);
            shade(g, w, h, Math.max(1 - clock / 0.35f, 1 - left / FADE));
        } else if (part == Part.SPLASH) {
            if (canvas == null || canvas.getWidth() != w || canvas.getHeight() != h) canvas = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            swarm.draw(((DataBufferInt) canvas.getRaster().getDataBuffer()).getData(), w, h);
            g.drawImage(canvas, 0, 0, null);
            float seen = swarm.gathered() * swarm.light();
            seen = Math.max(0, seen * 4 - 3);
            if (seen <= 0) return;
            java.awt.Composite was = g.getComposite();
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1, seen)));
            if (badge != null) g.drawImage(badge, (int) (w * 0.025), (int) (h * 0.725), (int) (h * 0.186), (int) (h * 0.23), null);
            if (font != null) font.draw(g, "TM", w / 2f + h * 0.255f, h * 0.312f, h * 0.026f, new Color(0xC8C8C8));
            g.setComposite(was);
        }
    }

    private static void shade(Graphics2D g, int w, int h, float k) {
        if (k <= 0) return;
        g.setColor(new Color(0, 0, 0, Math.min(1, k)));
        g.fillRect(0, 0, w, h);
    }

    private void loading(Graphics2D g, int w, int h, GameFont font) {
        if (blur != null) g.drawImage(blur, 0, 0, w, h, 1, 1, 23, 13, null);
        g.setPaint(new GradientPaint(0, 0, new Color(0, 0, 0, 90), 0, h * 0.85f, new Color(0, 0, 0, 245)));
        g.fillRect(0, 0, w, h);
        int x0 = Math.round(w * 0.179f), x1 = Math.round(w * 0.82f), y0 = Math.round(h * 0.049f), y1 = Math.round(h * 0.69f);
        for (int i = 14; i > 0; i--) { g.setColor(new Color(0, 0, 0, 16)); g.fillRect(x0 - i, y0 - i, x1 - x0 + 2 * i, y1 - y0 + 2 * i); }
        if (tip != null) g.drawImage(tip, x0, y0, x1 - x0, y1 - y0, null);
        g.setColor(new Color(0xD8D8D8));
        g.drawRect(x0, y0, x1 - x0, y1 - y0);
        int b0 = Math.round(h * 0.746f), b1 = Math.round(h * 0.777f), full = x1 - x0 - 6, end = Math.round((full - h * 0.05f) * bar);
        g.setColor(new Color(0, 0, 0, 220));
        g.fillRect(x0, b0, x1 - x0, b1 - b0);
        g.setColor(new Color(0xD8D8D8));
        g.fillRect(x0 + 3, b0 + 3, end, b1 - b0 - 5);
        g.setPaint(new GradientPaint(x0 + 3 + end, 0, new Color(0xD8D8D8), x0 + 3 + end + h * 0.05f, 0, new Color(0xD8, 0xD8, 0xD8, 0)));
        g.fillRect(x0 + 3 + end, b0 + 3, Math.round(h * 0.05f), b1 - b0 - 5);
        g.setColor(new Color(0xD8D8D8));
        g.drawRect(x0, b0, x1 - x0, b1 - b0);
        int s = Math.round(h * 0.951f), a = Math.round(w * 0.2f);
        g.setColor(new Color(0x505050));
        g.fillRect(a, s, w - 2 * a, h - s);
        g.setPaint(new GradientPaint(0, 0, new Color(0x505050), a * 0.9f, 0, Color.BLACK));
        g.fillRect(0, s, a, h - s);
        g.setPaint(new GradientPaint(w - a * 0.9f, 0, Color.BLACK, w, 0, new Color(0x505050)));
        g.fillRect(w - a, s, a, h - s);
        if (font != null) font.draw(g, "V" + Viewer.VERSION, w - font.width("V" + Viewer.VERSION, h * 0.036f) - 4, h * 0.957f, h * 0.036f, new Color(0xE0E0E0));
    }
}
