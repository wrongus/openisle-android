package oiandroid.awt;

import java.util.Arrays;
import oiandroid.awt.geom.Path2D;

public class Polygon extends Path2D.Made {
    public int[] xpoints, ypoints;
    public int npoints;

    public Polygon() { this(new int[4], new int[4], 0); }
    public Polygon(int[] x, int[] y, int n) { xpoints = Arrays.copyOf(x, n); ypoints = Arrays.copyOf(y, n); npoints = n; }

    public void addPoint(int x, int y) {
        if (npoints == xpoints.length) { xpoints = Arrays.copyOf(xpoints, npoints * 2 + 4); ypoints = Arrays.copyOf(ypoints, npoints * 2 + 4); }
        xpoints[npoints] = x;
        ypoints[npoints++] = y;
    }
    public void translate(int dx, int dy) { for (int i = 0; i < npoints; i++) { xpoints[i] += dx; ypoints[i] += dy; } }

    @Override protected int rule() { return Path2D.WIND_EVEN_ODD; }
    @Override protected void make(Path2D p) {
        for (int i = 0; i < npoints; i++) if (i == 0) p.moveTo(xpoints[i], ypoints[i]); else p.lineTo(xpoints[i], ypoints[i]);
        if (npoints > 0) p.closePath();
    }
}
