package oiandroid.awt;

import oiandroid.awt.image.ImageObserver;

public abstract class Image {
    public static final int SCALE_DEFAULT = 1, SCALE_FAST = 2, SCALE_SMOOTH = 4, SCALE_AREA_AVERAGING = 16;
    public abstract int getWidth(ImageObserver o);
    public abstract int getHeight(ImageObserver o);
    public abstract Image getScaledInstance(int width, int height, int how);
    public abstract Graphics getGraphics();
    public void flush() { }
}
