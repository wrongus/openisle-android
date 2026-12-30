package oiandroid.awt;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import oiandroid.awt.geom.Path2D;
import oiandroid.awt.image.BufferedImage;

/** What the pictures and letters of this package need from the system. Android's is in oiandroid.app.AndroidPlatform. */
public interface Platform {

    /** The outline of a line of text that starts at 0, 0 on its base line. */
    Path2D outline(String text, String family, int style, float size);

    float width(String text, String family, int style, float size);

    /** How far letters reach above and below the base line, and the space between lines; all above 0. */
    float[] metrics(String family, int style, float size);

    /** Null if it is no picture that can be read. */
    BufferedImage decode(InputStream in) throws IOException;

    void encodePng(BufferedImage image, OutputStream out) throws IOException;

    /** Has to be set before anything is drawn. */
    final class Current {
        private static volatile Platform platform;

        private Current() {
        }

        public static void set(Platform p) {
            platform = p;
        }

        public static Platform get() {
            if (platform == null) throw new IllegalStateException("No platform yet");
            return platform;
        }
    }
}
