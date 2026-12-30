package org.openisle.temple;

import java.util.Arrays;
import org.openisle.format.LndFile;
import org.openisle.format.LndFile.Block;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ModelArchive.Part;
import org.openisle.format.ModelArchive.Texture;
import org.openisle.world.Terrain;

/** The whole land in miniature, for the pool in the World Room. North is away from the entrance. */
final class Relief {
    private static final int V = LndFile.VERTS, STEP = 2, GROUP = 12;
    final Model model = new Model();
    private float midX, midZ, k;
    private final Terrain terrain;

    Relief(Terrain t, float radius) {
        terrain = t;
        Block[] b = t.land.blocks;
        midX = (t.minX + t.maxX) / 2;
        midZ = (t.minZ + t.maxZ) / 2;
        float far = 1;
        for (Block q : b) for (int i = 0; i < V * V; i++) if (q.altitude[i] > 2) {
            far = Math.max(far, (float) Math.hypot(q.gridX * Terrain.BLOCK + i / V * Terrain.CELL - midX, q.gridZ * Terrain.BLOCK + i % V * Terrain.CELL - midZ));
        }
        k = radius / far;
        int across = Math.max(1, Math.round(Math.max(t.maxX - t.minX, t.maxZ - t.minZ) / Terrain.BLOCK));
        int level = 0;
        while (level < 6 && across * (Terrain.TEX >> level) > 1024) level++;
        int size = Terrain.TEX >> level;
        int[] px = new int[1024 * 1024];
        for (int i = 0; i < b.length; i++) {
            int gx = b[i].gridX - Math.round(t.minX / Terrain.BLOCK), gz = b[i].gridZ - Math.round(t.minZ / Terrain.BLOCK);
            for (int x = 0; x < size; x++) for (int z = 0; z < size; z++) {
                int c = t.textures[i][level][x * size + z], l = b[i].light[Math.round(x * 16f / size) * V + Math.round(z * 16f / size)] & 255;
                l = 70 + l * 185 / 255;
                px[(gz * size + z) * 1024 + gx * size + x] = 0xFF000000 | (c >> 16 & 255) * l / 255 << 16 | (c >> 8 & 255) * l / 255 << 8 | (c & 255) * l / 255;
            }
        }
        Texture skin = new Texture(1024, px);
        for (int from = 0; from < b.length; from += GROUP) model.parts.add(part(Arrays.copyOfRange(b, from, Math.min(b.length, from + GROUP)), skin, size));
        model.radius = radius * 1.5f;
        model.height = radius;
    }

    /** A god's border, drawn over the land; or null if there isn't one. */
    Model line(java.util.List<float[]> lines, int colour) {
        if (lines.isEmpty()) return null;
        Part p = new Part();
        int n = lines.size();
        p.detail = Part.NEAR | Part.MIDDLE | Part.FAR;
        p.colour = colour;
        p.light = true;
        p.pos = new float[n * 12];
        p.normal = new float[n * 12];
        p.uv = new float[n * 8];
        p.index = new int[n * 6];
        for (int i = 0; i < n; i++) {
            float[] s = lines.get(i);
            for (int e = 0; e < 4; e++) {
                float[] at = place(s[e / 2 * 2], s[e / 2 * 2 + 1]);
                int o = (i * 4 + e) * 3;
                p.pos[o] = at[0]; p.pos[o + 1] = at[1] + (e % 2 == 0 ? 0.05f : 0.5f); p.pos[o + 2] = at[2];
                p.normal[o + 1] = 1;
            }
            int[] q = {0, 2, 1, 1, 2, 3};
            for (int k = 0; k < 6; k++) p.index[i * 6 + k] = i * 4 + q[k];
        }
        Model m = new Model();
        m.parts.add(p);
        m.radius = model.radius;
        m.height = 0.3f;
        return m;
    }

    private Part part(Block[] some, Texture skin, int size) {
        Part p = new Part();
        int side = 16 / STEP + 1, n = some.length * side * side;
        p.detail = Part.NEAR | Part.MIDDLE | Part.FAR;
        p.texture = skin;
        p.lightMap = RoomView.PLAIN;
        p.pos = new float[n * 3];
        p.normal = new float[n * 3];
        p.uv = new float[n * 2];
        p.uv2 = new float[n * 2];
        int[] index = new int[some.length * (side - 1) * (side - 1) * 6];
        int v = 0, m = 0;
        for (Block b : some) {
            int first = v;
            for (int x = 0; x < side; x++) for (int z = 0; z < side; z++, v++) {
                float wx = b.gridX * Terrain.BLOCK + x * STEP * Terrain.CELL, wz = b.gridZ * Terrain.BLOCK + z * STEP * Terrain.CELL;
                float[] at = place(wx, wz);
                p.pos[v * 3] = at[0];
                p.pos[v * 3 + 1] = b.altitude[x * STEP * V + z * STEP] * Terrain.HEIGHT * k * 1.6f;
                p.pos[v * 3 + 2] = at[2];
                p.normal[v * 3 + 1] = 1;
                p.uv[v * 2] = (wx - terrain.minX) / Terrain.BLOCK * size / 1024;
                p.uv[v * 2 + 1] = (wz - terrain.minZ) / Terrain.BLOCK * size / 1024;
            }
            for (int x = 0; x + 1 < side; x++) for (int z = 0; z + 1 < side; z++) {
                int a = first + x * side + z, c = a + side;
                if (p.pos[a * 3 + 1] + p.pos[a * 3 + 4] + p.pos[c * 3 + 1] + p.pos[c * 3 + 4] == 0) continue; // sea bed
                for (int i : new int[] {a, a + 1, c, c, a + 1, c + 1}) index[m++] = i;
            }
        }
        p.index = Arrays.copyOf(index, m);
        return p;
    }

    /** Where a place in the world is on the map, before the map itself is put anywhere. */
    float[] place(float x, float z) {
        return new float[] {-(x - midX) * k, Math.max(0, terrain.heightAt(x, z)) * k * 1.6f, -(z - midZ) * k};
    }

    /** The place in the world at this point of the map. */
    float[] world(float mapX, float mapZ) { return new float[] {midX - mapX / k, midZ - mapZ / k}; }
}
