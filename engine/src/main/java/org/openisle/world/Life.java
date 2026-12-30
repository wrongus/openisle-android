package org.openisle.world;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.openisle.format.AnimationArchive;
import org.openisle.format.AnimationArchive.Clip;
import org.openisle.format.MapScript.Kind;
import org.openisle.world.Scene.Instance;

/**
 * Makes people, animals and birds move. The clips and speeds are the game's; the decisions here are our own
 * simple stand-in (stroll, graze, circle) until towns, jobs and flocks are written.
 */
public final class Life {
    // In the order of info.dat's animal table.
    private static final String[] SPECIES = {"LION", "TIGER", "WOLF", "LEOPARD", "SHEEP", "SHEEP", "TORTOISE", "HORSE", "COW", "HORSE", "PIG",
        "CROW", "DOVE", "SWALLOW", "PIGEON", "SEAGULL", "BAT"};
    private static final int FIRST_BIRD = 11;

    abstract class Actor {
        final Instance body;
        boolean indoors;                           // out of sight, but still there
        float homeX, homeZ;
        final Random random;

        Actor(Instance body) {
            this.body = body;
            homeX = body.x;
            homeZ = body.z;
            random = new Random(Float.floatToIntBits(homeX) * 31L + Float.floatToIntBits(homeZ));
        }

        abstract void step(float dt);

        /** Set down somewhere new: this is home now, after a moment to recover. */
        void settle(Clip c) { homeX = body.x; homeZ = body.z; }

        /** Turns towards a direction at a limited rate. Returns how far off it still is. */
        float turn(float dx, float dz, float rate) {
            double off = Math.IEEEremainder(Math.atan2(dx, -dz) - body.yaw, 2 * Math.PI); // models face -z
            body.yaw += (float) Math.max(-rate, Math.min(rate, off));
            return (float) Math.abs(off);
        }

        void forward(float metres) {
            body.x += Math.sin(body.yaw) * metres;
            body.z -= Math.cos(body.yaw) * metres;
        }

        Clip pick(Clip[] c) { return c[random.nextInt(c.length)]; }
    }

    /** A person or a land animal: alternates between strolling and doing something on the spot. */
    private final class Walker extends Actor {
        final Clip walk;
        final Clip[] idle;
        final float range, chance;                 // how far from home; how likely to walk next
        final List<Instance> visits;
        float goalX, goalZ, left;
        boolean walking;

        Walker(Instance body, Clip walk, Clip[] idle, float range, float chance, List<Instance> visits) {
            super(body);
            this.walk = walk;
            this.idle = idle;
            this.range = range;
            this.chance = chance;
            this.visits = visits;
            rest();
            left *= random.nextFloat();            // so nobody starts in step
            body.pose.advance(random.nextFloat() * 10);
        }

        @Override void settle(Clip c) {
            super.settle(c);
            rest();
            if (c == null) return;
            body.pose.play(c, 0);
            left = c.seconds;
        }

        void rest() {
            walking = false;
            body.pose.play(pick(idle), 0);
            left = Math.max(2, Math.round((3 + random.nextFloat() * 9) / body.pose.clip().seconds) * body.pose.clip().seconds);
        }

        void choose() {
            if (random.nextFloat() > chance) { rest(); return; }
            for (int tries = 0; tries < 6; tries++) {
                double a = random.nextDouble() * 2 * Math.PI, r = range * Math.sqrt(random.nextDouble());
                float x = homeX, z = homeZ;
                if (!visits.isEmpty() && random.nextInt(3) > 0) { // people call at buildings nearby
                    Instance v = visits.get(random.nextInt(visits.size()));
                    x = v.x;
                    z = v.z;
                    r = footprint(v) + 2 + random.nextDouble() * 3;
                }
                x += Math.cos(a) * r;
                z += Math.sin(a) * r;
                if (!open(body.x, body.z, x, z)) continue;
                goalX = x;
                goalZ = z;
                left = 60;                         // give up eventually
                walking = true;
                body.pose.play(walk, random.nextFloat() * walk.seconds);
                return;
            }
            rest();
        }

        @Override void step(float dt) {
            left -= dt;
            if (!walking) {
                if (left <= 0) choose();
                return;
            }
            float dx = goalX - body.x, dz = goalZ - body.z, d = (float) Math.sqrt(dx * dx + dz * dz);
            if (d < 0.7f || left <= 0) { rest(); return; }
            float off = turn(dx, dz, 2.5f * dt), ox = body.x, oz = body.z;
            forward(walk.speed() * body.scale * dt * Math.max(0.15f, 1 - off));
            if (!passable(ox, oz, body.x, body.z)) {
                body.x = ox;
                body.z = oz;
                rest();
                left = 0.5f + random.nextFloat();
                return;
            }
            body.y = terrain.heightAt(body.x, body.z);
        }
    }

    /** Circles above its starting point. */
    private final class Bird extends Actor {
        final Clip flap, glide;
        final float radius, height, way;
        float angle, left;

        Bird(Instance body, Clip flap, Clip glide) {
            super(body);
            this.flap = flap;
            this.glide = glide == null ? flap : glide;
            radius = 12 + random.nextFloat() * 22;
            height = body.placement.lift > 0 ? body.placement.lift + random.nextFloat() * 8 - 4 : 14 + random.nextFloat() * 14;
            way = random.nextBoolean() ? 1 : -1;
            angle = random.nextFloat() * 6.28f;
            body.pose.play(flap, 0);
            body.pose.advance(random.nextFloat() * 5);
            body.y = Math.max(Terrain.SEA, terrain.heightAt(homeX, homeZ)) + height;
        }

        @Override void step(float dt) {
            left -= dt;
            if (left <= 0) {
                body.pose.play(random.nextInt(3) == 0 ? glide : flap, 0);
                left = 2 + random.nextFloat() * 4;
            }
            float speed = Math.max(4, Math.min(12, flap.speed()));
            angle += way * speed / radius * dt;
            float x = homeX + (float) Math.cos(angle) * radius, z = homeZ + (float) Math.sin(angle) * radius;
            turn(x - body.x, z - body.z, 6);
            body.x = x;
            body.z = z;
            float want = Math.max(Terrain.SEA, terrain.heightAt(x, z)) + height + 2 * (float) Math.sin(angle * 1.7f);
            body.y += (want - body.y) * Math.min(1, dt);
        }
    }

    final Terrain terrain;
    private final AnimationArchive clips;
    private final List<Actor> actors = new ArrayList<>();
    private final List<Instance> buildings = new ArrayList<>();
    /** People and animals left still because no matching clip was found. */
    public final List<String> unmatched = new ArrayList<>();

    Life(Scene scene, AnimationArchive clips) {
        this.terrain = scene.terrain;
        this.clips = clips;
        for (Instance i : scene.instances) if (i.placement.kind == Kind.BUILDING) buildings.add(i);
        for (Instance i : scene.instances) {
            Actor a = null;
            if (i.placement.kind == Kind.VILLAGER) a = null;
            else if (i.placement.kind == Kind.ANIMAL) a = animal(i);
            else continue;
            if (a == null) { if (i.placement.kind == Kind.ANIMAL) unmatched.add(i.placement.label()); }
            else actors.add(a);
        }
        this.scene = scene;
    }

    private final Scene scene;

    /** Gives everybody something to do, once it is known which village they belong to. */
    public void settle() {
        for (Instance i : new ArrayList<>(scene.instances)) if (i.placement.kind == Kind.VILLAGER) adopt(i);
    }

    /** Whatever they were doing, a story wants them now. */
    public void interrupt(Instance i) { for (Actor a : actors) if (a.body == i) a.settle(null); }

    float hour() { return scene.hour; }

    /** The start of its movements' names, or null. */
    public String beast(Instance i) { int t = i.placement.type; return t >= 0 && t < FIRST_BIRD ? SPECIES[t] : null; }

    boolean has(Instance i) { for (Actor a : actors) if (a.body == i) return true; return false; }

    public int size() { return actors.size(); }

    /** What can happen to someone at the player's hands. */
    public enum Act { HELD, THROWN, LANDED, DEAD, DROWNING }

    private final Map<Instance, Float> dying = new HashMap<>();

    public boolean dying(Instance i) { return dying.containsKey(i); }

    /** Plays the game's animation for it, if this body has one. */
    public Clip act(Instance i, Act act) {
        List<String> names = new ArrayList<>();
        if (i.placement.kind == Kind.VILLAGER) {
            String[][] n = {{"P_THROWN"}, {"P_THROWN"}, {"P_LANDED_FROM_BACK", "P_LANDED"}, {"P_DEAD1"}, {"P_DROWNING"}};
            names.addAll(Arrays.asList(n[act.ordinal()]));
        } else if (i.placement.kind == Kind.ANIMAL && i.placement.type >= 0 && i.placement.type < SPECIES.length) {
            String[][] n = {{"IN_HAND"}, {"THROWN"}, {"LANDED_GETUPLHS", "LAND_GET_UPLHS", "GET_UP_FROM_LEFT", "LANDED_LEFT_SIDE"},
                {"DEAD_LHS", "DEADLHS", "DEAD_ON_LHS", "DEAD_ON_LEFT", "DEAD"}, {"DROWNING", "THROWN"}};
            for (String s : n[act.ordinal()]) names.add("A_" + SPECIES[i.placement.type] + "_" + s);
        }
        for (String n : names) {
            Clip c = fit(i, n);
            if (c == null) continue;
            i.pose.play(c, 0);
            return c;
        }
        return null;
    }

    /** Plays a movement by its name, if it suits them. */
    Clip act(Instance i, String name) { Clip c = fit(i, name); if (c != null) i.pose.play(c, 0); return c; }

    /** They have been moved; first they finish this. */
    void moved(Instance i, Clip first) { for (Actor a : actors) if (a.body == i) a.settle(first); i.place(); }

    /** An animal that a miracle has made. */
    public void hatch(Instance i) { Actor a = animal(i); if (a != null) actors.add(a); }

    /** Someone has been put somewhere by loading a game: that is home now. */
    public void moved(Instance i) {
        for (Actor a : actors) if (a.body == i) a.settle(null);
        i.place();
    }

    void leave(Instance i) { actors.removeIf(a -> a.body == i); }

    void add(Instance building) { buildings.add(building); }

    /** Someone new to the map starts an ordinary life. */
    public void adopt(Instance i) {
        for (Actor a : actors) if (a.body == i) { a.settle(null); return; }
        Actor a = scene.villages == null ? null : scene.villages.resident(this, i);
        if (a == null) a = person(i);
        if (a != null) actors.add(a); else unmatched.add(i.placement.label());
    }

    /** A person's animation by its number in AllMeshes.h, or by name; null if it doesn't suit their body. */
    public Clip clip(Instance i, int number) {
        Clip c = clips.clip(number);
        return c != null && i.model.fits(c.bones()) ? c : null;
    }

    public Clip clip(Instance i, String name) { return fit(i, name); }

    /** Falls down dead where they stand. */
    public void perish(Instance i) {
        i.health = 0;
        act(i, Act.DEAD);
        dying.put(i, 25f);
    }

    void landed(Instance i, boolean dead) {
        if (dead || i.health <= 0) {
            perish(i);
            return;
        }
        Clip c = act(i, Act.LANDED);
        for (Actor a : actors) if (a.body == i) a.settle(c);
    }

    void drown(Instance i) {
        i.health = 0;
        act(i, Act.DROWNING);
        dying.put(i, 6f);
    }

    public void step(float dt) {
        for (Map.Entry<Instance, Float> e : dying.entrySet()) if (e.getKey().scripted) e.getKey().pose.advance(dt); // the script sees to them
        for (Actor a : new ArrayList<>(actors)) {
            if (a.body.hidden && !a.indoors || a.body.held) continue;
            Float t = dying.get(a.body);
            if (t != null) {                       // lies there for a while, then is gone
                a.body.pose.advance(dt);
                dying.put(a.body, t - dt);
                if (t < 0) a.body.hidden = true;
                continue;
            }
            if (a.body.scripted) continue;         // a quest has them
            a.step(dt);
            a.body.pose.advance(dt);
            a.body.place();
        }
    }

    private Actor person(Instance i) {
        boolean woman = i.placement.key.endsWith("HOUSEWIFE");
        Clip walk = fit(i, woman ? "P_WALK_WOMAN" : "P_WALK_MAN");
        Clip[] idle = fits(i, "P_STAND", "P_STAND", woman ? "P_GOSSIP_WOMAN_1" : "P_GOSSIP_MAN", woman ? "P_TALK1_FEMALE" : "P_TALK1_MALE", "P_AMBIENT1", "P_AMBIENT2");
        if (walk == null || idle.length == 0) return null;
        List<Instance> near = new ArrayList<>();
        for (Instance b : buildings) if (Math.hypot(b.x - i.x, b.z - i.z) < 70) near.add(b);
        return new Walker(i, walk, idle, 18, 0.7f, near);
    }

    private Actor animal(Instance i) {
        int t = i.placement.type;
        if (t < 0 || t >= SPECIES.length) return null;
        String s = SPECIES[t];
        if (t >= FIRST_BIRD) {
            Clip flap = fit(i, s + "_FLAP"), glide = fit(i, s + "_GLIDE");
            return flap == null ? null : new Bird(i, flap, glide);
        }
        Clip walk = fit(i, "A_" + s + "_WALK");
        Clip[] idle = fits(i, "A_" + s + "_STAND", "A_" + s + "_EAT1", "A_" + s + "_EAT2", "A_" + s + "_EAT_1", "A_" + s + "_EAT_2");
        if (walk == null || idle.length == 0) return null;
        return new Walker(i, walk, idle, 14, 0.4f, new ArrayList<>());
    }

    private Clip fit(Instance i, String name) {
        Clip c = clips.clip(name);
        return c != null && i.model.fits(c.bones()) ? c : null; // never bend a body with someone else's skeleton
    }

    private Clip[] fits(Instance i, String... names) {
        List<Clip> out = new ArrayList<>();
        for (String n : names) if (fit(i, n) != null) out.add(clips.clip(n));
        return out.toArray(new Clip[0]);
    }

    private static float footprint(Instance b) { return b.model.base > 0 ? b.model.base * b.scale : Math.min(6, b.model.radius * b.scale * 0.75f); }

    /** Whether one small step is allowed: no wading, no cliffs, no walking into houses (walking out is fine). */
    boolean passable(float ax, float az, float bx, float bz) {
        float h = terrain.heightAt(bx, bz), run = (float) Math.hypot(bx - ax, bz - az);
        if (h < Terrain.SEA + 0.5f && h <= terrain.heightAt(ax, az)) return false;
        if (run > 1e-5f && (h - terrain.heightAt(ax, az)) / run > 1.1f) return false;
        for (Instance b : buildings) {
            float d = (float) Math.hypot(b.x - bx, b.z - bz);
            if (d < footprint(b) && d < Math.hypot(b.x - ax, b.z - az)) return false;
        }
        return true;
    }

    private boolean open(float ax, float az, float bx, float bz) {
        int n = Math.max(1, (int) (Math.hypot(bx - ax, bz - az) / 2));
        for (int i = 0; i < n; i++) {
            float s = i / (float) n, e = (i + 1) / (float) n;
            if (!passable(ax + (bx - ax) * s, az + (bz - az) * s, ax + (bx - ax) * e, az + (bz - az) * e)) return false;
        }
        return true;
    }
}
