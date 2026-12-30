package org.openisle.world;

import java.util.ArrayList;
import java.util.List;
import org.openisle.creature.Creature;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ModelArchive.Part;
import org.openisle.format.ModelArchive.Texture;
import org.openisle.world.Scene.Instance;

/**
 * The three leashes: they hang as hoops by the creature's pen until one is taken. One end goes on the creature; the other
 * stays in the hand, or is tied to something. How they are used is as the game's own texts tell it.
 */
public final class Leash {
    /** Which strip of the game's picture each is made from, from one row of dots to another. */
    public enum Kind {
        LEARNING(39, 56), COMPASSION(70, 93), AGGRESSION(101, 121);
        final int from, to;
        Kind(int from, int to) { this.from = from; this.to = to; }
    }
    private static final int PIECES = 18;
    // Where the hoops hang, on the temple's own measures: outside the pen's left wall. From a picture of the original.
    private static final float[][] PEGS = {{-22.5f, -14.5f}, {-24.5f, -19}, {-19.5f, -10.5f}};
    private static final Kind[] ORDER = {Kind.LEARNING, Kind.COMPASSION, Kind.AGGRESSION};

    public Kind kind = Kind.LEARNING;
    public float length;
    /** What the free end is tied to, or null. */
    public Instance tied;
    private Creature creature;
    private boolean taken, held, stretching;       // one is in use; its free end is in the hand; its length is being set
    private final Scene scene;
    private final Instance[] hoops = new Instance[3], pieces = new Instance[PIECES];
    private final Model[][] strips = new Model[3][4];
    private final Model[] rings = new Model[3];
    private float hx, hy, hz, gx, gz, clock, puff, pressedAt = -9;
    private Instance pressedOn;

    public Leash(Scene scene, Texture picture) {
        this.scene = scene;
        for (Kind k : Kind.values()) {
            rings[k.ordinal()] = ring(picture, k);
            for (int i = 0; i < 4; i++) strips[k.ordinal()][i] = strip(picture, k, i / 4f);
        }
        for (int i = 0; i < 3; i++) hoops[i] = piece(rings[i]);
        for (int i = 0; i < PIECES; i++) pieces[i] = piece(strips[0][i % 4]);
    }

    private Instance piece(Model m) {
        Instance i = new Instance(m, new Placement(org.openisle.format.MapScript.Kind.OBJECT, "CREATE_TOOL", "", 0, 0), 0, 1);
        i.scripted = i.fixed = i.hidden = true;
        scene.instances.add(i);
        return i;
    }

    private static Part part(Texture t, float[] pos, float[] uv, int[] index) {
        Part p = new Part();
        p.detail = Part.NEAR | Part.MIDDLE | Part.FAR;
        p.pos = pos;
        p.uv = uv;
        p.normal = new float[pos.length];
        for (int i = 1; i < pos.length; i += 3) p.normal[i] = 1;
        p.texture = t;
        p.colour = -1;
        p.alphaCut = 90;
        p.index = new int[index.length * 2];       // seen from both sides
        for (int i = 0; i < index.length; i += 3) for (int k = 0; k < 3; k++) { p.index[i * 2 + k] = index[i + k]; p.index[i * 2 + 3 + k] = index[i + 2 - k]; }
        return p;
    }

    /** A length of it, one metre up from the origin and one across: two strips crossing. */
    private static Model strip(Texture t, Kind k, float u) {
        float[] pos = new float[24], uv = new float[16];
        for (int s = 0; s < 2; s++) for (int i = 0; i < 4; i++) {
            float side = i % 2 - 0.5f, up = i / 2;
            pos[(s * 4 + i) * 3 + s * 2] = side;
            pos[(s * 4 + i) * 3 + 1] = up;
            uv[(s * 4 + i) * 2] = u + up / 4;
            uv[(s * 4 + i) * 2 + 1] = (i % 2 == 0 ? k.from : k.to) / 256f;
        }
        Model m = new Model();
        m.parts.add(part(t, pos, uv, new int[] {0, 1, 2, 1, 3, 2, 4, 5, 6, 5, 7, 6}));
        m.radius = 5;
        m.height = 1;
        return m;
    }

    /** A hoop one metre from middle to edge. */
    private static Model ring(Texture t, Kind k) {
        int n = 28;
        float[] pos = new float[(n + 1) * 6], uv = new float[(n + 1) * 4];
        int[] index = new int[n * 6];
        for (int i = 0; i <= n; i++) for (int s = 0; s < 2; s++) {
            double a = i * 2 * Math.PI / n;
            int v = i * 2 + s;
            pos[v * 3] = (float) Math.cos(a);
            pos[v * 3 + 1] = (float) Math.sin(a);
            pos[v * 3 + 2] = (s - 0.5f) * 0.42f;
            uv[v * 2] = Math.min(0.999f, i / (float) n);
            uv[v * 2 + 1] = (s == 0 ? k.from : k.to) / 256f;
        }
        for (int i = 0; i < n; i++) { int v = i * 2; int[] q = {v, v + 1, v + 2, v + 1, v + 3, v + 2}; System.arraycopy(q, 0, index, i * 6, 6); }
        Model m = new Model();
        m.parts.add(part(t, pos, uv, index));
        m.radius = 1.2f;
        m.height = 1;
        return m;
    }

    // ---- how things stand

    public Creature creature() { return creature; }
    /** Whether the player has one end of it. */
    public boolean inHand() { return taken && held; }
    public boolean taken() { return taken; }

    /** Where the free end is, or null if nobody is on it. */
    public float[] end() {
        if (!taken || creature == null) return null;
        if (held) return new float[] {gx, hy, gz};
        if (tied == null || tied.hidden) return null;
        return new float[] {tied.x, top(tied), tied.z};
    }

    private static float top(Instance i) { return i.y + Math.min(6, i.model.height * i.scale * 0.5f); }

    // ---- using it

    private Creature mine() { return scene.creatures.isEmpty() || scene.creatures.get(0).guest || scene.creatures.get(0).unchosen ? null : scene.creatures.get(0); }

    /** Whoever of the player's is under the hand: the creature, or its young one. */
    private Creature under(float[] o, float[] d) {
        Creature best = null;
        float near = 1e9f;
        for (Creature c : scene.creatures) {
            float t = c.guest || c.unchosen || c.scripted ? -1 : ball(o, d, c.body.x, c.body.y + c.height() * 0.5f, c.body.z, c.height() * 0.42f);
            if (t > 0 && t < near) { near = t; best = c; }
        }
        return best;
    }

    private void attach(Creature c) {
        creature = c;
        c.deeds.leash = this;
        length = 12 + 2 * c.height();
        scene.ear.heard("leash", c.body, 1);
    }

    /** Off it comes, and back to its peg. */
    public void drop() {
        if (creature != null) { creature.deeds.leash = null; scene.ear.heard("leash", creature.body, 1); }
        creature = null;
        tied = null;
        taken = held = stretching = false;
    }

    /** On if it is off, and off if it is on. */
    public void toggle() {
        if (creature != null) { drop(); return; }
        Creature c = mine();
        if (c == null) return;
        taken = held = true;
        attach(c);
    }

    /** The next kind, or the one before. */
    public void change(int by) {
        kind = Kind.values()[(kind.ordinal() + by + 3) % 3];
        if (taken) scene.ear.heard("leash", creature == null ? hoops[kind.ordinal()] : creature.body, 1);
    }

    /** The one whose hoop is under the hand, or null. */
    public Kind over(float[] o, float[] d) {
        Kind best = null;
        float near = 1e9f;
        for (Kind k : Kind.values()) {
            Instance h = hoops[k.ordinal()];
            if (h.hidden || taken && k == kind) continue;
            float t = ball(o, d, h.x, h.y, h.z, 1.5f * h.scale);
            if (t > 0 && t < near) { near = t; best = k; }
        }
        return best;
    }

    private static float ball(float[] o, float[] d, float x, float y, float z, float r) {
        float ax = x - o[0], ay = y - o[1], az = z - o[2], t = ax * d[0] + ay * d[1] + az * d[2], q = ax * ax + ay * ay + az * az - t * t;
        return t > 0 && q < r * r ? t : -1;
    }

    /** Whatever the leash could be fixed to under the hand, no further than this; or null. */
    public Instance thing(float[] o, float[] d, float limit) {
        Instance best = null;
        for (Instance i : scene.instances) {
            org.openisle.format.MapScript.Kind k = i.placement.kind;
            if (i.hidden || i.held || i.fixed && k != org.openisle.format.MapScript.Kind.VILLAGER && k != org.openisle.format.MapScript.Kind.TREE || i.placement.command.matches("CREATE_(TOOL|STREAM|STORED|FIELD)") || k == org.openisle.format.MapScript.Kind.PLANNED || i == scene.temple) continue;
            float tall = i.model.height * i.scale, wide = k == org.openisle.format.MapScript.Kind.BUILDING ? Math.min(9, i.model.radius * i.scale * 0.6f) : k == org.openisle.format.MapScript.Kind.TREE ? tall * 0.17f : Math.max(0.7f, Math.min(4, i.model.radius * i.scale * 0.7f));
            if (Math.abs(i.x - o[0]) + Math.abs(i.z - o[2]) > limit * 1.5f + 20) continue;
            float flat = d[0] * d[0] + d[2] * d[2], t = ((i.x - o[0]) * d[0] + (i.z - o[2]) * d[2]) / Math.max(1e-6f, flat);
            float y = o[1] + d[1] * t;
            if (t <= 0 || t > limit + 8 || y < i.y - 0.5f || y > i.y + tall + 0.5f || Math.hypot(o[0] + d[0] * t - i.x, o[2] + d[2] * t - i.z) > wide) continue;
            if (k != org.openisle.format.MapScript.Kind.CREATURE) limit = t;
            best = i;
        }
        return best;
    }

    /** The Action Button is down. ground: the land under the hand. False if it is nothing to do with the leash. */
    public boolean press(float[] o, float[] d, float[] ground, int clicks) {
        Kind k = over(o, d);
        if (k != null && mine() != null) {         // one from the pen
            kind = k;
            scene.ear.heard("leash", hoops[k.ordinal()], 1);
            if (creature == null) taken = held = true;
            return true;
        }
        if (!taken) return false;
        float far = ground == null ? 900 : (float) Math.sqrt((ground[0] - o[0]) * (ground[0] - o[0]) + (ground[1] - o[1]) * (ground[1] - o[1]) + (ground[2] - o[2]) * (ground[2] - o[2]));
        Creature c = creature != null ? creature : under(o, d);
        boolean on = c != null && ball(o, d, c.body.x, c.body.y + c.height() * 0.5f, c.body.z, c.height() * 0.42f) > 0;
        if (creature == null) {
            if (on) attach(c);
            return true;                           // the hand is full of rope until it is shaken off
        }
        if (!held) {
            if (!grabbed(o, d)) return false;
            held = stretching = true;              // to be made longer or shorter
            return true;
        }
        if (stretching) {
            if (on) { drop(); return true; }
            held = stretching = false;
            if (tied == null) { drop(); return true; }
            Instance i = thing(o, d, far);
            if (i == tied) { length = 12 + 2 * creature.height(); held = true; tied = null; return true; } // untied there
            if (ground != null) length = Math.max(5, (float) Math.hypot(ground[0] - tied.x, ground[2] - tied.z));
            return true;
        }
        if (on) { drop(); return true; }
        Instance i = thing(o, d, far);
        boolean twice = i != null && i == pressedOn && clock - pressedAt < 0.5f;
        pressedOn = i;
        pressedAt = clock;
        if (twice || i != null && clicks > 1) {
            tied = i;
            held = false;
            scene.ear.heard("leash", i, 1);
        } else if (i != null) creature.deeds.order(i, i.x, i.z);
        else if (ground != null) creature.deeds.order(null, ground[0], ground[2]);
        return true;
    }

    /** Whether the hand is on the rope itself. */
    public boolean grabbed(float[] o, float[] d) {
        if (!taken || held || creature == null) return false;
        for (Instance p : pieces) if (!p.hidden && ball(o, d, p.x + p.m[3] / 2, p.y + p.m[4] / 2, p.z + p.m[5] / 2, 0.8f + 0.012f * (float) Math.hypot(p.x - o[0], p.z - o[2])) > 0) return true;
        return false;
    }

    // ---- every frame

    /** The hand, and the land under it. */
    public void hand(float x, float y, float z, float[] ground) {
        hx = x; hy = y; hz = z;
        if (ground != null) { gx = ground[0]; gz = ground[2]; } else { gx = x; gz = z; }
    }

    public void step(float dt) {
        clock += dt;
        if (creature != null && !scene.creatures.contains(creature) || tied != null && tied.hidden) drop();
        pen(dt);
        for (int i = 0; i < PIECES; i++) pieces[i].hidden = true;
        if (!taken) return;
        Instance ring = hoops[kind.ordinal()];
        if (creature == null) {                    // still wound up, in the hand
            ring.hidden = false;
            spin(ring, hx, hy - 0.8f, hz, 0.8f, clock * 1.5f);
            return;
        }
        ring.hidden = true;
        Instance b = creature.body;
        float ax = b.x + (float) Math.sin(b.yaw) * creature.height() * 0.05f, ay = b.y + creature.height() * 0.76f, az = b.z - (float) Math.cos(b.yaw) * creature.height() * 0.05f;
        if (held && !stretching || tied == null) rope(ax, ay, az, hx, hy, hz, length);
        else if (stretching) { rope(ax, ay, az, hx, hy, hz, 0); length = Math.max(5, (float) Math.hypot(gx - tied.x, gz - tied.z)); }
        else rope(ax, ay, az, tied.x, top(tied), tied.z, length);
    }

    private void rope(float ax, float ay, float az, float bx, float by, float bz, float long_) {
        float d = (float) Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az)), sag = (float) Math.sqrt(Math.max(0, long_ * long_ - d * d)) * 0.42f, wide = 0.2f + 0.045f * creature.height();
        if (kind != Kind.LEARNING) wide *= 1.35f;
        float px = ax, py = ay, pz = az;
        for (int i = 0; i < PIECES; i++) {
            float t = (i + 1f) / PIECES, x = ax + (bx - ax) * t, z = az + (bz - az) * t, y = ay + (by - ay) * t - sag * 4 * t * (1 - t);
            y = Math.max(y, Math.max(Terrain.SEA, scene.terrain.heightAt(x, z)) + wide * 0.4f);
            if (i == PIECES - 1) y = by;
            Instance p = pieces[i];
            p.model = strips[kind.ordinal()][i % 4];
            p.hidden = false;
            p.x = px; p.y = py; p.z = pz;
            float vx = x - px, vy = y - py, vz = z - pz, l = Math.max(0.01f, (float) Math.sqrt(vx * vx + vy * vy + vz * vz)), h = Math.max(0.01f, (float) Math.hypot(vx, vz));
            float sx = vz / h, sz = -vx / h;       // level, and across it
            float[] m = p.m;
            m[0] = sx * wide; m[1] = 0; m[2] = sz * wide;
            m[3] = vx; m[4] = vy; m[5] = vz;
            m[6] = (vy * sz) / l * wide; m[7] = (vz * sx - vx * sz) / l * wide; m[8] = (-vy * sx) / l * wide;
            p.scale = 1;
            p.light = 1;
            px = x; py = y; pz = z;
        }
    }

    private static void spin(Instance i, float x, float y, float z, float size, float turn) {
        i.x = x; i.y = y; i.z = z;
        i.scale = size;
        i.light = 1;
        float c = (float) Math.cos(turn), s = (float) Math.sin(turn), tc = (float) Math.cos(turn * 0.7f) * 0.35f, u = (float) Math.sqrt(1 - tc * tc);
        float[] m = i.m;                           // turning about, and rocking
        m[0] = c; m[1] = 0; m[2] = s;
        m[3] = -s * tc; m[4] = u; m[5] = c * tc;
        m[6] = -s * u; m[7] = -tc; m[8] = c * u;
    }

    /** The hoops by the pen, in their wisps of smoke. */
    private void pen(float dt) {
        Instance t = scene.temple;
        boolean show = t != null && !t.hidden && mine() != null;
        puff -= dt;
        for (int i = 0; i < 3; i++) {
            Instance h = hoops[ORDER[i].ordinal()];
            h.hidden = !show || taken && ORDER[i] == kind;
            if (h.hidden) continue;
            float px = PEGS[i][0] * t.scale, pz = PEGS[i][1] * t.scale, x = t.x + px * t.m[0] + pz * t.m[6], z = t.z + px * t.m[2] + pz * t.m[8], y = scene.terrain.heightAt(x, z) + 6.2f;
            spin(h, x, y, z, 1.6f, clock * 0.9f + i * 2.1f);
            if (puff < 0) scene.sparks.add(Sparks.Kind.SMOKE, x + Sparks.about(1.4f), y + Sparks.about(1), z + Sparks.about(1.4f), 0.9f, 2.4f, 0xE8E4DC, 0.22f).moving(Sparks.about(0.3f), 0.5f, Sparks.about(0.3f)).growing(0.5f);
        }
        if (puff < 0) puff = 0.35f;
    }

    // ---- saved with the game

    public List<String> record() {
        List<String> l = new ArrayList<>();
        if (creature != null && tied != null) l.add("leash\t" + kind + "\t" + tied.placement.command + "\t" + tied.x + "\t" + tied.z + "\t" + length);
        return l;
    }

    public void recall(String[] f) {
        Creature c = mine();
        Instance to = null;
        float x = Float.parseFloat(f[3]), z = Float.parseFloat(f[4]);
        double near = 8;                           // people may have moved a little
        for (Instance i : scene.instances) {
            double d = Math.hypot(i.x - x, i.z - z);
            if (d < near && !i.hidden && i.placement.command.equals(f[2])) { near = d; to = i; }
        }
        if (c == null || to == null) return;
        kind = Kind.valueOf(f[1]);
        taken = true;
        held = false;
        attach(c);
        tied = to;
        length = Math.max(5, Float.parseFloat(f[5]));
    }
}
