package org.openisle.temple;

import java.util.ArrayList;
import java.util.List;

/**
 * A camera flight worked out in full before it starts: one smooth line through several stretches, gathering speed at the
 * beginning, slowing at the end, and never stopping or jerking in between.
 */
final class Route {
    static final int RATE = 60;
    private static final float TURNING = 15;       // a radian of turning counts as this much travel
    private static final float GATHER = 34, SETTLE = 17; // speeding up and slowing down, per second

    /** x, y, z, yaw and pitch, sixty times a second. Yaw runs on past a full turn rather than jumping back; the last is speed. */
    float[][] at;
    /** When each new room begins, as places in the list, and which room it is. */
    final List<Integer> doors = new ArrayList<>();
    final List<String> rooms = new ArrayList<>();

    private final List<float[]> points = new ArrayList<>(); // x y z, yaw, pitch, speed; no yaw = look where you're going
    private final List<Integer> marks = new ArrayList<>();

    float seconds() { return (at.length - 1) / (float) RATE; }

    /** A place on the way. look is a point to look at, or null to face along the line of travel. */
    Route by(float x, float y, float z, float[] look, float speed) {
        float[] p = {x, y, z, Float.NaN, 0, speed};
        if (look != null) aim(p, look[0] - x, look[1] - y, look[2] - z);
        points.add(p);
        return this;
    }

    private static void aim(float[] p, float a, float b, float c) {
        p[3] = (float) Math.atan2(a, c);
        p[4] = (float) Math.atan2(b, Math.max(0.01, Math.hypot(a, c)));
    }

    /** One of the game's own flights, at the game's own pace. */
    Route along(float[][] path, float seconds) {
        for (int i = 0; i < path.length; i++) {
            float[] a = path[Math.max(0, i - 1)], b = path[Math.min(path.length - 1, i + 1)], p = path[i];
            int n = Math.min(path.length - 1, i + 1) - Math.max(0, i - 1);
            float speed = n == 0 ? 12 : dist(a, b) / n * (path.length - 1) / seconds;
            by(p[0], p[1], p[2], new float[] {p[3], p[4], p[5]}, Math.max(4, speed));
        }
        return this;
    }

    /** From the next place on, this room is around us. */
    Route door(String room) { marks.add(points.size()); rooms.add(room); return this; }

    private static float dist(float[] a, float[] b) { return (float) Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2])); }

    /** Works it all out. from is how fast we are already going. */
    Route ready(float from) {
        // Where no view was asked for, look at a point some way further on.
        for (int i = 0; i < points.size(); i++) {
            float[] p = points.get(i);
            if (!Float.isNaN(p[3])) continue;
            float left = 16;
            float[] q = p;
            for (int j = i + 1; j < points.size() && left > 0; j++) { left -= dist(points.get(j - 1), points.get(j)); q = points.get(j); }
            if (dist(p, q) > 3) aim(p, q[0] - p[0], (q[1] - p[1]) * 0.6f, q[2] - p[2]);
            else if (i > 0) { p[3] = points.get(i - 1)[3]; p[4] = points.get(i - 1)[4]; } else p[3] = 0;
        }
        for (int i = 1; i < points.size(); i++) {  // always turn the short way round
            float was = points.get(i - 1)[3];
            points.get(i)[3] = was + (float) Math.IEEEremainder(points.get(i)[3] - was, 2 * Math.PI);
        }
        // Even steps along the way, turning included.
        List<float[]> even = new ArrayList<>();
        List<Integer> begins = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            float[] a = points.get(i);
            for (int m : marks) if (m == i) begins.add(even.size());
            if (i == points.size() - 1) { even.add(a.clone()); break; }
            float[] b = points.get(i + 1);
            float d = travel(a, b);
            int n = Math.max(1, Math.round(d / 0.25f));
            if (d < 0.05f) continue;
            for (int k = 0; k < n; k++) even.add(turn(a, b, k / (float) n));
        }
        while (even.size() < 3) even.add(even.get(even.size() - 1).clone());
        float[][] p = even.toArray(new float[0][]);
        for (int pass = 0; pass < 3; pass++) p = soften(p, 12);
        int n = p.length;
        float[] step = new float[n], v = new float[n];
        for (int i = 0; i < n; i++) {
            if (i > 0) step[i] = travel(p[i], p[i - 1]);
            v[i] = p[i][5];
        }
        v[0] = Math.max(1.2f, from);
        for (int i = 1; i < n; i++) v[i] = Math.min(v[i], (float) Math.sqrt(v[i - 1] * v[i - 1] + 2 * GATHER * step[i]));
        v[n - 1] = 0.8f;
        for (int i = n - 2; i >= 0; i--) v[i] = Math.min(v[i], (float) Math.sqrt(v[i + 1] * v[i + 1] + 2 * SETTLE * step[i + 1]));
        float[] time = new float[n];
        for (int i = 1; i < n; i++) time[i] = time[i - 1] + 2 * step[i] / (v[i] + v[i - 1]);
        // Now by the clock.
        int frames = Math.max(2, (int) Math.ceil(time[n - 1] * RATE) + 1);
        at = new float[frames][];
        for (int f = 0, i = 0; f < frames; f++) {
            float t = Math.min(time[n - 1], f / (float) RATE);
            while (i < n - 2 && time[i + 1] < t) {
                i++;
                for (int k = 0; k < begins.size(); k++) if (begins.get(k) <= i && doors.size() == k) doors.add(f);
            }
            float[] q = turn(p[i], p[i + 1], time[i + 1] > time[i] ? Math.min(1, (t - time[i]) / (time[i + 1] - time[i])) : 1);
            at[f] = q;
        }
        while (doors.size() < begins.size()) doors.add(frames - 1);
        return this;
    }

    private static float travel(float[] a, float[] b) { return (float) Math.hypot(dist(a, b), TURNING * Math.hypot((a[3] - b[3]) * Math.cos(a[4]), a[4] - b[4])); }

    private static float[] turn(float[] a, float[] b, float t) {
        float[] o = new float[6];
        for (int i = 0; i < 6; i++) o[i] = a[i] + (b[i] - a[i]) * t;
        return o;
    }

    /** Rounds off corners, leaving both ends where they are. */
    private static float[][] soften(float[][] p, int reach) {
        float[][] o = new float[p.length][];
        for (int i = 0; i < p.length; i++) {
            int r = Math.min(reach, Math.min(i, p.length - 1 - i));
            float[] s = new float[6];
            for (int k = i - r; k <= i + r; k++) for (int a = 0; a < 6; a++) s[a] += p[k][a] / (2 * r + 1);
            o[i] = s;
        }
        return o;
    }
}
