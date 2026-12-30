package org.openisle.start;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;
import org.openisle.format.GameFont;

/**
 * A see-through window in the game's own style, with tabs along the top. Everything is placed on a sheet 800 units wide
 * whose middle is the middle of the screen.
 */
public class Panel {
    static final Color PALE = new Color(0xF2F2F2), LINE = new Color(0xE0E0DC), ORANGE = new Color(0xD08A20), EDGE = new Color(0xB05A08), QUIET = new Color(0xB4B4AE);

    /** Something that can be pressed: an area, and what it does. */
    private static final class Spot { float x0, y0, x1, y1; Runnable act; java.util.function.DoubleConsumer slide; Drag drag; }
    interface Drag { void to(float across, float down); }

    private final GameFont font;
    private final List<Spot> spots = new ArrayList<>();
    private Spot held;
    float mx = -1, my = -1, scale = 1, left, top;
    /** How many times in a row it has been clicked. */
    public int clicks = 1;
    /** Told when anything is pressed. */
    public Runnable click = () -> { };
    Graphics2D g;
    /** How tall the sheet is, and the screen's height in the same units. */
    protected float tall = 600, screen = 988;
    /** How large the names on the tabs are, and how far the tabs stand up. */
    float lettering = 23, high = 31;

    public Panel(GameFont font) { this.font = font; }

    public boolean over(int x, int y) { return (x - left) / scale > 180 && (x - left) / scale < 620 && (y - top) / scale > -45 && (y - top) / scale < tall; }
    public void move(int x, int y) {
        mx = x;
        my = y;
        if (held != null && held.slide != null) held.slide.accept(((x - left) / scale - held.x0) / (held.x1 - held.x0));
        if (held != null && held.drag != null) held.drag.to(((x - left) / scale - held.x0) / (held.x1 - held.x0), ((y - top) / scale - held.y0) / (held.y1 - held.y0));
    }
    public void press(int x, int y) {
        move(x, y);
        held = null;
        for (Spot s : new ArrayList<>(spots)) if (inside(s.x0, s.y0, s.x1, s.y1)) {
            held = s;
            if (s.slide != null || s.drag != null) move(x, y); else { click.run(); s.act.run(); }
            return;
        }
    }
    public void release() { held = null; }
    /** The wheel has turned: down is above 0. */
    public void wheel(float by) { }
    /** Something has been typed. False if it means nothing here. */
    public boolean key(int code, char c) { return false; }

    /** Starts a drawing: nothing can be pressed until it is drawn again. */
    void begin(Graphics2D to, int w, int h) {
        g = (Graphics2D) to.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        scale = Math.min(h / screen, w / 520f);
        left = w / 2f - 400 * scale;
        top = h / 2f - tall / 2 * scale;
        spots.clear();
    }

    void end() { g.dispose(); }

    boolean inside(float x0, float y0, float x1, float y1) { float x = (mx - left) / scale, y = (my - top) / scale; return x >= x0 && x <= x1 && y >= y0 && y <= y1; }
    int x(float v) { return Math.round(left + v * scale); }
    int y(float v) { return Math.round(top + v * scale); }
    int px(float v) { return Math.max(1, Math.round(v * scale)); }

    void fill(float x0, float y0, float x1, float y1, Color c) { g.setColor(c); g.fillRect(x(x0), y(y0), x(x1) - x(x0), y(y1) - y(y0)); }
    void frame(float x0, float y0, float x1, float y1, Color c) {
        g.setStroke(new BasicStroke(1));
        for (int i = 3; i > 0; i--) { g.setColor(new Color(0, 0, 0, 30 + 25 * (3 - i))); g.drawRect(x(x0) - i, y(y0) - i, x(x1) - x(x0) + 2 * i, y(y1) - y(y0) + 2 * i); }
        g.setStroke(new BasicStroke(px(1.5f)));
        g.setColor(c);
        g.drawRect(x(x0), y(y0), x(x1) - x(x0), y(y1) - y(y0));
    }

    /** The window itself. The tab that is open joins on to it. */
    void sheet(float x0, float y0, float x1, float y1, String[] tabs, float[][] at, int open, boolean[] shut, java.util.function.IntConsumer choose) {
        g.setStroke(new BasicStroke(1));
        for (int i = 6; i > 0; i--) { g.setColor(new Color(0, 0, 0, 12 + 8 * (6 - i))); g.drawRect(x(x0) - i, y(y0) - i, x(x1) - x(x0) + 2 * i, y(y1) - y(y0) + 2 * i); }
        fill(x0, y0, x1, y1, new Color(160, 160, 158, 128));
        g.setColor(LINE);
        g.setStroke(new BasicStroke(px(2)));
        java.awt.geom.Path2D p = new java.awt.geom.Path2D.Float();
        float a = tabs.length == 0 ? x0 : at[open][0], b = tabs.length == 0 ? x0 : at[open][1];
        p.moveTo(x(b), y(y0));
        p.lineTo(x(x1), y(y0)); p.lineTo(x(x1), y(y1)); p.lineTo(x(x0), y(y1)); p.lineTo(x(x0), y(y0)); p.lineTo(x(a), y(y0));
        if (tabs.length > 0) { p.lineTo(x(a), y(y0 - high)); p.lineTo(x(b), y(y0 - high)); }
        p.closePath();
        for (int i = 0; i < tabs.length; i++) {
            boolean lit = i != open && inside(at[i][0], y0 - high, at[i][1], y0);
            fill(at[i][0], y0 - high, at[i][1], y0, i == open ? new Color(160, 160, 158, 128) : new Color(110, 105, 100, 115));
            if (i != open) {
                g.setColor(new Color(0xA8A49C));
                g.drawPolyline(new int[] {x(at[i][0]), x(at[i][0]), x(at[i][1]), x(at[i][1])}, new int[] {y(y0), y(y0 - high), y(y0 - high), y(y0)}, 4);
            }
            words(tabs[i], at[i][0], y0 - high, at[i][1], y0 - 3, lettering, lit ? ORANGE : i == open ? PALE : QUIET, 0);
            int n = i;
            if (i != open) spot(at[i][0], y0 - high, at[i][1], y0, () -> choose.accept(n));
        }
        g.setColor(LINE);
        g.draw(p);
    }

    void spot(float x0, float y0, float x1, float y1, Runnable r) {
        Spot s = new Spot();
        s.x0 = x0; s.y0 = y0; s.x1 = x1; s.y1 = y1;
        s.act = r;
        spots.add(s);
    }

    void drag(float x0, float y0, float x1, float y1, Drag d) {
        spot(x0, y0, x1, y1, null);
        spots.get(spots.size() - 1).drag = d;
    }

    /** Draws something in a picture of its own first, so that nothing shows outside it; faint at the top or the bottom if there is more to see there. */
    void within(float x0, float y0, float x1, float y1, float above, float below, Runnable paint) {
        double fine = Math.max(1, g.getTransform().getScaleX());
        int ax = x(x0), ay = y(y0), w = Math.max(1, x(x1) - ax), h = Math.max(1, y(y1) - ay), pw = (int) Math.round(w * fine), ph = (int) Math.round(h * fine);
        java.awt.image.BufferedImage im = new java.awt.image.BufferedImage(pw, ph, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D out = g;
        float l = left, t = top;
        g = im.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.scale(fine, fine);
        left -= ax;
        top -= ay;
        paint.run();
        left = l;
        top = t;
        g.dispose();
        g = out;
        int[] p = ((java.awt.image.DataBufferInt) im.getRaster().getDataBuffer()).getData();
        int up = (int) (above * scale * fine), down = (int) (below * scale * fine);
        for (int y = 0; y < ph; y++) {
            float k = Math.min(1, Math.min(up == 0 ? 1 : (y + 1f) / up, down == 0 ? 1 : (ph - y) / (float) down));
            if (k < 1) for (int i = y * pw; i < y * pw + pw; i++) p[i] = Math.round((p[i] >>> 24) * k) << 24 | p[i] & 0xFFFFFF;
        }
        g.drawImage(im, ax, ay, w, h, null);
    }

    /** An arrow pointing left or right, with something written beside it on the inner side. */
    void arrow(String s, float x0, float y0, float x1, float y1, boolean right, float size, float reach, Runnable r) {
        float w = s.isEmpty() ? 0 : width(s, size * 0.97f) + 11;
        boolean lit = r != null && inside(right ? x0 - w : x0, y0, right ? x1 : x1 + w, y1);
        float mid = (y0 + y1) / 2;
        Polygon t = new Polygon(new int[] {x(right ? x1 : x0), x(right ? x0 : x1), x(right ? x0 : x1)}, new int[] {y(mid), y(y0), y(y1)}, 3), u = new Polygon(t.xpoints, t.ypoints, 3);
        u.translate(px(4), px(4));
        g.setColor(new Color(0, 0, 0, 170));
        g.fillPolygon(u);
        g.setColor(new Color(14, 14, 14));
        g.fillPolygon(t);
        g.setStroke(new BasicStroke(px(1.6f)));
        g.setColor(lit ? new Color(0xF07010) : r == null ? QUIET : new Color(0xB8B8B4));
        g.drawPolygon(t);
        if (right) words(s, x0 - reach, y0, x0 - 3, y1, size, lit ? ORANGE : r == null ? QUIET : PALE, 1); else words(s, x1 + 8, y0, x1 + reach, y1, size, lit ? ORANGE : r == null ? QUIET : PALE, -1);
        if (r != null) spot(right ? x0 - w : x0, y0, right ? x1 : x1 + w, y1, r);
    }

    /** A little square to tick, or just to press. */
    void tick(float x0, float y0, boolean on, boolean lit, boolean can) {
        g.setColor(new Color(0, 0, 0, 170));
        g.fillRect(x(x0 + 5), y(y0 + 5), px(15), px(15));
        fill(x0, y0, x0 + 15, y0 + 15, new Color(14, 14, 14));
        g.setStroke(new BasicStroke(px(1.6f)));
        g.setColor(lit ? new Color(0xF07010) : can ? LINE : QUIET);
        g.drawRect(x(x0), y(y0), px(15), px(15));
        if (!on) return;
        g.setStroke(new BasicStroke(px(1.8f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(lit ? new Color(0xF07010) : new Color(0x9A9A9A));
        g.drawPolyline(new int[] {x(x0 + 4), x(x0 + 6.5f), x(x0 + 11.5f)}, new int[] {y(y0 + 8), y(y0 + 11.5f), y(y0 + 3.5f)}, 3);
    }

    /** The same with its name under it. */
    void option(String s, float x0, float y0, float middle, boolean on, Runnable r) {
        float half = Math.max(12, width(s, 17) / 2);
        boolean lit = r != null && inside(middle - half, y0 - 2, middle + half, y0 + 35);
        tick(x0, y0, on, lit, r != null);
        words(s, middle - 80, y0 + 17, middle + 80, y0 + 37, 17.6f, lit ? ORANGE : r == null ? QUIET : PALE, 0);
        if (r != null) spot(middle - half, y0 - 2, middle + half, y0 + 35, r);
    }

    /** One line in a space, made smaller if it is too long for it; side -1 = to the left, 0 = in the middle, 1 = to the right. */
    void words(String s, float x0, float y0, float x1, float y1, float size, Color c, int side) {
        if (s.isEmpty()) return;
        size *= 0.97f;
        float w = width(s, size);
        if (w > x1 - x0) { size *= (x1 - x0) / w; w = x1 - x0; }
        float at = side < 0 ? x0 : side > 0 ? x1 - w : (x0 + x1 - w) / 2, down = (y0 + y1 - size) / 2;
        Color dark = new Color(0, 0, 0, 220);
        int off = Math.max(1, px(1.6f));
        if (font != null) {
            font.draw(g, s, x(at) + off, y(down) + off, size * scale, dark);
            font.draw(g, s, x(at), y(down), size * scale, c);
            return;
        }
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10).deriveFont(size * scale * 0.72f));
        g.setColor(dark);
        g.drawString(s, x(at) + off, y(down + size * 0.76f) + off);
        g.setColor(c);
        g.drawString(s, x(at), y(down + size * 0.76f));
    }

    float width(String s, float size) {
        if (font != null) return font.width(s, size);
        return g.getFontMetrics(new Font(Font.SANS_SERIF, Font.PLAIN, 100)).stringWidth(s) * size * 0.0072f;
    }

    /** Breaks a text into lines that fit. */
    String[] split(String s, float room, float size) {
        StringBuilder all = new StringBuilder(), row = new StringBuilder();
        for (String word : s.split("\\s+")) {
            if (row.length() > 0 && width(row + " " + word, size) > room) { all.append(row).append('\n'); row.setLength(0); }
            row.append(row.length() == 0 ? "" : " ").append(word);
        }
        return all.append(row).toString().split("\n");
    }

    void title(String s, float y0) { words(s, 200, y0, 600, y0 + 30, 31, PALE, 0); }

    void button(String s, float x0, float y0, float x1, float y1, float size, Runnable r) {
        boolean lit = r != null && inside(x0, y0, x1, y1);
        fill(x0, y0, x1, y1, new Color(18, 18, 18, 225));
        frame(x0, y0, x1, y1, lit ? EDGE : LINE);
        words(s, x0 + 6, y0, x1 - 6, y1, size, lit ? ORANGE : r == null ? new Color(0x777777) : PALE, 0);
        if (r != null) spot(x0, y0, x1, y1, r);
    }

    void box(String s, float x0, float y0, boolean on, Runnable r) {
        float end = x0 + 29 + width(s, 24);
        boolean lit = r != null && inside(x0, y0, end, y0 + 25);
        g.setColor(new Color(0, 0, 0, 170));
        g.fillRect(x(x0 + 4), y(y0 + 4), px(20), px(20));
        fill(x0, y0, x0 + 20, y0 + 20, new Color(14, 14, 14));
        g.setStroke(new BasicStroke(px(1.6f)));
        g.setColor(lit ? EDGE : r == null ? QUIET : LINE);
        g.drawRect(x(x0), y(y0), px(20), px(20));
        if (on) {
            g.setStroke(new BasicStroke(px(2.6f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(lit ? new Color(0xF07010) : new Color(0x9A9A9A));
            g.drawPolyline(new int[] {x(x0 + 5), x(x0 + 8.5f), x(x0 + 15.5f)}, new int[] {y(y0 + 11), y(y0 + 15), y(y0 + 5)}, 3);
        }
        words(s, x0 + 29, y0 - 2, x0 + 400, y0 + 23, 24, lit ? ORANGE : r == null ? QUIET : PALE, -1);
        if (r != null) spot(x0 - 2, y0 - 2, end, y0 + 25, r);
    }

    /** Arrows either side of a choice. */
    void turn(String s, float x0, float y0, float x1, float inner, Runnable back, Runnable on) {
        for (int k = 0; k < 2; k++) {
            float a = k == 0 ? x0 : x1 - 30;
            boolean lit = back != null && inside(a, y0, a + 30, y0 + 30);
            float tip = k == 0 ? a + 4 : a + 26, tail = k == 0 ? a + 24 : a + 6;
            Polygon t = new Polygon(new int[] {x(tip), x(tail), x(tail)}, new int[] {y(y0 + 15), y(y0 + 3), y(y0 + 27)}, 3), u = new Polygon(t.xpoints, t.ypoints, 3);
            u.translate(px(4), px(4));
            g.setColor(new Color(0, 0, 0, 170));
            g.fillPolygon(u);
            g.setColor(new Color(14, 14, 14));
            g.fillPolygon(t);
            g.setStroke(new BasicStroke(px(1.6f)));
            g.setColor(lit ? new Color(0xF07010) : back == null ? QUIET : LINE);
            g.drawPolygon(t);
            if (back != null) spot(a, y0, a + 30, y0 + 30, k == 0 ? back : on);
        }
        words(s, 400 - inner / 2, y0 + 2, 400 + inner / 2, y0 + 28, 24, back == null ? QUIET : PALE, 0);
    }

    /** A bar with a knob: 0 to 255. */
    void slide(String s, float x0, float y0, float x1, float y1, Color c, int v, java.util.function.IntConsumer to) {
        words("" + v, 200, y0, x0 - 5, y1, 17, PALE, 1);
        fill(x0, y0, x1, y1, c);
        frame(x0, y0, x1, y1, new Color(0x202020));
        frame(x0 + 1, y0 + 1, x1 - 1, y1 - 1, inside(x0, y0, x1, y1) ? EDGE : LINE);
        words(s, x0, y0, x1, y1, 17, PALE, 0);
        float at = x0 + 4 + (x1 - x0 - 28) * v / 255f, mid = (y0 + y1) / 2;
        fill(at, mid - 10, at + 20, mid + 10, new Color(14, 14, 14));
        g.setColor(LINE);
        g.setStroke(new BasicStroke(px(1.6f)));
        g.drawRect(x(at), y(mid - 10), px(20), px(20));
        Spot p = new Spot();
        p.x0 = x0 + 14; p.x1 = x1 - 14; p.y0 = y0; p.y1 = y1;
        p.slide = k -> to.accept((int) Math.round(Math.max(0, Math.min(1, k)) * 255));
        spots.add(p);
    }
}
