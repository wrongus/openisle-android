package org.openisle.world;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.PriorityQueue;
import org.openisle.format.MapScript.Kind;
import org.openisle.world.Scene.Instance;

/** Route finding for something large: a 5 m grid over dry, not too steep ground, around buildings. */
public final class Paths {
    private static final float C = 5;
    private static final float STEEP = 1.6f;   // creatures scramble up slopes villagers avoid, but prefer not to
    private final Terrain terrain;
    private final int w, h;
    private final float x0, z0;
    private final float[] high;
    private final boolean[] blocked;
    private final float[] cost;
    private final int[] from, seen;
    private int run;

    public Paths(Scene scene) {
        terrain = scene.terrain;
        x0 = terrain.minX;
        z0 = terrain.minZ;
        w = (int) ((terrain.maxX - x0) / C);
        h = (int) ((terrain.maxZ - z0) / C);
        high = new float[w * h];
        blocked = new boolean[w * h];
        cost = new float[w * h];
        from = new int[w * h];
        seen = new int[w * h];
        for (int x = 0; x < w; x++) for (int z = 0; z < h; z++) {
            float y = terrain.heightAt(wx(x), wz(z));
            high[x * h + z] = y;
            blocked[x * h + z] = y < Terrain.SEA + 0.3f;
        }
        for (Instance i : scene.instances) {
            if (i.placement.kind != Kind.BUILDING) continue;
            float r = i.model.base > 0 ? i.model.base * i.scale : Math.min(9, i.model.radius * i.scale * 0.8f) + 1;
            for (int x = cx(i.x - r); x <= cx(i.x + r); x++) for (int z = cz(i.z - r); z <= cz(i.z + r); z++) {
                if (in(x, z) && Math.hypot(wx(x) - i.x, wz(z) - i.z) < r) blocked[x * h + z] = true;
            }
        }
    }

    /** A new building stands in the way. */
    void block(Instance i) {
        float r = Math.min(9, i.model.radius * i.scale * 0.8f) + 1;
        for (int x = cx(i.x - r); x <= cx(i.x + r); x++) for (int z = cz(i.z - r); z <= cz(i.z + r); z++) if (in(x, z) && Math.hypot(wx(x) - i.x, wz(z) - i.z) < r) blocked[x * h + z] = true;
    }

    /** Something small in the way. */
    void block(float px, float pz, float r) {
        for (int x = cx(px - r); x <= cx(px + r); x++) for (int z = cz(pz - r); z <= cz(pz + r); z++) if (in(x, z) && Math.hypot(wx(x) - px, wz(z) - pz) < r) blocked[x * h + z] = true;
    }

    private float wx(int x) { return x0 + (x + 0.5f) * C; }
    private float wz(int z) { return z0 + (z + 0.5f) * C; }
    private int cx(float x) { return (int) Math.floor((x - x0) / C); }
    private int cz(float z) { return (int) Math.floor((z - z0) / C); }
    private boolean in(int x, int z) { return x >= 0 && z >= 0 && x < w && z < h; }

    /** Nearest open cell to a point, or -1. */
    private int open(float x, float z) {
        int a = cx(x), b = cz(z), best = -1;
        double d = 1e9;
        for (int r = 0; r < 12 && best < 0; r++) for (int i = a - r; i <= a + r; i++) for (int j = b - r; j <= b + r; j++) {
            if (Math.max(Math.abs(i - a), Math.abs(j - b)) != r || !in(i, j) || blocked[i * h + j]) continue;
            double q = Math.hypot(wx(i) - x, wz(j) - z);
            if (q < d) { d = q; best = i * h + j; }
        }
        return best;
    }

    /** The open place nearest a point, or null. */
    public float[] near(float x, float z) {
        int c = open(x, z);
        return c < 0 ? null : new float[] {wx(c / h), wz(c % h)};
    }

    /** Points to walk through, ending within reach of the goal, or null if there is no way there. */
    public Deque<float[]> route(float ax, float az, float bx, float bz, float reach) { return route(ax, az, bx, bz, reach, reach); }

    /** The same, but as near as can be got if the goal is walled in, so long as that is within so much of it. */
    public Deque<float[]> route(float ax, float az, float bx, float bz, float reach, float enough) {
        int s = open(ax, az), g = open(bx, bz);
        if (s < 0 || g < 0) return null;
        if (Math.hypot(wx(g / h) - bx, wz(g % h) - bz) > Math.max(enough, 8)) return null;
        run++;
        PriorityQueue<long[]> q = new PriorityQueue<>((p, r) -> Long.compare(p[0], r[0]));
        cost[s] = 0;
        from[s] = -1;
        seen[s] = run;
        q.add(new long[] {0, s});
        int gx = g / h, gz = g % h, tried = 0, best = -1;
        double near = enough;
        boolean settle = enough > reach;
        while (!q.isEmpty() && tried++ < 60000) {
            long[] top = q.poll();
            int c = (int) top[1], x = c / h, z = c % h;
            if (c == g) return trim(c);
            if (settle) {
                double d = Math.hypot(wx(x) - bx, wz(z) - bz);
                if (d < reach) return trim(c);
                if (d < near) { near = d; best = c; }
            }
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                int nx = x + dx, nz = z + dz;
                if (dx == 0 && dz == 0 || !in(nx, nz)) continue;
                int n = nx * h + nz;
                if (blocked[n] || dx != 0 && dz != 0 && (blocked[nx * h + z] || blocked[x * h + nz])) continue;
                float run2 = dx != 0 && dz != 0 ? C * 1.4142f : C, slope = Math.abs(high[n] - high[c]) / run2;
                if (slope > STEEP) continue;
                float k = cost[c] + run2 * (1 + 2.5f * slope + (slope > 0.8f ? 6 * slope : 0));
                if (seen[n] == run && cost[n] <= k) continue;
                seen[n] = run;
                cost[n] = k;
                from[n] = c;
                q.add(new long[] {(long) ((k + Math.hypot(nx - gx, nz - gz) * C) * 100), n});
            }
        }
        return best < 0 ? null : trim(best);
    }

    /** Drops points that a straight walk makes unnecessary. */
    private Deque<float[]> trim(int c) {
        Deque<Integer> cells = new ArrayDeque<>();
        for (; c >= 0; c = from[c]) cells.addFirst(c);
        int[] a = cells.stream().mapToInt(i -> i).toArray();
        Deque<float[]> out = new ArrayDeque<>();
        for (int i = 0; i < a.length - 1; ) {
            int j = Math.min(a.length - 1, i + 24);
            while (j > i + 1 && !straight(a[i], a[j])) j--;
            out.add(new float[] {wx(a[j] / h), wz(a[j] % h)});
            i = j;
        }
        return out;
    }

    private boolean straight(int a, int b) {
        float ax = wx(a / h), az = wz(a % h), bx = wx(b / h), bz = wz(b % h);
        int n = Math.max(1, (int) (Math.hypot(bx - ax, bz - az) / 2.5));
        float y = high[a];
        for (int i = 1; i <= n; i++) {
            float x = ax + (bx - ax) * i / n, z = az + (bz - az) * i / n, v = terrain.heightAt(x, z);
            if (blocked[cx(x) * h + cz(z)] || Math.abs(v - y) > 0.8f * 2.5f) return false;
            y = v;
        }
        return true;
    }

    /** A dry spot beside the sea that can be walked to, searching outwards; null if none is close. */
    public float[] shore(float x, float z) {
        int s = open(x, z);
        if (s < 0) return null;
        run++;
        int[] queue = new int[w * h];
        int head = 0, tail = 0;
        queue[tail++] = s;
        seen[s] = run;
        while (head < tail) {
            int c = queue[head++], a = c / h, b = c % h;
            for (int[] d : Arrays.asList(new int[] {1, 0}, new int[] {-1, 0}, new int[] {0, 1}, new int[] {0, -1})) {
                int nx = a + d[0], nz = b + d[1];
                if (!in(nx, nz)) continue;
                int n = nx * h + nz;
                if (high[n] < Terrain.SEA) return new float[] {wx(a), wz(b), d[0], d[1]};
                if (blocked[n] || seen[n] == run || Math.abs(high[n] - high[c]) / C > STEEP) continue;
                seen[n] = run;
                queue[tail++] = n;
            }
        }
        return null;
    }
}
