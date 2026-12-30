package oiandroid.awt.geom;

import oiandroid.awt.Shape;

public class AffineTransform {
    double xx = 1, yx, xy, yy = 1, x0, y0;         // x' = xx x + xy y + x0, y' = yx x + yy y + y0

    public AffineTransform() { }
    public AffineTransform(AffineTransform t) { xx = t.xx; yx = t.yx; xy = t.xy; yy = t.yy; x0 = t.x0; y0 = t.y0; }

    public static AffineTransform getScaleInstance(double x, double y) { AffineTransform t = new AffineTransform(); t.xx = x; t.yy = y; return t; }
    public static AffineTransform getTranslateInstance(double x, double y) { AffineTransform t = new AffineTransform(); t.x0 = x; t.y0 = y; return t; }

    public double getScaleX() { return xx; }
    public double getScaleY() { return yy; }
    public double getShearX() { return xy; }
    public double getShearY() { return yx; }
    public double getTranslateX() { return x0; }
    public double getTranslateY() { return y0; }

    public void scale(double x, double y) { xx *= x; yx *= x; xy *= y; yy *= y; }
    public void translate(double x, double y) { x0 += xx * x + xy * y; y0 += yx * x + yy * y; }
    public void rotate(double a) {
        double c = Math.cos(a), s = Math.sin(a), p = xx, q = yx;
        xx = p * c + xy * s; yx = q * c + yy * s;
        xy = xy * c - p * s; yy = yy * c - q * s;
    }
    public void rotate(double a, double x, double y) { translate(x, y); rotate(a); translate(-x, -y); }

    /** Null if it can't be undone. */
    public AffineTransform inverse() {
        double d = xx * yy - xy * yx;
        if (Math.abs(d) < 1e-12) return null;
        AffineTransform t = new AffineTransform();
        t.xx = yy / d; t.yy = xx / d; t.xy = -xy / d; t.yx = -yx / d;
        t.x0 = -(t.xx * x0 + t.xy * y0); t.y0 = -(t.yx * x0 + t.yy * y0);
        return t;
    }

    public double x(double x, double y) { return xx * x + xy * y + x0; }
    public double y(double x, double y) { return yx * x + yy * y + y0; }

    public Shape createTransformedShape(Shape s) { Path2D.Float p = new Path2D.Float(); p.append(s, this); return p; }
}
