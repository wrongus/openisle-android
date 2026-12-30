package oiandroid.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import oiandroid.awt.Font;
import oiandroid.awt.Platform;
import oiandroid.awt.geom.Path2D;
import oiandroid.awt.image.BufferedImage;

/** Letters and picture files, from Android. */
final class AndroidPlatform implements Platform {

    private static Paint paint(String family, int style, float size) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        Typeface f = family.equals(Font.SERIF) ? Typeface.SERIF : family.equals(Font.MONOSPACED) ? Typeface.MONOSPACE : Typeface.SANS_SERIF;
        p.setTypeface(Typeface.create(f, (style & Font.BOLD) != 0 ? (style & Font.ITALIC) != 0 ? Typeface.BOLD_ITALIC : Typeface.BOLD : (style & Font.ITALIC) != 0 ? Typeface.ITALIC : Typeface.NORMAL));
        p.setTextSize(size);
        p.setHinting(Paint.HINTING_OFF);
        return p;
    }

    @Override
    public Path2D outline(String text, String family, int style, float size) {
        Path path = new Path();
        paint(family, style, size).getTextPath(text, 0, text.length(), 0, 0, path);
        Path2D out = new Path2D.Float();
        out.setWindingRule(Path2D.WIND_NON_ZERO);
        // Points as: how far along, x, y. Two at the same distance are the end of one line and the start of the next
        float[] at = path.approximate(0.1f);
        for (int i = 0; i < at.length; i += 3) {
            boolean moves = i == 0 || at[i] == at[i - 3] && (at[i + 1] != at[i - 2] || at[i + 2] != at[i - 1]);
            if (moves) {
                if (i > 0) out.closePath();
                out.moveTo(at[i + 1], at[i + 2]);
            } else out.lineTo(at[i + 1], at[i + 2]);
        }
        out.closePath();
        return out;
    }

    @Override
    public float width(String text, String family, int style, float size) { return paint(family, style, size).measureText(text); }

    @Override
    public float[] metrics(String family, int style, float size) {
        Paint.FontMetrics m = paint(family, style, size).getFontMetrics();
        return new float[] {-m.ascent, m.descent, m.leading};
    }

    @Override
    public BufferedImage decode(InputStream in) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        o.inPremultiplied = false;
        o.inScaled = false;
        Bitmap b = BitmapFactory.decodeStream(in, null, o);
        if (b == null) return null;
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        b.recycle();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        out.setRGB(0, 0, w, h, px, 0, w);
        return out;
    }

    @Override
    public void encodePng(BufferedImage im, OutputStream out) throws IOException {
        int w = im.getWidth(), h = im.getHeight();
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.setPremultiplied(false);
        b.setPixels(im.getRGB(0, 0, w, h, null, 0, w), 0, w, 0, 0, w, h);
        boolean done = b.compress(Bitmap.CompressFormat.PNG, 100, out);
        b.recycle();
        if (!done) throw new IOException("The picture could not be written");
    }
}
