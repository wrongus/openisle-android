package oiandroid.awt;

public class FontMetrics {
    private final Font font;
    private final float[] m;

    FontMetrics(Font font) {
        this.font = font;
        m = Platform.Current.get().metrics(font.getName(), font.getStyle(), font.getSize2D());
    }

    public Font getFont() { return font; }
    public int getAscent() { return Math.round(m[0]); }
    public int getDescent() { return Math.round(m[1]); }
    public int getLeading() { return Math.round(m[2]); }
    public int getHeight() { return getAscent() + getDescent() + getLeading(); }
    public int stringWidth(String s) { return s.isEmpty() ? 0 : Math.round(Platform.Current.get().width(s, font.getName(), font.getStyle(), font.getSize2D())); }
    public int charWidth(char c) { return stringWidth(String.valueOf(c)); }
}
