package org.openisle.format;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Reader for AllMeshes.g3d: every shared model and its textures. See docs/MODEL_FORMAT.md. */
public final class ModelArchive {
    /** Mipmapped ARGB image, level 0 first. Row = v, column = u. */
    public static final class Texture {
        public final int size;
        public final int[][] mips;

        public Texture(int size, int[] base) {
            this.size = size;
            int n = 1;
            while (size >> n >= 4) n++;
            mips = new int[n][];
            mips[0] = base;
            for (int l = 1; l < n; l++) {
                int s = size >> l;
                int[] p = mips[l - 1], q = mips[l] = new int[s * s];
                for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) {
                    int i = y * 2 * s * 2 + x * 2, a = p[i], b = p[i + 1], c = p[i + s * 2], d = p[i + s * 2 + 1], out = 0;
                    for (int k = 0; k < 32; k += 8) out |= ((a >>> k & 255) + (b >>> k & 255) + (c >>> k & 255) + (d >>> k & 255) >> 2) << k;
                    q[y * s + x] = out;
                }
            }
        }
    }

    /** Triangles sharing one material. */
    public static final class Part {
        public static final int NEAR = 0x20000000, MIDDLE = 0x40000000, FAR = 0x80000000;
        public int detail;                         // which distances this part is for
        public float[] pos, normal, uv;
        public int[] index;
        public Texture texture;                    // null = plain colour
        public boolean over;                       // drawn after the sea and sky, not under them
        /** For a turning funnel, else null: how far its skin has slid round and out, how much more at the middle, how far it is twisted at the rim; whether it darkens inwards and thins outwards (0 or 1); how strongly it shines. */
        public float[] swirl;
        public boolean light;                      // made of light: never hides what is behind it
        public int skin;                           // the texture's number in the file
        public int place = -1;                     // which piece of the model's first body this is, as the file counts them
        public boolean live;                       // its points move from one picture to the next, as hair does
        public int colour, alphaCut;               // alphaCut 0 = solid
        public boolean blend;                      // see-through by the skin's alpha
        /** For bodies with a skeleton (else null): each bone's parent, each vertex's bone, and shapes relative to it. */
        public int[] parents, bone;
        public float[] bonePos, boneNormal;
        /** Baked light, multiplied over the texture, with its own coordinates; or null. */
        public Texture lightMap;
        public float[] uv2;
        /** Extra brightness per vertex, or null. */
        public float[] shade;
        /** Model-space transform of every bone at rest, 12 numbers each. */
        public float[] rest;

        /** The same, with its points somewhere else. For things without a skeleton. */
        public Part moved(float[] to) {
            Part q = new Part();
            q.detail = detail; q.pos = to; q.normal = normal; q.uv = uv; q.index = index; q.texture = texture; q.skin = skin; q.colour = colour; q.alphaCut = alphaCut;
            q.light = light;
            q.blend = blend; q.lightMap = lightMap; q.uv2 = uv2; q.shade = shade;
            return q;
        }
    }

    public static final class Model {
        public final List<Part> parts = new ArrayList<>();
        public float radius, height;               // around the model's origin
        /** Marked places, as x y z: for a building, first its door, then its chimney. */
        public float[][] points = new float[0][];
        public float base;                         // how much ground it takes up, if set

        /** The lowest part of it, for something still being built: from 0 for none to 1 for all. */
        public Model upTo(float share) {
            float cut = Math.max(0.05f * height, height * share);
            Model m = new Model();
            m.radius = radius; m.base = base; m.height = cut; m.points = points;
            for (Part p : parts) {
                float[] to = p.pos.clone();
                for (int i = 1; i < to.length; i += 3) to[i] = Math.min(cut, to[i]);
                m.parts.add(p.moved(to));
            }
            return m;
        }

        /** Its skeleton: each bone's parent; or null. */
        public int[] bones() {
            for (Part p : parts) if (p.parents != null) return p.parents;
            return null;
        }

        /** Whether a clip with this many bones was made for a skeleton like this one. */
        public boolean fits(int bones) {
            for (Part p : parts) if (p.parents != null && p.parents.length == bones) return true;
            return false;
        }
    }

    private final Map<Integer, Texture> textures = new HashMap<>();
    private final Map<Integer, Model> models = new HashMap<>();
    private ByteBuffer meshes;
    private int count;
    private Texture fallback;
    private boolean blending;                      // draw type 4 parts; in the shared archive they are glows, left out

    public int size() { return count; }

    public static ModelArchive read(Path file) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
        ModelArchive a = new ModelArchive();
        try {
            if (!tag(b, 0, 8).equals("LiOnHeAd")) throw new IOException("not a model archive");
            for (int o = 8; o + 36 <= b.capacity(); ) {
                String name = tag(b, o, 32);
                int size = b.getInt(o + 32), p = o + 36;
                if (size < 0 || size > b.capacity() - p) throw new IOException("bad section size");
                if (name.equals("MESHES")) a.meshes = slice(b, p, size);
                else if (name.matches("[0-9a-f]+")) a.textures.put(b.getInt(p + 4), texture(b, p));
                o = p + size;
            }
            if (a.meshes == null || !tag(a.meshes, 0, 4).equals("MKJC")) throw new IOException("no models inside");
            a.count = a.meshes.getInt(4);
        } catch (RuntimeException e) {
            throw new IOException(file.getFileName() + " is damaged: " + e, e);
        }
        return a;
    }

    /** Reads a model file that carries its own 16-bit skins, as creatures do. */
    public static Model readSingle(Path file) throws IOException { return readSingle(file, null); }

    /** As above. The temple's outer shell names a skin it leaves out; fallback fills any such gap. */
    public static Model readSingle(Path file, Texture fallback) throws IOException {
        byte[] raw = Files.readAllBytes(file);
        if (file.getFileName().toString().toLowerCase().endsWith(".zzz")) raw = unpack(raw);
        return readSingle(ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN), file.getFileName().toString(), fallback);
    }

    static Model readSingle(ByteBuffer b, String name, Texture fallback) throws IOException {
        try {
            if (!tag(b, 0, 4).equals("L3D0")) throw new IOException("not a model");
            ModelArchive a = new ModelArchive();
            a.blending = true;
            a.fallback = fallback;
            int skins = b.getInt(56), list = b.getInt(60);
            for (int i = 0; i < skins && i < 64; i++) {
                if (list < 0 || list + i * 4 + 4 > b.capacity()) break;
                int o = b.getInt(list + i * 4);
                if (o < 0 || o + 4L + 256 * 256 * 2 > b.capacity()) continue; // shape-only files leave their skins out
                a.textures.put(b.getInt(o), skin(b, o + 4));
            }
            return a.parse(b);
        } catch (RuntimeException e) {
            throw new IOException(name + " is not a creature model I can read: " + e, e);
        }
    }

    /** 256x256 pixels, 4 bits each of alpha, red, green, blue. */
    private static Texture skin(ByteBuffer b, int o) {
        int[] out = new int[256 * 256];
        for (int k = 0; k < out.length; k++) {
            int v = b.getShort(o + k * 2) & 0xFFFF;
            out[k] = (v >> 12) * 17 << 24 | (v >> 8 & 15) * 17 << 16 | (v >> 4 & 15) * 17 << 8 | (v & 15) * 17;
        }
        return new Texture(256, out);
    }

    /** A loose skin file: a 16-byte header, then pixels as above. */
    public static Texture readSkin(Path file) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
        if (b.capacity() < 16 + 256 * 256 * 2) throw new IOException(file.getFileName() + " is too short");
        return skin(b, 16);
    }

    /** .zzz files: u32 unpacked size, then zlib data. */
    static byte[] unpack(byte[] raw) throws IOException {
        int size = raw.length < 4 ? -1 : ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).getInt();
        if (size < 0 || size > 64 << 20) throw new IOException("bad unpacked size");
        byte[] out = new byte[size];
        java.util.zip.Inflater z = new java.util.zip.Inflater();
        try {
            z.setInput(raw, 4, raw.length - 4);
            for (int n = 0; n < size; ) {
                int k = z.inflate(out, n, size - n);
                if (k == 0) throw new IOException("packed data ends early");
                n += k;
            }
        } catch (java.util.zip.DataFormatException e) {
            throw new IOException("damaged packed data", e);
        } finally {
            z.end();
        }
        return out;
    }

    /** Returns null for an empty or unreadable model. */
    public synchronized Model model(int id) {
        if (id < 0 || id >= count) return null;
        if (!models.containsKey(id)) {
            Model m = null;
            try {
                int start = meshes.getInt(8 + id * 4);
                m = parse(slice(meshes, start, meshes.capacity() - start));
                if (m.parts.isEmpty() && id < ISLE) { solid = true; m = parse(slice(meshes, start, meshes.capacity() - start)); }
            } catch (RuntimeException e) { /* leave it null */ } finally { solid = false; }
            models.put(id, m == null || m.parts.isEmpty() ? null : m);
        }
        return models.get(id);
    }

    private final Map<Integer, Model> bright = new HashMap<>();

    /** A model that is made of light, such as a miracle's: its see-through parts are kept. Null if there is none. */
    public synchronized Model glow(int id) {
        if (id < 0 || id >= count) return null;
        if (!bright.containsKey(id)) {
            glowing = true;
            Model m = null;
            try {
                int start = meshes.getInt(8 + id * 4);
                m = parse(slice(meshes, start, meshes.capacity() - start));
            } catch (RuntimeException e) { /* leave it null */ } finally { glowing = false; }
            bright.put(id, m == null || m.parts.isEmpty() ? null : m);
        }
        return bright.get(id);
    }
    private boolean glowing;
    /** Creature Isle's own models come first, and some are made of nothing but surfaces that elsewhere are glows: a ballista's bow, a flower. */
    private static final int ISLE = 100;
    private boolean solid;

    /** One of the shared skins by its number, or null. */
    public Texture skin(int n) { return textures.get(n); }

    private Model parse(ByteBuffer b) {
        Model m = new Model();
        int subs = b.getInt(12), table = b.getInt(16);
        int marks = b.capacity() < 72 ? 0 : b.getInt(64), where = marks > 0 ? b.getInt(68) : 0;
        if (marks > 0 && marks < 64 && where > 0 && where + marks * 12L <= b.capacity()) {
            m.points = new float[marks][3];
            for (int i = 0; i < marks * 3; i++) m.points[i / 3][i % 3] = b.getFloat(where + i * 4);
        }
        // Others mark places after everything else: each block there begins with its size, and each mark is a transform (see openblack's L3DFile).
        int bits = b.getInt(4), at = b.capacity() < 76 ? -1 : b.getInt(72);
        if ((bits & 0x100000) != 0 && marks <= 0 && at > 0) {
            for (int f : new int[] {0x8000, 0x40000, 0x80000}) if ((bits & f) != 0 && at > 0 && at + 4 < b.capacity()) at += Math.max(0, b.getInt(at));
            int n = at > 0 && at + 12 < b.capacity() ? b.getInt(at + 4) : 0, o = n > 0 ? b.getInt(at + 8) : 0;
            if (n > 0 && n < 64 && o > 0 && o + n * 48L <= b.capacity()) {
                m.points = new float[n][3];
                for (int i = 0; i < n * 3; i++) m.points[i / 3][i % 3] = b.getFloat(o + i / 3 * 48 + 36 + i % 3 * 4);
            }
        }
        // Rooms carry baked light: a second set of texture coordinates for every vertex, and a light map per submesh.
        int extra = blending && b.capacity() >= 76 ? b.getInt(72) : 0, coords = 0, maps = 0, seen = 0;
        if (extra > 0 && extra + 20 < b.capacity() && b.getInt(extra + 8) == subs && b.getInt(extra + 12) == extra + 20
                && b.getInt(extra + 16) == extra + 20 + b.getInt(extra + 4) * 8) {
            coords = extra + 20;
            maps = b.getInt(extra + 16);
        }
        for (int s = 0; s < subs; s++) {
            int o = b.getInt(table + s * 4), flags = b.getInt(o), prims = b.getInt(o + 4), list = b.getInt(o + 8);
            int first = seen;
            for (int k = 0; k < prims; k++) seen += b.getInt(b.getInt(list + k * 4) + 16);
            // 0x2000 = collision hull, 0x1000 = window glow, 0x3F0 = alternative states and ground shadows.
            if ((flags & 0x33F0) != 0) continue;
            int bones = b.getInt(o + 12);
            int[] parents = new int[bones];
            float[] pose = pose(b, parents, b.getInt(o + 16));
            for (int k = 0; k < prims; k++) {
                int p = b.getInt(list + k * 4);
                int type = b.getInt(p), cut = b.get(p + 4) & 255, skin = b.getInt(p + 8);
                int nv = b.getInt(p + 16), vo = b.getInt(p + 20), nt = b.getInt(p + 24), to = b.getInt(p + 28);
                int groups = b.getInt(p + 32), go = b.getInt(p + 36);
                int from = first;
                first += nv;
                if (type == 4 && !blending && !glowing && !solid || nt == 0) continue;
                Part q = new Part();
                q.detail = flags & 0xE0000000;
                q.skin = skin;
                q.place = s == 0 ? k : -1;
                q.texture = textures.get(skin);
                if (q.texture == null && skin != -1) q.texture = fallback;
                if (maps > 0 && b.getInt(maps + s * 32) != 0 && (q.lightMap = textures.get(b.getInt(maps + s * 32 + 8))) != null) {
                    q.uv2 = new float[nv * 2];
                    for (int v = 0; v < nv * 2; v++) q.uv2[v] = b.getFloat(coords + from * 8 + v * 4);
                }
                q.colour = b.getInt(p + 12) & 0xFFFFFF;
                q.blend = type == 4 && !solid;
                q.light = glowing && type == 4;
                q.alphaCut = solid && type == 4 && q.texture != null ? 100 : type == 9 && q.texture != null ? Math.max(1, cut) : 0;
                q.pos = new float[nv * 3];
                q.normal = new float[nv * 3];
                q.uv = new float[nv * 2];
                if (bones > 1 && groups > 0) {
                    q.parents = parents;
                    q.rest = pose;
                    q.bone = new int[nv];
                    q.bonePos = new float[nv * 3];
                    q.boneNormal = new float[nv * 3];
                }
                int bone = -1, group = 0, left = 0;
                for (int v = 0; v < nv; v++) {
                    int c = vo + v * 32;
                    float x = b.getFloat(c), y = b.getFloat(c + 4), z = b.getFloat(c + 8);
                    float nx = b.getFloat(c + 20), ny = b.getFloat(c + 24), nz = b.getFloat(c + 28);
                    while (left == 0 && group < groups) {
                        left = b.getShort(go + group * 4) & 0xFFFF;
                        bone = b.getShort(go + group * 4 + 2) & 0xFFFF;
                        group++;
                    }
                    left--;
                    if (q.parents != null) {
                        q.bone[v] = Math.max(0, Math.min(bones - 1, bone));
                        q.bonePos[v * 3] = x; q.bonePos[v * 3 + 1] = y; q.bonePos[v * 3 + 2] = z;
                        q.boneNormal[v * 3] = nx; q.boneNormal[v * 3 + 1] = ny; q.boneNormal[v * 3 + 2] = nz;
                    }
                    if (bone >= 0 && bone < bones) {
                        float[] t = Arrays.copyOfRange(pose, bone * 12, bone * 12 + 12);
                        float px = x, py = y, pz = z, qx = nx, qy = ny, qz = nz;
                        x = px * t[0] + py * t[3] + pz * t[6] + t[9];
                        y = px * t[1] + py * t[4] + pz * t[7] + t[10];
                        z = px * t[2] + py * t[5] + pz * t[8] + t[11];
                        nx = qx * t[0] + qy * t[3] + qz * t[6];
                        ny = qx * t[1] + qy * t[4] + qz * t[7];
                        nz = qx * t[2] + qy * t[5] + qz * t[8];
                    }
                    q.pos[v * 3] = x; q.pos[v * 3 + 1] = y; q.pos[v * 3 + 2] = z;
                    q.normal[v * 3] = nx; q.normal[v * 3 + 1] = ny; q.normal[v * 3 + 2] = nz;
                    q.uv[v * 2] = b.getFloat(c + 12); q.uv[v * 2 + 1] = b.getFloat(c + 16);
                    m.radius = Math.max(m.radius, (float) Math.sqrt(x * x + y * y + z * z));
                    m.height = Math.max(m.height, y);
                }
                q.index = new int[nt * 3];
                for (int i = 0; i < nt * 3; i++) {
                    q.index[i] = b.getShort(to + i * 2) & 0xFFFF;
                    if (q.index[i] >= nv) throw new IllegalStateException("bad index");
                }
                m.parts.add(q);
            }
        }
        return m;
    }

    /** Model-space transform of each bone at rest: 3x3 rotation for row vectors, then position. */
    private static float[] pose(ByteBuffer b, int[] parents, int o) {
        float[] l = new float[parents.length * 12], w = new float[l.length];
        for (int i = 0; i < parents.length; i++, o += 60) {
            parents[i] = b.getInt(o);
            for (int k = 0; k < 12; k++) l[i * 12 + k] = b.getFloat(o + 12 + k * 4);
            Pose.join(l, i * 12, w, parents[i], i);
        }
        return w;
    }

    private static Texture texture(ByteBuffer b, int p) throws IOException {
        int h = b.getInt(p + 24), w = b.getInt(p + 28);
        String format = tag(b, p + 96, 4);
        if (w != h || w < 4 || w > 2048 || Integer.bitCount(w) != 1) throw new IOException("unexpected texture size");
        boolean dxt3 = format.equals("DXT3");
        if (!dxt3 && !format.equals("DXT1")) throw new IOException("unexpected texture format " + format);
        int[] out = new int[w * h];
        int o = p + 140;
        for (int y = 0; y < h; y += 4) for (int x = 0; x < w; x += 4) {
            long alpha = dxt3 ? b.getLong(o) : 0;
            if (dxt3) o += 8;
            int c0 = b.getShort(o) & 0xFFFF, c1 = b.getShort(o + 2) & 0xFFFF, bits = b.getInt(o + 4);
            o += 8;
            int[] c = {rgb(c0), rgb(c1), 0, 0};
            boolean clear = !dxt3 && c0 <= c1;
            c[2] = clear ? blend(c[0], c[1], 1, 1) : blend(c[0], c[1], 2, 1);
            c[3] = clear ? 0 : blend(c[0], c[1], 1, 2);
            for (int i = 0; i < 16; i++) {
                int k = bits >>> i * 2 & 3;
                int a = dxt3 ? (int) (alpha >>> i * 4 & 15) * 17 : clear && k == 3 ? 0 : 255;
                out[(y + i / 4) * w + x + i % 4] = a << 24 | c[k];
            }
        }
        return new Texture(w, out);
    }

    private static int rgb(int v) { return (v >> 11) * 255 / 31 << 16 | (v >> 5 & 63) * 255 / 63 << 8 | (v & 31) * 255 / 31; }

    private static int blend(int p, int q, int a, int b) {
        int out = 0;
        for (int k = 0; k < 24; k += 8) out |= ((p >> k & 255) * a + (q >> k & 255) * b) / (a + b) << k;
        return out;
    }

    private static ByteBuffer slice(ByteBuffer b, int at, int size) {
        ByteBuffer d = b.duplicate();
        d.position(at);
        d.limit(at + size);
        return d.slice().order(ByteOrder.LITTLE_ENDIAN);
    }

    private static String tag(ByteBuffer b, int at, int max) {
        byte[] t = new byte[max];
        int n = 0;
        while (n < max && b.get(at + n) != 0) { t[n] = b.get(at + n); n++; }
        return new String(t, 0, n, StandardCharsets.ISO_8859_1);
    }
}
