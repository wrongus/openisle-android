package oiandroid.awt.geom;

public abstract class RoundRectangle2D extends Path2D.Made {
    public static class Float extends RoundRectangle2D {
        private final float x, y, w, h, a, b;
        public Float(float x, float y, float w, float h, float a, float b) { this.x = x; this.y = y; this.w = w; this.h = h; this.a = Math.min(w, Math.abs(a)) / 2; this.b = Math.min(h, Math.abs(b)) / 2; }
        @Override protected void make(Path2D p) {
            p.moveTo(x + w, y + h - b);
            Arc2D.arc(p, x + w - a, y + h - b, a, b, 0, -90, false);
            p.lineTo(x + a, y + h);
            Arc2D.arc(p, x + a, y + h - b, a, b, 270, -90, false);
            p.lineTo(x, y + b);
            Arc2D.arc(p, x + a, y + b, a, b, 180, -90, false);
            p.lineTo(x + w - a, y);
            Arc2D.arc(p, x + w - a, y + b, a, b, 90, -90, false);
            p.closePath();
        }
    }
}
