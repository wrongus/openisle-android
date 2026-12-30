package org.openisle.world;

import java.util.ArrayDeque;
import java.util.Deque;
import org.openisle.format.AnimationArchive.Clip;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ObjectInfo;
import org.openisle.world.Scene.Instance;
import org.openisle.world.Villages.House;
import org.openisle.world.Villages.Plot;
import org.openisle.world.Villages.Village;

/**
 * Someone who lives in a village: they sleep, eat, fetch and carry, and do whatever the village needs most. Every
 * movement and tool is the game's; the choices and the pace are ours.
 */
final class Resident extends Life.Actor {
    private static final int AXE = 674, BAG = 675, SHEAF = 492, ROD = 684, HAMMER = 687, SAW = 689, SCYTHE = 690, POLE = 493; // in AllMeshes.h
    private static final int TOOL = 15;            // the bone that tools hang from
    private static final float LOAD = 500, MEAL = 150, LARDER = 450; // what one can carry; what one eats; what one fetches home
    static final float YOUTH = 120, YEAR = 900; // seconds in a year, for the young and the grown

    /** One thing in a row of them: going somewhere, doing something for a while, or something that happens at once. */
    private static final class Step {
        float x, z, seconds, reach = 0.6f;
        String clip;
        int tool;
        boolean go, run, dance;
        float[] face;
        Runnable then;
    }

    private final Life life;
    private final Villages villages;
    final Village village;
    final boolean woman;
    private final String job;
    House house;
    Instance tree;                                 // the one being cut
    private Plot plot;
    float age, hunger, bored, weary;
    int cause;                                     // of its death, if somebody has seen to that
    boolean worship, dancing;                      // sent to worship; in the ring
    float carrying;                        // food if more than 0, wood if less
    private final float stamina, span;                      // how long they will live
    private final Deque<Step> steps = new ArrayDeque<>();
    private Step now;
    private float spent, stuck, patience;
    private Deque<float[]> route;
    private Instance prop;
    private int propIs = -1;
    /** What they are about, for the player to read. */
    String doing = "";

    Resident(Life life, Villages villages, Village village, Instance body, float age) {
        life.super(body);
        this.life = life;
        this.villages = villages;
        this.village = village;
        this.age = age;
        woman = body.placement.key.endsWith("HOUSEWIFE");
        job = body.placement.key.substring(body.placement.key.indexOf('_') + 1);
        hunger = random.nextFloat() * 0.5f;
        bored = random.nextFloat() * 0.4f;
        stamina = 0.7f + random.nextFloat() * 0.7f;
        weary = random.nextFloat() * 0.3f;
        span = 70 + random.nextFloat() * 30;
        grow();
        stand(random.nextFloat() * 6);
    }

    boolean child() { return age < ObjectInfo.GROWN; }
    boolean able() { return life.clip(body, "P_STAND") != null; }

    /** As old as a saved game says. */
    void aged(float a) {
        boolean was = child();
        age = a;
        if (was != child()) { body.placement.age = a; Model m = villages.models.apply(villages.info.model(body.placement)); if (m != null) body.model = m; }
        grow();
    }

    private void grow() { body.scale = child() ? 0.55f + 0.4f * age / ObjectInfo.GROWN : 1; }

    /** Put down somewhere, or let go by a story: begin again from here. */
    @Override void settle(Clip c) {
        drop();
        steps.clear();
        now = null;
        if (indoors) { indoors = false; body.hidden = false; }
        if (c != null) { Step s = new Step(); s.clip = c.name; s.seconds = c.seconds; steps.add(s); }
        else stand(1 + random.nextFloat() * 2);
    }

    /** Called to worship, or let go home. */
    void worship(boolean on) {
        if (worship == on) return;
        worship = on;
        dancing = false;
        if (body.scripted || body.held) return;
        if (on || doing.startsWith("worship")) settle(null);
    }

    /** How much they need to be let off: 0 fresh, 1 worn out or starving. */
    float worn() { return Math.max(weary, hunger); }
    boolean hiding() { return indoors && doing.equals("worship hiding"); }
    boolean asleep() { return indoors && doing.equals("sleep"); }
    float away() { return village.shrine == null ? 0 : (float) Math.hypot(body.x - village.shrine.x, body.z - village.shrine.z); }

    void dropped() { drop(); }
    private void ate(float m) { if (village.yours()) villages.scene().tally.add(Tally.EATEN, m); }

    private void drop() {
        dancing = false;
        if (plot != null) { plot.worker = null; plot = null; }
        tree = null;
        hold(0);
        route = null;
    }

    // ---- making a row of things to do

    private Step go(float x, float z, float reach) { Step s = new Step(); s.go = true; s.x = x; s.z = z; s.reach = reach; steps.add(s); return s; }
    private Step act(String clip, float seconds, int tool, float... face) {
        Step s = new Step();
        s.clip = clip; s.seconds = seconds; s.tool = tool;
        s.face = face.length == 2 ? face : null;
        steps.add(s);
        return s;
    }
    private void then(Runnable r) { Step s = new Step(); s.then = r; steps.add(s); }
    private void stand(float seconds) { act("P_STAND", seconds, 0); }

    private void store() { float[] d = Villages.door(village.store, 0.5f + random.nextFloat() * 2); go(d[0] + random.nextFloat() * 2 - 1, d[1] + random.nextFloat() * 2 - 1, 0.8f); }

    /** Carries what they have to the store. */
    private void deliver() {
        store();
        act(carriesWood() ? "P_PUT_DOWN_STICKS" : "P_PUT_DOWN_BAG", 2.4f, 0, village.store.x, village.store.z);
        then(() -> { if (carrying > 0) village.food += carrying; else village.wood -= carrying; carrying = 0; });
    }

    private boolean carriesWood() { return tree != null || carrying < 0; }

    private void inside(float seconds) {
        House home = house;
        float[] d = Villages.door(home.body, 0.6f);
        go(d[0], d[1], 0.6f);
        then(() -> { indoors = true; body.hidden = true; hold(0); });
        Step s = act("P_STAND", seconds, 0);
        then(() -> { indoors = false; body.hidden = false; float[] e = Villages.door(home.body, 1); body.x = e[0]; body.z = e[1]; });
    }

    private void choose() {
        drop();
        float hour = life.hour();
        boolean night = hour >= 21 || hour < 5.5f;
        if (carrying != 0 && village.store != null) { doing = "store"; deliver(); return; }
        Shrine near = village.shrine;
        if (near != null && !worship && near.within(body.x, body.z)) { // out by the way they came in
            float[] in = near.inside(), gate = near.gate(), out = near.outside();
            doing = "worship over";
            go(in[0], in[1], 1.6f);
            go(gate[0], gate[1], 1.6f);
            go(out[0], out[1], 2);
            return;
        }
        if (worship && !child() && village.shrine != null && village.shrine.done) { worship(); return; }
        Fires.Fire blaze = child() || villages.fires() == null ? null : villages.fires().near(body.x, body.z, 70);
        if (blaze != null) {                       // everyone helps
            doing = "fire";
            Instance h = blaze.body;
            double a = Math.atan2(body.z - h.z, body.x - h.x) + random.nextFloat() - 0.5f;
            float r = h.model.radius * h.scale * 0.75f + 2.5f;
            go(h.x + (float) Math.cos(a) * r, h.z + (float) Math.sin(a) * r, 1.2f).run = true;
            boolean pail = random.nextBoolean();
            Step s = act(pail ? "P_THROW_WATER" : "P_PUT_OUT_FIRE", 4, 0, h.x, h.z);
            then(() -> villages.fires().douse(h.x, h.z, 1, 2.5f));
            return;
        }
        if (hunger > 0.55f && !child() || hunger > 0.75f) { if (eat()) return; }
        if (night && house != null && random.nextFloat() < 0.8f) {
            doing = "sleep";
            float left = (hour >= 21 ? 24 - hour + 6 : 6 - hour) + random.nextFloat();
            inside(left * Villages.HOUR);
            then(() -> bored = Math.max(0, bored - 0.5f));
            return;
        }
        if (child() || village.store == null || random.nextFloat() < 0.12f + 0.5f * bored) { leisure(); return; }
        // Whatever the village wants most, and what they are used to doing, with some chance in it.
        float food = 0.4f + 2.2f * village.needs[Villages.FOOD], wood = village.needs[Villages.WOOD] <= 0 ? 0 : 0.05f + 2.5f * village.needs[Villages.WOOD] + (village.site != null ? 0.2f : 0), build = village.site == null ? 0 : 1.6f, tidy = villages.heap(village) == null ? 0 : 2, supply = 0;
        if (village.shrine != null && village.shrine.done) {
            float enough = village.shrine.people() * 300;
            float coming = village.shrine.food;
            for (Resident o : village.people) if (o.doing.equals("supply")) coming += LOAD;
            if (coming < enough && village.food > village.people.size() * 60) supply = 0.5f + 3 * (1 - coming / enough);
        }
        float farm = food * (woman || job.equals("FARMER") ? 1.4f : 0.9f), fish = food * (job.equals("FISHERMAN") ? 3 : woman ? 0.2f : 0.6f), cut = wood * (job.equals("FORESTER") ? 1.5f : woman ? 0.2f : 0.7f);
        for (int tries = 0; tries < 4; tries++) {
            float r = random.nextFloat() * (farm + fish + cut + build + tidy + supply);
            if ((r -= farm) < 0) { if (farm()) return; farm = 0; }
            else if ((r -= fish) < 0) { if (fish()) return; fish = 0; }
            else if ((r -= cut) < 0) { if (cut()) return; cut = 0; }
            else if ((r -= build) < 0) { if (build()) return; build = 0; }
            else if ((r -= supply) < 0) { if (supply()) return; supply = 0; }
            else { if (tidy()) return; tidy = 0; }
        }
        leisure();
    }

    // ---- what there is to do

    private boolean eat() {
        doing = "eat";
        Runnable meal = () -> { if (house == null) return; float m = Math.min(MEAL * (child() ? 0.6f : 1), house.food); house.food -= m; ate(m); hunger = Math.max(0, hunger - m / MEAL * (child() ? 1.6f : 1)); body.health = Math.min(1, body.health + 0.2f); };
        if (house != null && house.food >= 20) { inside(10); then(meal); return true; }
        if (village.store == null || village.food < 5) return false;
        store();
        act("P_PICK_UP_STICKS", 3.3f, 0, village.store.x, village.store.z);
        if (house == null || child()) {
            then(() -> { float m = Math.min(MEAL, village.food); village.food -= m; ate(m); hunger = Math.max(0, hunger - m / MEAL); });
            act("P_EAT", 7, 0);
            return true;
        }
        float[] load = new float[1];
        then(() -> { load[0] = Math.min(LARDER, village.food); village.food -= load[0]; hold(BAG); });
        inside(10);
        then(() -> { if (house == null) { village.food += load[0]; return; } house.food += load[0]; meal.run(); });
        return true;
    }

    /** At the worship site: they dance, eat what has been brought there, and rest on their knees at the altar. */
    private void worship() {
        Shrine s = village.shrine;
        doing = "worship";
        if (!s.within(body.x, body.z)) {
            float[] out = s.outside(), gate = s.gate(), in = s.inside(), side = s.side();
            if (random.nextFloat() < village.lazy * 0.6f) { // they come, but slip in at the side
                go(side[0], side[1], 1);
                then(() -> { doing = "worship hiding"; indoors = true; body.hidden = true; });
                act("P_STAND", 60 + random.nextFloat() * 90, 0);
                then(() -> { indoors = false; body.hidden = false; });
                return;
            }
            if (Math.hypot(out[0] - body.x, out[1] - body.z) > 6) go(out[0] + random.nextFloat() * 3 - 1.5f, out[1] + random.nextFloat() * 3 - 1.5f, 2.5f);
            go(gate[0], gate[1], 1.6f);
            go(in[0], in[1], 1.6f);
            return;
        }
        if (hunger > 0.6f && s.food >= 20) {
            float[] t = s.table();
            go(t[0] + random.nextFloat() - 0.5f, t[1] + random.nextFloat() - 0.5f, 1.6f);
            then(() -> { float m = Math.min(MEAL, s.food); s.food -= m; ate(m); hunger = Math.max(0, hunger - m / MEAL); body.health = Math.min(1, body.health + 0.2f); });
            act("P_EAT", 7, 0);
            return;
        }
        if (weary > 0.8f && random.nextInt(3) > 0) {
            act("P_YAWN", 3.3f, 0);
            double a = random.nextDouble() * 6.28;
            go(s.x + (float) Math.cos(a) * 3.7f, s.z + (float) Math.sin(a) * 3.7f, 0.6f);
            act("P_INTO_PRAY", 1.8f, 0, s.x, s.z);
            act("P_PRAY", 29, 0, s.x, s.z);
            act("P_OUT_OF_PRAY", 1.2f, 0);
            then(() -> weary = Math.max(0, weary - 0.2f));
            return;
        }
        Step d = act("P_DANCE_STAND", 45 + random.nextFloat() * 40, 0);
        d.dance = true;
    }

    /** Keeps their place in the ring, in time with the others. */
    private void dance(float dt) {
        Shrine s = village.shrine;
        if (!dancing) { dancing = true; s.dancers.add(this); }
        float[] p = s.spot(this);
        float dx = p[0] - body.x, dz = p[1] - body.z, d = (float) Math.hypot(dx, dz);
        if (d > 1.1f) {                            // still finding it
            play(woman ? "P_WALK_WOMAN" : "P_WALK_MAN");
            forward(1.9f * dt * Math.max(0.1f, 1 - turn(dx, dz, 6 * dt)));
        } else {
            float k = Math.min(1, 3 * dt);
            body.x += dx * k;
            body.z += dz * k;
            turn(p[2], p[3], 4 * dt);
            Clip c = life.clip(body, s.clip(woman));
            if (c != null) body.pose.play(c, s.into());
        }
        body.y = life.terrain.heightAt(body.x, body.z);
    }

    private boolean supply() {
        Shrine s = village.shrine;
        if (village.food < 200 || s == null) return false;
        doing = "supply";
        store();
        act("P_PICK_UP_STICKS", 3.3f, 0, village.store.x, village.store.z);
        then(() -> { carrying = Math.min(LOAD, village.food); village.food -= carrying; hold(BAG); });
        float[] t = s.table();
        float[] out = s.outside(), gate = s.gate(), in = s.inside();
        go(out[0], out[1], 2.5f);
        go(gate[0], gate[1], 1.6f);
        go(in[0], in[1], 1.6f);
        go(t[0], t[1], 2);
        act("P_PUT_DOWN_STICKS", 2.4f, 0, t[0], t[1]);
        then(() -> { s.food += carrying; carrying = 0; hold(0); });
        return true;
    }

    private boolean farm() {
        Plot best = null;
        double near = 1e9;
        for (Plot p : village.plots) {
            if (p.fish || p.worker != null || p.crop == null) continue;
            double d = Math.hypot(p.x - body.x, p.z - body.z) + (p.grown >= 0.98f ? -200 : p.grown < 0.02f ? -120 : 0) + random.nextInt(40);
            if (d < near) { near = d; best = p; }
        }
        if (best == null) return false;
        Plot p = plot = best;
        p.worker = this;
        doing = "farm";
        float ox = random.nextFloat() * 6 - 3, oz = random.nextFloat() * 6 - 3;
        go(p.x + ox, p.z + oz, 0.8f).tool = p.grown >= 0.98f ? SCYTHE : 0;
        if (p.grown >= 0.98f || p.grown * Villages.RIPE > LOAD && village.needs[Villages.FOOD] > 0.8f) {
            act("P_FARMER_HARVESTING", 14.5f, SCYTHE);
            then(() -> { float got = Math.min(LOAD, p.grown * Villages.RIPE); p.grown = Math.max(0, p.grown - got / Villages.RIPE); if (p.grown > 0 && p.grown < 0.05f) p.grown = 0; carrying = got; hold(SHEAF); });
            then(() -> { plot = null; p.worker = null; });
            deliver();
        } else if (p.grown < 0.02f) {
            act("P_FARMER_TURNING_SOIL", 9.5f, 0);
            act("P_FARMER_SOWING_SEEDS", 10.2f, 0);
            then(() -> p.grown = Math.max(p.grown, 0.02f));
        } else {
            act("P_FARMER", 13.5f, 0);
            then(() -> { if (p.grown < 1) p.grown = Math.min(1, p.grown + 0.05f); });
        }
        return true;
    }

    private boolean fish() {
        Plot best = null;
        double near = 1e9;
        for (Plot p : village.plots) if (p.fish && (p.worker == null || random.nextInt(4) == 0)) { double d = Math.hypot(p.x - body.x, p.z - body.z) + random.nextInt(60); if (d < near) { near = d; best = p; } }
        if (best == null) return false;
        float[] s = best.bank == null ? best.bank = bank(best) : best.bank;
        plot = best;
        best.worker = this;
        doing = "fish";
        go(s[0], s[1], 1.5f).tool = ROD;
        act("P_FISHERMAN", 26, ROD, s[2], s[3]);
        then(() -> { carrying = 150 + random.nextInt(250); hold(BAG); if (plot != null) plot.worker = null; plot = null; });
        deliver();
        return true;
    }

    /** Where to stand to fish, and which way to face: the nearest water, or the lowest ground. */
    private float[] bank(Plot p) {
        float x = p.x, z = p.z, low = life.terrain.heightAt(x, z);
        for (int r = 2; r < 45 && low >= Terrain.SEA; r += 2) for (int k = 0; k < 24 && low >= Terrain.SEA; k++) {
            float a = p.x + (float) Math.cos(k * Math.PI / 12) * r, b = p.z + (float) Math.sin(k * Math.PI / 12) * r, h = life.terrain.heightAt(a, b);
            if (h < low - 0.05f) { low = h; x = a; z = b; }
        }
        float sx = p.x, sz = p.z;
        for (int i = 0; i <= 40; i++) {            // as near to it as stays dry
            float a = p.x + (x - p.x) * i / 40, b = p.z + (z - p.z) * i / 40;
            if (life.terrain.heightAt(a, b) < Terrain.SEA + 0.25f) break;
            sx = a;
            sz = b;
        }
        return new float[] {sx, sz, x == sx && z == sz ? x + 1 : x, z};
    }

    private boolean cut() {
        Instance t = villages.tree(village, this);
        if (t == null) return false;
        tree = t;
        doing = "wood";
        double a = Math.atan2(body.z - t.z, body.x - t.x);
        go(t.x + (float) Math.cos(a) * 1.3f, t.z + (float) Math.sin(a) * 1.3f, 0.7f).tool = AXE;
        act("P_CHOPPING_TREE", 19, AXE, t.x, t.z);
        then(() -> { carrying = -villages.cut(t, LOAD); });
        act("P_PICK_UP_STICKS", 3.3f, 0);
        then(() -> { if (carrying != 0) { hold(POLE); deliver(); } else drop(); });
        return true;
    }

    private boolean build() {
        Villages.Site s = village.site;
        if (s == null) return false;
        doing = "build";
        float r = s.round;
        double a = random.nextDouble() * 6.28;
        float x = s.x + (float) Math.cos(a) * r, z = s.z + (float) Math.sin(a) * r;
        if (s.wood < s.cost && s.wood / s.cost < s.built + 0.3f) {
            if (village.wood < 50) return false;
            store();
            act("P_PICK_UP_STICKS", 3.3f, 0, village.store.x, village.store.z);
            float[] load = new float[1];
            then(() -> { load[0] = Math.min(LOAD, village.wood); village.wood -= load[0]; if (village.yours()) villages.scene().tally.add(Tally.WOOD, load[0]); hold(POLE); });
            go(x, z, 1);
            act("P_PUT_DOWN_STICKS", 2.4f, 0, s.x, s.z);
            then(() -> { s.wood += load[0]; hold(0); });
        } else go(x, z, 1);
        boolean saw = random.nextInt(3) == 0;
        int turns = village.store != null && Math.hypot(village.store.x - s.x, village.store.z - s.z) > 150 ? 6 : 1; // having come so far, they stay to finish it
        for (int i = 0; i < turns; i++) {
            act(saw ? "P_SAW_WOOD" : "P_HAMMERING", i > 0 && (village.site != s) ? 0.1f : 12, saw ? SAW : HAMMER, s.x, s.z);
            then(() -> { if (village.site == s) village.raise(0.07f); });
        }
        return true;
    }

    private boolean tidy() {
        Instance h = villages.heap(village);
        if (h == null) return false;
        doing = "store";
        go(h.x, h.z, 1.6f);
        act("P_PICK_UP_STICKS", 3.3f, 0, h.x, h.z);
        then(() -> { carrying = villages.gather(h, LOAD); if (carrying != 0) { hold(carrying > 0 ? BAG : POLE); deliver(); } });
        return true;
    }

    private void leisure() {
        doing = "rest";
        Resident other = village.people.size() < 2 ? null : village.people.get(random.nextInt(village.people.size()));
        boolean talk = other != null && other != this && !other.indoors && !other.body.scripted && !other.body.held && Math.hypot(other.body.x - body.x, other.body.z - body.z) < 45;
        if (talk) {
            go(other.body.x + 1.1f, other.body.z, 1.2f).run = child();
            act(child() ? random.nextBoolean() ? "P_JUMP" : "P_WAITING_FOR_BALL" : woman ? "P_GOSSIP_WOMAN_1" : "P_GOSSIP_MAN", 9, 0, other.body.x, other.body.z);
        } else {
            Instance c = village.centre != null ? village.centre : village.store != null ? village.store : house != null ? house.body : body;
            double a = random.nextDouble() * 6.28, r = 13 + random.nextDouble() * 16;
            Step s = go(c.x + (float) (Math.cos(a) * r), c.z + (float) (Math.sin(a) * r), 1);
            if (child()) { s.run = random.nextBoolean(); if (!s.run) s.clip = "P_SKIP02"; }
            String[] rest = {"P_SITTING_DOWN1_SITTING", "P_AMBIENT1", "P_AMBIENT2", "P_STAND", "P_YAWN"};
            act(rest[random.nextInt(rest.length)], 6 + random.nextFloat() * 8, 0);
        }
        then(() -> bored = Math.max(0, bored - 0.25f));
    }

    // ---- doing them

    @Override void step(float dt) {
        boolean asleep = indoors && doing.equals("sleep");
        hunger += dt / (asleep ? 3000 : dancing ? 700 : 1000);
        weary = Math.max(0, Math.min(1, weary + (dancing ? dt / 500 / stamina : asleep ? -dt / 120 : worship ? 0 : -dt / 500)));
        if (!doing.equals("rest")) bored = Math.min(1, bored + dt / 900);
        float before = age;
        age += dt / (child() ? YOUTH : YEAR);
        if (before < ObjectInfo.GROWN) {
            grow();
            if (!child()) { Placement p = body.placement; p.age = age; Model m = villages.models.apply(villages.info.model(p)); if (m != null) body.model = m; if (house != null && house.grown() > house.men) { house.people.remove(this); house = null; } }
        }
        if (hunger > 1.4f && village.store != null) body.health -= dt / 240;
        if (body.health <= 0 || age > span) { if (worship && body.health <= 0 && village.shrine != null) village.shrine.died++; drop(); body.hidden = indoors = false; villages.gone(this, body.health > 0 ? Morality.OLD : cause > 0 ? cause : worship ? Morality.CHANT : Morality.STARVING); life.perish(body); return; }
        if (now == null && !next()) return;
        if (now.go) walk(dt);
        else if (now.dance) {
            if (!worship || village.shrine == null || (spent += dt) > now.seconds || hunger > 0.6f && village.shrine.food >= 20 || body.hidden) { dancing = false; now = null; }
            else dance(dt);
        }
        else {
            if (now.face != null) turn(now.face[0] - body.x, now.face[1] - body.z, 4 * dt);
            if ((spent += dt) >= now.seconds) now = null;
        }
    }

    /** Takes up the next thing. */
    private boolean next() {
        while (true) {
            if (steps.isEmpty()) choose();
            now = steps.poll();
            if (now == null) return false;
            if (now.then == null) break;
            now.then.run();
        }
        spent = stuck = 0;
        route = null;
        if (now.go) {
            patience = 30 + 2 * (float) Math.hypot(now.x - body.x, now.z - body.z); // before they give up
            if (now.tool != 0) hold(now.tool);
            boolean laden = propIs == BAG || propIs == POLE || propIs == SHEAF;
            play(now.clip != null ? now.clip : propIs == AXE || propIs == ROD || propIs == SCYTHE ? "P_CARRY_AXE" : now.run ? woman ? "P_RUN_WOMAN" : "P_RUN_MAN" : laden ? "P_CARRYING_POT" : woman ? "P_WALK_WOMAN" : "P_WALK_MAN",
                    woman ? "P_WALK_WOMAN" : "P_WALK_MAN");
            hop = scene().miracles == null ? null : scene().miracles.shortcut(body.x, body.z, now.x, now.z);
            if (hop != null) route = villages.paths().route(body.x, body.z, hop[0], hop[1], 9);
            else if (Math.hypot(now.x - body.x, now.z - body.z) > 12) route = villages.paths().route(body.x, body.z, now.x, now.z, 9);
        } else {
            hold(now.tool);
            play(now.clip, "P_STAND");
        }
        return true;
    }

    private void play(String... names) { for (String n : names) { Clip c = life.clip(body, n); if (c != null) { body.pose.play(c, 0); return; } } }

    private float[] hop;                           // through a teleport: in here, out there
    private Scene scene() { return villages.scene(); }

    private void walk(float dt) {
        if (hop != null && (route == null || route.isEmpty())) {
            float dx = hop[0] - body.x, dz = hop[1] - body.z;
            if (Math.hypot(dx, dz) > 1.2) { forward(1.9f * dt * Math.max(0.1f, 1 - turn(dx, dz, 5 * dt))); body.y = life.terrain.heightAt(body.x, body.z); if ((stuck += dt) > patience) hop = null; return; }
            scene().miracles.passed(body.x, body.z, hop[2], hop[3]);
            body.x = hop[2]; body.z = hop[3];
            body.y = life.terrain.heightAt(body.x, body.z);
            hop = null;
            stuck = 0;
            route = villages.paths().route(body.x, body.z, now.x, now.z, 9);
            return;
        }
        float[] g = route == null || route.isEmpty() ? new float[] {now.x, now.z} : route.peek();
        boolean last = route == null || route.isEmpty();
        float dx = g[0] - body.x, dz = g[1] - body.z, d = (float) Math.hypot(dx, dz);
        if (d < (last ? now.reach : 2)) { if (last) now = null; else route.poll(); return; }
        float off = turn(dx, dz, 5 * dt);
        float pace = (now.run ? 3.4f : carrying != 0 || propIs == BAG || propIs == POLE ? 1.5f : 1.9f) * (0.75f + 0.25f * body.scale);
        forward(pace * dt * Math.max(0.1f, 1 - off));
        body.y = Math.max(Terrain.SEA - 0.4f, life.terrain.heightAt(body.x, body.z));
        if ((stuck += dt) > patience) { now = null; steps.clear(); drop(); }
    }

    // ---- what is in their hand

    private void hold(int model) {
        if (model == propIs) return;
        if (prop != null) villages.remove(prop);
        prop = null;
        propIs = model;
        if (model == 0) return;
        prop = villages.tool(model, body);
    }

    /** Moves the tool with the hand. Called once the body has taken up its pose. */
    void carry() {
        if (prop == null) return;
        prop.hidden = body.hidden;
        int[] parents = body.model.bones();
        float[] w = prop.hidden || parents == null || parents.length <= TOOL ? null : body.pose.bones(parents);
        if (w == null) { prop.hidden = true; return; }
        int b = TOOL * 12;
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) prop.m[r * 3 + c] = w[b + r * 3] * body.m[c] + w[b + r * 3 + 1] * body.m[3 + c] + w[b + r * 3 + 2] * body.m[6 + c];
        float x = w[b + 9], y = w[b + 10], z = w[b + 11], s = body.scale;
        prop.x = body.x + (x * body.m[0] + y * body.m[3] + z * body.m[6]) * s;
        prop.y = body.y + (x * body.m[1] + y * body.m[4] + z * body.m[7]) * s;
        prop.z = body.z + (x * body.m[2] + y * body.m[5] + z * body.m[8]) * s;
        prop.scale = s;
        prop.light = body.light;
    }
}
