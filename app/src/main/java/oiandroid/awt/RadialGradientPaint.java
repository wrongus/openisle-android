package oiandroid.awt;

public final class RadialGradientPaint implements Paint {
    private final float x, y, r;
    private final float[] at;
    private final Color[] colours;

    public RadialGradientPaint(float cx, float cy, float radius, float[] fractions, Color[] colours) {
        x = cx; y = cy; r = radius;
        at = fractions.clone();
        this.colours = colours.clone();
    }

    @Override public int at(double px, double py) { return GradientPaint.along(at, colours, Math.sqrt((px - x) * (px - x) + (py - y) * (py - y)) / r); }
}
