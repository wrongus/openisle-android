package org.openisle.script;

import java.util.HashMap;
import java.util.Map;
import org.openisle.creature.Creature;
import org.openisle.creature.Species;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ModelArchive.Part;
import org.openisle.format.ModelArchive.Texture;
import org.openisle.script.Machine.Task;
import org.openisle.script.Stage.Thing;
import org.openisle.world.Scene;
import org.openisle.world.Scene.Instance;

/**
 * What the scripts of the Brotherhood's Trials ask for. The first is the bowling: the rules, the scoring, the cow and all she says
 * are the game's own script. What each request means is openblack's finding (CHLApi and ScriptHighlightRules, GPL-3.0).
 */
final class Trials {
    /** The scroll, sign or board for each kind that scripts ask for, as the game's table of them has it; and what it becomes once read. */
    private static final int[] SHEETS = {454, 404, 402, 71, 72, 39, 38, 40, 36, 37};
    static int sheet(int kind) { return kind < 0 || kind >= SHEETS.length ? SHEETS[2] : SHEETS[kind]; }
    static int read(int sheet) { return sheet == 402 || sheet == 404 ? sheet + 1 : sheet; }
    static boolean board(int kind) { return kind == 3 || kind == 4; }

    static final String BOWLING = "Bowling";

    private final Stage stage;
    private final Scene scene;
    private final Stage.Host host;

    Trials(Stage stage, Scene scene, Stage.Host host) { this.stage = stage; this.scene = scene; this.host = host; }

    boolean call(int function, Task t) {
        switch (function) {
            case 66: {                             // a creature made after another: of another kind, somewhere
                t.pop();
                int type = t.whole();
                float[] p = t.place();
                t.pop(); t.pop();
                t.push(stage.create(47, type, p));
                return true;
            }
            case 130: {                            // so far beyond a place, seen from another, and round by an angle
                float turn = (float) Math.toRadians(t.pop()), far = t.pop();
                float[] to = t.place(), from = t.place();
                float x = to[0] - from[0], y = to[1] - from[1], z = to[2] - from[2], l = (float) Math.sqrt(x * x + y * y + z * z), c = (float) Math.cos(turn), s = (float) Math.sin(turn);
                if (l > 0) { x /= l; y /= l; z /= l; }
                t.push(new float[] {to[0] + (c * x - s * z) * far, to[1] + y * far, to[2] + (c * z + s * x) * far});
                return true;
            }
            case 151: { float r = t.pop(); float[] p = t.place(), at = stage.pressed(); t.push(at != null && Math.hypot(at[0] - p[0], at[2] - p[2]) < r); return true; }
            case 163: { Thing o = stage.thing(t); t.push(o.body != null && scene.miracles != null && scene.miracles.fires.burning(o.body)); return true; }
            case 465: { float r = t.pop(); float[] p = t.place(); if (scene.miracles != null) scene.miracles.fires.douse(p[0], p[2], r, 1e6f); return true; }
            case 217: { Instance i = scene.solids.hit(); t.push(i == null ? 0 : stage.number(i)); return true; }
            case 517: { Instance i = scene.flights.landed; t.push(i == null ? 0 : stage.number(i)); return true; }
            case 518: scene.flights.landed = null; scene.solids.forget(); return true;
            case 461: { float n = t.pop(); Thing o = stage.thing(t); score(o, (int) n); return true; }
            case 178: t.pop(); t.pop(); return true; // tied up by a leash: whoever is, is in a script's care already
            case 179: {                            // the player takes the leash
                Creature c = stage.thing(t).creature;
                if (c != null && scene.leash != null && scene.leash.creature() != c) { if (scene.leash.creature() != null) scene.leash.drop(); scene.leash.toggle(); }
                return true;
            }
            case 439: { Thing o = stage.thing(t); int bank = t.whole(), n = t.whole(); t.pop(); float[] p = stage.where(o); tags.put(n, new float[] {p[0], p[1], p[2], bank, 0}); return true; }
            case 440: { stage.thing(t); t.pop(); tags.remove(t.whole()); return true; }
            case 504: t.push(track(stage.words(t.whole()))); return true;
            case 522: t.pop(); return true;        // whether the villagers may be heard
            case 463: { Creature c = stage.thing(t).creature; boolean on = t.yes(); if (c != null) c.follows = on; return true; }
            case 473: { Creature old = stage.thing(t).creature, c = stage.thing(t).creature; if (c != null && old != null && c != old) { bind(c, old); host.raised(); } return true; }
            case 466: {                            // a place marked on something's body
                Instance i = stage.thing(t).body;
                int n = (int) t.pop();
                if (i == null || n < 0 || n >= i.model.points.length) { t.push(i == null ? new float[3] : new float[] {i.x, i.y, i.z}); return true; }
                float[] p = i.model.points[n];
                float x = p[0] * i.scale, y = p[1] * i.scale, z = p[2] * i.scale;
                t.push(new float[] {i.x + x * i.m[0] + y * i.m[3] + z * i.m[6], i.y + x * i.m[1] + y * i.m[4] + z * i.m[7], i.z + x * i.m[2] + y * i.m[5] + z * i.m[8]});
                return true;
            }
            case 482: { Creature c = stage.thing(t).creature; t.push(c == null || host.info() == null ? 0 : host.info().doing(c.action())); return true; }
            case 483: { int n = t.whole(); Creature c = stage.thing(t).creature; t.push(c == null || n < 0 || n >= MAGIC.length || MAGIC[n].isEmpty() ? 0 : c.deeds.skill(MAGIC[n])); return true; }
            case 484: { int n = t.whole(); Creature c = stage.thing(t).creature; t.push(c != null && n >= 0 && n < WORK.length && c.deeds.knows(WORK[n])); return true; }
            case 500: { float much = t.pop(); Creature c = stage.thing(t).creature; if (c != null) c.deeds.idea(much); return true; }
            case 509: t.push(true); return true;   // whether the spirits talk of what creatures learn
            case 510: t.pop(); t.pop(); t.pop(); return true; // whether it may learn something: whatever it sees, it may
            case 411: t.pop(); t.push(stage.now() < quitting); asked = stage.now(); return true; // whether a key is down: the one asked about is Escape
            case 470: power = 0; if (scope == null) { stage.steer(); float[] l = stage.view(); float dx = l[3] - l[0], dy = l[4] - l[1], dz = l[5] - l[2]; scope = new float[] {(float) Math.atan2(dx, dz), (float) Math.atan2(dy, Math.hypot(dx, dz)), 0}; } return true;
            case 471: scope = null; return true;
            case 477: { float v = t.pop(); if (scope != null) scope[2] = power = Math.max(0, Math.min(1, v)); return true; }
            case 489: t.push(host.button(t.yes())); return true;
            case 476: { gone = t.pop(); followed = stage.thing(t); stage.steer(); float[] l = stage.view(); trail = (float) Math.atan2(l[3] - l[0], l[5] - l[2]); was = null; return true; }
            case 472: { float s = t.pop(); float[] to = t.place(); Thing o = stage.thing(t); t.push(scene.flights.lands(stage.where(o), to, s)); return true; }
            case 505: {                            // rings of light that rise from a place
                float[] p = t.place();
                t.pop();
                int n = stage.place(p);
                Thing o = stage.things.get(n);
                o.glow = new float[] {10, 10, 0xFFFFFF};
                o.pieces = new java.util.ArrayList<>();
                glows.add(o);
                t.push(n);
                return true;
            }
            case 503: { int b = (int) t.pop(), g = (int) t.pop(), r = (int) t.pop(); Thing o = stage.thing(t); if (o.glow != null) o.glow[2] = (r & 255) << 16 | (g & 255) << 8 | b & 255; return true; }
            case 458: { float s = t.pop(); up = t.yes(); turns = (int) (s * 10); running = true; return true; }
            case 459: running = false; return true;
            case 460: place = t.whole(); return true;
            case 467: t.push(clock()); return true;
            case 188: {                            // a miracle of a script's own, at something
                t.pop(); t.pop();
                float s = t.pop();
                t.pop(); t.place();
                Thing o = stage.thing(t);
                String charm = charm(t.whole());
                if (o.creature == null || charm.isEmpty() || !o.creature.enchant(charm, s <= 0 ? 1e6f : s)) { t.push(0); return true; }
                int n = stage.place(stage.where(o));
                Thing spell = stage.things.get(n);
                spell.charmed = o.creature;
                spell.charm = charm;
                t.push(n);
                return true;
            }
            case 378: { String charm = charm(t.whole()); Thing o = stage.thing(t); t.push(o.creature != null && o.creature.spells().containsKey(charm)); return true; }
            case 433: { float[] p = t.place(); t.push(scene.terrain.heightAt(p[0], p[2]) > org.openisle.world.Terrain.SEA + 0.2f && !scene.creatures.isEmpty() && scene.creatures.get(0).canReach(p[0], p[2])); return true; }
            case 447: case 448: {                  // the first in a flock, and the one after another
                Thing after = function == 448 ? stage.thing(t) : null;
                java.util.List<Thing> all = stage.members(stage.thing(t));
                int i = after == null ? 0 : all.indexOf(after) + 1;
                t.push(i >= all.size() || all.get(i).body == null ? 0 : stage.number(all.get(i).body));
                return true;
            }
            case 499: t.pop(); t.pop(); return true; // keeps the player's bookmarks off it: we have none
            case 479: case 512: case 524: t.pop(); t.pop(); return true; // whether it can be bumped into, uses only its right hand, or feels miracles
            case 513: return true;
            case 523: { Thing o = stage.thing(t); if (o.creature != null) o.creature.spells().clear(); return true; }
            default: return false;
        }
    }

    // ---- Tyke

    private static final String LESSONS = "TykesComingOfAge", KEPT = "tyke.";
    private static final int RACES = 9, CHICKEN = 4;
    private static final int[] WORK = {1, 2, 0, 4, 5, 6}; // what scripts call each kind of work, by our numbers, which are those of the game's texts
    /** Miracles by the number scripts use. Those left out are the stronger sorts, which our creatures don't learn apart. */
    private static final String[] MAGIC = {"", "FIRE", "", "", "LIGHTNING_BOLT", "", "", "BEAM_EXPLOSION", "", "", "HEAL", "", "", "NATURE", "FOOD", "", "STORM", "", "", "SHIELD", "PHYSICAL_SHIELD", "WOOD", "WATER", "", "FLYING_FLOCK", "GROUND_FLOCK"};
    private Map<String, Float> lessons = new HashMap<>();
    private float settling = -1;                   // until his lessons may go on from where they were
    private Creature hidden;                       // the player's, while the egg is seen to

    private Creature tyke() { for (Creature c : scene.creatures) if (c.master != null) return c; return null; }

    void young(Map<String, Float> m) { m.forEach((k, v) -> { if (k.startsWith(KEPT)) lessons.put(k.substring(KEPT.length()), v); }); }

    private static boolean kept(String v) { return v.equals("TrainingGuide") || v.endsWith("Cinema") || v.equals("StoreOver") || v.equals("StartedOnSpells") || v.matches("Tyke(Uses|Goes|Builds|Impresses|Dances|Casts)\\w*"); }
    private static final String[] SHARED = {"SpellsLearnt", "SkillsLearnt", "CreatureCanBuildFlag", "TykeStoreCount", "TykeFree", "EveWatching"};

    private static boolean own(Machine m, String v) { return java.util.Arrays.asList(m.owned(LESSONS)).contains(v); }

    /** What to remember of his lessons in a saved game. */
    void keep(Machine m, Map<String, Float> to) {
        if (!m.running(LESSONS) || settling >= 0) { lessons.forEach((k, v) -> to.put(KEPT + k, v)); return; }
        for (String v : m.owned(LESSONS)) if (kept(v)) to.put(KEPT + v, m.own(LESSONS, v));
        for (String v : SHARED) to.put(KEPT + v, own(m, v) ? m.own(LESSONS, v) : m.get(v));
    }

    /** Sets off what there is of him on the isle: his egg, or his lessons. */
    private void raise(Machine m) {
        machine = m;
        Creature c = tyke();
        if (c == null) { m.start("TykesNest"); return; }
        m.set("Tyke", stage.number(c));
        m.set("TykeIsReady", 1);
        m.start("TykeRestraint");
        if (beaten.contains(CHICKEN)) { m.start("BabySitter"); return; }
        stores = c.deeds.knows(4);
        m.start(LESSONS);
        if (lessons.getOrDefault("TrainingGuide", 0f) > 0) settling = 0.3f; // it sets everything back to nothing as it begins, then waits a little
    }

    private boolean stores;

    private void resume() {
        if (stores && tyke() != null) tyke().deeds.set(4, 1); // the script begins by having him forget the store
        lessons.forEach((k, v) -> { if (own(machine, k)) machine.own(LESSONS, k, v); else machine.set(k, v); });
        if (lessons.getOrDefault("TrainingGuide", 0f) == 88) { machine.own(LESSONS, "TrainingGuide", 0); machine.own(LESSONS, "FoodCinema", 0); return; } // he was in the middle of one: from its beginning, then
        Thing o = stage.scroll(9, new float[] {1093.06f, 136, 1206.5f}, LESSONS);
        if (o != null) machine.own(LESSONS, "TykeHighlight", stage.add(o));
    }

    /** By the temple in the story's own lands stands an egg: Ultimate's way of having him there. */
    void egg(Machine m) {
        machine = m;
        if (m.running("CustomTykeManager")) return;
        Creature c = tyke();
        if (c != null) m.set("Tyke", stage.number(c));
        m.set("TykeManager", host.young() ? 0 : -1);
        m.start("CustomTykeManager");
    }

    /** Those the egg's script would take away and bring back, we only put out of sight. True if that was all there was to do. */
    boolean away(Thing o, String script) {
        if (o.creature == null || !script.equals("CustomTykeManager")) return false;
        if (o.creature.master != null) {           // back into his egg
            java.util.List<String> l = new java.util.ArrayList<>();
            l.add(o.creature.species.name());
            if (size > 0) o.creature.grow(size);
            l.addAll(o.creature.record());
            for (String r : o.creature.opinions.record()) l.add("thinks\t" + r);
            l.add("thinks\t");
            scene.tucked = l;
            return false;
        }
        hidden = o.creature;
        hidden.scripted = hidden.body.hidden = true;
        return true;
    }
    private float size;

    boolean back(float[] p) {
        if (hidden == null) return false;
        hidden.body.hidden = false;
        hidden.stand(p[0], p[2]);
        Creature y = host.young(p[0], p[2]);
        if (y != null) { bind(y, hidden); y.scripted = true; }
        scene.tucked = null;
        waking = hidden;
        hidden = null;
        return true;
    }

    private void bind(Creature young, Creature old) {
        young.guest = false;
        young.master = old;
        young.follows = true;
        for (Creature c : scene.creatures) if (c != young && c.master == young) c.master = null;
    }

    /** Has a creature know something, or partly, or not at all: 0 for work, 1 for miracles. */
    void teach(Creature c, int sort, int what, float much) {
        if (c == null || c.master == null) return; // others are taught by what they see
        if (sort == 0 && what >= 0 && what < WORK.length && WORK[what] > 0) c.deeds.set(WORK[what], much);
        if (sort == 1 && what > 0 && what < MAGIC.length && !MAGIC[what].isEmpty()) c.deeds.set(MAGIC[what], much);
    }

    private Machine machine;
    private final Map<Integer, float[]> tags = new HashMap<>(); // sounds that go on for as long as they are wanted
    private static final float AGAIN = 7;

    private Creature waking;                       // the player's, once the scene with the egg is over

    private void tyke(float dt) {
        if (!stage.busy()) { Creature y = tyke(); if (y != null) size = y.height(); } // before any scene makes him smaller
        if (waking != null && !stage.busy()) { waking.scripted = false; waking = null; }
        if (settling >= 0 && (settling -= dt) < 0) resume();
        for (Map.Entry<Integer, float[]> e : tags.entrySet()) if ((e.getValue()[4] -= dt) < 0) { float[] v = e.getValue(); v[4] = AGAIN; host.sound(e.getKey(), (int) v[3], v); }
        for (Creature c : scene.creatures) if (c.master != null && !scene.creatures.contains(c.master) && !scene.creatures.get(0).guest && scene.creatures.get(0) != c) c.master = scene.creatures.get(0); // it goes on with whatever its master has become
    }

    // ---- the zebra's ballista

    /** The three kinds of flower scripts can plant, by their place in the game's AllMeshes.h; the herbs are the third. */
    static final int[] FLOWERS = {446, 447, 80};
    private static final int BOW = 62, PIVOT = 63, TOWER = 64;
    private Instance tower, pivot, bow;
    private boolean back;
    private float drawn;

    /** A tower, with a pivot and a bow on top that turn by themselves. How they stand and turn was found by openblack (Scenery/AnimatedStaticRules, GPL-3.0). */
    Instance ballista(float x, float z) {
        Instance t = part(TOWER, x, z), p = part(PIVOT, x, z), b = part(BOW, x, z);
        if (t == null || p == null || b == null) return null;
        dismantle();
        tower = t; pivot = p; bow = b;
        back = false;
        drawn = 1e6f;
        return t;
    }

    private Instance part(int mesh, float x, float z) {
        Model m = host.model(mesh);
        if (m == null) return null;
        Instance i = new Instance(m, new Placement(Kind.OBJECT, "CREATE_BALLISTA", "", x, z), scene.terrain.heightAt(x, z), scene.terrain.lightAt(x, z));
        i.scripted = i.fixed = true;
        scene.instances.add(i);
        return i;
    }

    private void dismantle() { if (tower != null) { scene.instances.remove(pivot); scene.instances.remove(bow); scene.instances.remove(tower); } tower = pivot = bow = null; }
    boolean aims(Instance i) { return i != null && i == tower; }
    /** Draws the bow back, or lets it go. */
    void pull(boolean b) { back = b; drawn = 0; }

    private void ballista(float dt) {
        if (tower == null) return;
        if (tower.hidden || !scene.instances.contains(tower)) { dismantle(); return; }
        Thing t = stage.things.get(stage.number(tower));
        double a = Math.toRadians(t.values[2]), up = Math.toRadians(t.values[3]);
        float s = (float) Math.sin(a), c = (float) Math.cos(a), us = (float) Math.sin(up), uc = (float) Math.cos(up), k = tower.scale;
        float[] side = {c, 0, -s}, front = {s * uc, us, c * uc}, high = {-s * us, uc, -c * us}; // it faces up its own z
        set(pivot, side, new float[] {0, 1, 0}, new float[] {s, 0, c}, 0, 10.1220264f * k, 0);
        set(bow, side, high, front, 0, 10.19f * k, 0);
        drawn += dt;
        org.openisle.format.AnimationArchive.Clip clip = scene.life == null ? null : scene.life.clip(bow, back ? "BALISTA_BALISTA_PULLBACK" : "BALISTA_BALISTA_SHOOT");
        if (clip != null) bow.pose.hold(clip, Math.min(clip.seconds * 0.98f, drawn));
    }

    private void set(Instance i, float[] x, float[] y, float[] z, float dx, float dy, float dz) {
        System.arraycopy(x, 0, i.m, 0, 3);
        System.arraycopy(y, 0, i.m, 3, 3);
        System.arraycopy(z, 0, i.m, 6, 3);
        i.scale = tower.scale;
        i.x = tower.x + dx; i.y = tower.y + dy; i.z = tower.z + dz;
        i.light = tower.light;
    }

    // The scope is openblack's (Camera/CannonAim, GPL-3.0): the view stays where it is, and the mouse turns it by a thousandth for each step.

    private float[] scope;                         // which way it looks, how high, and the power
    private float open, power, heading, pitch;
    private double quitting = -1, asked = -9;
    private Thing followed;
    private float gone, trail;
    private float[] was;

    boolean aiming() { return scope != null; }
    /** Escape is for the script while it keeps asking after it. */
    boolean leaves() { return stage.now() - asked < 0.6 && stage.led(); }
    void quits() { quitting = stage.now() + 0.35; }
    void unfollow() { followed = null; }
    void aim(float dx, float dy) {
        if (scope == null) return;
        scope[0] = (float) Math.IEEEremainder(scope[0] + dx * 0.001f, 2 * Math.PI);
        scope[1] = Math.max(-1.5f, Math.min(1.0472f, scope[1] - dy * 0.001f));
    }
    float[] scope() { return open <= 0 ? null : new float[] {open, power, heading, pitch}; }

    void view(float dt) {
        ballista(dt);
        glow(dt);
        if (scope != null && !stage.led()) scope = null;
        open = scope != null ? Math.min(1, open + dt) : Math.max(0, open - dt);
        float[] l = stage.view();
        if (scope != null) {
            heading = scope[0]; pitch = scope[1];
            float c = (float) Math.cos(pitch) * 20;
            l[3] = l[0] + (float) Math.sin(heading) * c; l[4] = l[1] + (float) Math.sin(pitch) * 20; l[5] = l[2] + (float) Math.cos(heading) * c;
        }
        if (followed == null) return;
        if (!stage.led() || followed.gone || followed.body == null || followed.body.hidden) { followed = null; return; }
        Instance b = followed.body;                // from behind, as it goes
        if (was != null && Math.hypot(b.x - was[0], b.z - was[1]) > 0.02) trail += (float) (Math.IEEEremainder(Math.atan2(b.x - was[0], b.z - was[1]) - trail, 2 * Math.PI) * (1 - Math.exp(-dt / 0.3)));
        was = new float[] {b.x, b.z};
        float high = b.y + b.model.height * b.scale * 0.5f;
        l[3] = b.x; l[4] = high; l[5] = b.z;
        l[0] = b.x - (float) Math.sin(trail) * gone * 0.94f; l[2] = b.z - (float) Math.cos(trail) * gone * 0.94f;
        l[1] = Math.max(high + gone * 0.34f, Math.max(scene.terrain.heightAt(l[0], l[2]), org.openisle.world.Terrain.SEA) + 1.5f);
    }

    // The rings are openblack's too (3D/GlowRings, GPL-3.0): each grows as it rises, fades in at the bottom and out in the top half.

    private final java.util.List<Thing> glows = new java.util.ArrayList<>();
    private final Map<Integer, Model> rings = new HashMap<>();

    private Model ring(int colour) {
        return rings.computeIfAbsent(colour, n -> {
            Texture t = scene.pictures.apply("hula");
            if (t == null) return null;
            int[] p = t.mips[0].clone();
            for (int i = 0; i < p.length; i++) p[i] = p[i] & 0xFF000000 | (p[i] >> 16 & 255) * (n >> 16 & 255) / 255 << 16 | (p[i] >> 8 & 255) * (n >> 8 & 255) / 255 << 8 | (p[i] & 255) * (n & 255) / 255;
            Part q = new Part();
            q.detail = Part.NEAR | Part.MIDDLE | Part.FAR;
            q.texture = new Texture(t.size, p);
            q.blend = q.light = true;
            q.alphaCut = 4;
            q.pos = new float[] {-1, 0, -1, 1, 0, -1, 1, 0, 1, -1, 0, 1};
            q.normal = new float[] {0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0};
            q.uv = new float[] {0, 0.25f, 0.25f, 0.25f, 0.25f, 0.5f, 0, 0.5f};
            q.index = new int[] {0, 1, 2, 0, 2, 3, 2, 1, 0, 3, 2, 0};
            Model m = new Model();
            m.radius = 1.5f;
            m.height = 0.1f;
            m.parts.add(q);
            return m;
        });
    }

    private void glow(float dt) {
        glows.removeIf(g -> g.gone);
        double now = stage.now() / 4.096;
        for (Thing g : glows) {
            int n = Math.max(0, Math.min(40, (int) g.glow[1]));
            Model m = ring((int) g.glow[2]);
            if (m == null) continue;
            while (g.pieces.size() > n) scene.instances.remove(g.pieces.remove(g.pieces.size() - 1));
            while (g.pieces.size() < n) {
                Instance i = new Instance(m, new Placement(Kind.OBJECT, "CREATE_GLOW", "", g.x, g.z), g.y, 1);
                i.scripted = i.fixed = true;
                g.pieces.add(i);
                scene.instances.add(i);
            }
            for (int k = 0; k < n; k++) {
                Instance i = g.pieces.get(k);
                double at = (now + (double) k / n) % 1;
                i.model = m;
                i.y = g.y + (float) at * 20;
                i.scale = Math.max(0.0001f, (float) (Math.sin(at * 7 - 12.3 * now) * 0.25 + at + 1) * g.glow[0]);
                i.fade = (float) (at < 0.25 ? at * 4 : at > 0.5 ? (1 - at) * 2 : 1);
            }
        }
    }

    // ---- the races

    /** The band of light along a race track, from the points in its file: laid out as openblack finds it (3D/TrackRibbon, GPL-3.0). */
    private int track(String name) {
        byte[] f = host.zones(name);
        int n = stage.place(new float[3]);
        Texture picture = scene.pictures.apply("hula");
        if (f == null || f.length < 100 || picture == null) return n;
        java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(f).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int many = Math.min(b.getInt(72), (f.length - 76) / 12), gap = 0;
        double longest = 0;
        float[][] at = new float[Math.max(0, many)][];
        for (int i = 0; i < many; i++) at[i] = new float[] {b.getFloat(76 + i * 12), 0, b.getFloat(84 + i * 12)};
        for (int i = 0; i < many; i++) { double d = Math.hypot(at[i][0] - at[(i + 1) % many][0], at[i][2] - at[(i + 1) % many][2]); if (d > longest) { longest = d; gap = i; } }
        if (many < 3) return n;
        float wide = 3, along = 0;
        java.util.List<float[]> left = new java.util.ArrayList<>(), right = new java.util.ArrayList<>();
        java.util.List<Float> u = new java.util.ArrayList<>();
        for (int i = 1; i < many - 1; i++) {
            float[] p = at[(gap + i) % many], q = at[(gap + i + 1) % many];
            float dx = q[0] - p[0], dz = q[2] - p[2], l = Math.max(0.1f, (float) Math.hypot(dx, dz));
            int pieces = 1 + (int) (l / 12);
            for (int k = 0; k < pieces; k++) {
                float x = p[0] + dx * k / pieces, z = p[2] + dz * k / pieces, sx = dz / l * wide, sz = -dx / l * wide;
                left.add(new float[] {x - sx, scene.terrain.heightAt(x - sx, z - sz) + 1, z - sz});
                right.add(new float[] {x + sx, scene.terrain.heightAt(x + sx, z + sz) + 1, z + sz});
                u.add(along);
                along += l / pieces / 100;
            }
        }
        Thing o = stage.things.get(n);
        o.pieces = new java.util.ArrayList<>();
        for (int from = 0; from + 1 < left.size(); from += 60) { // in lengths, so that those out of sight need not be drawn
            int to = Math.min(left.size() - 1, from + 60), c = to - from + 1;
            float mx = left.get(from + c / 2)[0], mz = left.get(from + c / 2)[2], my = scene.terrain.heightAt(mx, mz), far = 0;
            Part q = new Part();
            q.detail = Part.NEAR | Part.MIDDLE | Part.FAR;
            q.texture = picture;
            q.blend = true;
            q.light = true;
            q.alphaCut = 8;
            q.pos = new float[c * 6]; q.normal = new float[c * 6]; q.uv = new float[c * 4]; q.index = new int[(c - 1) * 12];
            for (int i = 0; i < c; i++) for (int s = 0; s < 2; s++) {
                float[] p = (s == 0 ? left : right).get(from + i);
                int v = i * 2 + s;
                q.pos[v * 3] = p[0] - mx; q.pos[v * 3 + 1] = p[1] - my; q.pos[v * 3 + 2] = p[2] - mz;
                q.normal[v * 3 + 1] = 1;
                q.uv[v * 2] = u.get(from + i) - (float) Math.floor(u.get(from)); q.uv[v * 2 + 1] = s == 0 ? 0.002f : 0.123f;
                far = Math.max(far, (float) Math.hypot(p[0] - mx, p[2] - mz));
            }
            for (int i = 0; i + 1 < c; i++) { int v = i * 2, k = i * 12; int[] t = {v, v + 1, v + 3, v, v + 3, v + 2, v + 3, v + 1, v, v + 2, v + 3, v}; System.arraycopy(t, 0, q.index, k, 12); }
            Model m = new Model();
            m.radius = far + 3; m.height = 5;
            m.parts.add(q);
            Instance i = new Instance(m, new org.openisle.format.MapScript.Placement(org.openisle.format.MapScript.Kind.OBJECT, "CREATE_TRACK", "", mx, mz), my, 1);
            i.scripted = i.fixed = true;
            scene.instances.add(i);
            o.pieces.add(i);
        }
        return n;
    }

    // ---- the clock

    private boolean running, up;
    private int turns, place;
    private float part;
    int clockAt() { return running ? place : 0; }
    float clock() { return turns / 10f; }

    // ---- creatures nobody can see

    private Creature vanishing;
    private float vanish;
    /** It says the words, and a moment later it is gone. */
    void vanish(Creature c) { vanishing = c; vanish = 2; }
    private static String charm(int magic) { return magic == 33 ? "INVISIBLE" : magic == 42 ? "ANTI_SPELL" : magic == 43 ? "FAST" : magic == 26 ? "FREEZE" : magic == 27 ? "SMALL" : magic == 28 ? "BIG" : magic == 29 ? "WEAK" : magic == 30 ? "STRONG" : magic == 34 ? "COMPASSION" : magic == 35 ? "ANGRY" : magic == 41 ? "ITCHY" : ""; }

    // ---- the score

    private Texture digits;

    /** Puts a number on a board: one picture of the sheet on a small one, up to three figures on a large. */
    private void score(Thing o, int n) {
        if (!o.board || o.body == null || o.score == n) return;
        o.score = n;
        if (o.plain == null) o.plain = o.body.model;
        if (digits == null) digits = scene.pictures.apply("scoreboard");
        if (digits == null) return;
        Model m = new Model();
        m.radius = o.plain.radius; m.height = o.plain.height; m.base = o.plain.base;
        m.parts.addAll(o.plain.parts);
        boolean large = o.scroll == SHEETS[4];
        float[][] at = large ? new float[][] {{1.8f, 2.84f, -0.38f}, {0, 2.84f, -0.38f}, {-1.72f, 2.84f, -0.38f}} : new float[][] {{0, 2.93f, -0.29f}}; // the places marked on each model
        String s = large ? String.valueOf(n) : "" + (char) ('0' + (n & 15));
        int count = Math.min(s.length(), at.length), spare = at.length - count;
        for (int i = 0; n >= 0 && i < count; i++) {
            int place = at.length - spare / 2 - 1 - i;
            float[] p = at[place];
            float x = spare % 2 == 0 ? p[0] : (p[0] + at[at.length - (spare + 1) / 2 - 1 - i][0]) / 2;
            m.parts.add(figure(s.charAt(i) - '0', x, p[1], p[2] - 0.1f));
        }
        o.body.model = m;
    }

    private Part figure(int n, float x, float y, float z) {
        float h = 0.95f, u = (n & 3) / 4f, v = (n >> 2) / 4f;
        Part q = new Part();
        q.detail = Part.NEAR | Part.MIDDLE | Part.FAR;
        q.texture = digits;
        q.blend = true;
        q.alphaCut = 40;
        q.pos = new float[] {x - h, y + h, z, x + h, y + h, z, x + h, y - h, z, x - h, y - h, z};
        q.normal = new float[] {0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0};
        q.uv = new float[] {u, v, u + 0.25f, v, u + 0.25f, v + 0.25f, u, v + 0.25f};
        q.index = new int[] {0, 1, 2, 0, 2, 3};
        return q;
    }

    // ---- the creatures

    private final Map<Creature, float[]> aims = new HashMap<>();
    private Creature bowler;
    private float swing;

    /** One of a creature's own actions, if it is one that the Trials brought. */
    boolean act(Creature c, int what, float[] p) {
        if (what == 189) { aims.put(c, p); return false; } // LookForever: where it will bowl to
        if (what != 335 && !(what == 197 && c.species == Species.OGRE)) return false;
        if (what == 197) aims.put(c, p);
        if (c.deeds.holding() == null) return true;
        c.perform(c.has("throw.bowl") ? "throw.bowl" : "throw.hurl_flat", 1);
        float[] to = aims.get(c);
        if (to != null) c.lookAt(to[0], to[2]);
        bowler = c;
        swing = 0;
        return true;
    }

    // ---- the Dojo

    /** What stands on each plinth once its creature is beaten, by its place in AllMeshes.h, and which creature that is. */
    private static final int[] HEADS = {13, 25, 15, 20, 11, 18, 22, 9, 23, 24, 21, 19, 26, 14, 10, 17, 12, 16};
    private static final float ROUND = 65, STEP = (float) Math.toRadians(20), TOP = 4, BELOW = 11, RISING = 3;
    static final String PLINTH = "Dojo ", BOUT = "Dojo fight ";
    private final Instance[] heads = new Instance[HEADS.length];
    private final float[] risen = new float[HEADS.length];
    private final java.util.Set<Integer> beaten = new java.util.TreeSet<>(), fought = new java.util.TreeSet<>();

    /** Which have been beaten in a game that is being taken up again. */
    void recall(java.util.List<String> done) {
        for (String s : done) if (s.startsWith(PLINTH) && !s.startsWith(BOUT)) beaten.add(Integer.parseInt(s.substring(PLINTH.length())));
        for (String s : done) if (s.startsWith(BOUT)) fought.add(Integer.parseInt(s.substring(BOUT.length())));
        if (done.contains(BOWLING)) beaten.add(0); // the cow's plinth is older than our Dojo
    }

    /** Sets the place up as the isle's own control script does, once the Brotherhood has spoken. */
    void dojo(Machine m) {
        Instance d = building();
        if (d != null) m.set("Dojo", stage.number(d));
        m.start("SetupDojo");
        m.set("ChallengeTotal", beaten.size());
        if (!beaten.isEmpty()) m.set("DojoIsThisFirstTrial", 0);
        for (int n : beaten) { m.set("CreatureInDojo", n, 1); raise(n, true); }
        for (int n : fought) m.set("DefeatedCreature", n, 1);
        m.start("SelectPlinth");
        m.start("DojoReminder");
        raise(m);
        if (!beaten.contains(SHEEP)) m.start("CreatureHerder"); else if (!beaten.contains(WOLF)) wolf(m);
    }

    private static final int WOLF = 1, SHEEP = 6;

    /** The wolf still waits for those who beat the sheep in an earlier sitting: what its script is told is what the sheep's would tell it. */
    private void wolf(Machine m) {
        int w = stage.create(47, 4, new float[] {1554.4f, 52, 2408.95f});
        Creature c = stage.things.get(w).creature;
        if (c == null) return;
        String n = host.words(7010)[1];
        if (!n.isEmpty()) c.name = n;
        c.look(-0.41f, c.fatness(), 1);
        c.grow(0.6f * Quests.GROWN);
        m.set("SheepTrialComplete", 1);
        m.set("PermInvis", 2);
        m.start("PermInvisibility", w);
        m.start("WolfTrial", stage.place(new float[] {1286.23f, 13.8f, 2298.99f}), stage.place(new float[] {1166.54f, 6, 2144.26f}), stage.place(new float[] {1554.4f, 52, 2408.95f}), w);
    }

    private boolean racing, restrained;
    private static final int ZEBRA = 12;
    private boolean firing, duel;
    private static final int RHINO = 10;
    /** Notes who has a plinth now that had none; and opens those Trials that wait for others. */
    void beaten(Machine m, java.util.List<String> learnt) {
        if (!racing && !beaten.contains(RACES) && m.get("ChallengeTotal") >= 2) { racing = true; m.start("StartTheRaces"); }
        if (!firing && !beaten.contains(ZEBRA) && m.get("ChallengeTotal") >= 3) { firing = true; m.set("ZebraReadyToStart", 1); m.start("ZebraChallenge"); }
        if (!duel && !beaten.contains(RHINO) && m.get("ChallengeTotal") >= 4) { duel = true; m.start("ZediFight"); }
        if (!restrained && m.get("TykeIsReady") == 1 && !m.running("TykeRestraint")) { restrained = true; m.start("TykeRestraint"); }
        for (int n = 0; n < HEADS.length; n++) if (m.get("CreatureInDojo", n) == 1 && beaten.add(n)) learnt.add(PLINTH + n);
        for (int n = 0; n < HEADS.length; n++) if (m.get("DefeatedCreature", n) == 1 && fought.add(n)) learnt.add(BOUT + n);
    }

    private Instance building() {
        for (Instance i : scene.instances) if (i.placement.command.equals("CREATE_CREATURE_ISLES_BUILDING") && i.placement.key.equals("Creature Dojo")) return i;
        return null;
    }

    /** A plinth comes up out of the ground, or is there already. Numbers and places are openblack's (DojoPlinthRules and DojoPlinthSystem). */
    void raise(int n, boolean there) {
        n = Math.max(0, Math.min(HEADS.length - 1, n));
        Instance d = building();
        Model m = heads[n] != null || d == null ? null : host.model(HEADS[n]);
        if (m == null) return;
        float a = n * STEP, x = (float) Math.cos(a) * ROUND, z = (float) Math.sin(a) * ROUND;
        float px = d.x + d.m[0] * x + d.m[6] * z, pz = d.z + d.m[2] * x + d.m[8] * z;
        Instance i = heads[n] = new Instance(m, new org.openisle.format.MapScript.Placement(org.openisle.format.MapScript.Kind.OBJECT, "CREATE_PLINTH", "", px, pz), 0, d.light);
        i.scripted = i.fixed = true;
        i.yaw = (float) Math.atan2(px - d.x, -(pz - d.z));
        risen[n] = there ? 1 : 0.0001f;
        scene.instances.add(i);
        rise(n, d);
    }

    /** The plinth a ray meets, or null. */
    Instance plinth(float[] o, float[] d) {
        Instance best = null;
        float near = 400;
        for (Instance i : heads) {
            if (i == null) continue;
            float g = scene.terrain.heightAt(i.x, i.z), tall = 14 * i.scale, x = i.x - o[0], y = g + tall / 2 - o[1], z = i.z - o[2], k = x * d[0] + y * d[1] + z * d[2];
            if (k < 1 || k > near || Math.hypot(d[0] * k - x, d[2] * k - z) > 5 || Math.abs(d[1] * k - y) > tall / 2) continue;
            near = k;
            best = i;
        }
        return best;
    }

    private void rise(int n, Instance d) {
        heads[n].y = scene.terrain.heightAt(heads[n].x, heads[n].z) + (TOP - (1 - risen[n]) * BELOW) * d.scale;
        heads[n].place();
    }

    void step(float dt) {
        tyke(dt);
        if (running) for (part += dt; part >= 0.1f; part -= 0.1f) turns += up ? 1 : -1; // it goes on below nothing: the scripts see to that
        if (vanishing != null && (vanish -= dt) <= 0) { vanishing.enchant("INVISIBLE", 1e6f); vanishing = null; }
        for (int n = 0; n < heads.length; n++) if (heads[n] != null && risen[n] < 1) { risen[n] = Math.min(1, risen[n] + dt / RISING); rise(n, building()); }
        if (stage.onIsle() && !scene.creatures.isEmpty()) scene.creatures.get(0).really = stage.global("CreatureInPosition") != 0 ? stage.global("OldScale") * Quests.GROWN : 0; // it is made to match the cow for as long as they play
        for (Thing o : stage.things.values()) if (o.board && !o.gone) { // the boards face whoever is looking
            org.openisle.render.Camera c = host.camera();
            o.body.yaw = (float) Math.atan2(c.x - o.body.x, -(c.z - o.body.z));
            o.body.place();
        }
        if (bowler == null) return;
        Instance ball = bowler.deeds.holding();
        if (ball == null) { bowler = null; return; }
        if ((swing += dt) < bowler.letsGo()) return;
        float[] to = aims.get(bowler);
        float dx = to == null ? (float) Math.sin(bowler.body.yaw) : to[0] - ball.x, dz = to == null ? -(float) Math.cos(bowler.body.yaw) : to[2] - ball.z, l = Math.max(0.1f, (float) Math.hypot(dx, dz));
        bowler.deeds.giveUp();
        scene.ear.heard("throw", ball, 30);
        scene.flights.launch(ball, dx / l * SPEED, 0, dz / l * SPEED);
        bowler = null;
    }
    private static final float SPEED = 30;         // metres a second, as openblack finds the original bowls
}
