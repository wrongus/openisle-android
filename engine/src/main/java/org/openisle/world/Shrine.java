package org.openisle.world;

import java.util.ArrayList;
import java.util.List;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.world.Scene.Instance;
import org.openisle.world.Villages.Village;

/**
 * A worship site: one tribe's place by a temple, where its people dance for their god. Where it stands, its wall, altar,
 * flags and counter, and what it costs come from the game's files and maps. The dance is put together by us out of the
 * game's own dances, as the files that held its steps are not in the game's folders.
 */
public final class Shrine {
    // Bodies, by their numbers in AllMeshes.h.
    private static final int HUNGRY = 181, SLEEP = 182, BEAD = 187;
    /** Seven places round a temple; the last is where its door is, and no map puts a site there. */
    static final int PLACES = 6;
    private static final double TURN = 2 * Math.PI / 7;
    /** From the middle of the temple, before turning: the altar, the poles for two flags and the counter.
     * The maps give 43.4 m for a site; the altar itself is nearer, measured from pictures of the game. */
    private static final float[] ALTAR = {13, -27.04f}, POLES = {3.4f, -44.51f, 11.35f, -44.19f, 27.88f, -37.5f}, FOOD = {7.2f, -35.6f};
    /** The way in, through the gap in the wall: a step inside it, and well outside. And the little door at the side, where the lazy hide. */
    private static final float[] INSIDE = {15.6f, -32.4f}, GATE = {17.4f, -36.2f}, OUTSIDE = {20.6f, -42.8f}, DOOR = {29.6f, -36.4f};
    /** Bits of the wall that can't be walked through. */
    private static final float[] WALL = {4, -38, 8, -41, 13, -41, 22, -38, 27, -34, 29, -27};

    final Villages villages;
    final Scene scene;
    public final String tribe, owner;
    final Instance temple;
    final int place;
    final float yaw;
    public final float x, z;                       // the altar, which they dance round
    public final float ground;
    final List<Village> from = new ArrayList<>();
    final List<Resident> dancers = new ArrayList<>(); // those in the ring, in the order they came
    Instance wall, altar;
    private Instance hungry, sleepy, heap, aura;
    private static final float HOLDS = 200;        // the prayer power that each worshipper can keep there; ours
    private final Instance[] beads = new Instance[6];
    public boolean done;
    /** Food for the worshippers; prayer power put by from the altar; and what the dancers give now, each second. */
    public float food, stored, power;
    /** How hungry and how tired the worshippers are, 0 to 1. */
    public float hunger, weary;
    float clock;                                   // everybody keeps the same time
    int died, told;
    private float look;
    private float pretty;                          // how much there is to look at

    /** given: the altar, if the map already has it. */
    Shrine(Villages villages, Scene scene, String owner, String tribe, Instance temple, int place, Instance given) {
        this.villages = villages;
        this.scene = scene;
        this.owner = owner;
        this.tribe = tribe;
        this.temple = temple;
        this.place = place;
        yaw = given != null ? given.yaw : yaw(temple, place);
        float[] a = at(ALTAR[0], ALTAR[1]);
        x = a[0]; z = a[1];
        ground = scene.terrain.heightAt(x, z);
        altar = given;
    }

    static float yaw(Instance temple, int place) { return (float) (temple.yaw + place * TURN); }

    static float[] at(Instance temple, float yaw, float px, float pz) {
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        return new float[] {temple.x + px * c - pz * s, temple.z + px * s + pz * c};
    }
    float[] at(float px, float pz) { return at(temple, yaw, px, pz); }

    /** Where the altar would stand. */
    static float[] middle(Instance temple, int place) { return at(temple, yaw(temple, place), ALTAR[0], ALTAR[1]); }

    /** Marks it out for a village to build. */
    Villages.Site site(Village v) {
        Model m = villages.wall(owner);
        if (m == null) { finish(); return null; }
        Villages.Site s = new Villages.Site();
        s.key = "WORSHIP";
        s.whole = m;
        s.cost = villages.info.shrine(tribe);
        s.shrine = this;
        float[] g = gate();
        s.x = g[0];
        s.z = g[1];
        s.round = 5;
        s.body = wall = piece(m.upTo(0), temple.x, temple.z, yaw, 0);
        wall.y = ground;
        return s;
    }

    /** Everything but the wall, once that is up. */
    void finish() {
        if (done) return;
        done = true;
        if (wall == null) wall = piece(villages.wall(owner), temple.x, temple.z, yaw, 0);
        if (wall != null) wall.y = ground;
        if (altar == null) {
            Placement p = new Placement(Kind.OBJECT, "CREATE_WORSHIP_SITE", tribe, 0, 0);
            altar = piece(villages.models.apply(villages.info.model(p)), x, z, yaw, 0);
        } else { altar.x = x; altar.z = z; }
        if (altar != null) { altar.y = ground; altar.fixed = true; altar.place(); }
        hungry = pole(HUNGRY, 0);
        sleepy = pole(SLEEP, 1);
        for (int i = 0; i < beads.length; i++) beads[i] = pole(BEAD, 2);
        float[] f = at(FOOD[0], FOOD[1]);
        heap = piece(villages.heap(), f[0], f[1], yaw, 0);
        aura = piece(glow(), x, z, yaw, 0);
        if (aura != null) aura.y = ground + 0.3f;
        for (int i = 0; i < WALL.length; i += 2) { float[] w = at(WALL[i], WALL[i + 1]); villages.paths().block(w[0], w[1], 2.6f); }
        step(0);
    }

    /** The light over the altar: a flaring ring, bright below and fading upwards. */
    private static Model glow() {
        final int n = 16, size = 32;
        int[] px = new int[size * size];
        for (int v = 0; v < size; v++) for (int u = 0; u < size; u++) {
            float k = 1 - v / (size - 1f), streak = 0.75f + 0.25f * (float) Math.sin(u * 2 * Math.PI / size * 3 + 1);
            px[v * size + u] = (int) (95 * k * streak) << 24 | 0xFF5A48;
        }
        org.openisle.format.ModelArchive.Part p = new org.openisle.format.ModelArchive.Part();
        p.detail = org.openisle.format.ModelArchive.Part.NEAR | org.openisle.format.ModelArchive.Part.MIDDLE | org.openisle.format.ModelArchive.Part.FAR;
        p.texture = new org.openisle.format.ModelArchive.Texture(size, px);
        p.blend = true;
        p.pos = new float[(n + 1) * 6];
        p.normal = new float[(n + 1) * 6];
        p.uv = new float[(n + 1) * 4];
        p.shade = new float[(n + 1) * 2];
        p.index = new int[n * 6];
        for (int i = 0; i <= n; i++) for (int e = 0; e < 2; e++) {
            double a = 2 * Math.PI * i / n;
            int k = i * 2 + e;
            float r = e == 0 ? 3 : 5;
            p.pos[k * 3] = (float) Math.cos(a) * r; p.pos[k * 3 + 1] = e * 8; p.pos[k * 3 + 2] = (float) Math.sin(a) * r;
            p.normal[k * 3 + 1] = 1;
            p.uv[k * 2] = i * 2f / n; p.uv[k * 2 + 1] = 0.02f + e * 0.95f;
            p.shade[k] = 1.6f;
            if (e == 0 && i < n) { int[] t = {k, k + 1, k + 2, k + 1, k + 3, k + 2}; System.arraycopy(t, 0, p.index, i * 6, 6); }
        }
        Model m = new Model();
        m.parts.add(p);
        m.radius = 10;
        m.height = 8;
        return m;
    }

    private Instance pole(int model, int which) {
        float[] p = at(POLES[which * 2], POLES[which * 2 + 1]);
        return piece(villages.models.apply(model), p[0], p[1], (float) Math.atan2(x - temple.x, temple.z - z), 0); // facing outwards
    }

    Instance piece(Model m, float px, float pz, float turn, float up) {
        Placement p = new Placement(Kind.OBJECT, "CREATE_SHRINE", tribe, px, pz);
        p.yaw = turn;
        Instance i = villages.add(m, p, up);
        if (i != null) i.fixed = true;
        return i;
    }

    /** The way to look from the altar's side towards the temple. */
    public float face() { return (float) Math.atan2(temple.x - x, temple.z - z); }

    float[] table() { return at(FOOD[0], FOOD[1]); }
    float[] inside() { return at(INSIDE[0], INSIDE[1]); }
    float[] gate() { return at(GATE[0], GATE[1]); }
    float[] outside() { return at(OUTSIDE[0], OUTSIDE[1]); }
    float[] side() { return at(DOOR[0], DOOR[1]); }
    /** Whether this is within the wall. */
    boolean within(float px, float pz) { return done && Math.hypot(px - x, pz - z) < 12 && Math.hypot(px - temple.x, pz - temple.z) < 40; }

    /** How many came here to worship, on their way or in the ring. */
    public int people() { int n = 0; for (Village v : from) n += v.worshippers(); return n; }
    public int dancing() { return dancers.size(); }

    void step(float dt) {
        clock += dt;
        if (!done) return;
        dancers.removeIf(r -> !r.dancing || r.body.hidden || r.body.held);
        int n = 0;
        float h = 0, w = 0;
        for (Village v : from) for (Resident r : v.people) if (r.worship) { n++; h += r.hunger; w += r.weary; }
        hunger += ((n == 0 ? 0 : Villages.clamp(h / n)) - hunger) * Math.min(1, dt);
        weary += ((n == 0 ? 0 : Villages.clamp(w / n)) - weary) * Math.min(1, dt);
        if (hungry != null) hungry.y = ground + 1.7f + 2.8f * hunger;
        if (sleepy != null) sleepy.y = ground + 1.7f + 2.8f * weary;
        int lazy = hiding();
        for (int i = 0; i < beads.length; i++) if (beads[i] != null) { // one for each who hides instead of worshipping
            beads[i].y = ground + 0.1f + i * 0.82f;
            beads[i].hidden = i >= lazy;
        }
        if (heap != null) {
            heap.hidden = food < 1;
            float s = 0.25f + 0.55f * (float) Math.sqrt(Math.min(1, food / 9000)); // the most one holds, from info.dat
            if (Math.abs(s - heap.scale) > 0.02f) { heap.scale = s; heap.place(); }
        }
        if ((look -= dt) < 0) {                    // trees, rocks and other things make for better worship
            look = 5;
            int things = 0;
            for (Instance i : scene.instances) if (!i.hidden && !i.held && (i.placement.kind == Kind.TREE || i.placement.command.startsWith("CREATE_MOBILE")) && Math.hypot(i.x - x, i.z - z) < 20) things++;
            pretty = Math.min(0.5f, things * 0.03f);
        }
        power = dancers.size() * (1 + pretty);
        if (stored < people() * HOLDS) stored = Math.min(people() * HOLDS, stored + power * dt); // offerings can take it further
        if (aura != null) {
            aura.hidden = stored < 1;
            float s = 0.75f + 0.5f * Math.min(1, stored / 12000), up = 0.25f + 0.95f * (float) Math.sqrt(Math.min(1, stored / 8000));
            if (Math.abs(s - aura.scale) + Math.abs(up - aura.tall) > 0.01f) { aura.scale = s; aura.tall = up; aura.place(); }
        }
    }

    /** Whether something put down here is on the altar. */
    boolean onAltar(float px, float pz) { return done && Math.hypot(px - x, pz - z) < 3.4; }
    boolean here(float px, float pz) { return Math.hypot(px - x, pz - z) < 14; }
    boolean onTable(float px, float pz) { float[] t = table(); return done && Math.hypot(px - t[0], pz - t[1]) < 4.5; }
    /** How many are hiding by the side door. */
    public int hiding() { int n = 0; for (Village v : from) for (Resident r : v.people) if (r.worship && r.hiding()) n++; return n; }

    // ---- the dance: round the altar, then facing it, arms raised, and then on their knees

    private static final float ROUND = 24, FACING = 40, RAISED = 52, INTO = 1.9f, KNEEL = 3.633f * 3, UP = 1.266f, LOOP = RAISED + INTO + KNEEL + UP;
    private static final float[] RINGS = {4.3f, 5.8f};
    private static final int[] ROOM = {12, 99};

    /** Where a dancer should be now: x, z, and the way to face as x, z. */
    float[] spot(Resident r) {
        int i = dancers.indexOf(r), left = dancers.size(), ring = 0;
        while (ring < RINGS.length - 1 && i >= ROOM[ring]) { i -= ROOM[ring]; left -= ROOM[ring]; ring++; }
        int n = Math.max(1, Math.min(ROOM[ring], left));
        float t = clock % LOOP, way = ring % 2 == 0 ? 1 : -1, gone = (float) Math.floor(clock / LOOP) * ROUND + Math.min(t, ROUND);
        double a = 2 * Math.PI * i / n + way * gone * 0.6 / RINGS[ring] + ring;
        float dx = (float) Math.cos(a), dz = (float) Math.sin(a), rr = RINGS[ring];
        return t < ROUND ? new float[] {x + dx * rr, z + dz * rr, -dz * way, dx * way} : new float[] {x + dx * rr, z + dz * rr, -dx, -dz};
    }

    /** What to do there, and how far into it they are. */
    String clip(boolean woman) {
        float t = clock % LOOP;
        String d = woman ? "P_F_DANCE_" : "P_M_DANCE_";
        return t < ROUND ? d + "C" : t < FACING ? d + "A" : t < RAISED ? d + "B" : t < RAISED + INTO ? "P_INTO_PRAY" : t < RAISED + INTO + KNEEL ? "P_PRAY" : "P_OUT_OF_PRAY";
    }
    float into() {
        float t = clock % LOOP;
        return t < RAISED ? t % 4 : t < RAISED + INTO ? t - RAISED : t < RAISED + INTO + KNEEL ? (t - RAISED - INTO) % 3.633f : t - RAISED - INTO - KNEEL;
    }
}
