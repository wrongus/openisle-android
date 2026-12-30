package oiandroid.awt.image;

import oiandroid.awt.Graphics2D;
import oiandroid.awt.Image;
import oiandroid.awt.Painter;

/** A picture in memory, one int for each dot. Its alpha is not multiplied in. */
public class BufferedImage extends Image implements RenderedImage {
    public static final int TYPE_INT_RGB = 1, TYPE_INT_ARGB = 2;
    private final int width, height, type, offset, stride;
    private final int[] px;
    private final WritableRaster raster;

    public BufferedImage(int width, int height, int type) {
        if (type != TYPE_INT_RGB && type != TYPE_INT_ARGB) throw new UnsupportedOperationException("Picture type " + type);
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("A picture of " + width + " x " + height);
        this.width = width; this.height = height; this.type = type;
        offset = 0;
        stride = width;
        px = new int[Math.multiplyExact(width, height)];
        raster = new WritableRaster(null, new DataBufferInt(px), 0, 0);
    }

    private BufferedImage(BufferedImage of, int x, int y, int w, int h) {
        if (x < 0 || y < 0 || w <= 0 || h <= 0 || x + w > of.width || y + h > of.height) throw new IllegalArgumentException("Outside the picture");
        width = w; height = h; type = of.type; px = of.px; stride = of.stride;
        offset = of.offset + y * stride + x;
        raster = new WritableRaster(of.raster, (DataBufferInt) of.raster.getDataBuffer(), of.raster.getSampleModelTranslateX() - x, of.raster.getSampleModelTranslateY() - y);
    }

    public int getWidth() { return width; }
    public int getHeight() { return height; }
    @Override public int getWidth(ImageObserver o) { return width; }
    @Override public int getHeight(ImageObserver o) { return height; }
    public int getType() { return type; }
    public WritableRaster getRaster() { return raster; }
    public BufferedImage getSubimage(int x, int y, int w, int h) { return new BufferedImage(this, x, y, w, h); }

    private int place(int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height) throw new ArrayIndexOutOfBoundsException("Coordinate out of bounds: " + x + ", " + y);
        return offset + y * stride + x;
    }
    public int getRGB(int x, int y) { int c = px[place(x, y)]; return type == TYPE_INT_RGB ? c | 0xFF000000 : c; }
    public void setRGB(int x, int y, int argb) { px[place(x, y)] = argb; }
    public int[] getRGB(int x, int y, int w, int h, int[] to, int at, int scan) {
        int[] out = to == null ? new int[at + h * scan] : to;
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) out[at + j * scan + i] = getRGB(x + i, y + j);
        return out;
    }
    public void setRGB(int x, int y, int w, int h, int[] from, int at, int scan) {
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) setRGB(x + i, y + j, from[at + j * scan + i]);
    }

    public Graphics2D createGraphics() { return new Painter(px, offset, stride, width, height, type == TYPE_INT_RGB); }
    @Override public Graphics2D getGraphics() { return createGraphics(); }

    /** Every dot of the new one is the average of what it covers. */
    @Override public BufferedImage getScaledInstance(int w, int h, int how) {
        BufferedImage out = new BufferedImage(w, h, type);
        double kx = (double) width / w, ky = (double) height / h;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            double x0 = x * kx, x1 = x0 + kx, y0 = y * ky, y1 = y0 + ky, a = 0, r = 0, g = 0, b = 0, all = 0;
            for (int j = (int) y0; j < y1 && j < height; j++) for (int i = (int) x0; i < x1 && i < width; i++) {
                double k = (Math.min(x1, i + 1) - Math.max(x0, i)) * (Math.min(y1, j + 1) - Math.max(y0, j));
                if (k <= 0) continue;
                int c = getRGB(i, j);
                double q = k * (c >>> 24);
                all += k; a += q; r += q * (c >> 16 & 255); g += q * (c >> 8 & 255); b += q * (c & 255);
            }
            if (a > 0) out.setRGB(x, y, (int) Math.round(a / all) << 24 | (int) Math.round(r / a) << 16 | (int) Math.round(g / a) << 8 | (int) Math.round(b / a));
        }
        return out;
    }
}
