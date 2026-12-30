package oiandroid.awt;

import java.text.AttributedCharacterIterator;
import oiandroid.awt.image.ImageObserver;

/** What one kind of drawing doesn't know, it refuses. */
public abstract class Graphics {
    static UnsupportedOperationException no() { return new UnsupportedOperationException("This kind of drawing isn't made for Android"); }

    public abstract Graphics create();
    public abstract void dispose();
    public abstract Color getColor();
    public abstract void setColor(Color c);
    public abstract Font getFont();
    public abstract void setFont(Font f);
    public abstract FontMetrics getFontMetrics(Font f);
    public FontMetrics getFontMetrics() { return getFontMetrics(getFont()); }
    public abstract void fillRect(int x, int y, int w, int h);
    public abstract void drawString(String s, int x, int y);
    public abstract boolean drawImage(Image im, int x, int y, int w, int h, ImageObserver o);
    public abstract boolean drawImage(Image im, int x, int y, ImageObserver o);
    public abstract boolean drawImage(Image im, int a, int b, int c, int d, int e, int f, int g, int h, ImageObserver o);
    public abstract void drawLine(int a, int b, int c, int d);
    public abstract void drawRect(int x, int y, int w, int h);
    public abstract void fillRoundRect(int x, int y, int w, int h, int a, int b);
    public abstract void drawRoundRect(int x, int y, int w, int h, int a, int b);
    public abstract void fillOval(int x, int y, int w, int h);
    public abstract void drawOval(int x, int y, int w, int h);
    public abstract void fillArc(int x, int y, int w, int h, int a, int b);
    public abstract void drawArc(int x, int y, int w, int h, int a, int b);
    public abstract void fillPolygon(int[] x, int[] y, int n);
    public abstract void drawPolygon(int[] x, int[] y, int n);
    public abstract void drawPolyline(int[] x, int[] y, int n);
    public void fillPolygon(Polygon p) { fillPolygon(p.xpoints, p.ypoints, p.npoints); }
    public void drawPolygon(Polygon p) { drawPolygon(p.xpoints, p.ypoints, p.npoints); }

    public boolean drawImage(Image im, int x, int y, Color c, ImageObserver o) { throw no(); }
    public boolean drawImage(Image im, int x, int y, int w, int h, Color c, ImageObserver o) { throw no(); }
    public boolean drawImage(Image im, int a, int b, int c, int d, int e, int f, int g, int h, Color k, ImageObserver o) { throw no(); }
    public void drawString(AttributedCharacterIterator i, int x, int y) { throw no(); }
    public Rectangle getClipBounds() { throw no(); }
    public Shape getClip() { throw no(); }
    public void clipRect(int x, int y, int w, int h) { throw no(); }
    public void setClip(int x, int y, int w, int h) { throw no(); }
    public void setClip(Shape s) { throw no(); }
    public void copyArea(int x, int y, int w, int h, int a, int b) { throw no(); }
    public void clearRect(int x, int y, int w, int h) { throw no(); }
    public void translate(int x, int y) { throw no(); }
    public void setPaintMode() { }
    public void setXORMode(Color c) { throw no(); }
}
