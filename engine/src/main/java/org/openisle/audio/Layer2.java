package org.openisle.audio;

/** Decodes MPEG-2 Audio Layer II at 16, 22.05 or 24 kHz, which all of the game's speech and music is in. */
final class Layer2 {
    private static final int[] KBPS = {0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160}, RATE = {22050, 24000, 16000};
    /** Quantiser steps by a band's allocation, for bands with four, three and two bits of it. */
    private static final int[][] STEPS = {{0, 3, 5, 7, 9, 15, 31, 63, 127, 255, 511, 1023, 2047, 4095, 8191, 16383}, {0, 3, 5, 9, 15, 31, 63, 127}, {0, 3, 5, 9}};
    /** The first half of the standard's synthesis window, times 65536. We measured it from a decoder's output. */
    private static final int[] HALF = {
        0, -1, -1, -1, -1, -1, -1, -2, -2, -2, -2, -3, -3, -4, -4, -5,
        -5, -6, -7, -7, -8, -9, -10, -11, -13, -14, -16, -17, -19, -21, -24, -26,
        -29, -31, -35, -38, -41, -45, -49, -53, -58, -63, -68, -73, -79, -85, -91, -97,
        -104, -111, -117, -125, -132, -139, -147, -154, -161, -169, -176, -183, -190, -196, -202, -208,
        213, 218, 222, 225, 227, 228, 228, 227, 224, 221, 215, 208, 200, 189, 177, 163,
        146, 127, 106, 83, 57, 29, -2, -36, -72, -111, -153, -197, -244, -294, -347, -401,
        -459, -519, -581, -645, -711, -779, -848, -919, -991, -1064, -1137, -1210, -1283, -1356, -1428, -1498,
        -1567, -1634, -1698, -1759, -1817, -1870, -1919, -1962, -2001, -2032, -2057, -2075, -2085, -2087, -2080, -2063,
        2037, 2000, 1952, 1893, 1822, 1739, 1644, 1535, 1414, 1280, 1131, 970, 794, 605, 402, 185,
        -45, -288, -545, -814, -1095, -1388, -1692, -2006, -2330, -2663, -3004, -3351, -3705, -4063, -4425, -4788,
        -5153, -5517, -5879, -6237, -6589, -6935, -7271, -7597, -7910, -8209, -8491, -8755, -8998, -9219, -9416, -9585,
        -9727, -9838, -9916, -9959, -9966, -9935, -9863, -9750, -9592, -9389, -9139, -8840, -8492, -8092, -7640, -7134,
        6574, 5959, 5288, 4561, 3776, 2935, 2037, 1082, 70, -998, -2122, -3300, -4533, -5818, -7154, -8540,
        -9975, -11455, -12980, -14548, -16155, -17799, -19478, -21189, -22929, -24694, -26482, -28289, -30112, -31947, -33791, -35640,
        -37489, -39336, -41176, -43006, -44821, -46617, -48390, -50137, -51853, -53534, -55178, -56778, -58333, -59838, -61289, -62684,
        -64019, -65290, -66494, -67629, -68692, -69679, -70590, -71420, -72169, -72835, -73415, -73908, -74313, -74630, -74856, -74992,
        75038};
    private static final float[] WINDOW = new float[512], SCALE = new float[64];
    private static final float[][] TURN = new float[64][32];

    static {
        for (int i = 0; i < 512; i++) WINDOW[i] = (i <= 256 ? HALF[i] : i % 64 == 0 ? HALF[512 - i] : -HALF[512 - i]) / 65536f;
        for (int i = 0; i < 63; i++) SCALE[i] = (float) Math.pow(2, 1 - i / 3.0);
        for (int i = 0; i < 64; i++) for (int k = 0; k < 32; k++) TURN[i][k] = (float) Math.cos((16 + i) * (2 * k + 1) * Math.PI / 64);
    }

    static final int FRAME = 1152;                 // samples a frame gives

    private final byte[] in;
    private int at, bit;
    int rate = 22050, channels = 1;
    private final float[][] past = new float[2][1024];
    private final int[] newest = new int[2];

    Layer2(byte[] data, int from) { in = data; at = from; }

    void rewind(int from) { at = from; }

    private int bits(int n) {
        int v = 0;
        for (; n > 0; n--, bit++) v = v << 1 | in[bit >> 3] >> (7 - (bit & 7)) & 1;
        return v;
    }

    /** Fills left and right with the next frame. Returns false at the end. */
    boolean frame(float[] left, float[] right) {
        for (;; at++) {                            // find a header
            if (at + 4 > in.length) return false;
            if ((in[at] & 255) == 255 && (in[at + 1] & 0xFE) == 0xF4 && (in[at + 2] & 0xF0) != 0xF0 && (in[at + 2] & 0xF0) != 0 && (in[at + 2] & 12) != 12) break;
        }
        rate = RATE[in[at + 2] >> 2 & 3];
        int size = 144000 * KBPS[in[at + 2] >> 4 & 15] / rate + (in[at + 2] >> 1 & 1), mode = in[at + 3] >> 6 & 3;
        if (at + size > in.length) return false;
        channels = mode == 3 ? 1 : 2;
        int joint = mode == 1 ? ((in[at + 3] >> 4 & 3) + 1) * 4 : 32;
        bit = (at + ((in[at + 1] & 1) == 0 ? 6 : 4)) * 8;
        int[][] steps = new int[2][32], share = new int[2][32], scale = new int[2][96];
        for (int b = 0; b < 30; b++) {
            int kind = b < 4 ? 0 : b < 11 ? 1 : 2;
            for (int c = 0; c < channels; c++) steps[c][b] = c == 1 && b >= joint ? steps[0][b] : STEPS[kind][bits(4 - kind)];
        }
        for (int b = 0; b < 30; b++) for (int c = 0; c < channels; c++) if (steps[c][b] > 0) share[c][b] = bits(2);
        for (int b = 0; b < 30; b++) for (int c = 0; c < channels; c++) {
            if (steps[c][b] == 0) continue;
            int s = share[c][b], p = bits(6), q = s == 2 ? p : bits(6), r = s == 0 ? bits(6) : q;
            if (s == 1) q = p;                     // 0: three; 1: first two share; 2: one for all; 3: last two share
            scale[c][b * 3] = p;
            scale[c][b * 3 + 1] = q;
            scale[c][b * 3 + 2] = r;
        }
        float[][][] band = new float[2][3][32];
        float[] three = new float[3];
        for (int g = 0; g < 12; g++) {
            for (int b = 0; b < 32; b++) for (int c = 0; c < channels; c++) {
                int n = steps[c][b];
                if (n == 0) { for (int i = 0; i < 3; i++) band[c][i][b] = 0; continue; }
                if (c == 0 || b < joint) {
                    if (n == 3 || n == 5 || n == 9) {
                        int v = bits(n == 3 ? 5 : n == 5 ? 7 : 10);
                        for (int i = 0; i < 3; i++, v /= n) three[i] = (2 * (v % n) + 1 - n) / (float) n;
                    } else {
                        int w = 32 - Integer.numberOfLeadingZeros(n);
                        for (int i = 0; i < 3; i++) three[i] = (2 * bits(w) + 1 - n) / (float) n;
                    }
                }                                  // otherwise the right shares the left's samples
                for (int i = 0; i < 3; i++) band[c][i][b] = three[i] * SCALE[scale[c][b * 3 + g / 4]];
            }
            for (int i = 0; i < 3; i++) {
                synthesise(0, band[0][i], left, (g * 3 + i) * 32);
                if (channels == 2) synthesise(1, band[1][i], right, (g * 3 + i) * 32);
            }
        }
        if (channels == 1 && right != left) System.arraycopy(left, 0, right, 0, FRAME);
        at += size;
        return true;
    }

    private void synthesise(int c, float[] band, float[] out, int o) {
        float[] v = past[c];
        int n = newest[c] = newest[c] - 64 & 1023;
        for (int i = 0; i < 64; i++) {
            float s = 0;
            float[] t = TURN[i];
            for (int k = 0; k < 30; k++) s += t[k] * band[k];
            v[n + i] = s;
        }
        for (int j = 0; j < 32; j++) {
            float s = 0;
            for (int i = 0; i < 16; i++) s += WINDOW[i * 32 + j] * v[n + i * 64 + (i & 1) * 32 + j & 1023];
            out[o + j] = s;
        }
    }
}
