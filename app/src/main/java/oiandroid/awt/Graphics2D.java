package oiandroid.awt;

import java.text.AttributedCharacterIterator;
import java.util.Map;
import oiandroid.awt.font.FontRenderContext;
import oiandroid.awt.font.GlyphVector;
import oiandroid.awt.geom.AffineTransform;
import oiandroid.awt.image.BufferedImage;
import oiandroid.awt.image.BufferedImageOp;
import oiandroid.awt.image.ImageObserver;
import oiandroid.awt.image.RenderedImage;
import oiandroid.awt.image.renderable.RenderableImage;

public abstract class Graphics2D extends Graphics {
    public abstract void draw(Shape s);
    public abstract void fill(Shape s);
    public abstract void drawString(String s, float x, float y);
    public abstract Paint getPaint();
    public abstract void setPaint(Paint p);
    public abstract Stroke getStroke();
    public abstract void setStroke(Stroke s);
    public abstract Composite getComposite();
    public abstract void setComposite(Composite c);
    public abstract void setRenderingHint(RenderingHints.Key k, Object v);
    public abstract Object getRenderingHint(RenderingHints.Key k);
    public abstract void setRenderingHints(Map<?, ?> m);
    public abstract void addRenderingHints(Map<?, ?> m);
    public abstract RenderingHints getRenderingHints();
    public abstract AffineTransform getTransform();

    public void drawImage(BufferedImage im, BufferedImageOp op, int x, int y) { throw no(); }
    public boolean drawImage(Image im, AffineTransform t, ImageObserver o) { throw no(); }
    public void drawRenderedImage(RenderedImage im, AffineTransform t) { throw no(); }
    public void drawRenderableImage(RenderableImage im, AffineTransform t) { throw no(); }
    public void drawString(AttributedCharacterIterator i, float x, float y) { throw no(); }
    public void drawGlyphVector(GlyphVector g, float x, float y) { throw no(); }
    public FontRenderContext getFontRenderContext() { return new FontRenderContext(); }
    public GraphicsConfiguration getDeviceConfiguration() { return new GraphicsConfiguration(); }
    public void setBackground(Color c) { }
    public Color getBackground() { return Color.BLACK; }
    public void setTransform(AffineTransform t) { throw no(); }
    public void transform(AffineTransform t) { throw no(); }
    public void translate(double x, double y) { throw no(); }
    public void rotate(double a) { throw no(); }
    public void rotate(double a, double x, double y) { throw no(); }
    public void scale(double x, double y) { throw no(); }
    public void shear(double x, double y) { throw no(); }
    public void clip(Shape s) { throw no(); }
    public boolean hit(Rectangle r, Shape s, boolean on) { throw no(); }
}
