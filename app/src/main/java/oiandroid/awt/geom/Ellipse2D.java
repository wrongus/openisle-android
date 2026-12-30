package oiandroid.awt.geom;

public abstract class Ellipse2D extends Path2D.Made {
    public static class Float extends Ellipse2D {
        private final float x, y, w, h;
        public Float(float x, float y, float w, float h) { this.x = x; this.y = y; this.w = w; this.h = h; }
        @Override protected void make(Path2D p) { Arc2D.arc(p, x + w / 2, y + h / 2, w / 2, h / 2, 0, 360, true); p.closePath(); }
    }
}
