package org.openisle.audio;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** One of the game's .sad files: a list of named samples, and which of them go with which actions. See docs/SOUND_FORMAT.md. */
public final class SoundBank {
    public static final class Sample {
        /** The file it was made from, in lower case, without folder or ending. */
        public String name;
        public boolean loops;
        /** How loud, how much its pitch may vary, and between which distances it fades (0 = everywhere). */
        public float loud, vary, near, far;
        int offset, length;
        SoundBank bank;
    }

    /** Samples for one action, by size of body, kind of body and ground; -1 stands for any. */
    private static final class Rule { int size, object, surface, action; int[] samples; }

    private static final int RECORD = 640, ANY = 0x0FFF0000;
    private final Path file;
    private long waves;
    private int total;
    public final List<Sample> samples = new ArrayList<>();
    private final Map<String, Sample> named = new HashMap<>();
    private final List<Rule> rules = new ArrayList<>();

    public SoundBank(Path file) throws IOException {
        this.file = file;
        Map<String, ByteBuffer> parts = new HashMap<>();
        try (RandomAccessFile f = new RandomAccessFile(file.toFile(), "r")) {
            for (long at = 8; at + 36 <= f.length();) {
                byte[] head = new byte[36];
                f.seek(at);
                f.readFully(head);
                String name = text(head, 0, 32);
                long size = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).getInt(32) & 0xFFFFFFFFL;
                at += 36;
                if (at + size > f.length()) throw new IOException(file.getFileName() + " is cut short");
                if (name.equals("LHAudioWaveData")) { waves = at; total = (int) size; }
                else if (size < 8_000_000) {
                    byte[] b = new byte[(int) size];
                    f.readFully(b);
                    parts.put(name, ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN));
                }
                at += size;
            }
        }
        ByteBuffer t = parts.get("LHAudioBankSampleTable");
        if (t == null) throw new IOException(file.getFileName() + " has no list of samples");
        for (int o = 4; o + RECORD <= t.capacity(); o += RECORD) {
            Sample s = new Sample();
            String path = text(t.array(), o, 256);
            s.name = path.substring(path.lastIndexOf('\\') + 1).replaceAll("\\.\\w+$", "").toLowerCase(Locale.ROOT);
            s.bank = this;
            s.length = t.getInt(o + 268);
            s.offset = t.getInt(o + 272);
            int flags = t.getInt(o + 580);
            s.loops = t.getInt(o + 584) == -1 || flags == 32; // the first of each background file is its steady hum
            s.loud = 1 - Math.min(200, t.getInt(o + 604) & 0xFFFF) / 256f;
            s.vary = Math.min(50, t.getInt(o + 612) & 0xFF) / 100f;
            float near = t.getFloat(o + 616), far = t.getFloat(o + 620);
            if (near > 0 && far > near && far < 1e5) { s.near = near; s.far = far; }
            if (s.offset < 0 || s.length < 0 || s.offset + (long) s.length > total) s.length = 0;
            samples.add(s);
            named.putIfAbsent(s.name, s);
        }
        ByteBuffer a = parts.get("LHAudioAnimArrayTable"), n = parts.get("LHAudioWaveNumTable");
        if (a == null || n == null) return;
        for (int i = 0; i < a.getInt(0) && 32 + i * 24 <= a.capacity(); i++) {
            Rule r = new Rule();
            int o = 8 + i * 24, list = a.getInt(o + 20);
            r.size = any(a.getInt(o));
            r.object = any(a.getInt(o + 8));
            r.surface = any(a.getInt(o + 12));
            r.action = a.getInt(o + 16);
            if (list < 0 || list * 4 + 4 > n.capacity()) continue;
            r.samples = new int[Math.max(0, Math.min(n.getInt(list * 4), n.capacity() / 4 - list - 1))];
            for (int k = 0; k < r.samples.length; k++) r.samples[k] = n.getInt((list + 1 + k) * 4) - 1;
            rules.add(r);
        }
    }

    private static int any(int v) { return v == ANY ? -1 : v; }

    private static String text(byte[] b, int o, int n) {
        int e = o;
        while (e < o + n && b[e] != 0) e++;
        return new String(b, o, e - o, StandardCharsets.ISO_8859_1);
    }

    public Sample named(String name) { return named.get(name.toLowerCase(Locale.ROOT)); }

    /** One at random of those whose names are this and a number, such as h_manscream; null if there are none. */
    public Sample any(String stem) {
        List<Sample> l = new ArrayList<>();
        for (Sample s : samples) if (s.length > 0 && s.name.startsWith(stem) && s.name.substring(stem.length()).matches("(_?\\d+)?")) l.add(s);
        return l.isEmpty() ? null : l.get((int) (Math.random() * l.size()));
    }

    /** The game's own choice for an action. Unknown parts are -1. Null if this bank has none. */
    public Sample act(int size, int object, int surface, int action) {
        for (Rule r : rules) {
            if (r.action != action || r.object >= 0 && r.object != object || r.size >= 0 && size >= 0 && r.size != size || r.surface >= 0 && surface >= 0 && r.surface != surface) continue;
            if (r.samples.length == 0) continue;
            int k = r.samples[(int) (Math.random() * r.samples.length)];
            if (k >= 0 && k < samples.size() && samples.get(k).length > 0) return samples.get(k);
        }
        return null;
    }

    byte[] read(Sample s) throws IOException { return read(s.offset, s.length); }

    /** All the pieces of a tune, end to end. */
    byte[] tune() throws IOException { return read(0, total); }

    private byte[] read(int offset, int length) throws IOException {
        byte[] b = new byte[length];
        try (RandomAccessFile f = new RandomAccessFile(file.toFile(), "r")) {
            f.seek(waves + offset);
            f.readFully(b);
        }
        return b;
    }
}
