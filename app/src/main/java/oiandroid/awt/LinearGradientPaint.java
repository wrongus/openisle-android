package oiandroid.awt;

public final class LinearGradientPaint implements Paint {
    private final float x, y, dx, dy;
    private final float[] at;
    private final Color[] colours;

    public LinearGradientPaint(float x1, float y1, float x2, float y2, float[] fractions, Color[] colours) {
        x = x1; y = y1; dx = x2 - x1; dy = y2 - y1;
        at = fractions.clone();
        this.colours = colours.clone();
    }

    @Override public int at(double px, double py) { return GradientPaint.along(at, colours, ((px - x) * dx + (py - y) * dy) / Math.max(1e-9, dx * dx + dy * dy)); }
}
