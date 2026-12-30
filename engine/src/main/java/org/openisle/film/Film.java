package org.openisle.film;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Plays the pictures of a Bink film, version i. How the format works, and its fixed tables (bink.tables), were learnt
 * from FFmpeg's decoder, which is free software under the LGPL. See docs/FILM_FORMAT.md. Any sound in the film is passed over.
 */
public final class Film implements Closeable {
    private static final int TYPES = 0, SMALL = 1, COLOURS = 2, PATTERNS = 3, ACROSS = 4, DOWN = 5, FIRST = 6, CHANGE = 7, RUNS = 8;
    private static final int[][] INTRA = new int[16][64], INTER = new int[16][64];
    private static final int[][] SHAPES = new int[16][64], LENGTHS = new int[16][16], CODES = new int[16][16];
    private static final int[] SCAN = new int[64];
    private static final short[][] LOOKUP = new short[16][];      // by the next seven bits: length, then which
    private static final boolean READY = tables();

    private static boolean tables() {
        byte[] t = new byte[0x2640];
        try (InputStream in = Film.class.getResourceAsStream("bink.tables")) {
            if (in == null) return false;
            new DataInputStream(in).readFully(t);
        } catch (IOException e) {
            return false;
        }
        ByteBuffer b = ByteBuffer.wrap(t).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < 1024; i++) {
            INTER[i >> 6][i & 63] = b.getInt(i * 4);
            INTRA[i >> 6][i & 63] = b.getInt(0x1000 + i * 4);
            SHAPES[i >> 6][i & 63] = t[0x2000 + i];
        }
        for (int i = 0; i < 256; i++) { LENGTHS[i >> 4][i & 15] = t[0x2400 + i]; CODES[i >> 4][i & 15] = t[0x2500 + i] & 255; }
        for (int i = 0; i < 64; i++) SCAN[i] = t[0x2600 + i];
        for (int k = 0; k < 16; k++) {
            LOOKUP[k] = new short[128];
            for (int s = 0; s < 16; s++) for (int v = CODES[k][s]; v < 128; v += 1 << LENGTHS[k][s]) LOOKUP[k][v] = (short) (LENGTHS[k][s] << 8 | s);
        }
        return true;
    }

    /** One of the lists each row of blocks draws from. */
    private static final class Bundle {
        int bits;                                  // how long its lengths are
        int code;
        final int[] symbols = new int[16];
        int[] data;
        int end, next;
        boolean over;
    }

    public final int width, height, frames;
    public final double rate;
    private final RandomAccessFile file;
    private final int[] offsets;
    private final int tracks;
    private byte[][] now = new byte[3][], before = new byte[3][];
    private final int[] wide = new int[3];         // bytes in a row of each plane
    private final Bundle[] bundles = new Bundle[9];
    private final Bundle[] highs = new Bundle[16];
    private int lastHigh, at;

    private byte[] in;
    private int bit, bits;

    public Film(Path p) throws IOException {
        if (!READY) throw new IOException("the film tables are missing");
        file = new RandomAccessFile(p.toFile(), "r");
        try {
            byte[] h = new byte[44];
            file.readFully(h);
            ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
            if (b.getInt(0) != 0x694B4942) throw new IOException("not a film I can play");
            frames = b.getInt(8);
            width = b.getInt(20);
            height = b.getInt(24);
            rate = b.getInt(28) / (double) Math.max(1, b.getInt(32));
            tracks = b.getInt(40);
            if (width < 8 || height < 8 || width > 4096 || height > 4096 || frames < 1 || frames > 1_000_000 || tracks < 0 || tracks > 32 || (b.getInt(36) & 0x100000) != 0) throw new IOException("a damaged film");
            file.seek(44 + tracks * 12L);
            byte[] o = new byte[frames * 4 + 4];
            file.readFully(o);
            ByteBuffer ob = ByteBuffer.wrap(o).order(ByteOrder.LITTLE_ENDIAN);
            offsets = new int[frames + 1];
            for (int i = 0; i <= frames; i++) offsets[i] = ob.getInt(i * 4) & ~1;
        } catch (IOException | RuntimeException e) {
            file.close();
            throw e instanceof IOException ? (IOException) e : new IOException("a damaged film", e);
        }
        for (int k = 0; k < 3; k++) {
            wide[k] = k == 0 ? (width + 15) / 16 * 16 : (width + 15) / 16 * 8;
            int high = k == 0 ? (height + 15) / 16 * 16 : (height + 15) / 16 * 8;
            now[k] = new byte[wide[k] * high];
            before[k] = new byte[wide[k] * high];
        }
        for (int i = 0; i < 9; i++) { bundles[i] = new Bundle(); bundles[i].data = new int[(width + 15) / 8 * 64 + 1024]; }
        for (int i = 0; i < 16; i++) highs[i] = new Bundle();
    }

    public int at() { return at; }
    @Override public void close() throws IOException { file.close(); }

    /** Moves on to the next picture. Returns false at the end. */
    public boolean next() throws IOException {
        if (at >= frames) return false;
        file.seek(offsets[at] & 0xFFFFFFFFL);
        int size = offsets[at + 1] - offsets[at];
        if (at == frames - 1 && size <= 0) size = (int) (file.length() - offsets[at]);
        if (size < 0 || size > 1 << 26) throw new IOException("a damaged film");
        in = new byte[size + 16];
        file.readFully(in, 0, (int) Math.min(size, file.length() - file.getFilePointer()));
        int from = 0;
        for (int t = 0; t < tracks; t++) from += 4 + (in[from] & 255 | (in[from + 1] & 255) << 8 | (in[from + 2] & 255) << 16 | (in[from + 3] & 255) << 24);
        bit = from * 8 + 32;
        bits = size * 8;
        byte[][] swap = before;
        before = now;
        now = swap;
        try {
            for (int k = 0; k < 3; k++) {
                if (bit >= bits) { System.arraycopy(before[k == 0 ? 0 : 3 - k], 0, now[k == 0 ? 0 : 3 - k], 0, now[k == 0 ? 0 : 1].length); continue; }
                plane(k == 0 ? 0 : 3 - k);
                bit = bit + 31 & ~31;
            }
        } catch (ArrayIndexOutOfBoundsException e) {
            throw new IOException("a damaged film", e);
        }
        at++;
        return true;
    }

    /** One plane as it is, for checking. */
    public byte[] plane(int k, int w, int h) {
        byte[] out = new byte[w * h];
        for (int y = 0; y < h; y++) System.arraycopy(now[k], y * wide[k], out, y * w, w);
        return out;
    }

    /** Puts the picture into packed 0xRRGGBB dots, width by height. */
    public void paint(int[] px) {
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int l = (now[0][y * wide[0] + x] & 255) * 76309 - 1220944 >> 16, c = (y >> 1) * wide[1] + (x >> 1), u = (now[1][c] & 255) - 128, v = (now[2][c] & 255) - 128;
            int r = l + (104597 * v >> 16), g = l - (25675 * u + 53279 * v >> 16), b = l + (132201 * u >> 16);
            px[y * width + x] = clamp(r) << 16 | clamp(g) << 8 | clamp(b);
        }
    }

    private static int clamp(int v) { return v < 0 ? 0 : v > 255 ? 255 : v; }

    // ---- bits, lowest first

    private int peek(int n) {
        int o = bit >> 3;
        long v = (in[o] & 255L) | (in[o + 1] & 255L) << 8 | (in[o + 2] & 255L) << 16 | (in[o + 3] & 255L) << 24 | (in[o + 4] & 255L) << 32;
        return (int) (v >>> (bit & 7)) & (1 << n) - 1;
    }
    private int take(int n) { int v = peek(n); bit += n; return v; }
    private boolean yes() { boolean v = (in[bit >> 3] >> (bit & 7) & 1) != 0; bit++; return v; }
    private int signed(int v) { return v != 0 && yes() ? -v : v; }
    private int symbol(Bundle b) { int l = LOOKUP[b.code][peek(7)]; bit += l >> 8; return b.symbols[l & 15]; }

    private void tree(Bundle b) {
        b.code = take(4);
        int[] s = b.symbols;
        for (int i = 0; i < 16; i++) s[i] = i;
        if (b.code == 0) return;
        if (yes()) {                               // some come first, in this order; the rest follow
            int n = take(3);
            boolean[] used = new boolean[16];
            for (int i = 0; i <= n; i++) { s[i] = take(4); used[s[i]] = true; }
            for (int i = 0; i < 16 && n < 15; i++) if (!used[i]) s[++n] = i;
            return;
        }
        int n = take(2);                           // or shuffled together, in ever larger piles
        int[] from = s.clone(), to = new int[16];
        for (int i = 0; i <= n; i++) {
            int size = 1 << i;
            for (int t = 0; t < 16; t += size * 2) {
                int a = t, c = t + size, o = t;
                while (a < t + size && c < t + size * 2) to[o++] = from[yes() ? c++ : a++];
                while (a < t + size) to[o++] = from[a++];
                while (c < t + size * 2) to[o++] = from[c++];
            }
            int[] x = from;
            from = to;
            to = x;
        }
        System.arraycopy(from, 0, s, 0, 16);
    }

    // ---- the lists

    /** How many more a list gets now; 0 for none. */
    private int more(Bundle b) {
        if (b.over || b.end > b.next) return 0;
        int n = take(b.bits);
        if (n == 0) b.over = true;
        return n;
    }

    private void fill(Bundle b, int n, int v) { Arrays.fill(b.data, b.end, b.end + n, v); b.end += n; }

    private void types(Bundle b) {
        int n = more(b);
        if (n == 0) return;
        if (yes()) { fill(b, n, take(4)); return; }
        int last = 0;
        for (int stop = b.end + n; b.end < stop;) {
            int v = symbol(b);
            if (v < 12) b.data[b.end++] = last = v; else fill(b, new int[] {4, 8, 12, 32}[v - 12], last);
        }
    }

    private void runs(Bundle b) {
        int n = more(b);
        if (n == 0) return;
        if (yes()) { fill(b, n, take(4)); return; }
        while (n-- > 0) b.data[b.end++] = symbol(b);
    }

    private void moves(Bundle b) {
        int n = more(b);
        if (n == 0) return;
        if (yes()) { fill(b, n, signed(take(4))); return; }
        while (n-- > 0) b.data[b.end++] = signed(symbol(b));
    }

    private void shapes(Bundle b) {
        for (int n = more(b); n > 0; n--) { int v = symbol(b); b.data[b.end++] = v | symbol(b) << 4; }
    }

    private int colour(Bundle b) {
        lastHigh = symbol(highs[lastHigh]);
        return lastHigh << 4 | symbol(b);
    }

    private void colours(Bundle b) {
        int n = more(b);
        if (n == 0) return;
        if (yes()) { fill(b, n, colour(b)); return; }
        while (n-- > 0) b.data[b.end++] = colour(b);
    }

    private void levels(Bundle b, boolean sign) {
        int n = more(b);
        if (n == 0) return;
        int v = take(sign ? 10 : 11);
        if (sign) v = signed(v);
        b.data[b.end++] = v;
        for (n--; n > 0; n -= 8) {
            int size = take(4);
            for (int j = Math.min(n, 8); j > 0; j--) {
                if (size > 0) v += signed(take(size));
                b.data[b.end++] = v;
            }
        }
    }

    private int from(int list) { Bundle b = bundles[list]; return b.data[b.next++]; }

    private static int length(int v) { return 32 - Integer.numberOfLeadingZeros(v + 511); }

    // ---- pictures

    private final int[] block = new int[64], found = new int[64];

    private void plane(int k) {
        boolean small = k > 0;
        int across = small ? (width + 15) >> 4 : (width + 7) >> 3, down = small ? (height + 15) >> 4 : (height + 7) >> 3, row = wide[k];
        int w = Math.max(small ? width >> 1 : width, 8) + 7 & ~7;
        bundles[TYPES].bits = bundles[FIRST].bits = bundles[CHANGE].bits = bundles[ACROSS].bits = bundles[DOWN].bits = length(w >> 3);
        bundles[SMALL].bits = length(w >> 4);
        bundles[COLOURS].bits = length(across * 64);
        bundles[PATTERNS].bits = length(across << 3);
        bundles[RUNS].bits = length(across * 48);
        for (int i = 0; i < 9; i++) {
            Bundle b = bundles[i];
            if (i == COLOURS) { for (Bundle h : highs) tree(h); lastHigh = 0; }
            if (i != FIRST && i != CHANGE) tree(b);
            b.end = b.next = 0;
            b.over = false;
        }
        byte[] to = now[k], old = before[k];
        for (int by = 0; by < down; by++) {
            for (Bundle b : bundles) if (b.next > 0) { // keep only what hasn't been used
                System.arraycopy(b.data, b.next, b.data, 0, b.end - b.next);
                b.end -= b.next;
                b.next = 0;
            }
            types(bundles[TYPES]);
            types(bundles[SMALL]);
            colours(bundles[COLOURS]);
            shapes(bundles[PATTERNS]);
            moves(bundles[ACROSS]);
            moves(bundles[DOWN]);
            levels(bundles[FIRST], false);
            levels(bundles[CHANGE], true);
            runs(bundles[RUNS]);
            for (int bx = 0; bx < across; bx++) {
                int o = by * 8 * row + bx * 8, type = from(TYPES);
                if (type == 1 && (by & 1) == 1) { bx++; continue; } // the lower half of a large one
                switch (type) {
                    case 0: copy(old, o, to, o, row); break;
                    case 1: {
                        int kind = from(SMALL);
                        byte[] d = eight;
                        if (kind == 6) { byte v = (byte) from(COLOURS); for (int y = 0; y < 16; y++) Arrays.fill(to, o + y * row, o + y * row + 16, v); }
                        else {
                            plain(kind, d, 0, 8);
                            for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) to[o + y * row + x] = d[(y >> 1) * 8 + (x >> 1)];
                        }
                        bx++;
                        break;
                    }
                    case 2: moved(old, to, o, row); break;
                    case 4:
                        moved(old, to, o, row);
                        Arrays.fill(block, 0);
                        residue(take(7));
                        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) to[o + y * row + x] += block[y * 8 + x];
                        break;
                    case 7:
                        moved(old, to, o, row);
                        Arrays.fill(block, 0);
                        block[0] = from(CHANGE);
                        waves(INTER);
                        turn();
                        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) to[o + y * row + x] = (byte) (to[o + y * row + x] + block[y * 8 + x]);
                        break;
                    default: plain(type, to, o, row);
                }
            }
        }
    }

    private final byte[] eight = new byte[64];

    /** The kinds that don't look back at the last picture. */
    private void plain(int type, byte[] to, int o, int row) {
        switch (type) {
            case 3: {
                int[] order = SHAPES[take(4)];
                int i = 0;
                do {
                    int n = from(RUNS) + 1;
                    if (yes()) { byte v = (byte) from(COLOURS); while (n-- > 0) { int p = order[i++]; to[o + (p >> 3) * row + (p & 7)] = v; } }
                    else while (n-- > 0) { int p = order[i++]; to[o + (p >> 3) * row + (p & 7)] = (byte) from(COLOURS); }
                } while (i < 63);
                if (i == 63) { int p = order[63]; to[o + (p >> 3) * row + (p & 7)] = (byte) from(COLOURS); }
                break;
            }
            case 5:
                Arrays.fill(block, 0);
                block[0] = from(FIRST);
                waves(INTRA);
                turn();
                for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) to[o + y * row + x] = (byte) block[y * 8 + x];
                break;
            case 6: { byte v = (byte) from(COLOURS); for (int y = 0; y < 8; y++) Arrays.fill(to, o + y * row, o + y * row + 8, v); break; }
            case 8: {
                byte a = (byte) from(COLOURS), b = (byte) from(COLOURS);
                for (int y = 0; y < 8; y++) { int v = from(PATTERNS); for (int x = 0; x < 8; x++) to[o + y * row + x] = (v >> x & 1) != 0 ? b : a; }
                break;
            }
            case 9: for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) to[o + y * row + x] = (byte) from(COLOURS); break;
            default: throw new ArrayIndexOutOfBoundsException("block type " + type);
        }
    }

    private static void copy(byte[] a, int from, byte[] b, int to, int row) { for (int y = 0; y < 8; y++) System.arraycopy(a, from + y * row, b, to + y * row, 8); }
    private void moved(byte[] old, byte[] to, int o, int row) { int x = from(ACROSS), y = from(DOWN); copy(old, o + y * row + x, to, o, row); }

    // ---- waves: which are there is told by halving groups of four

    private final int[] places = new int[128], modes = new int[128];

    private int level(int n) { int t = n == 0 ? 1 : take(n) | 1 << n; return yes() ? -t : t; }

    private void waves(int[][] scales) {
        int first = 64, last = 64, count = 0;
        int[] start = {4, 24, 44, 1, 2, 3};
        for (int i = 0; i < 6; i++) { places[last] = start[i]; modes[last++] = i < 3 ? 0 : 3; }
        for (int n = take(4) - 1; n >= 0; n--) {
            for (int p = first; p < last;) {
                if ((places[p] | modes[p]) == 0 || !yes()) { p++; continue; }
                int c = places[p], mode = modes[p];
                if (mode == 1) {
                    modes[p] = 2;
                    for (int i = 0; i < 3; i++) { c += 4; places[last] = c; modes[last++] = 2; }
                } else if (mode == 3) {
                    block[SCAN[c]] = level(n);
                    found[count++] = c;
                    places[p] = modes[p] = 0;
                    p++;
                } else {
                    if (mode == 0) { places[p] = c + 4; modes[p] = 1; } else { places[p] = modes[p] = 0; p++; }
                    for (int i = 0; i < 4; i++, c++) {
                        if (yes()) { places[--first] = c; modes[first] = 3; }
                        else { block[SCAN[c]] = level(n); found[count++] = c; }
                    }
                }
            }
        }
        int[] q = scales[take(4)];
        block[0] = block[0] * q[0] >> 11;
        for (int i = 0; i < count; i++) { int c = found[i]; block[SCAN[c]] = block[SCAN[c]] * q[c] >> 11; }
    }

    private void residue(int left) {
        int first = 64, last = 64, count = 0;
        int[] start = {4, 24, 44, 0};
        for (int i = 0; i < 4; i++) { places[last] = start[i]; modes[last++] = i < 3 ? 0 : 2; }
        for (int mask = 1 << take(3); mask != 0; mask >>= 1) {
            for (int i = 0; i < count; i++) {
                if (!yes()) continue;
                block[found[i]] += block[found[i]] < 0 ? -mask : mask;
                if (--left < 0) return;
            }
            for (int p = first; p < last;) {
                if ((places[p] | modes[p]) == 0 || !yes()) { p++; continue; }
                int c = places[p], mode = modes[p];
                if (mode == 1) {
                    modes[p] = 2;
                    for (int i = 0; i < 3; i++) { c += 4; places[last] = c; modes[last++] = 2; }
                } else if (mode == 3) {
                    found[count++] = SCAN[c];
                    block[SCAN[c]] = yes() ? -mask : mask;
                    places[p] = modes[p] = 0;
                    p++;
                    if (--left < 0) return;
                } else {
                    if (mode == 0) { places[p] = c + 4; modes[p] = 1; } else { places[p] = modes[p] = 0; p++; }
                    for (int i = 0; i < 4; i++, c++) {
                        if (yes()) { places[--first] = c; modes[first] = 3; }
                        else {
                            found[count++] = SCAN[c];
                            block[SCAN[c]] = yes() ? -mask : mask;
                            if (--left < 0) return;
                        }
                    }
                }
            }
        }
    }

    /** From waves back to dots. */
    private void turn() {
        for (int i = 0; i < 8; i++) line(i, 8, 0, 0);
        for (int i = 0; i < 64; i += 8) line(i, 1, 0x7F, 8);
    }

    private void line(int o, int s, int add, int shift) {
        int[] b = block;
        int a0 = b[o] + b[o + 4 * s], a1 = b[o] - b[o + 4 * s], a2 = b[o + 2 * s] + b[o + 6 * s], a3 = 2896 * (b[o + 2 * s] - b[o + 6 * s]) >> 11;
        int a4 = b[o + 5 * s] + b[o + 3 * s], a5 = b[o + 5 * s] - b[o + 3 * s], a6 = b[o + s] + b[o + 7 * s], a7 = b[o + s] - b[o + 7 * s];
        int b0 = a4 + a6, b1 = 3784 * (a5 + a7) >> 11, b2 = (-5352 * a5 >> 11) - b0 + b1, b3 = (2896 * (a6 - a4) >> 11) - b2, b4 = (2217 * a7 >> 11) + b3 - b1;
        b[o] = a0 + a2 + b0 + add >> shift;
        b[o + s] = a1 + a3 - a2 + b2 + add >> shift;
        b[o + 2 * s] = a1 - a3 + a2 + b3 + add >> shift;
        b[o + 3 * s] = a0 - a2 - b4 + add >> shift;
        b[o + 4 * s] = a0 - a2 + b4 + add >> shift;
        b[o + 5 * s] = a1 - a3 + a2 - b3 + add >> shift;
        b[o + 6 * s] = a1 + a3 - a2 - b2 + add >> shift;
        b[o + 7 * s] = a0 + a2 - b0 + add >> shift;
    }
}
