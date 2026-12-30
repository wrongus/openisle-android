package org.openisle.creature;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.openisle.format.CreatureFiles;
import org.openisle.format.CreatureFiles.Spot;
import org.openisle.format.CreatureFiles.Tuft;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ModelArchive.Part;
import org.openisle.format.ModelArchive.Texture;
import org.openisle.world.Scene.Instance;

/**
 * A creature's eyes and hair. The eyes turn to what it looks at and blink every few seconds; the hair hangs, springs and sways as
 * its body moves. Where they sit and how they look come from the creature's own file. How they behave is openblack's CreatureEyes,
 * CreatureHair and CreatureRig (GPL-3.0).
 */
final class Face implements Instance.Worn {
    enum Mode { CALM, WIDE, SHUT }

    Mode mode = Mode.CALM;
    /** From -1, worn out, to 0.73, wide awake. */
    float open = 0.5f;
    /** From -1, evil, to 1, good. */
    float nature;
    /** For a picture of a creature, drawn at any size: the scale of the creature itself. The small have larger eyes for their size. */
    float real;
    /** What it looks at, or null for straight ahead; and whether it is looking at the player instead. */
    float[] at;
    boolean watching;

    private final CreatureFiles files;
    private final Random random = new Random();
    private final boolean alone;                   // nobody tells it how time goes
    private long last;
    private float due;                             // seconds gone since it was last set out
    private float blink = 1;                       // seconds until the next change
    private int blinking;                          // 0 open, 1 closing, 2 opening
    private final float[][] back = new float[2][]; // which way the back of each eye faces
    private final List<Instance> worn = new ArrayList<>();
    private final Instance[] balls = new Instance[2], lids = new Instance[2], shines = new Instance[2];
    private Model skinned;                         // the body its colours were taken from
    private Instance mane;
    private final float[][][] strands, speeds;     // of each hair: its points in the world, root first
    private float[] bones;
    private int[] skeleton;

    Face(CreatureFiles files, Instance body, boolean alone) {
        this.files = files;
        this.alone = alone;
        for (int i = 0; i < 2; i++) if (files.eyes[i] != null && files.eyeball != null) {
            balls[i] = thing(files.eyeball);
            if (files.glass != null) shines[i] = thing(shine());
            if (files.eyes[i + 2] != null && files.eyelid != null) lids[i] = thing(files.eyelid);
        }
        int hairs = 0;
        if (files.strand != null) for (Tuft t : files.hair) hairs += t.roots.length;
        strands = new float[hairs][][];
        speeds = new float[hairs][][];
        if (hairs > 0) mane = thing(new Model());
        if (!worn.isEmpty()) body.worn = this;
    }

    private Instance thing(Model m) {
        Instance i = new Instance(m, new Placement(Kind.OBJECT, "CREATE_TOOL", "face", 0, 0), 0, 1);
        worn.add(i);
        return i;
    }

    /** The eyeball once more, as light. */
    private Model shine() {
        Model m = new Model();
        m.radius = files.eyeball.radius; m.height = files.eyeball.height;
        for (Part p : files.eyeball.parts) {
            Part q = p.moved(p.pos);
            q.texture = files.glass;
            q.live = q.light = true;
            q.alphaCut = 0;
            m.parts.add(q);
        }
        return m;
    }

    void advance(float dt) {
        due += dt;
        if ((blink -= dt) > 0) return;
        blinking = (blinking + 1) % 3;
        blink = blinking > 0 ? 0.2f : 2.5f + 5 * random.nextFloat();
    }

    @Override public List<Instance> on(Instance body, float x, float y, float z) {
        if (alone) {
            long now = System.nanoTime();
            if (last != 0) advance(Math.min(0.1f, (now - last) / 1e9f));
            last = now;
        }
        for (Instance i : worn) { i.hidden = true; i.light = body.light; i.ghost = body.planned(); i.fade = body.fade; }
        skeleton = body.model.bones();
        bones = skeleton == null ? null : body.pose.bones(skeleton);
        if (bones == null) return worn;
        if (skinned != body.model) { skinned = body.model; paint(body.model); }
        float dt = Math.min(1, due), size = files.size(real > 0 ? real : body.scale), as = real > 0 ? body.scale / real : 1;
        due = 0;
        for (int i = 0; i < 2; i++) if (balls[i] != null) eye(body, i, size, as, dt, x, y, z);
        if (mane != null) comb(body, size, as, dt, x / as, y / as, z / as);
        return worn;
    }

    // ---- on its skin

    /** A spot on the body as it now stands: where it is, and the way into the body, longer for larger triangles. */
    private float[] find(Instance body, Spot s) {
        Part p = body.model.parts.get(s.part);
        float[] c = new float[9];
        for (int i = 0; i < 3; i++) {
            int v = s.corner[i] * 3, o = p.bone[s.corner[i]] * 12;
            float a = p.bonePos[v], b = p.bonePos[v + 1], d = p.bonePos[v + 2];
            float mx = (a * bones[o] + b * bones[o + 3] + d * bones[o + 6] + bones[o + 9]) * body.scale;
            float my = (a * bones[o + 1] + b * bones[o + 4] + d * bones[o + 7] + bones[o + 10]) * body.scale;
            float mz = (a * bones[o + 2] + b * bones[o + 5] + d * bones[o + 8] + bones[o + 11]) * body.scale;
            c[i * 3] = body.x + mx * body.m[0] + my * body.m[3] + mz * body.m[6];
            c[i * 3 + 1] = body.y + mx * body.m[1] + my * body.m[4] + mz * body.m[7];
            c[i * 3 + 2] = body.z + mx * body.m[2] + my * body.m[5] + mz * body.m[8];
        }
        float[] e = {c[3] - c[0], c[4] - c[1], c[5] - c[2]}, f = {c[6] - c[0], c[7] - c[1], c[8] - c[2]}, n = cross(f, e);
        return new float[] {c[0] + e[0] * s.u + f[0] * s.v, c[1] + e[1] * s.u + f[1] * s.v, c[2] + e[2] * s.u + f[2] * s.v, n[0], n[1], n[2]};
    }

    private static float[] cross(float[] a, float[] b) { return new float[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]}; }
    private static float dot(float[] a, float[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
    private static float[] unit(float x, float y, float z) {
        float l = (float) Math.sqrt(x * x + y * y + z * z);
        return l < 1e-9f ? new float[3] : new float[] {x / l, y / l, z / l};
    }
    private static float[] unit(float[] v) { return unit(v[0], v[1], v[2]); }

    // ---- eyes

    private void eye(Instance body, int i, float size, float as, float dt, float x, float y, float z) {
        Spot s = files.eyes[i];
        float[] p = find(body, s), n = unit(p[3], p[4], p[5]), to = watching ? new float[] {x, y, z} : at;
        float[] away = to == null ? unit(-(float) Math.sin(body.yaw), 0, (float) Math.cos(body.yaw)) : unit(p[0] - to[0], p[1] - to[1], p[2] - to[2]);
        float along = dot(n, away);                // it can't look back into its own head
        if (along < 0.1f) away = unit(away[0] + (0.1f - along) * n[0], away[1] + (0.1f - along) * n[1], away[2] + (0.1f - along) * n[2]);
        float k = back[i] == null ? 1 : 1 - (float) Math.exp(-dt * 4 * (open + 2) / 0.3f);
        float[] b = back[i] == null ? away : unit(back[i][0] + (away[0] - back[i][0]) * k, back[i][1] + (away[1] - back[i][1]) * k, back[i][2] + (away[2] - back[i][2]) * k);
        if (dot(b, b) < 0.5f) b = away;
        back[i] = b;
        float kept = Math.max(0, Math.min(2, size)), big = (1.8f - 0.5f * kept) * (1 + 0.05f * nature) * (1.1f - 0.1f * kept) * files.eyeSize * size * 0.1f * as;
        float[] mid = {p[0] - s.depth * n[0], p[1] - s.depth * n[1], p[2] - s.depth * n[2]};
        float[] ax = unit(-b[2], 0, b[0]);
        float[] ay = cross(b, ax);
        set(balls[i], mid, big, ax, ay, b);
        if (shines[i] != null) {
            set(shines[i], mid, big * 1.004f, ax, ay, b);
            gleam(shines[i], x, y, z);
        }
        if (lids[i] == null) return;
        float[] a = find(body, files.eyes[i + 2]), f = {-n[0], -n[1], -n[2]};
        float side = i == 1 ? -1 : 1;
        float[] ly = unit(cross(new float[] {(a[0] - mid[0]) * side, (a[1] - mid[1]) * side, (a[2] - mid[2]) * side}, f)), lx = cross(ly, f);
        double shut = files.lidShut * Math.PI, turn;
        if (mode == Mode.WIDE) turn = files.lidOpen * Math.PI;
        else if (mode == Mode.SHUT) turn = shut;
        else {
            turn = files.lidCalm * Math.PI - Math.asin(Math.max(-1, Math.min(1, dot(ly, b)))) + open * 0.3;
            float gone = Math.max(0, Math.min(1, blink / 0.2f));
            if (blinking == 1) turn += (shut - turn) * (1 - gone); else if (blinking == 2) turn += (shut - turn) * gone;
        }
        float c = (float) Math.cos(turn), sn = (float) Math.sin(turn);
        float[] ty = new float[3], tz = new float[3];
        for (int j = 0; j < 3; j++) { ty[j] = c * ly[j] - sn * f[j]; tz[j] = c * f[j] + sn * ly[j]; }
        set(lids[i], mid, big, lx, ty, tz);
    }

    /** Lays the glass picture over an eye by how each part of it faces whoever is looking. */
    private static void gleam(Instance i, float x, float y, float z) {
        float[] f = unit(i.x - x, i.y - y, i.z - z), r = unit(f[2], 0, -f[0]), u = cross(f, r);
        float rx = 0, ry = 0, rz = 0, ux = 0, uy = 0, uz = 0;
        for (int k = 0; k < 3; k++) {
            rx += i.m[k] * r[k]; ry += i.m[3 + k] * r[k]; rz += i.m[6 + k] * r[k];
            ux += i.m[k] * u[k]; uy += i.m[3 + k] * u[k]; uz += i.m[6 + k] * u[k];
        }
        for (Part p : i.model.parts) {
            float[] uv = new float[p.uv.length];
            for (int v = 0; v < uv.length; v += 2) {
                int o = v / 2 * 3;
                float a = p.normal[o], b = p.normal[o + 1], c = p.normal[o + 2];
                uv[v] = (a * rx + b * ry + c * rz + 1) * 0.498f;
                uv[v + 1] = (a * ux + b * uy + c * uz + 1) * 0.498f;
            }
            p.uv = uv;
        }
    }

    private static void set(Instance i, float[] at, float size, float[] x, float[] y, float[] z) {
        i.x = at[0]; i.y = at[1]; i.z = at[2];
        i.scale = size;
        System.arraycopy(x, 0, i.m, 0, 3); System.arraycopy(y, 0, i.m, 3, 3); System.arraycopy(z, 0, i.m, 6, 3);
        i.hidden = false;
    }

    // ---- colours

    /** Its lids take the colour of the skin beside them, and its hair that of its nature. */
    private void paint(Model body) {
        for (int i = 0; i < 2; i++) if (lids[i] != null) {
            Spot s = files.eyes[i == 0 || lids[0] == null ? i + 2 : 2]; // the same for both
            Part p = body.parts.get(s.part);
            if (p.texture == null) continue;
            float u = 0, v = 0;
            float[] w = {1 - s.u - s.v, s.u, s.v};
            for (int k = 0; k < 3; k++) { u += w[k] * p.uv[s.corner[k] * 2]; v += w[k] * p.uv[s.corner[k] * 2 + 1]; }
            int e = p.texture.size, tx = Math.floorMod((int) Math.floor(u * e), e), ty = Math.floorMod((int) Math.floor(v * e), e);
            lids[i].model = i == 1 && lids[0] != null ? lids[0].model : dyed(files.eyelid, p.texture.mips[0][ty * e + tx]);
        }
        if (mane == null) return;
        Model m = mane.model = new Model();
        m.radius = files.height * 2;
        for (Tuft t : files.hair) {
            float[] look = look(t);
            Part p = new Part();
            int n = t.roots.length, k = t.points;
            p.detail = Part.NEAR | Part.MIDDLE;
            p.live = p.blend = true;
            p.alphaCut = 50;
            p.texture = dyed(files.strand, (int) look[0] << 16 | (int) look[1] << 8 | (int) look[2]);
            p.pos = new float[n * k * 6];
            p.normal = new float[n * k * 6];
            p.uv = new float[n * k * 4];
            p.index = new int[n * (k - 1) * 6];
            for (int h = 0, o = 0; h < n; h++) for (int i = 0; i < k; i++) {
                int a = (h * k + i) * 2;
                p.normal[a * 3 + 1] = p.normal[a * 3 + 4] = 1;
                p.uv[a * 2] = p.uv[a * 2 + 2] = i / (float) (k - 1);
                p.uv[a * 2 + 3] = 0.25f;
                if (i < k - 1) for (int q : new int[] {0, 1, 2, 2, 1, 3}) p.index[o++] = a + q;
            }
            m.parts.add(p);
        }
    }

    private static Model dyed(Model m, int colour) {
        Model out = new Model();
        out.radius = m.radius; out.height = m.height;
        for (Part p : m.parts) {
            Part q = p.moved(p.pos);
            if (p.texture != null) q.texture = dyed(p.texture, colour); else q.colour = colour & 0xFFFFFF;
            out.parts.add(q);
        }
        return out;
    }

    private static Texture dyed(Texture t, int colour) {
        int r = colour >> 16 & 255, g = colour >> 8 & 255, b = colour & 255;
        int[] in = t.mips[0], out = new int[in.length];
        for (int i = 0; i < in.length; i++) out[i] = in[i] & 0xFF000000 | (in[i] >> 16 & 255) * r / 255 << 16 | (in[i] >> 8 & 255) * g / 255 << 8 | (in[i] & 255) * b / 255;
        return new Texture(t.size, out);
    }

    // ---- hair

    private float between(float plain, float evil, float good) { return nature < 0 ? plain + (plain - evil) * nature : plain + (good - plain) * nature; }

    private float[] look(Tuft t) {
        float[] l = new float[7];
        for (int i = 0; i < 7; i++) l[i] = between(t.look[0][i], t.look[1][i], t.look[2][i]);
        return l;
    }

    private void comb(Instance body, float size, float as, float dt, float x, float y, float z) {
        float scale = (1.8f - 0.5f * Math.max(0, Math.min(2, size))) * size * 15;
        int h = 0;
        for (int g = 0; g < files.hair.size(); g++) {
            Tuft t = files.hair.get(g);
            float[] l = look(t);
            int n = t.points;
            float piece = l[3] * scale / n, stiff = l[3] > 0 ? l[5] * 1000 / scale / l[3] : 0, keep = l[4] * l[3] * l[4] * l[3], half = l[6] * scale / 2;
            int steps = Math.max(1, Math.min(12, (int) Math.ceil(dt * 60)));
            float each = dt / steps, kept = (float) Math.pow(keep, each);
            float[] pos = new float[t.roots.length * n * 6];
            for (int i = 0; i < t.roots.length; i++, h++) {
                float[] root = find(body, t.roots[i]);
                for (int k = 0; k < 6; k++) root[k] /= k < 3 ? as : as * as;
                float[] dir = grows(body, t, i, root);
                root = new float[] {root[0] + root[3] * half, root[1] + root[4] * half, root[2] + root[5] * half};
                float[][] s = strands[h], v = speeds[h];
                if (s == null || s.length != n || Math.abs(s[0][0] - root[0]) + Math.abs(s[0][1] - root[1]) + Math.abs(s[0][2] - root[2]) > 20 + scale) {
                    s = strands[h] = new float[n][3];
                    v = speeds[h] = new float[n][3];
                    for (int k = 0; k < n; k++) for (int a = 0; a < 3; a++) s[k][a] = root[a] + dir[a] * piece * k;
                    float once = (float) Math.pow(keep, 1 / 60.0);
                    for (int k = 0; k < 90; k++) swing(s, v, root, dir, piece, stiff, 1 / 60f, once); // it has hung a while already
                }
                if (dt > 0) for (int q = 0; q < steps; q++) swing(s, v, root, dir, piece, stiff, each, kept); else s[0] = root;
                for (int k = 0; k < n; k++) {
                    int f = Math.max(0, k - 1);
                    float[] a = unit(cross(new float[] {s[f + 1][0] - s[f][0], s[f + 1][1] - s[f][1], s[f + 1][2] - s[f][2]}, new float[] {s[f][0] - x, s[f][1] - y, s[f][2] - z}));
                    int o = (i * n + k) * 6;
                    for (int c = 0; c < 3; c++) {
                        float base = s[k][c] * as - (c == 0 ? body.x : c == 1 ? body.y : body.z);
                        pos[o + c] = base + a[c] * half * as;
                        pos[o + 3 + c] = base - a[c] * half * as;
                    }
                }
            }
            mane.model.parts.get(g).pos = pos;
        }
        set(mane, new float[] {body.x, body.y, body.z}, 1, new float[] {1, 0, 0}, new float[] {0, 1, 0}, new float[] {0, 0, 1});
        mane.model.radius = files.height * body.scale * 2;
    }

    /** Which way a hair grows: out of the skin, or at its own slant to that, reckoned in the frame of the bones under it. */
    private float[] grows(Instance body, Tuft t, int i, float[] root) {
        float[] out = unit(-root[3], -root[4], -root[5]);
        float[][] a = t.slant[i];
        if (a == null) return out;
        Part p = body.model.parts.get(t.roots[i].part);
        float[] f = new float[9], turn = new float[9];
        for (int c : t.roots[i].corner) for (int r = 0; r < 3; r++) {
            int o = p.bone[c] * 12 + r * 3;
            float[] w = new float[3];
            for (int k = 0; k < 3; k++) w[k] = bones[o] * body.m[k] + bones[o + 1] * body.m[3 + k] + bones[o + 2] * body.m[6 + k];
            w = unit(w);
            for (int k = 0; k < 3; k++) f[r * 3 + k] += w[k];
        }
        float[] fx = unit(f[0], f[1], f[2]), fy = unit(f[3], f[4], f[5]), fz = unit(f[6], f[7], f[8]);
        float[] yz = cross(fy, fz), zx = cross(fz, fx), xy = cross(fx, fy);
        float det = dot(fx, yz);
        if (Math.abs(det) < 1e-6f) return out;
        float[] in = {dot(out, yz) / det, dot(out, zx) / det, dot(out, xy) / det}; // out = in.x * fx + in.y * fy + in.z * fz
        CreatureFiles.turn(between(a[0][0], a[1][0], a[2][0]), between(a[0][1], a[1][1], a[2][1]), between(a[0][2], a[1][2], a[2][2]), turn);
        float[] g = new float[3], w = new float[3];
        for (int k = 0; k < 3; k++) g[k] = in[0] * turn[k] + in[1] * turn[3 + k] + in[2] * turn[6 + k];
        for (int k = 0; k < 3; k++) w[k] = g[0] * fx[k] + g[1] * fy[k] + g[2] * fz[k];
        return unit(w);
    }

    /** Each point springs towards lying straight on from the piece before it, and falls; then no piece may stretch. */
    private static void swing(float[][] s, float[][] v, float[] root, float[] dir, float piece, float stiff, float dt, float kept) {
        int n = s.length;
        float[][] was = new float[n][];
        s[0] = root.clone();
        for (int i = 0; i < n; i++) was[i] = s[i].clone();
        float[] d = dir;
        for (int i = 1; i < n; i++) {
            float[] pull = new float[3];
            for (int a = 0; a < 3; a++) pull[a] = (s[i - 1][a] + d[a] * piece - s[i][a]) * stiff;
            cap(pull);
            pull[1] -= 9.81f;
            for (int a = 0; a < 3; a++) v[i][a] += pull[a] * dt;
            cap(v[i]);
            for (int a = 0; a < 3; a++) v[i][a] *= kept;
            d = unit(s[i][0] - s[i - 1][0], s[i][1] - s[i - 1][1], s[i][2] - s[i - 1][2]);
        }
        for (int i = 1; i < n; i++) for (int a = 0; a < 3; a++) s[i][a] += v[i][a] * dt;
        for (int i = 1; i < n; i++) {
            float[] o = unit(s[i][0] - s[i - 1][0], s[i][1] - s[i - 1][1], s[i][2] - s[i - 1][2]);
            for (int a = 0; a < 3; a++) { s[i][a] = s[i - 1][a] + o[a] * piece; v[i][a] = (s[i][a] - was[i][a]) / dt; }
        }
    }

    private static void cap(float[] v) {
        float l = (float) Math.sqrt(dot(v, v));
        if (l > 100) for (int a = 0; a < 3; a++) v[a] *= 100 / l;
    }
}
