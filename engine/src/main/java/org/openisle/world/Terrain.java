package org.openisle.world;

import java.util.stream.IntStream;
import org.openisle.format.LndFile;
import org.openisle.format.LndFile.Block;

/** An island ready to draw: geometry, height queries and baked ground textures. No rendering code here. */
public final class Terrain {
    public static final float CELL = 10f;              // world units per cell
    public static final float BLOCK = CELL * LndFile.CELLS;
    public static final float HEIGHT = 0.67f;          // world units per altitude step
    public static final float SEA = 0.8f;              // between seabed (altitude 0) and coastline (altitude 2)
    public static final int TEX = 256;
    private static final int V = LndFile.VERTS;

    public final LndFile land;
    /** [block][mip level][x * size + z], packed 0xRRGGBB. */
    public final int[][][] textures;
    /** The same, coloured by land type, for the debug view. */
    public final int[][] countryTint;
    public final float[] minY, maxY;
    public final float minX, minZ, maxX, maxZ;
    /** The relief map that shows on the ground close by: [size level][x * side + z], 256 = leaves the colour as it is. */
    public final short[][] relief;
    /** How often each block's shape has changed. */
    public final int[] changed;
    private final int[] lookup = new int[32 * 32];     // block index + 1

    public Terrain(LndFile land) {
        this.land = land;
        int n = land.blocks.length;
        textures = new int[n][][];
        countryTint = new int[n][V * V];
        changed = new int[n];
        minY = new float[n];
        maxY = new float[n];
        int x0 = 99, z0 = 99, x1 = 0, z1 = 0;
        for (int i = 0; i < n; i++) {
            Block b = land.blocks[i];
            lookup[b.gridX * 32 + b.gridZ] = i + 1;
            x0 = Math.min(x0, b.gridX); x1 = Math.max(x1, b.gridX + 1);
            z0 = Math.min(z0, b.gridZ); z1 = Math.max(z1, b.gridZ + 1);
            int lo = 255, hi = 0;
            for (int k = 0; k < V * V; k++) {
                lo = Math.min(lo, b.altitude[k]);
                hi = Math.max(hi, b.altitude[k]);
                countryTint[i][k] = java.awt.Color.HSBtoRGB(b.country(k) * 0.381966f, 0.6f, 0.9f) & 0xFFFFFF;
            }
            minY[i] = lo * HEIGHT;
            maxY[i] = hi * HEIGHT;
        }
        minX = x0 * BLOCK; maxX = x1 * BLOCK; minZ = z0 * BLOCK; maxZ = z1 * BLOCK;
        relief = relief(land.bump);
        IntStream.range(0, n).parallel().forEach(i -> textures[i] = mips(bake(land.blocks[i])));
    }

    /** Ground height in world units. Open sea returns 0. */
    public float heightAt(float x, float z) {
        int bx = (int) Math.floor(x / BLOCK), bz = (int) Math.floor(z / BLOCK);
        if (bx < 0 || bz < 0 || bx > 31 || bz > 31) return 0;
        int id = lookup[bx * 32 + bz];
        if (id == 0) return 0;
        Block b = land.blocks[id - 1];
        float cx = (x - bx * BLOCK) / CELL, cz = (z - bz * BLOCK) / CELL;
        int ix = Math.min(15, (int) cx), iz = Math.min(15, (int) cz);
        float u = cx - ix, v = cz - iz;
        int i = ix * V + iz;
        float h00 = b.altitude[i], h01 = b.altitude[i + 1], h10 = b.altitude[i + V], h11 = b.altitude[i + V + 1];
        float h;
        if (b.split(i)) {
            h = u + v <= 1 ? h00 + u * (h10 - h00) + v * (h01 - h00)
                           : h11 + (1 - u) * (h01 - h11) + (1 - v) * (h10 - h11);
        } else {
            h = u >= v ? h00 + u * (h10 - h00) + v * (h11 - h10)
                       : h00 + v * (h01 - h00) + u * (h11 - h01);
        }
        return h * HEIGHT;
    }

    /** The altitude of a corner of the land's cells, 0 out at sea. */
    public int altitude(int cx, int cz) {
        int bx = cx >> 4, bz = cz >> 4;
        if (bx < 0 || bz < 0 || bx > 31 || bz > 31 || lookup[bx * 32 + bz] == 0) return 0;
        return land.blocks[lookup[bx * 32 + bz] - 1].altitude[(cx & 15) * V + (cz & 15)];
    }

    /** Raises or lowers a corner, in every block that shares it. */
    public void raise(int cx, int cz, int to) {
        for (int k = 0; k < 4; k++) {
            int bx = (cx >> 4) - (k & 1), bz = (cz >> 4) - (k >> 1), x = cx - bx * 16, z = cz - bz * 16;
            if (x > 16 || z > 16 || bx < 0 || bz < 0 || bx > 31 || bz > 31 || lookup[bx * 32 + bz] == 0) continue;
            int id = lookup[bx * 32 + bz] - 1, i = x * V + z;
            if (land.blocks[id].altitude[i] == to) continue;
            land.blocks[id].altitude[i] = to;
            minY[id] = Math.min(minY[id], to * HEIGHT);
            maxY[id] = Math.max(maxY[id], to * HEIGHT);
            changed[id]++;
        }
    }

    /** Baked light at a point, 0..1. */
    public float lightAt(float x, float z) {
        int bx = (int) Math.floor(x / BLOCK), bz = (int) Math.floor(z / BLOCK);
        if (bx < 0 || bz < 0 || bx > 31 || bz > 31 || lookup[bx * 32 + bz] == 0) return 1;
        Block b = land.blocks[lookup[bx * 32 + bz] - 1];
        int ix = Math.min(16, Math.round((x - bx * BLOCK) / CELL)), iz = Math.min(16, Math.round((z - bz * BLOCK) / CELL));
        return b.light[ix * V + iz] / 255f;
    }

    /** First point where a ray meets ground or sea, or null. Direction must be unit length. */
    public float[] pick(float ox, float oy, float oz, float dx, float dy, float dz) {
        float prev = 0;
        for (float t = 1; t < 9000; t += Math.max(2f, t * 0.004f)) {
            if (below(ox + dx * t, oy + dy * t, oz + dz * t)) {
                float a = prev, b = t;
                for (int i = 0; i < 14; i++) {
                    float m = (a + b) / 2;
                    if (below(ox + dx * m, oy + dy * m, oz + dz * m)) b = m; else a = m;
                }
                return new float[] {ox + dx * b, oy + dy * b, oz + dz * b};
            }
            prev = t;
        }
        return null;
    }

    private boolean below(float x, float y, float z) { return y <= Math.max(SEA, heightAt(x, z)); }

    /**
     * Blends the ground materials for one block. Each corner's country picks two materials for the
     * local altitude (slightly disturbed by noise); the four corners are then blended together.
     */
    private int[] bake(Block b) {
        int[] out = new int[TEX * TEX];
        final int step = TEX / LndFile.CELLS;
        int[] corner = {0, V, 1, V + 1};
        float[] w = new float[4];
        for (int x = 0; x < TEX; x++) {
            int cx = x / step;
            float u = (x % step + 0.5f) / step;
            for (int z = 0; z < TEX; z++) {
                int cz = z / step;
                float v = (z % step + 0.5f) / step;
                int cell = cx * V + cz, texel = x * TEX + z;
                w[0] = (1 - u) * (1 - v); w[1] = u * (1 - v); w[2] = (1 - u) * v; w[3] = u * v;
                float alt = 0;
                for (int k = 0; k < 4; k++) alt += w[k] * b.altitude[cell + corner[k]];
                int a = Math.max(0, Math.min(255, (int) (alt + 0.5f * (land.noise[texel] & 255)))) * 3;
                float r = 0, g = 0, bl = 0;
                for (int k = 0; k < 4; k++) {
                    int[] table = land.countries[b.country(cell + corner[k])];
                    int m0 = land.materials[table[a]][texel], m1 = land.materials[table[a + 1]][texel];
                    float p = w[k] * table[a + 2] / 255f, q = w[k] - p;
                    r += (m0 >> 16) * p + (m1 >> 16) * q;
                    g += (m0 >> 8 & 255) * p + (m1 >> 8 & 255) * q;
                    bl += (m0 & 255) * p + (m1 & 255) * q;
                }
                out[texel] = (int) r << 16 | (int) g << 8 | (int) bl;
            }
        }
        return out;
    }

    private static short[][] relief(byte[] map) {
        float sum = 0;
        for (byte v : map) sum += v & 255;
        float mean = Math.max(1, sum / map.length);
        short[][] out = new short[9][];
        float[] at = new float[map.length];
        for (int i = 0; i < at.length; i++) at[i] = (map[i] & 255) / mean;
        for (int l = 0, s = TEX; l < out.length; l++, s /= 2) {
            out[l] = new short[s * s];
            for (int i = 0; i < s * s; i++) out[l][i] = (short) Math.max(90, Math.min(480, 256 + 256 * CONTRAST * (at[i] - 1)));
            if (s == 1) break;
            float[] next = new float[s * s / 4];
            for (int x = 0; x < s / 2; x++) for (int z = 0; z < s / 2; z++) next[x * s / 2 + z] = (at[x * 2 * s + z * 2] + at[x * 2 * s + z * 2 + 1] + at[(x * 2 + 1) * s + z * 2] + at[(x * 2 + 1) * s + z * 2 + 1]) / 4;
            at = next;
        }
        return out;
    }
    private static final float CONTRAST = 1.5f;    // ours, by eye

    private static int[][] mips(int[] base) {
        int[][] m = new int[7][];
        m[0] = base;
        for (int l = 1, s = TEX / 2; l < m.length; l++, s /= 2) {
            m[l] = new int[s * s];
            int[] p = m[l - 1];
            for (int x = 0; x < s; x++) for (int z = 0; z < s; z++) {
                int i = x * 2 * s * 2 + z * 2;
                int a = p[i], b = p[i + 1], c = p[i + s * 2], d = p[i + s * 2 + 1];
                int rb = ((a & 0xFF00FF) + (b & 0xFF00FF) + (c & 0xFF00FF) + (d & 0xFF00FF)) >> 2 & 0xFF00FF;
                int g = ((a & 0xFF00) + (b & 0xFF00) + (c & 0xFF00) + (d & 0xFF00)) >> 2 & 0xFF00;
                m[l][x * s + z] = rb | g;
            }
        }
        return m;
    }
}
