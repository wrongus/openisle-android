package org.openisle.audio;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** A whole sound, ready to play: plain samples, left and right in turn if there are two channels. */
final class Wave {
    final short[] data;
    final int channels, rate;

    private Wave(short[] data, int channels, int rate) { this.data = data; this.channels = channels; this.rate = rate; }

    int length() { return data.length / channels; }

    /** Reads plain, ADPCM or MPEG data, with or without a RIFF header. */
    static Wave read(byte[] raw) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        try {
            if (raw.length < 12 || b.getInt(0) != 0x46464952) return mpeg(raw, 0);
            int format = 1, channels = 1, rate = 22050, block = 0, each = 0;
            for (int o = 12; o + 8 <= raw.length;) {
                int id = b.getInt(o), size = b.getInt(o + 4);
                o += 8;
                if (size < 0 || o + size > raw.length) size = raw.length - o; // some are a few bytes short
                if (id == 0x20746D66) {            // "fmt "
                    format = b.getShort(o);
                    channels = b.getShort(o + 2);
                    rate = b.getInt(o + 4);
                    block = b.getShort(o + 12) & 0xFFFF;
                    if (format == 2) each = b.getShort(o + 18) & 0xFFFF;
                } else if (id == 0x61746164) {     // "data"
                    if (format == 0x50) return mpeg(raw, o);
                    if (channels < 1 || channels > 2) throw new IOException("a sound with " + channels + " channels");
                    if (format == 2) return new Wave(adpcm(b, o, size, channels, block, each), channels, rate);
                    if (format != 1) throw new IOException("sound format " + format);
                    short[] s = new short[size / 2 / channels * channels];
                    for (int i = 0; i < s.length; i++) s[i] = b.getShort(o + i * 2);
                    return new Wave(s, channels, rate);
                }
                o += size + (size & 1);
            }
            throw new IOException("a sound with nothing in it");
        } catch (RuntimeException e) {
            throw new IOException("a damaged sound", e);
        }
    }

    private static Wave mpeg(byte[] raw, int from) {
        Layer2 d = new Layer2(raw, from);
        float[] l = new float[Layer2.FRAME], r = new float[Layer2.FRAME];
        short[] out = new short[1 << 16];
        int n = 0;
        while (d.frame(l, r)) {
            if (n + Layer2.FRAME * d.channels > out.length) out = Arrays.copyOf(out, out.length * 2);
            for (int i = 0; i < Layer2.FRAME; i++) {
                out[n++] = whole(l[i]);
                if (d.channels == 2) out[n++] = whole(r[i]);
            }
        }
        return new Wave(Arrays.copyOf(out, n), d.channels, d.rate);
    }

    private static short whole(float v) { return (short) Math.max(-32768, Math.min(32767, Math.round(v * 32767))); }

    private static final int[] GROW = {230, 230, 230, 230, 307, 409, 512, 614, 768, 614, 512, 409, 307, 230, 230, 230};
    private static final int[][] GUESS = {{256, 0}, {512, -256}, {0, 0}, {192, 64}, {240, 0}, {460, -208}, {392, -232}};

    /** Microsoft's ADPCM: each block opens with two whole samples, then half a byte for every other. */
    private static short[] adpcm(ByteBuffer b, int o, int size, int channels, int block, int each) {
        short[] out = new short[(size + block - 1) / block * each * channels];
        int n = 0;
        int[] g = new int[2], step = new int[2], one = new int[2], two = new int[2];
        for (int end = o + size; o + 7 * channels <= end; o += block) {
            int p = o, stop = Math.min(end, o + block);
            for (int c = 0; c < channels; c++) g[c] = Math.min(6, b.get(p++) & 255);
            for (int c = 0; c < channels; c++, p += 2) step[c] = b.getShort(p);
            for (int c = 0; c < channels; c++, p += 2) one[c] = b.getShort(p);
            for (int c = 0; c < channels; c++, p += 2) two[c] = b.getShort(p);
            for (int c = 0; c < channels; c++) out[n++] = (short) two[c];
            for (int c = 0; c < channels; c++) out[n++] = (short) one[c];
            int left = (each - 2) * channels;
            for (int i = 0; i < left && p < stop; i++) {
                int c = channels == 2 ? i & 1 : 0, v = (i & 1) == 0 ? b.get(p) >> 4 & 15 : b.get(p++) & 15;
                int s = (one[c] * GUESS[g[c]][0] + two[c] * GUESS[g[c]][1]) / 256 + (v > 7 ? v - 16 : v) * step[c];
                s = Math.max(-32768, Math.min(32767, s));
                two[c] = one[c];
                one[c] = s;
                step[c] = Math.max(16, step[c] * GROW[v] / 256);
                out[n++] = (short) s;
            }
        }
        return Arrays.copyOf(out, n);
    }
}
