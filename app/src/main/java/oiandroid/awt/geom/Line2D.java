package oiandroid.awt.geom;

public abstract class Line2D extends Path2D.Made {
    public static class Float extends Line2D {
        public float x1, y1, x2, y2;
        public Float(float x1, float y1, float x2, float y2) { this.x1 = x1; this.y1 = y1; this.x2 = x2; this.y2 = y2; }
        @Override protected void make(Path2D p) { p.moveTo(x1, y1); p.lineTo(x2, y2); }
    }
}
