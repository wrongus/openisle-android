package org.openisle.render;

import com.jme3.material.RenderState;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.Paint;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.AffineTransform;
import java.awt.geom.PathIterator;
import java.awt.image.BufferedImage;
import java.awt.image.BufferedImageOp;
import java.awt.image.DataBufferInt;
import java.awt.image.ImageObserver;
import java.awt.image.RenderedImage;
import java.awt.image.renderable.RenderableImage;
import java.nio.ByteBuffer;
import java.text.AttributedCharacterIterator;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Lets everything that writes and draws over the world do so straight onto jMonkeyEngine's window. Rectangles and
 * pictures go to the graphics card as they are. Words and other shapes are painted once, kept together in one large
 * picture, and used again for as long as they stay the same.
 */
public final class JmeBrush extends Graphics2D {
    private static final int SHEET = 2048, LARGE = 700;

    /** What all copies of a brush share. */
    private static final class Pad {
        final JmeRenderer out;
        Texture2D sheet;                           // small things, side by side
        final Map<Object, int[]> kept = new HashMap<>(); // where each is: x, y, width, height
        Set<Object> now = new HashSet<>(), before = new HashSet<>(); // what has been drawn this time, and last time
        int x, y, row;
        final Map<BufferedImage, Seen> pictures = new java.util.WeakHashMap<>();
        float w, h, scale = 1;

        Texture2D using;
        float[] pos = new float[4096 * 3], uv = new float[4096 * 2], col = new float[4096 * 4];
        int n;
        Pad(JmeRenderer out) { this.out = out; }
    }
    /** A picture as the card has it, and what it looked like then. */
    private static final class Seen { Texture2D t; long looks; }

    private final Pad pad;
    private Color colour = Color.WHITE;
    private Paint paint = colour;
    private Font font = new Font(Font.DIALOG, Font.PLAIN, 12);
    private Stroke stroke = new BasicStroke(1);
    private float alpha = 1;
    private Composite composite = AlphaComposite.SrcOver;
    private final RenderingHints hints = new RenderingHints(new HashMap<>());

    JmeBrush(JmeRenderer out) { pad = new Pad(out); }
    private JmeBrush(JmeBrush b) {
        pad = b.pad;
        colour = b.colour; paint = b.paint; font = b.font; stroke = b.stroke; alpha = b.alpha; composite = b.composite;
        hints.putAll(b.hints);
    }

    /** Starts on a window this large; every measure given to it is made scale times larger. */
    public void begin(int w, int h, float scale) {
        pad.w = w; pad.h = h; pad.scale = scale;
        Set<Object> s = pad.before;
        pad.before = pad.now;
        pad.now = s;
        s.clear();
        if (pad.sheet == null) wipe();
        pad.out.window(w, h);
    }

    public void end() { flush(); }

    private void wipe() {
        flush();
        if (pad.sheet != null) pad.sheet.getImage().dispose();
        ByteBuffer b = BufferUtils.createByteBuffer(SHEET * SHEET * 4);
        for (int i = 0; i < 3; i++) for (int k = 0; k < 3; k++) b.putInt((i * SHEET + k) * 4, -1); // a white corner, for plain rectangles
        pad.sheet = new Texture2D(new Image(Image.Format.BGRA8, SHEET, SHEET, b, ColorSpace.Linear));
        JmeRenderer.dress(pad.sheet, true, false);
        pad.kept.clear();
        pad.x = 5; pad.y = 1; pad.row = 4;
    }

    // ---- to the card

    private void flush() {
        if (pad.n == 0) return;
        pad.out.quads(pad.using, Arrays.copyOf(pad.pos, pad.n * 3), Arrays.copyOf(pad.uv, pad.n * 2), Arrays.copyOf(pad.col, pad.n * 4), pad.w, pad.h);
        pad.n = 0;
    }

    private static final int[] TURN = {0, 1, 2, 0, 2, 3};

    /** One rectangle, in the window's dots; its corners go round from the top left, each with its own colour. */
    private void quad(Texture2D t, float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, int... c) {
        if (pad.using != t) { flush(); pad.using = t; }
        if ((pad.n + 6) * 3 > pad.pos.length) { pad.pos = Arrays.copyOf(pad.pos, pad.pos.length * 2); pad.uv = Arrays.copyOf(pad.uv, pad.uv.length * 2); pad.col = Arrays.copyOf(pad.col, pad.col.length * 2); }
        for (int k : TURN) {
            int i = pad.n++, q = c[k % c.length];
            pad.pos[i * 3] = k == 0 || k == 3 ? x0 : x1;
            pad.pos[i * 3 + 1] = k < 2 ? y0 : y1;
            pad.uv[i * 2] = k == 0 || k == 3 ? u0 : u1;
            pad.uv[i * 2 + 1] = k < 2 ? v0 : v1;
            pad.col[i * 4] = (q >> 16 & 255) / 255f; pad.col[i * 4 + 1] = (q >> 8 & 255) / 255f; pad.col[i * 4 + 2] = (q & 255) / 255f;
            pad.col[i * 4 + 3] = (q >>> 24) / 255f * alpha;
        }
    }

    private void plain(float x0, float y0, float x1, float y1, int... c) { quad(pad.sheet, x0, y0, x1, y1, 1.5f / SHEET, 1.5f / SHEET, 1.5f / SHEET, 1.5f / SHEET, c); }

    /** The finished view of the world, over the whole window. */
    public void world() {
        Texture2D t = pad.out.view();
        if (t != null) { flush(); quad(t, 0, 0, pad.w, pad.h, 0, 0, 1, 1, -1); flush(); }
    }

    /** Paints something small, or finds it from last time. where: its corner in the window's dots. */
    private void stamp(Object key, int w, int h, float x, float y, int tint, java.util.function.Consumer<Graphics2D> how) {
        if (w <= 0 || h <= 0 || x > pad.w || y > pad.h || x + w < 0 || y + h < 0 || w > 4096 || h > 4096) return;
        int[] at = pad.kept.get(key);
        pad.now.add(key);
        if (at == null) {
            BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = im.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            how.accept(g);
            g.dispose();
            int[] px = ((DataBufferInt) im.getRaster().getDataBuffer()).getData();
            if (!pad.before.contains(key) || w > LARGE || h > LARGE) { // seen for the first time: it may be gone again at once
                Texture2D t = JmeRenderer.picture(w, h, px, true);
                quad(t, x, y, x + w, y + h, 0, 0, 1, 1, tint);
                flush();
                t.getImage().dispose();
                return;
            }
            at = place(w, h);
            pad.out.patch(pad.sheet, JmeRenderer.picture(w, h, px, true).getImage(), at[0], at[1]);
            pad.kept.put(key, at);
        }
        quad(pad.sheet, x, y, x + w, y + h, at[0] / (float) SHEET, at[1] / (float) SHEET, (at[0] + w) / (float) SHEET, (at[1] + h) / (float) SHEET, tint);
    }

    private int[] place(int w, int h) {
        if (pad.x + w + 1 > SHEET) { pad.x = 1; pad.y += pad.row + 1; pad.row = 0; }
        if (pad.y + h + 1 > SHEET) wipe();
        if (pad.x + w + 1 > SHEET) { pad.x = 1; pad.y += pad.row + 1; pad.row = 0; }
        int[] at = {pad.x, pad.y, w, h};
        pad.x += w + 1;
        pad.row = Math.max(pad.row, h);
        return at;
    }

    // ---- shapes

    private int ink() { return colour.getRGB(); }
    private float s(float v) { return v * pad.scale; }

    @Override public void fillRect(int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) return;
        if (paint instanceof Color) { plain(s(x), s(y), s(x + w), s(y + h), ink()); return; }
        if (paint instanceof java.awt.GradientPaint) {
            java.awt.GradientPaint p = (java.awt.GradientPaint) paint;
            plain(s(x), s(y), s(x + w), s(y + h), along(p, x, y), along(p, x + w, y), along(p, x + w, y + h), along(p, x, y + h));
            return;
        }
        fill(new Rectangle(x, y, w, h));
    }

    private static int along(java.awt.GradientPaint p, float x, float y) {
        double dx = p.getPoint2().getX() - p.getPoint1().getX(), dy = p.getPoint2().getY() - p.getPoint1().getY();
        float t = (float) Math.max(0, Math.min(1, ((x - p.getPoint1().getX()) * dx + (y - p.getPoint1().getY()) * dy) / Math.max(1e-6, dx * dx + dy * dy)));
        int a = p.getColor1().getRGB(), b = p.getColor2().getRGB(), c = 0;
        for (int i = 0; i < 32; i += 8) c |= Math.round((a >>> i & 255) * (1 - t) + (b >>> i & 255) * t) << i;
        return c;
    }

    @Override public void drawRect(int x, int y, int w, int h) {
        float t = stroke instanceof BasicStroke ? Math.max(1, ((BasicStroke) stroke).getLineWidth()) : 1, a = (float) Math.floor(t / 2), b = t - a;
        int c = ink();
        plain(s(x - a), s(y - a), s(x + w + b), s(y + b), c);
        plain(s(x - a), s(y + h - a), s(x + w + b), s(y + h + b), c);
        plain(s(x - a), s(y + b), s(x + b), s(y + h - a), c);
        plain(s(x + w - a), s(y + b), s(x + w + b), s(y + h - a), c);
    }

    @Override public void fill(Shape p) {
        Rectangle b = AffineTransform.getScaleInstance(pad.scale, pad.scale).createTransformedShape(p).getBounds();
        b.grow(1, 1);
        Rectangle seen = b.intersection(new Rectangle(-8, -8, (int) pad.w + 16, (int) pad.h + 16));
        if (seen.isEmpty()) return;
        boolean flat = paint instanceof Color;
        Paint with = paint;
        Object key = flat ? key(p, seen) : new Object();
        stamp(key, seen.width, seen.height, seen.x, seen.y, flat ? ink() : -1, g -> {
            g.translate(-seen.x, -seen.y);
            g.scale(pad.scale, pad.scale);
            g.setPaint(flat ? Color.WHITE : with);
            g.fill(p);
        });
    }

    @Override public void draw(Shape p) { fill(stroke.createStrokedShape(p)); }

    /** What a shape looks like, wherever it is. */
    private Object key(Shape p, Rectangle b) {
        StringBuilder s = new StringBuilder().append(b.width).append('x').append(b.height);
        float[] c = new float[6];
        for (PathIterator i = p.getPathIterator(null); !i.isDone(); i.next()) {
            int k = i.currentSegment(c);
            s.append((char) ('a' + k));
            for (int n = 0; n < (k == PathIterator.SEG_CLOSE ? 0 : k == PathIterator.SEG_QUADTO ? 4 : k == PathIterator.SEG_CUBICTO ? 6 : 2); n++) s.append(Math.round((c[n] * pad.scale - (n % 2 == 0 ? b.x : b.y)) * 8)).append(',');
        }
        return s.toString();
    }

    @Override public void drawLine(int a, int b, int c, int d) { draw(new java.awt.geom.Line2D.Float(a, b, c, d)); }
    @Override public void fillRoundRect(int x, int y, int w, int h, int a, int b) { fill(new java.awt.geom.RoundRectangle2D.Float(x, y, w, h, a, b)); }
    @Override public void drawRoundRect(int x, int y, int w, int h, int a, int b) { draw(new java.awt.geom.RoundRectangle2D.Float(x, y, w, h, a, b)); }
    @Override public void fillOval(int x, int y, int w, int h) { fill(new java.awt.geom.Ellipse2D.Float(x, y, w, h)); }
    @Override public void drawOval(int x, int y, int w, int h) { draw(new java.awt.geom.Ellipse2D.Float(x, y, w, h)); }
    @Override public void fillArc(int x, int y, int w, int h, int a, int b) { fill(new java.awt.geom.Arc2D.Float(x, y, w, h, a, b, java.awt.geom.Arc2D.PIE)); }
    @Override public void drawArc(int x, int y, int w, int h, int a, int b) { draw(new java.awt.geom.Arc2D.Float(x, y, w, h, a, b, java.awt.geom.Arc2D.OPEN)); }
    @Override public void fillPolygon(int[] x, int[] y, int n) { fill(new java.awt.Polygon(x, y, n)); }
    @Override public void drawPolygon(int[] x, int[] y, int n) { draw(new java.awt.Polygon(x, y, n)); }
    @Override public void drawPolyline(int[] x, int[] y, int n) {
        java.awt.geom.Path2D p = new java.awt.geom.Path2D.Float();
        for (int i = 0; i < n; i++) if (i == 0) p.moveTo(x[i], y[i]); else p.lineTo(x[i], y[i]);
        draw(p);
    }

    // ---- words

    private static final Graphics2D RULER = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();

    @Override public void drawString(String t, float x, float y) {
        if (t.isEmpty()) return;
        Font f = pad.scale == 1 ? font : font.deriveFont(font.getSize2D() * pad.scale);
        FontMetrics m = RULER.getFontMetrics(f);
        int w = m.stringWidth(t) + 6, up = m.getAscent() + 2;
        stamp(f.getName() + f.getStyle() + "/" + f.getSize2D() + "/" + t, w, up + m.getDescent() + 2, Math.round(s(x)) - 2, Math.round(s(y)) - up, ink(), g -> {
            g.setFont(f);
            g.setColor(Color.WHITE);
            g.drawString(t, 2, up);
        });
    }
    @Override public void drawString(String t, int x, int y) { drawString(t, (float) x, (float) y); }
    @Override public FontMetrics getFontMetrics(Font f) { return RULER.getFontMetrics(f); }

    // ---- pictures

    @Override public boolean drawImage(java.awt.Image im, int x, int y, int w, int h, ImageObserver o) {
        if (!(im instanceof BufferedImage)) return false;
        BufferedImage b = (BufferedImage) im;
        int bw = b.getWidth(), bh = b.getHeight();
        if (bw <= LARGE && bh <= LARGE / 2) {      // small ones go with the words
            String key = "picture " + System.identityHashCode(b) + " " + looks(b, dots(b));
            pad.now.add(key);
            int[] at = pad.kept.get(key);
            if (at == null && pad.before.contains(key)) {
                at = place(bw, bh);
                pad.out.patch(pad.sheet, JmeRenderer.picture(bw, bh, solid(b, dots(b)), true).getImage(), at[0], at[1]);
                pad.kept.put(key, at);
            }
            if (at != null) { quad(pad.sheet, s(x), s(y), s(x + w), s(y + h), at[0] / (float) SHEET, at[1] / (float) SHEET, (at[0] + bw) / (float) SHEET, (at[1] + bh) / (float) SHEET, -1); return true; }
        }
        Texture2D t = picture(b);
        quad(t, s(x), s(y), s(x + w), s(y + h), 0, 0, 1, 1, -1);
        return true;
    }
    @Override public boolean drawImage(java.awt.Image im, int x, int y, ImageObserver o) { return drawImage(im, x, y, im.getWidth(null), im.getHeight(null), o); }

    /** Its dots themselves, if they can be had; else null. */
    private static int[] dots(BufferedImage im) {
        return im.getRaster().getParent() == null && im.getRaster().getDataBuffer() instanceof DataBufferInt && (im.getType() == BufferedImage.TYPE_INT_RGB || im.getType() == BufferedImage.TYPE_INT_ARGB)
                ? ((DataBufferInt) im.getRaster().getDataBuffer()).getData() : null;
    }

    /** A number that changes when the picture does: films and the splash paint theirs afresh. */
    private static long looks(BufferedImage im, int[] px) {
        long looks = 7;
        if (px != null) for (int i = 0, by = Math.max(1, px.length / 5000 | 1); i < px.length; i += by) looks = looks * 31 + px[i];
        return looks;
    }

    private static int[] solid(BufferedImage im, int[] px) {
        if (px == null) return im.getRGB(0, 0, im.getWidth(), im.getHeight(), null, 0, im.getWidth());
        if (im.getType() != BufferedImage.TYPE_INT_RGB) return px;
        px = px.clone();
        for (int i = 0; i < px.length; i++) px[i] |= 0xFF000000;
        return px;
    }

    private Texture2D picture(BufferedImage im) {
        int w = im.getWidth(), h = im.getHeight();
        int[] px = dots(im);
        Seen s = pad.pictures.get(im);
        long looks = looks(im, px);
        if (s != null && s.looks == looks) return s.t;
        px = solid(im, px);
        if (s == null) pad.pictures.put(im, s = new Seen());
        if (s.t == null) s.t = JmeRenderer.picture(w, h, px, true);
        else {
            if (pad.using == s.t) flush();
            ByteBuffer b = s.t.getImage().getData(0);
            b.clear();
            b.asIntBuffer().put(px);
            s.t.getImage().setUpdateNeeded();
        }
        s.looks = looks;
        return s.t;
    }

    @Override public boolean drawImage(java.awt.Image im, int x, int y, Color c, ImageObserver o) { return drawImage(im, x, y, o); }
    @Override public boolean drawImage(java.awt.Image im, int x, int y, int w, int h, Color c, ImageObserver o) { return drawImage(im, x, y, w, h, o); }
    @Override public boolean drawImage(java.awt.Image im, int a, int b, int c, int d, int e, int f, int g, int h, ImageObserver o) {
        if (!(im instanceof BufferedImage)) return false;
        float w = im.getWidth(null), t = im.getHeight(null);
        quad(picture((BufferedImage) im), s(a), s(b), s(c), s(d), e / w, f / t, g / w, h / t, -1);
        return true;
    }
    @Override public boolean drawImage(java.awt.Image im, int a, int b, int c, int d, int e, int f, int g, int h, Color k, ImageObserver o) { return drawImage(im, a, b, c, d, e, f, g, h, o); }
    @Override public void drawImage(BufferedImage im, BufferedImageOp op, int x, int y) { drawImage(im, x, y, null); }

    // ---- its state

    @Override public Graphics create() { return new JmeBrush(this); }
    @Override public void dispose() { }
    @Override public Color getColor() { return colour; }
    @Override public void setColor(Color c) { if (c != null) paint = colour = c; }
    @Override public Paint getPaint() { return paint; }
    @Override public void setPaint(Paint p) { paint = p; if (p instanceof Color) colour = (Color) p; }
    @Override public Font getFont() { return font; }
    @Override public void setFont(Font f) { if (f != null) font = f; }
    @Override public Stroke getStroke() { return stroke; }
    @Override public void setStroke(Stroke s) { stroke = s; }
    @Override public Composite getComposite() { return composite; }
    @Override public void setComposite(Composite c) { composite = c; alpha = c instanceof AlphaComposite ? ((AlphaComposite) c).getAlpha() : 1; }
    @Override public void setRenderingHint(RenderingHints.Key k, Object v) { hints.put(k, v); }
    @Override public Object getRenderingHint(RenderingHints.Key k) { return hints.get(k); }
    @Override public void setRenderingHints(Map<?, ?> m) { hints.clear(); addRenderingHints(m); }
    @Override public void addRenderingHints(Map<?, ?> m) { hints.putAll(m); }
    @Override public RenderingHints getRenderingHints() { return hints; }
    @Override public AffineTransform getTransform() { return AffineTransform.getScaleInstance(pad.scale, pad.scale); }
    @Override public FontRenderContext getFontRenderContext() { return RULER.getFontRenderContext(); }
    @Override public Rectangle getClipBounds() { return null; }
    @Override public Shape getClip() { return null; }
    @Override public GraphicsConfiguration getDeviceConfiguration() { return RULER.getDeviceConfiguration(); }
    @Override public void setBackground(Color c) { }
    @Override public Color getBackground() { return Color.BLACK; }

    // What nothing here asks for.
    private static UnsupportedOperationException no() { return new UnsupportedOperationException("not on this window"); }
    @Override public void setTransform(AffineTransform t) { throw no(); }
    @Override public void transform(AffineTransform t) { throw no(); }
    @Override public void translate(int x, int y) { throw no(); }
    @Override public void translate(double x, double y) { throw no(); }
    @Override public void rotate(double a) { throw no(); }
    @Override public void rotate(double a, double x, double y) { throw no(); }
    @Override public void scale(double x, double y) { throw no(); }
    @Override public void shear(double x, double y) { throw no(); }
    @Override public void clip(Shape s) { throw no(); }
    @Override public void clipRect(int x, int y, int w, int h) { throw no(); }
    @Override public void setClip(int x, int y, int w, int h) { throw no(); }
    @Override public void setClip(Shape s) { throw no(); }
    @Override public void copyArea(int x, int y, int w, int h, int a, int b) { throw no(); }
    @Override public void clearRect(int x, int y, int w, int h) { throw no(); }
    @Override public void setPaintMode() { }
    @Override public void setXORMode(Color c) { throw no(); }
    @Override public boolean hit(Rectangle r, Shape s, boolean on) { throw no(); }
    @Override public boolean drawImage(java.awt.Image im, AffineTransform t, ImageObserver o) { throw no(); }
    @Override public void drawRenderedImage(RenderedImage im, AffineTransform t) { throw no(); }
    @Override public void drawRenderableImage(RenderableImage im, AffineTransform t) { throw no(); }
    @Override public void drawString(AttributedCharacterIterator i, int x, int y) { throw no(); }
    @Override public void drawString(AttributedCharacterIterator i, float x, float y) { throw no(); }
    @Override public void drawGlyphVector(GlyphVector g, float x, float y) { throw no(); }
}
