package oiandroid.awt;

import java.util.HashMap;
import java.util.Map;

public class RenderingHints extends HashMap<Object, Object> {
    public static final class Key {
        private final String name;
        Key(String name) { this.name = name; }
        @Override public String toString() { return name; }
    }

    public static final Key KEY_ANTIALIASING = new Key("antialiasing"), KEY_TEXT_ANTIALIASING = new Key("text antialiasing"), KEY_INTERPOLATION = new Key("interpolation"),
            KEY_FRACTIONALMETRICS = new Key("fractional metrics"), KEY_RENDERING = new Key("rendering"), KEY_STROKE_CONTROL = new Key("stroke control");
    public static final Object VALUE_ANTIALIAS_ON = "on", VALUE_ANTIALIAS_OFF = "off", VALUE_TEXT_ANTIALIAS_ON = "text on", VALUE_TEXT_ANTIALIAS_OFF = "text off",
            VALUE_INTERPOLATION_BILINEAR = "bilinear", VALUE_INTERPOLATION_NEAREST_NEIGHBOR = "nearest", VALUE_INTERPOLATION_BICUBIC = "bicubic",
            VALUE_FRACTIONALMETRICS_ON = "fractional", VALUE_RENDER_QUALITY = "quality", VALUE_STROKE_PURE = "pure";

    public RenderingHints(Map<Key, ?> from) { if (from != null) putAll(from); }
}
