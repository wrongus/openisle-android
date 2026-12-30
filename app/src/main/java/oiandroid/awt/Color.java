package oiandroid.awt;

public final class Color implements Paint {
    public static final Color WHITE = new Color(255, 255, 255), BLACK = new Color(0, 0, 0), GRAY = new Color(128, 128, 128),
            LIGHT_GRAY = new Color(192, 192, 192), DARK_GRAY = new Color(64, 64, 64), RED = new Color(255, 0, 0), GREEN = new Color(0, 255, 0),
            BLUE = new Color(0, 0, 255), YELLOW = new Color(255, 255, 0), ORANGE = new Color(255, 200, 0), CYAN = new Color(0, 255, 255),
            MAGENTA = new Color(255, 0, 255), PINK = new Color(255, 175, 175);
    private final int value;

    public Color(int rgb) { value = rgb | 0xFF000000; }
    public Color(int argb, boolean alpha) { value = alpha ? argb : argb | 0xFF000000; }
    public Color(int r, int g, int b) { this(r, g, b, 255); }
    public Color(int r, int g, int b, int a) {
        if (((r | g | b | a) & ~255) != 0) throw new IllegalArgumentException("Colour out of range: " + r + " " + g + " " + b + " " + a);
        value = a << 24 | r << 16 | g << 8 | b;
    }
    public Color(float r, float g, float b) { this(r, g, b, 1); }
    public Color(float r, float g, float b, float a) { this((int) (r * 255 + 0.5), (int) (g * 255 + 0.5), (int) (b * 255 + 0.5), (int) (a * 255 + 0.5)); }

    public int getRGB() { return value; }
    public int getRed() { return value >> 16 & 255; }
    public int getGreen() { return value >> 8 & 255; }
    public int getBlue() { return value & 255; }
    public int getAlpha() { return value >>> 24; }

    private Color times(double k) { return new Color((int) Math.min(255, getRed() * k), (int) Math.min(255, getGreen() * k), (int) Math.min(255, getBlue() * k), getAlpha()); }
    public Color darker() { return times(0.7); }
    public Color brighter() { return times(1 / 0.7); }

    public static int HSBtoRGB(float hue, float saturation, float brightness) {
        int v = (int) (brightness * 255 + 0.5f);
        if (saturation == 0) return 0xFF000000 | v << 16 | v << 8 | v;
        float h = (hue - (float) Math.floor(hue)) * 6, f = h - (float) Math.floor(h);
        int p = (int) (brightness * (1 - saturation) * 255 + 0.5f), q = (int) (brightness * (1 - saturation * f) * 255 + 0.5f), t = (int) (brightness * (1 - saturation * (1 - f)) * 255 + 0.5f);
        switch ((int) h) {
            case 0: return 0xFF000000 | v << 16 | t << 8 | p;
            case 1: return 0xFF000000 | q << 16 | v << 8 | p;
            case 2: return 0xFF000000 | p << 16 | v << 8 | t;
            case 3: return 0xFF000000 | p << 16 | q << 8 | v;
            case 4: return 0xFF000000 | t << 16 | p << 8 | v;
            default: return 0xFF000000 | v << 16 | p << 8 | q;
        }
    }

    public static Color getHSBColor(float hue, float saturation, float brightness) { return new Color(HSBtoRGB(hue, saturation, brightness)); }

    public static float[] RGBtoHSB(int r, int g, int b, float[] to) {
        float[] out = to == null ? new float[3] : to;
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float d = max - min, h = 0;
        if (d > 0) h = r == max ? (g - b) / d : g == max ? 2 + (b - r) / d : 4 + (r - g) / d;
        out[0] = h / 6 < 0 ? h / 6 + 1 : h / 6;
        out[1] = max == 0 ? 0 : d / max;
        out[2] = max / 255f;
        return out;
    }

    @Override public int at(double x, double y) { return value; }
    @Override public boolean equals(Object o) { return o instanceof Color && ((Color) o).value == value; }
    @Override public int hashCode() { return value; }
}
