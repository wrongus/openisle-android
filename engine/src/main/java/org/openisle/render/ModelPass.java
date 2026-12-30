package org.openisle.render;

import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import org.openisle.format.ModelArchive.Part;
import org.openisle.world.Scene.Instance;

/** Draws models into the software renderer's image and depth buffer. */
final class ModelPass {
    private static final int BATCH = 48, R = 27;   // instances per batch; floats per triangle
    private static final float NEAR = 0.4f;
    static final float SX = -0.45f, SY = 0.78f, SZ = 0.43f; // towards the sun

    private static final class Batch {
        float[] t = new float[R * 512];            // corners x6, top, bottom, planes for 1/w u/w v/w light/w, level, planes for light map u/w v/w
        Part[] part = new Part[512];
        boolean[] planned = new boolean[512];
        float[] fade = new float[512];
        float fading = 1;
        int n;
        float top, bottom;
        float[] v = new float[0];
        final float[] c = new float[3 * 8], cut = new float[4 * 8]; // corners: x, y, depth, light, u, v, light map u, v

        void grow() {
            t = Arrays.copyOf(t, t.length * 2);
            part = Arrays.copyOf(part, part.length * 2);
            planned = Arrays.copyOf(planned, planned.length * 2);
            fade = Arrays.copyOf(fade, fade.length * 2);
        }
    }

    private Batch[] batches = new Batch[0];
    private int used;

    void prepare(List<Instance> bare, Camera c, int w, int h, boolean lighting) {
        List<Instance> list = org.openisle.world.Scene.dressed(bare, c.x, c.y, c.z);
        used = (list.size() + BATCH - 1) / BATCH;
        if (batches.length < used) {
            int old = batches.length;
            batches = Arrays.copyOf(batches, used);
            for (int i = old; i < used; i++) batches[i] = new Batch();
        }
        IntStream.range(0, used).parallel().forEach(k -> {
            Batch b = batches[k];
            b.n = 0;
            b.top = Float.MAX_VALUE;
            b.bottom = -1;
            for (int i = k * BATCH; i < Math.min(list.size(), (k + 1) * BATCH); i++) if (!list.get(i).hidden) add(b, list.get(i), c, w, h, lighting);
        });
    }

    private void add(Batch b, Instance in, Camera c, int w, int h, boolean lighting) {
        float tan = (float) Math.tan(c.fov / 2), focal = h / 2f / tan;
        float ox = in.x - c.x, oy = in.y - c.y, oz = in.z - c.z, rad = in.model.radius * in.scale;
        float vx = ox * c.rx + oz * c.rz, vy = ox * c.ux + oy * c.uy + oz * c.uz, vz = ox * c.fx + oy * c.fy + oz * c.fz;
        if (vz + rad < NEAR) return;
        float kx = w / 2f / focal, ky = tan, d = Math.max(0, vz);
        if (Math.abs(vx) - rad * (1 + kx) > d * kx || Math.abs(vy) - rad * (1 + ky) > d * ky) return;
        float px = rad * focal / Math.max(NEAR, vz);
        if (px < 0.8f) return;
        int detail = px > 45 ? Part.NEAR : px > 14 ? Part.MIDDLE : Part.FAR;
        float[] m = in.m;
        float ambient = lighting ? 0.35f + 0.65f * in.light : 1;
        b.fading = in.fade;
        int[] skeleton = null;
        float[] bones = null;
        for (Part p : in.model.parts) {
            if ((p.detail & detail) == 0) continue;
            if (p.parents != null && p.parents != skeleton && px > 2) {
                skeleton = p.parents;
                bones = in.pose.bones(skeleton);
            }
            boolean posed = p.parents != null && bones != null;
            float[] pos = posed ? p.bonePos : p.pos, nor = posed ? p.boneNormal : p.normal;
            int nv = p.pos.length / 3;
            if (b.v.length < nv * 6) b.v = new float[nv * 12];
            float[] v = b.v;
            for (int i = 0; i < nv; i++) {
                float x = pos[i * 3], y = pos[i * 3 + 1], z = pos[i * 3 + 2];
                float nx = nor[i * 3], ny = nor[i * 3 + 1], nz = nor[i * 3 + 2];
                if (posed) {
                    int o = p.bone[i] * 12;
                    float ax = x, ay = y, az = z, bx = nx, by = ny, bz = nz;
                    x = ax * bones[o] + ay * bones[o + 3] + az * bones[o + 6] + bones[o + 9];
                    y = ax * bones[o + 1] + ay * bones[o + 4] + az * bones[o + 7] + bones[o + 10];
                    z = ax * bones[o + 2] + ay * bones[o + 5] + az * bones[o + 8] + bones[o + 11];
                    nx = bx * bones[o] + by * bones[o + 3] + bz * bones[o + 6];
                    ny = bx * bones[o + 1] + by * bones[o + 4] + bz * bones[o + 7];
                    nz = bx * bones[o + 2] + by * bones[o + 5] + bz * bones[o + 8];
                }
                x *= in.scale; y *= in.scale; z *= in.scale;
                float X = x * m[0] + y * m[3] + z * m[6] + ox, Y = x * m[1] + y * m[4] + z * m[7] + oy, Z = x * m[2] + y * m[5] + z * m[8] + oz;
                float depth = X * c.fx + Y * c.fy + Z * c.fz;
                float sun = (nx * m[0] + ny * m[3] + nz * m[6]) * SX + (nx * m[1] + ny * m[4] + nz * m[7]) * SY + (nx * m[2] + ny * m[5] + nz * m[8]) * SZ;
                float light = p.lightMap != null ? 1 : p.alphaCut > 0 && in.model.radius > 4 ? ambient * 0.95f : ambient * (0.62f + 0.38f * Math.max(0, sun));
                if (p.shade != null && lighting) light *= p.shade[i];
                float s = depth > NEAR ? focal / depth : 0;
                int o = i * 6;
                v[o + 4] = X * c.rx + Z * c.rz;
                v[o + 5] = X * c.ux + Y * c.uy + Z * c.uz;
                v[o] = w / 2f + v[o + 4] * s;
                v[o + 1] = h / 2f - v[o + 5] * s;
                v[o + 2] = depth;
                v[o + 3] = light;
            }
            for (int i = 0; i < p.index.length; i += 3) triangle(b, p, in.planned(), p.index[i], p.index[i + 1], p.index[i + 2], w, h, focal);
        }
    }

    private static void triangle(Batch b, Part p, boolean planned, int i, int j, int k, int w, int h, float focal) {
        float[] v = b.v;
        boolean x = v[i * 6 + 2] > NEAR, y = v[j * 6 + 2] > NEAR, z = v[k * 6 + 2] > NEAR;
        if (!x && !y && !z) return;
        corner(b, p, 0, i);
        corner(b, p, 1, j);
        corner(b, p, 2, k);
        if (x && y && z) { emit(b, p, planned, w, h); return; }
        // Reaches behind the camera: keep the part in front, working in view space.
        for (int e = 0; e < 3; e++) {
            int o = (e == 0 ? i : e == 1 ? j : k) * 6;
            b.c[e * 8] = v[o + 4];
            b.c[e * 8 + 1] = v[o + 5];
        }
        int n = 0;
        for (int e = 0; e < 3; e++) {
            int f = e * 8, g = (e + 1) % 3 * 8;
            boolean in = b.c[f + 2] > NEAR;
            if (in) System.arraycopy(b.c, f, b.cut, n++ * 8, 8);
            if (in == b.c[g + 2] > NEAR) continue;
            float s = (NEAR - b.c[f + 2]) / (b.c[g + 2] - b.c[f + 2]);
            for (int a = 0; a < 8; a++) b.cut[n * 8 + a] = b.c[f + a] + s * (b.c[g + a] - b.c[f + a]);
            n++;
        }
        for (int e = 0; e < n; e++) {
            float s = focal / b.cut[e * 8 + 2];
            b.cut[e * 8] = w / 2f + b.cut[e * 8] * s;
            b.cut[e * 8 + 1] = h / 2f - b.cut[e * 8 + 1] * s;
        }
        for (int e = 2; e < n; e++) {
            System.arraycopy(b.cut, 0, b.c, 0, 8);
            System.arraycopy(b.cut, (e - 1) * 8, b.c, 8, 16);
            emit(b, p, planned, w, h);
        }
    }

    private static void corner(Batch b, Part p, int at, int i) {
        System.arraycopy(b.v, i * 6, b.c, at * 8, 4);
        b.c[at * 8 + 4] = p.uv[i * 2];
        b.c[at * 8 + 5] = p.uv[i * 2 + 1];
        b.c[at * 8 + 6] = p.uv2 == null ? 0 : p.uv2[i * 2];
        b.c[at * 8 + 7] = p.uv2 == null ? 0 : p.uv2[i * 2 + 1];
    }

    /** Stores the triangle in b.c, already in screen space. */
    private static void emit(Batch b, Part p, boolean planned, int w, int h) {
        float[] c = b.c;
        float ax = c[0], ay = c[1], bx = c[8], by = c[9], cx = c[16], cy = c[17];
        float area = (bx - ax) * (cy - ay) - (cx - ax) * (by - ay);
        if (Math.abs(area) < 1e-4f) return;
        float top = Math.min(ay, Math.min(by, cy)), bottom = Math.max(ay, Math.max(by, cy));
        if (bottom < 0 || top >= h || Math.max(ax, Math.max(bx, cx)) < 0 || Math.min(ax, Math.min(bx, cx)) >= w) return;
        if (Math.ceil(top - 0.5f) > Math.floor(bottom - 0.5f)) return; // falls between pixel rows
        if (b.n == b.part.length) b.grow();
        float[] t = b.t;
        int o = b.n * R;
        t[o] = ax; t[o + 1] = ay; t[o + 2] = bx; t[o + 3] = by; t[o + 4] = cx; t[o + 5] = cy; t[o + 6] = top; t[o + 7] = bottom;
        float ia = 1 / c[2], ib = 1 / c[10], ic = 1 / c[18];
        SoftwareRenderer.plane(t, o + 8, ax, ay, bx, by, cx, cy, area, ia, ib, ic);
        for (int k = 0; k < (p.uv2 == null ? 3 : 5); k++) {
            int f = k == 0 ? 4 : k == 1 ? 5 : k == 2 ? 3 : k + 3; // u, v, light, then the light map's u, v
            SoftwareRenderer.plane(t, o + (k < 3 ? 11 + k * 3 : 12 + k * 3), ax, ay, bx, by, cx, cy, area, c[f] * ia, c[f + 8] * ib, c[f + 16] * ic);
        }
        if (p.texture != null) {
            float ua = c[4], va = c[5], ub = c[12], vb = c[13], uc = c[20], vc = c[21];
            float texels = Math.abs((ub - ua) * (vc - va) - (uc - ua) * (vb - va)) * p.texture.size * p.texture.size / Math.abs(area);
            float size = 0.5f * (float) (Math.log(texels + 1e-6) / Math.log(2));
            t[o + 20] = size < -0.3f ? -1 : Math.max(0, Math.min(p.texture.mips.length - 1, Math.round(size - 0.2f))); // -1: seen so close that the dots would show
        }
        b.part[b.n] = p;
        b.fade[b.n] = b.fading;
        b.planned[b.n++] = planned;
        b.top = Math.min(b.top, top);
        b.bottom = Math.max(b.bottom, bottom);
    }

    void raster(float[] depth, int[] px, int w, int y0, int y1) {
        for (int k = 0; k < used; k++) {
            Batch b = batches[k];
            if (b.n == 0 || b.bottom < y0 || b.top > y1) continue;
            for (int n = 0; n < b.n; n++) {
                int o = n * R;
                if (b.t[o + 7] >= y0 && b.t[o + 6] <= y1) fill(b.t, o, b.part[n], b.planned[n], b.fade[n], depth, px, w, y0, y1);
            }
        }
    }

    private static void fill(float[] t, int o, Part p, boolean planned, float fade, float[] depth, int[] px, int w, int y0, int y1) {
        boolean close = t[o + 20] < 0;
        int level = Math.max(0, (int) t[o + 20]), size = p.texture == null ? 0 : p.texture.size >> level, mask = size - 1;
        int[] tx = p.texture == null ? null : p.texture.mips[level];
        int cut = level == 0 ? p.alphaCut : Math.min(p.alphaCut, Math.max(70, 170 - level * 30)); // thin leaves fade in small copies
        int from = Math.max(y0, (int) Math.ceil(t[o + 6] - 0.5f)), to = Math.min(y1 - 1, (int) Math.floor(t[o + 7] - 0.5f));
        for (int y = from; y <= to; y++) {
            float sy = y + 0.5f, l = Float.MAX_VALUE, r = -Float.MAX_VALUE;
            for (int e = 0; e < 3; e++) {
                int f = o + e * 2, g = o + (e + 1) % 3 * 2;
                if (t[f + 1] > t[g + 1]) { int q = f; f = g; g = q; }
                float ya = t[f + 1], yb = t[g + 1];
                if (ya <= sy && yb > sy) {
                    float s = t[f] + (sy - ya) * (t[g] - t[f]) / (yb - ya);
                    l = Math.min(l, s);
                    r = Math.max(r, s);
                }
            }
            if (l > r) continue;
            int xa = Math.max(0, (int) Math.ceil(l - 0.5f)), xb = Math.min(w - 1, (int) Math.ceil(r - 0.5f) - 1);
            float dx = xa + 0.5f - t[o], dy = sy - t[o + 1];
            float iw = t[o + 8] + dx * t[o + 9] + dy * t[o + 10], u = t[o + 11] + dx * t[o + 12] + dy * t[o + 13];
            float v = t[o + 14] + dx * t[o + 15] + dy * t[o + 16], li = t[o + 17] + dx * t[o + 18] + dy * t[o + 19];
            if (p.lightMap != null) {
                float m = t[o + 21] + dx * t[o + 22] + dy * t[o + 23], n = t[o + 24] + dx * t[o + 25] + dy * t[o + 26];
                int[] lm = p.lightMap.mips[0];
                for (int x = xa, i = y * w + xa; x <= xb; x++, i++) {
                    if (iw > depth[i]) {
                        float d = 1 / iw;
                        int col = tx == null ? p.colour | 0xFF000000 : smooth(tx, size, mask, u * d, v * d);
                        if (tx == null || col >>> 24 >= cut) {
                            int lit = times(col, smooth(lm, 256, 255, m * d, n * d));
                            int see = p.blend && tx != null ? (col >>> 24) + (col >>> 31) : 256;
                            if (see > 250) depth[i] = iw;
                            px[i] = see == 256 ? lit : SoftwareRenderer.mix(px[i], lit, see);
                        }
                    }
                    iw += t[o + 9]; u += t[o + 12]; v += t[o + 15]; m += t[o + 22]; n += t[o + 25];
                }
                continue;
            }
            for (int x = xa, i = y * w + xa; x <= xb; x++, i++) {
                if (iw > depth[i] && !(planned && (x + y & 1) == 0)) {
                    float d = 1 / iw;
                    int col = p.colour;
                    if (close && tx != null) col = smooth(tx, size, mask, u * d, v * d);
                    else if (tx != null) col = tx[((int) Math.floor(v * d * size) & mask) * size + ((int) Math.floor(u * d * size) & mask)];
                    if (tx == null || col >>> 24 >= cut) {
                        int lit = SoftwareRenderer.scale(col & 0xFFFFFF, Math.max(0, Math.min(256, (int) (li * d * 256))));
                        int see = p.blend && tx != null ? Math.min(256, (int) (((col >>> 24) + (col >>> 31)) * fade)) : fade < 1 && !p.light ? (int) (fade * 256) : 256;
                        if (see > 100 && !p.light) depth[i] = iw;
                        px[i] = p.light ? SparkPass.add(px[i], lit, see) : see == 256 ? lit : SoftwareRenderer.mix(px[i], lit, see);
                    }
                }
                iw += t[o + 9]; u += t[o + 12]; v += t[o + 15]; li += t[o + 18];
            }
        }
    }

    /** Blends the four nearest texels, alpha included. */
    private static int smooth(int[] tx, int size, int mask, float u, float v) {
        int fu = (int) Math.floor(u * size * 16) - 8, fv = (int) Math.floor(v * size * 16) - 8, a = fu & 15, b = fv & 15;
        int x0 = fu >> 4 & mask, x1 = x0 + 1 & mask, y0 = (fv >> 4 & mask) * size, y1 = ((fv >> 4) + 1 & mask) * size;
        int p = tx[y0 + x0], q = tx[y0 + x1], r = tx[y1 + x0], s = tx[y1 + x1];
        int kp = (16 - a) * (16 - b), kq = a * (16 - b), kr = (16 - a) * b, ks = a * b; // sum to 256
        long lo = (p & 0xFF00FFL) * kp + (q & 0xFF00FFL) * kq + (r & 0xFF00FFL) * kr + (s & 0xFF00FFL) * ks;
        long hi = (p >>> 8 & 0xFF00FFL) * kp + (q >>> 8 & 0xFF00FFL) * kq + (r >>> 8 & 0xFF00FFL) * kr + (s >>> 8 & 0xFF00FFL) * ks;
        return (int) (lo >>> 8 & 0xFF00FF | hi & 0xFF00FF00L);
    }

    /** Colour times light, where half light leaves the colour as it is. */
    private static int times(int c, int l) {
        int r = (c >> 16 & 255) * (LIFT + (l >> 16 & 255)) >> 7, g = (c >> 8 & 255) * (LIFT + (l >> 8 & 255)) >> 7, b = (c & 255) * (LIFT + (l & 255)) >> 7;
        return Math.min(255, r) << 16 | Math.min(255, g) << 8 | Math.min(255, b);
    }
    private static final int LIFT = 22;            // screens now are darker than the ones this was painted for
}
