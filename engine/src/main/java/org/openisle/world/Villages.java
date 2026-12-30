package org.openisle.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import org.openisle.format.MapScript;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ObjectInfo;
import org.openisle.world.Scene.Instance;

/**
 * The villages: what is in their stores, their fields and houses, and what they are short of. The people themselves are
 * in Resident. What the stores start with, what things are worth, who sleeps where and every body come from the game's
 * files; how fast anything happens is ours.
 */
public final class Villages {
    // Bodies, by their numbers in AllMeshes.h.
    private static final int GRAIN = 310, STACK = 315, HEAP = 336, PILE = 613, LOGS = 320, HANDFUL = 408, STICKS = 414, WHEAT = 673;
    /** Flags at the village centre: homes, children, food, play and wood. */
    private static final int[] FLAGS = {252, 253, 255, 256, 260};
    public static final int HOMES = 0, CHILDREN = 1, FOOD = 2, PLAY = 3, WOOD = 4;
    /** What the store's own heap of grain and each stack of wood hold, and the most a hand can. From info.dat. */
    private static final float HANDFUL_FULL = 1600; // how much there is in a handful of its model's own size
    private static final float HEAPED = 15000, STACKED = 5000, MOST = 20000;
    /** How much the hand takes, per tenth of a second: to begin with, how it grows, and at most. Numbers from info.dat, meaning ours. */
    private static final float GRASP = 25, GROWS = 8, FULL = 70;
    static final float RIPE = 1400, RIPENS = 1200; // food in a full field; seconds to grow if nobody helps
    /** Where the stacks of wood stand in a store. */
    private static final float[][] STANDS = {{-9.2f, -1.5f, 0}, {-5.4f, -1.5f, 0}, {-9f, 4.4f, 0}, {-5.4f, 4.4f, 0}, {-7.2f, 1.4f, 1.57f}}; // the last on top of the others

    /** A field, or a place to fish. */
    static final class Plot {
        float x, y, z, grown;
        boolean fish;
        Instance crop;
        Resident worker;
        float[] bank;                              // for fishing: where to stand and where to look
    }

    static final class House {
        final Instance body;
        final int men, children;                   // beds
        final List<Resident> people = new ArrayList<>();
        float food;
        House(Instance body, int[] beds) { this.body = body; men = beds[0]; children = beds[1]; }
        int grown() { int n = 0; for (Resident r : people) if (!r.child()) n++; return n; }
        boolean room(boolean child) { return child ? people.size() - grown() < children : grown() < men; }
    }

    /** A house going up. */
    static final class Site {
        Instance body;
        Model whole;
        String key;
        float cost, wood, built;                   // built: 0 to 1
        float x, z, round;                         // where the builders stand: this far from here
        Shrine shrine;                             // if it is a worship site
    }

    public final class Village {
        public final int id;
        public String owner;
        public final String tribe;
        /** How much they believe in each god, how much they ever will, and what they are tired of seeing. */
        public final Map<String, Float> belief = new java.util.TreeMap<>(), caps = new java.util.TreeMap<>(), bored = new java.util.TreeMap<>();
        float pending, gift;                       // what a present is worth, until they have taken it in
        String offered = "food";
        public final float x, z;
        public float food, wood;
        public Instance store, centre;
        Instance grain;
        final Instance[] stacks = new Instance[STANDS.length], flags = new Instance[FLAGS.length];
        final List<Plot> plots = new ArrayList<>();
        final List<House> houses = new ArrayList<>();
        final List<Resident> people = new ArrayList<>();
        Site site;
        /** How badly each thing is wanted, 0 to 1, in the order of the flags. */
        public final float[] needs = new float[FLAGS.length];
        private float think, nursery = 30, swap, seenFood, seenWood; // as the store looks, which follows what is in it
        /** The totem at the centre: how far up it is, 0 to 1. That share of the grown people goes to worship. */
        public float level;
        /** How used they are to having everything done for them, 0 to 1: the lazy hide instead of worshipping. */
        public float lazy;
        Instance totem;
        int statue;                                // which body it has, or 0 for a plain one
        Shrine shrine;

        Village(int id, String owner, String tribe, float[] at) { this.id = id; this.owner = owner; this.tribe = tribe; x = at[0]; z = at[1]; }

        public int size() { return people.size(); }
        public int homes() { return houses.size(); }
        public boolean building() { return site != null; }
        public Shrine shrine() { return shrine; }
        public boolean yours() { return owner.equals("PLAYER_ONE"); }
        public int grown() { int n = 0; for (Resident r : people) if (!r.child()) n++; return n; }
        public int worshippers() { int n = 0; for (Resident r : people) if (r.worship) n++; return n; }

        /** Sends as many to worship as the totem says, and lets the tired change places with the rested. */
        private void call() {
            int want = shrine == null || !shrine.done ? 0 : Math.round(level * grown()), have = worshippers();
            for (; have < want; have++) { Resident r = pick(false); if (r == null) break; r.worship(true); }
            for (; have > want; have--) { Resident r = pick(true); if (r == null) break; r.worship(false); }
            if (want == 0 || (swap -= 2) > 0) return;
            Resident worn = pick(true), fresh = pick(false);
            if (worn != null && fresh != null && worn.worn() > 0.5f && fresh.worn() < 0.35f) { swap = 14; worn.worship(false); fresh.worship(true); }
        }

        /** Of those who worship, the one who most needs a rest; or of the others, the one most fit to go. */
        private Resident pick(boolean worshipping) {
            Resident best = null;
            float most = -1e9f;
            for (Resident r : people) {
                if (r.worship != worshipping || r.child() || r.body.held || !worshipping && r.body.scripted) continue;
                float s = worshipping ? r.worn() : -r.worn() - (r.asleep() ? 0.5f : 0) - 0.3f * Math.min(1, (float) Math.hypot(r.body.x - shrine.x, r.body.z - shrine.z) / 600);
                if (s > most) { most = s; best = r; }
            }
            return best;
        }

        /** A tap on the totem: everyone at worship goes home, and others take their places. */
        public void change() {
            List<Resident> gone = new ArrayList<>();
            for (Resident r : people) if (r.worship) gone.add(r);
            for (int i = 0; i < gone.size(); i++) { Resident r = pick(false); if (r == null) break; r.worship(true); gone.get(i).worship(false); }
        }

        private void step(float dt) {
            for (Plot p : plots) {
                if (p.crop == null) continue;
                if (p.grown > 0.01f && p.grown < 1) p.grown = Math.min(1, p.grown + dt / RIPENS);
                p.crop.hidden = p.grown < 0.03f;
                p.crop.y = p.y - 1.25f * (1 - p.grown); // it comes up out of the earth
            }
            seenFood += (food - seenFood) * Math.min(1, 5 * dt);
            seenWood += (wood - seenWood) * Math.min(1, 5 * dt);
            if (grain != null) { grain.hidden = food < 1; stretch(grain, 0.06f + 0.94f * Math.min(1, seenFood / HEAPED)); }
            for (int i = 0; i < stacks.length; i++) if (stacks[i] != null) {
                float here = Math.min(STACKED, seenWood - i * STACKED);
                stacks[i].hidden = here < 1;
                stretch(stacks[i], Math.max(0.08f, here / STACKED));
            }
            for (int i = 0; i < flags.length; i++) if (flags[i] != null) {
                Instance f = flags[i];
                f.y += (centre.y + 3.2f + 7 * needs[i] - f.y) * Math.min(1, dt);
                f.light = centre.light;
            }
            if (totem != null && statue > 0) { totem.y = centre.y + (-4.4f + 8.4f * level) * centre.scale; totem.light = centre.light; }
            else if (totem != null) { float low = LOW - totem.model.height; totem.y = centre.y + (low + (HIGH - low) * level) * centre.scale; totem.light = centre.light; }
            if ((think -= dt) > 0) return;
            think = 2;
            crown(this);
            call();
            lazy = Math.max(0, lazy - 2 / 1500f);
            if (shrine == null) found(this);
            if (shrine != null && !shrine.done && site == null && store != null && people.size() > 0) site = shrine.site(this);
            int n = Math.max(1, people.size()), beds = 0, cots = 0, kids = 0, homeless = 0;
            float tired = 0;
            for (House h : houses) { beds += h.men; cots += h.children; }
            for (Resident r : people) { if (r.child()) kids++; if (r.house == null) homeless++; tired += r.bored; }
            float enough = n * 400;
            needs[FOOD] = clamp(1 - food / enough);
            needs[HOMES] = clamp((homeless + Math.max(0, n - kids - beds)) / (float) n * 3);
            needs[WOOD] = clamp(1 - wood / (n * 150 + 3000));
            needs[CHILDREN] = clamp((cots - kids) / (float) Math.max(1, cots)) * (food > enough * 0.3f ? 1 : 0.2f);
            needs[PLAY] = clamp(tired / n);
            if (needs[HOMES] > 0.15f && site == null && people.size() > kids && store != null) plan();
            if ((nursery -= 2) < 0) {
                nursery = 120 + (float) Math.random() * 160;
                if (needs[CHILDREN] > 0.2f && food > n * 60) birth();
            }
            for (Resident r : people) if (r.house == null) for (House h : houses) if (h.room(r.child())) { r.house = h; h.people.add(r); break; }
        }

        private void birth() {
            List<House> l = new ArrayList<>();
            for (House h : houses) {
                boolean man = false, woman = false;
                for (Resident r : h.people) if (!r.child()) { if (r.woman) woman = true; else man = true; }
                if (man && woman && h.room(true)) l.add(h);
            }
            if (l.isEmpty()) return;
            House h = l.get((int) (Math.random() * l.size()));
            float[] d = door(h.body, 0.8f);
            Resident r = arrive(this, tribe + (Math.random() < 0.5 ? "_HOUSEWIFE" : "_FORESTER"), d[0], d[1], 0);
            if (r == null) return;
            r.house = h;
            h.people.add(r);
            scene.tally.add(Tally.BIRTHS, 1);
        }

        /** Marks out a house on open, level ground near the others. */
        private void plan() {
            float[] at = mark(this, "[A-F]", store.x, store.z);
            if (at != null) { site = begin(tribe + "_ABODE_" + (char) at[3], at[0], at[1], at[2], 0); if (site != null) return; }
            String key = tribe + "_ABODE_" + "AABC".charAt((int) (Math.random() * 4));
            Model m = models.apply(info.model(new Placement(Kind.BUILDING, "CREATE_ABODE", key, 0, 0)));
            if (m == null) return;
            for (int tries = 0; tries < 60; tries++) {
                double a = Math.random() * 2 * Math.PI, r = 25 + Math.random() * 80;
                float px = store.x + (float) (Math.cos(a) * r), pz = store.z + (float) (Math.sin(a) * r), lo = 1e9f, hi = -1e9f;
                for (int k = 0; k < 9; k++) { float h = scene.terrain.heightAt(px + (k % 3 - 1) * 5, pz + (k / 3 - 1) * 5); lo = Math.min(lo, h); hi = Math.max(hi, h); }
                if (lo < Terrain.SEA + 1 || hi - lo > 1.6f) continue;
                boolean free = true;
                for (Instance i : scene.instances) if (!i.hidden && free) {
                    double d = Math.hypot(i.x - px, i.z - pz);
                    Kind c = i.placement.kind;
                    free = c == Kind.BUILDING ? d > 9 + Math.min(18, i.model.radius * i.scale) : c == Kind.VILLAGER || c == Kind.ANIMAL || d > 7;
                }
                for (Plot p : plots) free &= Math.hypot(p.x - px, p.z - pz) > 14;
                if (!free) continue;
                site = begin(key, px, pz, (float) (Math.random() * 6.28), 0);
                return;
            }
        }

        Site begin(String key, float px, float pz, float yaw, float built) {
            Placement q = new Placement(Kind.BUILDING, "CREATE_ABODE", key, px, pz);
            q.town = id;
            q.yaw = yaw;
            Site s = new Site();
            s.key = key;
            s.whole = models.apply(info.model(q));
            if (s.whole == null) return null;
            s.cost = Math.max(500, info.cost(key));
            s.built = built;
            s.wood = built * s.cost;
            s.body = add(s.whole.upTo(built), q, 0);
            s.body.model.radius = s.whole.radius;
            s.x = px;
            s.z = pz;
            s.round = 4.5f + s.whole.radius * 0.35f;
            paths().block(s.body);
            return s;
        }

        void raise(float by) {
            if (site == null) return;
            float was = site.built;
            site.built = Math.min(1, Math.min(site.wood / site.cost + 0.001f, site.built + by));
            if ((int) (was * 40) != (int) (site.built * 40)) site.body.model = site.whole.upTo(site.built);
            if (site.built < 1) return;
            site.body.model = site.whole;
            if (yours()) { scene.tally.add(Tally.BUILT, 1); scene.tally.add(site.shrine != null ? Tally.CIVIC_BUILT : Tally.HOMES_BUILT, 1); }
            if (site.shrine != null) { site.shrine.finish(); site = null; return; }
            houses.add(new House(site.body, info.beds(site.key)));
            finished.add(site.body);
            if (life != null) life.add(site.body);
            site = null;
        }
    }

    private final Scene scene;
    /** Seconds to a year of anyone's life. */
    public static final float YEAR = Resident.YEAR;

    final ObjectInfo info;
    final IntFunction<Model> models;
    Life life;
    public final List<Village> all = new ArrayList<>();
    /** Houses that weren't on the map. */
    final List<Instance> finished = new ArrayList<>();
    /** Food and wood lying about, by how much there is: positive for food, negative for wood. */
    private final Map<Instance, Float> heaps = new java.util.IdentityHashMap<>();
    /** Wood left in trees that have been cut at. */
    private final Map<Instance, Float> timber = new java.util.IdentityHashMap<>();
    private final Map<Instance, float[]> stumps = new java.util.IdentityHashMap<>(); // seconds till it grows back, and its full size
    private Paths paths;

    /** Each step of the world's clock: how long an hour lasts. The game's opening goes from 7:18 to noon in 460 seconds. */
    public static final float HOUR = 460 / 4.7f;

    public Villages(Scene scene, MapScript script, ObjectInfo info, IntFunction<Model> models) {
        this.scene = scene;
        this.info = info;
        this.models = models;
        life = scene.life;
        for (Map.Entry<Integer, String[]> e : script.towns.entrySet()) {
            float[] at = script.centres.get(e.getKey());
            if (at != null) all.add(new Village(e.getKey(), e.getValue()[0], e.getValue()[1], at));
        }
        for (Instance i : new ArrayList<>(scene.instances)) {
            Village v = i.placement.kind == Kind.BUILDING && i.placement.town >= 0 ? village(i.placement.town) : null;
            if (v == null) continue;
            String k = i.placement.key;
            if (k.endsWith("STORAGE_PIT")) {
                v.store = i;
                v.food = i.placement.food;
                v.wood = i.placement.wood;
            } else if (k.endsWith("TOWN_CENTRE")) v.centre = i;
            else if (k.matches(".*_ABODE_[A-F]")) v.houses.add(new House(i, info.beds(k)));
        }
        for (float[] p : script.plots) {
            Village v = village((int) p[0]);
            if (v == null) continue;
            Plot q = new Plot();
            q.x = p[1];
            q.z = p[2];
            q.fish = p[3] < 0;
            q.grown = q.fish ? 1 : 0.25f + (Math.abs(p[1] * 7 + p[2] * 13) % 75) / 100;
            if (!q.fish) {
                Placement c = new Placement(Kind.OBJECT, "CREATE_FIELD", "", p[1], p[2]);
                c.yaw = p[4];
                q.crop = add(models.apply(WHEAT), c, 0);
                if (q.crop != null) { q.y = q.crop.y; q.crop.model = scene.drape(q.crop); }
            }
            v.plots.add(q);
        }
        for (Village v : all) if (v.yours() && v.centre == null && v.houses.isEmpty() && script.spells.containsKey(v.id)) settle(v);
        for (Village v : all) furnish(v);
    }

    // ---- worship

    public final List<Shrine> shrines = new ArrayList<>();
    /** The wall of a worship site, to suit the temple of this owner; or null. */
    public java.util.function.Function<String, Model> walls = o -> null;
    private float age;                             // seconds since the map was opened
    private static final float LOW = 6.3f, HIGH = 4.4f; // the totem slides from only its head showing this high, to its foot this high

    Model wall(String owner) { return walls.apply(owner); }
    /** The player's temple looks different now: so should the walls beside it. */
    public void rewall() { for (Shrine s : shrines) if (s.owner.equals("PLAYER_ONE") && s.done && s.wall != null) { Model m = wall(s.owner); if (m != null) s.wall.model = m; } }

    private Instance temple(String owner) {
        if (owner.equals("PLAYER_ONE") && scene.temple != null) return scene.temple.hidden ? null : scene.temple;
        for (Instance i : scene.instances) if (i.placement.command.equals("CREATE_CITADEL") && owner.equals(i.placement.owner) && i != scene.temple) return i;
        return null;
    }

    /** Finds, or marks out, where a village is to worship. Each tribe has a place of its own by its god's temple. */
    private void found(Village v) {
        if (v.owner.equals("NEUTRAL") || v.centre == null || still) return;
        for (Shrine s : shrines) if (s.owner.equals(v.owner) && s.tribe.equals(v.tribe)) { v.shrine = s; s.from.add(v); if (!v.yours()) v.level = 0.3f; return; }
        Instance t = temple(v.owner), given = null;
        if (t == null) return;
        for (Instance i : scene.instances) if (i.placement.command.equals("CREATE_WORSHIP_SITE") && i.placement.key.equals(v.tribe) && Math.hypot(i.x - t.x, i.z - t.z) < 60) given = i;
        int best = -1;
        float least = 1e9f;
        for (int k = 0; k < Shrine.PLACES && given == null; k++) {
            boolean taken = false;
            for (Shrine s : shrines) taken |= s.temple == t && s.place == k;
            if (taken) continue;
            float[] m = Shrine.middle(t, k);
            float lo = 1e9f, hi = -1e9f;
            for (int i = 0; i < 17; i++) { float r = i == 16 ? 0 : i % 2 == 0 ? 10 : 6, h = scene.terrain.heightAt(m[0] + (float) Math.cos(i * Math.PI / 8) * r, m[1] + (float) Math.sin(i * Math.PI / 8) * r); lo = Math.min(lo, h); hi = Math.max(hi, h); }
            float bad = (hi - lo) * 2 + Math.abs(scene.terrain.heightAt(m[0], m[1]) - t.y) + (float) Math.hypot(m[0] - v.x, m[1] - v.z) * 0.02f + (lo < Terrain.SEA + 0.5f ? 500 : 0);
            for (Instance i : scene.instances) if (i.placement.kind == Kind.BUILDING && i != t && !i.hidden && Math.hypot(i.x - m[0], i.z - m[1]) < 11) bad += 40;
            if (bad < least) { least = bad; best = k; }
        }
        if (given == null && best < 0) return;
        shrine(v, t, best, given, given != null || age < 5 || v.store == null);
        if (!v.yours()) v.level = 0.3f;            // other gods' villages; ours to guess
    }

    private void shrine(Village v, Instance t, int place, Instance given, boolean ready) {
        v.shrine = new Shrine(this, scene, v.owner, v.tribe, t, place, given);
        v.shrine.from.add(v);
        shrines.add(v.shrine);
        if (ready) v.shrine.finish();
    }

    /** What the spirits have noticed about the player's worshippers, by the name of what they say; or null. Tell once(...) when it is said. */
    public String news() {
        for (Shrine s : shrines) if (s.done && s.owner.equals("PLAYER_ONE") && s.people() > 0) {
            if (s.died > 0) return "WORSHIP_DEATHS_0" + (s.told % 2 == 0 ? 2 : 1);
            if (s.hunger > 0.85f && s.food < 20) return "RANDOM_ADVISOR_73";
            if (s.weary > 0.75f) return "NEW_INTERFACE_20";
        }
        return null;
    }
    public void told() { for (Shrine s : shrines) { if (s.died > 0) s.told++; s.died = 0; } }

    /** The village whose totem this is, or null. */
    public Village totem(Instance i) { for (Village v : all) if (i != null && v.totem == i) return v; return null; }
    /** Whether the player may slide this. */
    public static boolean slides(Instance i) { return i.placement.command.equals("CREATE_TOTEM") && i.placement.type == 1; }
    /** The worship site at this spot, or null. */
    public Shrine shrine(float x, float z) { for (Shrine s : shrines) if (s.done && s.here(x, z)) return s; return null; }

    /** The totem comes in the same model as the village centre, beside it: this takes it out and stands it in the middle. */
    private void totem(Village v) {
        Model rest = new Model(), pole = new Model();
        Model m = v.centre.model;
        rest.radius = m.radius; rest.base = m.base; rest.points = m.points; rest.height = 5.5f;
        for (org.openisle.format.ModelArchive.Part p : m.parts) {
            float[] lo = {1e9f, 1e9f, 1e9f}, hi = {-1e9f, -1e9f, -1e9f};
            for (int i = 0; i < p.pos.length; i++) { lo[i % 3] = Math.min(lo[i % 3], p.pos[i]); hi[i % 3] = Math.max(hi[i % 3], p.pos[i]); }
            if (hi[2] > -7 || hi[0] - lo[0] > 5) { rest.parts.add(p); continue; }
            float cx = (lo[0] + hi[0]) / 2, cz = (lo[2] + hi[2]) / 2;
            float[] to = p.pos.clone();
            for (int i = 0; i < to.length; i++) to[i] -= i % 3 == 0 ? cx : i % 3 == 2 ? cz : 0;
            pole.parts.add(p.moved(to));
            pole.height = Math.max(pole.height, hi[1]);
        }
        if (pole.parts.isEmpty()) return;
        pole.radius = pole.height;
        v.centre.model = rest;
        Placement q = new Placement(Kind.OBJECT, "CREATE_TOTEM", v.tribe, v.centre.x, v.centre.z);
        q.yaw = v.centre.yaw;
        q.scale = v.centre.scale;
        q.type = v.yours() ? 1 : 0;
        q.town = v.id;
        v.totem = add(pole, q, 0);
        if (v.totem != null) { v.totem.fixed = true; }
    }

    /** The body of the statue of each god's creature, by the god; 0 when there is none, or it isn't known. */
    public java.util.function.ToIntFunction<String> statues = o -> 0;
    private static final List<String> TRIBES = java.util.Arrays.asList("AFRICAN", "AZTEC", "CELTIC", "EGYPTIAN", "GREEK", "JAPANESE", "NORSE", "TIBETAN");

    /** A village that has a god has a statue of the god's creature for a totem. */
    private void crown(Village v) {
        int want = v.owner.equals("NEUTRAL") || v.centre == null ? 0 : statues.applyAsInt(v.owner);
        if (want == v.statue) return;
        Model a = models.apply(273 + Math.max(0, TRIBES.indexOf(v.tribe))), b = models.apply(want); // plinths, in the order of AllMeshes.h
        if (v.totem == null || a == null || b == null) return;
        v.statue = want;
        Model m = new Model();
        m.parts.addAll(a.parts);
        m.parts.addAll(b.parts);
        m.height = b.height;
        m.radius = Math.max(a.radius, b.radius);
        m.base = b.base; m.points = b.points;
        boolean was = v.totem.hidden;
        Placement q = new Placement(Kind.OBJECT, "CREATE_TOTEM", v.tribe, v.centre.x, v.centre.z);
        q.yaw = v.centre.yaw;
        q.scale = v.centre.scale;
        q.type = v.yours() ? 1 : 0;
        q.town = v.id;
        remove(v.totem);
        v.totem = add(m, q, 0);
        v.totem.fixed = true;
        v.totem.hidden = was;
    }

    /** A village turns to another god: its people leave the old worship site, and will build a place for the new one. */
    /** It is the player's from now on. */
    public void claim(Village v) { if (!v.yours()) convert(v, "PLAYER_ONE"); }

    void convert(Village v, String owner) {
        for (Resident r : v.people) r.worship(false);
        if (v.shrine != null) { v.shrine.from.remove(v); v.shrine.dancers.removeIf(r -> r.village == v); }
        if (v.site != null && v.site.shrine != null) { v.site.shrine.from.remove(v); shrines.remove(v.site.shrine); remove(v.site.body); v.site = null; }
        v.shrine = null;
        v.level = 0;
        v.lazy = 0;
        if (owner.equals("PLAYER_ONE") && !v.yours()) scene.tally.add(Tally.CONVERTED, v.size());
        v.owner = owner;
        if (v.totem != null) v.totem.placement.type = v.yours() ? 1 : 0;
        v.think = 0;
    }

    /** The buildings of a village that are in use: its store and so on, and every house somebody lives in. */
    List<Instance> lived(Village v) {
        List<Instance> l = new ArrayList<>();
        for (Instance i : scene.instances) if (i.placement.kind == Kind.BUILDING && i.placement.town == v.id && !i.hidden && i.placement.key.contains("_ABODE_") && !i.placement.key.matches(".*(TOWN_CENTRE|_ABODE_[A-F])")) l.add(i);
        for (House h : v.houses) if (!h.people.isEmpty()) l.add(h.body);
        return l;
    }

    /** Whose power reaches where, and who is believed in; or null on maps without a temple. */
    public Influence influence;

    Scene scene() { return scene; }
    /** What is burning, or null. */
    Fires fires() { return scene.miracles == null ? null : scene.miracles.fires; }

    private Village village(int id) { for (Village v : all) if (v.id == id) return v; return null; }

    /** Puts the heaps in the store, and the flags at the centre. */
    private void furnish(Village v) {
        if (v.store != null) {
            v.grain = inside(v.store, GRAIN, "FOOD", 0, 0, 0);
            for (int i = 0; i < STANDS.length; i++) v.stacks[i] = inside(v.store, STACK + i, "WOOD", STANDS[i][0], STANDS[i][1], STANDS[i][2]);
            if (v.stacks[4] != null) v.stacks[4].y += 3.1f * v.store.scale;
        }
        if (v.centre != null) totem(v);
        if (v.centre != null) for (int i = 0; i < FLAGS.length; i++) {
            double a = i * 2 * Math.PI / FLAGS.length + 0.3;
            v.flags[i] = inside(v.centre, FLAGS[i], "FLAG", (float) Math.sin(a) * 4.6f, (float) -Math.cos(a) * 4.6f, (float) a);
        }
    }

    Instance inside(Instance building, int model, String key, float x, float z, float turn) {
        float[] m = building.m;
        Placement p = new Placement(Kind.OBJECT, "CREATE_STORED", key, building.x + (x * m[0] + z * m[6]) * building.scale, building.z + (x * m[2] + z * m[8]) * building.scale);
        p.yaw = building.yaw + turn;
        p.scale = building.scale;
        p.type = model;
        p.town = building.placement.town;
        Instance i = add(models.apply(model), p, 0);
        if (i != null) { i.y = building.y; i.fixed = true; }
        return i;
    }

    /** A dove or a bat, to fly about a temple. */
    Instance bird(int type, Instance about) {
        Placement p = new Placement(Kind.ANIMAL, "CREATE_NEW_ANIMAL", "", about.x, about.z);
        p.type = type;
        p.lift = about.model.height * about.scale + 10; // about its top
        Instance b = add(models.apply(info.model(p)), p, 0);
        if (b == null || scene.life == null) return null;
        scene.life.hatch(b);
        if (!scene.life.has(b)) { remove(b); return null; }
        b.scripted = false;
        b.fixed = true;
        return b;
    }

    Instance add(Model m, Placement p, float up) {
        if (m == null) return null;
        Instance i = new Instance(m, p, scene.terrain.heightAt(p.x, p.z) + up, scene.terrain.lightAt(p.x, p.z));
        i.scripted = true;                         // we see to it, and to saving it
        scene.instances.add(i);
        return i;
    }

    static void stretch(Instance i, float tall) {
        if (Math.abs(i.tall - tall) < 0.004f) return;
        i.tall = tall;
        i.place();
    }

    static float clamp(float v) { return Math.max(0, Math.min(1, v)); }

    Paths paths() { if (paths == null) paths = new Paths(scene); return paths; }

    /** Just outside a building's door, this far. */
    static float[] door(Instance b, float out) {
        float[] p = b.model.points.length > 0 ? b.model.points[0] : new float[] {0, 0, -b.model.radius * 0.7f};
        float l = Math.max(0.1f, (float) Math.hypot(p[0], p[2])), k = 1 + out / b.scale / l, x = p[0] * k, z = p[2] * k;
        return new float[] {b.x + (x * b.m[0] + z * b.m[6]) * b.scale, b.z + (x * b.m[2] + z * b.m[8]) * b.scale};
    }

    // ---- people

    /** Someone who belongs to a village, or null if there is none near. */
    Life.Actor resident(Life life, Instance i) {
        if (i.placement.key.startsWith("SPECIAL")) return null;
        this.life = life;
        Village v = null;
        double near = 300;
        for (Village w : all) if (w.houses.size() + (w.store == null ? 0 : 1) > 0) { double d = Math.hypot(w.x - i.x, w.z - i.z); if (d < near) { near = d; v = w; } }
        if (v == null) return null;
        Resident r = new Resident(life, this, v, i, i.placement.age);
        if (!r.able()) return null;
        v.people.add(r);
        float[] h = i.placement.home;
        for (House q : v.houses) if (h != null && Math.hypot(q.body.x - h[0], q.body.z - h[1]) < 3) r.house = q;
        if (r.house == null) for (House q : v.houses) if (q.room(r.child())) { r.house = q; break; }
        if (r.house != null) r.house.people.add(r);
        return r;
    }

    private Resident arrive(Village v, String key, float x, float z, float age) {
        Placement p = new Placement(Kind.VILLAGER, "CREATE_VILLAGER_POS", key, x, z);
        p.age = age;
        Model m = models.apply(info.model(p));
        if (m == null || life == null) return null;
        Instance i = new Instance(m, p, scene.terrain.heightAt(x, z), scene.terrain.lightAt(x, z));
        scene.instances.add(i);
        life.adopt(i);
        for (Resident r : v.people) if (r.body == i) { if (r.house != null) { r.house.people.remove(r); r.house = null; } return r; }
        return null;
    }

    Instance tool(int model, Instance who) {
        Placement p = new Placement(Kind.OBJECT, "CREATE_TOOL", "", who.x, who.z);
        return add(models.apply(model), p, 0);
    }
    /** A script has taken it away: it is no longer a heap of anything. */
    public void forget(Instance i) { heaps.remove(i); sizes.remove(i); }
    /** Somebody or something that has left the land. */
    public void lost(Instance i) {
        forget(i);
        for (Village v : all) for (Resident r : new ArrayList<>(v.people)) if (r.body == i) gone(r, -1);
    }
    void remove(Instance i) { i.hidden = true; scene.instances.remove(i); }

    /** They have died. */
    void gone(Resident r, int cause) {
        if (cause >= 0) scene.morals.died(r, cause);
        if (r.village.yours()) scene.tally.add(Tally.DEATHS, 1);
        r.village.people.remove(r);
        if (r.village.shrine != null) r.village.shrine.dancers.remove(r);
        if (r.house != null) r.house.people.remove(r);
    }

    /** Whether someone who can't be seen is only indoors. */
    public boolean indoors(Instance i) { for (Village v : all) for (Resident r : v.people) if (r.body == i) return r.indoors; return false; }
    /** How old they are. */
    /** How full someone is, 0 to 1. */
    public float fed(Instance i) { for (Village v : all) for (Resident r : v.people) if (r.body == i) return 1 - clamp(r.hunger); return 1; }

    public float age(Instance i) { for (Village v : all) for (Resident r : v.people) if (r.body == i) return r.age; return i.placement.age; }

    public void age(Instance i, float age) { for (Village v : all) for (Resident r : v.people) if (r.body == i) r.aged(age); }

    /** Someone has been killed: their village knows. */
    public void killed(Instance i) { killed(i, Morality.SPELL); }
    /** What is about to be the end of someone, unless they get over it. */
    void blame(Instance i, int cause) { for (Village v : all) for (Resident r : v.people) if (r.body == i) { r.cause = cause; if (i.health <= 0) scene.morals.killed(r); } }
    public void killed(Instance i, int cause) {
        if (i.placement.kind == Kind.VILLAGER) scene.tally.add(Tally.KILLED, 1);
        i.health = 0;
        for (Village v : all) for (Resident r : new ArrayList<>(v.people)) if (r.body == i) { if (r.worship && v.shrine != null) v.shrine.died++; scene.morals.killed(r); r.dropped(); gone(r, cause); }
    }

    /** A building suffers: it sinks and leans, down to a ruin. */
    public void hurt(Instance i, float by) { hurt(i, by, Morality.CRUSH); }
    void hurt(Instance i, float by, int how) {
        float d = Math.min(i.health, by);
        if (d <= 0) return;
        scene.morals.effect(how, i, d);
        i.health -= d;
        i.lean(d * 0.12f);
        i.y -= d * i.model.height * i.scale * 0.22f;
    }

    /** Whoever is within reach of a miracle that heals. Returns how many. */
    int heal(float x, float z, float reach) {
        int n = 0;
        for (Village v : all) for (Resident r : v.people) if (!r.indoors && Math.hypot(r.body.x - x, r.body.z - z) < reach) {
            scene.morals.effect(Morality.HEAL, r.body, 1 - r.body.health);
            r.body.health = 1; r.hunger *= 0.4f; r.weary *= 0.4f; r.age = Math.max(ObjectInfo.GROWN + 1 > r.age ? r.age : ObjectInfo.GROWN + 1, r.age - 1); n++;
        }
        return n;
    }

    /** Rain, or a miracle's water: crops and trees grow by this many seconds' worth. */
    void water(float x, float z, float reach, float seconds) {
        for (Village v : all) for (Plot p : v.plots) if (!p.fish && p.crop != null && Math.hypot(p.x - x, p.z - z) < reach + 6) p.grown = Math.min(1, Math.max(0.02f, p.grown) + seconds / RIPENS);
        for (Instance i : scene.instances) if (i.placement.command.equals("CREATE_NEW_TREE") && !i.hidden && !i.held && Math.abs(i.x - x) < reach && Math.abs(i.z - z) < reach && i.scale < i.placement.scale * 1.5f && info.wood(i.placement) > 0 && !stumps.containsKey(i)) { i.scale += seconds * 0.0006f * i.placement.scale; i.place(); }
    }

    /** Nothing more to be cut from this tree. */
    void burnt(Instance tree) { timber.put(tree, 0f); }

    /**
     * Some maps only mark where the player's village is to be, as its people come later, through a vortex. That story
     * isn't here yet, so the centre and the store stand there from the start.
     */
    private void settle(Village v) {
        float[] c = mark(v, "TOWN_CENTRE", v.x, v.z), s = mark(v, "STORAGE_PIT", v.x, v.z);
        if (c == null) c = clearing(v.x, v.z, 0, 14);
        if (c != null) v.centre = raise(v, "CREATE_TOWN_CENTRE", "TOWN_CENTRE", c, c.length > 2 ? c[2] : 0);
        if (c != null && s == null) s = clearing(c[0], c[1], 26, 12);
        if (s == null) return;
        v.store = raise(v, "CREATE_ABODE", "STORAGE_PIT", s, s.length > 2 ? s[2] : (float) Math.atan2(c[0] - s[0], s[1] - c[1]));
        v.food = 6000;
        v.wood = 4000;
    }

    /** The nearest place the map has marked for such a building of this village: x, z, angle, and its kind by letter. The mark is used up. */
    private float[] mark(Village v, String what, float x, float z) {
        Instance best = null;
        double near = 220;
        for (Instance i : scene.instances) if (i.placement.kind == Kind.PLANNED && !i.hidden && i.placement.town == v.id && i.placement.key.matches(".*_ABODE_" + what)) { double d = Math.hypot(i.x - x, i.z - z); if (d < near) { near = d; best = i; } }
        if (best == null) return null;
        best.hidden = true;
        return new float[] {best.x, best.z, best.yaw, best.placement.key.charAt(best.placement.key.length() - 1)};
    }

    private Instance raise(Village v, String command, String what, float[] at, float yaw) {
        Placement p = new Placement(Kind.BUILDING, command, v.tribe + "_ABODE_" + what, at[0], at[1]);
        p.town = v.id;
        p.yaw = yaw;
        Instance i = add(models.apply(info.model(p)), p, 0);
        if (i != null && life != null) life.add(i);
        return i;
    }

    /** The nearest open, level ground to a place, at least this far from it. */
    private float[] clearing(float x, float z, float from, float room) {
        float[] best = null;
        float least = 1e9f;
        for (float r = from; r < from + 130; r += 5) for (int k = 0; k < 20; k++) {
            float px = x + (float) Math.cos(k * 0.31416) * r, pz = z + (float) Math.sin(k * 0.31416) * r, lo = 1e9f, hi = -1e9f;
            for (int e = 0; e < 9; e++) { float h = scene.terrain.heightAt(px + (e % 3 - 1) * room * 0.8f, pz + (e / 3 - 1) * room * 0.8f); lo = Math.min(lo, h); hi = Math.max(hi, h); }
            float bad = (hi - lo) * 12 + (r - from);
            if (lo < Terrain.SEA + 1.5f || bad >= least) continue;
            boolean free = true;
            for (Instance i : scene.instances) if (free && !i.hidden && (i.placement.kind == Kind.BUILDING || i.placement.kind == Kind.PLANNED)) free = Math.hypot(i.x - px, i.z - pz) > room + (i.placement.command.equals("CREATE_CITADEL") ? 46 : Math.min(18, i.model.radius * i.scale));
            if (free) { least = bad; best = new float[] {px, pz}; }
        }
        if (best != null) for (Instance i : scene.instances) if (i.placement.kind == Kind.TREE && Math.hypot(i.x - best[0], i.z - best[1]) < room * 0.8f) i.hidden = true;
        return best;
    }

    /** Fills a village that a story has left empty: two to a house. */
    public void people() {
        for (Village v : all) {
            if (!v.yours() || v.size() > 0 || v.centre == null || v.store == null || life == null) continue;
            for (int k = 0; k < 7 && v.houses.size() < 7; k++) {
                float[] at = mark(v, "[A-F]", v.centre.x, v.centre.z);
                boolean given = at != null;
                if (!given) at = clearing(v.centre.x, v.centre.z, 24 + 3 * k, 6.5f);
                Site s = at == null ? null : v.begin(v.tribe + "_ABODE_" + (given ? (char) at[3] : "ABC".charAt(k % 3)), at[0], at[1], given ? at[2] : (float) Math.atan2(v.centre.x - at[0], at[1] - v.centre.z), 1), other = v.site;
                if (s == null) continue;
                v.site = s;
                s.wood = s.cost * 2;
                v.raise(1);
                v.site = other;
            }
            for (House h : v.houses) for (int k = 0; k < 3 && v.size() < 40; k++) {
                float[] d = door(h.body, 1 + k);
                arrive(v, v.tribe + (k == 0 ? "_HOUSEWIFE" : k == 1 ? "_FORESTER" : "_FARMER"), d[0], d[1], 18 + Sparks.any() * 25);
            }
            v.food = Math.max(v.food, v.size() * 300);
        }
    }

    // ---- trees

    /** A tree worth cutting near a village, that nobody else is at; or null. */
    Instance tree(Village v, Resident r) {
        Instance best = null;
        double near = 1e9;
        for (Instance i : scene.instances) {
            if (i.placement.kind != Kind.TREE || i.hidden || i.held || info.wood(i.placement) < 100 || stumps.containsKey(i) || timber.getOrDefault(i, 1f) == 0) continue;
            double s = Math.hypot(i.x - v.store.x, i.z - v.store.z);
            if (s > 170) continue;
            double d = Math.hypot(i.x - r.body.x, i.z - r.body.z) + s * 0.5 + Math.random() * 25;
            for (Resident o : v.people) if (o != r && o.tree == i) d += 60;
            if (d < near) { near = d; best = i; }
        }
        return best;
    }

    /** Cuts this much from a tree, or what there is. */
    float cut(Instance tree, float want) {
        if (tree.hidden || tree.held || timber.getOrDefault(tree, 1f) == 0) return 0;
        float left = timber.getOrDefault(tree, info.wood(tree.placement)), got = Math.min(left, want);
        timber.put(tree, left - got);
        if (left - got < 1) { tree.hidden = true; stumps.put(tree, new float[] {240, tree.scale}); timber.remove(tree); }
        return got;
    }

    // ---- a creature lending a hand

    /** What someone is busy with, in a word; or "". */
    public String job(Instance i) { for (Village v : all) for (Resident r : v.people) if (r.body == i) return r.indoors ? "" : r.carrying != 0 ? "store" : r.doing; return ""; }
    /** Whose villager it is, or null. */
    public Village home(Instance i) { for (Village v : all) for (Resident r : v.people) if (r.body == i) return v; return null; }

    private float[] plot(Village v, float x, float z, boolean ripe) {
        float[] best = null;
        double near = 700;
        for (Plot p : v.plots) {
            double d = Math.hypot(p.x - x, p.z - z);
            if (p.fish || p.crop == null || (ripe ? p.grown < 0.6f : p.grown > 0.45f) || d > near) continue;
            near = d;
            best = new float[] {p.x, p.z};
        }
        return best;
    }
    /** The nearest field ready to be cut, or one that needs rain; or null. */
    public float[] ripe(Village v, float x, float z) { return plot(v, x, z, true); }
    public float[] thirsty(Village v, float x, float z) { return plot(v, x, z, false); }

    /** Takes up to this much grain from the field here. */
    public float reap(Village v, float x, float z, float want) {
        for (Plot p : v.plots) if (!p.fish && Math.hypot(p.x - x, p.z - z) < 2) {
            float got = Math.min(want, p.grown * RIPE);
            p.grown = Math.max(0, p.grown - got / RIPE);
            if (p.grown < 0.05f) p.grown = 0;
            return got;
        }
        return 0;
    }

    /** The whole of a tree, for its wood; another grows there in time. */
    public float timber(Instance tree) { return cut(tree, 1e6f); }
    /** One of the game's models, by its place in AllMeshes.h. */
    public Model mesh(int number) { return models.apply(number); }
    public Model sheaf() { return models.apply(492); }

    /** Where a house is going up, or null. */
    public float[] site(Village v) { return v.site == null ? null : new float[] {v.site.x, v.site.z}; }
    /** Brings wood to it, and helps to raise it. */
    public void supply(Village v, float wood, float by) {
        if (v.site == null) { bring(v, false, wood); return; }
        v.site.wood += wood;
        patter(false, v.site.body, wood);
        v.raise(by);
    }

    /** Someone who is hurt, or null. */
    public Instance ailing(Village v) { for (Resident r : v.people) if (!r.indoors && r.body.health < 0.6f && r.body.health > 0) return r.body; return null; }

    /** Puts food or wood in a village's store. */
    /** Into the store, or out of it: those who are given what they lack think it good. */
    private void stock(Village v, boolean food, float amount) {
        float was = wants(v, food);
        if (food) v.food += amount; else v.wood += amount;
        scene.morals.store(amount > 0, was - wants(v, food));
        if (amount > 0 && v.store != null) scene.morals.shown(food ? Morality.FOOD : Morality.WOOD, v.store.x, v.store.z);
    }
    private static float wants(Village v, boolean food) { int n = Math.max(1, v.people.size()); return food ? clamp(1 - v.food / (n * 400)) : clamp(1 - v.wood / (n * 150 + 3000)); }

    public void bring(Village v, boolean food, float amount) {
        stock(v, food, amount);
        patter(food, v.store, amount);
        if (influence != null) influence.given(v, food, amount);
    }

    // ---- what is lying about

    /** How much food (more than 0) or wood (less than 0) this is. */
    public float amount(Instance i) { return heaps.getOrDefault(i, 0f); }

    Instance heap(Village v) {
        for (Map.Entry<Instance, Float> e : heaps.entrySet()) if (!e.getKey().held && !e.getKey().hidden && v.store != null && Math.hypot(e.getKey().x - v.store.x, e.getKey().z - v.store.z) < 120) return e.getKey();
        return null;
    }

    /** Takes food or wood from a heap. */
    public float gather(Instance heap, float want) {
        float a = amount(heap), got = Math.min(Math.abs(a), want);
        if (got <= 0) return 0;
        set(heap, a > 0 ? a - got : a + got);
        return a > 0 ? got : -got;
    }

    private void set(Instance i, float amount) {
        if (Math.abs(amount) < 1) {                // what is left sinks away
            heaps.remove(i);
            if (i.held || !sizes.containsKey(i)) { sizes.remove(i); remove(i); }
            return;
        }
        heaps.put(i, amount);
        if (i.held) size(i, amount); else sizes.putIfAbsent(i, 0f);
    }

    /** How big each heap looks, which follows what is in it. */
    private final Map<Instance, Float> sizes = new java.util.IdentityHashMap<>();

    /** How far a heap of this much reaches from its middle. */
    static float reach(float amount) { return amount > 0 ? 6 * (float) Math.cbrt(Math.min(1.5f, amount / MOST)) : 1.9f * logs(-amount); }
    private static float tall(float amount) { return amount > 0 ? reach(amount) * 0.62f : 1.8f * logs(-amount); }
    /** The game has one body for wood lying outside; it grows with what is in it. */
    private static float logs(float wood) { return 0.35f + 2 * (float) Math.cbrt(Math.min(1.5f, wood / MOST)); }

    /** How big a bundle of this much is. */
    public static float bundle(float amount) { return Math.max(0.45f, (float) Math.cbrt(amount / HANDFUL_FULL)); }

    private void size(Instance i, float amount) {
        float a = Math.abs(amount);
        if (i.held) i.scale = bundle(a);
        else i.scale = i.placement.key.equals("FOOD") ? Math.max(0.01f, reach(a) / 15.4f) : logs(a) * Math.min(1, 0.2f + a / 300);
        i.place();
    }

    /** Heaps swell and sink smoothly towards what is in them. */
    private void swell(float dt) {
        for (Map.Entry<Instance, Float> e : new ArrayList<>(sizes.entrySet())) {
            Instance i = e.getKey();
            if (i.held) continue;
            float want = amount(i), now = e.getValue(), to = now + (want - now) * Math.min(1, 7 * dt);
            if (want == 0 && Math.abs(to) < 40) { sizes.remove(i); remove(i); continue; }
            if (Math.abs(to - now) < 0.5f && now != 0) continue;
            sizes.put(i, to);
            size(i, to);
        }
    }

    // ---- pouring

    /** Some that is on its way down. */
    private static final class Drop { Object by; boolean food; float x, z, amount, due; }
    private final List<Drop> drops = new ArrayList<>();
    /** A piece of wood in the air. */
    private static final class Chip { Instance body; float vx, vy, vz, spin; }
    private final List<Chip> chips = new ArrayList<>();
    private float quiet, owing;

    /** Lets food or wood fall from here: a stream of it, and a heap that grows where it lands. */
    /** Whether something else shows what falls. */
    boolean bare;
    public void pour(boolean food, float x, float y, float z, float amount) {
        if (amount <= 0) return;
        float under = scene.terrain.heightAt(x, z), fall = Math.max(0.3f, y - Math.max(under, Terrain.SEA) - top(x, z)), time = (float) Math.sqrt(2 * fall / 16);
        Drop d = null;
        for (Drop o : drops) if (o.food == food && o.by == scene.morals.doer && Math.abs(o.due - time) < 0.05f && Math.hypot(o.x - x, o.z - z) < 1) d = o;
        if (d == null) { d = new Drop(); d.by = scene.morals.doer; d.food = food; d.x = x; d.z = z; d.due = time; drops.add(d); }
        d.amount += amount;
        float wide = 0.25f + Math.min(1.6f, fall * 0.05f);
        if (bare) return;
        if (food) {
            owing += Math.min(60, amount * 0.35f);
            for (; owing >= 1; owing--) {
                float a = Sparks.any() * 6.283f, r = (float) Math.sqrt(Sparks.any()) * wide, s = 0.75f + 0.25f * Sparks.any();
                int c = (int) (0xE6 * s) << 16 | (int) (0xBE * s) << 8 | (int) (0x5C * s);
                float gx = x + (float) Math.cos(a) * r, gz = z + (float) Math.sin(a) * r;
                scene.sparks.add(Sparks.Kind.DOT, x + (float) Math.cos(a) * 0.3f, y + Sparks.about(0.4f), z + (float) Math.sin(a) * 0.3f, 0.075f + 0.05f * Sparks.any(), time + 1.4f, c, 1)
                        .moving((gx - x) / time + Sparks.about(0.4f), -Sparks.any(), (gz - z) / time + Sparks.about(0.4f)).falling(16, scene.terrain.heightAt(gx, gz) + 0.06f + top(gx, gz), 0.7f);
            }
        } else {
            owing += amount / 130;
            for (; owing >= 1 && chips.size() < 60; owing--) {
                Placement p = new Placement(Kind.OBJECT, "CREATE_TOOL", "", x + Sparks.about(0.5f), z + Sparks.about(0.5f));
                p.tiltX = 1.57f + Sparks.about(0.5f);
                p.yaw = Sparks.any() * 6.28f;
                p.scale = 1.1f;
                Chip c = new Chip();
                c.body = add(models.apply(493), p, 0);
                if (c.body == null) break;
                c.body.y = y + Sparks.about(0.3f);
                c.body.fixed = true;
                c.vx = Sparks.about(wide); c.vz = Sparks.about(wide); c.spin = Sparks.about(5);
                chips.add(c);
            }
            if (owing > 1) owing = 0;
        }
    }

    private void falling(float dt) {
        quiet -= dt;
        for (Drop d : new ArrayList<>(drops)) if ((d.due -= dt) <= 0) { drops.remove(d); scene.morals.by(d.by, () -> arrive(d.food, d.x, d.z, d.amount)); }
        for (Chip c : new ArrayList<>(chips)) {
            c.vy -= 16 * dt;
            c.body.x += c.vx * dt; c.body.y += c.vy * dt; c.body.z += c.vz * dt;
            c.body.yaw += c.spin * dt;
            c.body.place();
            if (c.body.y < Math.max(Terrain.SEA, scene.terrain.heightAt(c.body.x, c.body.z)) + Math.max(0.1f, top(c.body.x, c.body.z) * 0.8f)) { chips.remove(c); remove(c.body); }
        }
        swell(dt);
    }

    /** Food or wood comes to the ground: into a store, a building site, a worship site, the sea, or a heap. */
    private void arrive(boolean food, float x, float z, float amount) {
        for (Shrine s : shrines) if (food && s.done && s.here(x, z)) { s.food += amount; patter(true, s.altar, amount); return; }
        for (Village v : all) {
            if (v.store != null && Math.hypot(x - v.store.x, z - v.store.z) < 13.5 * v.store.scale) {
                stock(v, food, amount);
                if (influence != null && !still) influence.given(v, food, amount);
                v.lazy = Math.min(1, v.lazy + amount / (v.size() * 1500 + 1)); // why work, when it falls from the sky?
                patter(food, v.store, amount);
                if (v.yours() && !still) scene.deed(food ? "GiveFoodToStoragePit" : "GiveWoodToStoragePit", x, z);
                return;
            }
            if (!food && v.site != null && Math.hypot(x - v.site.x, z - v.site.z) < 14) { v.site.wood += amount; patter(false, v.site.body, amount); return; }
        }
        if (scene.terrain.heightAt(x, z) < Terrain.SEA - 0.2f) return;
        Instance best = null;
        double near = 1e9;
        for (Instance o : heaps.keySet()) {
            double d = Math.hypot(o.x - x, o.z - z) - reach(amount(o));
            if (!o.held && amount(o) > 0 == food && d < 1.6 && d < near) { near = d; best = o; }
        }
        if (best == null) {
            Placement p = new Placement(Kind.OBJECT, "CREATE_HEAP", food ? "FOOD" : "WOOD", x, z);
            p.yaw = food ? Sparks.any() * 6.28f : 0.5f;
            best = add(food ? models.apply(PILE) : models.apply(LOGS), p, food ? -0.12f : 0);
            if (best == null) return;
            best.scale = 0.01f;
            best.place();
        }
        set(best, amount(best) + (food ? amount : -amount));
        patter(food, best, amount);
        for (Instance o : new ArrayList<>(heaps.keySet())) { // heaps that have grown together become one
            if (o == best || o.held || best.held || amount(o) * amount(best) <= 0) continue;
            if (Math.hypot(o.x - best.x, o.z - best.z) > (reach(amount(o)) + reach(amount(best))) * 0.8f) continue;
            Instance big = Math.abs(amount(o)) > Math.abs(amount(best)) ? o : best, small = big == o ? best : o;
            set(big, amount(big) + amount(small));
            set(small, 0);
            best = big;
        }
    }

    /** The sound of it landing. */
    private void patter(boolean food, Instance where, float amount) {
        if (quiet > 0 || where == null) return;
        quiet = food ? 0.22f : 0.16f;
        scene.ear.heard(food ? "food" : "wood", where, amount);
    }

    private Model heap;
    /** The heap of grain, which its file has far from the middle, put in the middle. */
    Model heap() {
        Model m = models.apply(HEAP);
        if (heap != null || m == null) return heap;
        float[] lo = {1e9f, 0, 1e9f}, hi = {-1e9f, 0, -1e9f};
        for (org.openisle.format.ModelArchive.Part p : m.parts) for (int i = 0; i < p.pos.length; i++) if (i % 3 != 1) { lo[i % 3] = Math.min(lo[i % 3], p.pos[i]); hi[i % 3] = Math.max(hi[i % 3], p.pos[i]); }
        heap = new Model();
        heap.height = m.height;
        heap.radius = (float) Math.hypot(hi[0] - lo[0], hi[2] - lo[2]) / 2 + m.height;
        for (org.openisle.format.ModelArchive.Part p : m.parts) {
            float[] to = p.pos.clone();
            for (int i = 0; i < to.length; i++) if (i % 3 != 1) to[i] -= (lo[i % 3] + hi[i % 3]) / 2;
            heap.parts.add(p.moved(to));
        }
        return heap;
    }

    /** How high the heaps in a store reach here, above the ground. */
    public float top(float x, float z) {
        for (Village v : all) {
            if (v.store == null || Math.hypot(v.store.x - x, v.store.z - z) > 11 * v.store.scale) continue;
            float up = ((x - v.store.x) * v.store.m[0] + (z - v.store.z) * v.store.m[2]) / v.store.scale; // which half of it
            return up > -2.5f ? v.grain == null || v.grain.hidden ? 0 : 5 * v.grain.tall : v.wood < 1 ? 0 : 3;
        }
        for (Map.Entry<Instance, Float> e : heaps.entrySet()) if (!e.getKey().held) {
            float r = reach(e.getValue()), d = (float) Math.hypot(e.getKey().x - x, e.getKey().z - z);
            if (d < r) return tall(e.getValue()) * (e.getValue() > 0 ? 1 - d / r : 1);
        }
        return 0;
    }

    /** A load for the hand. */
    private Instance scoop(boolean food, float x, float z) {
        return add(models.apply(food ? HANDFUL : STICKS), new Placement(Kind.OBJECT, "CREATE_HEAP", food ? "FOOD" : "WOOD", x, z), 0);
    }

    /** Whether this is a load of food or wood, to be poured. */
    public boolean load(Instance i) { return i != null && i.held && i.placement.command.equals("CREATE_HEAP") && amount(i) != 0; }

    /** Pours some of a load out of the hand. Returns whether there is any left. */
    private Effects.Effect shed;
    private float shedding;
    public boolean pour(Instance i, float y, float amount) {
        float a = amount(i), some = Math.min(Math.abs(a), amount);
        if (amount < 1e5f) {
            if (shed == null) shed = scene.effects.start(a > 0 ? "MultiPutDownFood" : "MultiPutDownWood", i.x, y, i.z, 1);
            if (shed != null) { shed.at(i.x, y, i.z); shedding = 0.25f; }
        }
        bare = shed != null;
        pour(a > 0, i.x, y, i.z, some);
        bare = false;
        float left = Math.abs(a) - some;
        set(i, left < 1 ? 0 : Math.signum(a) * left);
        return left >= 1;
    }

    /** Takes up a heap that lies about, as much as a hand can hold. */
    public Instance lift(Instance heap) {
        float a = amount(heap), got = Math.min(Math.abs(a), MOST);
        Instance i = scoop(a > 0, heap.x, heap.z);
        if (i == null || got < 1) return null;
        i.held = true;
        set(heap, a - Math.signum(a) * got);
        set(i, Math.signum(a) * got);
        return i;
    }

    // ---- the player's hand

    private Village drawing;
    private boolean drawn;                         // food, not wood
    private float drawnFor;

    /** Whether this is a heap or stack that a handful can be taken from. */
    public static boolean stored(Instance i) { return i.placement.command.equals("CREATE_STORED") && !i.placement.key.equals("FLAG"); }

    /** Begins to take from a store. Returns what is now in the hand, or null. */
    public Instance draw(Instance from) {
        Village v = village(from.placement.town);
        if (v == null) return null;
        drawn = from.placement.key.equals("FOOD");
        if ((drawn ? v.food : v.wood) < 1) return null;
        Instance i = scoop(drawn, from.x, from.z);
        if (i == null) return null;
        i.held = true;
        drawing = v;
        drawnFor = 0;
        heaps.put(i, drawn ? 1f : -1f);
        if (drawn) v.food--; else v.wood--;
        return i;
    }

    private Effects.Effect lift;
    private float lifted;
    /** The longer the button is held, the more there is. */
    public void draw(Instance into, float dt) {
        if (drawing == null) return;
        drawnFor += dt;
        float turns = dt * 10, rate = Math.min(FULL, GRASP + GROWS * drawnFor * 10), has = Math.abs(amount(into));
        float got = Math.min(Math.min(rate * turns, MOST - has), drawn ? drawing.food : drawing.wood);
        if (got <= 0) return;
        scene.morals.by(Morality.PLAYER, () -> stock(drawing, drawn, -got));
        if (lift == null) lift = scene.effects.start(drawn ? "MultiPickUpFood" : "MultiPickUpWood", into.x, into.y, into.z, 1);
        if (lift != null) { lift.at(into.x, into.y, into.z); lifted = 0.25f; }
        else if (drawn) for (int i = 0; i < 4; i++) { // it runs up into the hand
            float x = into.x + Sparks.about(1.6f), z = into.z + Sparks.about(1.6f), y = scene.terrain.heightAt(x, z) + top(x, z), t = 0.3f;
            scene.sparks.add(Sparks.Kind.DOT, x, y, z, 0.1f, t, 0xE0B95C, 1).moving((into.x - x) / t, (into.y - y) / t, (into.z - z) / t);
        }
        set(into, (has + got) * (drawn ? 1 : -1));
    }

    public void drawn() { drawing = null; }
    public boolean drawing() { return drawing != null; }

    /** Something has come to rest: a store takes in whatever is of use, and a handful becomes a heap. */
    void landed(Instance i) {
        if (i.hidden) return;
        if (scene.miracles != null && scene.miracles.landed(i)) return;
        float a = amount(i), food = Math.max(0, a), wood = Math.max(0, -a);
        if (a == 0) { food = info.food(i.placement); wood = timber.getOrDefault(i, info.wood(i.placement)); }
        for (Shrine s : shrines) {
            if (!s.done || i.scripted && a == 0) continue;
            boolean alive = i.health > 0 && (i.placement.kind == Kind.VILLAGER || i.placement.kind == Kind.ANIMAL), tree = i.placement.kind == Kind.TREE;
            if ((alive || tree) && s.onAltar(i.x, i.z)) { // given to the god: its life becomes prayer power
                float life = tree ? info.wood(i.placement) * 0.2f : info.life(i.placement);
                s.stored += life;
                scene.ear.heard("sacrifice", s.altar == null ? i : s.altar, life);
                i.health = 0;
                i.hidden = true;
                scene.morals.sacrificed(i);
                for (Village v : all) for (Resident r : new ArrayList<>(v.people)) if (r.body == i) gone(r, Morality.SACRIFICE);
                return;
            }
            if (!s.here(i.x, i.z)) continue;
            if (alive && i.placement.kind == Kind.ANIMAL && s.onTable(i.x, i.z)) {
                s.food += info.food(i.placement);
                i.health = 0;
                i.hidden = true;
                scene.ear.heard("food", s.altar == null ? i : s.altar, 1);
                return;
            }
            if (alive && i.placement.kind == Kind.VILLAGER) for (Village v : s.from) for (Resident r : v.people) if (r.body == i && !r.child()) {
                v.level = Math.min(1, v.level + 1f / Math.max(1, v.grown())); // room for one more, and the totem shows it
                r.worship(true);
                break;
            }
        }
        if (a != 0) {                              // it scatters, and lies in a heap
            float up = i.y + 1.2f;
            set(i, 0);
            if (heaps.containsKey(i)) heaps.remove(i);
            pour(a > 0, i.x, up, i.z, Math.abs(a));
            return;
        }
        for (Village v : all) {
            if (v.store == null || food + wood <= 0) continue;
            double d = Math.hypot(i.x - v.store.x, i.z - v.store.z);
            boolean in = d < 13.5 * v.store.scale;
            if (!in && (v.site == null || wood <= 0 || Math.hypot(i.x - v.site.x, i.z - v.site.z) >= 14)) continue;
            i.hidden = true;
            if (i.placement.kind == Kind.ANIMAL) i.health = 0;
            arrive(food > 0, i.x, i.z, food + wood);
            return;
        }
    }

    /** Uses up whatever wood lies within reach of a place. */
    public float use(float x, float z, float within) {
        float sum = 0;
        for (Instance o : new ArrayList<>(heaps.keySet())) if (!o.held && amount(o) < 0 && Math.hypot(o.x - x, o.z - z) < within) { sum -= amount(o); set(o, 0); }
        return sum;
    }

    /** The village whose store or centre this is, or null. */
    public Village of(Instance i) { for (Village v : all) if (i != null && (i == v.store || i == v.centre || i == v.totem || stored(i) && i.placement.town == v.id)) return v; return null; }

    // ---- time

    /** Whether the day goes by, or a story holds the sun where it is. */
    public boolean still;

    void step(float dt) {
        if (lift != null && (lifted -= dt) < 0) { lift.close(); lift = null; }
        if (shed != null && (shedding -= dt) < 0) { shed.close(); shed = null; }
        if (!still) scene.hour = (scene.hour + dt / HOUR) % 24;
        age += dt;
        for (Village v : all) { v.step(dt); for (Resident r : v.people) r.carry(); }
        for (Shrine s : shrines) s.step(dt);
        falling(dt);
        if (influence != null) influence.step(dt);
        stumps.entrySet().removeIf(e -> {
            Instance t = e.getKey();
            float[] s = e.getValue();
            if (t.held) return true;
            if ((s[0] -= dt) > 0) return false;    // then a sapling, which takes ten minutes to grow
            float k = Math.min(1, 0.12f - s[0] / 600);
            t.hidden = false;
            t.scale = s[1] * k;
            t.place();
            return k >= 1;
        });
    }

    // ---- saved games

    public List<String> record() {
        List<String> l = new ArrayList<>();
        l.add("hour\t" + scene.hour);
        for (Village v : all) {
            StringBuilder s = new StringBuilder("village\t" + v.id + "\t" + v.food + "\t" + v.wood);
            for (Plot p : v.plots) s.append('\t').append(p.grown);
            l.add(s.toString());
            for (int i = 0; i < v.houses.size(); i++) if (v.houses.get(i).food > 0) l.add("larder\t" + v.id + "\t" + v.houses.get(i).body.x + "\t" + v.houses.get(i).body.z + "\t" + v.houses.get(i).food);
            if (v.site != null && v.site.shrine == null) l.add("house\t" + v.id + "\t" + v.site.key + "\t" + v.site.body.x + "\t" + v.site.body.z + "\t" + v.site.body.yaw + "\t" + v.site.built + "\t" + v.site.wood);
            if (influence != null) l.add(influence.record(v));
            l.add("totem\t" + v.id + "\t" + v.level);
            if (v.shrine != null && v.shrine.from.get(0) == v) l.add("shrine\t" + v.id + "\t" + v.shrine.place + "\t" + (v.shrine.done ? 1 : v.site != null && v.site.shrine != null ? Math.min(0.99f, v.site.built) : 0) + "\t" + (v.site != null && v.site.shrine != null ? v.site.wood : 0) + "\t" + v.shrine.food + "\t" + v.shrine.stored);
            for (House h : v.houses) if (finished.contains(h.body)) l.add("house\t" + v.id + "\t" + h.body.placement.key + "\t" + h.body.x + "\t" + h.body.z + "\t" + h.body.yaw + "\t1\t0");
        }
        for (Drop d : drops) l.add("heap\t" + (d.food ? d.amount : -d.amount) + "\t" + d.x + "\t" + d.z);
        for (Map.Entry<Instance, Float> e : heaps.entrySet()) l.add("heap\t" + e.getValue() + "\t" + e.getKey().x + "\t" + e.getKey().z);
        return l;
    }

    public void recall(String[] f) {
        switch (f[0]) {
            case "hour": scene.hour = Float.parseFloat(f[1]); break;
            case "village": {
                Village v = village(Integer.parseInt(f[1]));
                if (v == null) break;
                v.food = Float.parseFloat(f[2]);
                v.wood = Float.parseFloat(f[3]);
                for (int i = 0; i < v.plots.size() && i + 4 < f.length; i++) v.plots.get(i).grown = Float.parseFloat(f[i + 4]);
                break;
            }
            case "house": {
                Village v = village(Integer.parseInt(f[1]));
                if (v == null) break;
                Site s = v.begin(f[2], Float.parseFloat(f[3]), Float.parseFloat(f[4]), Float.parseFloat(f[5]), Math.min(1, Float.parseFloat(f[6])));
                if (s == null) break;
                Site other = v.site;
                v.site = s;
                if (s.built >= 1) { s.wood = s.cost * 2; v.raise(1); v.site = other; } else s.wood = Float.parseFloat(f[7]);
                break;
            }
            case "belief": { Village v = village(Integer.parseInt(f[1])); if (v != null && influence != null) influence.recall(v, f); break; }
            case "totem": { Village v = village(Integer.parseInt(f[1])); if (v != null) v.level = clamp(Float.parseFloat(f[2])); break; }
            case "shrine": {
                Village v = village(Integer.parseInt(f[1]));
                Instance t = v == null ? null : temple(v.owner), given = null;
                if (t == null || v.shrine != null) break;
                for (Instance i : scene.instances) if (i.placement.command.equals("CREATE_WORSHIP_SITE") && i.placement.key.equals(v.tribe) && Math.hypot(i.x - t.x, i.z - t.z) < 60) given = i;
                float built = Float.parseFloat(f[3]);
                shrine(v, t, Integer.parseInt(f[2]), given, given != null || built >= 1);
                v.shrine.food = Float.parseFloat(f[5]);
                v.shrine.stored = Float.parseFloat(f[6]);
                if (!v.shrine.done && v.site == null) {
                    v.site = v.shrine.site(v);
                    if (v.site != null) { v.site.built = built; v.site.wood = Float.parseFloat(f[4]); v.site.body.model = v.site.whole.upTo(built); }
                }
                break;
            }
            case "larder": {
                Village v = village(Integer.parseInt(f[1]));
                float x = Float.parseFloat(f[2]), z = Float.parseFloat(f[3]);
                if (v != null) for (House h : v.houses) if (Math.hypot(h.body.x - x, h.body.z - z) < 1) h.food = Float.parseFloat(f[4]);
                break;
            }
            case "heap": {
                float a = Float.parseFloat(f[1]);
                arrive(a > 0, Float.parseFloat(f[2]), Float.parseFloat(f[3]), Math.abs(a));
                break;
            }
            default: break;
        }
    }
}
