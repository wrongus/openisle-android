package oiandroid.imageio;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import oiandroid.awt.Platform;
import oiandroid.awt.image.BufferedImage;

public final class ImageIO {
    private ImageIO() { }

    public static BufferedImage read(File f) throws IOException {
        try (InputStream in = new BufferedInputStream(new FileInputStream(f))) { return read(in); }
    }
    public static BufferedImage read(InputStream in) throws IOException { return Platform.Current.get().decode(in); }

    public static boolean write(BufferedImage im, String format, File to) throws IOException {
        if (!format.equals("png")) return false;
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(to))) { Platform.Current.get().encodePng(im, out); }
        return true;
    }
}
