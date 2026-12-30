package oiandroid.awt;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import oiandroid.awt.geom.AffineTransform;
import oiandroid.awt.geom.Arc2D;
import oiandroid.awt.geom.Ellipse2D;
import oiandroid.awt.geom.Line2D;
import oiandroid.awt.geom.Path2D;
import oiandroid.awt.geom.PathIterator;
import oiandroid.awt.geom.RoundRectangle2D;
import oiandroid.awt.image.BufferedImage;
import oiandroid.awt.image.ImageObserver;

/** Paints into the dots of a picture. */
public final class Painter extends Graphics2D {
    private static final int FINE = 8;             // how many times each row of dots is looked at
    private final int[] px;
    private final int offset, stride, width, height;
    private final boolean opaque;
    private AffineTransform at = new AffineTransform();
    private Rectangle clip;                        // in dots; null for all
    private Color colour = Color.WHITE;
    private Paint paint = colour;
    private Font font = new Font(Font.DIALOG, Font.PLAIN, 12);
    private Stroke stroke = new BasicStroke(1);
    private Composite composite = AlphaComposite.SrcOver;
    private final RenderingHints hints = new RenderingHints(new HashMap<>());

    public Painter(int[] px, int offset, int stride, int width, int height, boolean opaque) {
        this.px = px; this.offset = offset; this.stride = stride; this.width = width; this.height = height; this.opaque = opaque;
    }

    private float alpha() { return composite instanceof AlphaComposite ? ((AlphaComposite) composite).getAlpha() : 1; }

    /** Puts a colour over a dot. a: how much of the dot it covers, times its own alpha, from 0 to 1. */
    private void put(int i, int c, float a) {
        if (a <= 0.002f) return;
        int d = px[i];
        if (a >= 0.998f) { px[i] = c | 0xFF000000; return; }
        float da = opaque ? 1 : (d >>> 24) / 255f, all = a + da * (1 - a), k = a / all;
        int r = Math.round((c >> 16 & 255) * k + (d >> 16 & 255) * (1 - k)), g = Math.round((c >> 8 & 255) * k + (d >> 8 & 255) * (1 - k)), b = Math.round((c & 255) * k + (d & 255) * (1 - k));
        px[i] = Math.round(all * 255) << 24 | r << 16 | g << 8 | b;
    }

    // ---- shapes

    private void fill(Shape s, boolean smooth) {
        int n = 0;
        double[] e = new double[64 * 4];           // x, y, x, y of each edge that goes up or down
        int[] way = new int[64];
        double[] c = new double[6];
        double x = 0, y = 0, sx = 0, sy = 0, top = 1e18, bottom = -1e18;
        PathIterator it = s.getPathIterator(at, 0.1);
        boolean odd = it.getWindingRule() == PathIterator.WIND_EVEN_ODD, more = !it.isDone();
        for (; more; ) {
            int k = it.isDone() ? PathIterator.SEG_MOVETO : it.currentSegment(c);
            double tx = k == PathIterator.SEG_LINETO ? c[0] : sx, ty = k == PathIterator.SEG_LINETO ? c[1] : sy; // a line that is left open is closed, too
            if (ty != y) {
                if (n == way.length) { way = Arrays.copyOf(way, n * 2); e = Arrays.copyOf(e, n * 8); }
                way[n] = ty > y ? 1 : -1;
                e[n * 4] = ty > y ? x : tx; e[n * 4 + 1] = Math.min(y, ty); e[n * 4 + 2] = ty > y ? tx : x; e[n * 4 + 3] = Math.max(y, ty);
                n++;
                top = Math.min(top, Math.min(y, ty));
                bottom = Math.max(bottom, Math.max(y, ty));
            }
            if (k == PathIterator.SEG_MOVETO) { sx = tx = c[0]; sy = ty = c[1]; }
            x = tx; y = ty;
            if (it.isDone()) more = false; else it.next();
        }
        if (n == 0) return;
        int cx0 = clip == null ? 0 : clip.x, cy0 = clip == null ? 0 : clip.y, cx1 = clip == null ? width : clip.x + clip.width, cy1 = clip == null ? height : clip.y + clip.height;
        int from = (int) Math.max(cy0, Math.floor(top)), to = (int) Math.min(cy1, Math.ceil(bottom)), fine = smooth ? FINE : 1;
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        final double[] ends = e;
        Arrays.sort(order, (a, b) -> Double.compare(ends[a * 4 + 1], ends[b * 4 + 1]));
        int[] live = new int[n];
        int alive = 0, next = 0;
        double[] cross = new double[n];
        int[] turn = new int[n];
        float[] cover = new float[width + 2];
        AffineTransform back = paint instanceof Color ? null : at.inverse();
        float whole = alpha();
        for (int row = from; row < to; row++) {
            Arrays.fill(cover, 0);
            while (next < n && e[order[next] * 4 + 1] < row + 1) live[alive++] = order[next++];
            int kept = 0;
            for (int i = 0; i < alive; i++) if (e[live[i] * 4 + 3] > row) live[kept++] = live[i];
            alive = kept;
            int left = cx1, right = cx0;
            for (int f = 0; f < fine; f++) {
                double line = row + (f + 0.5) / fine;
                int m = 0;
                for (int i = 0; i < alive; i++) {
                    int o = live[i] * 4;
                    if (e[o + 1] > line || e[o + 3] <= line) continue;
                    double v = e[o] + (e[o + 2] - e[o]) * (line - e[o + 1]) / (e[o + 3] - e[o + 1]);
                    int j = m++;
                    for (; j > 0 && cross[j - 1] > v; j--) { cross[j] = cross[j - 1]; turn[j] = turn[j - 1]; }
                    cross[j] = v;
                    turn[j] = way[live[i]];
                }
                int wind = 0;
                for (int i = 0; i + 1 < m; i++) {
                    wind += turn[i];
                    if (odd ? (i & 1) == 1 : wind == 0) continue;
                    double a = Math.max(cx0, cross[i]), b = Math.min(cx1, cross[i + 1]);
                    if (!smooth) { a = Math.ceil(a - 0.5); b = Math.ceil(b - 0.5); }
                    if (b <= a) continue;
                    int ia = (int) a, ib = (int) Math.ceil(b) - 1;
                    left = Math.min(left, ia);
                    right = Math.max(right, ib + 1);
                    if (ia == ib) { cover[ia] += b - a; continue; }
                    cover[ia] += ia + 1 - a;
                    for (int q = ia + 1; q < ib; q++) cover[q]++;
                    cover[ib] += b - ib;
                }
            }
            int start = offset + row * stride;
            for (int q = left; q < right; q++) {
                float a = Math.min(1, cover[q] / fine) * whole;
                if (a <= 0) continue;
                int p = back == null ? paint.at(0, 0) : paint.at(back.x(q + 0.5, row + 0.5), back.y(q + 0.5, row + 0.5));
                put(start + q, p, a * (p >>> 24) / 255f);
            }
        }
    }

    private boolean smooth() { return hints.get(RenderingHints.KEY_ANTIALIASING) == RenderingHints.VALUE_ANTIALIAS_ON; }
    @Override public void fill(Shape s) { fill(s, smooth()); }
    @Override public void draw(Shape s) { fill(stroke.createStrokedShape(s), smooth()); }

    /** Lines between whole numbers run through the middle of the dots. */
    private void thin(Shape s) {
        AffineTransform was = at;
        at = new AffineTransform(at);
        at.translate(0.5, 0.5);
        draw(s);
        at = was;
    }

    @Override public void fillRect(int x, int y, int w, int h) { if (w > 0 && h > 0) fill(new Rectangle(x, y, w, h)); }
    @Override public void drawRect(int x, int y, int w, int h) { thin(new Rectangle(x, y, w, h)); }
    @Override public void drawLine(int a, int b, int c, int d) { thin(new Line2D.Float(a, b, c, d)); }
    @Override public void fillRoundRect(int x, int y, int w, int h, int a, int b) { fill(new RoundRectangle2D.Float(x, y, w, h, a, b)); }
    @Override public void drawRoundRect(int x, int y, int w, int h, int a, int b) { thin(new RoundRectangle2D.Float(x, y, w, h, a, b)); }
    @Override public void fillOval(int x, int y, int w, int h) { fill(new Ellipse2D.Float(x, y, w, h)); }
    @Override public void drawOval(int x, int y, int w, int h) { thin(new Ellipse2D.Float(x, y, w, h)); }
    @Override public void fillArc(int x, int y, int w, int h, int a, int b) { fill(new Arc2D.Float(x, y, w, h, a, b, Arc2D.PIE)); }
    @Override public void drawArc(int x, int y, int w, int h, int a, int b) { thin(new Arc2D.Float(x, y, w, h, a, b, Arc2D.OPEN)); }
    @Override public void fillPolygon(int[] x, int[] y, int n) { fill(new Polygon(x, y, n)); }
    @Override public void drawPolygon(int[] x, int[] y, int n) { thin(new Polygon(x, y, n)); }
    @Override public void drawPolyline(int[] x, int[] y, int n) {
        Path2D p = new Path2D.Float();
        for (int i = 0; i < n; i++) if (i == 0) p.moveTo(x[i], y[i]); else p.lineTo(x[i], y[i]);
        if (n > 1) thin(p);
    }

    // ---- words

    @Override public void drawString(String s, int x, int y) { drawString(s, (float) x, (float) y); }
    @Override public void drawString(String s, float x, float y) {
        if (s.isEmpty()) return;
        AffineTransform was = at;
        at = new AffineTransform(at);
        at.translate(x, y);
        fill(Platform.Current.get().outline(s, font.getName(), font.getStyle(), font.getSize2D()), true);
        at = was;
    }
    @Override public FontMetrics getFontMetrics(Font f) { return new FontMetrics(f); }

    // ---- pictures

    @Override public boolean drawImage(Image im, int x, int y, ImageObserver o) { return drawImage(im, x, y, im.getWidth(null), im.getHeight(null), o); }
    @Override public boolean drawImage(Image im, int x, int y, int w, int h, ImageObserver o) { return drawImage(im, x, y, x + w, y + h, 0, 0, im.getWidth(null), im.getHeight(null), o); }
    @Override public boolean drawImage(Image im, int x0, int y0, int x1, int y1, int u0, int v0, int u1, int v1, ImageObserver o) {
        if (!(im instanceof BufferedImage)) return false;
        if (x0 == x1 || y0 == y1 || u0 == u1 || v0 == v1) return true;
        BufferedImage b = (BufferedImage) im;
        AffineTransform back = at.inverse();
        if (back == null) return true;
        Rectangle box = at.createTransformedShape(new Rectangle(Math.min(x0, x1), Math.min(y0, y1), Math.abs(x1 - x0), Math.abs(y1 - y0))).getBounds().intersection(new Rectangle(0, 0, width, height));
        if (clip != null) box = box.intersection(clip);
        Object how = hints.get(RenderingHints.KEY_INTERPOLATION);
        boolean soft = how == RenderingHints.VALUE_INTERPOLATION_BILINEAR || how == RenderingHints.VALUE_INTERPOLATION_BICUBIC;
        double ku = (double) (u1 - u0) / (x1 - x0), kv = (double) (v1 - v0) / (y1 - y0);
        int ua = Math.max(0, Math.min(u0, u1)), ub = Math.min(b.getWidth(), Math.max(u0, u1)) - 1, va = Math.max(0, Math.min(v0, v1)), vb = Math.min(b.getHeight(), Math.max(v0, v1)) - 1;
        if (ub < ua || vb < va) return true;
        float whole = alpha();
        for (int y = box.y; y < box.y + box.height; y++) for (int x = box.x; x < box.x + box.width; x++) {
            double ux = back.x(x + 0.5, y + 0.5), uy = back.y(x + 0.5, y + 0.5);
            if (ux < Math.min(x0, x1) || ux >= Math.max(x0, x1) || uy < Math.min(y0, y1) || uy >= Math.max(y0, y1)) continue;
            double u = u0 + (ux - x0) * ku, v = v0 + (uy - y0) * kv;
            int c = soft ? soft(b, u - 0.5, v - 0.5, ua, ub, va, vb) : b.getRGB(Math.max(ua, Math.min(ub, (int) Math.floor(u))), Math.max(va, Math.min(vb, (int) Math.floor(v))));
            put(offset + y * stride + x, c, (c >>> 24) / 255f * whole);
        }
        return true;
    }

    private static int soft(BufferedImage b, double u, double v, int ua, int ub, int va, int vb) {
        int x = (int) Math.floor(u), y = (int) Math.floor(v);
        float fu = (float) (u - x), fv = (float) (v - y), a = 0, r = 0, g = 0, bl = 0;
        if (fu < 1e-4f && fv < 1e-4f) return b.getRGB(Math.max(ua, Math.min(ub, x)), Math.max(va, Math.min(vb, y)));
        for (int k = 0; k < 4; k++) {
            float q = ((k & 1) == 0 ? 1 - fu : fu) * (k < 2 ? 1 - fv : fv);
            int c = b.getRGB(Math.max(ua, Math.min(ub, x + (k & 1))), Math.max(va, Math.min(vb, y + (k >> 1))));
            q *= c >>> 24;
            a += q; r += q * (c >> 16 & 255); g += q * (c >> 8 & 255); bl += q * (c & 255);
        }
        return a < 0.5f ? 0 : Math.round(a) << 24 | Math.round(r / a) << 16 | Math.round(g / a) << 8 | Math.round(bl / a);
    }

    // ---- its state

    @Override public Graphics create() {
        Painter p = new Painter(px, offset, stride, width, height, opaque);
        p.at = new AffineTransform(at); p.clip = clip; p.colour = colour; p.paint = paint; p.font = font; p.stroke = stroke; p.composite = composite;
        p.hints.putAll(hints);
        return p;
    }
    @Override public void dispose() { }
    @Override public Color getColor() { return colour; }
    @Override public void setColor(Color c) { if (c != null) paint = colour = c; }
    @Override public Paint getPaint() { return paint; }
    @Override public void setPaint(Paint p) { if (p == null) return; paint = p; if (p instanceof Color) colour = (Color) p; }
    @Override public Font getFont() { return font; }
    @Override public void setFont(Font f) { if (f != null) font = f; }
    @Override public Stroke getStroke() { return stroke; }
    @Override public void setStroke(Stroke s) { stroke = s; }
    @Override public Composite getComposite() { return composite; }
    @Override public void setComposite(Composite c) { composite = c; }
    @Override public void setRenderingHint(RenderingHints.Key k, Object v) { hints.put(k, v); }
    @Override public Object getRenderingHint(RenderingHints.Key k) { return hints.get(k); }
    @Override public void setRenderingHints(Map<?, ?> m) { hints.clear(); hints.putAll(m); }
    @Override public void addRenderingHints(Map<?, ?> m) { hints.putAll(m); }
    @Override public RenderingHints getRenderingHints() { return hints; }
    @Override public AffineTransform getTransform() { return new AffineTransform(at); }
    @Override public void setTransform(AffineTransform t) { at = new AffineTransform(t); }
    @Override public void translate(int x, int y) { at.translate(x, y); }
    @Override public void translate(double x, double y) { at.translate(x, y); }
    @Override public void scale(double x, double y) { at.scale(x, y); }
    @Override public void rotate(double a) { at.rotate(a); }
    @Override public void rotate(double a, double x, double y) { at.rotate(a, x, y); }

    /** Only upright rectangles. */
    @Override public void clipRect(int x, int y, int w, int h) {
        Rectangle r = at.createTransformedShape(new Rectangle(x, y, w, h)).getBounds().intersection(clip == null ? new Rectangle(0, 0, width, height) : clip);
        clip = new Rectangle(r.x, r.y, Math.max(0, r.width), Math.max(0, r.height));
    }
    @Override public void setClip(int x, int y, int w, int h) { clip = null; clipRect(x, y, w, h); }
    @Override public void setClip(Shape s) {
        clip = null;
        if (s != null) { Rectangle r = s.getBounds(); clipRect(r.x, r.y, r.width, r.height); }
    }
}
