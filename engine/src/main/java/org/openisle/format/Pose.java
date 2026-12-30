package org.openisle.format;

import java.util.Arrays;
import org.openisle.format.AnimationArchive.Clip;

/** What a body is doing right now: a clip, how far through it is, and a fade from the previous clip. */
public final class Pose {
    private static final float FADE = 0.3f;
    private Clip now, before;
    private float time, timeBefore, fade;
    /** How much larger than drawn each bone is, with all that hangs from it; or null. */
    public float[] larger;

    public Clip clip() { return now; }
    public boolean finished() { return now == null || time >= now.seconds; }

    /** How many seconds into the clip it is. */
    public float through() { return now == null ? 0 : now.loops ? time % now.seconds : Math.min(time, now.seconds); }

    /** The same movement in another manner, at the same moment. For when a body changes. */
    public void change(java.util.function.UnaryOperator<Clip> to) { if (now != null) now = to.apply(now); if (before != null) before = to.apply(before); }

    /** Takes up a pose at once. */
    public void set(Clip c) { now = c; before = null; time = 0; }

    /** Stands at one moment of a clip. */
    public void hold(Clip c, float at) { now = c; before = null; time = at; }

    public void play(Clip c, float from) {
        if (c == now || c == null) return;
        before = now;
        timeBefore = time;
        fade = before == null ? 0 : FADE;
        now = c;
        time = from;
    }

    public void advance(float dt) {
        time += dt;
        timeBefore += dt;
        fade -= dt;
        if (fade <= 0) before = null;
    }

    /** Model-space bone transforms, or null if the clip was made for a different skeleton. */
    public float[] bones(int[] parents) {
        if (now == null || now.bones() != parents.length) return null;
        float[] l = new float[parents.length * 12], w = new float[l.length];
        Clip old = before;
        float k = old != null && old.bones() == parents.length ? Math.max(0, fade / FADE) : 0;
        now.sample(time, l, 1 - k);
        if (k > 0) old.sample(timeBefore, l, k);
        if (larger != null && larger.length == parents.length) for (int i = 0; i < parents.length; i++) if (larger[i] != 1) for (int j = 0; j < 9; j++) l[i * 12 + j] *= larger[i];
        for (int i = 0; i < parents.length; i++) join(l, i * 12, w, parents[i], i);
        return w;
    }

    /** w[i] = local transform followed by the parent's. */
    static void join(float[] l, int o, float[] w, int parent, int i) {
        int d = i * 12;
        if (parent < 0 || parent >= i) { System.arraycopy(l, o, w, d, 12); return; }
        int p = parent * 12;
        for (int r = 0; r < 4; r++) for (int c = 0; c < 3; c++) {
            w[d + r * 3 + c] = l[o + r * 3] * w[p + c] + l[o + r * 3 + 1] * w[p + 3 + c] + l[o + r * 3 + 2] * w[p + 6 + c] + (r == 3 ? w[p + 9 + c] : 0);
        }
    }

    @Override public String toString() { return now == null ? "still" : now.name + Arrays.asList("", " (fading)").get(before == null ? 0 : 1); }
}
