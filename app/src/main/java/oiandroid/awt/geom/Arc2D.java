package oiandroid.awt.geom;

public abstract class Arc2D extends Path2D.Made {
    public static final int OPEN = 0, CHORD = 1, PIE = 2;

    /** Adds a part of an ellipse, going on from where the path is unless start is set. Angles go against the clock, in degrees. */
    static void arc(Path2D p, double cx, double cy, double rx, double ry, double from, double by, boolean start) {
        int n = Math.max(1, (int) Math.ceil(Math.abs(by) / 90));
        double a = Math.toRadians(from), d = Math.toRadians(by) / n, k = 4.0 / 3 * Math.tan(d / 4);
        if (start) p.moveTo(cx + rx * Math.cos(a), cy - ry * Math.sin(a));
        for (int i = 0; i < n; i++, a += d) {
            double c0 = Math.cos(a), s0 = Math.sin(a), c1 = Math.cos(a + d), s1 = Math.sin(a + d);
            p.curveTo(cx + rx * (c0 - k * s0), cy - ry * (s0 + k * c0), cx + rx * (c1 + k * s1), cy - ry * (s1 - k * c1), cx + rx * c1, cy - ry * s1);
        }
    }

    public static class Float extends Arc2D {
        private final float x, y, w, h, start, extent;
        private final int type;
        public Float(float x, float y, float w, float h, float start, float extent, int type) { this.x = x; this.y = y; this.w = w; this.h = h; this.start = start; this.extent = Math.max(-360, Math.min(360, extent)); this.type = type; }
        @Override protected void make(Path2D p) {
            arc(p, x + w / 2, y + h / 2, w / 2, h / 2, start, extent, true);
            if (type == PIE && Math.abs(extent) < 360) p.lineTo(x + w / 2, y + h / 2);
            if (type != OPEN) p.closePath();
        }
    }
}
