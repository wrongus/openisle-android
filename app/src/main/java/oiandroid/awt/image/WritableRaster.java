package oiandroid.awt.image;

/** The dots of a picture, or of a part of one. */
public final class WritableRaster {
    private final WritableRaster parent;
    private final DataBufferInt data;
    private final int dx, dy;

    WritableRaster(WritableRaster parent, DataBufferInt data, int dx, int dy) { this.parent = parent; this.data = data; this.dx = dx; this.dy = dy; }

    public WritableRaster getParent() { return parent; }
    public DataBuffer getDataBuffer() { return data; }
    public int getSampleModelTranslateX() { return dx; }
    public int getSampleModelTranslateY() { return dy; }
}
