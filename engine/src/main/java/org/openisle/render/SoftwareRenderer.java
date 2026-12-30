package org.openisle.render;

import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import org.openisle.format.LndFile;
import org.openisle.format.LndFile.Block;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.world.Scene;
import org.openisle.world.Terrain;
import org.openisle.format.SkyFiles;

/** Multithreaded CPU renderer. Needs nothing beyond Java itself. */
public final class SoftwareRenderer implements Renderer {
    private static final int V = LndFile.VERTS, BAND = 16, F = 12; // F = floats per triangle
    static final float NEAR = 0.25f, FOG_START = 1500, FOG_END = 6500;
    static final int HAZE = 0xBFD3E2;

    private float[] depth = new float[0];          // 1 / view distance; 0 = empty
    private float[][] tris = new float[0][];       // per triangle: 3 corners, top, bottom, detail level
    private float[][] attrs = new float[0][];       // per triangle: planes for 1/w, u/w, v/w, light/w
    private int[] counts = new int[0];
    private final ModelPass models = new ModelPass();
    private final SparkPass sparks = new SparkPass();
    private float pixel;                           // how wide one pixel is, a metre away
    private float[] signs = new float[0];          // per visible placement: x, foot y, height, 1/w, kind

    @Override
    public void draw(Scene scene, boolean objects, Camera c, int[] px, int w, int h, View view, boolean lighting, float[] marker, float time) {
        Terrain t = scene.terrain;
        int n = t.land.blocks.length;
        if (depth.length != w * h) depth = new float[w * h];
        if (tris.length != n) {
            // Near clipping can turn one triangle into two, hence 1024 per block.
            tris = new float[n][];
            attrs = new float[n][];
            counts = new int[n];
        }
        pixel = (float) Math.tan(c.fov / 2) / (h / 2f);
        paint(scene);
        IntStream.range(0, n).parallel().forEach(i -> counts[i] = transform(t, i, c, w, h, view, lighting));
        int shown = objects ? project(t, scene.unknown, c, w, h) : 0;
        if (objects) {
            List<Scene.Instance> all = new java.util.ArrayList<>(scene.instances);
            all.addAll(scene.guides);
            if (scene.hand != null) all.add(scene.hand);
            models.prepare(all, c, w, h, lighting);
        }
        sparks.prepare(objects ? scene.sparks : null, c, w, h, tint);
        int[] order = nearest(t, c);               // so that ground behind other ground is hardly worked on
        int bands = (h + BAND - 1) / BAND;
        IntStream.range(0, bands).parallel().forEach(b -> {
            int y0 = b * BAND, y1 = Math.min(h, y0 + BAND);
            Arrays.fill(depth, y0 * w, y1 * w, 0f);
            for (int i : order) if (counts[i] > 0) raster(t, i, px, w, y0, y1, view);
            if (objects) models.raster(depth, px, w, y0, y1);
            stand(shown, px, w, y0, y1);
            finish(scene, c, px, w, h, y0, y1, marker, time);
            sparks.raster(depth, px, w, y0, y1);
        });
    }

    private static int[] nearest(Terrain t, Camera c) {
        Block[] b = t.land.blocks;
        double[] far = new double[b.length];
        for (int i = 0; i < b.length; i++) far[i] = Math.hypot((b[i].gridX + 0.5) * Terrain.BLOCK - c.x, (b[i].gridZ + 0.5) * Terrain.BLOCK - c.z);
        return IntStream.range(0, b.length).boxed().sorted(java.util.Comparator.comparingDouble(i -> far[i])).mapToInt(i -> i).toArray();
    }

    @Override
    public void drawRoom(List<Scene.Instance> things, Camera c, int[] px, int w, int h) {
        if (depth.length != w * h) depth = new float[w * h];
        models.prepare(things, c, w, h, true);
        IntStream.range(0, (h + BAND - 1) / BAND).parallel().forEach(b -> {
            int y0 = b * BAND, y1 = Math.min(h, y0 + BAND);
            Arrays.fill(depth, y0 * w, y1 * w, 0f);
            Arrays.fill(px, y0 * w, y1 * w, 0);
            models.raster(depth, px, w, y0, y1);
        });
    }

    /** Works out where to put the simple shapes that stand in for unknown models. */
    private int project(Terrain t, List<Placement> things, Camera c, int w, int h) {
        if (signs.length < things.size() * 5) signs = new float[things.size() * 5];
        float focal = h / 2f / (float) Math.tan(c.fov / 2);
        int n = 0;
        for (Placement p : things) {
            float dx = p.x - c.x, dy = t.heightAt(p.x, p.z) - c.y, dz = p.z - c.z;
            float vz = dx * c.fx + dy * c.fy + dz * c.fz;
            if (vz < 3) continue;
            float k = focal / vz, sx = w / 2f + (dx * c.rx + dz * c.rz) * k, sy = h / 2f - (dx * c.ux + dy * c.uy + dz * c.uz) * k;
            float tall = HEIGHTS[p.kind.ordinal()] * p.scale * k;
            if (tall < 0.7f || sx + tall < 0 || sx - tall > w || sy < 0 || sy - tall > h) continue;
            int o = n++ * 5;
            signs[o] = sx; signs[o + 1] = sy; signs[o + 2] = Math.max(2, tall); signs[o + 3] = 1 / vz; signs[o + 4] = p.kind.ordinal();
        }
        return n;
    }

    // In the order of MapScript.Kind.
    static final float[] HEIGHTS = {13, 11, 11, 3.5f, 2.5f, 16, 3};
    static final int[] COLOURS = {0x3E6B2A, 0xC98F5A, 0xE8E2D0, 0xE05B4B, 0xF2E3B3, 0xB04FC4, 0x8E9196};

    private void stand(int n, int[] px, int w, int y0, int y1) {
        for (int i = 0; i < n; i++) {
            int o = i * 5;
            float sx = signs[o], foot = signs[o + 1], tall = signs[o + 2], iw = signs[o + 3] * 1.004f;
            if (foot < y0 || foot - tall > y1) continue;
            Kind kind = Kind.values()[(int) signs[o + 4]];
            int base = COLOURS[kind.ordinal()];
            for (int y = Math.max(y0, (int) (foot - tall)); y < Math.min(y1, foot); y++) {
                float up = Math.max(0, Math.min(1, (foot - y) / tall)), half;
                int col = base;
                switch (kind) {
                    case TREE: half = up < 0.2f ? 0.05f : (1 - up) * 0.42f; if (up < 0.2f) col = 0x5A4028; break;
                    case BUILDING: case PLANNED: half = up < 0.55f ? 0.42f : (1 - up) * 1.15f; if (up >= 0.55f) col = scale(base, 170); break;
                    case OBJECT: half = 0.5f * (float) Math.sqrt(1 - up * up); break;
                    default: half = up > 0.7f ? 0.14f : 0.2f; break;
                }
                half = Math.max(0.5f, half * tall);
                int from = Math.max(0, Math.round(sx - half)), to = Math.min(w, Math.round(sx + half));
                for (int x = from, p = y * w + from; x < to; x++, p++) {
                    if (iw <= depth[p] || kind == Kind.PLANNED && (x + y & 1) == 0) continue; // planned: see-through
                    depth[p] = iw;
                    px[p] = scale(col, x < sx ? 256 : 200);
                }
            }
        }
    }

    /** Projects one block. Returns its number of visible triangles. */
    private int transform(Terrain t, int id, Camera c, int w, int h, View view, boolean lighting) {
        Block b = t.land.blocks[id];
        float focal = h / 2f / (float) Math.tan(c.fov / 2);
        float ox = b.gridX * Terrain.BLOCK - c.x, oz = b.gridZ * Terrain.BLOCK - c.z;
        float half = Terrain.BLOCK / 2, hy = (t.maxY[id] - t.minY[id]) / 2;
        float mx = ox + half, my = t.minY[id] + hy - c.y, mz = oz + half;
        float rad = (float) Math.sqrt(half * half * 2 + hy * hy);
        float vx = mx * c.rx + mz * c.rz, vy = mx * c.ux + my * c.uy + mz * c.uz, vz = mx * c.fx + my * c.fy + mz * c.fz;
        if (vz + rad < NEAR) return 0;
        float kx = w / 2f / focal, ky = h / 2f / focal;
        if (Math.abs(vx) - rad * (float) Math.sqrt(1 + kx * kx) > Math.max(0, vz) * kx) return 0;
        if (Math.abs(vy) - rad * (float) Math.sqrt(1 + ky * ky) > Math.max(0, vz) * ky) return 0;
        if (tris[id] == null) {
            tris[id] = new float[1024 * 9];
            attrs[id] = new float[1024 * F];
        }
        float[] cam = new float[V * V * 6];        // view x, y, z, texture u, v, light
        for (int x = 0, i = 0; x < V; x++) for (int z = 0; z < V; z++, i++) {
            float wx = ox + x * Terrain.CELL, wy = b.altitude[i] * Terrain.HEIGHT - c.y, wz = oz + z * Terrain.CELL;
            int o = i * 6;
            cam[o] = wx * c.rx + wz * c.rz;
            cam[o + 1] = wx * c.ux + wy * c.uy + wz * c.uz;
            cam[o + 2] = wx * c.fx + wy * c.fy + wz * c.fz;
            cam[o + 3] = x / 16f;
            cam[o + 4] = z / 16f;
            cam[o + 5] = view == View.ALTITUDE ? b.altitude[i] / 255f : lighting ? b.light[i] / 255f : 1f;
        }
        int count = 0;
        float[] poly = new float[4 * 6];
        int[] ix = new int[6];
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            int i = x * V + z, i10 = i + V, i01 = i + 1, i11 = i + V + 1;
            if (b.altitude[i] + b.altitude[i10] + b.altitude[i01] + b.altitude[i11] == 0) continue; // sea bed
            if (b.split(i)) {
                ix[0] = i; ix[1] = i01; ix[2] = i10; ix[3] = i10; ix[4] = i01; ix[5] = i11;
            } else {
                ix[0] = i; ix[1] = i01; ix[2] = i11; ix[3] = i; ix[4] = i11; ix[5] = i10;
            }
            for (int k = 0; k < 6; k += 3) {
                int np = 0;
                for (int e = 0; e < 3; e++) {
                    int p = ix[k + e] * 6, q = ix[k + (e + 1) % 3] * 6;
                    boolean in = cam[p + 2] >= NEAR, qin = cam[q + 2] >= NEAR;
                    if (in) System.arraycopy(cam, p, poly, np++ * 6, 6);
                    if (in != qin) {
                        float s = (NEAR - cam[p + 2]) / (cam[q + 2] - cam[p + 2]);
                        for (int a = 0; a < 6; a++) poly[np * 6 + a] = cam[p + a] + s * (cam[q + a] - cam[p + a]);
                        np++;
                    }
                }
                for (int f = 2; f < np; f++) if (emit(id, count, poly, f, focal, w, h)) count++;
            }
        }
        return count;
    }

    /** Stores a fan triangle as edge data plus attribute planes that are linear on screen. */
    private boolean emit(int id, int slot, float[] p, int f, float focal, int w, int h) {
        int b = (f - 1) * 6, c = f * 6;
        float ia = 1 / p[2], ib = 1 / p[b + 2], ic = 1 / p[c + 2];
        float ax = w / 2f + p[0] * focal * ia, ay = h / 2f - p[1] * focal * ia;
        float bx = w / 2f + p[b] * focal * ib, by = h / 2f - p[b + 1] * focal * ib;
        float cx = w / 2f + p[c] * focal * ic, cy = h / 2f - p[c + 1] * focal * ic;
        float area = (bx - ax) * (cy - ay) - (cx - ax) * (by - ay);
        if (area <= 0) return false;               // seen from below
        float top = Math.min(ay, Math.min(by, cy)), bottom = Math.max(ay, Math.max(by, cy));
        if (bottom < 0 || top >= h || Math.max(ax, Math.max(bx, cx)) < 0 || Math.min(ax, Math.min(bx, cx)) >= w) return false;
        float[] t = tris[id], a = attrs[id];
        int o = slot * 9, q = slot * F;
        t[o] = ax; t[o + 1] = ay; t[o + 2] = bx; t[o + 3] = by; t[o + 4] = cx; t[o + 5] = cy;
        t[o + 6] = top; t[o + 7] = bottom;
        // Texture detail level: texels covered per pixel.
        float uv = Math.abs((p[b + 3] - p[3]) * (p[c + 4] - p[4]) - (p[c + 3] - p[3]) * (p[b + 4] - p[4])) * Terrain.TEX * Terrain.TEX;
        t[o + 8] = Math.max(0, Math.min(6, Math.round(0.5f * (float) (Math.log(uv / area) / Math.log(2)))));
        plane(a, q, ax, ay, bx, by, cx, cy, area, ia, ib, ic);
        plane(a, q + 3, ax, ay, bx, by, cx, cy, area, p[3] * ia, p[b + 3] * ib, p[c + 3] * ic);
        plane(a, q + 6, ax, ay, bx, by, cx, cy, area, p[4] * ia, p[b + 4] * ib, p[c + 4] * ic);
        plane(a, q + 9, ax, ay, bx, by, cx, cy, area, p[5] * ia, p[b + 5] * ib, p[c + 5] * ic);
        return true;
    }

    /** value(x, y) = out[0] + (x - ax) * out[1] + (y - ay) * out[2] */
    static void plane(float[] out, int o, float ax, float ay, float bx, float by, float cx, float cy,
                              float area, float va, float vb, float vc) {
        float d1 = vb - va, d2 = vc - va;
        out[o] = va;
        out[o + 1] = (d1 * (cy - ay) - d2 * (by - ay)) / area;
        out[o + 2] = (d2 * (bx - ax) - d1 * (cx - ax)) / area;
    }

    private void raster(Terrain t, int id, int[] px, int w, int y0, int y1, View view) {
        float[] tr = tris[id], at = attrs[id];
        int[][] tex = t.textures[id];
        int[] tint = t.countryTint[id];
        for (int n = 0, count = counts[id]; n < count; n++) {
            int o = n * 9, q = n * F;
            if (tr[o + 7] < y0 || tr[o + 6] > y1) continue;
            float ax = tr[o], ay = tr[o + 1], bx = tr[o + 2], by = tr[o + 3], cx = tr[o + 4], cy = tr[o + 5];
            int level = (int) tr[o + 8], size = Terrain.TEX >> level, max = size - 1;
            int[] tx = tex[level];
            boolean near = level == 0 && view == View.GROUND;
            int from = Math.max(y0, (int) Math.ceil(tr[o + 6] - 0.5f)), to = Math.min(y1 - 1, (int) Math.floor(tr[o + 7] - 0.5f));
            for (int y = from; y <= to; y++) {
                float sy = y + 0.5f, l = Float.MAX_VALUE, r = -Float.MAX_VALUE;
                for (int e = 0; e < 3; e++) {      // where the edges cross this row
                    float x1 = e == 0 ? ax : e == 1 ? bx : cx, yy1 = e == 0 ? ay : e == 1 ? by : cy;
                    float x2 = e == 0 ? bx : e == 1 ? cx : ax, yy2 = e == 0 ? by : e == 1 ? cy : ay;
                    if (yy1 <= sy != yy2 <= sy) {
                        // Always walk an edge from its upper end, so neighbours agree and leave no cracks.
                        float s = yy1 < yy2 ? x1 + (sy - yy1) * (x2 - x1) / (yy2 - yy1) : x2 + (sy - yy2) * (x1 - x2) / (yy1 - yy2);
                        l = Math.min(l, s);
                        r = Math.max(r, s);
                    }
                }
                if (l > r) continue;
                int xa = Math.max(0, (int) Math.ceil(l - 0.5f)), xb = Math.min(w - 1, (int) Math.ceil(r - 0.5f) - 1);
                float dy = sy - ay, dx = xa + 0.5f - ax;
                float iw = at[q] + dx * at[q + 1] + dy * at[q + 2];
                float u = at[q + 3] + dx * at[q + 4] + dy * at[q + 5];
                float v = at[q + 6] + dx * at[q + 7] + dy * at[q + 8];
                float li = at[q + 9] + dx * at[q + 10] + dy * at[q + 11];
                for (int x = xa, i = y * w + xa; x <= xb; x++, i++) {
                    if (iw > depth[i]) {
                        depth[i] = iw;
                        float d = 1 / iw;
                        int light = Math.max(0, Math.min(256, (int) (li * d * 256)));
                        int col;
                        if (view == View.ALTITUDE) {
                            col = light * 0x010101 - (light >> 8) * 0x010101;
                            light = 256;
                        } else if (view == View.LAND_TYPES) {
                            int gx = Math.max(0, Math.min(16, (int) (u * d * 16 + 0.5f)));
                            int gz = Math.max(0, Math.min(16, (int) (v * d * 16 + 0.5f)));
                            col = tint[gx * V + gz];
                        } else {
                            col = sample(tx, size, max, u * d, v * d);
                        }
                        if (near && d < CLOSE) px[i] = lit(col, light * relief(t.relief, u * d, v * d, d) >> 8);
                        else px[i] = scale(col, light);
                    }
                    iw += at[q + 1]; u += at[q + 4]; v += at[q + 7]; li += at[q + 10];
                }
            }
        }
    }

    private static final float CLOSE = 420;
    /** How often the relief map repeats across a block of land: broad, then fine for when the ground is right under your nose. */
    private static final int BROAD = 8, FINE = 40;

    /** How much lighter or darker the ground's relief makes a point this far away; 256 = no change. */
    private int relief(short[][] map, float u, float v, float d) {
        float dots = d * pixel * 1.6f * Terrain.TEX / Terrain.BLOCK;     // blocks' worth of land in one pixel, by 256
        int k = sharp(map, u * BROAD, v * BROAD, dots * BROAD);
        if (dots * FINE < 24) k = k * (256 + (sharp(map, u * FINE, v * FINE, dots * FINE) - 256) * 3 / 4) >> 8;
        return k;
    }

    /** One value of the map, between the two copies of it nearest in size. */
    private static int sharp(short[][] map, float u, float v, float dots) {
        if (dots <= 1) return soft(map[0], 256, u, v);
        int l = Math.getExponent(dots);
        if (l >= 7) return 256;
        float part = dots / (1 << l) - 1;
        int a = soft(map[l], 256 >> l, u, v), b = soft(map[l + 1], 128 >> l, u, v);
        return a + (int) ((b - a) * part);
    }

    private static int soft(short[] m, int size, float u, float v) {
        int fu = (int) (u * size * 16) - 8, fv = (int) (v * size * 16) - 8, mask = size - 1, a = fu & 15, b = fv & 15;
        int x0 = (fu >> 4 & mask) * size, x1 = ((fu >> 4) + 1 & mask) * size, z0 = fv >> 4 & mask, z1 = z0 + 1 & mask;
        return ((m[x0 + z0] * (16 - b) + m[x0 + z1] * b) * (16 - a) + (m[x1 + z0] * (16 - b) + m[x1 + z1] * b) * a) >> 8;
    }

    /** A colour times a light that may be more than whole. */
    private static int lit(int c, int k) {
        return Math.min(255, (c >> 16 & 255) * k >> 8) << 16 | Math.min(255, (c >> 8 & 255) * k >> 8) << 8 | Math.min(255, (c & 255) * k >> 8);
    }

    private static int sample(int[] tx, int size, int max, float u, float v) {
        int fu = (int) (u * size * 256) - 128, fv = (int) (v * size * 256) - 128;
        int x = fu >> 8, z = fv >> 8, a = fu & 255, b = fv & 255;
        int x0 = Math.max(0, Math.min(max, x)), x1 = Math.max(0, Math.min(max, x + 1));
        int z0 = Math.max(0, Math.min(max, z)), z1 = Math.max(0, Math.min(max, z + 1));
        return mix(mix(tx[x0 * size + z0], tx[x0 * size + z1], b), mix(tx[x1 * size + z0], tx[x1 * size + z1], b), a);
    }

    /** Blend from p to q, k = 0..256. */
    static int mix(int p, int q, int k) {
        int j = 256 - k;
        return ((p & 0xFF00FF) * j + (q & 0xFF00FF) * k >>> 8 & 0xFF00FF) | ((p >> 8 & 255) * j + (q >> 8 & 255) * k & 0xFF00);
    }

    static int scale(int c, int k) {
        return ((c & 0xFF00FF) * k >>> 8 & 0xFF00FF) | ((c >> 8 & 255) * k & 0xFF00);
    }

    /** Sky, sea, haze and the hand marker. */
    int[] sky;                             // the painted sky as it is now
    private float[] mixed = {-1, 0, 0, 0};
    int haze = HAZE, sea = 0x1C5470;
    final int[] tint = {256, 256, 256};

    /** Mixes the sky, and the light that comes from it, for the hour. */
    void paint(Scene scene) {
        if (scene.sky == null) { sky = null; haze = HAZE; sea = 0x1C5470; Arrays.fill(tint, 256); return; }
        float[] k = scene.times(), now = {k[0], k[1], k[2], Math.round(scene.morals.sky * 100) / 100f};
        if (sky != null && Arrays.equals(now, mixed)) return;
        mixed = now;
        int from = now[3] < 1 ? 0 : 3;             // good into neither, or neither into evil
        float on = now[3] < 1 ? now[3] : now[3] - 1;
        double[] rim = new double[3], plain = new double[3]; // the colour low in the sky, and what it would be over any land
        int[] s = new int[SkyFiles.SIDE * SkyFiles.SIDE];
        for (int i = 0; i < s.length; i++) for (int shift = 16; shift >= 0; shift -= 8) {
            float v = 0;
            float usual = 0;
            for (int j = 0; j < 3; j++) if (k[j] > 0) {
                v += ((scene.sky.skies[from + j][i] >> shift & 255) * (1 - on) + (scene.sky.skies[from + 3 + j][i] >> shift & 255) * on) * k[j];
                usual += (scene.sky.skies[3 + j][i] >> shift & 255) * k[j];
            }
            if (i / SkyFiles.SIDE % 128 > 100) { rim[shift / 8] += v; plain[shift / 8] += usual; }
            s[i] |= (int) v << shift;
        }
        haze = blend(k, HAZE, 0xA07A70, 0x10141F);
        sea = blend(k, 0x1C5470, 0x3A3440, 0x0A1424);
        for (int c = 0; c < 3; c++) {              // haze is the colour of the sky behind it, and the sea takes some of it
            float by = (float) Math.max(0.25, Math.min(1.6, rim[c] / Math.max(1, plain[c])));
            haze = haze & ~(255 << c * 8) | Math.min(255, (int) ((haze >> c * 8 & 255) * by)) << c * 8;
            sea = sea & ~(255 << c * 8) | Math.min(255, (int) ((sea >> c * 8 & 255) * (1 + by) / 2)) << c * 8;
        }
        int light = blend(k, 0xFFFFFF, 0xD29E88, 0x6A7CA6);
        for (int i = 0; i < 3; i++) { int v = light >> 16 - i * 8 & 255; tint[i] = v + (v >> 7); }
        sky = s;
    }

    private static int blend(float[] k, int... c) {
        int out = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            float v = 0;
            for (int j = 0; j < 3; j++) v += (c[j] >> shift & 255) * k[j];
            out |= (int) v << shift;
        }
        return out;
    }

    private int above(float dx, float dy, float dz) {
        float round = (float) (Math.atan2(dx, dz) / Math.PI), up = (float) (Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)) / Math.PI * 2);
        if (round < 0) round += 2;
        int half = SkyFiles.SIDE / 2;
        float u = round * SkyFiles.SIDE - 0.5f, v = (1 - Math.max(0, up)) * (half - 1);
        int i = (int) Math.floor(u), j = Math.min(half - 2, (int) v), a = Math.round((u - i) * 256), b = Math.round((v - j) * 256);
        return mix(mix(dot(i, j), dot(i + 1, j), a), mix(dot(i, j + 1), dot(i + 1, j + 1), a), b);
    }

    private int dot(int i, int j) {
        i = i + 512 & 511;
        return sky[(j + (i >= 256 ? 128 : 0)) * 256 + (i & 255)];
    }

    private void finish(Scene scene, Camera c, int[] px, int w, int h, int y0, int y1, float[] marker, float time) {
        float s = (float) Math.tan(c.fov / 2) / (h / 2f);
        for (int y = y0; y < y1; y++) {
            float b = (h / 2f - y - 0.5f) * s, dy = c.fy + c.uy * b;
            float sea = (Terrain.SEA - c.y) / dy;  // view distance at which this row meets the sea
            boolean hits = sea > 0 && sea < 60000;
            for (int x = 0, i = y * w; x < w; x++, i++) {
                float a = (x + 0.5f - w / 2f) * s;
                float dist = depth[i] > 0 ? 1 / depth[i] : Float.MAX_VALUE;
                float dx = c.fx + c.rx * a + c.ux * b, dz = c.fz + c.rz * a + c.uz * b;
                int col = px[i];
                if (hits && sea < dist) {
                    float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                    float steep = Math.abs(dy) / len;
                    float wx = c.x + dx * sea, wz = c.z + dz * sea;
                    float calm = 1 / (1 + sea * 0.0015f);
                    float wave = ((float) Math.sin(wx * 0.11f + time * 1.1f) + (float) Math.sin(wz * 0.13f - wx * 0.05f + time * 0.8f)
                            + (float) Math.sin((wx + wz) * 0.041f - time * 0.6f)) * calm;
                    int water = mix(this.sea, haze, (int) (200 * (1 - steep) * (1 - steep) * (1 - steep)));
                    water = scale(water, Math.max(0, Math.min(256, 236 + (int) (wave * 7))));
                    int alpha = 256;
                    if (dist < Float.MAX_VALUE) alpha = Math.min(256, 110 + (int) ((dist - sea) * len * 5));
                    col = alpha == 256 ? water : mix(col, water, alpha);
                    dist = sea;
                } else if (dist == Float.MAX_VALUE) {
                    float up = dy / (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (sky != null) { px[i] = mix(haze, above(dx, dy, dz), (int) (256 * Math.min(1, Math.max(0, up) * 14))); continue; }
                    px[i] = mix(HAZE, 0x3F78B5, (int) (256 * Math.min(1, Math.max(0, up) * 1.7f)));
                    continue;
                }
                if (marker != null) {
                    float gx = c.x + dx * dist - marker[0], gz = c.z + dz * dist - marker[2], g = gx * gx + gz * gz;
                    float ring = 1 - Math.abs((float) Math.sqrt(g) - 12) / 1.8f;
                    if (ring > 0) col = mix(col, 0xFFF3C4, (int) (ring * 200));
                }
                if (tint[0] != 256 || tint[2] != 256) col = (col >> 16 & 255) * tint[0] >> 8 << 16 | (col >> 8 & 255) * tint[1] >> 8 << 8 | (col & 255) * tint[2] >> 8;
                float fog = scene.clear ? 0 : (dist - FOG_START) / (FOG_END - FOG_START);
                px[i] = fog <= 0 ? col : mix(col, haze, (int) (256 * Math.min(1, fog)));
            }
        }
    }
}
