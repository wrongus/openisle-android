package org.openisle.format;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Reader for AllAnims.anm: named clips of bone transforms. See docs/ANIMATION_FORMAT.md. */
public final class AnimationArchive {
    public static final class Clip {
        public final String name;
        public final float seconds;
        /** Metres travelled in one pass, straight ahead (the model's -z). 0 for clips made to stand still. */
        public final float distance;
        /** [frame][bone * 12]: 3x3 rotation for row vectors, then position, relative to the parent bone. */
        public final float[][] frames;

        /** False for clips that play once and hold their last frame. */
        public final boolean loops;

        Clip(String name, float seconds, float distance, float[][] frames) { this(name, seconds, distance, frames, true); }

        Clip(String name, float seconds, float distance, float[][] frames, boolean loops) {
            this.loops = loops;
            this.name = name;
            this.seconds = seconds;
            this.distance = distance;
            this.frames = frames;
        }

        public int bones() { return frames[0].length / 12; }
        public float speed() { return distance / seconds; }

        /** Writes the transforms at a time into out, looping. */
        void sample(float time, float[] out, float weight) {
            float at = time / seconds;
            if (loops) at = (at - (float) Math.floor(at)) * frames.length;
            else at = Math.max(0, Math.min(1, at)) * (frames.length - 1);
            int i = Math.min(frames.length - 1, (int) at);
            float k = at - i;
            float[] a = frames[i], b = frames[loops ? (i + 1) % frames.length : Math.min(i + 1, frames.length - 1)];
            for (int n = 0; n < out.length; n++) out[n] += weight * (a[n] + k * (b[n] - a[n]));
        }
    }

    private final Map<String, Clip> clips = new HashMap<>();
    private final Map<Integer, Clip> numbered = new HashMap<>();

    /** By its place in the file, which is how scripts name it. Null if missing. */
    public Clip clip(int number) { return numbered.get(number); }

    public int size() { return clips.size(); }

    /** Looks a clip up by name, such as P_WALK_MAN, ignoring case. Null if missing. */
    public Clip clip(String name) { return clips.get(name.toUpperCase(Locale.ROOT)); }

    public static AnimationArchive read(Path file) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
        AnimationArchive a = new AnimationArchive();
        try {
            if (!text(b, 0, 8).equals("LiOnHeAd")) throw new IOException("not an animation archive");
            Map<String, int[]> sections = new HashMap<>();
            for (int o = 8; o + 36 <= b.capacity(); ) {
                int size = b.getInt(o + 32);
                if (size < 0 || size > b.capacity() - o - 36) throw new IOException("bad section size");
                sections.put(text(b, o, 32), new int[] {o + 36, size});
                o += 36 + size;
            }
            int[] body = sections.get("Body");
            if (body == null || !text(b, body[0], 4).equals("MKJC")) throw new IOException("no clip list");
            int count = b.getInt(body[0] + 4);
            for (int i = 0; i < count; i++) {
                int[] data = sections.get("Julien" + i);
                if (data == null) continue;
                int h = body[0] + b.getInt(body[0] + 8 + i * 8);
                String name = text(b, h, 32).toUpperCase(Locale.ROOT).replaceFirst("^M_", "");
                float ms = b.getInt(h + 32), dist = b.getFloat(h + 40);
                int frames = b.getInt(h + 56), start = data[0] - 84; // offsets count from a header kept elsewhere
                if (frames < 1 || frames > 10000 || ms <= 0) continue;
                float[][] f = frames(b, start, frames);
                Clip c = new Clip(name, ms / 1000, dist, f);
                a.clips.put(name, c);
                a.numbered.put(i, c);
            }
        } catch (RuntimeException e) {
            throw new IOException(file.getFileName() + " is damaged: " + e, e);
        }
        return a;
    }

    /** Reader for a clip in a file of its own, which keeps its header with its frames. */
    public static Clip single(Path file) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
        try {
            float ms = b.getInt(32);
            float[][] f = frames(b, 0, b.getInt(56));
            return new Clip(text(b, 0, 32).toUpperCase(Locale.ROOT), ms / 1000, 0, f, false);
        } catch (RuntimeException e) {
            throw new IOException(file.getFileName() + " is damaged: " + e, e);
        }
    }

    private static float[][] frames(ByteBuffer b, int start, int frames) throws IOException {
        if (frames < 1 || frames > 10000) throw new IOException("bad frame count");
        float[][] f = new float[frames][];
        for (int k = 0; k < frames; k++) {
            int o = start + b.getInt(start + 84 + k * 4);
            o = start + b.getInt(o);
            o = start + b.getInt(o);
            int bones = b.getInt(o), at = start + b.getInt(o + 4);
            if (bones < 1 || bones > 256) throw new IOException("bad bone count");
            f[k] = new float[bones * 12];
            for (int n = 0; n < f[k].length; n++) f[k][n] = b.getFloat(at + n * 4);
            if (f[k].length != f[0].length) throw new IOException("uneven frames");
        }
        return f;
    }

    private static String text(ByteBuffer b, int at, int max) {
        byte[] t = new byte[max];
        int n = 0;
        while (n < max && b.get(at + n) != 0) { t[n] = b.get(at + n); n++; }
        return new String(t, 0, n, StandardCharsets.ISO_8859_1);
    }
}
