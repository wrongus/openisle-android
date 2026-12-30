package oiandroid.awt.geom;

import java.util.Arrays;
import oiandroid.awt.Rectangle;
import oiandroid.awt.Shape;

public class Path2D implements Shape {
    public static final int WIND_EVEN_ODD = PathIterator.WIND_EVEN_ODD, WIND_NON_ZERO = PathIterator.WIND_NON_ZERO;
    private static final int[] LONG = {2, 2, 4, 6, 0};

    public static class Float extends Path2D {
        public Float() { }
        public Float(int rule) { setWindingRule(rule); }
    }

    public static class Double extends Path2D {
        public Double() { }
        public Double(int rule) { setWindingRule(rule); }
    }

    /** A simple shape, whose path is made when somebody wants to see it. */
    public abstract static class Made implements Shape {
        protected abstract void make(Path2D p);
        protected int rule() { return WIND_NON_ZERO; }
        private Path2D path() { Path2D p = new Path2D(); p.setWindingRule(rule()); make(p); return p; }
        @Override public Rectangle getBounds() { return path().getBounds(); }
        @Override public PathIterator getPathIterator(AffineTransform t) { return path().getPathIterator(t); }
        @Override public PathIterator getPathIterator(AffineTransform t, double flatness) { return path().getPathIterator(t, flatness); }
    }

    private byte[] kinds = new byte[16];
    private double[] at = new double[64];
    private int n, m, rule = WIND_NON_ZERO;

    public final void setWindingRule(int rule) { this.rule = rule; }
    public final int getWindingRule() { return rule; }

    private void add(int kind, double... c) {
        if (kind != PathIterator.SEG_MOVETO && n == 0) throw new IllegalStateException("A path has to start with a move");
        if (n == kinds.length) kinds = Arrays.copyOf(kinds, n * 2);
        if (m + c.length > at.length) at = Arrays.copyOf(at, at.length * 2);
        kinds[n++] = (byte) kind;
        for (double v : c) at[m++] = v;
    }

    public final void moveTo(double x, double y) { add(PathIterator.SEG_MOVETO, x, y); }
    public final void lineTo(double x, double y) { add(PathIterator.SEG_LINETO, x, y); }
    public final void quadTo(double a, double b, double x, double y) { add(PathIterator.SEG_QUADTO, a, b, x, y); }
    public final void curveTo(double a, double b, double c, double d, double x, double y) { add(PathIterator.SEG_CUBICTO, a, b, c, d, x, y); }
    public final void closePath() { if (n > 0 && kinds[n - 1] != PathIterator.SEG_CLOSE) add(PathIterator.SEG_CLOSE); }

    /** Adds another shape, but keeps its own way of filling. */
    public final void append(Shape s, boolean connect) {
        if (connect) throw new UnsupportedOperationException("Shapes are only added as they are");
        int was = rule;
        append(s, null);
        rule = was;
    }

    public final void append(Shape s, AffineTransform t) {
        double[] c = new double[6];
        PathIterator i = s.getPathIterator(t);
        rule = i.getWindingRule();
        for (; !i.isDone(); i.next()) { int k = i.currentSegment(c); add(k, Arrays.copyOf(c, LONG[k])); }
    }

    @Override public Rectangle getBounds() {
        if (m == 0) return new Rectangle();
        double x0 = 1e18, y0 = 1e18, x1 = -1e18, y1 = -1e18;
        for (int i = 0; i < m; i += 2) { x0 = Math.min(x0, at[i]); x1 = Math.max(x1, at[i]); y0 = Math.min(y0, at[i + 1]); y1 = Math.max(y1, at[i + 1]); }
        int x = (int) Math.floor(x0), y = (int) Math.floor(y0);
        return new Rectangle(x, y, (int) Math.ceil(x1) - x, (int) Math.ceil(y1) - y);
    }

    @Override public PathIterator getPathIterator(AffineTransform t) { return new Walk(this, t); }

    @Override public PathIterator getPathIterator(AffineTransform t, double flatness) {
        Path2D out = new Path2D();
        out.rule = rule;
        double x = 0, y = 0, sx = 0, sy = 0;
        double[] c = new double[6];
        for (PathIterator i = getPathIterator(t); !i.isDone(); i.next()) {
            int k = i.currentSegment(c);
            if (k == PathIterator.SEG_CLOSE) { out.closePath(); x = sx; y = sy; continue; }
            if (k == PathIterator.SEG_MOVETO) { out.moveTo(c[0], c[1]); sx = c[0]; sy = c[1]; }
            else if (k == PathIterator.SEG_LINETO) out.lineTo(c[0], c[1]);
            else {
                boolean quad = k == PathIterator.SEG_QUADTO;
                double bend = quad ? Math.hypot(x - 2 * c[0] + c[2], y - 2 * c[1] + c[3])
                        : 3 * Math.max(Math.hypot(x - 2 * c[0] + c[2], y - 2 * c[1] + c[3]), Math.hypot(c[0] - 2 * c[2] + c[4], c[1] - 2 * c[3] + c[5]));
                int steps = Math.max(1, Math.min(64, (int) Math.ceil(Math.sqrt(bend / (4 * flatness)))));
                for (int s = 1; s <= steps; s++) {
                    double u = (double) s / steps, v = 1 - u;
                    if (quad) out.lineTo(v * v * x + 2 * u * v * c[0] + u * u * c[2], v * v * y + 2 * u * v * c[1] + u * u * c[3]);
                    else out.lineTo(v * v * v * x + 3 * u * v * v * c[0] + 3 * u * u * v * c[2] + u * u * u * c[4], v * v * v * y + 3 * u * v * v * c[1] + 3 * u * u * v * c[3] + u * u * u * c[5]);
                }
            }
            x = c[LONG[k] - 2];
            y = c[LONG[k] - 1];
        }
        return new Walk(out, null);
    }

    private static final class Walk implements PathIterator {
        private final Path2D p;
        private final AffineTransform t;
        private int i, o;
        Walk(Path2D p, AffineTransform t) { this.p = p; this.t = t; }
        @Override public int getWindingRule() { return p.rule; }
        @Override public boolean isDone() { return i >= p.n; }
        @Override public void next() { o += LONG[p.kinds[i++]]; }
        @Override public int currentSegment(double[] c) {
            int k = p.kinds[i];
            for (int j = 0; j < LONG[k]; j += 2) {
                double x = p.at[o + j], y = p.at[o + j + 1];
                c[j] = t == null ? x : t.x(x, y);
                c[j + 1] = t == null ? y : t.y(x, y);
            }
            return k;
        }
        @Override public int currentSegment(float[] c) {
            double[] d = new double[6];
            int k = currentSegment(d);
            for (int j = 0; j < LONG[k]; j++) c[j] = (float) d[j];
            return k;
        }
    }
}
