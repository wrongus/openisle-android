package oiandroid.awt;

import oiandroid.awt.geom.Point2D;

public final class GradientPaint implements Paint {
    private final Point2D.Float from, to;
    private final Color first, last;

    public GradientPaint(float x1, float y1, Color c1, float x2, float y2, Color c2) {
        from = new Point2D.Float(x1, y1);
        to = new Point2D.Float(x2, y2);
        first = c1;
        last = c2;
    }

    public Point2D getPoint1() { return from; }
    public Point2D getPoint2() { return to; }
    public Color getColor1() { return first; }
    public Color getColor2() { return last; }

    @Override public int at(double x, double y) {
        double dx = to.x - from.x, dy = to.y - from.y;
        return mix(first.getRGB(), last.getRGB(), ((x - from.x) * dx + (y - from.y) * dy) / Math.max(1e-9, dx * dx + dy * dy));
    }

    static int mix(int a, int b, double t) {
        if (t <= 0) return a;
        if (t >= 1) return b;
        int c = 0;
        for (int i = 0; i < 32; i += 8) c |= (int) Math.round((a >>> i & 255) * (1 - t) + (b >>> i & 255) * t) << i;
        return c;
    }

    static int along(float[] at, Color[] colours, double t) {
        if (t <= at[0]) return colours[0].getRGB();
        for (int i = 1; i < at.length; i++) if (t <= at[i]) return mix(colours[i - 1].getRGB(), colours[i].getRGB(), (t - at[i - 1]) / Math.max(1e-9, at[i] - at[i - 1]));
        return colours[colours.length - 1].getRGB();
    }
}
