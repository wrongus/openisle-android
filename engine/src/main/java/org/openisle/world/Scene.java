package org.openisle.world;

import java.util.ArrayList;
import java.util.List;
import org.openisle.creature.Creature;
import org.openisle.format.AnimationArchive;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ModelArchive.Part;
import org.openisle.format.ObjectInfo;
import org.openisle.format.Pose;

/** A map ready to draw: the land plus everything standing on it. */
public final class Scene {
    /** One copy of a model in the world. */
    public static final class Instance {
        public Model model;
        public boolean hidden, held;
        /** Only half there: a miracle hides it. */
        public boolean ghost;
        /** 1 = well or whole, 0 = dead or in ruins. */
        public float health = 1;
        /** In a quest script's care: nothing else should steer, eat or tidy it away. */
        public boolean scripted;
        /** Not to be picked up. */
        public boolean fixed;
        public final Placement placement;
        public float x, y, z, yaw;
        public float scale;
        /** Stretches it upwards: how full a store is, how high the wheat stands. */
        public float tall = 1;
        /** How solid its see-through parts are: 1 = as they were made. */
        public float fade = 1;
        public final float[] m = new float[9];     // 3x3, model axes in rows, without scale
        public final Pose pose = new Pose();
        public float light;                        // baked ground light, 0..1
        /** What goes about with it, such as its eyes and hair, set out for whoever looks from there; or null. */
        public interface Worn { List<Instance> on(Instance body, float x, float y, float z); }
        public Worn worn;
        private final float[] tilt;

        public Instance(Model model, Placement p, float y, float light) {
            this.model = model;
            this.placement = p;
            this.x = p.x;
            this.y = y;
            this.z = p.z;
            this.yaw = p.yaw;
            this.scale = p.scale;
            this.light = light;
            float cx = (float) Math.cos(p.tiltX), sx = (float) Math.sin(p.tiltX), cz = (float) Math.cos(p.tiltZ), sz = (float) Math.sin(p.tiltZ);
            tilt = new float[] {cz, sz, 0, -sz * cx, cz * cx, sx, sz * sx, -cz * sx, cx}; // about z, then x
            place();
        }

        public boolean planned() { return ghost || placement.kind == Kind.PLANNED; }

        /** Sets it straight. */
        public void upright() {
            java.util.Arrays.fill(tilt, 0);
            tilt[0] = tilt[4] = tilt[8] = 1;
            place();
        }

        /** Leaves it standing crooked. */
        public void lean(float by) {
            float c = (float) Math.cos(by), s = (float) Math.sin(by);
            for (int i = 0; i < 3; i++) {
                float a = tilt[3 + i], b = tilt[6 + i];
                tilt[3 + i] = a * c + b * s;
                tilt[6 + i] = b * c - a * s;
            }
            place();
        }

        /** Updates the matrix after yaw changes. */
        public void place() {
            float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
            for (int r = 0; r < 9; r += 3) {
                m[r] = tilt[r] * c - tilt[r + 2] * s;
                m[r + 1] = tilt[r + 1];
                m[r + 2] = tilt[r] * s + tilt[r + 2] * c;
            }
            if (tall != 1) for (int i = 3; i < 6; i++) m[i] *= tall;
        }
    }

    /** These things and all that they wear, as seen from a place. */
    public static List<Instance> dressed(List<Instance> list, float x, float y, float z) {
        List<Instance> all = null;
        for (Instance i : list) if (i.worn != null && !i.hidden) {
            if (all == null) all = new ArrayList<>(list);
            all.addAll(i.worn.on(i, x, y, z));
        }
        return all == null ? list : all;
    }

    public final Terrain terrain;
    public final List<Placement> placements;
    public final List<Instance> instances = new ArrayList<>();
    /** Placements with no known model, drawn as simple shapes. */
    public final List<Placement> unknown = new ArrayList<>();

    /** The way to another land, while it is open. */
    public Vortex vortex;
    /** The game's square pictures by name; gives null for those that aren't there. */
    public java.util.function.Function<String, org.openisle.format.ModelArchive.Texture> pictures = n -> null;
    public final List<Creature> creatures = new ArrayList<>();
    public final Flights flights = new Flights(this);
    public final Solids solids = new Solids(this);
    /** Whoever is listening for knocks and cries. */
    public interface Ear { void heard(String what, Instance who, float force); }
    public Ear ear = (what, who, force) -> { };
    /** The spirits, while they are out. */
    public final List<Instance> guides = new ArrayList<>();
    /** The player's hand, or null. Drawn last, as its wrist is see-through. */
    public Instance hand;
    /** Grain, rain, fire and light. */
    public final Sparks sparks = new Sparks();
    /** The player's miracles, or null on maps without a temple. */
    /** The creature's leash, or null where there is no pen for it. */
    public Leash leash;
    private final java.util.Map<String, Long> deeds = new java.util.HashMap<>();
    /** The player has done something: whichever creatures see it may learn from it. The same thing over and over counts once every few seconds. */
    public void deed(String what, float x, float z) {
        long now = System.nanoTime();
        Long was = deeds.get(what);
        if (was != null && now - was < 4_000_000_000L) return;
        deeds.put(what, now);
        for (Creature c : creatures) if (!c.guest) c.deeds.watch(what, x, z);
    }
    public Miracles miracles;
    /** How good or evil everyone is. */
    public final Morality morals = new Morality(this);
    /** Tyke, while he is back in his egg: his kind, then all there is to know of him; or null. */
    public List<String> tucked;
    /** Where creatures have trodden. */
    public final Prints prints = new Prints(this);
    /** The game's own effects. */
    public final Effects effects = new Effects(this);
    /** What has happened so far. */
    public final Tally tally = new Tally();
    /** The villages, or null on maps without any. */
    public Villages villages;
    /** Null when there are no animations to play. */
    public final Life life;

    /** Without models and info everything is drawn as simple shapes; without clips nothing moves. */
    public Scene(Terrain terrain, List<Placement> placements, ModelArchive models, ObjectInfo info, AnimationArchive clips) {
        this.terrain = terrain;
        this.placements = placements;
        morals.rules(info);
        for (Placement p : placements) {
            Model m = models == null || info == null ? null : models.model(info.model(p));
            if (m == null) unknown.add(p);
            else {
                float y = terrain.heightAt(p.x, p.z) + p.lift;
                Instance i = new Instance(m, p, y, terrain.lightAt(p.x, p.z));
                if (p.command.equals("CREATE_NEW_BIG_FOREST")) i = new Instance(drape(i), p, y, i.light);
                instances.add(i);
            }
        }
        life = clips == null ? null : new Life(this, clips);
    }

    /** Adds a building once the map is made, in place of whatever simple shape stood there. */
    public Instance build(Model m, Placement p) {
        unknown.remove(p);
        Placement q = new Placement(Kind.BUILDING, "CREATE_CITADEL", "", p.x, p.z);
        q.owner = p.owner;
        q.yaw = p.yaw;
        q.scale = p.scale;
        Instance i = new Instance(m, q, terrain.heightAt(p.x, p.z), terrain.lightAt(p.x, p.z));
        instances.add(i);
        if (life != null) life.add(i);
        return i;
    }

    /** The game's skies, or null for a plain one; and the hour, which chooses between them. */
    public org.openisle.format.SkyFiles sky;
    public float hour = 12;
    /** Whether distance leaves everything clear. */
    public boolean clear;

    /** How much of the sky is day, dusk and night at this hour. */
    public float[] times() {
        float h = hour % 24, dusk = Math.max(near(h, 6.5f), near(h, 19)), day = h > 6.5f && h < 19 ? 1 - dusk : 0;
        return new float[] {day, dusk, Math.max(0, 1 - dusk - day)};
    }

    private static float near(float h, float at) { return Math.max(0, Math.min(1, 2.2f - Math.abs(h - at))); }

    /** The player's own temple, or null. */
    public Instance temple;
    /** How many things the map itself put here; anything after these came later. */
    public int scripted;

    /** Every stream's points, for drinking from. */
    public final List<float[]> water = new ArrayList<>();

    /** Lays each stream over the ground as a ribbon. Width and colour are our own. */
    public void addStreams(Iterable<List<float[]>> streams) {
        for (List<float[]> line : streams) {
            if (line.size() < 2) continue;
            float[] o = line.get(0);
            List<float[]> p = new ArrayList<>();
            for (int i = 0; i + 1 < line.size(); i++) {
                float[] a = line.get(i), b = line.get(i + 1);
                double d = Math.hypot(b[0] - a[0], b[1] - a[1]);
                if (d > 400) continue;
                int n = Math.max(1, (int) Math.ceil(d / 2.5));
                for (int k = 0; k < n; k++) p.add(new float[] {a[0] + (b[0] - a[0]) * k / n, a[1] + (b[1] - a[1]) * k / n});
                water.add(a);
            }
            if (p.size() < 2) continue;
            Part q = new Part();
            q.detail = Part.NEAR | Part.MIDDLE | Part.FAR;
            q.colour = 0x3F86A8;
            int n = p.size();
            q.pos = new float[n * 6];
            q.normal = new float[n * 6];
            q.uv = new float[n * 4];
            q.shade = new float[n * 2];
            q.index = new int[(n - 1) * 6];
            Model m = new Model();
            for (int i = 0; i < n; i++) {
                float[] a = p.get(Math.max(0, i - 1)), b = p.get(Math.min(n - 1, i + 1)), c = p.get(i);
                float dx = b[0] - a[0], dz = b[1] - a[1], l = Math.max(0.01f, (float) Math.hypot(dx, dz));
                for (int s = 0; s < 2; s++) {
                    float w = s == 0 ? 1.3f : -1.3f, x = c[0] - dz / l * w, z = c[1] + dx / l * w;
                    int k = (i * 2 + s) * 3;
                    q.pos[k] = x - o[0];
                    q.pos[k + 1] = Math.max(terrain.heightAt(x, z), terrain.heightAt(c[0], c[1])) + 0.25f;
                    q.pos[k + 2] = z - o[1];
                    q.normal[k + 1] = 1;
                    q.shade[i * 2 + s] = terrain.lightAt(x, z);
                    m.radius = Math.max(m.radius, (float) Math.sqrt(q.pos[k] * q.pos[k] + q.pos[k + 1] * q.pos[k + 1] + q.pos[k + 2] * q.pos[k + 2]));
                }
                if (i + 1 < n) {
                    int[] t = {i * 2, i * 2 + 1, i * 2 + 2, i * 2 + 1, i * 2 + 3, i * 2 + 2};
                    System.arraycopy(t, 0, q.index, i * 6, 6);
                }
            }
            m.parts.add(q);
            instances.add(new Instance(m, new Placement(Kind.OBJECT, "CREATE_STREAM", "Stream", o[0], o[1]), 0, 1));
        }
    }

    public void step(float dt) {
        if (life != null) life.step(dt);
        for (Creature c : creatures) c.step(dt);
        if (villages != null) villages.step(dt);
        flights.step(dt);
        prints.step(dt);
        solids.step(dt);
        if (miracles != null) miracles.step(dt);
        if (vortex != null) { vortex.step(dt); if (vortex.over) vortex = null; }
        effects.step(dt);
        morals.step(dt);
        morals.flock(dt);
        sparks.step(dt);
    }

    /** Forest canopies are sheets over 100 m wide that follow the ground: a copy fitted to where this one stands. */
    Model drape(Instance i) {
        Model out = new Model();
        for (Part p : i.model.parts) {
            Part q = new Part();
            q.detail = p.detail;
            q.normal = p.normal;
            q.uv = p.uv;
            q.index = p.index;
            q.texture = p.texture;
            q.colour = p.colour;
            q.alphaCut = p.alphaCut;
            q.pos = p.pos.clone();
            for (int v = 0; v < q.pos.length; v += 3) {
                float x = q.pos[v], y = q.pos[v + 1], z = q.pos[v + 2];
                float wx = i.x + (x * i.m[0] + z * i.m[6]) * i.scale, wz = i.z + (x * i.m[2] + z * i.m[8]) * i.scale;
                q.pos[v + 1] = y += (terrain.heightAt(wx, wz) - i.y) / i.scale;
                out.radius = Math.max(out.radius, (float) Math.sqrt(x * x + y * y + z * z));
            }
            out.height = i.model.height;
            out.parts.add(q);
        }
        return out;
    }
}
