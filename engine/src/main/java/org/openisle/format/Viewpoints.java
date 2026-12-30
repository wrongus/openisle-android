package org.openisle.format;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** The numbered camera positions in camera.edt that quest scripts refer to. See docs/SCRIPT_FORMAT.md. */
public final class Viewpoints {
    private static final int RECORD = 68;
    private final Map<Integer, float[]> all = new HashMap<>();

    /** Where to stand and what to look at, as x y z x y z; null if there is no such number. */
    public float[] get(int number) { return all.get(number); }
    public int size() { return all.size(); }

    /** A numbered path through the air or over the land: seconds to go along it, then its points; or null. */
    public static final class Track {
        public float seconds;
        public float[][] points;

        /** Where something is this far along, from 0 to 1, going smoothly through every point. */
        public float[] at(float k) {
            int n = points.length;
            float f = Math.max(0, Math.min(1, k)) * (n - 1);
            int i = Math.min(n - 2, (int) f);
            float t = f - i;
            float[] a = points[Math.max(0, i - 1)], b = points[i], c = points[i + 1], d = points[Math.min(n - 1, i + 2)], o = new float[3];
            for (int x = 0; x < 3; x++) o[x] = 0.5f * (2 * b[x] + (c[x] - a[x]) * t + (2 * a[x] - 5 * b[x] + 4 * c[x] - d[x]) * t * t + (3 * b[x] - a[x] - 3 * c[x] + d[x]) * t * t * t);
            return o;
        }
    }

    private final Map<Integer, Track> tracks = new HashMap<>();
    public Track track(int number) { return tracks.get(number); }

    private static String name(ByteBuffer b, int at) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 32 && b.get(at + i) != 0; i++) s.append((char) (b.get(at + i) & 255));
        return s.toString();
    }

    /** They follow the camera positions. */
    private void tracks(ByteBuffer b, long at) {
        while (at + 76 <= b.capacity()) {
            String n = name(b, (int) at);
            int size = b.getInt((int) at + 32), count = b.getInt((int) at + 44);
            if (!n.matches("Track\\d{1,5}") || size < 40 || count < 0 || count > 10000 || at + 76 + count * 12L > b.capacity()) return;
            Track t = new Track();
            t.seconds = b.getInt((int) at + 56) / 1000f;
            t.points = new float[count][3];
            for (int i = 0; i < count * 3; i++) t.points[i / 3][i % 3] = b.getFloat((int) at + 76 + i * 4);
            if (count > 1) tracks.put(Integer.parseInt(n.substring(5)), t);
            at += 36L + size;
        }
    }

    public static Viewpoints read(Path p) throws IOException {
        Viewpoints v = new Viewpoints();
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(p)).order(ByteOrder.LITTLE_ENDIAN);
        if (b.capacity() < 44) return v;
        for (long at = 44L + (b.getInt(40) & 0xFFFFFFFFL); at + RECORD <= b.capacity(); at += RECORD) { // after the editor's own notes
            String name = name(b, (int) at);
            if (!name.matches("Cam\\d{1,5}")) { v.tracks(b, at); break; }
            float[] f = new float[6];
            for (int i = 0; i < 6; i++) f[i] = b.getFloat((int) at + 36 + i * 4);
            v.all.put(Integer.parseInt(name.substring(3)), f);
        }
        return v;
    }
}
