package oiandroid.awt.geom;

public abstract class Point2D {
    public abstract double getX();
    public abstract double getY();

    public static class Float extends Point2D {
        public float x, y;
        public Float(float x, float y) { this.x = x; this.y = y; }
        @Override public double getX() { return x; }
        @Override public double getY() { return y; }
    }
}
