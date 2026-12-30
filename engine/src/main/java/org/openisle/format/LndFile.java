package org.openisle.format;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

/** Reader for .lnd landscape files. The layout is described in docs/LND_FORMAT.md. */
public final class LndFile {
    public static final int CELLS = 16;            // cells per block side
    public static final int VERTS = CELLS + 1;     // vertices per block side
    public static final int TEX = 256;             // side of material, noise and bump maps
    private static final int HEADER = 0x41C;

    /** One 16x16-cell square of land. Vertex arrays are indexed [x * 17 + z]. */
    public static final class Block {
        public int gridX, gridZ;
        public final int[] altitude = new int[VERTS * VERTS];
        public final int[] light = new int[VERTS * VERTS];
        public final int[] flags = new int[VERTS * VERTS];

        public int country(int i) { return flags[i] & 0x0F; }
        public boolean water(int i) { return (flags[i] & 0x10) != 0; }
        public boolean coast(int i) { return (flags[i] & 0x20) != 0; }
        /** True when the cell is cut from (x+1,z) to (x,z+1) instead of (x,z) to (x+1,z+1). */
        public boolean split(int i) { return (flags[i] & 0x80) != 0; }
    }

    public Block[] blocks;
    /** [country][altitude * 3] = first material, second material, weight of the first (0-255). */
    public int[][] countries;
    /** [material][row * 256 + column], packed 0xRRGGBB. */
    public int[][] materials;
    public byte[] noise = new byte[TEX * TEX];
    public byte[] bump = new byte[TEX * TEX];

    public static LndFile read(Path file) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
        try {
            return parse(b);
        } catch (RuntimeException e) {
            throw new IOException(file.getFileName() + " is not a landscape file I can read: " + e, e);
        }
    }

    private static LndFile parse(ByteBuffer b) throws IOException {
        int blockCount = b.getInt(0) - 1;          // the stored count includes an empty block 0
        int materialCount = b.getInt(0x404);
        int countryCount = b.getInt(0x408);
        int blockSize = b.getInt(0x40C);
        int materialSize = b.getInt(0x410);
        int countrySize = b.getInt(0x414);
        int farTextures = b.getInt(0x418);
        if (blockCount < 1 || blockCount > 255 || blockSize != 2520
                || materialSize != 2 + TEX * TEX * 2 || countrySize != 4 + 256 * 12
                || materialCount < 1 || materialCount > 256 || countryCount < 1 || countryCount > 16
                || farTextures < 0 || farTextures > 64) {
            throw new IOException("unexpected header values");
        }
        int pos = HEADER;
        for (int i = 0; i < farTextures; i++) {     // pre-baked distant textures: not used yet
            int size = b.getInt(pos + 16);
            if (size < 4) throw new IOException("bad distant texture size");
            pos = Math.addExact(pos + 16, size);
        }
        LndFile f = new LndFile();
        f.blocks = new Block[blockCount];
        for (int n = 0; n < blockCount; n++, pos += blockSize) {
            Block k = new Block();
            for (int i = 0; i < VERTS * VERTS; i++) {
                int c = pos + i * 8;
                k.light[i] = b.get(c + 3) & 255;
                k.altitude[i] = b.get(c + 4) & 255;
                k.flags[i] = b.get(c + 6) & 255;
                if (k.country(i) >= countryCount) throw new IOException("bad country index");
            }
            k.gridX = b.getInt(pos + 2312 + 12);
            k.gridZ = b.getInt(pos + 2312 + 16);
            if (k.gridX < 0 || k.gridX > 31 || k.gridZ < 0 || k.gridZ > 31) throw new IOException("bad block position");
            f.blocks[n] = k;
        }
        f.countries = new int[countryCount][256 * 3];
        for (int n = 0; n < countryCount; n++, pos += countrySize) {
            for (int i = 0; i < 256 * 3; i++) {
                int v = b.getInt(pos + 4 + i * 4);
                if (i % 3 == 2) {
                    if (v < 0 || v > 255) v = 255;  // LandT.lnd has uninitialised weights (0xCDCDCDCD)
                } else if (v < 0 || v >= materialCount) {
                    throw new IOException("bad country table");
                }
                f.countries[n][i] = v;
            }
        }
        f.materials = new int[materialCount][TEX * TEX];
        for (int n = 0; n < materialCount; n++, pos += materialSize) {
            for (int i = 0; i < TEX * TEX; i++) {
                int v = b.getShort(pos + 2 + i * 2);
                int r = (v >> 10) & 31, g = (v >> 5) & 31, bl = v & 31;
                f.materials[n][i] = (r << 3 | r >> 2) << 16 | (g << 3 | g >> 2) << 8 | (bl << 3 | bl >> 2);
            }
        }
        ByteBuffer d = b.duplicate();
        d.position(pos);
        d.get(f.noise);
        d.get(f.bump);
        return f;
    }
}
