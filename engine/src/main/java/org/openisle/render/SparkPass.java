package org.openisle.render;

import java.util.List;
import org.openisle.world.Sparks;
import org.openisle.world.Sparks.Kind;
import org.openisle.world.Sparks.Spark;

/** Draws sparks over the finished picture, behind whatever is nearer than they are. */
final class SparkPass {
    static final int F = 10;               // x, y, radius, 1/distance for each end; how solid; top and bottom are worked out
    float[] at = new float[0];
    int[] look = new int[0];               // colour, kind and brightness, cell
    int n;
    byte[] shapes, flames;

    void prepare(Sparks s, Camera c, int w, int h, int[] tint) {
        n = 0;
        if (s == null) return;
        shapes = s.shapes;
        flames = s.flames;
        List<Spark> all = s.all;
        if (at.length < all.size() * F) { at = new float[all.size() * F * 2]; look = new int[all.size() * 6]; }
        float focal = h / 2f / (float) Math.tan(c.fov / 2);
        for (Spark p : all) {
            float a = p.now();
            if (a < 0.01f) continue;
            int o = n * F;
            if (p.kind == Kind.STREAK) {           // only the part in front of the camera
                float da = deep(p.x, p.y, p.z, c), db = deep(p.x2, p.y2, p.z2, c), k = (1 - da) / (db - da);
                if (da < 1 && db < 1) continue;
                float mx = p.x + (p.x2 - p.x) * k, my = p.y + (p.y2 - p.y) * k, mz = p.z + (p.z2 - p.z) * k;
                if (!(da < 1 ? put(mx, my, mz, p.size, c, focal, w, h, o) : put(p.x, p.y, p.z, p.size, c, focal, w, h, o))) continue;
                if (!(db < 1 ? put(mx, my, mz, p.size, c, focal, w, h, o + 4) : put(p.x2, p.y2, p.z2, p.size, c, focal, w, h, o + 4))) continue;
                clip(o, o + 4, w, h);
                clip(o + 4, o, w, h);
                at[o + 2] = Math.min(at[o + 2], h * 0.1f);
                at[o + 6] = Math.min(at[o + 6], h * 0.1f);
            } else if (!put(p.x, p.y, p.z, p.size, c, focal, w, h, o)) continue;
            float r = at[o + 2];
            if (r > h * 0.7f) { a *= h * 0.7f / r; if (r > h * 2) continue; }
            if (r < 0.6f) { a *= p.kind == Kind.STREAK ? r / 0.6f : r * r / 0.36f; at[o + 2] = 0.6f; if (p.kind == Kind.STREAK) at[o + 6] = Math.max(0.6f, at[o + 6]); if (a < 0.02f) continue; }
            float x0 = at[o], x1 = p.kind == Kind.STREAK ? at[o + 4] : x0, y0 = at[o + 1], y1 = p.kind == Kind.STREAK ? at[o + 5] : y0;
            if (Math.max(x0, x1) + r < 0 || Math.min(x0, x1) - r > w || Math.max(y0, y1) + r < 0 || Math.min(y0, y1) - r > h) continue;
            at[o + 8] = Math.min(1, a);
            int col = p.colour;
            if (!p.bright && tint != null) col = (col >> 16 & 255) * tint[0] >> 8 << 16 | (col >> 8 & 255) * tint[1] >> 8 << 8 | (col & 255) * tint[2] >> 8;
            look[n * 3] = col;
            look[n * 3 + 1] = p.kind.ordinal() * 2 + (p.bright ? 1 : 0);
            look[n * 3 + 2] = p.kind == Kind.FLAME ? (int) (p.age * 22 + p.seed) & 63 : p.kind == Kind.STAR ? (int) (p.age * 18 + p.seed) & 15 : 16 + (p.seed & 15);
            n++;
        }
    }

    /** Brings one end of a line in from far outside the picture. All four numbers run evenly along it on the screen. */
    private void clip(int end, int other, int w, int h) {
        for (int k = 0; k < 2; k++) {
            float size = k == 0 ? w : h, v = at[end + k], u = at[other + k], edge = v < -size ? -size : v > 2 * size ? 2 * size : v;
            if (edge == v || (u < edge) == (v < edge)) continue;
            float t = (edge - u) / (v - u);
            for (int i = 0; i < 4; i++) at[end + i] = at[other + i] + (at[end + i] - at[other + i]) * t;
        }
    }

    private static float deep(float x, float y, float z, Camera c) { return (x - c.x) * c.fx + (y - c.y) * c.fy + (z - c.z) * c.fz; }

    private boolean put(float x, float y, float z, float size, Camera c, float focal, int w, int h, int o) {
        x -= c.x; y -= c.y; z -= c.z;
        float deep = x * c.fx + y * c.fy + z * c.fz;
        if (deep < 0.5f) return false;
        float s = focal / deep;
        at[o] = w / 2f + (x * c.rx + z * c.rz) * s;
        at[o + 1] = h / 2f - (x * c.ux + y * c.uy + z * c.uz) * s;
        at[o + 2] = size * s;
        at[o + 3] = 1 / deep;
        return true;
    }

    void raster(float[] depth, int[] px, int w, int y0, int y1) {
        for (int i = 0; i < n; i++) {
            int o = i * F, how = look[i * 3 + 1];
            Kind k = Kind.values()[how >> 1];
            if (k == Kind.STREAK) streak(o, look[i * 3], (how & 1) == 1, depth, px, w, y0, y1);
            else spot(o, k, look[i * 3], (how & 1) == 1, look[i * 3 + 2], depth, px, w, y0, y1);
        }
    }

    private void spot(int o, Kind k, int col, boolean bright, int cell, float[] depth, int[] px, int w, int y0, int y1) {
        float cx = at[o], cy = at[o + 1], r = at[o + 2], iw = at[o + 3] * 1.0005f, a = at[o + 8];
        int from = Math.max(y0, (int) Math.ceil(cy - r - 0.5f)), to = Math.min(y1 - 1, (int) Math.floor(cy + r - 0.5f));
        int xa = Math.max(0, (int) Math.ceil(cx - r - 0.5f)), xb = Math.min(w - 1, (int) Math.floor(cx + r - 0.5f));
        if (r <= 0.61f) { from = to = (int) cy; xa = xb = (int) cx; if (from < y0 || to >= y1 || xa < 0 || xb >= w) return; }
        byte[] sheet = k == Kind.FLAME ? flames : k == Kind.DOT ? null : shapes;
        int ox = (cell & 7) * 32, oy = (cell >> 3) * 32;
        float ir = 1 / r;
        for (int y = from; y <= to; y++) {
            float dy = (y + 0.5f - cy) * ir;
            if (r > 28 && !bright) { broad(y, dy, xa, xb, cx, ir, sheet, ox, oy, iw, a, col, depth, px, w); continue; }
            for (int x = xa, i = y * w + xa; x <= xb; x++, i++) {
                if (iw <= depth[i]) continue;
                float dx = (x + 0.5f - cx) * ir, v;
                if (r <= 0.61f) v = 1;
                else if (sheet != null) {
                    float u = Math.max(0, Math.min(30.99f, (dx + 1) * 16 - 0.5f)), t = Math.max(0, Math.min(30.99f, (dy + 1) * 16 - 0.5f));
                    int iu = (int) u, it = (int) t, q = (oy + it) * 256 + ox + iu;
                    float fu = u - iu, ft = t - it;
                    v = (((sheet[q] & 255) * (1 - fu) + (sheet[q + 1] & 255) * fu) * (1 - ft) + ((sheet[q + 256] & 255) * (1 - fu) + (sheet[q + 257] & 255) * fu) * ft) / 255;
                } else {
                    float d = 1 - dx * dx - dy * dy;
                    if (d <= 0) continue;
                    v = bright ? d * d : Math.min(1, d * 2.5f);
                }
                if (v < 0.01f) continue;
                int c = col;
                if (k == Kind.FLAME) {             // red at its edges, yellow within
                    c = v < 0.4f ? SoftwareRenderer.mix(0xB02A08, col, (int) (v * 640)) : SoftwareRenderer.mix(col, 0xFFE68A, (int) (Math.min(1, (v - 0.4f) * 1.7f) * 256));
                    px[i] = SoftwareRenderer.mix(px[i], c, (int) (Math.min(1, v * 1.3f) * a * 256));
                    continue;
                }
                px[i] = bright ? add(px[i], c, (int) (v * a * 256)) : SoftwareRenderer.mix(px[i], c, (int) (v * a * 256));
            }
        }
    }

    /** A row of something large and soft, worked out for four dots at a time. */
    private static void broad(int y, float dy, int xa, int xb, float cx, float ir, byte[] sheet, int ox, int oy, float iw, float a, int col, float[] depth, int[] px, int w) {
        float t = Math.max(0, Math.min(30.99f, (dy + 1) * 16 - 0.5f)), ft = t - (int) t;
        int it = (int) t;
        for (int x = xa; x <= xb; x += 4) {
            float dx = (x + 2 - cx) * ir, v;
            if (sheet != null) {
                float u = Math.max(0, Math.min(30.99f, (dx + 1) * 16 - 0.5f)), fu = u - (int) u;
                int q = (oy + it) * 256 + ox + (int) u;
                v = (((sheet[q] & 255) * (1 - fu) + (sheet[q + 1] & 255) * fu) * (1 - ft) + ((sheet[q + 256] & 255) * (1 - fu) + (sheet[q + 257] & 255) * fu) * ft) / 255;
            } else v = Math.max(0, Math.min(1, (1 - dx * dx - dy * dy) * 2.5f));
            int k = (int) (v * a * 256);
            if (k < 3) continue;
            for (int i = y * w + x, e = y * w + Math.min(xb, x + 3); i <= e; i++) if (iw > depth[i]) px[i] = SoftwareRenderer.mix(px[i], col, k);
        }
    }

    private void streak(int o, int col, boolean bright, float[] depth, int[] px, int w, int y0, int y1) {
        float ax = at[o], ay = at[o + 1], ar = at[o + 2], ai = at[o + 3], bx = at[o + 4], by = at[o + 5], br = at[o + 6], bi = at[o + 7], a = at[o + 8];
        float r = Math.max(ar, br), dx = bx - ax, dy = by - ay, l = Math.max(1e-3f, dx * dx + dy * dy);
        if (l > 4e7f) return;
        int from = Math.max(y0, (int) (Math.min(ay, by) - r)), to = Math.min(y1 - 1, (int) (Math.max(ay, by) + r));
        for (int y = from; y <= to; y++) {
            float sy = y + 0.5f;
            // The part of this row the line can touch.
            float lo = Math.min(ax, bx) - r, hi = Math.max(ax, bx) + r;
            if (Math.abs(dy) > 0.5f) {
                float ta = Math.max(0, Math.min(1, (sy - r - ay) / dy)), tb = Math.max(0, Math.min(1, (sy + r - ay) / dy));
                lo = Math.min(ax + dx * ta, ax + dx * tb) - r;
                hi = Math.max(ax + dx * ta, ax + dx * tb) + r;
            }
            int xa = Math.max(0, (int) lo), xb = Math.min(w - 1, (int) hi);
            for (int x = xa, i = y * w + xa; x <= xb; x++, i++) {
                float ex = x + 0.5f - ax, ey = sy - ay, t = Math.max(0, Math.min(1, (ex * dx + ey * dy) / l));
                if (ai + (bi - ai) * t <= depth[i]) continue;
                ex -= dx * t; ey -= dy * t;
                float q = ar + (br - ar) * t, d = 1 - (ex * ex + ey * ey) / (q * q);
                if (d <= 0) continue;
                int v = (int) ((bright ? d * d : d) * a * 256);
                px[i] = bright ? add(px[i], d > 0.6f && (col & 255) > 0x90 ? SoftwareRenderer.mix(col, 0xFFFFFF, (int) ((d - 0.6f) * 500)) : col, v) : SoftwareRenderer.mix(px[i], col, v);
            }
        }
    }

    static int add(int a, int b, int k) {
        int r = a >> 16 & 255, g = a >> 8 & 255, l = a & 255; // never quite reaching white
        r += (b >> 16 & 255) * k * (255 - r) >> 16; g += (b >> 8 & 255) * k * (255 - g) >> 16; l += (b & 255) * k * (255 - l) >> 16;
        return r << 16 | g << 8 | l;
    }
}
