package oiandroid.awt;

import oiandroid.awt.geom.Path2D;

public class Rectangle extends Path2D.Made {
    public int x, y, width, height;

    public Rectangle() { }
    public Rectangle(int width, int height) { this(0, 0, width, height); }
    public Rectangle(int x, int y, int width, int height) { this.x = x; this.y = y; this.width = width; this.height = height; }

    public boolean isEmpty() { return width <= 0 || height <= 0; }
    public boolean contains(int px, int py) { return px >= x && py >= y && px < x + width && py < y + height; }
    public void grow(int h, int v) { x -= h; y -= v; width += 2 * h; height += 2 * v; }
    public void translate(int dx, int dy) { x += dx; y += dy; }
    public Rectangle intersection(Rectangle r) {
        int x0 = Math.max(x, r.x), y0 = Math.max(y, r.y);
        return new Rectangle(x0, y0, (int) Math.min((long) x + width, (long) r.x + r.width) - x0, (int) Math.min((long) y + height, (long) r.y + r.height) - y0);
    }
    public boolean intersects(Rectangle r) { return !intersection(r).isEmpty(); }
    @Override public Rectangle getBounds() { return new Rectangle(x, y, width, height); }
    @Override protected void make(Path2D p) { p.moveTo(x, y); p.lineTo(x + width, y); p.lineTo(x + width, y + height); p.lineTo(x, y + height); p.closePath(); }
    @Override public boolean equals(Object o) { return o instanceof Rectangle && ((Rectangle) o).x == x && ((Rectangle) o).y == y && ((Rectangle) o).width == width && ((Rectangle) o).height == height; }
    @Override public int hashCode() { return ((x * 31 + y) * 31 + width) * 31 + height; }
}
