package oiandroid.awt;

import java.util.ArrayList;
import java.util.List;
import oiandroid.awt.geom.Path2D;
import oiandroid.awt.geom.PathIterator;

/** The outline is made of simple pieces that overlap and all turn the same way, so filling them gives the line. */
public final class BasicStroke implements Stroke {
    public static final int CAP_BUTT = 0, CAP_ROUND = 1, CAP_SQUARE = 2, JOIN_MITER = 0, JOIN_ROUND = 1, JOIN_BEVEL = 2;
    private final float width, limit;
    private final int cap, join;

    public BasicStroke() { this(1); }
    public BasicStroke(float width) { this(width, CAP_SQUARE, JOIN_MITER, 10); }
    public BasicStroke(float width, int cap, int join) { this(width, cap, join, 10); }
    public BasicStroke(float width, int cap, int join, float limit) { this.width = width; this.cap = cap; this.join = join; this.limit = limit; }

    public float getLineWidth() { return width; }
    public int getEndCap() { return cap; }
    public int getLineJoin() { return join; }

    @Override public Shape createStrokedShape(Shape p) {
        Path2D.Float out = new Path2D.Float();
        for (Object[] l : lines(p)) line(out, (List<?>) l[0], (Boolean) l[1]);
        return out;
    }

    /** Each line as its points, without any that repeat, and whether it is closed. */
    static List<Object[]> lines(Shape p) {
        List<Object[]> all = new ArrayList<>();
        List<double[]> now = new ArrayList<>();
        double[] c = new double[6];
        for (PathIterator i = p.getPathIterator(null, 0.1); !i.isDone(); i.next()) {
            int k = i.currentSegment(c);
            if (k == PathIterator.SEG_MOVETO) {
                if (!now.isEmpty()) all.add(new Object[] {now, false});
                now = new ArrayList<>();
                now.add(new double[] {c[0], c[1]});
            } else if (k == PathIterator.SEG_LINETO) {
                double[] last = now.get(now.size() - 1);
                if (Math.hypot(last[0] - c[0], last[1] - c[1]) > 1e-4) now.add(new double[] {c[0], c[1]});
            } else if (k == PathIterator.SEG_CLOSE && !now.isEmpty()) {
                double[] a = now.get(0), b = now.get(now.size() - 1);
                if (now.size() > 1 && Math.hypot(a[0] - b[0], a[1] - b[1]) < 1e-4) now.remove(now.size() - 1);
                all.add(new Object[] {now, now.size() > 2});
                now = new ArrayList<>();
                now.add(a);                        // where a next line without a move would go on
            }
        }
        if (now.size() > 1 || !now.isEmpty() && all.isEmpty()) all.add(new Object[] {now, false});
        return all;
    }

    private void line(Path2D out, List<?> p, boolean closed) {
        double r = width / 2;
        int n = p.size();
        if (n == 1) {                              // a dot, if its ends make one
            double[] a = (double[]) p.get(0);
            if (cap == CAP_ROUND) round(out, a[0], a[1], r); else if (cap == CAP_SQUARE) piece(out, a[0] - r, a[1] - r, a[0] + r, a[1] - r, a[0] + r, a[1] + r, a[0] - r, a[1] + r);
            return;
        }
        int all = closed ? n : n - 1;
        for (int i = 0; i < all; i++) {
            double[] a = (double[]) p.get(i), b = (double[]) p.get((i + 1) % n);
            double l = Math.hypot(b[0] - a[0], b[1] - a[1]), dx = (b[0] - a[0]) / l * r, dy = (b[1] - a[1]) / l * r;
            double s = !closed && i == 0 && cap == CAP_SQUARE ? 1 : 0, e = !closed && i == all - 1 && cap == CAP_SQUARE ? 1 : 0;
            double ax = a[0] - dx * s, ay = a[1] - dy * s, bx = b[0] + dx * e, by = b[1] + dy * e;
            piece(out, ax + dy, ay - dx, bx + dy, by - dx, bx - dy, by + dx, ax - dy, ay + dx);
            if (!closed && cap == CAP_ROUND) { if (i == 0) round(out, a[0], a[1], r); if (i == all - 1) round(out, b[0], b[1], r); }
            if (!closed && i == all - 1) continue;
            double[] c = (double[]) p.get((i + 2) % n);
            double m = Math.hypot(c[0] - b[0], c[1] - b[1]), ex = (c[0] - b[0]) / m * r, ey = (c[1] - b[1]) / m * r;
            corner(out, b[0], b[1], dx, dy, ex, ey, r);
        }
    }

    private void corner(Path2D out, double x, double y, double dx, double dy, double ex, double ey, double r) {
        double turn = (dx * ey - dy * ex) / (r * r), same = (dx * ex + dy * ey) / (r * r);
        if (Math.abs(turn) < 1e-3 && same > 0) return;
        if (join == JOIN_ROUND) { round(out, x, y, r); return; }
        double side = turn > 0 ? 1 : -1;           // the gap is on the outer side
        double ax = x + dy * side, ay = y - dx * side, bx = x + ey * side, by = y - ex * side;
        double half = Math.sqrt(Math.max(0, (1 + same) / 2)); // cosine of half the turn
        if (join == JOIN_MITER && half > 1e-3 && 1 / half <= limit) {
            double mx = (ax + bx) / 2 - x, my = (ay + by) / 2 - y, l = Math.hypot(mx, my), k = r / half / Math.max(1e-9, l);
            piece(out, x, y, ax, ay, x + mx * k, y + my * k, bx, by);
        } else piece(out, x, y, ax, ay, bx, by);
    }

    private static void round(Path2D out, double x, double y, double r) {
        int n = Math.max(8, Math.min(48, (int) (6 * Math.sqrt(r) + 6)));
        double[] c = new double[n * 2];
        for (int i = 0; i < n; i++) { c[i * 2] = x + Math.cos(i * 2 * Math.PI / n) * r; c[i * 2 + 1] = y + Math.sin(i * 2 * Math.PI / n) * r; }
        piece(out, c);
    }

    private static void piece(Path2D out, double... c) {
        double area = 0;
        int n = c.length / 2;
        for (int i = 0; i < n; i++) { int j = (i + 1) % n; area += c[i * 2] * c[j * 2 + 1] - c[j * 2] * c[i * 2 + 1]; }
        for (int i = 0; i < n; i++) {
            int k = area >= 0 ? i : n - 1 - i;
            if (i == 0) out.moveTo(c[k * 2], c[k * 2 + 1]); else out.lineTo(c[k * 2], c[k * 2 + 1]);
        }
        out.closePath();
    }
}
