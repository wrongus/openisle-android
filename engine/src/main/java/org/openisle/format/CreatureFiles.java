package org.openisle.format;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.openisle.format.AnimationArchive.Clip;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ModelArchive.Part;
import org.openisle.format.ModelArchive.Texture;

/**
 * One species: its seven body shapes and all its animations. Clips come from a .CBN file; their names come
 * from ctrspecNN.txt, which lists them in the same order. See docs/CREATURE_FORMAT.md.
 */
public final class CreatureFiles {
    /** Finds a data file by game path; returns null if missing. */
    public interface Finder { Path find(String name) throws IOException; }

    private static final int BASE = 0, EVIL = 1, GOOD = 2, THIN = 3, FAT = 4, WEAK = 5, STRONG = 6;
    private final Model[] bodies = new Model[7];
    private final Map<String, Clip> clips = new HashMap<>();
    /** Standing height in the model's own units. */
    public float height;

    /** For example clip("move.walk") or clip("static.sleep"). Null if this species has none. */
    public Clip clip(String name) {
        Clip c = clips.get(name);
        return c != null || !name.startsWith("static.") || !name.endsWith("cast") ? c : clips.get(name.replace("static.", "fight_extra.")); // ogres only cast as they do in a fight
    }
    public int clipCount() { return clips.size(); }

    public static CreatureFiles read(String cbn, Finder finder) throws IOException {
        return read(cbn + ".CBN", "LiOnHeAdCreature", "Data/ctrspec", "move.stand", finder);
    }

    /** The player's hand, which is stored just like a creature: bodies base, evil and good, and its gestures. */
    public static CreatureFiles readHand(Finder finder) throws IOException {
        return read("hh.HBN", "LiOnHeAdHand", "Data/hndspec", "standard.wiggle", finder);
    }

    private static CreatureFiles read(String cbn, String magic, String specName, String neutral, Finder finder) throws IOException {
        Path file = finder.find("Data/CTR/" + cbn);
        if (file == null) throw new IOException(cbn + " not found");
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
        CreatureFiles c = new CreatureFiles();
        try {
            if (!text(b, 0, 16).equals(magic)) throw new IOException(cbn + " is not a creature file");
            for (int i = 0; i < 7; i++) {
                if (text(b, 56 + i * 32, 32).isEmpty()) continue;
                Path p = finder.find("Data/CreatureMesh/" + text(b, 56 + i * 32, 32) + ".l3d");
                if (p != null) c.bodies[i] = ModelArchive.readSingle(p);
                else if (i == BASE) throw new IOException("creature body missing: " + text(b, 56, 32));
            }
            Path spec = finder.find(specName + b.getInt(48) + ".txt");
            if (spec == null) throw new IOException("creature animation list missing");
            c.readClips(b, names(spec), neutral);
            if (magic.endsWith("Creature")) c.finery(finder);
        } catch (RuntimeException e) {
            throw new IOException(cbn + " is damaged: " + e, e);
        }
        return c;
    }

    /** The eyes and hair that all the creatures share. */
    private void finery(Finder finder) throws IOException {
        Path ball = finder.find("Data/Eyeball.l3d"), lid = finder.find("Data/Eyelid.l3d"), h = finder.find("Data/C_Ape_Hair.raw"), a = finder.find("Data/C_Ape_Haira.raw");
        if (ball != null) eyeball = ModelArchive.readSingle(ball);
        if (lid != null) eyelid = ModelArchive.readSingle(lid);
        Path g = finder.find("Data/Textures/envmap_glass_fx.raw");
        if (g != null && Files.size(g) == 256 * 256 * 3) {
            byte[] c = Files.readAllBytes(g);
            int[] px = new int[256 * 256];
            for (int i = 0; i < px.length; i++) px[i] = 0xFF000000 | (c[i * 3] & 255) << 16 | (c[i * 3 + 1] & 255) << 8 | c[i * 3 + 2] & 255;
            glass = new Texture(256, px);
        }
        if (hair.isEmpty() || h == null || a == null || Files.size(h) != 256 * 256 * 3 || Files.size(a) != 256 * 256) return;
        byte[] c = Files.readAllBytes(h), t = Files.readAllBytes(a);
        int[] px = new int[256 * 256];
        for (int i = 0; i < px.length; i++) px[i] = (t[i] & 255) << 24 | (c[i * 3] & 255) << 16 | (c[i * 3 + 1] & 255) << 8 | c[i * 3 + 2] & 255;
        strand = new Texture(256, px);
    }

    /** Lines are a type letter plus a name, under group headings that start with =. */
    private static List<String> names(Path spec) throws IOException {
        List<String> out = new ArrayList<>();
        String group = "";
        String[] words = new String(Files.readAllBytes(spec), StandardCharsets.ISO_8859_1).trim().split("\\s+");
        for (int i = 1; i < words.length && !words[i].equals("E"); i++) {
            if (words[i].charAt(0) == '=') group = words[i].substring(1);
            else if (words[i].charAt(0) == '-') out.add(words[i]); // an unused slot, not a heading
            else out.add(group + "." + words[i].substring(1));
        }
        return out;
    }

    /** Its right hand and foot among its bones, or -1; and for each bone, the one on its other side. */
    public int hand = -1, foot = -1;
    public int[] mirror;
    /** The bones that carry its head and its right eye, or -1. */
    private int top = -1, eye = -1;

    /** The young are not small adults: until it is of size 2, its head, hands, feet and eyes are large for it. The numbers are openblack's (Creature/CreatureProportions, GPL-3.0). */
    public float[] larger(float size) {
        if (mirror == null) return null;
        float s = Math.max(0, Math.min(2, size));
        float[] k = new float[mirror.length];
        java.util.Arrays.fill(k, 1);
        if (top >= 0) k[top] *= 1.8f - 0.5f * s;
        for (int i : new int[] {hand, foot}) { k[i] *= 1.5f - 0.25f * s; k[mirror[i]] *= 1.5f - 0.25f * s; }
        if (eye >= 0) { k[eye] *= 1.4f - 0.2f * s; k[mirror[eye]] *= 1.4f - 0.2f * s; }
        return k;
    }

    /** A place on its skin: on a triangle of one of its pieces, so far from the first corner to the others, and so deep. */
    public static final class Spot {
        public int part;
        public final int[] corner = new int[3];
        public float u, v, depth;
    }

    /** Its eyes: how large, where each sits (or null), what each lid turns towards, and how the lids lie, in half turns. */
    public float eyeSize;
    public final Spot[] eyes = new Spot[4];
    public float lidOpen, lidShut, lidCalm;
    public Model eyeball, eyelid;

    /** A tuft of hair. Each look is red, green, blue, length, how long it swings, stiffness and thickness: plain, evil and good. */
    public static final class Tuft {
        public int points;
        public final float[][] look = new float[3][7];
        public Spot[] roots;
        /** For hairs that grow at a slant: the angles about x, y and z, plain, evil and good; else null. */
        public float[][][] slant;
    }
    public final List<Tuft> hair = new ArrayList<>();
    public Texture strand;
    /** What shines in its eyes. */
    public Texture glass;

    /** Seconds into its bowling at which it lets go, or 0. */
    public float bowls;

    private Spot spot(ByteBuffer b, int o) {
        Spot s = new Spot();
        s.part = -1;
        for (int i = 0; i < bodies[BASE].parts.size(); i++) if (bodies[BASE].parts.get(i).place == b.getInt(o)) s.part = i;
        if (s.part < 0) return null;
        Part p = bodies[BASE].parts.get(s.part);
        for (int i = 0; i < 3; i++) if ((s.corner[i] = b.getInt(o + 4 + i * 4)) < 0 || p.bone == null || s.corner[i] >= p.bone.length) return null;
        s.u = b.getFloat(o + 28); s.v = b.getFloat(o + 32);
        return s;
    }

    /** Where the evil, good, thin and fat ways of moving are listed in the file, or 0. */
    private final int[] manners = new int[5];

    /** What comes after the movements: its hair, which bones it takes hold and stands with, and its eyes. Laid out as openblack's MorphFile (GPL-3.0) reads it. */
    private void limbs(ByteBuffer b, int bones) {
        int n = order.size(), base = 44, extra = b.getInt(280 + n * 4), version = b.getInt(base);
        if (version < 5) return;
        for (int i = 1; i < 5; i++) if (b.get(56 + i * 32) != 0) { manners[i] = base + extra; extra = b.getInt(base + extra + n * 4); }
        int o = base + extra, hairs = b.getInt(o + 4);
        for (o += 8; hairs > 0; hairs--) {
            Tuft t = new Tuft();
            int count = b.getInt(o + 4);
            t.points = b.getInt(o + 8);
            for (int k = 0; k < 3; k++) for (int i = 0; i < 7; i++) t.look[k][i] = i < 3 ? b.getInt(o + 16 + k * 28 + i * 4) : b.getFloat(o + 16 + k * 28 + i * 4);
            o += 100;
            List<Spot> roots = new ArrayList<>();
            List<float[][]> slants = new ArrayList<>();
            for (int i = 0; i < count; i++, o += 76) {
                Spot s = spot(b, o + 4);
                if (s == null) continue;
                roots.add(s);
                float[][] a = new float[3][3];
                for (int k = 0; k < 9; k++) a[k / 3][k % 3] = b.getFloat(o + 40 + k * 4);
                slants.add((b.getInt(o) & 1) == 0 ? null : a);
            }
            t.roots = roots.toArray(new Spot[0]);
            t.slant = slants.toArray(new float[0][][]);
            if (t.points > 1 && t.points < 64 && t.roots.length > 0) hair.add(t);
        }
        for (int i = 0; i < n; i++) if (b.getInt(280 + i * 4) != 0) { while (b.getInt(o) != 0) o += 20; o += 4; }
        int h = b.getInt(o), f = b.getInt(o + 4);
        if (h < 0 || h >= bones || f < 0 || f >= bones) return;
        int[] m = new int[bones];
        for (int i = 0; i < bones; i++) { m[i] = b.getInt(b.capacity() - (bones - i) * 4); if (m[i] < 0 || m[i] >= bones) return; }
        hand = h; foot = f; mirror = m;
        if (version < 18) return;                  // ours are all later than this
        top = b.getInt(o + 28); eye = b.getInt(o + 32);
        if (top >= bones) top = -1;
        if (eye >= bones) eye = -1;
        if (version > 22) bowls = Math.max(0, b.getInt(o + 68)) / 1000f;
        o += version > 22 ? 84 : 80;
        for (int i = 0; i < 2; i++) o += b.getInt(o) == 0 ? 4 : 40; // where it kisses, and where it is sick from
        eyeSize = b.getFloat(o);
        o += 4;
        for (int i = 0; i < 4; i++, o += 44) if (b.getInt(o + 36) != 0 && (eyes[i] = spot(b, o)) != null) eyes[i].depth = b.getFloat(o + 40);
        lidOpen = b.getFloat(o + 12); lidShut = b.getFloat(o + 16); lidCalm = b.getFloat(o + 20);
    }

    /** The size the game would call this, where 1 has its bones reach fifteen metres. */
    public float size(float scale) { return scale * reach / 15; }
    private float reach;

    private ByteBuffer file;
    private int bones;
    private Part skeleton;
    private float[] stand;                         // rotation xyz then position xyz, per bone

    /** One movement as the file has it, for every bone; those it leaves out stay as they were in the last argument. */
    private float[][] raw(int o, float[] before) {
        ByteBuffer b = file;
        int frames = b.getInt(o + 28), turn = b.getInt(o + 36), move = b.getInt(o + 40);
        if (b.getInt(o + 32) != bones || frames < 1 || frames > 5000 || turn > bones || move > bones) return null;
        int data = o + 44 + (turn + move) * 4;
        float[][] f = new float[frames][];
        float[] now = before == null ? new float[bones * 6] : before.clone();
        for (int k = 0; k < frames; k++) {
            for (int i = 0; i < turn + move; i++, data += 12) {
                int slot = b.getInt(o + 44 + i * 4) * 6 + (i < turn ? 0 : 3);
                if (data + 12 > b.capacity()) continue; // one file stops a little short: those bones stay as they were
                for (int a = 0; a < 3; a++) now[slot + a] = b.getFloat(data + a * 4);
            }
            f[k] = now.clone();
        }
        return f;
    }

    /**
     * How it moves, given its nature and its girth: each movement drawn towards the evil or good way of doing it, and the thin or
     * fat way. Where a species has no such way for a movement, its own is bent by how differently the evil (or other) one stands.
     * After openblack's CreatureAnimation (GPL-3.0).
     */
    public final class Gait {
        private final int[] side = new int[2];
        private final float[] weight = new float[2];
        private final Map<String, Clip> mine = new HashMap<>();
        private float[] rest;

        private Gait(float goodness, float fatness) {
            float[] v = {goodness, fatness};
            for (int i = 0; i < 2; i++) {
                side[i] = v[i] < 0 ? i * 2 + 1 : i * 2 + 2;
                if (bodies[side[i]] != null && manners[side[i]] != 0) weight[i] = Math.min(1, Math.abs(v[i]));
            }
        }

        public Clip clip(int number) { return number < 0 || number >= order.size() ? null : clip(order.get(number)); }

        public Clip clip(String name) {
            Clip c = CreatureFiles.this.clip(name);
            if (c == null || weight[0] == 0 && weight[1] == 0) return c;
            return mine.computeIfAbsent(c.name, n -> { try { return bent(c); } catch (RuntimeException e) { return c; } });
        }

        private Clip bent(Clip c) {
            int n = order.indexOf(c.name);
            float[][] own = raw(44 + file.getInt(280 + n * 4), stand);
            float[][][] theirs = new float[2][][];
            float[][] at = new float[2][];
            boolean any = false;
            boolean fresh = rest == null;
            if (fresh) rest = skeleton.rest.clone();
            for (int s = 0; s < 2; s++) if (weight[s] > 0) {
                int m = manners[side[s]], first = file.getInt(m), it = file.getInt(m + n * 4);
                at[s] = first == 0 ? stand : raw(44 + first, stand)[0];
                if (it != 0) theirs[s] = raw(44 + it, at[s]);
                else if (n == 0) theirs[s] = new float[][] {at[s]};
                any |= theirs[s] != null || !java.util.Arrays.equals(at[s], stand);
                if (fresh) {                       // the first time: how its bones lie at rest
                    Part q = null;
                    for (Part p : bodies[side[s]].parts) if (p.parents != null) q = p;
                    if (q != null && q.rest.length == rest.length) for (int i = 0; i < rest.length; i++) rest[i] += weight[s] * (q.rest[i] - skeleton.rest[i]);
                }
            }
            if (fresh) for (int i = 0; i < bones; i++) square(rest, i * 12);
            if (!any) return c;
            float[][] f = new float[own.length][bones * 12];
            float[] t = new float[9], u = new float[9], v = new float[9], e = new float[9];
            for (int k = 0; k < own.length; k++) for (int i = 0; i < bones; i++) {
                turn(own[k], i, t);
                System.arraycopy(t, 0, e, 0, 9);
                float[] p = {own[k][i * 6 + 3], own[k][i * 6 + 4], own[k][i * 6 + 5]};
                for (int s = 0; s < 2; s++) if (weight[s] > 0) {
                    float[] o = theirs[s] == null ? null : theirs[s][Math.min(k, theirs[s].length - 1)];
                    if (o != null) turn(o, i, v);
                    else {
                        turn(stand, i, u);
                        float[] back = {u[0], u[3], u[6], u[1], u[4], u[7], u[2], u[5], u[8]};
                        turn(at[s], i, u);
                        times(t, back, v);
                        times(v.clone(), u, v);
                    }
                    for (int a = 0; a < 9; a++) e[a] += weight[s] * (v[a] - t[a]);
                    for (int a = 0; a < 3; a++) p[a] += weight[s] * (o != null ? o[i * 6 + 3 + a] - own[k][i * 6 + 3 + a] : at[s][i * 6 + 3 + a] - stand[i * 6 + 3 + a]);
                }
                square(e, 0);
                local(e, p, i, skeleton.parents[i], rest, f[k]);
            }
            return new Clip(c.name, c.seconds, c.distance, f, c.loops);
        }
    }

    public Gait gait(float goodness, float fatness) { return new Gait(goodness, fatness); }

    /** Sets three axes at right angles again, each one long. Some skeletons have bones that are mirrored, and they stay so. */
    private static void square(float[] m, int o) {
        for (int r : new int[] {6, 0, 3}) {
            for (int q = r == 6 ? -1 : 6; q >= 0; q = q == 6 && r == 3 ? 0 : -1) {
                double d = 0;
                for (int k = 0; k < 3; k++) d += m[o + r + k] * m[o + q + k];
                for (int k = 0; k < 3; k++) m[o + r + k] -= d * m[o + q + k];
            }
            double l = Math.sqrt(m[o + r] * m[o + r] + m[o + r + 1] * m[o + r + 1] + m[o + r + 2] * m[o + r + 2]);
            for (int k = 0; k < 3; k++) m[o + r + k] /= l;
        }
    }

    private static void times(float[] a, float[] b, float[] out) {
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) out[r * 3 + c] = a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c];
    }

    private List<String> order;

    /** The place of one in that list, or -1. */
    public String called(int number) { return number < 0 || number >= order.size() ? "" : order.get(number); }
    public int number(String name) { return order.indexOf(name); }

    /** By its place in the list, which is how scripts name it. Null if this species has none. */
    public Clip clip(int number) { return number < 0 || number >= order.size() ? null : clips.get(order.get(number)); }

    private void readClips(ByteBuffer b, List<String> names, String neutral) throws IOException {
        order = names;
        Part skin = null;
        for (Part p : bodies[BASE].parts) if (p.parents != null) skin = p;
        if (skin == null) throw new IOException("creature body has no skeleton");
        int bones = skin.parents.length;
        file = b;
        this.bones = bones;
        skeleton = skin;
        for (int n = 0; n < names.size(); n++) {
            int at = b.getInt(280 + n * 4);
            if (at == 0) continue;                 // this species has no such animation
            int o = 44 + at;
            float[][] in = raw(o, stand);
            if (in == null) throw new IOException("odd clip " + names.get(n));
            if (stand == null) stand = in[0].clone(); // the first clip is standing and lists every bone
            float[][] f = new float[in.length][bones * 12];
            for (int k = 0; k < in.length; k++) for (int i = 0; i < bones; i++) local(in[k], i, skin, f[k]);
            boolean loops = b.getInt(o + 4) != 0;
            clips.put(names.get(n), new Clip(names.get(n), Math.max(1, b.getInt(o)) / 1000f, Math.abs(b.getFloat(o + 12)), f, loops));
        }
        float top = 0, low = 0;
        for (int i = 0; i < bones; i++) { top = Math.max(top, skin.rest[i * 12 + 10]); low = Math.min(low, skin.rest[i * 12 + 10]); }
        reach = top - low;
        try { limbs(b, bones); } catch (IndexOutOfBoundsException e) { /* it goes without */ }
        if (!clips.containsKey(neutral)) throw new IOException("creature has no standing pose");
        Pose p = new Pose();
        p.play(clips.get(neutral), 0);
        float[] w = p.bones(skin.parents);
        for (Part q : bodies[BASE].parts) for (int v = 0; q.bone != null && v < q.bone.length; v++) {
            int o = q.bone[v] * 12;
            height = Math.max(height, q.bonePos[v * 3] * w[o + 1] + q.bonePos[v * 3 + 1] * w[o + 4] + q.bonePos[v * 3 + 2] * w[o + 7] + w[o + 10]);
        }
    }

    /**
     * Angles turn a bone about the body's own upright axes, starting from its rest pose, in the order z, x, y.
     * This rewrites them relative to the parent bone, which is what Pose expects: rest * turn * inverse(parent rest).
     */
    static void local(float[] in, int bone, Part skin, float[] out) {
        float[] e = new float[9];
        turn(in, bone, e);
        local(e, new float[] {in[bone * 6 + 3], in[bone * 6 + 4], in[bone * 6 + 5]}, bone, skin.parents[bone], skin.rest, out);
    }

    static void turn(float[] in, int bone, float[] e) { turn(in[bone * 6], in[bone * 6 + 1], in[bone * 6 + 2], e); }

    /** The turn about z, then x, then y. */
    public static void turn(double x, double y, double z, float[] e) {
        double cx = Math.cos(x), sx = Math.sin(x), cy = Math.cos(y), sy = Math.sin(y), cz = Math.cos(z), sz = Math.sin(z);
        e[0] = (float) (cz * cy - sz * sx * sy); e[1] = (float) (-sz * cx); e[2] = (float) (cz * sy + sz * sx * cy);
        e[3] = (float) (sz * cy + cz * sx * sy); e[4] = (float) (cz * cx); e[5] = (float) (sz * sy - cz * sx * cy);
        e[6] = (float) (-cx * sy); e[7] = (float) sx; e[8] = (float) (cx * cy);
    }

    private static void local(float[] e, float[] at, int bone, int parent, float[] rest, float[] out) {
        for (int r = 0; r < 3; r++) {
            double[] t = new double[3];
            for (int c = 0; c < 3; c++) for (int k = 0; k < 3; k++) t[c] += rest[bone * 12 + r * 3 + k] * e[k * 3 + c];
            for (int c = 0; c < 3; c++) {
                double v = t[c];
                if (parent >= 0) {
                    v = 0;
                    for (int k = 0; k < 3; k++) v += t[k] * rest[parent * 12 + c * 3 + k];
                }
                out[bone * 12 + r * 3 + c] = (float) v;
            }
            out[bone * 12 + 9 + r] = at[r];
        }
    }

    /** Changes a part's skin before it is put on, as tattoos do; or null. */
    public java.util.function.BiFunction<Integer, Texture, Texture> ink;

    /** A body blended from the seven shapes. Each argument runs from -1 (evil, thin, weak) to 1 (good, fat, strong). */
    public Model shape(float goodness, float fatness, float strength) {
        Model out = new Model();
        out.radius = bodies[BASE].radius * 1.3f;   // room for raised arms
        out.height = height;
        Model[] m = {goodness < 0 ? bodies[EVIL] : bodies[GOOD], fatness < 0 ? bodies[THIN] : bodies[FAT], strength < 0 ? bodies[WEAK] : bodies[STRONG]};
        float[] k = {Math.min(1, Math.abs(goodness)), Math.min(1, Math.abs(fatness)), Math.min(1, Math.abs(strength))};
        for (int i = 0; i < bodies[BASE].parts.size(); i++) {
            Part p = bodies[BASE].parts.get(i), q = new Part();
            q.place = p.place; q.detail = p.detail; q.uv = p.uv; q.index = p.index; q.texture = p.texture; q.colour = p.colour; q.alphaCut = p.alphaCut; q.blend = p.blend;
            q.pos = p.pos; q.normal = p.normal; q.parents = p.parents; q.bone = p.bone; q.rest = p.rest; q.boneNormal = p.boneNormal;
            q.bonePos = p.bonePos == null ? null : p.bonePos.clone();
            for (int s = 0; s < 3; s++) {
                Part v = k[s] == 0 || m[s] == null || m[s].parts.size() <= i ? null : m[s].parts.get(i);
                if (v == null || v.bonePos == null || q.bonePos == null || v.bonePos.length != q.bonePos.length) continue;
                for (int n = 0; n < q.bonePos.length; n++) q.bonePos[n] += k[s] * (v.bonePos[n] - p.bonePos[n]);
                if (s == 0 && v.texture != null && p.texture != null) q.texture = blend(p.texture, v.texture, k[s]);
            }
            if (ink != null && q.texture != null) q.texture = ink.apply(i, q.texture);
            out.parts.add(q);
        }
        return out;
    }

    private static Texture blend(Texture a, Texture b, float k) {
        int[] p = a.mips[0], q = b.mips[0], out = new int[p.length];
        int w = Math.round(k * 256);
        for (int i = 0; i < out.length; i++) {
            int v = 0;
            for (int s = 0; s < 32; s += 8) v |= ((p[i] >>> s & 255) * (256 - w) + (q[i] >>> s & 255) * w >> 8) << s;
            out[i] = v;
        }
        return new Texture(a.size, out);
    }

    private static String text(ByteBuffer b, int at, int max) {
        byte[] t = new byte[max];
        int n = 0;
        while (n < max && b.get(at + n) != 0) { t[n] = b.get(at + n); n++; }
        return new String(t, 0, n, StandardCharsets.ISO_8859_1);
    }
}
