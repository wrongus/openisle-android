package org.openisle.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.openisle.format.EffectFile;
import org.openisle.format.EffectFile.Thing;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ModelArchive.Part;
import org.openisle.format.ModelArchive.Texture;
import org.openisle.world.Scene.Instance;

/**
 * Plays the game's own effects, as their files describe them. An effect has up to 25 groups of rules. A bunch is one
 * live group: it holds motes and runs the group's rules on them. A rule may give a new mote bunches of its own, and a
 * bunch under a "hierarchy" group moves, turns and grows with the mote it is on.
 *
 * What each rule does is ported from openblack (https://github.com/raffclar/openblack, GPL-3.0): ParticleEffect,
 * ParticleClassRegistry and the Particle*Rules. Rules that aren't here are passed over.
 */
public final class Effects {
    private static final int GROUPS = 25;
    private static final float TAU = (float) (2 * Math.PI);

    private final Scene scene;
    /** The bytes of an effect by its name without SF_, or null. */
    public Function<String, byte[]> files = n -> null;
    /** A body by the name the effects give it, or null. */
    public Function<String, Model> bodies = n -> null;
    public int own = 0xFFFFFF;
    public final List<Effect> all = new ArrayList<>();
    private final Map<String, EffectFile> read = new HashMap<>();

    Effects(Scene scene) { this.scene = scene; }

    private EffectFile file(String name) {
        return read.computeIfAbsent(name, n -> {
            byte[] b = files.apply(n);
            try { return b == null ? null : EffectFile.read(b); } catch (java.io.IOException | RuntimeException e) { return null; }
        });
    }

    /** Whether the player's game has this one. */
    public boolean has(String name) { return file(name) != null; }

    /** Starts one, or returns null if the game's files don't have it. */
    public Effect start(String name, float x, float y, float z, float size) {
        EffectFile f = file(name);
        if (f == null) return null;
        Effect e = new Effect(f, x, y, z, size);
        all.add(e);
        return e;
    }

    void step(float dt) {
        for (Effect e : new ArrayList<>(all)) {
            for (float left = dt; left > 1e-5f; left -= 0.05f) e.step(Math.min(left, 0.05f));
            if (e.finished()) { e.gone(); all.remove(e); }
        }
    }

    // ---- what a renderer needs

    /** A flat picture that faces the camera, or lies on the ground. */
    public static final class Puff {
        public String sheet;
        public boolean bright, flat, base;
        public float x, y, z, half, tall, angle, ox, oy, alpha;
        public int cell, row, colour;
    }
    /** Light on the ground. */
    public static final class Glow { public float x, z, r, red, green, blue; }

    public void show(List<Puff> puffs, List<Glow> glows) { for (Effect e : all) for (Bunch b : e.roots) e.show(b, puffs, glows); }

    // ---- the parts of an effect

    private interface Rule { boolean run(Bunch b, Slot s); }
    private interface Each { boolean run(Mote m, float[] own); }

    private static final class Slot {
        Rule rule;
        String when;
        boolean stops, makes, first = true, off;
        float a, b, c, d;
        float[] at;
    }

    private static final class Bunch {
        int group;
        Mote on;
        float born, alpha = 255;
        boolean within;                            // in the frame of the mote it is on
        final List<Slot> slots = new ArrayList<>();
        final List<Mote> motes = new ArrayList<>();
    }

    private static final class Mote {
        Bunch in;
        Kindred of;
        float x, y, z, vx, vy, vz, born, size = 1, grown = 1, wide = 1, tall = 1, frame, rate;
        int red, green, blue, alpha;
        boolean moving, visible = true, struck;
        float[] turn = {1, 0, 0, 0, 1, 0, 0, 0, 1}; // where its axes point, one after another
        final List<Bunch> under = new ArrayList<>();
        final Map<Object, float[]> own = new HashMap<>(4);
        Instance body, target;
        // Where it was last seen.
        float wx, wy, wz, ws;
        float[] wt = turn;
    }

    /** A kind of particle. */
    private static final class Kindred {
        String kind, sheet, mesh;
        Model model;
        int red, green, blue, alpha, offset, row, frames, first, light;
        boolean random, plays, loops, bright, flat, base, anyFirst, player, tint;
        float size, rate, tall, ox, oy, slideU, slideV, least;
        int span;
    }

    public final class Effect {
        private final EffectFile file;
        public float x, y, z, size;
        /** How strong it is, 0 to 1; where the hand is; and whether it is still being cast. */
        public float power = 1, hx, hy, hz;
        public boolean casting = true;
        /** What it works on. */
        public final List<Instance> targets = new ArrayList<>();
        /** Something else carries its first mote: here, this fast, and it has come to grief. */
        public float[] ride;
        public boolean struck;
        private float age, dt, closed = -1;
        private final float lasts;
        private final boolean ends;
        private final boolean[] frames = new boolean[GROUPS];
        private final List<List<Thing>> groups = new ArrayList<>();
        private final Map<String, Kindred> kinds = new HashMap<>();
        private final Map<String, Float> numbers = new HashMap<>();
        private final List<Bunch> roots = new ArrayList<>();
        private int count = 1;

        private Effect(EffectFile f, float x, float y, float z, float size) {
            file = f;
            this.x = hx = x; this.y = hy = y; this.z = hz = z; this.size = size;
            lasts = f.head.f("MaxSpellAge", -1);
            ends = f.head.b("DeleteOnCloseDown", false);
            int[] h = f.head.list("Hierarchies"), first = f.head.list("InitiallyCreated");
            for (int i = 0; i < GROUPS; i++) { frames[i] = i < h.length && h[i] != 0; groups.add(new ArrayList<>()); }
            for (Thing t : f.things) if (t.has("Group")) { int g = t.i("Group", 0); if (g >= 0 && g < GROUPS) groups.get(g).add(t); }
            for (int i = 0; i < GROUPS && i < first.length; i++) if (first[i] != 0) bunch(i, null, roots);
        }

        /** It is over: what is left of it dies away. */
        public void close() { if (closed < 0) { closed = age; casting = false; } }
        public boolean closing() { return closed >= 0; }
        public void at(float x, float y, float z) { this.x = hx = x; this.y = hy = y; this.z = hz = z; }

        private boolean finished() {
            if (lasts > 0 && age > lasts || closed >= 0 && (ends || age - closed > 12)) return true;
            if (count > 0) return false;
            for (Bunch b : roots) if (maker(b)) return false;
            return true;
        }
        private boolean maker(Bunch b) {
            for (Slot s : b.slots) if (!s.off && s.makes && !(closed >= 0 && s.stops)) return true;
            for (Mote m : b.motes) for (Bunch u : m.under) if (maker(u)) return true;
            return false;
        }

        private void gone() { for (Bunch b : roots) drop(b); }
        private void drop(Bunch b) { for (Mote m : b.motes) drop(m); b.motes.clear(); }
        private void drop(Mote m) { if (m.body != null) { m.body.hidden = true; scene.instances.remove(m.body); m.body = null; } for (Bunch u : m.under) drop(u); }

        // ---- numbers and questions

        private float number(String name, float or) { return name.isEmpty() ? or : numbers.getOrDefault(name, or); }

        private void count() {
            for (Thing t : file.things) {
                if (!t.kind.endsWith("FloatProvider")) continue;
                float v = 1, by = t.f("ScaleBy", 1);
                switch (t.kind) {
                    case "ConstFloatProvider": v = t.f("ConstValue", 1); break;
                    case "RenderHandScaleFloatProvider": v = size * by; break;
                    case "RenderHandScaleTimesStrengthFloatProvider": v = size * power * by; break;
                    default: v = (t.kind.startsWith("Magnitude") ? size : 1) * (t.kind.contains("Strength") ? power : 1) * by;
                        v = Math.max(t.f("Minimum", -1e6f), Math.min(t.f("Maximum", 1e6f), v));
                }
                numbers.put(t.name, v);
            }
        }

        private float age(Mote m) { return age - m.born; }

        /** m may be null when it is asked of the whole bunch: what only a mote can answer is then taken to hold. */
        private boolean holds(String name, Bunch b, Mote m) {
            Thing t = name.isEmpty() ? null : file.find(name);
            if (t == null) return true;
            boolean yes;
            float old = age - b.born;
            switch (t.kind) {
                case "EventConditionTrueOnCloseDown": yes = closed >= 0; break;
                case "EventConditionCollectionDelay": yes = old > t.f("DelayTime", 0); break;
                case "EventConditionCollectionLimitedTime": yes = old >= t.f("StartTime", 0) && old < t.f("StopTime", 0); break;
                case "EventConditionTrueWhenEnabled": yes = casting; break;
                case "EC_DeflectionInCollectionsHierarchy": yes = struck; break;
                case "EventAlways": yes = true; break;
                default:
                    if (m == null) return true;
                    switch (t.kind) {
                        case "EventConditionAtomDelay": yes = age(m) > t.f("DelayTime", 0); break;
                        case "EventConditionAtomLimitedTime": yes = age(m) >= t.f("StartTime", 0) && age(m) < t.f("StopTime", 0); break;
                        case "EventConditionAtomInUse": yes = m.visible; break;
                        case "EventConditionAtomBelowSpeed": yes = m.vx * m.vx + m.vy * m.vy + m.vz * m.vz < t.f("CutOffSpeed", 0) * t.f("CutOffSpeed", 0); break;
                        case "EventConditionAtomBelowHeight": { float[] p = place(m); yes = p[1] - scene.terrain.heightAt(p[0], p[2]) < t.f("CutOffHeight", 0); break; }
                        case "EventConditionAtomCloseWater": { float[] p = place(m); yes = scene.terrain.heightAt(p[0], p[2]) < Terrain.SEA && p[1] < Terrain.SEA + t.f("CutOffHeight", 0); break; }
                        case "EventConditionAtomHasBeenDeflected": case "EC_DeflectionInAtomsHierarchy": yes = struck || m.struck; break;
                        case "EC_AtomAlphaAbove": yes = m.alpha > t.i("AlphaValue", 0); break;
                        case "EventConditionFireBallSteam": yes = false; break;
                        default: return true;
                    }
            }
            return yes != t.b("InvertResponse", false);
        }

        // ---- places

        /** Where a mote is in the world. */
        private float[] place(Mote m) { return out(m.in, m.x, m.y, m.z); }

        private float[] out(Bunch b, float px, float py, float pz) {
            float[] p = {px, py, pz};
            if (b.within) for (Mote a = b.on; a != null; a = a.in.on) if (frames[a.in.group]) {
                float s = a.size * a.grown, u = p[0] * s, v = p[1] * s * a.tall, w = p[2] * s;
                float[] t = a.turn;
                p[0] = a.x + t[0] * u + t[3] * v + t[6] * w;
                p[1] = a.y + t[1] * u + t[4] * v + t[7] * w;
                p[2] = a.z + t[2] * u + t[5] * v + t[8] * w;
            }
            return p;
        }

        private float[] origin(Bunch b) { return b.on == null ? new float[] {x, y, z} : place(b.on); }

        private void bunch(int g, Mote on, List<Bunch> into) {
            Bunch b = new Bunch();
            b.group = g;
            b.on = on;
            b.born = age;
            b.within = on != null && (frames[on.in.group] || on.in.within);
            for (Thing t : groups.get(g)) { Slot s = slot(t); if (s != null) b.slots.add(s); }
            into.add(b);
        }

        private Mote mote(Bunch b, String kind, int[] next) {
            Mote m = new Mote();
            m.in = b;
            m.of = kind.isEmpty() ? null : kinds.computeIfAbsent(kind, this::kindred);
            m.born = age;
            if (b.on == null) { m.x = x; m.y = y; m.z = z; }
            else if (!frames[b.on.in.group]) { m.x = b.on.x; m.y = b.on.y; m.z = b.on.z; }
            m.red = m.green = m.blue = m.alpha = 255;
            Kindred k = m.of;
            if (k != null) {
                m.red = k.red; m.green = k.green; m.blue = k.blue; m.alpha = k.alpha;
                if (k.player) { m.red = m.red * (own >> 16 & 255) >> 8; m.green = m.green * (own >> 8 & 255) >> 8; m.blue = m.blue * (own & 255) >> 8; }
                m.size = k.size * (k.random ? k.least > 0 ? k.least / k.size + Sparks.any() * (1 - k.least / k.size) : 0.5f + Sparks.any() : 1);
                m.tall = k.tall;
                m.frame = k.anyFirst ? (int) (Sparks.any() * k.frames) : k.first;
                m.rate = k.rate;
                m.moving = k.plays;
                if (k.model != null) body(m);
            }
            b.motes.add(m);
            for (int g : next) if (g >= 0 && g < GROUPS) bunch(g, m, m.under);
            return m;
        }

        private Kindred kindred(String name) {
            Thing t = file.find(name);
            if (t == null) return null;
            Kindred k = new Kindred();
            k.kind = t.kind;
            k.red = t.i("ColorR", 255); k.green = t.i("ColorG", 255); k.blue = t.i("ColorB", 255); k.alpha = t.i("ColorA", 255);
            k.player = t.b("UsePlayerColor", false);
            k.size = t.f("InitialScale", 1);
            k.random = t.b("RandomiseScale", false);
            k.least = t.f("InitialScaleMin", 0);
            k.loops = t.b("LoopAnim", true);
            k.sheet = t.file("TextureFileName");
            k.offset = t.i("FileOffset", 0);
            k.row = Math.max(1, t.i("NumSpritesPerRow", 8));
            k.frames = Math.max(1, t.i("NumFrames", 1));
            k.first = t.i("InitFrame", 0);
            k.anyFirst = t.b("RandomiseInitFrame", false);
            k.rate = t.f("FrameRate", 1);
            k.plays = t.b("PlayAnim", false);
            k.bright = t.b("UseAdditiveAlpha", true);
            k.tall = t.f("StretchVertically", 1);
            k.flat = t.b("SetHorozontal", false);
            k.base = t.b("CentreAtBase", false);
            k.ox = t.f("SpriteOriginX", 0); k.oy = t.f("SpriteOriginY", 0);
            k.slideU = t.f("SlideU", 0); k.slideV = t.f("SlideV", 0);
            k.span = t.i("TextureWidth", 256);
            if (k.kind.equals("ParticleMistCreator")) { // soft clouds; the game bends a sheet for them
                k.sheet = "S_SpriteSheet3";
                k.frames = 16; k.offset = 16; k.row = 8; k.anyFirst = true; k.plays = true; k.rate = 12;
                k.bright = false;
                k.tall = 0.7f;
                k.size *= MIST;
                k.least *= MIST;
            }
            if (k.kind.equals("ParticleLightMapCreator")) k.light = t.i("Pitch", 6);
            if (k.kind.startsWith("ParticleMeshCreator")) {
                k.mesh = t.s("MeshEnum").equals("MSH_INVALID") ? t.file("MeshFileName") : t.s("MeshEnum");
                k.model = bodies.apply(k.mesh);
                if (!k.kind.equals("ParticleMeshCreatorAnimTextured")) k.plays = false;
                if (!t.has("UseAdditiveAlpha")) k.bright = false;
                k.tint = t.b("MeshChangeMaterialProps", false) || k.kind.equals("ParticleMeshCreatorAnimTextured");
            }
            return k;
        }

        // ---- a step

        private void step(float dt) {
            this.dt = dt;
            count();
            for (int i = 0; i < roots.size(); i++) run(roots.get(i));
            count = 0;
            for (Bunch b : roots) after(b);
            age += dt;
        }

        private void run(Bunch b) {
            for (Slot s : b.slots) {
                if (s.off) continue;
                if (closed >= 0 && s.stops) { s.off = true; continue; }
                if (!s.when.isEmpty() && !holds(s.when, b, null)) continue;
                if (!s.rule.run(b, s)) s.off = true;
            }
            for (int i = 0; i < b.motes.size(); i++) { List<Bunch> u = b.motes.get(i).under; for (int j = 0; j < u.size(); j++) run(u.get(j)); }
        }

        private void after(Bunch b) {
            count += b.motes.size();
            for (Mote m : b.motes) {
                if (m.moving) m.frame += m.rate * dt;
                float[] p = place(m);
                m.wx = p[0]; m.wy = p[1]; m.wz = p[2];
                m.ws = m.size * m.grown;
                m.wt = m.turn;
                if (b.within) for (Mote a = b.on; a != null; a = a.in.on) if (frames[a.in.group]) { m.ws *= a.size * a.grown; m.wt = times(a.turn, m.wt); }
                if (m.body != null) pose(m, b);
                for (Bunch u : m.under) after(u);
            }
        }

        // ---- bodies

        private void body(Mote m) {
            Kindred k = m.of;
            Model n = new Model();
            for (Part p : k.model.parts) {
                Part q = new Part();
                q.detail = Part.NEAR | Part.MIDDLE | Part.FAR;
                q.pos = p.pos; q.normal = p.normal; q.uv = p.uv; q.index = p.index; q.texture = p.texture; q.colour = p.colour; q.alphaCut = p.alphaCut; q.blend = p.blend; q.light = p.light; q.shade = p.shade;
                if (k.tint) {
                    q.light = k.bright;
                    q.blend = true;
                    q.alphaCut = 0;
                    q.over = k.bright;
                    q.colour = 0xFF000000 | m.red << 16 | m.green << 8 | m.blue;
                    q.swirl = new float[] {0, 0, 0, 0, 0, 1};
                }
                n.parts.add(q);
            }
            n.radius = k.model.radius;
            n.height = k.model.height;
            m.body = new Instance(n, new Placement(Kind.OBJECT, "CREATE_TOOL", "", x, z), y, 1);
            m.body.scripted = m.body.fixed = true;
            scene.instances.add(m.body);
        }

        private void pose(Mote m, Bunch b) {
            Instance i = m.body;
            float solid = m.alpha * b.alpha / 65025f;
            i.x = m.wx; i.y = m.wy; i.z = m.wz;
            i.scale = Math.max(0.0001f, m.ws);
            i.hidden = solid < 0.004f || !m.visible || i.scale < 0.001f;
            for (int k = 0; k < 9; k++) i.m[k] = m.wt[k] * (k / 3 == 1 ? m.tall : m.wide);
            i.light = 1;
            i.fade = m.of.bright ? 1 : solid;
            for (Part p : i.model.parts) if (p.swirl != null) {
                float at = m.frame, u = m.of.slideU * at, v = m.of.slideV * at;
                if (m.of.frames > 1) { int c = Math.floorMod((int) at, m.of.frames), n = 256 / Math.max(1, m.of.span); u += c % n / (float) n; v += c / n / (float) n; }
                p.swirl[0] = u % 1; p.swirl[1] = v % 1;
                p.swirl[5] = m.of.bright ? solid : 1;
            }
        }

        private void show(Bunch b, List<Puff> puffs, List<Glow> glows) {
            for (Mote m : b.motes) {
                Kindred k = m.of;
                float a = m.alpha * b.alpha / 65025f;
                if (k != null && m.visible && a > 0.004f) {
                    if (k.light > 0) {
                        Glow g = new Glow();
                        g.x = m.wx; g.z = m.wz; g.r = k.light * 5;
                        g.red = m.red * a / 255; g.green = m.green * a / 255; g.blue = m.blue * a / 255;
                        if (k.sheet.contains("FireBall")) { g.red *= 0.6f; g.green *= 0.32f; g.blue *= 0.1f; }
                        glows.add(g);
                    } else if (k.kind.equals("ParticleSpriteCreator") || k.kind.equals("ParticleMistCreator")) {
                        Puff p = new Puff();
                        p.sheet = k.sheet; p.bright = k.bright; p.flat = k.flat; p.base = k.base;
                        p.x = m.wx; p.y = m.wy; p.z = m.wz; p.half = m.ws; p.tall = m.tall * m.wide;
                        p.angle = (float) Math.atan2(m.wt[2], m.wt[0]);
                        p.ox = k.ox; p.oy = k.oy; p.alpha = a;
                        p.colour = m.red << 16 | m.green << 8 | m.blue;
                        p.cell = k.offset + (k.loops ? Math.floorMod((int) Math.floor(m.frame), k.frames) : Math.max(0, Math.min(k.frames - 1, (int) m.frame)));
                        p.row = k.row;
                        puffs.add(p);
                    }
                }
                for (Bunch u : m.under) show(u, puffs, glows);
            }
        }

        // ---- the rules

        private Rule each(Object key, Each e) {
            return (b, s) -> {
                for (Iterator<Mote> i = b.motes.iterator(); i.hasNext(); ) {
                    Mote m = i.next();
                    if (!s.when.isEmpty() && !holds(s.when, b, m)) continue;
                    if (!e.run(m, m.own.get(key))) { drop(m); i.remove(); }
                }
                return true;
            };
        }

        private float[] ball() {
            for (;;) { float a = Sparks.about(1), b = Sparks.about(1), c = Sparks.about(1); if (a * a + b * b + c * c <= 1) return new float[] {a, b, c}; }
        }

        /** What a value that runs from one time to another is now; NaN when it is neither. */
        private float timed(float old, float from, float to, float a, float b) {
            if (old >= from && old <= to) return to > from ? a + (old - from) / (to - from) * (b - a) : b;
            return old > to && old - dt <= to ? b : Float.NaN;
        }

        private boolean due(Slot s, Bunch b, float often, int most, int total, boolean random) {
            float old = age - b.born;
            if (s.first) { s.first = false; s.a = old; }
            if (total != -1 && s.b >= total || s.a >= old + dt || most >= 0 && b.motes.size() > most) return false;
            s.b++;
            s.a += (random ? 0.5f + Sparks.any() : 1) / Math.max(0.001f, often);
            return true;
        }

        private void ground(Mote m, float up) { if (!m.in.within) m.y = scene.terrain.heightAt(m.x, m.z) + up; }

        private Slot slot(Thing t) {
            Slot s = new Slot();
            s.when = t.s("Condition");
            s.stops = t.b("RemoveOnCloseDown", false);
            Object key = t;
            String kind = t.s("PCreator"), scale = t.s("InitScaleFP");
            int[] next = t.list("NextGroups");
            float from = t.f("StartTime", 0), to = t.f("StopTime", 1), speed = t.f("Speed", 0), radius = t.f("Radius", 0);
            float ox = t.f("OffsetX", 0), oy = t.f("OffsetY", 0), oz = t.f("OffsetZ", 0);
            switch (t.kind) {
                // Making motes.
                case "CreateRuleAnAtom":
                    s.makes = true;
                    s.rule = (b, q) -> { Mote m = mote(b, kind, next); m.size *= number(scale, 1); m.x += ox; m.y += oy; m.z += oz; return false; };
                    break;
                case "CreateRuleSphere":
                    s.makes = true;
                    s.rule = (b, q) -> {
                        float r = radius * number(t.s("RadiusScaleFP"), 1);
                        for (int i = 0; i < t.i("NumAtoms", 1); i++) { Mote m = mote(b, kind, next); float[] p = ball(); m.size *= number(scale, 1); m.x += ox + p[0] * r; m.y += oy + p[1] * r; m.z += oz + p[2] * r; }
                        return false;
                    };
                    break;
                case "EmitterRuleSimple": case "EmitterRuleLightningSprite": case "DiskEmitter": case "SpreadingDiskEmitter": case "EmitterRuleConical": {
                    s.makes = true;
                    float often = t.f("EmissionFreq", 1), high = t.f("Height", 0), spread = t.f("Spread", 0), near = t.f("StartRadius", 0), far = t.f("StopRadius", 0);
                    int most = t.i("MaxAtoms", -1), total = t.i("MaxTotalAtomsToEmit", -1);
                    boolean random = t.b("Randomise", true), many = t.b("AllowMultipleEmits", false);
                    s.rule = (b, q) -> {
                        for (int i = 0; i < (many ? 40 : 1) && due(q, b, often, most, total, random); i++) {
                            Mote m = mote(b, kind, next);
                            float a = Sparks.any() * TAU, c = (float) Math.cos(a), d = (float) Math.sin(a);
                            if (t.kind.equals("DiskEmitter")) { float r = Sparks.any() * radius; m.x += c * r; m.z += d * r; m.y += high; }
                            else if (t.kind.equals("SpreadingDiskEmitter")) { float r = near + Sparks.any() * (far - near); m.x += c * r; m.z += d * r; m.y += high; }
                            else if (t.kind.equals("EmitterRuleConical")) {
                                float phi = Sparks.any() * spread, v = speed * (0.66f + 0.33f * Sparks.any()), w = (float) Math.sin(phi) * v, e = Sparks.any() * TAU, r = Sparks.any() * radius;
                                m.x += (float) Math.cos(e) * r; m.z += (float) Math.sin(e) * r;
                                m.vx = c * w; m.vy = (float) Math.cos(phi) * v; m.vz = d * w;
                            } else if (speed != 0) { float[] p = ball(); float n = (float) Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]), v = Sparks.any() * speed / Math.max(0.01f, n); m.vx = p[0] * v; m.vy = p[1] * v; m.vz = p[2] * v; }
                        }
                        return true;
                    };
                    break;
                }
                case "UR_WillowWisp": {
                    s.makes = true;
                    float die = t.f("DieAge", 1), top = t.f("MaxSpeed", 100), wild = t.f("RandomSpeed", 1), r0 = t.f("RandomRadiusMin", 0), r1 = t.f("RandomRadiusMax", 0), each = t.f("EmitDueToMovingDist", 10), cap = t.f("EmitDueToMovingMaxRate", 0), v = t.f("Speed", 1);
                    int most = t.i("MaxAtoms", -1);
                    boolean kills = t.b("DeleteAtomsAtDieAge", true), moves = t.b("EmitDueToMoving", false), turns = t.b("RandomiseInitOrientation", false);
                    String when = t.s("EmitConditionOfParent"), fit = t.s("AdjustInitialScale");
                    s.rule = (b, q) -> {
                        if (kills) for (Iterator<Mote> i = b.motes.iterator(); i.hasNext(); ) { Mote m = i.next(); if (age(m) > die) { drop(m); i.remove(); } }
                        float[] p = origin(b);
                        if (q.first) { q.first = false; q.at = p; }
                        float bx = b.on == null ? 0 : b.on.vx * v, by = b.on == null ? 0 : b.on.vy * v, bz = b.on == null ? 0 : b.on.vz * v, n = (float) Math.sqrt(bx * bx + by * by + bz * bz);
                        if (n > top) { bx *= top / n; by *= top / n; bz *= top / n; }
                        if (when.isEmpty() || b.on != null && holds(when, b.on.in, b.on)) {
                            float much = dt * most / die;
                            if (moves && each != 0) {
                                float far = (float) Math.sqrt((p[0] - q.at[0]) * (p[0] - q.at[0]) + (p[1] - q.at[1]) * (p[1] - q.at[1]) + (p[2] - q.at[2]) * (p[2] - q.at[2])) * number(fit, 1) / each;
                                much = Math.max(much, cap != 0 ? Math.min(far, cap * dt) : Math.min(far, 20));
                            }
                            float was = q.a;
                            q.a += much;
                            while (q.a - 1 > q.b) {
                                q.b++;
                                float k = Math.max(0, Math.min(1, (q.b - was) / Math.max(1e-6f, q.a - was)));
                                Mote m = mote(b, kind, next);
                                m.born -= k * dt;
                                float a = Sparks.any() * TAU, r = r1 > 0 ? r0 + Sparks.any() * (r1 - r0) : 0;
                                if (!b.within) { m.x = q.at[0] + (p[0] - q.at[0]) * k + (float) Math.cos(a) * r; m.y = q.at[1] + (p[1] - q.at[1]) * k; m.z = q.at[2] + (p[2] - q.at[2]) * k + (float) Math.sin(a) * r; }
                                float[] w = ball();
                                float f = Sparks.any() * wild * number(t.s("AdjustInitialRandomVel"), 1);
                                m.vx = bx + w[0] * f; m.vy = by + w[1] * f; m.vz = bz + w[2] * f;
                                if (turns) m.turn = about(1, Sparks.any() * TAU, about(0, Sparks.any() * TAU, m.turn));
                                m.size *= number(fit, 1);
                            }
                        }
                        q.at = p;
                        return true;
                    };
                    break;
                }
                case "CreateRuleFusedSphericalExplode":
                    s.makes = true;
                    s.rule = (b, q) -> {
                        if (age - b.born < t.f("FuseTime", 1)) return true;
                        float lo = number(t.s("MinSpeed"), 0), v = lo + Sparks.any() * (number(t.s("MaxSpeed"), 0) - lo), high = t.f("ScaleYSpeed", 1);
                        for (int i = 0; i < t.i("NumAtoms", 100); i++) {
                            Mote m = mote(b, kind, next);
                            float[] p = ball();
                            float n = Math.max(0.01f, (float) Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]));
                            m.vx = p[0] / n * v; m.vy = (t.b("OnlyHemisphere", false) ? Math.abs(p[1]) : p[1]) / n * v * high; m.vz = p[2] / n * v;
                        }
                        if (t.b("DisableParent", true) && b.on != null) b.on.visible = false;
                        return false;
                    };
                    break;
                case "UR_HandSprinkle":
                    s.rule = (b, q) -> {
                        float lift = t.f("InitSpeedYHumanPlayerCasting", 0), high = Math.min(hy, scene.terrain.heightAt(hx, hz) + 58);
                        if (q.first) { q.first = false; Mote m = mote(b, kind, next); m.x = hx; m.y = high; m.z = hz; }
                        for (Mote m : b.motes) { m.vx = m.vz = 0; m.vy = (high - m.y) / dt + lift; m.x = hx; m.y = high; m.z = hz; }
                        return true;
                    };
                    s.makes = true;
                    break;
                case "ER_MultiPickup": {
                    s.makes = true;
                    float often = t.f("EmitRate", 0), rise = Math.max(0.01f, t.f("RaiseTime", 0));
                    s.rule = (b, q) -> {
                        if (closed < 0) for (q.a += dt * often; q.b < q.a; q.b++) { Mote m = mote(b, kind, next); m.own.put(key, new float[] {hx + Sparks.about(1.5f), scene.terrain.heightAt(hx, hz), hz + Sparks.about(1.5f)}); }
                        for (Iterator<Mote> i = b.motes.iterator(); i.hasNext(); ) {
                            Mote m = i.next();
                            float k = age(m) / rise;
                            float[] p = m.own.get(key);
                            if (k > 1) { drop(m); i.remove(); continue; }
                            m.x = p[0] + (hx - p[0]) * k; m.y = p[1] + (hy - p[1]) * k; m.z = p[2] + (hz - p[2]) * k;
                        }
                        return true;
                    };
                    break;
                }
                case "CreateWithInitialDirection": // something else throws it: it goes where that is
                    s.makes = true;
                    s.rule = (b, q) -> { for (int i = 0; i < t.i("NumAtoms", 1); i++) mote(b, kind, next); return false; };
                    break;
                case "UpdateRuleGravityWithFloor":
                    s.rule = each(key, (m, o) -> { if (ride != null) { m.x = ride[0]; m.y = ride[1]; m.z = ride[2]; m.vx = ride[3]; m.vy = ride[4]; m.vz = ride[5]; } return true; });
                    break;
                case "UR_Trail": {
                    int n = t.i("NumAtoms", 10);
                    float longest = t.f("MaxTrailLength", 10), thin = t.f("FadeTailScale", 1);
                    s.rule = (b, q) -> {               // the same picture behind it, smaller and fainter
                        if (b.on == null) return false;
                        while (b.motes.size() < n) mote(b, kind, next);
                        float[] p = place(b.on);
                        if (q.at == null) { q.at = new float[90]; for (int i = 0; i < 90; i += 3) { q.at[i] = p[0]; q.at[i + 1] = p[1]; q.at[i + 2] = p[2]; } }
                        if ((q.a -= dt) <= 0) { q.a = 0.033f; System.arraycopy(q.at, 0, q.at, 3, 87); }
                        q.at[0] = p[0]; q.at[1] = p[1]; q.at[2] = p[2];
                        float gone = 0, step = longest * b.on.grown / n;
                        int k = 0;
                        for (int i = 0; i < n; i++) {
                            float want = (i + 1) * step;
                            for (; k < 28; k++) { float d = dist(q.at, k); if (gone + d >= want) break; gone += d; }
                            float d = dist(q.at, Math.min(28, k)), f = d < 1e-4f ? 0 : Math.max(0, Math.min(1, (want - gone) / d));
                            Mote m = b.motes.get(i);
                            int j = Math.min(28, k) * 3;
                            m.x = q.at[j] + (q.at[j + 3] - q.at[j]) * f; m.y = q.at[j + 1] + (q.at[j + 4] - q.at[j + 1]) * f; m.z = q.at[j + 2] + (q.at[j + 5] - q.at[j + 2]) * f;
                            float u = (i + 1f) / n;
                            m.grown = b.on.grown * (1 - u * thin);
                            m.alpha = (int) (b.on.alpha * (1 - u));
                            m.frame = b.on.frame;
                        }
                        return true;
                    };
                    break;
                }
                case "UR_HealSpellChakra": {
                    s.makes = true;
                    float up = t.f("AtomAgeMaxAlpha", 1), down = t.f("AtomAgeZeroAlpha", 3), most = t.f("MaxAlpha", 255);
                    s.rule = (b, q) -> {
                        for (; !targets.isEmpty(); ) { Instance i = targets.remove(targets.size() - 1); Mote m = mote(b, kind, next); m.target = i; }
                        for (Iterator<Mote> i = b.motes.iterator(); i.hasNext(); ) {
                            Mote m = i.next();
                            Instance o = m.target;
                            Bunch u = m.under.isEmpty() ? null : m.under.get(0);
                            if (o == null || o.hidden || u == null || u.motes.isEmpty() && age(m) > 0.1f) { drop(m); i.remove(); continue; }
                            m.x = o.x; m.y = o.y + o.model.height * o.scale / 2; m.z = o.z;
                            m.grown = o.model.radius * o.scale;
                            float old = age - u.born, k = old < up ? old / up : 1 - (old - up) / (down - up);
                            for (Mote w : u.motes) w.alpha = (int) (Math.max(0, Math.min(1, k)) * most);
                        }
                        return closed < 0 || !b.motes.isEmpty();
                    };
                    break;
                }
                case "UR_HealInHand":
                    s.rule = (b, q) -> {
                        float w = (float) Math.sin((age - b.born) * t.f("WiggleFreq", 1) * TAU);
                        for (int i = b.motes.size() - 1, k = 0; i >= 0; i--, k++) { Mote m = b.motes.get(i); float f = k % 2 == 0 ? w : -w; if (b.on != null) { m.x = b.on.x * f; m.y = b.on.y * f; m.z = b.on.z * f; } }
                        return true;
                    };
                    break;
                case "UR_CloudGather": s.makes = true; s.rule = clouds(t); break;
                case "UR_StormCast": s.makes = true; s.rule = swirl(t); break;

                // Taking them away.
                case "RemoveRuleOldAgeOnly": { float die = t.f("DieAge", 1); s.rule = each(key, (m, o) -> age(m) <= die); break; }
                case "RemoveRuleAfterCloseDown": { float wait = t.f("Delay", 0); s.rule = each(key, (m, o) -> !(closed >= 0 && age - closed > wait)); break; }
                case "RemoveRuleAfterConditionTrue": {
                    float wait = t.f("Delay", 0);
                    String when = t.s("ConditionForRemove");
                    s.rule = each(key, (m, o) -> { if (o == null && holds(when, m.in, m)) m.own.put(key, o = new float[] {age}); return o == null || age - o[0] <= wait; });
                    break;
                }
                case "RemoveRuleProb": { float f = t.f("RemoveFreq", 0); int least = t.i("MinAtoms", 0); s.rule = each(key, (m, o) -> !(m.in.motes.size() > least && Sparks.any() < dt * f)); break; }
                case "LandscapeCollide": s.rule = each(key, (m, o) -> { float[] p = place(m); return p[1] >= scene.terrain.heightAt(p[0], p[2]); }); break;

                // How they look.
                case "AR_FadeAlpha": { float a = t.i("StartAlpha", 255), z = t.i("StopAlpha", 0); s.rule = each(key, (m, o) -> { float v = timed(age(m), from, to, a, z); if (v == v) m.alpha = (int) v; return true; }); break; }
                case "AR_FadeAlphaWithHeightAboveLandscape": s.rule = each(key, (m, o) -> { float[] p = place(m); float k = Math.max(0, Math.min(1, (p[1] - scene.terrain.heightAt(p[0], p[2])) / t.f("RefHeight", 100))); m.alpha = (int) (t.f("AlphaAtZero", 255) * (1 - k) + t.f("AlphaAtRefHeight", 0) * k); return true; }); break;
                case "AR_FadeCollectionAlpha": {
                    float a = t.i("StartAlpha", 255), z = t.i("StopAlpha", 0);
                    boolean end = t.b("TimesAreAfterCloseDown", false), hold = t.b("SetAlphaAfterStopTime", false);
                    s.rule = (b, q) -> {
                        if (end && closed < 0) return true;
                        float old = end ? age - closed : age - b.born, v = timed(old, from, to, a, z);
                        if (v != v && hold && old > to) v = z;
                        if (v == v) b.alpha = Math.max(0, Math.min(255, v));
                        return true;
                    };
                    break;
                }
                case "SetCollectionAlpha": s.rule = (b, q) -> { b.alpha = Math.max(0, Math.min(255, number(t.s("Alpha"), 255))); return true; }; break;
                case "AR_FadeOutOnceConditionTrue": {
                    float over = Math.max(1e-4f, t.f("TimeToFadeOut", 1));
                    boolean fades = t.b("FadeAlpha", true), shrinks = t.b("ShrinkScale", false);
                    String when = t.s("ConditionStartFadeOut");
                    s.rule = each(key, (m, o) -> {
                        if (o == null && holds(when, m.in, m)) m.own.put(key, o = new float[] {age(m), m.alpha, m.grown});
                        if (o == null) return true;
                        float k = Math.max(0, Math.min(1, (age(m) - o[0]) / over));
                        if (fades) m.alpha = (int) (o[1] * (1 - k));
                        if (shrinks) m.grown = o[2] * (1 - k);
                        return true;
                    });
                    break;
                }
                case "UR_ChangeScale": { float a = t.f("StartScale", 1), z = t.f("StopScale", 1); s.rule = each(key, (m, o) -> { float v = timed(age(m), from, to, a, z); if (v == v) m.grown = v; return true; }); break; }
                case "UR_ChangeScaleXYZ": s.rule = each(key, (m, o) -> { float v = timed(age(m), from, to, t.f("StartScaleXZ", 1), t.f("StopScaleXZ", 1)), w = timed(age(m), from, to, t.f("StartScaleY", 1), t.f("StopScaleY", 1)); if (v == v) m.wide = v; if (w == w) m.tall = w; return true; }); break;
                case "SetScale": s.rule = each(key, (m, o) -> { m.grown = number(t.s("Scale"), 1); return true; }); break;
                case "SetAtomAlpha": s.rule = each(key, (m, o) -> { m.alpha = (int) Math.max(0, Math.min(255, number(t.s("Alpha"), 255))); return true; }); break;
                case "SetAtomHasBeenDeflected": s.rule = each(key, (m, o) -> { if (ride == null) m.struck = true; return true; }); break; // whoever carries it says so
                case "UR_VapourEndEffect": s.rule = each(key, (m, o) -> { m.grown = number(t.s("ScaleFactor"), 1);
                    Mote a = m.in.on;                  // a patch of a ball: it faces outwards
                    if (a != null) { float d = Math.max(1e-4f, (float) Math.sqrt(a.x * a.x + a.y * a.y + a.z * a.z)); m.turn = about(1, (float) -Math.atan2(a.z, a.x), about(2, (float) Math.asin(a.y / d) - TAU / 4, new float[] {1, 0, 0, 0, 1, 0, 0, 0, 1})); }
                    return true; }); break;

                // How they move.
                case "UpdateRuleGravity": {
                    float g = t.f("Gravity", 10), top = t.f("MaxSpeed", 100), damp = t.b("UseDamping", false) ? t.f("Damping", 0) : 0;
                    s.rule = each(key, (m, o) -> {
                        float k = 1 - dt * damp;
                        m.vx *= k; m.vy *= k; m.vz *= k;
                        m.vy -= Math.max(0, Math.min(1, m.vy + top)) * g * dt;
                        m.x += m.vx * dt; m.y += m.vy * dt; m.z += m.vz * dt;
                        return true;
                    });
                    break;
                }
                case "UR_UpdatePosnFromVelocity": s.rule = each(key, (m, o) -> { m.x += m.vx * dt; m.y += m.vy * dt; m.z += m.vz * dt; return true; }); break;
                case "UR_GustyWind": {
                    float often = t.f("NoiseFreq", 1), v = t.f("WindSpeed", 1), damp = t.f("Damping", 0);
                    boolean eases = t.b("SimWind", false);
                    s.rule = each(key, (m, o) -> {
                        float wx = (float) Math.sin(m.x * often * 0.31 + m.y * 0.7 + age * 0.9) * v, wz = (float) Math.sin(m.z * often * 0.27 + m.y * 0.6 + 2) * v;
                        if (eases) { m.vx += (wx - m.vx) * damp * dt; m.vz += (wz - m.vz) * damp * dt; } else { m.vx += wx * dt; m.vz += wz * dt; }
                        m.x += m.vx * dt; m.y += m.vy * dt; m.z += m.vz * dt;
                        return true;
                    });
                    break;
                }
                case "UpdateRuleRotatePrincipalAxis": { int axis = Math.max(0, Math.min(2, t.i("AxisChosen", 1))); float v = t.f("AngularVel", 0); s.rule = each(key, (m, o) -> { m.turn = about(axis, -dt * v, m.turn); return true; }); break; }
                case "AppearanceRuleTumble": {
                    float by = t.f("TumbleSpeed", 0), top = t.b("RestrictMaxRotation", false) ? t.f("MaxTumbleSpeed", 0) : 1e6f;
                    s.rule = each(key, (m, o) -> { float v = Math.min(top, (float) Math.sqrt(m.vx * m.vx + m.vy * m.vy + m.vz * m.vz) * by); m.turn = about(Math.abs(m.vz) < Math.abs(m.vx) ? 2 : 0, v * dt, m.turn); return true; });
                    break;
                }
                case "UR_OrientSpriteWithRandomAngle": s.rule = each(key, (m, o) -> { if (o == null) { m.own.put(key, new float[1]); m.turn = about(1, -(Sparks.about(1) * t.f("RandomAngle", 0) + t.f("DefaultAngle", 0)), new float[] {1, 0, 0, 0, 1, 0, 0, 0, 1}); } return true; }); break;
                case "FollowOrigin": s.rule = each(key, (m, o) -> { m.x = m.in.within ? 0 : x; m.y = m.in.within ? 0 : y; m.z = m.in.within ? 0 : z; return true; }); break;
                case "UR_FollowParent":
                    s.rule = each(key, (m, o) -> { Mote a = m.in.on; if (a == null) return true; boolean in = frames[a.in.group]; m.x = in ? 0 : a.x; m.y = in ? 0 : a.y; m.z = in ? 0 : a.z; m.vx = a.vx; m.vy = a.vy; m.vz = a.vz; return true; });
                    break;
                case "UR_FollowLocalHand": case "UR_FollowCastPosn":
                    s.rule = each(key, (m, o) -> { m.vx = (hx - m.x) / dt; m.vy = (hy - m.y) / dt; m.vz = (hz - m.z) / dt; m.x = hx; m.y = hy; m.z = hz; return true; });
                    break;
                case "ForceConstantHeight": s.rule = each(key, (m, o) -> { ground(m, t.f("Height", 0)); return true; }); break;
                case "ForceConstantAltitude": s.rule = each(key, (m, o) -> { if (!m.in.within) m.y = scene.terrain.heightAt(m.x, m.z) + t.f("Altitude", 0); return true; }); break;
                case "UR_MoveAtom": s.rule = each(key, (m, o) -> {
                    float v = timed(age(m), from, to, 0, 1);
                    if (v != v) return true;
                    if (o == null) m.own.put(key, o = new float[] {m.x, m.y, m.z});
                    m.x = o[0] + t.f("StartX", 0) * (1 - v) + t.f("StopX", 0) * v; m.y = o[1] + t.f("StartY", 0) * (1 - v) + t.f("StopY", 0) * v; m.z = o[2] + t.f("StartZ", 0) * (1 - v) + t.f("StopZ", 0) * v;
                    return true;
                }); break;
                case "UR_SphereSurfaceTracer": {
                    float around = t.f("ThetaSpeed", 1), over = t.f("PhiSpeed", 1), wide = t.f("SphereRadius", 1);
                    s.rule = each(key, (m, o) -> {
                        if (o == null) m.own.put(key, o = new float[] {Sparks.any() * TAU, Sparks.any() * TAU});
                        float th = age(m) * around + o[0], ph = age(m) * over + o[1], r = wide * number(t.s("ScaleSphereRadius"), 1), c = (float) Math.cos(ph) * r;
                        m.x = (float) Math.cos(th) * c * t.f("ScaleX", 1); m.y = (float) Math.sin(ph) * r * t.f("ScaleY", 1); m.z = (float) Math.sin(th) * c * t.f("ScaleZ", 1);
                        if (!m.in.within) { float[] p = origin(m.in); m.x += p[0]; m.y += p[1]; m.z += p[2]; }
                        m.alpha = (int) Math.max(0, Math.min(255, t.i("Alpha", 255) * number(t.s("ScaleAlpha"), 1)));
                        if (t.b("OrientToSurface", false)) m.turn = about(1, -th, about(2, ph - TAU / 4, new float[] {1, 0, 0, 0, 1, 0, 0, 0, 1}));
                        return true;
                    });
                    break;
                }
                default: return null;
            }
            return s;
        }

        // ---- storms, after openblack's StormMaths and ParticleStormRules

        private Rule clouds(Thing t) {
            Object key = t;
            float life = Math.max(0.001f, t.f("TimeToForm", 8)), spin = t.f("MaxAngularSpeed", 0.2f), up = t.f("HeightVaryAmount", 4), peak = t.f("FracToMaxSize", 0.413717f);
            int n = t.i("NumAtoms", 10);
            return (b, q) -> {
                float r = number(t.s("RadiusFloatProvider"), 10), big = number(t.s("ScaleFloatProvider"), 1), high = number(t.s("CloudHeight"), 20), old = age - b.born;
                float[] mid = origin(b);
                if (q.first) { q.first = false; q.c = Sparks.any() < 0.5f ? -1 : 1; }
                q.a += dt * n / life;
                while (closed < 0 && q.b < q.a && b.motes.size() < n) { q.b++; fresh(mote(b, t.s("PCreator"), new int[0]), key, r, up); }
                float g = Math.min(1, old / 10), in = (3 - 2 * g) * g * g, shrink = 2 + (1 - 2) * in;
                float ground = 0;
                for (int i = -1; i < 2; i++) for (int j = -1; j < 2; j++) ground = Math.max(ground, scene.terrain.heightAt(mid[0] + i * r * 0.33f, mid[2] + j * r * 0.33f));
                for (Mote m : b.motes) {
                    if (age(m) > life) fresh(m, key, r, up);
                    float[] o = m.own.get(key);
                    float f = age(m) / life, c = 2 * f - 1, k = f < peak ? f / peak : 1 - (f - peak) / (1 - peak);
                    o[1] += (1 - c * c) * q.c * spin * dt;
                    float far = (1 - f) * o[0] * (1 + 0.3f * (float) Math.cos(old * 0.1f + o[1])) * shrink;
                    m.grown = (t.f("MinScaleFactor", 0) + (t.f("MaxScaleFactor", 1) - t.f("MinScaleFactor", 0)) * k) * big;
                    m.red = m.green = m.blue = (int) (t.i("MaxColor", 120) + (t.i("MinColor", 90) - t.i("MaxColor", 120)) * f);
                    m.alpha = (int) (t.i("MinAlpha", 0) + (t.i("MaxAlpha", 180) - t.i("MinAlpha", 0)) * k);
                    if (o[3] > 0) { o[3] -= dt; int w = (int) (165 * Math.max(0, o[3]) / 0.5f); m.red = m.green = Math.min(255, m.red + w); m.blue = Math.min(255, m.blue + w * 5 / 4); }
                    m.x = mid[0] + (float) Math.cos(o[1]) * far; m.z = mid[2] + (float) Math.sin(o[1]) * far;
                    m.y = ground + high + m.grown * o[2];
                }
                return true;
            };
        }

        private void fresh(Mote m, Object key, float r, float up) {
            m.born = age;
            m.own.put(key, new float[] {(0.7f + 0.7f + Sparks.any() * 0.3f) * r, Sparks.any() * TAU, Sparks.any() * up, 0});
        }

        /** Lights up a cloud that is past half its life, and says where it is; null if there is none. */
        public float[] flash() {
            List<Mote> l = new ArrayList<>();
            for (Bunch b : roots) old(b, l);
            if (l.isEmpty()) return null;
            Mote m = l.get((int) (Sparks.any() * l.size()) % l.size());
            for (float[] o : m.own.values()) if (o.length == 4) o[3] = 0.5f;
            return new float[] {m.wx, m.wy, m.wz};
        }
        private void old(Bunch b, List<Mote> l) { for (Mote m : b.motes) { if (m.of != null && m.of.kind.equals("ParticleMistCreator") && m.alpha > 60) l.add(m); for (Bunch u : m.under) old(u, l); } }

        /** The dark whirl where a storm is let go. */
        private Rule swirl(Thing t) {
            Object key = t;
            float wide = t.f("MaxRadius", 1.1f), thin = t.f("MinRadius", 0.2f), parts = t.f("DispersalAge", 2.4f), fade = t.f("FadeOutTime", 2);
            return (b, q) -> {
                float old = age - b.born;
                if (q.first) {
                    q.first = false;
                    for (int i = 0; i < t.i("NumAtoms", 30); i++) { Mote m = mote(b, t.s("PCreator"), new int[0]); m.own.put(key, new float[] {wide * (1 - Sparks.any() * t.f("InitRadiusSpread", 0)), Sparks.any() * TAU, 1 + Sparks.about(t.f("ThetaDotSpread", 0)), Sparks.any()}); }
                }
                if (old > parts + fade) { drop(b); return false; }
                for (Mote m : b.motes) {
                    float[] o = m.own.get(key);
                    o[0] = old >= parts ? o[0] + dt * t.f("RadiusDot", 0.5f) : Math.max(thin, o[0] - dt * t.f("RadiusDot", 0.5f));
                    float k = Math.max(0, Math.min(1, (o[0] - thin) / (wide - thin)));
                    o[1] += (t.f("ThetaDotMinRadius", 4) + (t.f("ThetaDotMaxRadius", 0.6f) - t.f("ThetaDotMinRadius", 4)) * k) * o[2] * dt;
                    m.x = (float) Math.cos(o[1]) * o[0]; m.z = (float) Math.sin(o[1]) * o[0]; m.y = t.f("InitHeight", 0) + o[3] * 0.2f;
                    if (!b.within) { float[] p = origin(b); m.x += p[0]; m.y += p[1]; m.z += p[2]; }
                    if (old > parts) m.alpha = (int) ((1 - (old - parts) / fade) * m.of.alpha);
                }
                return true;
            };
        }
    }

    /** How wide the game's cloud sheets are for a size of 1. */
    private static final float MIST = 12;

    private static float dist(float[] p, int k) {
        k *= 3;
        float a = p[k] - p[k + 3], b = p[k + 1] - p[k + 4], c = p[k + 2] - p[k + 5];
        return (float) Math.sqrt(a * a + b * b + c * c);
    }

    /** Turns a set of axes about one of the world's. */
    private static float[] about(int axis, float by, float[] t) {
        float c = (float) Math.cos(by), s = (float) Math.sin(by);
        int i = (axis + 1) % 3, j = (axis + 2) % 3;
        float[] r = t.clone();
        for (int k = 0; k < 9; k += 3) { r[k + i] = t[k + i] * c - t[k + j] * s; r[k + j] = t[k + i] * s + t[k + j] * c; }
        return r;
    }

    private static float[] times(float[] a, float[] b) {
        float[] r = new float[9];
        for (int k = 0; k < 9; k += 3) for (int i = 0; i < 3; i++) r[k + i] = a[i] * b[k] + a[3 + i] * b[k + 1] + a[6 + i] * b[k + 2];
        return r;
    }
}
