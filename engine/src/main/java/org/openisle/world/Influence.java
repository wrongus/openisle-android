package org.openisle.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.openisle.format.MapScript;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ModelArchive.Part;
import org.openisle.format.ObjectInfo;
import org.openisle.world.Scene.Instance;
import org.openisle.world.Villages.Village;

/**
 * How far each god's power reaches, and how much each village believes in whom. Inside their own border players may
 * use the hand and cast miracles; outside it the hand soon has no power left. Villages that are impressed enough come
 * over. What everything is worth and what each village starts with come from the game's files; which number in them
 * means what is our reading, and boredom and how fast the hand's power goes are ours.
 */
public final class Influence {
    public static final String PLAYER = "PLAYER_ONE", NOBODY = "NEUTRAL";
    /** The game shows belief in thousandths: a map's 0.5 is 500 to a player. */
    public static final float SHOWN = 1000;
    private static final float CELL = 10, TALL = 24;

    /** Power that a quest gives, or takes away, for a while: round a place, or round something that may move. */
    public static final class Patch {
        public float x, z, r;
        public boolean against;
        public Instance on;
        private float seenX, seenZ;
    }
    private static final class Source { String owner; float x, z, r; }

    /** A number that rises over somebody who has been impressed. */
    public static final class Mark { public float x, y, z, age; public String text; }

    private final Scene scene;
    private final Villages villages;
    private final ObjectInfo info;
    private final int own;
    private final float towns, players, rate;
    private final Map<Integer, Float> single;
    private List<Source> sources = new ArrayList<>();
    public final List<Patch> patches = new ArrayList<>();
    public final List<Mark> marks = new ArrayList<>();
    private final Map<String, Instance> walls = new TreeMap<>();
    private boolean veiled;
    /** Whether the borders are to be seen at all. */
    public void veil(boolean v) { veiled = v; for (Instance i : walls.values()) i.hidden = v; }
    /** Each god's border, as short lines: x, z, x, z. */
    public final Map<String, List<float[]>> borders = new TreeMap<>();
    private float wait;
    private String last = "";

    public Influence(Scene scene, Villages villages, MapScript script, ObjectInfo info, int own) {
        this.scene = scene;
        this.villages = villages;
        this.info = info;
        this.own = own;
        towns = script.townInfluence;
        players = script.playerInfluence;
        single = script.townsInfluence;
        rate = script.balance.getOrDefault(0, 1f);
        for (Village v : villages.all) {
            v.belief.putAll(script.belief.getOrDefault(v.id, new TreeMap<>()));
            v.caps.putAll(script.caps.getOrDefault(v.id, new TreeMap<>()));
            v.belief.putIfAbsent(v.owner, v.owner.equals(NOBODY) ? 0.5f : 1f);
        }
    }

    // ---- how far it reaches

    /** Whether there are limits at all: not before the player has a temple. */
    public boolean limits() { return scene.temple != null && !scene.temple.hidden; }

    private List<Source> survey() {
        List<Source> l = new ArrayList<>();
        for (Instance i : scene.instances) if (i == scene.temple && !i.hidden || i.placement.command.equals("CREATE_CITADEL") && !i.hidden && !i.placement.owner.isEmpty()) {
            Source s = new Source();
            s.owner = i == scene.temple ? PLAYER : i.placement.owner;
            s.x = i.x; s.z = i.z;
            s.r = info.temple() * players;
            l.add(s);
        }
        for (Village v : villages.all) {
            if (v.owner.equals(NOBODY) || v.centre == null || v.centre.hidden) continue;
            Source s = new Source();
            s.owner = v.owner;
            s.x = v.centre.x; s.z = v.centre.z;
            s.r = info.reach(v.centre.placement.key);
            if (v.size() > 0) for (Instance i : villages.lived(v)) s.r += info.reach(i.placement.key) * Math.max(0, Math.min(1, i.health));
            s.r *= single.getOrDefault(v.id, towns);
            l.add(s);
        }
        return l;
    }

    /** How strong a god is here: 1 in the middle, 0 at the edge, less beyond. */
    private static float strength(List<Source> l, String owner, float x, float z) {
        float best = -9;
        for (Source s : l) if (s.owner.equals(owner) && s.r > 0) best = Math.max(best, 1 - (float) Math.hypot(x - s.x, z - s.z) / s.r);
        return best;
    }

    /** The same, less whatever a rival has here. */
    private static float hold(List<Source> l, String owner, float x, float z) {
        float mine = strength(l, owner, x, z), other = 0;
        for (Source s : l) if (!s.owner.equals(owner) && s.r > 0) other = Math.max(other, 1 - (float) Math.hypot(x - s.x, z - s.z) / s.r);
        return other > 0 ? mine - other : mine;
    }

    /** How strong this god is at a place, as quests ask: 0 for not at all. */
    public float at(String owner, float x, float z) {
        if (!limits() && owner.equals(PLAYER)) return 1;
        float best = 0;
        if (owner.equals(PLAYER)) for (Patch p : patches) {
            place(p);
            float k = 1 - (float) Math.hypot(x - p.x, z - p.z) / Math.max(0.1f, p.r);
            if (k <= 0) continue;
            if (p.against) return 0;
            best = Math.max(best, k);
        }
        return Math.max(best, hold(sources, owner, x, z));
    }

    /** How far outside the player's border this is, in metres; 0 inside it. */
    public float outside(float x, float z) {
        if (at(PLAYER, x, z) > 0) return 0;
        float d = 3000;
        for (Source s : sources) if (s.owner.equals(PLAYER)) d = Math.min(d, (float) Math.hypot(x - s.x, z - s.z) - s.r);
        for (Patch p : patches) if (!p.against) d = Math.min(d, (float) Math.hypot(x - p.x, z - p.z) - p.r);
        return Math.max(1, d);
    }

    private static void place(Patch p) { if (p.on != null) { p.x = p.on.x; p.z = p.on.z; } }

    // ---- the hand

    /** What power is left in the hand outside the border, 0 to 1. */
    public float charge = 1;
    private boolean out;
    private String word;
    private float hush;
    private float clock;

    /** Where the hand is now. */
    public void hand(Instance hand, float x, float z, float dt) {
        float far = limits() ? outside(x, z) : 0;
        if (far > 0) {
            if (!out && charge > 0 && hand != null) scene.ear.heard("influence", hand, 1);
            charge = Math.max(0, charge - dt * (0.05f + far / 400));
        } else {                                   // worshippers bring it back sooner
            int n = 0;
            for (Shrine s : villages.shrines) if (s.owner.equals(PLAYER)) n += s.people();
            charge = Math.min(1, charge + dt * (0.08f + 0.02f * Math.min(12, n)));
        }
        out = far > 0;
    }

    /** Whether the hand is outside and has nothing left. */
    public boolean spent() { return out && charge <= 0; }
    /** How much of the hand is to be seen. */
    public float solid() { return !out ? 1 : 0.45f + 0.55f * Math.min(1, charge * 2); }

    /** Whether the player may do this here: what is "17" to pick up, "22" to throw, "23" for miracles, "24" to tap. If not, a spirit says so. */
    public boolean may(String what, Instance hand) {
        if (!spent()) return true;
        if (hand != null) scene.ear.heard("outofbounds", hand, 1);
        if (clock > hush) {
            hush = clock + 14;
            word = Math.random() < 0.6 ? "NEW_INTERFACE_" + what : what.equals("23") ? "INFLUENCE_ADVICE_0" + (5 + (int) (Math.random() * 2)) : "INFLUENCE_ADVICE_0" + (1 + (int) (Math.random() * 2));
        }
        return false;
    }

    public String word() { String w = word; word = null; return w; }

    // ---- belief

    /** What has to be beaten before a village comes over, and how far the player has got. */
    public float needed(Village v) { return v.belief.getOrDefault(v.owner, 0f); }
    public float mine(Village v) { return v.belief.getOrDefault(PLAYER, 0f); }

    /**
     * Something worth seeing has happened: everyone near enough thinks more of the player for it.
     * how: what sort of thing, as they tire of seeing the same again; worth: the file's number for each who sees it.
     */
    public void impress(String how, float worth, float x, float z, float reach) {
        for (Village v : villages.all) if (!v.yours() && v.centre != null && Math.hypot(v.centre.x - x, v.centre.z - z) < reach + 200) impress(v, how, worth, x, z, reach);
    }

    private void impress(Village v, String how, float worth, float x, float z, float reach) {
        float tired = v.bored.getOrDefault(how, 0f), gain = worth * rate * (1 - tired), had = mine(v), cap = v.caps.getOrDefault(PLAYER, 1e9f);
        int n = 0;
        for (Resident r : v.people) {
            if (r.indoors || r.asleep() || r.body.held || Math.hypot(r.body.x - x, r.body.z - z) > reach || sheltered(r.body)) continue;
            n++;
            if (marks.size() > 60 || gain * SHOWN < 0.5f) continue;
            Mark m = new Mark();
            m.x = r.body.x; m.y = r.body.y + 2.4f; m.z = r.body.z;
            m.age = -(float) Math.random() * 0.5f;
            m.text = "" + Math.round(gain * SHOWN);
            marks.add(m);
        }
        if (n == 0) return;
        v.bored.put(how, Math.min(0.9f, tired + (how.equals("creature") ? 0.05f : 0.18f)));
        float now = Math.max(had, Math.min(cap, had + gain * n));
        v.belief.put(PLAYER, now);
        if (now > needed(v)) take(v);
    }

    /** Nobody is impressed under a shield. */
    private boolean sheltered(Instance i) {
        if (scene.miracles != null) for (Miracles.Lasting l : scene.miracles.lasting) if (l.spell.base.endsWith("SHIELD") && l.age > 1 && Math.hypot(l.x - i.x, l.z - i.z) < l.r) return true;
        return false;
    }

    /** Things given to a village that isn't the player's yet: the more it wants them, the more it thinks of them. */
    void given(Village v, boolean food, float amount) {
        if (v.yours() || v.size() == 0) return;
        float want = v.needs[food ? Villages.FOOD : Villages.WOOD];
        v.pending += info.awe(food ? "Mobile Food Pile" : "Mobile Wood Pile") * amount / 500 * (0.4f + 2 * want);
        v.offered = food ? "food" : "wood";
    }

    /** The village believes in the player now. */
    private void take(Village v) {
        villages.convert(v, PLAYER);
        scene.ear.heard("takeover", v.centre, 1);
        word = String.format("TAKEN_OVER_TOWN_RANDOM_ADVISOR_%02d", 1 + (int) (Math.random() * 18));
        hush = clock + 14;
        wait = 0;
    }

    // ---- time

    void step(float dt) {
        clock += dt;
        for (Mark m : marks) { m.age += dt; m.y += dt * 1.6f; }
        marks.removeIf(m -> m.age > 2.6f);
        for (Village v : villages.all) {
            for (Map.Entry<String, Float> e : v.bored.entrySet()) e.setValue(Math.max(0, e.getValue() - dt / 420));
            if (v.pending > 0 && (v.gift -= dt) < 0 && v.store != null) { v.gift = 1.5f; float w = v.pending; v.pending = 0; impress(v, v.offered, w, v.store.x, v.store.z, 260); }
        }
        for (org.openisle.creature.Creature c : scene.creatures) { // merely being seen counts, and more the bigger it is
            Float t = seen.get(c);
            seen.put(c, t == null ? 6 : t - dt);
            if (t == null || t > 0 || c.body.hidden || c.guest) continue;
            seen.put(c, 9f);
            impress("creature", info.awe(c.species.known()) * Math.max(1, c.height() / 4), c.body.x, c.body.z, 55);
        }
        boolean moved = false;
        for (Patch p : patches) { place(p); moved |= Math.hypot(p.x - p.seenX, p.z - p.seenZ) > 0.4; }
        if ((wait -= dt) > 0 && !moved) return;
        if (wait <= 0) {
            wait = 1;
            sources = limits() ? survey() : new ArrayList<>();
        }
        StringBuilder b = new StringBuilder();
        for (Source s : sources) b.append(s.owner).append(Math.round(s.x)).append(',').append(Math.round(s.z)).append(',').append(Math.round(s.r / 2)).append(' ');
        for (Patch p : patches) { b.append(p.x).append(',').append(p.z).append(',').append(p.r).append(p.against).append(' '); p.seenX = p.x; p.seenZ = p.z; }
        if (b.toString().equals(last)) return;
        last = b.toString();
        draw();
    }
    private final Map<org.openisle.creature.Creature, Float> seen = new java.util.IdentityHashMap<>();

    // ---- the border

    private static final Map<String, Integer> COLOURS = new HashMap<>();
    static { COLOURS.put("PLAYER_TWO", 0x3A6BFF); COLOURS.put("PLAYER_THREE", 0x9A4DFF); COLOURS.put("PLAYER_FOUR", 0xFFD040); }
    public int colour(String owner) { return owner.equals(PLAYER) ? own : COLOURS.getOrDefault(owner, 0xD0D0D0); }

    private void draw() {
        borders.clear();
        for (Source s : sources) borders.computeIfAbsent(s.owner, k -> edge(k));
        if (limits()) for (Patch p : patches) if (!p.against && hold(sources, PLAYER, p.x, p.z) <= 0) {
            List<float[]> l = borders.computeIfAbsent(PLAYER, k -> new ArrayList<>());
            int n = Math.max(12, Math.round(p.r * 0.7f));
            for (int i = 0; i < n; i++) {
                double a = i * 2 * Math.PI / n, q = (i + 1) * 2 * Math.PI / n;
                l.add(new float[] {p.x + (float) Math.cos(a) * p.r, p.z + (float) Math.sin(a) * p.r, p.x + (float) Math.cos(q) * p.r, p.z + (float) Math.sin(q) * p.r});
            }
        }
        for (Instance i : walls.values()) villages.remove(i);
        walls.clear();
        for (Map.Entry<String, List<float[]>> e : borders.entrySet()) if (!e.getValue().isEmpty()) { Instance w = wall(e.getValue(), colour(e.getKey())); w.hidden = veiled; walls.put(e.getKey(), w); }
    }

    /** Follows the line where this god's power runs out, square by square. */
    private List<float[]> edge(String owner) {
        float x0 = 1e9f, z0 = 1e9f, x1 = -1e9f, z1 = -1e9f;
        for (Source s : sources) if (s.owner.equals(owner)) { x0 = Math.min(x0, s.x - s.r); z0 = Math.min(z0, s.z - s.r); x1 = Math.max(x1, s.x + s.r); z1 = Math.max(z1, s.z + s.r); }
        int w = (int) ((x1 - x0) / CELL) + 4, h = (int) ((z1 - z0) / CELL) + 4;
        x0 -= CELL; z0 -= CELL;
        float[] f = new float[w * h];
        for (int i = 0; i < w; i++) for (int j = 0; j < h; j++) f[i * h + j] = hold(sources, owner, x0 + i * CELL, z0 + j * CELL);
        List<float[]> l = new ArrayList<>();
        int[][] ring = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int i = 0; i + 1 < w; i++) for (int j = 0; j + 1 < h; j++) {
            float[] cut = new float[8];
            int n = 0;
            for (int k = 0; k < 4; k++) {
                int[] a = ring[k], b = ring[(k + 1) % 4];
                float p = f[(i + a[0]) * h + j + a[1]], q = f[(i + b[0]) * h + j + b[1]];
                if (p > 0 == q > 0) continue;
                float t = p / (p - q);
                cut[n++] = x0 + (i + a[0] + (b[0] - a[0]) * t) * CELL;
                cut[n++] = z0 + (j + a[1] + (b[1] - a[1]) * t) * CELL;
            }
            if (n >= 4) l.add(new float[] {cut[0], cut[1], cut[2], cut[3]});
            if (n == 8) l.add(new float[] {cut[4], cut[5], cut[6], cut[7]});
        }
        return l;
    }

    /** A curtain of light along the border, bright at the ground and gone at the top. */
    private Instance wall(List<float[]> lines, int colour) {
        float ox = lines.get(0)[0], oz = lines.get(0)[1];
        int n = lines.size();
        Part p = new Part();
        p.detail = Part.NEAR | Part.MIDDLE | Part.FAR;
        p.colour = colour;
        p.light = true;
        p.pos = new float[n * 18];
        p.normal = new float[n * 18];
        p.uv = new float[n * 12];
        p.shade = new float[n * 6];
        p.index = new int[n * 12];
        Model m = new Model();
        for (int i = 0; i < n; i++) {
            float[] s = lines.get(i);
            for (int e = 0; e < 2; e++) {
                float x = s[e * 2], z = s[e * 2 + 1], y = Math.max(Terrain.SEA, scene.terrain.heightAt(x, z));
                for (int k = 0; k < 3; k++) {
                    int o = i * 6 + e * 3 + k;
                    p.pos[o * 3] = x - ox;
                    p.pos[o * 3 + 1] = y + (k == 0 ? -0.6f : k == 1 ? TALL * 0.22f : TALL);
                    p.pos[o * 3 + 2] = z - oz;
                    p.normal[o * 3 + 1] = 1;
                    p.shade[o] = k == 0 ? 1.2f : k == 1 ? 0.55f : 0;
                }
                m.radius = Math.max(m.radius, (float) Math.hypot(x - ox, z - oz) + 300);
            }
            int[] q = {0, 3, 1, 1, 3, 4, 1, 4, 2, 2, 4, 5};
            for (int k = 0; k < 12; k++) p.index[i * 12 + k] = i * 6 + q[k];
        }
        m.height = TALL;
        m.parts.add(p);
        Instance w = villages.add(m, new Placement(Kind.OBJECT, "CREATE_TOOL", "Influence", ox, oz), 0);
        w.y = 0;
        w.light = 1;
        w.fixed = true;
        return w;
    }

    // ---- saved games

    String record(Village v) {
        StringBuilder s = new StringBuilder("belief\t" + v.id + "\t" + v.owner);
        for (Map.Entry<String, Float> e : v.belief.entrySet()) s.append('\t').append(e.getKey()).append('\t').append(e.getValue());
        return s.toString();
    }

    void recall(Village v, String[] f) {
        if (!f[2].equals(v.owner)) villages.convert(v, f[2]);
        for (int i = 3; i + 1 < f.length; i += 2) v.belief.put(f[i], Float.parseFloat(f[i + 1]));
        wait = 0;
    }
}
