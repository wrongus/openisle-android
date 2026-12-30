package org.openisle.hand;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shapes drawn on the land with the hand, no button held: first a spiral, clockwise for miracles and the other way for
 * the creature's, then the miracle's own. The shapes are the ones players know from pictures and descriptions of the
 * game; how they are recognised is ours.
 */
public final class Gestures {
    private static final int N = 48;
    private static final float ROUND = 9.2f;       // radians: about one and a half turns make a spiral
    private static final Map<String, float[][]> SHAPES = new LinkedHashMap<>();

    static {
        shape("LIGHTNING_BOLT", 0, 0, 0, 1, 0.8f, 1, 0.8f, 0);                     // a U
        shape("STORM", 0, 1, 0, 0, 0.9f, 0, 0.9f, 1);                              // the other way up
        shape("PHYSICAL_SHIELD", 0, 0, 0.9f, 0, 0.9f, 1, 0, 1);                    // open to the left
        shape("SHIELD", 0.9f, 0, 0, 0, 0, 1, 0.9f, 1);                             // open to the right
        shape("TELEPORT", 0, 0.5f, 0.5f, 0, 1, 0.5f, 0.12f, 0.5f, 0.12f, 1.1f, 0.88f, 1.1f, 0.88f, 0.62f); // a house
        shape("NATURE", 0, 0.4f, 0.12f, 0.75f, 0.35f, 1, 0.55f, 0.75f, 0.55f, 0, 1.1f, 0, 1.1f, 0.95f);
        shape("WATER", 0, 0, 0.25f, 1, 0.5f, 0.1f, 0.75f, 1, 1, 0);                // a W
        shape("FIRE", 0, 0, 0.05f, 1.2f, 0.2f, 0, 0.25f, 1.2f, 0.4f, 0, 0.45f, 1.2f, 0.5f, 0); // up and down, quickly
        shape("BEAM_EXPLOSION", 0.2f, 1, 0.5f, 0, 0.8f, 1, 0, 0.38f, 1, 0.38f, 0.2f, 1); // a five-pointed star
        shape("FLYING_FLOCK", 0, 0, 1, 0, 1, 0.8f, 0, 0.8f, 0, 0.22f, 0.75f, 0.22f, 0.75f, 0.58f, 0.3f, 0.58f); // a square spiral
        float[] spin = new float[42];
        for (int i = 0; i < 21; i++) { double a = Math.PI + i * 0.55; float r = 1 - i * 0.036f; spin[i * 2] = (float) Math.cos(a) * r; spin[i * 2 + 1] = (float) Math.sin(a) * r; }
        round("SPIRAL", spin);
        round("AGAIN", new float[] {0.1f, 1, 0.1f, 0.5f, 0.1f, 0, 0.1f, 0, 0.6f, 0.05f, 0.7f, 0.28f, 0.5f, 0.5f, 0.1f, 0.52f, 0.1f, 0.52f, 0.4f, 0.75f, 0.75f, 1}); // an R, for the last one again
        round("FOOD", new float[] {0.9f, 0.15f, 0.5f, 0, 0.12f, 0.22f, 0.45f, 0.48f, 0.88f, 0.76f, 0.5f, 1, 0.08f, 0.85f}); // an S
        round("WOOD", new float[] {0.1f, 0.1f, 0.5f, 0, 0.85f, 0.24f, 0.4f, 0.48f, 0.4f, 0.48f, 0.9f, 0.74f, 0.5f, 1, 0.06f, 0.88f}); // a 3
        round("HEAL", new float[] {0.5f, 0.25f, 0.27f, 0, 0, 0.25f, 0.5f, 1, 0.5f, 1, 1, 0.25f, 0.73f, 0, 0.5f, 0.25f}); // a heart
    }

    private static void shape(String name, float... p) {
        float[][] a = new float[p.length / 2][];
        for (int i = 0; i < a.length; i++) a[i] = new float[] {p[i * 2], p[i * 2 + 1]};
        SHAPES.put(name, even(a));
    }

    /** The same, with a smooth line through the points. */
    private static void round(String name, float[] p) {
        int n = p.length / 2;
        List<float[]> l = new ArrayList<>();
        for (int i = 0; i + 1 < n; i++) for (int k = 0; k < 8; k++) {
            float t = k / 8f;
            float[] q = new float[2];
            for (int e = 0; e < 2; e++) {
                float a = p[Math.max(0, i - 1) * 2 + e], b = p[i * 2 + e], c = p[(i + 1) * 2 + e], d = p[Math.min(n - 1, i + 2) * 2 + e];
                q[e] = 0.5f * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t);
            }
            l.add(q);
        }
        l.add(new float[] {p[n * 2 - 2], p[n * 2 - 1]});
        SHAPES.put(name, even(l.toArray(new float[0][])));
    }

    /** A line for showing how a miracle's shape goes, from 0 to 1 each way; null if we don't know it. */
    public static float[][] line(String miracle) { return SHAPES.get(miracle); }

    /** The same number of points at equal distances, moved and sized to fill a square, or null if it has no size. */
    private static float[][] even(float[][] p) {
        float all = 0, x0 = 1e9f, y0 = 1e9f, x1 = -1e9f, y1 = -1e9f;
        for (int i = 0; i < p.length; i++) {
            if (i > 0) all += Math.hypot(p[i][0] - p[i - 1][0], p[i][1] - p[i - 1][1]);
            x0 = Math.min(x0, p[i][0]); x1 = Math.max(x1, p[i][0]); y0 = Math.min(y0, p[i][1]); y1 = Math.max(y1, p[i][1]);
        }
        float size = Math.max(x1 - x0, y1 - y0);
        if (size <= 0) return null;
        float[][] out = new float[N][];
        float step = all / (N - 1), at = 0;
        int n = 0;
        for (int i = 1; i < p.length; i++) {
            float d = (float) Math.hypot(p[i][0] - p[i - 1][0], p[i][1] - p[i - 1][1]);
            while (n < N && n * step <= at + d + 1e-5f) {
                float t = d == 0 ? 0 : (n * step - at) / d;
                out[n++] = new float[] {(p[i - 1][0] + (p[i][0] - p[i - 1][0]) * t - (x0 + x1) / 2) / size, (p[i - 1][1] + (p[i][1] - p[i - 1][1]) * t - (y0 + y1) / 2) / size};
            }
            at += d;
        }
        while (n < N) out[n++] = new float[] {(p[p.length - 1][0] - (x0 + x1) / 2) / size, (p[p.length - 1][1] - (y0 + y1) / 2) / size};
        return out;
    }

    /** Which miracle's shape this is, drawn either way round; or null if it is like none of them. */
    public static String read(List<float[]> drawn) {
        if (drawn.size() < 8) return null;
        float[][] p = even(drawn.toArray(new float[0][]));
        if (p == null) return null;
        String best = null;
        float least = 0.2f, next = 9;              // how far off it may be, for its size
        for (Map.Entry<String, float[][]> e : SHAPES.entrySet()) {
            if (e.getKey().equals("SPIRAL")) continue;
            float[][] q = e.getValue();
            float a = 0, b = 0;
            for (int i = 0; i < N; i++) {
                a += Math.hypot(p[i][0] - q[i][0], p[i][1] - q[i][1]);
                b += Math.hypot(p[i][0] - q[N - 1 - i][0], p[i][1] - q[N - 1 - i][1]);
            }
            float d = Math.min(a, b) / N;
            if (d < least) { least = d; best = e.getKey(); }
        }
        return best;
    }

    /** 1 for a clockwise spiral on the screen, -1 for one the other way, 0 for neither. Looks at the latest movement only. */
    public static int spiral(List<float[]> drawn) {
        int n = drawn.size();
        if (n < 14) return 0;
        float turn = 0, long_ = 0;
        double was = Double.NaN;
        float x0 = 1e9f, x1 = -1e9f, y0 = 1e9f, y1 = -1e9f;
        int way = 0;
        for (int i = n - 1; i > 0; i--) {
            float dx = drawn.get(i)[0] - drawn.get(i - 1)[0], dy = drawn.get(i)[1] - drawn.get(i - 1)[1], d = (float) Math.hypot(dx, dy);
            if (d < 1) continue;
            x0 = Math.min(x0, drawn.get(i)[0]); x1 = Math.max(x1, drawn.get(i)[0]); y0 = Math.min(y0, drawn.get(i)[1]); y1 = Math.max(y1, drawn.get(i)[1]);
            long_ += d;
            double a = Math.atan2(dy, dx);
            if (!Double.isNaN(was)) {
                float t = (float) Math.IEEEremainder(was - a, 2 * Math.PI); // going back in time
                if (Math.abs(t) > 1.5f) return 0;  // a corner
                turn += t;
                if (way == 0 && Math.abs(turn) > 1.2f) way = turn > 0 ? 1 : -1;
                if (way != 0 && turn * way < 0) return 0;
            }
            was = a;
            float size = Math.max(x1 - x0, y1 - y0);
            if (Math.abs(turn) > ROUND) return size < 45 || Math.min(x1 - x0, y1 - y0) < size * 0.4f || long_ > size * 9 ? 0 : way;
        }
        return 0;
    }
}
