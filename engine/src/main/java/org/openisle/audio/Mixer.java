package org.openisle.audio;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;

/** Adds up everything that is sounding and sends it to the speakers. Without a sound card it does nothing. */
final class Mixer {
    static final int RATE = 22050, BLOCK = 512;

    /** One sound being played. */
    final class Voice {
        private final Wave wave;
        private final double step;
        private double at;
        private final boolean loops;
        private volatile float left, right;
        private float l, r;
        private volatile boolean stopping;
        volatile boolean done;
        /** How loud and how sharp it is just now, for moving a mouth. */
        volatile float level, hiss;

        private Voice(Wave w, double speed, boolean loops) {
            wave = w;
            step = w.rate * speed / RATE;
            this.loops = loops;
        }

        void volume(float left, float right) { this.left = left; this.right = right; }
        void stop() { stopping = true; left = right = 0; }

        private void add(float[] out, int frames) {
            int n = wave.length(), two = wave.channels;
            if (n < 2) { done = true; return; }
            float dl = (left - l) / frames, dr = (right - r) / frames, sum = 0, flat = 0, turns = 0;
            for (int i = 0; i < frames; i++) {
                int p = (int) at;
                if (p >= n - 1) {
                    if (!loops) { done = true; break; }
                    at -= n - 1;
                    p = (int) at;
                }
                float k = (float) (at - p), a = wave.data[p * two] + k * (wave.data[(p + 1) * two] - wave.data[p * two]);
                float b = two == 1 ? a : wave.data[p * 2 + 1] + k * (wave.data[p * 2 + 3] - wave.data[p * 2 + 1]);
                l += dl;
                r += dr;
                out[i * 2] += a * l;
                out[i * 2 + 1] += b * r;
                sum += a * a;
                if (a > 0 != flat > 0) turns++;
                flat = a;
                at += step;
            }
            level = (float) Math.sqrt(sum / frames) / 32768;
            hiss = turns / frames;
            if (stopping) done = true;             // it has just faded over this block
        }
    }

    /** Music, unpacked as it is needed. */
    final class Tune {
        final String name;
        private final Layer2 source;
        private final boolean loops;
        private final float[] a = new float[Layer2.FRAME], b = new float[Layer2.FRAME];
        private int at = Layer2.FRAME;
        private volatile float want;
        private float now;
        private volatile boolean leaving;
        volatile boolean done;

        private Tune(String name, byte[] data, boolean loops, float volume) {
            this.name = name;
            source = new Layer2(data, 0);
            this.loops = loops;
            want = volume;
        }

        void volume(float v) { if (!leaving) want = v; }
        void leave() { leaving = true; want = 0; }

        private void add(float[] out, int frames) {
            for (int i = 0; i < frames; i++) {
                if (at == Layer2.FRAME) {
                    if (!source.frame(a, b)) {
                        source.rewind(0);
                        if (!loops || !source.frame(a, b)) { done = true; return; }
                    }
                    at = 0;
                }
                now += Math.max(-FADE, Math.min(FADE, want - now));
                out[i * 2] += a[at] * now * 32768;
                out[i * 2 + 1] += b[at++] * now * 32768;
            }
            if (leaving && now <= 0) done = true;
        }
    }

    private static final float FADE = 1f / (RATE * 1.5f);
    private final List<Voice> voices = new ArrayList<>();
    private final List<Tune> tunes = new ArrayList<>();
    private final float[] sum = new float[BLOCK * 2];
    private volatile boolean closed;

    Voice play(Wave w, double speed, boolean loops, float left, float right) {
        Voice v = new Voice(w, speed, loops);
        v.volume(left, right);
        v.l = loops ? 0 : left;                    // a loop comes in softly
        v.r = loops ? 0 : right;
        synchronized (this) {
            if (voices.size() < 48) voices.add(v); else v.done = true;
        }
        return v;
    }

    Tune tune(String name, byte[] data, boolean loops, float volume) {
        Tune t = new Tune(name, data, loops, volume);
        synchronized (this) { tunes.add(t); }
        return t;
    }

    /** The next BLOCK pairs of samples. */
    synchronized void mix(short[] out) {
        java.util.Arrays.fill(sum, 0);
        for (Iterator<Voice> i = voices.iterator(); i.hasNext();) { Voice v = i.next(); v.add(sum, BLOCK); if (v.done) i.remove(); }
        for (Iterator<Tune> i = tunes.iterator(); i.hasNext();) { Tune t = i.next(); t.add(sum, BLOCK); if (t.done) i.remove(); }
        for (int i = 0; i < out.length; i++) {
            float v = sum[i], a = Math.abs(v);     // bend loud peaks over instead of cutting them off
            if (a > 24000) v = Math.signum(v) * (24000 + 8700 * (float) Math.tanh((a - 24000) / 8700));
            out[i] = (short) v;
        }
    }

    void start() {
        Thread t = new Thread(() -> {
            String record = System.getProperty("openisle.record"); // for making films: plain samples go to this file instead
            if (record == null && System.getProperty("openisle.software") == null) try {
                JmeSpeakers.play(this);            // jMonkeyEngine's sound, OpenAL
            } catch (Exception | LinkageError e) { /* the ordinary way, then */ }
            if (record == null && !closed) try {
                speakers();
            } catch (Exception | LinkageError e) { /* no sound card, or it is busy */ }
            if (!closed) nowhere(record);
        }, "sound");
        t.setDaemon(true);
        t.setPriority(Thread.MAX_PRIORITY);
        t.start();
    }

    private void next(short[] s, byte[] b) {
        mix(s);
        for (int i = 0; i < s.length; i++) { b[i * 2] = (byte) s[i]; b[i * 2 + 1] = (byte) (s[i] >> 8); }
    }

    private void speakers() throws javax.sound.sampled.LineUnavailableException {
        AudioFormat f = new AudioFormat(RATE, 16, 2, true, false);
        try (SourceDataLine line = AudioSystem.getSourceDataLine(f)) {
            line.open(f, BLOCK * 4 * 6);
            line.start();
            short[] s = new short[BLOCK * 2];
            byte[] b = new byte[BLOCK * 4];
            while (!closed) {
                next(s, b);
                if (line.write(b, 0, b.length) < b.length && !line.isOpen()) return;
            }
        }
    }

    /** Keeps everything going at the right pace when there is nothing to hear it with, so speech still takes its time. */
    private void nowhere(String record) {
        short[] s = new short[BLOCK * 2];
        byte[] b = new byte[BLOCK * 4];
        long from = System.nanoTime();
        try (java.io.OutputStream o = record == null ? null : new java.io.BufferedOutputStream(new java.io.FileOutputStream(record))) {
            if (record != null) System.out.println("recording from " + System.currentTimeMillis());
            for (long n = 1; !closed; n++) {
                next(s, b);
                if (o != null) { o.write(b); if (n % 20 == 0) o.flush(); }
                long wait = from + n * BLOCK * 1_000_000_000L / RATE - System.nanoTime();
                if (wait > 0) Thread.sleep(wait / 1_000_000, (int) (wait % 1_000_000));
            }
        } catch (IOException | InterruptedException e) { /* stop */ }
    }

    boolean closed() { return closed; }
    void close() { closed = true; }
}
