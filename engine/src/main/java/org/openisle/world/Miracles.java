package org.openisle.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import org.openisle.creature.Creature;
import org.openisle.format.MapScript;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ModelArchive.Part;
import org.openisle.format.ModelArchive.Texture;
import org.openisle.format.ObjectInfo;
import org.openisle.format.ObjectInfo.Spell;
import org.openisle.world.Scene.Instance;
import org.openisle.world.Villages.Village;

/**
 * Miracles. Which there are, what they cost, how far and how long they work, the icons, the stone hands and the great
 * lights come from the game's files; who has which from its maps. How they are cast follows the game's own instructions.
 * The rest, such as what a second's rain does for a field, is ours.
 */
public final class Miracles {
    // Bodies, by their numbers in AllMeshes.h.
    private static final int CENTRE_HAND = 288, WALL_HAND = 335, CONE = 606, HEAL = 612, WEB = 634, SURFACE = 635, PULSE_IN = 640, PULSE_OUT = 641;
    private static final float CHARGE = 5;         // seconds to charge one, if the power is there
    private static final int SEEDS = 6;            // that may lie about at once
    /** Six arms at a village centre, by angle; and places along the wall of a worship site, either side of its gate. */
    private static final float[] ARMS = {25.7f, -25.7f, 77.1f, -77.1f, 128.6f, -128.6f};
    private static final float[] WALL = {2.4f, -37.2f, 6.9f, -41f, 12.1f, -42.3f, 21.9f, -38.9f, 25.4f, -36.3f, 28.2f, -32.6f};

    /** A stone hand with a miracle over it. */
    static final class Socket {
        Instance hand, icon;
        Village centre;
        Shrine wall;
        Spell spell;
        float up;
    }

    /** One that lies waiting to be used once. */
    static final class Seed { Spell spell; Instance icon, bubble; float age; }

    /** One that goes on working. */
    public static final class Lasting {
        Effects.Effect look;                       // the game's own effect for it
        Object by;                                 // whoever is answerable for it
        public Spell spell;
        public float x, y, z, r, left, age;
        Shrine from;
        Instance body, core;
        float tick, tx, tz;
        final List<Instance> made = new ArrayList<>();
        Lasting other;                             // the far end of a teleport
        boolean ending;
    }

    /** A ball of fire in the air. */
    private static final class Ball { Object by; Effects.Effect look; float x, y, z, vx, vy, vz, size, harm; int bounces; float age; }

    /** Something bright that lasts a moment: a body that grows, turns and fades. */
    private static final class Flash { Instance body; float age, life, from, to, spin, rise, bright; }

    private final Scene scene;
    private final Villages villages;
    private final ObjectInfo info;
    private final IntFunction<Model> bodies, lights;
    private final MapScript script;
    private final Map<String, Spell> book;
    public final Fires fires;
    private final List<Socket> sockets = new ArrayList<>();
    private final List<Seed> seeds = new ArrayList<>();
    public final List<Lasting> lasting = new ArrayList<>();
    private final List<Ball> balls = new ArrayList<>();
    private final List<Flash> flashes = new ArrayList<>();
    private final List<Object[]> later = new ArrayList<>(); // what is still to happen, and when
    private float look, clock, wasHour = -1;

    // What is being charged, and what is in the hand.
    private Spell charging;
    private Shrine source;
    private float charge, starved;
    private Spell held;
    private Shrine heldFrom;
    private float fuel;                            // how much of it is left, 0 to 1
    private Instance orb;
    private Spell last;
    private Lasting first;                         // one end of a teleport, waiting for the other
    /** What the spirits should say about it, by the name of their words; or null. Cleared when read. */
    private String word;
    /** The player's colour, as 0xRRGGBB. */
    private final int own;

    public Miracles(Scene scene, MapScript script, ObjectInfo info, IntFunction<Model> bodies, IntFunction<Model> lights, int own) {
        this.own = own & 0xFFFFFF;
        this.scene = scene;
        this.villages = scene.villages;
        this.script = script;
        this.info = info;
        this.bodies = bodies;
        this.lights = lights;
        book = info.spells();
        fires = new Fires(scene, villages);
        Placement burnt = new Placement(Kind.TREE, "CREATE_DEAD_TREE", "", 0, 0);
        burnt.type = info.tree("Burnt");
        fires.cinder = burnt.type < 0 ? null : bodies.apply(info.model(burnt));
        for (Village v : villages.all) if (v.centre != null) sockets(v, null, spells(v));
    }

    // ---- which there are

    public Map<String, Spell> book() { return book; }

    /** The miracles of a village, by map; the plain kind of each. */
    public List<Spell> spells(Village v) {
        List<Spell> l = new ArrayList<>();
        for (String s : script.spells.getOrDefault(v.id, new ArrayList<>())) {
            Spell a = book.get(s), b = a == null ? null : book.get(a.base);
            if (b != null && !l.contains(b)) l.add(b);
        }
        return l;
    }

    public List<Spell> spells(Shrine s) {
        List<Spell> l = new ArrayList<>();
        for (Village v : s.from) for (Spell a : spells(v)) if (!l.contains(a)) l.add(a);
        return l;
    }

    /** Every miracle the player's worship sites offer. */
    public List<Spell> offered() {
        List<Spell> l = new ArrayList<>();
        for (Shrine s : villages.shrines) if (s.done && s.owner.equals("PLAYER_ONE")) for (Spell a : spells(s)) if (!l.contains(a)) l.add(a);
        return l;
    }

    /** A stronger kind of this that the player's villages have, or null. */
    public Spell stronger(Spell s) {
        Spell best = null;
        for (Village v : villages.all) if (v.yours() && v.shrine != null && v.shrine.done) for (String n : script.spells.getOrDefault(v.id, new ArrayList<>())) {
            Spell a = book.get(n);
            if (a != null && a.base.equals(s.base) && a.level > s.level && (best == null || a.level < best.level)) best = a;
        }
        return best;
    }

    private void sockets(Village v, Shrine s, List<Spell> l) {
        for (int i = 0; i < Math.min(6, l.size()); i++) {
            Socket k = new Socket();
            k.centre = v;
            k.wall = s;
            k.spell = l.get(i);
            if (v != null) {
                double a = Math.toRadians(ARMS[i]);
                k.hand = villages.inside(v.centre, CENTRE_HAND, "FLAG", (float) Math.sin(a) * 11.1f, (float) Math.cos(a) * 11.1f, (float) (Math.PI - a));
                if (k.hand != null) k.hand.y = v.centre.y + 2.7f * v.centre.scale;
                k.up = 2.9f;
            } else {
                int at = new int[] {2, 3, 1, 4, 0, 5}[i];
                float[] p = s.at(WALL[at * 2], WALL[at * 2 + 1]);
                k.hand = s.piece(bodies.apply(WALL_HAND), p[0], p[1], (float) Math.atan2(p[0] - s.temple.x, s.temple.z - p[1]), 0);
                if (k.hand != null) k.hand.y = s.ground + 3.4f;
                k.up = 8.2f;
            }
            if (k.hand == null) continue;
            k.icon = icon(k.spell, "CREATE_SPELL_ICON", k.hand.x, k.hand.z, v != null ? 0.42f : 0.95f);
            sockets.add(k);
        }
    }

    private Instance icon(Spell s, String command, float x, float z, float size) {
        Model m = body(s);
        Placement p = new Placement(Kind.OBJECT, command, s.name, x, z);
        p.scale = size * (made(s) ? 1 : s.size) * (m.radius > 0 ? 2.6f / m.radius : 1);
        Instance i = villages.add(m, p, 0);
        i.light = 1;
        return i;
    }

    /** Whether its symbol is made of sparks, not a body: pictures of the game show a ball of flame, a puff of cloud and a swirl. */
    private static boolean made(Spell s) { return s.base.equals("WATER") || s.base.equals("TELEPORT") || s.base.equals("FIRE"); }

    private final Map<String, Model> symbols = new java.util.HashMap<>();

    /** What stands for a miracle. */
    public Model body(Spell s) {
        return symbols.computeIfAbsent(s.base, b -> {
            Model m = made(s) ? null : bodies.apply(s.icon), out = new Model();
            out.radius = 2.6f;
            out.height = 2.4f;
            if (b.equals("TELEPORT")) return swirl(true);
            if (m == null) return out;             // its sparks are all there is to see
            if (!b.equals("SHIELD")) return m;
            out.parts.addAll(m.parts);             // the spiritual shield has a bubble of its own round it
            out.radius = m.radius;
            out.height = m.height;
            Part ball = rainbow(false).parts.get(0);
            float[] to = ball.pos.clone();
            for (int i = 0; i < to.length; i++) to[i] = to[i] * 1.75f + (i % 3 == 1 ? 1.25f : 0);
            out.parts.add(ball.moved(to));
            return out;
        });
    }

    /** The sparks of those symbols that are made of them. */
    private void glow(Instance i, float dt) {
        if (i == null || i.hidden || i.held && !i.placement.command.endsWith("HELD")) return;
        boolean fire = i.placement.key.startsWith("FIRE"), water = i.placement.key.startsWith("WATER");
        if (!fire && !water) return;
        float r = i.scale * 0.55f;
        for (float n = dt * (fire ? 34 : 16); n > 0 && (n >= 1 || Sparks.any() < n); n--) {
            float x = i.x + Sparks.about(r), y = i.y + 1.1f * i.scale + Sparks.about(r), z = i.z + Sparks.about(r);
            if (fire) scene.sparks.add(Sparks.Kind.FLAME, x, y, z, i.scale * (0.6f + 0.4f * Sparks.any()), 0.4f, 0xFF8A2A, 0.8f).moving(0, i.scale * 0.8f, 0).bright();
            else scene.sparks.add(Sparks.Kind.SMOKE, x, y, z, i.scale * (0.75f + 0.3f * Sparks.any()), 0.9f, 0xD2DDF6, 0.7f);
        }
    }

    // ---- bodies the game's own are bent into

    private final Model[] swirls = new Model[2];
    private Model dome, ball;

    /** The game's shallow swirl, flat or stood on edge. */
    private Model swirl(boolean up) {
        int k = up ? 1 : 0;
        if (swirls[k] != null) return swirls[k];
        Model cap = lights.apply(SURFACE), m = new Model();
        m.radius = up ? 2.6f : 1;
        m.height = up ? 2.4f : 0.3f;
        if (cap != null) for (Part p : cap.parts) {
            float[] to = p.pos.clone();
            for (int i = 0; i < to.length; i += 3) {
                float x = p.pos[i] / cap.radius, z = p.pos[i + 2] / cap.radius;
                to[i] = up ? x * 1.2f : x; to[i + 1] = up ? 1.2f + z * 1.2f : 0; to[i + 2] = up ? 0 : z;
            }
            Part q = p.moved(to);
            q.texture = pale(p.texture, 0.55f, 0);
            m.parts.add(q);
        }
        return swirls[k] = m;
    }

    /** A paler copy of one of the game's skins; solid: how solid all of it is, or 0 to leave that as it was. */
    private static Texture pale(Texture t, float by, int solid) {
        if (t == null) return null;
        int[] a = t.mips[0].clone();
        for (int i = 0; i < a.length; i++) {
            int c = a[i], out = 0;
            for (int k = 0; k < 24; k += 8) { int v = c >> k & 255; out |= (int) (v + (255 - v) * by) << k; }
            a[i] = out | (solid > 0 ? solid << 24 : Math.min(255, (c >>> 24) * 3) << 24);
        }
        return new Texture(t.size, a);
    }

    /** The game's rainbow skin, bent round a ball or half of one. The game's own body for it is only a shallow cap. */
    private Model rainbow(boolean half) {
        Model m = half ? dome : ball;
        if (m != null) return m;
        Model cap = lights.apply(SURFACE);
        if (cap == null) return new Model();
        Part p = cap.parts.get(0);
        float top = -1e9f, wide = 0, cu = 0.5f, cv = 0.5f, reach = 0;
        for (int i = 0; i < p.pos.length / 3; i++) if (p.pos[i * 3 + 1] > top) { top = p.pos[i * 3 + 1]; cu = p.uv[i * 2]; cv = p.uv[i * 2 + 1]; }
        for (int i = 0; i < p.uv.length / 2; i++) reach = Math.max(reach, (float) Math.hypot(p.uv[i * 2] - cu, p.uv[i * 2 + 1] - cv));
        m = new Model();
        Part q = sphere(new float[] {0, 0, 0, 1}, half ? 28 : 18, half ? 10 : 12, half ? p.texture : pale(p.texture, 0.4f, 125), p.colour, half ? 0.5f : 1);
        for (int i = 0; i < q.pos.length / 3; i++) {
            float x = q.pos[i * 3], y = q.pos[i * 3 + 1], z = q.pos[i * 3 + 2], down = (float) (Math.acos(Math.max(-1, Math.min(1, y))) / (half ? Math.PI / 2 : Math.PI)), l = Math.max(1e-3f, (float) Math.hypot(x, z));
            q.uv[i * 2] = cu + x / l * down * reach * 0.97f;
            q.uv[i * 2 + 1] = cv + z / l * down * reach * 0.97f;
        }
        q.blend = q.light = true;
        m.parts.add(q);
        m.radius = 1;
        m.height = 1;
        if (half) dome = m; else ball = m;
        return m;
    }

    /** share: how much of the way from the top to the bottom. */
    private static Part sphere(float[] at, int round, int down, Texture t, int colour, float share) {
        Part q = new Part();
        q.detail = Part.NEAR | Part.MIDDLE | Part.FAR;
        q.colour = colour;
        q.texture = t;
        int n = (round + 1) * (down + 1);
        q.pos = new float[n * 3];
        q.normal = new float[n * 3];
        q.uv = new float[n * 2];
        q.index = new int[round * down * 6];
        for (int j = 0, k = 0, e = 0; j <= down; j++) for (int i = 0; i <= round; i++, k++) {
            double a = 2 * Math.PI * i / round, b = Math.PI * share * j / down;
            float x = (float) (Math.sin(b) * Math.cos(a)), y = (float) Math.cos(b), z = (float) (Math.sin(b) * Math.sin(a));
            q.normal[k * 3] = x; q.normal[k * 3 + 1] = y; q.normal[k * 3 + 2] = z;
            q.pos[k * 3] = at[0] + x * at[3]; q.pos[k * 3 + 1] = at[1] + y * at[3]; q.pos[k * 3 + 2] = at[2] + z * at[3];
            if (i == round || j == down) continue;
            for (int v : new int[] {k, k + 1, k + round + 1, k + 1, k + round + 2, k + round + 1}) q.index[e++] = v;
        }
        return q;
    }

    // ---- charging

    public Spell charging() { return charging; }
    /** How far along, 0 to 1. */
    public float charged() { return charging == null ? 0 : charge / charging.cost; }
    public Spell held() { return held; }
    public float fuel() { return fuel; }
    public Spell last() { return last; }
    public String word() { String w = word; word = null; return w; }

    /** The miracle whose icon this is, or null. */
    public Spell icon(Instance i) {
        for (Socket s : sockets) if (s.icon == i || s.hand == i) return s.spell;
        for (Seed s : seeds) if (s.icon == i) return s.spell;
        for (Lasting l : lasting) if (l.core == i) return l.spell;
        return null;
    }

    /** Whether the player may use the icon: it is on one of their own hands. */
    private boolean mine(Instance i) {
        for (Socket s : sockets) if (s.icon == i || s.hand == i) return s.wall != null ? s.wall.owner.equals("PLAYER_ONE") : s.centre.yours();
        return false;
    }

    /** The player has touched an icon on a stone hand. */
    public void touch(Instance i) {
        Spell s = icon(i);
        if (s == null || !mine(i)) return;
        scene.ear.heard("spellclick", i, 1);
        if (charging != null && charging.base.equals(s.base)) { cancel(); return; } // again: never mind
        if (held != null && held.base.equals(s.base)) { stow(); return; }           // put back where it came from
        begin(s);
    }

    /** Starts charging, at a worship site that has it. False if none does. */
    public boolean begin(Spell s) {
        Shrine best = null;
        for (Shrine h : villages.shrines) if (h.done && h.owner.equals("PLAYER_ONE") && spells(h).contains(book.get(s.base)) && (best == null || h.stored > best.stored)) best = h;
        if (best == null) { word = "RANDOM_ADVISOR_75"; return false; }
        cancel();
        if (best.stored < 1 && best.people() == 0) { word = Math.random() < 0.5 ? "RANDOM_ADVISOR_74" : "RANDOM_ADVISOR_75"; fail(best); return false; }
        stow();
        charging = s;
        source = best;
        charge = starved = 0;
        return true;
    }

    /** Turns the miracle in the hand into the stronger kind, by charging it further. */
    public boolean strengthen() {
        Spell s = held == null || heldFrom == null || fuel < 1 ? null : stronger(held);
        if (s == null) return false;
        charging = s;
        source = heldFrom;
        charge = held.cost;
        starved = 0;
        empty();
        return true;
    }

    /** Gives back what has been charged so far. */
    public void cancel() {
        if (charging == null) return;
        source.stored += charge;
        charging = null;
        charge = 0;
    }

    private void fail(Shrine s) { scene.ear.heard("spellfail", s.altar == null ? scene.temple : s.altar, 1); }

    /** Whatever is in the hand goes back: its power to the worship site, or a seed to the ground. */
    public void stow() {
        if (first != null && held != null && held.base.equals("TELEPORT")) { end(first); first = null; }
        if (held == null) return;
        if (heldFrom != null) heldFrom.stored += held.cost * fuel;
        else if (fuel > 0.98f && orb != null) seed(held, orb.x, orb.z);
        scene.ear.heard("spellpop", orb, 1);
        empty();
    }

    /** What the game shows in the hand for each miracle; the rest keep their icon. */
    private String shown(Spell s) {
        switch (s.base) {
            case "WATER": return s.level > 0 ? "WaterInHandPU1" : "WaterInHand";
            case "FIRE": return "FireBallInHand";
            case "LIGHTNING_BOLT": return "LightningBoltInHand";
            case "STORM": return "LightningStormInHand";
            case "HEAL": return "HealChakraInHand";
            case "SHIELD": return "DefenseSphereInHand";
            case "TELEPORT": return "TeleportInHand";
            default: return null;
        }
    }
    private static final float HAND = 0.5f;        // how big such things are in our hand
    private Effects.Effect inHand, falling;        // what is in the hand, and what is falling from it

    private void empty() {
        if (inHand != null) inHand.close();
        inHand = null;
        if (falling != null) falling.close();
        falling = null;
        held = null;
        heldFrom = null;
        pressed = false;
        if (orb != null) villages.remove(orb);
        orb = null;
    }

    /** Puts a miracle in the hand, ready to cast. */
    public void take(Spell s, Shrine from, float how) {
        stow();
        held = s;
        heldFrom = from;
        fuel = how;
        orb = icon(s, "CREATE_SPELL_HELD", hx, hz, 0.5f);
        orb.fixed = true;
        inHand = shown(s) == null ? null : scene.effects.start(shown(s), hx, hy, hz, HAND);
        orb.hidden = inHand != null;
        scene.ear.heard("spellready", orb, 1);
        for (int i = 0; i < 26; i++) scene.sparks.add(Sparks.Kind.STAR, hx, hy, hz, 0.35f, 0.9f, 0xFFF0B0, 1).moving(Sparks.about(5), Sparks.about(5) + 1, Sparks.about(5)).bright();
    }

    private void charging(float dt) {
        if (charging == null) return;
        float want = Math.min(charging.cost - charge, Math.max(2500, charging.cost) / CHARGE * dt), got = Math.min(want, source.stored);
        source.stored -= got;
        charge += got;
        starved = got < want * 0.5f ? starved + dt : 0;
        if (starved > 2 && source.power <= 0) {    // nobody to give any more
            word = "RANDOM_ADVISOR_75";
            fail(source);
            cancel();
            return;
        }
        // Rings of light run from the site's hand to the player's.
        for (Socket s : sockets) if (s.wall == source && s.spell.base.equals(charging.base) && s.icon != null && (look2 -= dt) < 0) {
            look2 = 0.05f;
            float t = clock * 1.3f % 1, r = 1.6f;
            for (int i = 0; i < 3; i++) {
                double a = clock * 6 + i * 2.1;
                scene.sparks.add(Sparks.Kind.DOT, s.icon.x + (float) Math.cos(a) * r, s.icon.y + 1 + t * 3, s.icon.z + (float) Math.sin(a) * r, 0.35f, 0.9f, own, 0.9f).moving(0, 3, 0).bright();
            }
        }
        for (int i = 0; i < 2; i++) {
            double a = clock * 7 + i * Math.PI;
            float r = 0.6f + 1.6f * (1 - charged());
            scene.sparks.add(Sparks.Kind.DOT, hx + (float) Math.cos(a) * r, hy + 1.2f, hz + (float) Math.sin(a) * r, 0.16f, 0.45f, own, 0.9f).bright();
        }
        if (charge >= charging.cost - 0.5f) { Spell s = charging; Shrine f = source; charging = null; charge = 0; take(s, f, 1); }
    }
    private float look2;

    // ---- the hand

    private float hx, hy, hz;
    private float[] under = {0, 0, 0};             // the ground beneath it
    private boolean pressed;
    private float held_, shot;
    private final List<float[]> path = new ArrayList<>();

    /** Where the player's hand is, and the ground it is over. */
    public void hand(float x, float y, float z, float[] ground) {
        hx = x; hy = y; hz = z;
        under = ground;
        if (orb == null) return;
        orb.x = x;
        orb.z = z;
        orb.y = y - Math.min(2.2f, orb.model.height * orb.scale) * 0.8f + 0.08f * (float) Math.sin(clock * 2.2f);
        orb.yaw = clock * 1.4f;
        orb.place();
        if (inHand != null) { inHand.at(x, y - 0.5f, z); return; }
        if (Sparks.any() < 0.25f) scene.sparks.add(Sparks.Kind.STAR, x + Sparks.about(1), y - 0.6f + Sparks.about(1), z + Sparks.about(1), 0.2f, 0.6f, 0xFFE9A8, 0.9f).bright();
    }

    /** The largest circle a miracle can be drawn with. */
    private float widest() { return Math.max(8, held.radius) * 1.25f; }

    public boolean circles() { return held != null && (held.base.equals("STORM") || held.base.endsWith("SHIELD")); }
    private boolean pours() { return held.base.equals("FOOD") || held.base.equals("WOOD") || held.base.equals("WATER") || held.base.equals("LIGHTNING_BOLT"); }

    /** The hand has no power left where it is: whatever it was doing stops, but the miracle stays in it. */
    public void lose() { pressed = false; path.clear(); if (falling != null) falling.close(); falling = null; }

    public void press() {
        if (held == null) return;
        pressed = true;
        held_ = shot = 0;
        path.clear();
    }

    /** While the button is down. */
    private void casting(float dt) {
        if (!pressed || held == null) return;
        held_ += dt;
        if (circles()) {
            float[] q = path.isEmpty() ? null : path.get(path.size() - 1);
            if (q == null || Math.hypot(q[0] - under[0], q[1] - under[2]) > 0.6) {
                if (q != null) for (int i = 0; i < 5; i++) { float k = i / 5f; mark(q[0] + (under[0] - q[0]) * k, q[1] + (under[2] - q[1]) * k); }
                path.add(new float[] {under[0], under[2]});
            }
            return;
        }
        if (!pours()) return;
        float lasts = held.base.equals("FOOD") ? 3.2f : held.base.equals("WOOD") ? 4 : Math.max(2, held.lasts), used = Math.min(fuel, dt / lasts);
        fuel -= used;
        if (falling == null && !held.base.equals("LIGHTNING_BOLT")) falling = scene.effects.start(held.base.equals("FOOD") ? "Food" : held.base.equals("WOOD") ? "Wood" : held.level > 0 ? "WaterPU1" : "Water", hx, hy, hz, 1);
        if (falling != null) falling.at(hx, held.base.equals("WATER") ? under[1] + 14 : hy - 0.4f, hz);
        villages.bare = falling != null;
        switch (held.base) {
            case "FOOD": villages.pour(true, hx, hy - 0.4f, hz, used * (held.level > 0 ? 1400 : 704)); break;
            case "WOOD": villages.pour(false, hx, hy - 0.4f, hz, used * 1660); break;
            case "WATER": rain(under[0], under[2], 7, hy, dt, 60, true); shot -= dt; if (shot < 0) { shot = 0.9f; scene.ear.heard("water", orb, 1); }
                villages.water(under[0], under[2], 7, dt * (held.level > 0 ? 260 : 150));
                fires.douse(under[0], under[2], 7, dt * 9);
                sprout(under[0], under[2], dt * (held.level > 0 ? 0.1f : 0.25f));
                break;
            default: if ((shot -= dt) < 0) { shot = 0.11f; bolt(); }
        }
        villages.bare = false;
        if (fuel <= 0.001f) { awe(held, under[0], under[2], 1); spent(); }
    }

    /** Those who see a miracle think the more of whoever sent it. */
    private void awe(Spell s, float x, float z, float much) {
        scene.morals.shown(s.base.equals("FOOD") ? Morality.FOOD : s.base.equals("WOOD") ? Morality.WOOD : s.base.endsWith("SHIELD") ? Morality.SHIELD : s.evil ? Morality.FLEE_SPELL : Morality.NICE_SPELL, x, z);
        if (villages.influence == null) return;
        villages.influence.impress(s.base, s.awe * much, x, z, 60);
    }

    private void mark(float x, float z) {
        float y = scene.terrain.heightAt(x, z) + 0.3f;
        scene.sparks.add(Sparks.Kind.DOT, x, y, z, 0.5f, 1.8f, 0xFF7A35, 0.8f).bright();
        if (Sparks.any() < 0.5f) scene.sparks.add(Sparks.Kind.DOT, x, y, z, 0.14f, 1.1f, 0xFFD27A, 0.9f).moving(0, 1.5f + Sparks.any() * 2, 0).bright();
    }

    private void spent() { last = held; if (held != null) { scene.tally.cast(held); scene.deed(held.base, under[0], under[2]); } empty(); }

    /** The button is up again; the hand was moving like this. over: a creature under it, or null. */
    public void release(float vx, float vy, float vz, Creature over) { scene.morals.by(Morality.PLAYER, () -> let(vx, vy, vz, over)); }
    private void let(float vx, float vy, float vz, Creature over) {
        if (!pressed || held == null) return;
        pressed = false;
        if (falling != null) falling.close();
        falling = null;
        float x = under[0], z = under[2];
        Spell s = held;
        if (s.creature()) {
            if (over == null) return;              // it needs somebody to work on
            if (bless(over, s)) spent(); else fail(null, x, z);
            return;
        }
        if (circles()) {
            float[] c = circle();
            if (c == null || c[2] > widest()) { scene.ear.heard("spellfail", orb, 1); return; } // it stays in the hand
            Shrine f = heldFrom;
            spent();
            awe(s, c[0], c[1], 1);
            start(s, c[0], c[1], c[2], f);
            return;
        }
        if (pours()) return;
        Shrine f = heldFrom;
        if (!s.base.equals("TELEPORT") || first != null) awe(s, x + vx, z + vz, 1); // a ball of fire is seen where it goes
        switch (s.base) {
            case "FIRE": throwFire(s, hx, hy, hz, vx, vy, vz); break;
            case "TELEPORT": {
                Lasting l = start(s, x, z, 2.6f, f);
                if (first == null) { first = l; fuel = 0.5f; return; }
                l.other = first;
                first.other = l;
                first = null;
                break;
            }
            default: work(s, x, z, f); break;
        }
        spent();
    }

    private void fail(Shrine s, float x, float z) { scene.ear.heard("spellfail", orb, 1); }

    /** The circle that was drawn: middle and size; or null if it wasn't one. */
    private float[] circle() {
        if (path.size() < 6) return null;
        float x = 0, z = 0, r = 0, turn = 0, all = 0;
        for (float[] p : path) { x += p[0]; z += p[1]; }
        x /= path.size(); z /= path.size();
        for (float[] p : path) r += Math.hypot(p[0] - x, p[1] - z);
        r /= path.size();
        for (int i = 1; i < path.size(); i++) {
            float[] a = path.get(i - 1), b = path.get(i);
            turn += (float) Math.IEEEremainder(Math.atan2(b[1] - z, b[0] - x) - Math.atan2(a[1] - z, a[0] - x), 2 * Math.PI);
        }
        return Math.abs(turn) < 4.4f || r < 3 ? null : new float[] {x, z, r}; // three quarters of the way round will do
    }

    /** Miracles that happen at once where they are asked for. */
    private void work(Spell s, float x, float z, Shrine from) {
        switch (s.base) {
            case "HEAL": heal(s, x, z); break;
            case "BEAM_EXPLOSION": blast(s, x, z); break;
            case "NATURE": case "FLYING_FLOCK": case "GROUND_FLOCK": start(s, x, z, s.base.equals("NATURE") ? 14 : 12, from); break;
            default: break;
        }
    }

    /** A creature's miracle, sent from here to there. */
    public void send(Spell s, float x, float y, float z, float tx, float tz, Creature by) { scene.morals.by(by, () -> sent(s, x, y, z, tx, tz, by)); }
    private void sent(Spell s, float x, float y, float z, float tx, float tz, Creature by) {
        Spell was = last;
        if (s.base.equals("FIRE")) {
            float dx = tx - x, dz = tz - z, d = Math.max(1, (float) Math.hypot(dx, dz)), v = Math.max(9, Math.min(34, d * 0.75f));
            awe(s, tx, tz, 1);
            throwFire(s, x, y, z, dx / d * v, 0, dz / d * v);
        } else if (s.base.equals("LIGHTNING_BOLT")) {
            awe(s, tx, tz, 1);
            for (int i = 0; i < 8; i++) strike(tx + Sparks.about(8), tz + Sparks.about(8), s.damage, i * 0.2f);
        } else cast(s, tx, tz, by);
        last = was;                                // the player's own last one is what is asked for again
    }

    /** A miracle done all at once, as a creature does with a seed it is given. */
    public void cast(Spell s, float x, float z, Creature by) { scene.morals.by(by == null ? scene.morals.doer : by, () -> done(s, x, z, by)); }
    private void done(Spell s, float x, float z, Creature by) {
        float y = scene.terrain.heightAt(x, z) + 8;
        last = s;
        if (by == null) scene.tally.cast(s);
        awe(s, x, z, 1);
        switch (s.base) {
            case "FOOD": villages.pour(true, x, y, z, s.level > 0 ? 1400 : 704); break;
            case "WOOD": villages.pour(false, x, y, z, 1660); break;
            case "WATER": Lasting w = start(s, x, z, 9, null); w.left = 6; break;
            case "FIRE": { double a = Math.random() * 6.28; throwFire(s, x, y, z, (float) Math.cos(a) * 14, 4, (float) Math.sin(a) * 14); break; }
            case "LIGHTNING_BOLT": for (int i = 0; i < 10; i++) { double a = Math.random() * 6.28; float r = 8 + Sparks.any() * 14; strike(x + (float) Math.cos(a) * r, z + (float) Math.sin(a) * r, s.damage, i * 0.25f); } break;
            case "STORM": case "SHIELD": case "PHYSICAL_SHIELD": start(s, x, z, Math.max(10, s.radius), null); break;
            case "TELEPORT": break;
            default: if (s.creature()) { if (by != null) bless(by, s); } else work(s, x, z, null);
        }
    }

    // ---- what they do

    /** One creature works a miracle on another. */
    public void charm(Creature c, Spell s, Creature by) { scene.morals.by(by, () -> { awe(s, c.body.x, c.body.z, 1); bless(c, s); }); }

    private boolean bless(Creature c, Spell s) {
        boolean ok = c.enchant(s.base.substring(15), s.lasts);
        for (int i = 0; i < 60; i++) { double a = Math.random() * 6.28; float r = c.height() * 0.35f; scene.sparks.add(Sparks.Kind.STAR, c.body.x + (float) Math.cos(a) * r, c.body.y + Sparks.any() * c.height(), c.body.z + (float) Math.sin(a) * r, 0.4f, 1.5f, s.evil ? 0xC05CFF : 0xFFE27A, 1).moving(0, 1.5f, 0).bright(); }
        scene.ear.heard(ok ? "spellready" : "spellfail", c.body, 1);
        return ok;
    }

    private void flash(int light, float x, float y, float z, float from, float to, float life, float spin, float rise) {
        Model m = lights.apply(light);
        if (m == null) return;
        Placement p = new Placement(Kind.OBJECT, "CREATE_TOOL", "", x, z);
        p.scale = from;
        Flash f = new Flash();
        f.body = villages.add(m, p, 0);
        f.body.y = y;
        f.body.fixed = true;
        f.body.light = 1;
        f.life = life; f.from = from; f.to = to; f.spin = spin; f.rise = rise;
        flashes.add(f);
    }

    private void heal(Spell s, float x, float z) {
        float r = Math.max(10, s.radius) * (s.level > 0 ? 1.8f : 1), y = scene.terrain.heightAt(x, z);
        Effects.Effect e = scene.effects.start(s.level > 0 ? "HealChakraPU" : "HealChakra", x, y, z, r);
        if (e != null) {
            for (Instance i : scene.instances) if (!i.hidden && i.health > 0 && (i.placement.kind == Kind.VILLAGER || i.placement.kind == Kind.ANIMAL) && Math.hypot(i.x - x, i.z - z) < r && e.targets.size() < 60) e.targets.add(i);
            for (Creature c : scene.creatures) if (Math.hypot(c.body.x - x, c.body.z - z) < r) e.targets.add(c.body);
            after(1, e::close);
        } else flash(HEAL, x, y + 0.2f, z, r / 131 * 0.3f, r / 131, 2.6f, 1.1f, 0);
        if (e == null) flash(PULSE_OUT, x, y + 0.6f, z, 0.1f, r / 5, 1.2f, 0, 0);
        if (e == null) for (int i = 0; i < 140; i++) { double a = Math.random() * 6.28; float q = (float) Math.sqrt(Math.random()) * r, px = x + (float) Math.cos(a) * q, pz = z + (float) Math.sin(a) * q; scene.sparks.add(Sparks.Kind.STAR, px, scene.terrain.heightAt(px, pz) + 0.3f, pz, 0.3f, 1.2f + Sparks.any() * 1.6f, 0xFFF6C0, 1).moving(0, 1 + Sparks.any() * 3, 0).bright(); }
        villages.heal(x, z, r);
        for (Instance i : scene.instances) if (i.placement.kind == Kind.ANIMAL && i.health > 0 && Math.hypot(i.x - x, i.z - z) < r) { scene.morals.effect(Morality.HEAL, i, 1 - i.health); i.health = 1; }
        scene.ear.heard("heal", at(x, z), 1);
    }

    private void blast(Spell s, float x, float z) {
        float y = scene.terrain.heightAt(x, z), r = 18 + 9 * s.level;
        scene.ear.heard("plasma", at(x, z), 1);
        Effects.Effect e = scene.effects.start("BeamExplosionFX", x, y, z, 1);
        if (e != null) after(3, e::close);
        else for (int i = 0; i < 30; i++) { float t = i * 0.04f; after(t, () -> { scene.sparks.line(x, y, z, x, y + 260, z, 0.4f + Sparks.any() * 2.2f, 0.12f, 0xFFD890, 0.8f).bright(); }); }
        after(1.1f, () -> {
            if (e == null) { flash(CONE, x, y, z, 0.3f, r / 11, 1.5f, 0.4f, 0); flash(CONE, x, y, z, 0.2f, r / 16, 1.1f, -0.6f, 0); flash(PULSE_OUT, x, y + 1, z, 0.5f, r / 2.6f, 1.3f, 0, 0); }
            for (int i = 0; i < (e == null ? 220 : 60); i++) { double a = Math.random() * 6.28, b = Math.random(); float v = 12 + 22 * Sparks.any(); scene.sparks.add(i % 3 == 0 ? Sparks.Kind.SMOKE : Sparks.Kind.FLAME, x, y + 1.5f, z, 1.6f + Sparks.any() * 2, 0.8f + Sparks.any(), i % 3 == 0 ? 0x4A3E36 : 0xFF8A2A, 0.9f).moving((float) Math.cos(a) * v, (float) b * 18, (float) Math.sin(a) * v).growing(2); if (i % 3 != 0) scene.sparks.all.get(scene.sparks.all.size() - 1).bright(); }
            scene.ear.heard("blast", at(x, z), 1);
            for (Instance i : new ArrayList<>(scene.instances)) {
                double d = Math.hypot(i.x - x, i.z - z);
                if (d > r || i.hidden || i.held || i.fixed) continue;
                float k = 1 - (float) d / r, out = 8 + 24 * k, ux = (float) ((i.x - x) / Math.max(0.5, d)), uz = (float) ((i.z - z) / Math.max(0.5, d));
                if (i.placement.command.equals("CREATE_ABODE")) { villages.hurt(i, (0.35f + k) * (s.level > 0 ? 2 : 1)); fires.catches(i, 14); continue; }
                if (i.scripted || i.placement.kind == Kind.BUILDING || i.placement.kind == Kind.CREATURE) continue;
                boolean light = i.placement.kind != Kind.TREE && i.model.radius * i.scale < 5 && !i.placement.command.equals("CREATE_STREAM") && !i.placement.command.equals("CREATE_NEW_FEATURE");
                if (i.placement.kind == Kind.TREE) { if (k > 0.55f && i.placement.command.equals("CREATE_NEW_TREE")) scene.flights.launch(i, ux * out, out * 0.7f, uz * out); else fires.catches(i, 14); }
                else if (light && i.placement.kind != Kind.OBJECT || light && i.placement.type > 1) scene.flights.launch(i, ux * out, out * 0.8f, uz * out);
            }
            fires.ground(x, z, r * 0.4f, 9);
        });
    }

    private Instance spot;
    /** A place, for sounds. */
    private Instance at(float x, float z) {
        if (spot == null) spot = new Instance(new Model(), new Placement(Kind.OBJECT, "", "", x, z), 0, 1);
        spot.x = x; spot.z = z; spot.y = scene.terrain.heightAt(x, z);
        return spot;
    }

    private void after(float seconds, Runnable r) { Object who = scene.morals.doer; later.add(new Object[] {clock + seconds, (Runnable) () -> scene.morals.by(who, r)}); }

    // Fire.

    private void throwFire(Spell s, float x, float y, float z, float vx, float vy, float vz) {
        int n = s.level == 0 ? 1 : s.level == 1 ? 3 : 8; // as players have counted them
        float v = (float) Math.hypot(vx, vz), k = v > 60 ? 60 / v : 1;
        for (int i = 0; i < n; i++) {
            Ball b = new Ball();
            b.by = scene.morals.doer;
            b.x = x + (i == 0 ? 0 : Sparks.about(1.5f)); b.y = y; b.z = z + (i == 0 ? 0 : Sparks.about(1.5f));
            b.vx = vx * k * (1 + (i == 0 ? 0 : Sparks.about(0.3f))) + (i == 0 ? 0 : Sparks.about(3)); b.vz = vz * k * (1 + (i == 0 ? 0 : Sparks.about(0.3f))) + (i == 0 ? 0 : Sparks.about(3));
            b.vy = Math.min(16, v * k * 0.4f) + (i == 0 ? 0 : Sparks.any() * 3);
            b.size = 1.1f + 0.15f * s.level;
            b.harm = s.damage / 1000;
            balls.add(b);
            b.look = scene.effects.start(s.level == 0 ? "FireBallThrow" : s.level == 1 ? "FireBallThrowPU" : "FireBallThrowPU2", b.x, b.y, b.z, 0.5f + 0.1f * s.level);
            if (b.look != null) b.look.ride = new float[] {b.x, b.y, b.z, b.vx, b.vy, b.vz};
        }
        scene.ear.heard("fireball", orb == null ? at(x, z) : orb, 1);
    }

    private final List<Ball> spent = new ArrayList<>(); // those whose looks are still to be put out
    private void flying(float dt) {
        for (java.util.Iterator<Ball> i = spent.iterator(); i.hasNext(); ) { Ball b = i.next(); if (!balls.contains(b)) { i.remove(); if (b.look != null) { b.look.struck = true; b.look.ride[3] = b.look.ride[4] = b.look.ride[5] = 0; b.look.close(); } } }
        for (Ball b : balls) if (!spent.contains(b)) spent.add(b);
        for (Ball b : new ArrayList<>(balls)) scene.morals.by(b.by, () -> flying(b, dt));
    }

    private void flying(Ball b, float dt) {
            float ox = b.x, oy = b.y, oz = b.z;
            b.age += dt;
            b.vy -= 13 * dt;
            b.x += b.vx * dt; b.y += b.vy * dt; b.z += b.vz * dt;
            if (b.look != null) b.look.ride = new float[] {b.x, b.y, b.z, b.vx, b.vy, b.vz};
            else for (int i = 0; i < 4; i++) {
                float t = Sparks.any();
                scene.sparks.add(Sparks.Kind.FLAME, ox + (b.x - ox) * t + Sparks.about(0.4f), oy + (b.y - oy) * t + Sparks.about(0.4f), oz + (b.z - oz) * t + Sparks.about(0.4f), b.size * (0.8f + 0.5f * Sparks.any()), 0.35f + 0.3f * Sparks.any(), 0xFF7414, 0.9f).moving(b.vx * 0.25f, b.vy * 0.25f + 1, b.vz * 0.25f).growing(-1).bright();
            }
            if (b.look == null) scene.sparks.add(Sparks.Kind.DOT, b.x, b.y, b.z, b.size * 1.5f, 0.06f, 0xFFC060, 0.9f).bright();
            if (b.look == null && Sparks.any() < 0.5f) scene.sparks.add(Sparks.Kind.SMOKE, ox, oy, oz, b.size * 0.8f, 1.6f, 0x3A3431, 0.35f).moving(0, 1.2f, 0).growing(1.4f);
            float[] off = shielded(true, ox, oy, oz, b.x, b.y, b.z);
            if (off != null) { balls.remove(b); puff(ox, oy, oz); return; }
            float h = scene.terrain.heightAt(b.x, b.z);
            if (h < Terrain.SEA && b.y < Terrain.SEA) { balls.remove(b); for (int i = 0; i < 14; i++) scene.sparks.add(Sparks.Kind.SMOKE, b.x, Terrain.SEA, b.z, 1, 2, 0xE8EEF2, 0.5f).moving(Sparks.about(2), 3, Sparks.about(2)).growing(1.4f); scene.ear.heard("steam", at(b.x, b.z), 1); return; }
            Instance hit = null;
            for (Instance i : scene.instances) if (!i.hidden && !i.held && (i.placement.command.equals("CREATE_ABODE") || i.placement.command.equals("CREATE_NEW_TREE")) && Math.hypot(i.x - b.x, i.z - b.z) < (i.placement.kind == Kind.TREE ? 1.2f : i.model.radius * i.scale * 0.6f) && b.y < i.y + i.model.height * i.scale) hit = i;
            if (b.y > h + b.size * 0.4f && hit == null) return;
            if (hit == null) b.y = h + b.size * 0.4f;
            fires.light(b.x, b.z, 3.6f + b.size, 15);
            if (hit != null && hit.placement.kind == Kind.BUILDING) villages.hurt(hit, 0.12f * b.harm / 0.6f, Morality.BURN);
            burst(b.x, b.y, b.z, b.size);
            scene.ear.heard("burst", at(b.x, b.z), 1);
            if (hit != null && hit.placement.kind == Kind.BUILDING || ++b.bounces > 3 || b.age > 7) { balls.remove(b); return; }
            if (hit == null) { b.vy = Math.abs(b.vy) * 0.42f; b.vx *= 0.66f; b.vz *= 0.66f; } else { b.vx *= 0.5f; b.vz *= 0.5f; b.x += b.vx * 0.12f; b.z += b.vz * 0.12f; }
            if (Math.hypot(b.vx, b.vz) < 2 && b.vy < 2) balls.remove(b);
    }

    private void burst(float x, float y, float z, float size) {
        for (int i = 0; i < 24; i++) { double a = Math.random() * 6.28; float v = 2 + Sparks.any() * 6; scene.sparks.add(Sparks.Kind.FLAME, x, y + 0.3f, z, size * (0.6f + Sparks.any()), 0.4f + Sparks.any() * 0.5f, 0xFF7A1C, 0.9f).moving((float) Math.cos(a) * v, 1 + Sparks.any() * 5, (float) Math.sin(a) * v).bright(); }
    }

    private void puff(float x, float y, float z) { for (int i = 0; i < 20; i++) scene.sparks.add(Sparks.Kind.STAR, x, y, z, 0.6f, 0.8f, 0xC8A0FF, 1).moving(Sparks.about(5), Sparks.about(5), Sparks.about(5)).bright(); }

    // Lightning.

    /** From the hand to whatever is worth striking near where it points. */
    private void bolt() {
        List<Instance> near = new ArrayList<>();
        float reach = 9 + 4 * held.level;
        for (Instance i : scene.instances) if (Fires.burns(i) && Math.hypot(i.x - under[0], i.z - under[2]) < reach) near.add(i);
        near.sort((a, b) -> Double.compare(Math.hypot(a.x - under[0], a.z - under[2]), Math.hypot(b.x - under[0], b.z - under[2])));
        int n = 1 + 2 * held.level;
        for (int k = 0; k < n; k++) {
            Instance t = k < near.size() ? near.get(near.size() > n ? (int) (Sparks.any() * Math.min(near.size(), n * 2)) : k) : null;
            float x = t == null ? under[0] + Sparks.about(1.5f + 4 * k) : t.x, z = t == null ? under[2] + Sparks.about(1.5f + 4 * k) : t.z;
            float y = t == null ? scene.terrain.heightAt(x, z) : t.y + Math.min(6, t.model.height * t.scale * 0.6f);
            if (shielded(true, hx, hy, hz, x, y, z) != null) { puff(x, y + 2, z); continue; }
            jagged(hx, hy, hz, x, y, z, 0.16f + 0.05f * held.level, 0xA8C4FF);
            scorch(x, z, held.damage, t);
        }
        if (Sparks.any() < 0.45f) scene.ear.heard("bolt", orb, 1);
    }

    private void scorch(float x, float z, float damage, Instance t) {
        float y = scene.terrain.heightAt(x, z);
        for (int i = 0; i < 3; i++) scene.sparks.add(Sparks.Kind.DOT, x, y + 0.3f, z, 0.09f, 0.6f, 0xE8F0FF, 1).moving(Sparks.about(5), 2 + Sparks.any() * 5, Sparks.about(5)).falling(14, y, 0).bright();
        scene.sparks.add(Sparks.Kind.DOT, x, y + 0.5f, z, 1.8f, 0.09f, 0x9FC0FF, 0.7f).bright();
        if (t == null) return;
        if (t.placement.kind == Kind.BUILDING) { villages.hurt(t, damage * 0.0012f, Morality.BURN); if (Sparks.any() < damage * 0.004f) fires.catches(t, 14); }
        else if (Sparks.any() < 0.12f + damage * 0.008f) {
            if (t.placement.kind == Kind.TREE) fires.catches(t, 14);
            else { scene.morals.effect(Morality.BURN, t, Math.min(t.health, damage * 0.03f)); t.health -= damage * 0.03f; if (t.health <= 0) { villages.killed(t); if (scene.life != null) scene.life.perish(t); } }
        }
    }

    private void jagged(float x, float y, float z, float x2, float y2, float z2, float wide, int colour) {
        float px = x, py = y, pz = z, far = (float) Math.sqrt((x2 - x) * (x2 - x) + (y2 - y) * (y2 - y) + (z2 - z) * (z2 - z));
        int n = Math.max(4, Math.min(16, (int) (far / 1.6f)));
        for (int i = 1; i <= n; i++) {
            float t = i / (float) n, r = i == n ? 0 : Math.min(1.6f, far * 0.06f) , qx = x + (x2 - x) * t + Sparks.about(r), qy = y + (y2 - y) * t + Sparks.about(r), qz = z + (z2 - z) * t + Sparks.about(r);
            scene.sparks.line(px, py, pz, qx, qy, qz, wide, 0.09f, colour, 1).bright();
            scene.sparks.line(px, py, pz, qx, qy, qz, wide * 4, 0.09f, 0x5070FF, 0.35f).bright();
            if (i < n && Sparks.any() < 0.22f) scene.sparks.line(qx, qy, qz, qx + Sparks.about(3), qy - Sparks.any() * 3, qz + Sparks.about(3), wide * 0.6f, 0.08f, colour, 0.8f).bright();
            px = qx; py = qy; pz = qz;
        }
    }

    /** A bolt from the sky, after a while. */
    private void strike(float x, float z, float damage, float wait) {
        after(wait, () -> {
            float y = scene.terrain.heightAt(x, z);
            if (shielded(true, x, y + 60, z, x, y, z) != null) { puff(x, y + 8, z); return; }
            jagged(x + Sparks.about(6), y + 34, z + Sparks.about(6), x, y, z, 0.35f, 0xC4D6FF);
            Instance t = null;
            for (Instance i : scene.instances) if (Fires.burns(i) && Math.hypot(i.x - x, i.z - z) < 4) t = i;
            for (int i = 0; i < 4; i++) scorch(x, z, damage * 2, t);
            scene.ear.heard("bolt", at(x, z), 1);
        });
    }

    // Water.

    private static final int[] RAINBOW = {0xFF9AA8, 0xFFD59A, 0xFFF6A0, 0xA8F0B0, 0x9AD4FF, 0xC4A8FF, 0xDDEEFF, 0xDDEEFF};

    /** Falls from this height, over a circle, for a moment. */
    private void rain(float x, float z, float reach, float from, float dt, float much, boolean bright) {
        float n = much * dt * reach;
        for (int i = (int) n + (Sparks.any() < n % 1 ? 1 : 0); i > 0; i--) {
            double a = Math.random() * 6.28;
            float r = (float) Math.sqrt(Math.random()) * reach, start = bright ? 0.15f : 1, gx = x + (float) Math.cos(a) * r, gz = z + (float) Math.sin(a) * r, floor = Math.max(Terrain.SEA, scene.terrain.heightAt(gx, gz));
            float sx = x + (gx - x) * start, sz = z + (gz - z) * start, fall = Math.max(1, from - floor), t = fall / 22;
            float vx = (gx - sx) / t, vz = (gz - sz) / t;
            scene.sparks.line(sx, from, sz, sx - vx * 0.03f, from + 0.7f, sz - vz * 0.03f, 0.03f, t, bright ? RAINBOW[(int) (Sparks.any() * 8)] : 0xB8C6D4, bright ? 0.9f : 0.55f).moving(vx, -22, vz);
            if (Sparks.any() < 0.35f) scene.sparks.add(Sparks.Kind.DOT, gx, floor + 0.05f, gz, 0.05f, t + 0.3f, 0xDDEEFF, 0).moving(0, 0, 0);
        }
    }

    /** Now and then a seedling comes up beside a tree that has been watered. */
    private void sprout(float x, float z, float chance) {
        if (Sparks.any() > chance) return;
        List<Instance> l = new ArrayList<>();
        for (Instance i : scene.instances) if (i.placement.command.equals("CREATE_NEW_TREE") && !i.hidden && !i.held && info.wood(i.placement) > 100 && Math.hypot(i.x - x, i.z - z) < 9) l.add(i);
        if (l.isEmpty() || l.size() > 25) return;
        Instance p = l.get((int) (Sparks.any() * l.size()));
        double a = Math.random() * 6.28;
        float r = 3 + Sparks.any() * 4;
        Instance n = plant(p.placement.type, p.x + (float) Math.cos(a) * r, p.z + (float) Math.sin(a) * r, 0.7f);
        if (n != null) growing.put(n, 0.7f + 0.3f * Sparks.any());
    }
    private final Map<Instance, Float> growing = new java.util.IdentityHashMap<>();
    /** Trees that were not on the map, to be saved. */
    private final List<Instance> planted = new ArrayList<>();

    private Instance plant(int type, float x, float z, float size) {
        if (scene.terrain.heightAt(x, z) < Terrain.SEA + 0.4f) return null;
        for (Instance i : scene.instances) if (i.placement.kind == Kind.BUILDING && !i.hidden && Math.hypot(i.x - x, i.z - z) < Math.min(14, i.model.radius * i.scale * 0.8f) + 1) return null;
        Placement p = new Placement(Kind.TREE, "CREATE_NEW_TREE", "", x, z);
        p.type = type;
        p.scale = size;
        p.yaw = Sparks.any() * 6.28f;
        Instance i = villages.add(bodies.apply(info.model(p)), p, 0);
        if (i == null) return null;
        i.scale = 0.05f;
        i.place();
        planted.add(i);
        return i;
    }

    // Those that last.

    private Lasting start(Spell s, float x, float z, float r, Shrine from) {
        Lasting l = new Lasting();
        l.by = scene.morals.doer;
        l.spell = s;
        l.x = x; l.z = z; l.r = r;
        l.y = scene.terrain.heightAt(x, z);
        l.left = Math.max(5, s.lasts);
        l.from = from;
        l.tx = x; l.tz = z;
        lasting.add(l);
        switch (s.base) {
            case "SHIELD": l.body = body(rainbow(true), x, z, r); l.body.y = l.y - r * 0.05f; l.body.fade = 2.6f; l.look = scene.effects.start("DefenseSphere", x, l.y, z, r / 1.111f); l.body.hidden = l.look != null; scene.ear.heard("shield", l.body, 1); break;
            case "PHYSICAL_SHIELD": l.body = body(bodies.apply(WEB), x, z, r / 58); if (l.body != null) { l.body.y = l.y - r * 0.1f; scene.ear.heard("shield", l.body, 1); } break;
            case "TELEPORT": l.look = null; l.body = body(swirl(false), x, z, r); if (l.body != null) l.body.y = l.y + 0.35f; scene.ear.heard("teleport", at(x, z), 1); break;
            case "NATURE": forest(l); l.look = scene.effects.start("ForestCreated", x, l.y, z, 4); break;
            case "STORM": l.look = scene.effects.start("LightningStorm", x, l.y, z, Math.min(r, 40)); if (l.look != null) scene.effects.start("StormCast", x, l.y + 6, z, 6); break;
            case "FLYING_FLOCK": flock(l, 12, 14); break;
            case "GROUND_FLOCK": flock(l, 2, 7); break;
            default: break;
        }
        if (!s.base.endsWith("FLOCK") && !s.base.equals("WATER")) l.core = icon(s, "CREATE_SPELL_CORE", x, z, 0.8f);
        return l;
    }

    private Instance body(Model m, float x, float z, float size) {
        if (m == null) return null;
        Placement p = new Placement(Kind.OBJECT, "CREATE_TOOL", "", x, z);
        p.scale = size;
        Instance i = villages.add(m, p, 0);
        i.fixed = true;
        i.light = 1;
        return i;
    }

    /** Ten to eighteen trees that suit the soil: palms by the sea, pines high up, others elsewhere. */
    private void forest(Lasting l) {
        String[] kinds = l.y < Terrain.SEA + 4 ? new String[] {"Palm Tree", "Palm A", "Palm B", "Palm C"} : l.y > Terrain.SEA + 75 ? new String[] {"Pine", "Conifer Tree", "Conifer A"} : new String[] {"Beech", "Birch", "Oak Tree", "Oak A", "Cedar"};
        int n = 10 + (int) (Sparks.any() * 9);
        for (int i = 0, tries = 0; i < n && tries < 90; tries++) {
            double a = Math.random() * 6.28;
            float r = (float) Math.sqrt(Math.random()) * l.r, x = l.x + (float) Math.cos(a) * r, z = l.z + (float) Math.sin(a) * r;
            boolean near = r < 1.5f;
            for (Instance o : l.made) near |= Math.hypot(o.x - x, o.z - z) < 2.6;
            if (near) continue;
            Instance t = plant(Math.max(0, info.tree(kinds[(int) (Sparks.any() * kinds.length)])), x, z, 0.8f + 0.5f * Sparks.any());
            if (t == null) continue;
            i++;
            planted.remove(t);
            l.made.add(t);
            growing.put(t, t.placement.scale);
        }
        scene.ear.heard("grow", at(l.x, l.z), 1);
    }

    private void flock(Lasting l, int type, int n) {
        for (int i = 0; i < n; i++) {
            double a = i * 2.4;
            float r = 1.5f + 0.5f * i;
            Placement p = new Placement(Kind.ANIMAL, "CREATE_NEW_ANIMAL", "", l.x + (float) Math.cos(a) * r, l.z + (float) Math.sin(a) * r);
            p.type = type;
            p.yaw = (float) a;
            Instance b = villages.add(bodies.apply(info.model(p)), p, 0);
            if (b == null) break;
            b.scripted = false;
            if (scene.life != null) scene.life.hatch(b);
            l.made.add(b);
            for (int k = 0; k < 6; k++) scene.sparks.add(Sparks.Kind.STAR, b.x, b.y + 1, b.z, 0.5f, 1, 0xFFF4D0, 1).moving(Sparks.about(2), 2, Sparks.about(2)).bright();
        }
        scene.ear.heard("spellready", at(l.x, l.z), 1);
    }

    private void end(Lasting l) {
        if (l.look != null) l.look.close();
        l.ending = true;
        lasting.remove(l);
        if (l.other != null) { Lasting o = l.other; l.other = null; o.other = null; end(o); }
        if (first == l) first = null;
        if (l.body != null) villages.remove(l.body);
        if (l.core != null) villages.remove(l.core);
        for (Instance i : l.made) {
            if (i.placement.kind == Kind.ANIMAL) { if (!i.held && i.health > 0) { i.hidden = true; i.health = 0; for (int k = 0; k < 6; k++) scene.sparks.add(Sparks.Kind.STAR, i.x, i.y + 1, i.z, 0.5f, 1, 0xFFF4D0, 1).moving(Sparks.about(2), 2, Sparks.about(2)).bright(); } }
            else if (i.held || Math.hypot(i.x - i.placement.x, i.z - i.placement.z) > 2) planted.add(i); // the player has made it their own
            else growing.put(i, 0f);
        }
        if (l.spell.base.endsWith("SHIELD")) for (int i = 0; i < 60; i++) { double a = Math.random() * 6.28, b = Math.random() * 1.57; scene.sparks.add(Sparks.Kind.STAR, l.x + (float) (Math.cos(a) * Math.cos(b)) * l.r, l.y + (float) Math.sin(b) * l.r, l.z + (float) (Math.sin(a) * Math.cos(b)) * l.r, 0.5f, 1.2f, 0xD8C0FF, 1).moving(0, -2, 0).bright(); }
    }

    private void lasting(float dt) {
        for (Lasting l : new ArrayList<>(lasting)) {
            if (l.ending) continue;
            l.age += dt;
            if ((int) (l.age / 20) != (int) ((l.age - dt) / 20)) awe(l.spell, l.x, l.z, 0.5f); // still a wonder, for a while
            float keep = l.spell.upkeep * dt;
            if (l.from != null && l.from.stored >= keep) { if (l.left < Math.max(5, l.spell.lasts) * 0.5f) l.left += dt; l.from.stored -= keep; if (l.left > 6) l.left -= dt; } // kept up by prayer
            else l.left -= dt;
            if (l.left <= 0) { if (l.from != null) word = "NEW_INTERFACE_32"; end(l); continue; }
            if (l.core != null) {
                l.core.y = l.y + (l.spell.base.equals("STORM") ? 16 : l.spell.base.equals("NATURE") ? 9 : 3) + 0.3f * (float) Math.sin(l.age * 2);
                l.core.yaw = l.age * 1.3f;
                l.core.place();
            }
            if (l.body != null) { l.body.yaw += dt * (l.spell.base.equals("TELEPORT") ? 2.5f : 0.12f); l.body.place(); }
            scene.morals.by(l.by, () -> working(l, dt));
        }
    }

    private void working(Lasting l, float dt) {
            switch (l.spell.base) {
                case "STORM": storm(l, dt); break;
                case "WATER": rain(l.x, l.z, 8, l.y + 14, dt, 60, true); villages.water(l.x, l.z, 8, dt * 150); fires.douse(l.x, l.z, 8, dt * 9); break;
                case "TELEPORT": {
                    double a = l.age * 5;
                    for (int i = 0; i < 2; i++) { float t = Sparks.any(), r = l.r * (1 - 0.7f * t); double q = a + i * Math.PI + t * 2; scene.sparks.add(Sparks.Kind.DOT, l.x + (float) Math.cos(q) * r, l.y + 0.3f + t * 3.5f, l.z + (float) Math.sin(q) * r, 0.22f, 0.7f, own, 0.8f).moving(0, 1.2f, 0).bright(); }
                    break;
                }
                default: break;
            }
    }

    /** Foul weather of a greater sort, over everything within so far of here. bolt: whether to throw down some lightning. */
    public void tempest(float x, float z, float r, float dt, boolean bolt) {
        float top = Math.max(Terrain.SEA, scene.terrain.heightAt(x, z)) + 62;
        if (gale == null) gale = scene.effects.start("LightningStorm", x, top - 62, z, 60);
        if (gale != null) { gale.at(x, top - 62, z); blown = 0.5f; }
        else for (float n = 13 * dt; n > 0; n--) {
            if (n < 1 && Sparks.any() > n) break;
            double a = Math.random() * 6.28;
            float d = (float) Math.sqrt(Math.random()) * r;
            scene.sparks.add(Sparks.Kind.SMOKE, x + (float) Math.cos(a) * d, top + Sparks.about(7), z + (float) Math.sin(a) * d, 24, 6, Sparks.any() < 0.5f ? 0x1C1E24 : 0x30343C, 0.8f).moving((float) -Math.sin(a) * 4, 0, (float) Math.cos(a) * 4).growing(1.5f);
        }
        rain(x, z, r, top - 4, dt, 5, false);
        if (!bolt) return;
        double a = Math.random() * 6.28;
        float d = (float) Math.sqrt(Math.random()) * r * 0.8f;
        strike(x + (float) Math.cos(a) * d, z + (float) Math.sin(a) * d, 25, 0);
    }

    private Effects.Effect gale;                   // the weather a script makes
    private float blown;

    private void storm(Lasting l, float dt) {
        float top = l.y + 30, in = Math.min(1, l.age / 3);
        if (l.look != null) l.look.at(l.x, l.y, l.z);
        else if ((l.tick -= dt) < 0) {
            l.tick = 0.12f;
            for (int i = 0; i < 1; i++) {
                double a = Math.random() * 6.28;
                float r = (float) Math.sqrt(Math.random()) * l.r;
                scene.sparks.add(Sparks.Kind.SMOKE, l.x + (float) Math.cos(a) * r, top + Sparks.about(2.5f), l.z + (float) Math.sin(a) * r, 6 + l.r * 0.25f, 4.5f, Sparks.any() < 0.5f ? 0x23262C : 0x3A3F48, 0.75f * in).moving((float) -Math.sin(a) * 2, 0, (float) Math.cos(a) * 2).growing(0.8f);
            }
        }
        rain(l.x, l.z, l.r, top - 2, dt, 14 * in, false);
        villages.water(l.x, l.z, l.r, dt * 30);
        fires.douse(l.x, l.z, l.r, dt * 4);
        if (l.spell.level > 0 && Sparks.any() < dt * (0.5f + 0.4f * l.spell.level)) { double a = Math.random() * 6.28; float r = (float) Math.sqrt(Math.random()) * l.r; strike(l.x + (float) Math.cos(a) * r, l.z + (float) Math.sin(a) * r, l.spell.damage, 0); }
        if (l.spell.level < 2) return;
        // The tornado wanders about beneath the cloud and takes up whatever it meets.
        float w = l.age * 0.35f, wx = l.x + (float) Math.sin(w * 1.7f) * l.r * 0.6f, wz = l.z + (float) Math.cos(w * 1.1f) * l.r * 0.6f, ground = scene.terrain.heightAt(wx, wz);
        for (int i = 0; i < 5; i++) {
            float t = Sparks.any(), r = 0.8f + 6 * t * t;
            double a = l.age * 9 + t * 9 + i * 1.26;
            scene.sparks.add(Sparks.Kind.SMOKE, wx + (float) Math.cos(a) * r, ground + t * (top - ground), wz + (float) Math.sin(a) * r, 1 + 2.2f * t, 0.5f, 0x4B4A50, 0.55f).moving((float) -Math.sin(a) * 9, 3, (float) Math.cos(a) * 9);
        }
        for (Instance i : new ArrayList<>(scene.instances)) {
            if (i.hidden || i.held || i.scripted || i.fixed || Math.hypot(i.x - wx, i.z - wz) > 3.2) continue;
            Kind k = i.placement.kind;
            if (k == Kind.BUILDING) villages.hurt(i, dt * 0.15f);
            else if (k == Kind.VILLAGER || k == Kind.ANIMAL && i.placement.type < 11 || k == Kind.OBJECT && i.placement.command.equals("CREATE_MOBILE_STATIC") && i.placement.type > 1 && i.model.radius * i.scale < 4) scene.flights.launch(i, Sparks.about(9), 13 + Sparks.any() * 6, Sparks.about(9));
        }
    }

    /**
     * Whether a shield stops something on its way from here to there; if so, which way is outwards. Spiritual shields
     * stop miracles, physical ones everything else. Both let things out.
     */
    public float[] shielded(boolean magic, float ax, float ay, float az, float bx, float by, float bz) {
        for (Lasting l : lasting) {
            if (!l.spell.base.equals(magic ? "SHIELD" : "PHYSICAL_SHIELD")) continue;
            double a = Math.sqrt((ax - l.x) * (ax - l.x) + (ay - l.y) * (ay - l.y) + (az - l.z) * (az - l.z)), b = Math.sqrt((bx - l.x) * (bx - l.x) + (by - l.y) * (by - l.y) + (bz - l.z) * (bz - l.z));
            if (a < l.r || b >= l.r) continue;
            return new float[] {(float) ((ax - l.x) / a), (float) ((ay - l.y) / a), (float) ((az - l.z) / a)};
        }
        return null;
    }

    /** The way through a pair of teleports, if that is shorter: x and z to go in at, and to come out at. */
    float[] shortcut(float x, float z, float gx, float gz) {
        float[] best = null;
        double least = Math.hypot(gx - x, gz - z) * 0.8 - 10;
        for (Lasting l : lasting) if (l.other != null && l.spell.base.equals("TELEPORT")) {
            double d = Math.hypot(l.x - x, l.z - z) + Math.hypot(l.other.x - gx, l.other.z - gz);
            if (d < least) { least = d; best = new float[] {l.x, l.z, l.other.x, l.other.z}; }
        }
        return best;
    }

    /** Somebody has gone through. */
    void passed(float ax, float az, float bx, float bz) {
        for (float[] p : new float[][] {{ax, az}, {bx, bz}}) {
            float y = scene.terrain.heightAt(p[0], p[1]);
            for (int i = 0; i < 24; i++) scene.sparks.add(Sparks.Kind.STAR, p[0] + Sparks.about(0.6f), y + Sparks.any() * 2, p[1] + Sparks.about(0.6f), 0.35f, 0.8f, own, 1).moving(0, 3, 0).bright();
        }
        scene.ear.heard("teleport", at(bx, bz), 0.6f);
    }

    // ---- seeds

    private void seed(Spell s, float x, float z) {
        Seed d = new Seed();
        d.spell = s;
        d.icon = icon(s, "CREATE_SPELL_SEED", x, z, 0.5f);
        d.bubble = body(rainbow(false), x, z, 1.5f);
        seeds.add(d);
    }

    /** A new one lies here. */
    public Instance plant(Spell s, float x, float z) { seed(s, x, z); return seeds.get(seeds.size() - 1).icon; }

    /** A pedestal that makes one miracle after another. */
    private static final class Dispenser { Instance body; Spell spell; float every, left; Instance out; }
    private final List<Dispenser> dispensers = new ArrayList<>();

    /** Which miracle one gives (null to leave that alone), and every how many seconds (0 = the usual). */
    public void dispenser(Instance body, Spell s, float every) {
        Dispenser d = null;
        for (Dispenser o : dispensers) if (o.body == body) d = o;
        if (d == null) { if (s == null) return; d = new Dispenser(); d.body = body; dispensers.add(d);
            if (villages.influence != null) {      // it is the player's: the hand can reach it
                Influence.Patch q = new Influence.Patch();
                q.r = 9; q.x = body.x; q.z = body.z;
                villages.influence.patches.add(q);
            }
        }
        if (s != null) d.spell = s;
        d.every = every > 0 ? every : 600;         // what the map scripts give theirs
    }

    private void dispense(float dt) {
        for (Dispenser d : dispensers) {
            if (d.out != null && (d.out.hidden || d.out.held || Math.hypot(d.out.x - d.body.x, d.out.z - d.body.z) > 2)) { d.out = null; d.left = d.every; }
            if (d.out != null || (d.left -= dt) > 0) continue;
            d.out = plant(d.spell, d.body.x, d.body.z);
            d.out.y = d.body.y + d.body.model.height * d.body.scale * 0.95f;
            d.out.place();
        }
    }

    /** Whether this is a seed lying on the ground or in the hand. */
    public boolean seed(Instance i) { for (Seed s : seeds) if (s.icon == i) return true; return false; }

    /** Breaks it: what was inside is in the hand, ready to cast. */
    public void open(Instance i) {
        for (Seed s : new ArrayList<>(seeds)) if (s.icon == i) {
            Spell a = s.spell;
            drop(s);
            for (int k = 0; k < 30; k++) scene.sparks.add(Sparks.Kind.STAR, i.x, i.y + 1, i.z, 0.4f, 0.8f, 0xE0C8FF, 1).moving(Sparks.about(5), Sparks.about(5), Sparks.about(5)).bright();
            scene.ear.heard("spellpop", i, 1);
            take(a, null, 1);
            return;
        }
    }

    private void drop(Seed s) {
        seeds.remove(s);
        villages.remove(s.icon);
        villages.remove(s.bubble);
    }

    /** Picks up a miracle by the seed in its middle, which ends it. */
    public boolean uproot(Instance i) {
        for (Lasting l : new ArrayList<>(lasting)) if (l.core == i) {
            Spell s = l.spell;
            Shrine f = l.from;
            float left = Math.min(1, l.left / Math.max(5, s.lasts));
            end(l);
            take(s, f, s.base.equals("TELEPORT") ? 1 : left);
            return true;
        }
        return false;
    }

    /** Something the player let go of has come to rest. True if it was a seed, and has been seen to. */
    boolean landed(Instance i) {
        for (Seed s : new ArrayList<>(seeds)) if (s.icon == i) {
            for (Shrine h : villages.shrines) if (h.onAltar(i.x, i.z)) { h.stored += s.spell.cost; scene.ear.heard("sacrifice", h.altar == null ? i : h.altar, 1); drop(s); return true; }
            for (Creature c : scene.creatures) if (!c.guest && Math.hypot(c.body.x - i.x, c.body.z - i.z) < c.height() * 0.5f + 1.5f) { Spell a = s.spell; drop(s); cast(a, c.body.x, c.body.z, c); return true; } // it uses it there and then
            return true;
        }
        return false;
    }

    private final List<float[]> homes = new ArrayList<>(); // where fireflies gather
    private boolean sought;

    /** Where the map says, or else under rocks near the player's village: that is where they hide by day. */
    private void seek() {
        if (sought) return;
        sought = true;
        Village v = null;
        for (Village w : villages.all) if (w.yours() && w.centre != null) v = w;
        if (v == null) for (Village w : villages.all) if (w.centre != null && v == null) v = w;
        for (float[] f : script.fireflies) if (v == null || Math.hypot(f[0] - v.x, f[1] - v.z) < 500) homes.add(f);
        if (!homes.isEmpty() || v == null) return;
        List<Instance> rocks = new ArrayList<>();
        for (Instance i : scene.instances) if (i.placement.command.equals("CREATE_MOBILE_STATIC") && i.placement.type > 1 && !i.hidden && Math.hypot(i.x - v.x, i.z - v.z) < 170 && scene.terrain.heightAt(i.x, i.z) > Terrain.SEA + 1) rocks.add(i);
        java.util.Collections.shuffle(rocks);
        for (Instance r : rocks) {
            boolean far = homes.size() < 4;
            for (Instance i : scene.instances) far &= i.hidden || i.placement.kind != Kind.TREE && i.placement.kind != Kind.BUILDING || Math.hypot(i.x - r.x - 2.2, i.z - r.z - 2.2) > (i.placement.kind == Kind.TREE ? 5 : 9); // in plain sight
            for (float[] h : homes) far &= Math.hypot(h[0] - r.x, h[1] - r.z) > 25;
            if (far) homes.add(new float[] {r.x + 2.2f, r.z + 2.2f});
        }
        while (homes.size() < 2) { double a = Math.random() * 6.28; homes.add(new float[] {v.x + (float) Math.cos(a) * 45, v.z + (float) Math.sin(a) * 45}); }
    }

    private Spell reward() {
        float all = 0;
        for (Map.Entry<String, Float> e : script.rewards.entrySet()) if (book.containsKey(e.getKey())) all += e.getValue();
        if (all <= 0) return null;
        double k = Math.random() * all;
        for (Map.Entry<String, Float> e : script.rewards.entrySet()) if (book.containsKey(e.getKey()) && (k -= e.getValue()) <= 0) return book.get(e.getKey());
        return null;
    }

    /** A new game begins as if the fireflies had been: one of each kind they bring, up to a few. */
    public void sow() {
        seek();
        List<String> l = new ArrayList<>(script.rewards.keySet());
        l.removeIf(n -> !book.containsKey(n) || script.rewards.get(n) < 0.5f);
        java.util.Collections.shuffle(l);
        for (int i = 0; i < Math.min(3, Math.min(l.size(), homes.size())); i++) seed(book.get(l.get(i)), homes.get(i)[0], homes.get(i)[1]);
    }

    private void insects(float dt) {
        float h = scene.hour;
        boolean night = h >= 20.5f || h < 6;
        if (wasHour >= 0 && wasHour < 6 && h >= 6 && h < 8) for (float[] p : homes) if (seeds.size() < SEEDS && Math.random() < 0.75) { Spell s = reward(); if (s != null) seed(s, p[0], p[1]); }
        wasHour = h;
        if (!night) return;
        seek();
        for (float[] p : homes) for (int i = 0; i < 9; i++) {
            if (Sparks.any() > dt * 14) continue;
            double a = clock * (0.5 + 0.13 * i) + i * 2.2;
            float r = 1.2f + 1.6f * (float) Math.abs(Math.sin(clock * 0.31 + i * 1.7)), x = p[0] + (float) Math.cos(a) * r, z = p[1] + (float) Math.sin(a * 1.3) * r;
            scene.sparks.add(Sparks.Kind.DOT, x, scene.terrain.heightAt(x, z) + 1.4f + (float) Math.sin(a * 1.7) * 0.9f, z, 0.2f, 0.5f, 0xE8FF7A, 0.9f).bright();
        }
    }

    // ---- time

    void step(float dt) {
        clock += dt;
        dispense(dt);
        if ((look -= dt) < 0) {                    // new worship sites get hands of their own
            look = 1;
            for (Shrine s : villages.shrines) {
                if (!s.done) continue;
                int has = 0;
                for (Socket k : sockets) if (k.wall == s) has++;
                List<Spell> l = spells(s);
                if (has >= Math.min(6, l.size())) continue;
                for (Socket k : new ArrayList<>(sockets)) if (k.wall == s) { sockets.remove(k); villages.remove(k.hand); if (k.icon != null) villages.remove(k.icon); } // another village has brought more
                sockets(null, s, l);
            }
        }
        for (Socket k : sockets) {
            boolean busy = charging != null && k.spell.base.equals(charging.base) || held != null && k.spell.base.equals(held.base) && heldFrom != null;
            k.icon.x = k.hand.x; k.icon.z = k.hand.z;
            k.icon.y = k.hand.y + k.up * k.hand.scale - (k.wall != null ? 0.4f : 0.2f) + 0.1f * (float) Math.sin(clock * 1.5f + k.hand.x);
            k.icon.yaw += dt * (busy ? 5 : 0.8f);
            k.icon.place();
            glow(k.icon, dt);
        }
        glow(orb, dt);
        for (Lasting l : lasting) glow(l.core, dt);
        for (Seed s : seeds) {
            s.age += dt;
            glow(s.icon, dt);
            if (!s.icon.held) { s.icon.y = Math.max(Terrain.SEA, scene.terrain.heightAt(s.icon.x, s.icon.z)) + 0.55f; s.icon.yaw += dt; s.icon.place(); }
            s.bubble.x = s.icon.x; s.bubble.z = s.icon.z;
            s.bubble.y = s.icon.y + 0.75f;
            s.bubble.yaw += dt * 0.7f;
            s.bubble.place();
            s.bubble.hidden = s.icon.hidden;
            if (Sparks.any() < dt * 3) scene.sparks.add(Sparks.Kind.STAR, s.icon.x + Sparks.about(1.2f), s.icon.y + 0.8f + Sparks.about(1.2f), s.icon.z + Sparks.about(1.2f), 0.3f, 0.8f, 0xFFF2C0, 1).bright();
        }
        for (Object[] o : new ArrayList<>(later)) if ((Float) o[0] <= clock) { later.remove(o); ((Runnable) o[1]).run(); }
        charging(dt);
        scene.morals.by(Morality.PLAYER, () -> casting(dt));
        flying(dt);
        lasting(dt);
        if (gale != null && (blown -= dt) < 0) { gale.close(); gale = null; }
        fires.step(dt);
        insects(dt);
        for (Flash f : new ArrayList<>(flashes)) {
            f.age += dt;
            float t = f.age / f.life;
            if (t >= 1) { flashes.remove(f); villages.remove(f.body); continue; }
            f.body.scale = f.from + (f.to - f.from) * (float) Math.sqrt(t);
            f.body.yaw += f.spin * dt;
            f.body.y += f.rise * dt;
            f.body.fade = Math.min(1, (1 - t) * 2.2f);
            f.body.place();
        }
        for (Map.Entry<Instance, Float> e : new ArrayList<>(growing.entrySet())) {
            Instance i = e.getKey();
            float want = e.getValue();
            if (i.held || i.hidden || fires.has(i)) { growing.remove(i); continue; }
            i.scale += Math.signum(want - i.scale) * dt * 0.35f;
            if (want == 0 && i.scale <= 0.05f) { growing.remove(i); villages.remove(i); planted.remove(i); continue; }
            if (want > 0 && i.scale >= want) { i.scale = want; growing.remove(i); }
            i.place();
        }
    }

    // ---- saved games

    public List<String> record() {
        List<String> l = new ArrayList<>();
        for (Dispenser d : dispensers) l.add(String.join("\t", "dispenser", d.spell.name, "" + d.body.x, "" + d.body.z, d.body.placement.key, "" + d.body.yaw, "" + d.every, "" + (d.out == null ? d.left : 0)));
        for (Seed s : seeds) if (dispensers.stream().noneMatch(d -> d.out == s.icon)) l.add("seed\t" + s.spell.name + "\t" + s.icon.x + "\t" + s.icon.z);
        for (Lasting a : lasting) if (!a.spell.base.endsWith("FLOCK") && (!a.spell.base.equals("TELEPORT") || a.other != null)) l.add(String.join("\t", "lasting", a.spell.name, "" + a.x, "" + a.z, "" + a.r, "" + a.left, a.from == null ? "" : a.from.tribe));
        for (Instance i : planted) if (!i.hidden) l.add(String.join("\t", "tree", "" + i.placement.type, "" + i.x, "" + i.z, "" + Math.max(i.scale, growing.getOrDefault(i, 0f))));
        return l;
    }

    public void recall(String[] f) {
        switch (f[0]) {
            case "dispenser": {
                Placement p = new Placement(Kind.BUILDING, "CREATE_SPELL_DISPENSER", f[4], Float.parseFloat(f[2]), Float.parseFloat(f[3]));
                p.yaw = Float.parseFloat(f[5]);
                Instance i = villages.add(bodies.apply(info.model(p)), p, 0);
                Spell s = book.get(f[1]);
                if (i == null || s == null) break;
                i.fixed = true;
                dispenser(i, s, Float.parseFloat(f[6]));
                dispensers.get(dispensers.size() - 1).left = Float.parseFloat(f[7]);
                break;
            }
            case "seed": { Spell s = book.get(f[1]); if (s != null) seed(s, Float.parseFloat(f[2]), Float.parseFloat(f[3])); break; }
            case "lasting": {
                Spell s = book.get(f[1]);
                if (s == null) break;
                Shrine from = null;
                for (Shrine h : villages.shrines) if (h.owner.equals("PLAYER_ONE") && h.tribe.equals(f[6])) from = h;
                Lasting l = start(s, Float.parseFloat(f[2]), Float.parseFloat(f[3]), Float.parseFloat(f[4]), from);
                l.left = Float.parseFloat(f[5]);
                if (s.base.equals("TELEPORT")) { if (first == null) first = l; else { l.other = first; first.other = l; first = null; } }
                break;
            }
            case "tree": {
                Instance i = plant(Integer.parseInt(f[1]), Float.parseFloat(f[2]), Float.parseFloat(f[3]), Float.parseFloat(f[4]));
                if (i != null) { i.scale = i.placement.scale; i.place(); }
                break;
            }
            default: break;
        }
    }
}
