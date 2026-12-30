package org.openisle.world;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ModelArchive.Part;
import org.openisle.format.ModelArchive.Texture;
import org.openisle.world.Scene.Instance;

/**
 * A way to another land: the ground is torn open over a turning funnel, which draws in whatever is let go near it.
 * What goes in here comes out at the other end. How it opens, levels the ground and carries things in is ported from
 * openblack (https://github.com/raffclar/openblack, GPL-3.0): VortexRules, VortexPullRules, VortexCrossingRules and
 * SurfaceOfRevolution. Its pictures come from the player's own game files.
 */
public final class Vortex {
    private static final float PULL = 50;
    public final float x, z;
    private final Scene scene;
    private final boolean out;
    private float age, due = 1;
    /** What has gone in, or has yet to come out: and people as the kind they are and their age. */
    public float food, wood;
    public final List<String[]> people = new ArrayList<>();
    private final Function<String[], Instance> maker;
    public boolean over;
    /** Draws nothing in: something comes out of it, in a scene. */
    public boolean still;
    public void close() { if (closing < 0) closing = 0; }

    /** One that things go into. */
    public Vortex(Scene scene, float x, float z) { this(scene, x, z, null); }

    /** One that things come out of, if there is somebody to make them. */
    public Vortex(Scene scene, float x, float z, Function<String[], Instance> maker) {
        this.scene = scene;
        this.x = x;
        this.z = z;
        this.maker = maker;
        out = maker != null;
    }

    public void step(float dt) {
        age += dt;
        look(dt);
        if (out) give(dt); else if (!still && age > WAIT + OPENING) take(dt);
        carry(dt);
    }

    // ---- how it looks
    // The pictures and the way they turn come from the game's own effect files, SF_LandscapeVortexInBefore,
    // InAfter and OutAfter. The timing, the levelling of the ground and the shapes of the funnels follow openblack.

    private static final float WAIT = 2, OPENING = 5;
    /** How wide the pictures on the ground are: 160 units by the size in the game's table. */
    public static final float SPAN = 160 * 0.28f;
    /** The picture the hole is torn by, and the ring about it; null without the game's files. */
    public Texture hole, ring;
    private float closing = -1;
    private final Instance[] funnels = new Instance[3];

    /** Its pictures: the hole, the ring, the funnel's flames, the ground of the funnel, and the stars. */
    public Vortex dressed(Function<String, Texture> pictures) {
        hole = pictures.apply("S_VortexBaseAlphacopy");
        ring = pictures.apply("S_VortexBaseMultiRing");
        float y = scene.terrain.heightAt(x, z);
        funnels[0] = funnel(pictures.apply("S_Teleport_Vortex_Texture01"), false, 40 * 0.8f, 1, 1, false, 0xFF787878, y);
        funnels[1] = funnel(pictures.apply("S_Teleport_Vortex_Texture"), false, 40 * 0.7f, 1, 1, true, -1, y);
        funnels[2] = funnel(pictures.apply("S_Teleport_stars"), true, 40 * 0.65f, 1.5f, 2, true, -1, y);
        return this;
    }

    /** How far it has opened, 0 to 1. */
    public float open() {
        float t = closing >= 0 ? 1 - closing / OPENING : out ? 1 : (age - WAIT) / OPENING;
        t = Math.max(0, Math.min(1, t));
        return (3 - 2 * t) * t * t;
    }

    /** A profile turned round the vertical: as wide as t, and rising as its root from 3 below, times size. */
    private Instance funnel(Texture t, boolean fades, float size, float wide, float rise, boolean light, int colour, float y) {
        if (t == null) return null;
        int round = 28, up = 14;
        Part q = new Part();
        q.detail = Part.NEAR | Part.MIDDLE | Part.FAR;
        q.pos = new float[(round + 1) * (up + 1) * 3];
        q.normal = new float[q.pos.length];
        q.uv = new float[(round + 1) * (up + 1) * 2];
        for (int j = 0, k = 0; j <= up; j++) for (int i = 0; i <= round; i++, k++) {
            float v = j / (float) up;
            v *= v;                                // closer together where it is steep
            double a = i * 2 * Math.PI / round;
            q.pos[k * 3] = (float) Math.cos(a) * v * wide * size;
            q.pos[k * 3 + 1] = ((float) Math.sqrt(rise * v) - 1) * 3 * size;
            q.pos[k * 3 + 2] = (float) Math.sin(a) * v * wide * size;
            q.normal[k * 3 + 1] = 1;
            q.uv[k * 2] = i / (float) round;
            q.uv[k * 2 + 1] = v;
        }
        q.index = new int[round * up * 12];
        for (int j = 0, k = 0; j < up; j++) for (int i = 0; i < round; i++) {
            int a = j * (round + 1) + i, b = a + 1, c = a + round + 1, d = c + 1;
            for (int s : new int[] {a, b, c, b, d, c, c, b, a, c, d, b}) q.index[k++] = s;
        }
        q.texture = t;
        q.colour = colour;
        q.blend = q.light = light;
        q.over = fades;                            // the stars stand before the sea and the sky
        q.swirl = new float[] {0, 0, 0, 0, fades ? 1 : 0, 1};
        Model m = new Model();
        m.parts.add(q);
        m.radius = 3 * size;
        m.height = 3 * size;
        Instance i = new Instance(m, new Placement(Kind.OBJECT, "CREATE_TOOL", "", x, z), y, 1);
        i.scripted = i.fixed = i.hidden = true;
        i.light = 1;
        scene.instances.add(i);
        return i;
    }

    private void look(float dt) {
        if (closing >= 0 && (closing += dt) > OPENING + WAIT) { over = true; for (Instance i : funnels) if (i != null) scene.instances.remove(i); return; }
        float open = open();
        level(closing >= 0 ? 1 : 1 - (1 - open) * (1 - open));
        float y = scene.terrain.heightAt(x, z), sway = (float) Math.sin(age);
        for (int k = 0; k < 3; k++) {
            Instance i = funnels[k];
            if (i == null) continue;
            i.hidden = open <= 0;
            float[] s = i.model.parts.get(0).swirl;
            if (k == 0) s[0] -= 0.2f * dt;
            if (k == 1) { s[0] += 0.3f * dt; s[2] = 0.4f * sway; s[3] = sway; }
            if (k == 2) { s[1] += (out ? -1 : 1) * dt; s[2] = 0.4f * sway; s[3] = sway; s[5] = open; i.scale = Math.max(0.01f, open); }
            s[0] %= 1;
            s[1] %= 1;
            i.y = k == 2 ? y + 15 : y - 2.5f + 2.2f * levelled;
            i.place();
        }
    }

    // ---- the ground it opens on, which it draws level

    private static final int HALF = 5;
    private int[] was;
    private float middle, levelled = -1;

    private void level(float much) {
        if (much <= levelled || much <= 0 && was == null) { levelled = Math.max(levelled, 0); return; }
        int cx = (int) (x / Terrain.CELL), cz = (int) (z / Terrain.CELL), n = HALF * 2 + 1;
        if (was == null) {
            was = new int[n * n];
            for (int i = 0; i < n * n; i++) middle += was[i] = scene.terrain.altitude(cx - HALF + i / n, cz - HALF + i % n);
            middle /= n * n;
        }
        if (much < 1 && much - levelled < 0.02f) return;
        List<Instance> on = new ArrayList<>();
        List<Float> above = new ArrayList<>();
        for (Instance i : scene.instances) if (!i.held && !scene.flights.has(i) && Math.hypot(i.x - x, i.z - z) < 70 && java.util.Arrays.asList(funnels).indexOf(i) < 0) { on.add(i); above.add(i.y - scene.terrain.heightAt(i.x, i.z)); }
        for (int i = 0; i < n * n; i++) {
            int px = cx - HALF + i / n, pz = cz - HALF + i % n;
            float d = (float) Math.hypot(px * Terrain.CELL - x, pz * Terrain.CELL - z), pull = d > 56 ? 0 : d < 50 ? 1 : (56 - d) / 6;
            scene.terrain.raise(px, pz, Math.max(0, Math.min(255, Math.round(was[i] + (middle - was[i]) * pull * much))));
        }
        levelled = much;
        for (int i = 0; i < on.size(); i++) { on.get(i).y = scene.terrain.heightAt(on.get(i).x, on.get(i).z) + above.get(i); on.get(i).place(); }
    }

    // ---- what it draws in: after openblack

    private static final class Drawn { Instance body; float age, high; }
    private final List<Drawn> drawn = new ArrayList<>();
    private int turn;
    private float tenth;

    private void take(float dt) {
        if ((tenth -= dt) > 0) return;
        tenth = 0.1f;
        float reach = turn++ % 3 == 0 ? PULL : PULL / 2;
        for (Instance i : new ArrayList<>(scene.instances)) {
            if (Math.hypot(x - i.x, z - i.z) > (scene.flights.has(i) ? SPAN / 3 : reach) || !loose(i)) continue;
            if (scene.flights.has(i) && i.y > scene.terrain.heightAt(x, z) + 6) continue;
            boolean known = false;
            for (Drawn d : drawn) known |= d.body == i;
            if (known) continue;
            scene.flights.stop(i);
            Drawn d = new Drawn();
            d.body = i;
            d.high = i.y - scene.terrain.heightAt(i.x, i.z);
            i.scripted = true;
            drawn.add(d);
            if (scene.villages == null) continue;
            float a = scene.villages.amount(i);    // it counts from now, even if the player leaves before it has gone
            if (a > 0) food += a; else wood -= a;
            if (i.placement.kind == Kind.VILLAGER) people.add(new String[] {i.placement.key, "" + scene.villages.age(i)});
        }
    }

    /** Round and down into the middle, faster the nearer it is. */
    private void carry(float dt) {
        if (dt <= 0) return;
        for (Drawn d : new ArrayList<>(drawn)) {
            Instance i = d.body;
            d.age += dt;
            float dx = i.x - x, dz = i.z - z, blend = Math.min(1, d.age / 8), r = (float) Math.hypot(dx, dz);
            r = Math.max(3, r - blend * dt * r);
            double a = Math.atan2(dz, dx) + blend * dt * 30 / r;
            if (r < 4 && blend >= 1) { drawn.remove(d); swallow(i); continue; }
            float v = Math.min(1, d.age);
            i.x += (x + (float) Math.cos(a) * r - i.x) * v;
            i.z += (z + (float) Math.sin(a) * r - i.z) * v;
            i.y = ((float) Math.sqrt(r * 640) - 80 - d.high) * blend + scene.terrain.heightAt(i.x, i.z) + d.high;
            i.lean(dt * 1.5f);
            i.place();
        }
    }

    private boolean loose(Instance i) {
        String c = i.placement.command;
        if (i.hidden || i.scripted && !c.equals("CREATE_HEAP") || i.fixed || i.held && !scene.flights.has(i)) return false;
        Kind k = i.placement.kind;
        boolean moved = Math.hypot(i.x - i.placement.x, i.z - i.placement.z) > 3; // what grows here stays, unless it was brought
        return c.equals("CREATE_HEAP") || k == Kind.VILLAGER || k == Kind.ANIMAL && i.placement.type < 11 || moved && (k == Kind.TREE || c.equals("CREATE_MOBILEOBJECT") || c.equals("CREATE_MOBILE_STATIC") && i.placement.type > 1 && i.model.radius * i.scale < 7);
    }

    private void swallow(Instance i) {
        scene.flights.stop(i);
        if (scene.villages != null) {
            scene.villages.lost(i);
        }
        i.hidden = true;
        scene.ear.heard("teleport", i, 1);
    }

    private void give(float dt) {
        if ((due -= dt) > 0) return;
        due = 0.2f;                                // every second turn something comes out at a random angle
        double a = Math.random() * 2 * Math.PI;
        float sx = (float) Math.sin(a), cz = (float) -Math.cos(a), fast = 8 + Sparks.any() * 5, y = scene.terrain.heightAt(x, z) + 1;
        if (food >= 1) { float n = Math.min(food, 1000); scene.villages.pour(true, x + sx * 16, y + 5, z + cz * 16, n); food -= n; }
        else if (wood >= 1) { float n = Math.min(wood, 1000); scene.villages.pour(false, x + sx * 16, y + 5, z + cz * 16, n); wood -= n; }
        else if (!people.isEmpty()) {
            Instance i = maker.apply(people.remove(0));
            if (i == null) return;
            i.x = x + sx * 16; i.z = z + cz * 16; i.y = y;
            i.place();
            scene.flights.launch(i, sx * fast, 10 + Sparks.any() * 5, cz * fast);
        } else if (closing < 0) closing = 0;
    }
}
