package oiandroid.awt;

/** Drawing over what is there. The game uses no other kind. */
public final class AlphaComposite implements Composite {
    public static final int SRC_OVER = 3;
    public static final AlphaComposite SrcOver = new AlphaComposite(1);
    private final float alpha;

    private AlphaComposite(float alpha) { this.alpha = alpha; }

    public static AlphaComposite getInstance(int rule) { return getInstance(rule, 1); }
    public static AlphaComposite getInstance(int rule, float alpha) {
        if (rule != SRC_OVER) throw new UnsupportedOperationException("Composite rule " + rule);
        return new AlphaComposite(Math.max(0, Math.min(1, alpha)));
    }

    public float getAlpha() { return alpha; }
    public int getRule() { return SRC_OVER; }
}
