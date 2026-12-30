package org.openisle.start;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.openisle.creature.Creature;
import org.openisle.creature.Tattoo;
import org.openisle.format.GameFont;
import org.openisle.format.ModelArchive.Part;
import org.openisle.render.Camera;
import org.openisle.world.Scene.Instance;

/** The page where symbols are put on the creature. */
public final class Tattoos extends Panel {
    /** Draws a body as a camera sees it, clear where there is nothing. */
    public interface Easel { BufferedImage draw(Instance i, Camera c, int w, int h); }

    private static final int SIZE = 640;           // of the creature's picture
    private final Function<String, String> words;
    private final Creature creature;
    private final BufferedImage signs, sheet;
    private final Easel easel;
    /** What is drawn on it now. */
    public final List<Tattoo> all;
    private final List<Tattoo> before;
    /** Told when they have changed, and when the page is left. */
    public Runnable changed = () -> { }, done = () -> { };
    private final Instance body;
    private final Camera cam = new Camera();
    private float turn, lean;
    private BufferedImage picture;
    private int colour = 0;                        // black
    private float hue = 0.5f, grey = 0.02f;        // where the two pointers are
    private int carried = -1, carriedColour;
    private boolean spinning;
    private float fromX, fromY;

    /** signs: the sixteen symbols; sheet: the game's buttons, with the bar of colours. */
    public Tattoos(GameFont font, Function<String, String> words, Creature creature, List<Tattoo> all, BufferedImage signs, BufferedImage sheet, Easel easel) {
        super(font);
        this.words = words;
        this.creature = creature;
        this.all = all;
        this.signs = signs;
        this.sheet = sheet;
        this.easel = easel;
        before = new ArrayList<>(all);
        body = creature.portrait();
        body.scale = 1 / body.model.height;
        tall = 412;
        screen = 768;
    }

    private void aim() {
        body.x = body.y = body.z = 0;
        body.yaw = turn;
        body.place();
        cam.fov = 0.35f;
        cam.yaw = 0;
        cam.pitch = lean;
        cam.update();
        float far = 0.58f / (float) Math.tan(cam.fov / 2);
        cam.x = -cam.fx * far;
        cam.y = 0.5f - cam.fy * far;
        cam.z = -cam.fz * far;
    }

    // the creature's picture on the sheet: a square, a little higher than the window
    private static final float LEFT = 162, TOP = -30, SIDE = 476;

    public void draw(Graphics2D to, int w, int h) {
        begin(to, w, h);
        float x0 = 110.3f, y0 = -5.4f, x1 = 690.7f, y1 = 418.4f;
        sheet(x0, y0, x1, y1, new String[0], null, 0, null, null);
        String[] l = split(words.apply("DIALOG_TATOODRAG").trim(), 390, 22.4f);
        for (int i = 0; i < l.length; i++) words(l[i], 190, 9.6f - 12 + i * 24, 610, 9.6f + 12 + i * 24, 22.4f, PALE, 0);
        float a = 136.5f, b = 153.4f, c = 648.5f, d = 665.4f, up = 0.2f, down = 404.4f;
        if (sheet != null) g.drawImage(sheet.getSubimage(0, 33, 31, 222), x(a), y(up), x(b) - x(a), y(down) - y(up), null);
        else for (int i = 0; i < 100; i++) fill(a, up + (down - up) * i / 100, b, up + (down - up) * (i + 1) / 100, Color.getHSBColor(1 - i / 100f, 1, 1));
        for (int i = 0; i < 64; i++) fill(c, up + (down - up) * i / 64, d, up + (down - up) * (i + 1) / 64, new Color(i * 4, i * 4, i * 4));
        g.setColor(Color.BLACK);
        g.setStroke(new java.awt.BasicStroke(1));
        g.drawRect(x(a), y(up), x(b) - x(a), y(down) - y(up));
        g.drawRect(x(c), y(up), x(d) - x(c), y(down) - y(up));
        float p = up + (down - up) * hue, q = up + (down - up) * grey;
        g.fillPolygon(new int[] {x(a - 3), x(a - 9), x(a - 9)}, new int[] {y(p), y(p - 4), y(p + 4)}, 3);
        g.fillPolygon(new int[] {x(d + 3), x(d + 9), x(d + 9)}, new int[] {y(q), y(q - 4), y(q + 4)}, 3);
        drag(a, up, b, down, (s, t) -> { hue = Math.max(0, Math.min(1, t)); colour = sheet == null ? Color.HSBtoRGB(1 - hue, 1, 1) & 0xFFFFFF : sheet.getRGB(Math.max(0, Math.min(30, (int) (s * 31))), 33 + Math.min(221, (int) (hue * 222))) & 0xFFFFFF; });
        drag(c, up, d, down, (s, t) -> { grey = Math.max(0, Math.min(1, t)); int v = Math.round(grey * 255); colour = v << 16 | v << 8 | v; });
        for (int i = 0; i < 16; i++) {
            float sx = i < 8 ? 177.8f : 624.2f, sy = 25.5f + i % 8 * 50.5f;
            sign(i, sx, sy, 19, inside(sx - 19, sy - 19, sx + 19, sy + 19) && carried < 0 ? colour | 0xFF000000 : 0xFFFFFFFF);
        }
        arrow(words.apply("REQUESTER_BOXES_04").trim(), 210.6f, 361.2f, 231.2f, 391.2f, false, 28, 150, () -> done.run());
        arrow(words.apply("REQUESTER_BOXES_03").trim(), 568.8f, 361.2f, 589.5f, 391.2f, true, 28, 150, this::cancel);
        float gx = 400, gy = 365.9f;
        boolean lit = spinning || inside(gx - 24, gy - 24, gx + 24, gy + 24);
        if (sheet != null) g.drawImage(sheet.getSubimage(lit ? 167 : 71, 167, 84, 84), x(gx - 24), y(gy - 24), px(48), px(48), null);
        if (picture == null) { aim(); picture = easel.draw(body, cam, SIZE, SIZE); }
        g.drawImage(picture, x(LEFT), y(TOP), px(SIDE), px(SIDE), null);
        if (carried >= 0) sign(carried, (mx - left) / scale, (my - top) / scale, reach(), carriedColour | 0xFF000000);
        end();
    }

    private float reach() { return 30; }

    private void sign(int n, float x, float y, float r, int c) {
        if (signs == null) return;
        BufferedImage im = tints.computeIfAbsent(n * 0x100000000L + (c & 0xFFFFFFFFL), k -> {
            BufferedImage o = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
            for (int i = 0; i < 4096; i++) o.setRGB(i % 64, i / 64, signs.getRGB(n % 4 * 64 + i % 64, n / 4 * 64 + i / 64) & 0xFF000000 | c & 0xFFFFFF);
            return o;
        });
        g.drawImage(im, x(x - r), y(y - r), px(r * 2), px(r * 2), null);
    }
    private final java.util.Map<Long, BufferedImage> tints = new java.util.LinkedHashMap<Long, BufferedImage>(64, 0.75f, true) { @Override protected boolean removeEldestEntry(java.util.Map.Entry<Long, BufferedImage> e) { return size() > 60; } };

    private void cancel() {
        all.clear();
        all.addAll(before);
        fresh();
        done.run();
    }

    private void fresh() {
        changed.run();
        body.model = creature.body.model;
        picture = null;
    }

    @Override public boolean key(int code, char c) {
        if (code == java.awt.event.KeyEvent.VK_ESCAPE) cancel(); else if (code == java.awt.event.KeyEvent.VK_ENTER) done.run();
        return true;
    }

    @Override public void press(int x, int y) {
        super.press(x, y);
        float sx = (x - left) / scale, sy = (y - top) / scale;
        for (int i = 0; i < 16; i++) if (Math.abs(sx - (i < 8 ? 177.8f : 624.2f)) < 19 && Math.abs(sy - 25.5f - i % 8 * 50.5f) < 19) { carried = i; carriedColour = colour; return; }
        if (inside(400 - 24, 365.9f - 24, 400 + 24, 365.9f + 24)) { spinning = true; fromX = x; fromY = y; return; }
        if (sx < 195.6f || sx > 603.5f) return;
        float[] s = skin(sx, sy);
        if (s == null) return;
        for (int i = all.size() - 1; i >= 0; i--) {
            Tattoo t = all.get(i);
            if (t.species != creature.species || t.part != (int) s[0] || t.on(s[1], s[2]) == null) continue;
            carried = t.symbol;                    // it comes off in the hand
            carriedColour = t.colour;
            all.remove(i);
            fresh();
            return;
        }
    }

    @Override public void move(int x, int y) {
        super.move(x, y);
        if (!spinning) return;
        turn += (x - fromX) * 0.012f;
        lean = Math.max(-1.2f, Math.min(1.2f, lean - (y - fromY) * 0.008f));
        fromX = x;
        fromY = y;
        picture = null;
    }

    @Override public void release() {
        super.release();
        spinning = false;
        if (carried < 0) return;
        int n = carried;
        carried = -1;
        float[] s = skin((mx - left) / scale, (my - top) / scale);
        if (s == null) return;
        float r = reach();
        all.add(new Tattoo(creature.species, (int) s[0], n, carriedColour, s[1], s[2], s[3] * r, s[4] * r, s[5] * r, s[6] * r));
        fresh();
    }

    /** What part of the skin is under a place on the sheet: which part, where on it, and how that changes for each step right and down; or null. */
    private float[] skin(float sx, float sy) {
        if (sx < LEFT || sx > LEFT + SIDE || sy < TOP || sy > TOP + SIDE) return null;
        aim();
        float px = (sx - LEFT) / SIDE * 2 - 1, py = 1 - (sy - TOP) / SIDE * 2, k = 1 / (float) Math.tan(cam.fov / 2), near = 1e9f;
        float[] best = null, m = body.m;
        for (int n = 0; n < body.model.parts.size(); n++) {
            Part p = body.model.parts.get(n);
            if (p.texture == null || p.uv == null || (p.detail & Part.NEAR) == 0) continue;
            float[] bones = p.parents == null ? null : body.pose.bones(p.parents), pos = bones == null ? p.pos : p.bonePos, at = new float[pos.length];
            for (int i = 0; i < pos.length / 3; i++) {
                float x = pos[i * 3], y = pos[i * 3 + 1], z = pos[i * 3 + 2];
                if (bones != null) {
                    int o = p.bone[i] * 12;
                    float a = x, b = y, c = z;
                    x = a * bones[o] + b * bones[o + 3] + c * bones[o + 6] + bones[o + 9];
                    y = a * bones[o + 1] + b * bones[o + 4] + c * bones[o + 7] + bones[o + 10];
                    z = a * bones[o + 2] + b * bones[o + 5] + c * bones[o + 8] + bones[o + 11];
                }
                x *= body.scale; y *= body.scale; z *= body.scale;
                float X = x * m[0] + y * m[3] + z * m[6] - cam.x, Y = x * m[1] + y * m[4] + z * m[7] - cam.y, Z = x * m[2] + y * m[5] + z * m[8] - cam.z;
                float deep = X * cam.fx + Y * cam.fy + Z * cam.fz;
                at[i * 3] = (X * cam.rx + Z * cam.rz) / deep * k;
                at[i * 3 + 1] = (X * cam.ux + Y * cam.uy + Z * cam.uz) / deep * k;
                at[i * 3 + 2] = deep;
            }
            for (int i = 0; i + 2 < p.index.length; i += 3) {
                int a = p.index[i], b = p.index[i + 1], c = p.index[i + 2];
                float ax = at[a * 3], ay = at[a * 3 + 1], bx = at[b * 3] - ax, by = at[b * 3 + 1] - ay, cx = at[c * 3] - ax, cy = at[c * 3 + 1] - ay, det = bx * cy - by * cx;
                if (Math.abs(det) < 1e-9f) continue;
                float s = ((px - ax) * cy - (py - ay) * cx) / det, t = ((py - ay) * bx - (px - ax) * by) / det;
                if (s < 0 || t < 0 || s + t > 1) continue;
                float deep = at[a * 3 + 2] * (1 - s - t) + at[b * 3 + 2] * s + at[c * 3 + 2] * t;
                if (deep >= near) continue;
                near = deep;
                float ub = p.uv[b * 2] - p.uv[a * 2], vb = p.uv[b * 2 + 1] - p.uv[a * 2 + 1], uc = p.uv[c * 2] - p.uv[a * 2], vc = p.uv[c * 2 + 1] - p.uv[a * 2 + 1], one = 2 / SIDE;
                float sr = cy / det * one, tr = -by / det * one, sd = cx / det * one, td = -bx / det * one; // a step right, and a step down
                best = new float[] {n, p.uv[a * 2] + ub * s + uc * t, p.uv[a * 2 + 1] + vb * s + vc * t, ub * sr + uc * tr, vb * sr + vc * tr, ub * sd + uc * td, vb * sd + vc * td};
            }
        }
        return best;
    }
}
