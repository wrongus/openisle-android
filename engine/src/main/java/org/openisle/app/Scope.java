package org.openisle.app;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;

/**
 * What the game shows while something is aimed by hand: a round view in the dark with a cross, a wheel and rope that show the power,
 * and strips with the heading and the height. The picture is the game's own Data/Textures/cannon.raw; where each piece goes was found
 * by openblack (Gui/CannonOverlay, GPL-3.0).
 */
final class Scope {
    private static final double PARTS = 2 / Math.PI; // of a strip in one radian
    private Graphics2D g;
    private BufferedImage picture;

    void draw(Graphics2D g, int w, int h, float[] s, BufferedImage picture) {
        this.g = g;
        this.picture = picture;
        double shown = s[0], strength = s[1], heading = s[2], pitch = -s[3];
        if (shown < 0.01 || picture == null) return;
        prepare();
        double outer = w * 0.7142857, open = (int) (h * shown) * 0.5, inner = (open - outer) * shown + outer;
        Color c = g.getColor();
        g.setColor(Color.BLACK);
        Path2D dark = new Path2D.Double(Path2D.WIND_EVEN_ODD);
        dark.append(new java.awt.Rectangle(0, 0, w, h), false);
        for (int i = 0; i < 32; i++) { double a = i * Math.PI / 16, x = Math.sin(a) * inner + w / 2, y = Math.cos(a) * inner + h / 2; if (i == 0) dark.moveTo(x, y); else dark.lineTo(x, y); }
        dark.closePath();
        g.fill(dark);
        Composite was = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.min(1, shown)));
        g.drawLine(w / 2, 0, w / 2, h / 4);
        g.drawLine(w / 2, h * 3 / 4, w / 2, h);
        int mx = w / 2, my = h / 2, reach = (int) (inner * 0.75);
        quarter(mx - 16, 0, mx + 16, h / 4, 1, 0.75, 0.25, 0.875);
        quarter(mx - 16, h * 3 / 4, mx + 16, h, 0.25, 0.75, 1, 0.875);
        straight(0, my - 16, mx - reach, my + 16, 0.25, 0.75, 1, 0.875);
        straight(mx + reach, my - 16, w, my + 16, 1, 0.75, 0.25, 0.875);
        int tape = (int) (w * 0.4), wheel = tape / 5;
        if (wheel >= 2) power(h, wheel, strength);
        strips(w, h, tape, heading, pitch);
        g.setComposite(was);
        g.setColor(c);
    }

    private void power(int h, int wheel, double strength) {
        int half = wheel / 2, at = (int) ((h - wheel * 2) * (1 - strength) + half);
        double turns = at * 2.0 / wheel, rope = (turns - (int) turns) * 0.125 + 0.25; // it runs with the pointer
        for (int y = half; y < h - wheel; y += half) quarter(5, y, 5 + half, y + half, rope, 0.875, rope + 0.125, 1);
        quarter(5, at, 5 + half, at + half, 0.625, 0.875, 0.75, 1);
        int n = Math.floorMod((int) Math.round((1 - strength) * -3 * WHEELS), WHEELS);
        g.drawImage(wheels[n], 0, 0, wheel, wheel, null);
        quarter(5, h - wheel, 5 + half, h, 0.75, 0.875, 1, 1);
    }

    private void strips(int w, int h, int tape, double heading, double pitch) {
        int mx = w / 2, my = h / 2;
        for (int i = -4; i <= 4; i++) {
            double x = (i - heading * PARTS) * tape + mx, row = (i & 3) * 0.125, l = Math.max(x, mx - tape / 2), r = Math.min(x + tape, mx + tape / 2);
            if (r > l) straight(l, my - tape / 24, r, my + tape / 24, (l - x) / tape, row, (r - x) / tape, row + 0.125);
        }
        int tall = tape / 2, x = w * 7 / 32;
        for (int i = 0; i <= 1; i++) {
            double y = (0.5 - pitch * PARTS + i - 1) * tall + my, row = (i + 4) * 0.125, t = Math.max(y, my - tall / 2), b = Math.min(y + tall, my + tall / 2);
            if (b > t) quarter(x - tall / 12, t, x + tall / 12, b, 1 - (b - y) / tall, row, 1 - (t - y) / tall, row + 0.125);
        }
    }

    private void straight(double l, double t, double r, double b, double u, double v, double uu, double vv) {
        int n = picture.getWidth();
        g.drawImage(picture, (int) l, (int) t, (int) r, (int) b, (int) Math.round(u * n), (int) Math.round(v * n), (int) Math.round(uu * n), (int) Math.round(vv * n), null);
    }
    /** Turned by a quarter: along the picture is up the screen. */
    private void quarter(double l, double t, double r, double b, double u, double v, double uu, double vv) {
        int n = side.getWidth();
        g.drawImage(side, (int) l, (int) t, (int) r, (int) b, (int) Math.round(v * n), (int) Math.round((1 - uu) * n), (int) Math.round(vv * n), (int) Math.round((1 - u) * n), null);
    }

    private static final int WHEELS = 48;
    private BufferedImage side, last;              // the picture turned by a quarter
    private final BufferedImage[] wheels = new BufferedImage[WHEELS];

    private void prepare() {
        if (last == picture) return;
        last = picture;
        int n = picture.getWidth(), k = n / 4;
        side = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) side.setRGB(y, n - 1 - x, picture.getRGB(x, y));
        BufferedImage wheel = new BufferedImage(k, k, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < k; y++) for (int x = 0; x < k; x++) wheel.setRGB(x, y, picture.getRGB(x, n - k + y));
        for (int i = 0; i < WHEELS; i++) {
            Graphics2D q = (wheels[i] = new BufferedImage(k, k, BufferedImage.TYPE_INT_ARGB)).createGraphics();
            q.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            q.rotate(i * 2 * Math.PI / WHEELS, k / 2.0, k / 2.0);
            q.drawImage(wheel, 0, 0, null);
            q.dispose();
        }
    }
}
