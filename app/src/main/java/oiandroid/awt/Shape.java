package oiandroid.awt;

import oiandroid.awt.geom.AffineTransform;
import oiandroid.awt.geom.PathIterator;

public interface Shape {
    Rectangle getBounds();
    PathIterator getPathIterator(AffineTransform t);
    /** The same with its curves as short lines, no further off than this. */
    PathIterator getPathIterator(AffineTransform t, double flatness);
}
