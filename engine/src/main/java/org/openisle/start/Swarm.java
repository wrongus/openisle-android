package org.openisle.start;

import java.util.Random;

/**
 * The splash the game opens with. We float among 4096 soft black and white lights, one for each dot of a 64 by 64
 * picture. They circle, gather into the picture, hold it, and burst past us. The cursor drags them about at any time
 * and they find their way back. How many there are, when things happen and how it looks were taken from watching the
 * original; the movement is our own.
 */
public final class Swarm {
    private static final int SIDE = 64, COUNT = SIDE * SIDE, GRAIN = 64;
    /** The splash's own clock runs a little faster than a real one. */
    private static final float RATE = 1.1f;
    private static final float CLEAR = 12, GATHER = 15, GATHERED = 26, NEAR = 30, LEAVE = 31, END = 33;

    private final float[] p = new float[COUNT * 3], v = new float[COUNT * 3], home = new float[COUNT * 3];
    private final float[] ring = new float[COUNT], round = new float[COUNT], turns = new float[COUNT], lean = new float[COUNT];
    private final boolean[] black = new boolean[COUNT];
    private final float[] sx = new float[COUNT], sy = new float[COUNT], deep = new float[COUNT];
    private final long[] order = new long[COUNT];
    private final float[][] puffs = new float[2][];
    private float[] trail = new float[0], fresh = new float[0]; // what is left of earlier frames, small and blurred
    private int tw, th;
    private float turned, tipped;                  // how far the view swung since the last frame
    private float clock, eyeX, eyeY, eyeZ, yaw, pitch, focal;
    private float mx = -1e6f, my, wasX = -1e6f, wasY;
    private int w = 1, h = 1;
    private boolean over;

    /** Takes the game's picture: 64 rows of 64 dots, three bytes each. */
    public Swarm(byte[] picture, long seed) {
        if (picture.length < COUNT * 3) throw new IllegalArgumentException("the picture is too small");
        Random r = new Random(seed);
        for (int i = 0; i < COUNT; i++) {
            black[i] = (picture[i * 3] & 255) < 128;
            home[i * 3] = i % SIDE - (SIDE - 1) / 2f;
            home[i * 3 + 1] = (SIDE - 1) / 2f - i / SIDE;
            ring[i] = 22 + (float) Math.pow(r.nextFloat(), 0.7) * 108;
            round[i] = r.nextFloat() * 6.2832f;
            turns[i] = (0.22f + r.nextFloat() * 0.3f) * (float) Math.sqrt(80 / ring[i]);
            lean[i] = (float) Math.asin(r.nextFloat() * 1.9f - 0.95f);
            loose(i, 0);
            for (int a = 0; a < 3; a++) p[i * 3 + a] = want[a];
        }
        puffs[0] = puff(0.42f, 2.6f, r);
        puffs[1] = puff(0.10f, 1.5f, r);
    }

    /** A soft light: how strong it is at each dot, with a solid middle this wide and a ragged edge. */
    private static float[] puff(float solid, float sharp, Random r) {
        float[] ragged = new float[24], f = new float[GRAIN * GRAIN];
        for (int i = 0; i < ragged.length; i++) ragged[i] = 0.82f + r.nextFloat() * 0.18f;
        for (int y = 0; y < GRAIN; y++) for (int x = 0; x < GRAIN; x++) {
            float a = (x + 0.5f) / GRAIN * 2 - 1, d = (y + 0.5f) / GRAIN * 2 - 1;
            double turn = (Math.atan2(d, a) / Math.PI + 1) * ragged.length / 2;
            int i = (int) turn;
            float k = (float) (turn - i), edge = ragged[i % ragged.length] * (1 - k) + ragged[(i + 1) % ragged.length] * k;
            float out = Math.max(0, Math.min(1, ((float) Math.sqrt(a * a + d * d) / edge - solid) / (1 - solid)));
            f[y * GRAIN + x] = (float) Math.pow(1 - out, sharp);
        }
        return f;
    }

    private final float[] want = new float[3];

    /** Where a ball goes when nothing is asked of it: round and round. */
    private void loose(int i, float t) {
        float a = round[i] + turns[i] * t, r = ring[i] * (1 + 0.12f * (float) Math.sin(t * 0.7f + round[i] * 3));
        float up = lean[i] + 0.25f * (float) Math.sin(a * 2 + t * 0.4f), flat = (float) Math.cos(up) * r;
        want[0] = (float) Math.cos(a) * flat;
        want[2] = (float) Math.sin(a) * flat;
        want[1] = (float) Math.sin(up) * r;
    }

    public void cursor(float x, float y) { mx = x; my = y; }
    /** Leaves at once, fading as it would have. */
    public void skip() { if (clock < LEAVE) clock = LEAVE; }
    public boolean over() { return over; }
    /** From 0 when it is all dark to 1. */
    public float light() { return Math.min(1, clock < CLEAR ? clock / CLEAR : clock > LEAVE ? 1 - (clock - LEAVE) / (END - LEAVE) : 1); }
    /** How gathered the picture is, from 0 to 1. */
    public float gathered() { float k = Math.max(0, Math.min(1, (clock - GATHER) / (GATHERED - GATHER))); return k * k * (3 - 2 * k); }

    public void step(float dt, int w, int h) {
        this.w = Math.max(1, w);
        this.h = Math.max(1, h);
        clock += dt * RATE;
        if (clock >= END) { over = true; clock = END; }
        float g = gathered(), loose = 1 - g, burst = Math.max(0, clock - NEAR - 0.4f);
        // the eye drifts about inside the swarm, and backs off to see the picture
        float yawWas = yaw, pitchWas = pitch;
        yaw = loose * (clock * 0.16f + 0.8f * (float) Math.sin(clock * 0.3525f));
        if (g > 0) yaw = (float) Math.IEEEremainder(clock * 0.16f + 0.8f * Math.sin(clock * 0.3525f), 2 * Math.PI) * loose;
        pitch = loose * 0.45f * (float) Math.sin(clock * 0.2679f);
        turned = (float) Math.IEEEremainder(yaw - yawWas, 2 * Math.PI);
        tipped = pitch - pitchWas;
        float far = 100 * g + loose * (17 + 8 * (float) Math.sin(clock * 0.1516f));
        eyeX = -(float) (Math.sin(yaw) * Math.cos(pitch)) * far;
        eyeY = -(float) Math.sin(pitch) * far;
        eyeZ = -(float) (Math.cos(yaw) * Math.cos(pitch)) * far;
        focal = this.h * 0.75f;
        see();
        float dx = mx - wasX, dy = my - wasY, reach = this.h * 0.11f;
        boolean moving = wasX > -1e5f && (dx != 0 || dy != 0) && Math.hypot(dx, dy) < this.w;
        float cy = (float) Math.cos(yaw), wy = (float) Math.sin(yaw), cp = (float) Math.cos(pitch), wp = (float) Math.sin(pitch);
        float pull = 1.6f + g * 5, drag = (float) Math.exp(-dt * (1.4f + g * 1.8f));
        for (int i = 0; i < COUNT; i++) {
            int o = i * 3;
            if (moving && deep[i] > 1) {           // swept along by the cursor's stroke
                float k = Math.max(0, Math.min(1, ((sx[i] - wasX) * dx + (sy[i] - wasY) * dy) / (dx * dx + dy * dy)));
                float ax = sx[i] - wasX - dx * k, ay = sy[i] - wasY - dy * k, d = (float) Math.sqrt(ax * ax + ay * ay);
                if (d < reach) {
                    float f = (1 - d / reach) * 0.42f / Math.max(dt, 0.004f) * deep[i] / focal, a = dx * f, b = -dy * f;
                    float most = 220, l = (float) Math.sqrt(a * a + b * b);
                    if (l > most) { a *= most / l; b *= most / l; }
                    float s = Math.min(1, (1 - d / reach) * 1.4f), in = (round[i] - 3.1416f) * l * 0.02f;
                    v[o] += (a * cy - b * wy * wp + in * wy * cp - v[o]) * s;
                    v[o + 1] += (b * cp + in * wp - v[o + 1]) * s;
                    v[o + 2] += (-a * wy - b * cy * wp + in * cy * cp - v[o + 2]) * s;
                }
            }
            if (burst > 0) {                       // out past us, each at its own pace
                float out = (1 + lean[i] * 0.55f) * dt * 70;
                v[o] += home[o] * out * 0.035f;
                v[o + 1] += home[o + 1] * out * 0.035f;
                v[o + 2] -= out * 1.6f;
                for (int a = 0; a < 3; a++) p[o + a] += v[o + a] * dt;
                continue;
            }
            loose(i, clock);
            for (int a = 0; a < 3; a++) {
                float to = want[a] + (home[o + a] - want[a]) * g;
                v[o + a] = v[o + a] * drag + (to - p[o + a]) * pull * dt * (1 + g * 2);
                p[o + a] += v[o + a] * dt;
            }
        }
        wasX = mx;
        wasY = my;
    }

    private void see() {
        float cy = (float) Math.cos(yaw), wy = (float) Math.sin(yaw), cp = (float) Math.cos(pitch), wp = (float) Math.sin(pitch);
        for (int i = 0; i < COUNT; i++) {
            float x = p[i * 3] - eyeX, y = p[i * 3 + 1] - eyeY, z = p[i * 3 + 2] - eyeZ;
            float d = x * wy * cp + y * wp + z * cy * cp;
            deep[i] = d;
            if (d < 1) continue;
            sx[i] = w / 2f + (x * cy - z * wy) / d * focal;
            sy[i] = h / 2f - (-x * wy * wp + y * cp - z * cy * wp) / d * focal;
        }
    }

    /** Draws the splash over the whole of a picture this size. */
    public void draw(int[] px, int w, int h) {
        this.w = w;
        this.h = h;
        focal = h * 0.75f;
        see();
        float g = gathered();
        backdrop(px, w, h);
        for (int i = 0; i < COUNT; i++) order[i] = (long) (1e6 - deep[i] * 100) << 16 | i;
        java.util.Arrays.sort(order);
        for (long l : order) {
            int i = (int) (l & 0xFFFF);
            if (deep[i] < 3) continue;
            float size = (black[i] ? 2.6f : 3 + (1 - g) * 1.8f) * focal / deep[i];
            if (size < 2) size = 2;
            float faint = Math.max(0.12f, Math.min(1, (150 - deep[i]) / 45)) * Math.min(1, (deep[i] - 3) / 4);
            blot(px, w, h, sx[i], sy[i], size, black[i] ? 0 : 255, faint, puffs[black[i] ? 1 : 0]);
        }
        remember(px, w, h, g);
        float dark = clock < CLEAR ? 1 - clock / CLEAR : clock > LEAVE ? (clock - LEAVE) / (END - LEAVE) : 0;
        if (dark <= 0) return;
        int k = Math.round((1 - Math.min(1, dark)) * 256);
        for (int i = 0; i < w * h; i++) { int c = (px[i] & 255) * k >> 8; px[i] = c << 16 | c << 8 | c; }
    }

    private static void blot(int[] px, int w, int h, float cx, float cy, float size, int to, float strong, float[] puff) {
        int x0 = Math.max(0, (int) (cx - size / 2)), x1 = Math.min(w, (int) (cx + size / 2) + 1), y0 = Math.max(0, (int) (cy - size / 2)), y1 = Math.min(h, (int) (cy + size / 2) + 1);
        float step = GRAIN / size;
        for (int y = y0; y < y1; y++) {
            int v = (int) ((y + 0.5f - cy + size / 2) * step);
            if (v < 0 || v >= GRAIN) continue;
            for (int x = x0; x < x1; x++) {
                int u = (int) ((x + 0.5f - cx + size / 2) * step);
                if (u < 0 || u >= GRAIN) continue;
                float a = puff[v * GRAIN + u] * strong;
                if (a <= 0.004f) continue;
                int o = y * w + x, was = px[o] & 255, c = (int) (was + (to - was) * a);
                px[o] = c << 16 | c << 8 | c;
            }
        }
    }

    /** The grey the lights swim in is only the smear of every frame before this one. */
    private void backdrop(int[] px, int w, int h) {
        int a = w / 4 + 1, b = h / 4 + 1;
        if (a != tw || b != th) {
            tw = a;
            th = b;
            trail = new float[a * b];
            fresh = new float[a * b];
            java.util.Arrays.fill(trail, 110);
        }
        for (int y = 0; y < h; y++) {
            float v = Math.min(th - 1.001f, y / 4f);
            int j = (int) v;
            float q = v - j;
            for (int x = 0; x < w; x++) {
                float u = Math.min(tw - 1.001f, x / 4f);
                int i = (int) u, o = j * tw + i;
                float k = u - i;
                float t = (trail[o] * (1 - k) + trail[o + 1] * k) * (1 - q) + (trail[o + tw] * (1 - k) + trail[o + tw + 1] * k) * q;
                int c = Math.max(0, Math.min(255, (int) t));
                px[y * w + x] = c << 16 | c << 8 | c;
            }
        }
    }

    private void remember(int[] px, int w, int h, float g) {
        float sideways = turned * focal / 4, up = tipped * focal / 4, rest = 128 - 92 * g;
        for (int y = 0; y < th; y++) for (int x = 0; x < tw; x++) {
            float u = (x - tw / 2f) * 0.992f + tw / 2f + sideways, v = (y - th / 2f) * 0.992f + th / 2f - up;
            int i = Math.max(1, Math.min(tw - 2, Math.round(u))), j = Math.max(1, Math.min(th - 2, Math.round(v))), o = j * tw + i;
            float old = (trail[o] * 2 + trail[o - 1] + trail[o + 1] + trail[o - tw] + trail[o + tw]) / 6;
            int now = px[Math.min(h - 1, y * 4) * w + Math.min(w - 1, x * 4)] & 255;
            fresh[y * tw + x] = old * 0.93f + now * 0.05f * (1 - g) + rest * (0.02f + 0.05f * g);
        }
        float[] t = trail;
        trail = fresh;
        fresh = t;
    }
}
