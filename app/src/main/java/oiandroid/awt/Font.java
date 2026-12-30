package oiandroid.awt;

public final class Font {
    public static final int PLAIN = 0, BOLD = 1, ITALIC = 2;
    public static final String DIALOG = "Dialog", SERIF = "Serif", SANS_SERIF = "SansSerif", MONOSPACED = "Monospaced";
    private final String name;
    private final int style;
    private final float size;

    public Font(String name, int style, int size) { this(name, style, (float) size); }
    private Font(String name, int style, float size) { this.name = name; this.style = style; this.size = size; }

    public String getName() { return name; }
    public int getStyle() { return style; }
    public int getSize() { return (int) (size + 0.5f); }
    public float getSize2D() { return size; }
    public Font deriveFont(float size) { return new Font(name, style, size); }
    public Font deriveFont(int style) { return new Font(name, style, size); }
    public Font deriveFont(int style, float size) { return new Font(name, style, size); }
}
