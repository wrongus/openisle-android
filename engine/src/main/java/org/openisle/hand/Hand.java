package org.openisle.hand;

import org.openisle.creature.Creature;
import org.openisle.format.AnimationArchive.Clip;
import org.openisle.format.CreatureFiles;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Part;
import org.openisle.render.Camera;
import org.openisle.world.Influence;
import org.openisle.world.Life;
import org.openisle.world.Miracles;
import org.openisle.world.Scene;
import org.openisle.world.Scene.Instance;
import org.openisle.world.Terrain;
import org.openisle.world.Villages;

/**
 * The player's hand. It hovers over the land, picks things up, throws them, and strokes or slaps creatures.
 * The model and gestures are the game's; speeds and thresholds are ours.
 */
public final class Hand {
    private static final float LENGTH = 640;       // of the model, in its own units
    private static final float SLAP = 2.4f, HARD = 4.5f; // creature heights per second
    private static final int GRIP = 1;             // the bone that marks where things are held

    public enum Work { NONE, GRIP, TURN }

    private final CreatureFiles files;
    private final int[] skeleton;
    private Scene scene;
    public Instance body;
    private boolean mirrored = true;               // the file holds a left hand; this makes it a right one
    private float goodness;

    private Instance over;                         // what could be picked up
    private Creature overCreature;
    private Instance held;
    private Creature touched;
    private float x, y, z;                         // where the hand is, smoothed
    private boolean placed;
    private final float[][] trail = new float[8][4]; // recent positions and times
    private int trailAt;
    private float clock, tx, ty, px, py, touchSpeed, calm, slapPose;
    private boolean touching;

    public Hand(CreatureFiles files) {
        this.files = files;
        int[] s = null;
        for (Part p : files.shape(0, 0, 0).parts) if (p.parents != null) s = p.parents;
        skeleton = s;
    }

    public void enter(Scene s) {
        scene = s;
        held = null;
        touched = null;
        over = null;
        overCreature = null;
        placed = casting = pouring = tipping = false;
        body = new Instance(files.shape(goodness, 0, 0), new Placement(Kind.CREATURE, "HAND", "", 0, 0), 0, 1);
        body.pose.play(files.clip("standard.wiggle"), 0);
        s.hand = body;
    }

    public void look(float goodness) {
        this.goodness = goodness;
        if (body != null) body.model = files.shape(goodness, 0, 0);
    }

    public void leftHanded(boolean left) { mirrored = !left; }
    public Instance held() { return held; }
    public Creature touched() { return touched; }
    public Instance over() { return over; }
    public Creature overCreature() { return overCreature; }

    // ---- what is under the hand

    /** Distance along the ray to an upright thing, or -1. Direction must be unit length. */
    private static float hit(float[] o, float[] d, float bx, float by, float bz, float tall, float half) {
        float a = d[0] * d[0] + d[2] * d[2], wx = bx - o[0], wz = bz - o[2];
        float t = a < 1e-6f ? by + tall / 2 - o[1] : (wx * d[0] + wz * d[2]) / a;
        float h = Math.max(by, Math.min(by + tall, o[1] + d[1] * t));
        t = wx * d[0] + (h - o[1]) * d[1] + wz * d[2];
        if (t < 0.5f) return -1;
        float ex = o[0] + d[0] * t - bx, ey = o[1] + d[1] * t - h, ez = o[2] + d[2] * t - bz;
        float near = half + 0.007f * t;            // a little help with small, distant things
        return ex * ex + ey * ey + ez * ez < near * near ? t : -1;
    }

    static boolean liftable(Instance i) {
        if (Villages.slides(i) || charm(i)) return !i.hidden && !i.held;
        if (i.hidden || i.held) return false;
        if (Villages.stored(i)) return true;       // a handful of it, at least
        if (i.fixed) return false;
        switch (i.placement.command) {
            case "CREATE_NEW_TREE": case "CREATE_DEAD_TREE": case "CREATE_VILLAGER_POS": case "CREATE_TOWN_VILLAGER": case "CREATE_MOBILEOBJECT": case "CREATE_HEAP":
                return true;
            case "CREATE_NEW_ANIMAL":
                return i.placement.type < 11;      // birds are too quick
            case "CREATE_MOBILE_STATIC":
                return i.placement.type > 1 && i.model.radius * i.scale < 7; // rocks, but not fences or cliffs
            default:
                return false;
        }
    }

    /** A miracle's seed, or its icon on a stone hand. */
    static boolean charm(Instance i) { return i.placement.command.startsWith("CREATE_SPELL_") && !i.placement.command.endsWith("HELD") && !i.placement.command.endsWith("DISPENSER"); }

    private void look(float[] o, float[] d, float limit) {
        over = null;
        overCreature = null;
        float best = limit;
        Instance magic = null;                     // miracles come before everything
        float aside = 9;
        Instance small = null;                     // the nearest thing that isn't a tree
        float near = limit;
        for (Creature c : scene.creatures) {
            if (c.guest) continue;
            float t = hit(o, d, c.body.x, c.body.y, c.body.z, c.height(), c.height() * 0.24f);
            if (t > 0 && t < best) { best = t; overCreature = c; }
        }
        for (Instance i : scene.instances) {
            float tall = i.model.height * i.scale;
            boolean tree = i.placement.kind == Kind.TREE;
            if (Math.abs(i.x - o[0]) + Math.abs(i.z - o[2]) > best * 1.5f + 20 || !liftable(i)) continue;
            float t = i.placement.command.equals("CREATE_TOTEM") ? hit(o, d, i.x, scene.terrain.heightAt(i.x, i.z), i.z, tall + 2, 2.6f) : i.placement.command.equals("CREATE_STORED") ? hit(o, d, i.x + (i.model.radius > 10 ? 2 * i.m[0] - 4 * i.m[6] : 0) * i.scale, i.y, i.z + (i.model.radius > 10 ? 2 * i.m[2] - 4 * i.m[8] : 0) * i.scale, tall * i.tall, i.model.radius > 10 ? 6 * i.scale : 2.6f * i.scale)
                    : charm(i) ? hit(o, d, i.x, i.y - 0.6f, i.z, Math.max(2.8f, tall + 1.2f), i.placement.command.endsWith("SEED") ? 1.7f : 2.1f)
                    : hit(o, d, i.x, i.y, i.z, tall, tree ? tall * 0.16f : Math.max(0.4f, Math.min(tall * 0.5f, i.model.radius * i.scale * 0.7f)));
            if (i.scripted && i.health < 0.5f && i.pose.clip() != null) { // lying ill: reach for the body, before what grows around it
                float l = hit(o, d, i.x, i.y - 0.5f, i.z, 2, 1.6f);
                if (l > 0) t = Math.max(0.1f, l - 4);
            }
            if (t > 0 && charm(i) && t < limit + 6) { // the one most nearly pointed at
                float mx = i.x - o[0], my = i.y + 0.8f - o[1], mz = i.z - o[2], l = mx * d[0] + my * d[1] + mz * d[2];
                float off = (float) Math.sqrt(Math.max(0, mx * mx + my * my + mz * mz - l * l)) / Math.max(1, l);
                if (off < aside) { aside = off; magic = i; }
            }
            if (t > 0 && !tree && t < near) { near = t; small = i; }
            if (t > 0 && t < best) { best = t; over = i; overCreature = null; }
        }
        if (small != null && over != null && over.placement.kind == Kind.TREE && (near < best + 30 || Villages.stored(small))) over = small; // branches in the way don't count
        if (magic != null) { over = magic; overCreature = null; }
    }

    // ---- buttons

    /** Uses the hand on whatever is under it. False if there is nothing to use it on. */
    public boolean press() {
        if (scene == null) return false;
        if (tipping) return true;
        Influence reach = scene.villages == null ? null : scene.villages.influence;
        if (reach != null && overCreature == null && reach.spent()) { // no power out here, but over creatures
            boolean spell = scene.miracles != null && scene.miracles.held() != null && held == null;
            if (held == null && over == null && !spell) return false;
            reach.may(held != null ? "22" : spell ? "23" : over.placement.command.startsWith("CREATE_SPELL") ? "24" : "17", body);
            return true;
        }
        if (held != null) {                        // the second press puts it down
            if (overCreature != null && overCreature.offer(held)) { held = null; return true; } // or into its hands
            if (scene.villages != null && scene.villages.load(held)) { pouring = true; pressedAt = clock; whole = Math.abs(scene.villages.amount(held)); }
            else letting = true;
            return true;
        }
        Miracles magic = scene.miracles;
        if (magic != null && over != null && over.placement.command.equals("CREATE_SPELL_ICON")) { magic.touch(over); return true; }
        if (magic != null && over != null && over.placement.command.equals("CREATE_SPELL_CORE") && magic.held() == null) { magic.uproot(over); return true; }
        if (magic != null && magic.held() != null) { casting = true; magic.press(); return true; }
        if (overCreature != null) {
            touched = overCreature;
            touching = false;
            touchSpeed = 0;
            calm = 0;
            return true;
        }
        if (over == null) return false;
        pulled = scene.villages == null ? null : scene.villages.totem(over);
        if (pulled != null) { pole = over; pullY = Float.NaN; tugged = 0; over = null; scene.ear.heard("pickup", pole, 1); return true; }
        letting = false;
        held = Villages.stored(over) ? scene.villages.draw(over) : over.placement.command.equals("CREATE_HEAP") && scene.villages != null ? scene.villages.lift(over) : over;
        pressedAt = clock;
        if (held == null) return false;
        held.held = true;
        scene.tally.add(org.openisle.world.Tally.LIFTED, 1);
        if (held.placement.kind == Kind.TREE) scene.morals.tree(false);
        scene.ear.heard("pickup", held, 1);
        over = null;
        if (scene.life != null) scene.life.act(held, Life.Act.HELD);
        return true;
    }
    /** The button is up. What was picked up stays in the hand; on the second press it goes. */
    public void release() {
        if (scene != null && scene.villages != null) scene.villages.drawn();
        if (touched != null) touched.letGo();
        touched = null;
        if (casting) {
            casting = false;
            float[] v = speed();
            if (scene.miracles != null) scene.miracles.release(v[0], 0, v[1], overCreature);
            return;
        }
        if (pouring) {                             // held down, it pours for as long; tapped, it all goes; flicked, it is thrown
            pouring = false;
            if (clock - pressedAt > TAP) return;
            float[] v = speed();
            if (Math.hypot(v[0], v[1]) > 14) drop();
            else { tipping = true; tipX = x; tipZ = z; }
            return;
        }
        if (held != null && !letting && scene.miracles != null && scene.miracles.seed(held) && clock - pressedAt < TAP) { // a tap breaks a seed
            Instance s = held;
            held = null;
            s.held = false;
            scene.miracles.open(s);
            return;
        }
        if (pulled != null && tugged < 0.25f) pulled.change(); // just a tap
        pulled = null;
        if (held != null && letting) drop();
    }

    private boolean letting;
    private static final float TAP = 0.24f;        // seconds
    private boolean casting, pouring, tipping;
    private float pressedAt, whole, tipX, tipZ, full;

    /** How fast the hand has been going lately, along x and z. */
    private float[] speed() {
        float from = clock;
        float[] old = null;
        for (float[] p : trail) if (p[3] > clock - 0.16f && p[3] > 0 && p[3] < from) { from = p[3]; old = p; }
        return old == null || clock - old[3] <= 0.02f ? new float[2] : new float[] {(x - old[0]) / (clock - old[3]), (z - old[2]) / (clock - old[3])};
    }

    /** Lets a load run out of the hand. */
    private void tip(float dt) {
        if (held == null || !scene.villages.load(held)) { pouring = tipping = false; return; }
        if (!tipping && (!pouring || clock - pressedAt < TAP)) return;
        if (scene.villages.pour(held, y - 0.5f, dt * (tipping ? Math.max(2500, whole * 1.5f) : Math.max(900, whole * 0.45f)))) return;
        held = null;
        pouring = tipping = false;
        linger = 0.55f;                            // until the last of it has fallen
    }
    private float linger;
    private static final float[] FIST = {0, 0, 85}; // the middle of the closed hand, in the model's units

    private float swayed, sway;                    // which way it last went; how often it has turned round lately
    /** Shaken from side to side, the hand gives up its miracle. */
    private void shake(float side, float dt) {
        sway = Math.max(0, sway - dt * 2.2f);
        if (Math.abs(side) < 1) return;
        if (side * swayed < 0) sway++;
        swayed = side;
        if (sway < 4.5f) return;
        sway = 0;
        if (rope != null) rope.run(); else scene.miracles.stow();
    }
    /** Set while the hand has a leash: what happens when it is shaken off. */
    public Runnable rope;
    /** Where it is. */
    public float[] place() { return new float[] {x, y, z}; }

    /** Lets go of everything, at once. */
    public void clear() {
        casting = false;
        if (scene != null && scene.miracles != null) scene.miracles.stow();
        if (tipping || pouring) { while (held != null && scene.villages.pour(held, y, 1e6f)) { } held = null; pouring = tipping = false; }
        drop();
    }

    // ---- a village's totem

    private Villages.Village pulled;
    private Instance pole;
    private float pullY, tugged;
    /** The village whose totem is being slid, or null. */
    public Villages.Village pulling() { return pulled; }

    /** Slides it up or down with the mouse, on an upright sheet through it that faces the player. */
    private void pull(float[] o, float[] d, Camera cam, float dt) {
        float nx = o[0] - pole.x, nz = o[2] - pole.z, n = Math.max(0.1f, (float) Math.hypot(nx, nz)), facing = -(d[0] * nx + d[2] * nz) / n;
        float up = o[1] + d[1] * n / Math.max(0.15f, facing);
        if (!Float.isNaN(pullY)) {
            float was = pulled.level;
            pulled.level = Math.max(0, Math.min(1, pulled.level + (up - pullY) / 8));
            tugged += Math.abs(up - pullY);
            if ((int) (was * 10) != (int) (pulled.level * 10)) scene.ear.heard("totem", pole, 1);
        }
        pullY = up;
        float top = pole.y + pole.model.height * pole.scale, size = Math.max(1.8f, n * 0.17f), sy = (float) Math.sin(cam.yaw), cy = (float) Math.cos(cam.yaw);
        follow(pole.x, top, pole.z, 40, dt);
        gesture("camera.grip", dt);
        stand(unit(sy, -0.42f, cy), unit(-sy * 0.42f, -1, -cy * 0.42f), size / LENGTH, grip(), x, y + 0.2f, z);
    }

    /** Lets go of whatever it holds, with the hand's own speed. */
    public void drop() {
        letting = false;
        if (held == null) return;
        // Throw with the hand's recent speed; a slow hand just puts things down.
        float[] v = speed();
        float vx = v[0], vz = v[1];
        float speed = (float) Math.hypot(vx, vz), k = speed < 4 ? 0 : Math.min(1, 45 / speed);
        if (k > 0 && speed > 9) scene.ear.heard("throw", held, speed);
        if (k > 0) scene.tally.add(org.openisle.world.Tally.THROWN, 1);
        if (k > 0 && speed > 9 && !held.placement.command.equals("CREATE_HEAP")) {
            boolean near = false;
            if (scene.villages != null) for (Villages.Village o : scene.villages.all) near |= !o.yours() && o.size() > 0 && Math.hypot(o.x - x, o.z - z) < 110;
            scene.deed(near || held.placement.kind == Kind.VILLAGER ? "Hurl" : "ThrowAround", x, z);
        }
        Instance gone = held;
        scene.morals.by(org.openisle.world.Morality.PLAYER, () -> scene.flights.launch(gone, vx * k, speed * k * 0.55f, vz * k));
        held = null;
    }

    // ---- every frame

    /** origin and dir describe the line under the mouse; dt is real time, whatever the speed of the world. */
    public void update(float[] o, float[] d, Camera cam, Work work, float dt) {
        if (scene == null) return;
        clock += dt;
        linger -= dt;
        float[] g = scene.terrain.pick(o[0], o[1], o[2], d[0], d[1], d[2]);
        float far = g == null ? 900 : dist(o, g);
        if (held != null && held.hidden) held = null;
        if (held == null) pouring = tipping = false;
        if (held != null && scene.villages != null && scene.villages.drawing()) scene.villages.draw(held, dt);
        Miracles magic = scene.miracles;
        boolean spell = magic != null && held == null && magic.held() != null;
        if (pulled != null) { pull(o, d, cam, dt); return; }
        if (held == null && touched == null && work == Work.NONE) look(o, d, far + 2);
        else if (held != null && !letting && !pouring) { // something to give it?
            overCreature = null;
            for (Creature c : scene.creatures) if (!c.guest && hit(o, d, c.body.x, c.body.y, c.body.z, c.height(), c.height() * 0.24f) > 0) overCreature = c;
        }
        if (touched != null) { touch(o, d, cam, dt); return; }
        if (g == null) g = new float[] {o[0] + d[0] * far, Math.max(Terrain.SEA, o[1] + d[1] * far), o[2] + d[2] * far};

        if (tipping) g = new float[] {tipX, Math.max(Terrain.SEA, scene.terrain.heightAt(tipX, tipZ)), tipZ};
        float[] ground = g.clone();
        if (scene.villages != null) g[1] += scene.villages.top(g[0], g[2]);
        float size = Math.max(1.8f, far * 0.19f), s = size / LENGTH;
        boolean load = held != null && scene.villages != null && scene.villages.load(held);
        if (load) {                                // never so small that the hand hides it
            float a = Math.abs(scene.villages.amount(held));
            held.scale = Math.max(Villages.bundle(a), size * (0.95f + 0.35f * (float) Math.cbrt(Math.min(1, a / 5000))) / held.model.height);
        }
        float carry = held == null ? 0 : held.model.height * held.scale;
        float wantY = g[1] + (spell ? size * 0.12f + Math.min(12, 3 + far * 0.11f) : load ? size * 0.12f + Math.min((pouring || tipping ? full : (full = carry)) * 0.5f, 4) + Math.min(5, 1.5f + far * 0.04f) : linger > 0 && held == null ? size * 0.12f + Math.min(full * 0.5f, 4) + Math.min(5, 1.5f + far * 0.04f) : held == null ? size * 0.10f : Math.min(carry * 0.5f, 6) + 1.2f + size * 0.12f);
        follow(g[0], wantY, g[2], work == Work.GRIP ? 60 : 22, dt);
        trail[trailAt++ % trail.length] = new float[] {x, y, z, clock};
        if (magic != null) magic.hand(x, y, z, ground);
        if (scene.villages != null && scene.villages.influence != null) {
            scene.villages.influence.hand(body, ground[0], ground[2], dt);
            body.fade = scene.villages.influence.solid();
            if (casting && magic != null && scene.villages.influence.spent()) { casting = false; magic.lose(); }
        }
        if (spell && !casting || rope != null) { float[] v = speed(); shake((v[0] * cam.rx + v[1] * cam.rz) / (size * 7), dt); }

        boolean fist = held != null && (load || held.placement.kind == Kind.TREE); // closed round something upright
        String clip = work == Work.GRIP ? "camera.grip" : work == Work.TURN ? "camera.rotate"
                : spell ? "standard.hold_above"
                : fist ? "standard.hold_side"
                : held != null ? held.placement.kind == Kind.VILLAGER || carry < 2 ? "standard.hold_fingers" : "standard.hold_side"
                : over != null || overCreature != null ? "standard.can_pickup" : "standard.wiggle";
        gesture(clip, dt);
        // Fingers point away from the player and a little down, palm to the ground.
        float cy = (float) Math.cos(cam.yaw), sy = (float) Math.sin(cam.yaw), dip = 0.42f;
        float[] fingers = unit(sy, -dip, cy), palm = unit(-sy * dip, -1, -cy * dip);
        if (spell) {                               // from above, with it hanging from the fingers
            stand(fingers, palm, s, grip(), x, y, z);
        } else if (held != null) {
            if (fist) stand(new float[] {sy, 0, cy}, new float[] {0, -1, 0}, s, FIST, x, y, z); // the pose was made round a pole through the model's middle, so that is upright
            else stand(fingers, palm, s, grip(), x, y, z);
            boolean tree = held.placement.kind == Kind.TREE;
            held.x = x;
            held.z = z;
            held.y = y - carry * (tree ? 0.25f : load ? 0.5f : held.placement.kind == Kind.VILLAGER ? 0.75f : 0.6f); // as far up it as the game's tables say
            held.light = scene.terrain.lightAt(x, z);
            held.pose.advance(dt);
            held.place();
            if (load) tip(dt);
        } else {
            stand(fingers, palm, s, new float[] {-190, -95, 20}, x, y, z);
        }
    }

    /** Stroking and slapping: the hand slides over the body, and how fast it moves decides which it is. */
    private void touch(float[] o, float[] d, Camera cam, float dt) {
        Creature c = touched;
        float tall = c.height();
        // Where the mouse meets an upright sheet through the creature, facing the player.
        float nx = o[0] - c.body.x, nz = o[2] - c.body.z, n = Math.max(0.01f, (float) Math.hypot(nx, nz));
        nx /= n; nz /= n;
        float facing = d[0] * nx + d[2] * nz;
        float t = facing > -0.05f ? n : ((c.body.x - o[0]) * nx + (c.body.z - o[2]) * nz) / facing;
        float side = ((o[0] + d[0] * t - c.body.x) * -nz + (o[2] + d[2] * t - c.body.z) * nx) / tall;
        float up = (o[1] + d[1] * t - c.body.y) / tall;
        if (touching && dt > 0) {
            float v = (float) Math.hypot(side - tx, up - ty) / Math.max(dt, 0.008f);
            touchSpeed += (v - touchSpeed) * Math.min(1, dt * 18);
        }
        touching = true;
        tx = side;
        ty = up;
        float inSide = Math.max(-0.24f, Math.min(0.24f, side)), inUp = Math.max(0.06f, Math.min(0.97f, up));
        boolean on = Math.abs(side) < 0.42f && up > -0.12f && up < 1.15f;
        calm -= dt;
        slapPose -= dt;
        if (on && touchSpeed > SLAP) {
            if (calm <= 0) {
                boolean hard = touchSpeed > HARD;
                c.slap(inUp, hard, nx, nz);
                scene.ear.heard("slap", c.body, hard ? 2 : 1);
                calm = 0.55f;                      // one swing, one slap
                slapPose = 0.3f;
            }
        } else if (on && touchSpeed > 0.12f && calm <= 0) {
            c.stroke(inUp, dt, nx, nz);
            scene.ear.heard("stroke", c.body, 1);
        } else {
            c.attend(nx, nz);
        }
        px += (inSide - px) * Math.min(1, dt * 25);
        py += (inUp - py) * Math.min(1, dt * 25);
        float thick = tall * (0.17f + 0.06f * (1 - Math.abs(inUp - 0.5f)));
        float wx = c.body.x - nz * px * tall + nx * thick, wy = c.body.y + py * tall, wz = c.body.z + nx * px * tall + nz * thick;
        follow(wx, wy, wz, 40, dt);
        gesture(slapPose > 0 ? "punish.slap" : "reward.stroke", dt);
        float size = Math.max(tall * 0.34f, Math.min(tall * 0.6f, n * 0.17f));
        stand(unit(-nx * 0.35f, 1, -nz * 0.35f), unit(-nx, -0.35f, -nz), size / LENGTH, new float[] {-185, -230, 60}, x, y, z);
    }

    /** Indoors: just points at whatever is under the mouse, this far away. Returns the body to draw. */
    public Instance pointAt(float[] o, float[] d, Camera cam, float far, float dt) {
        placed = false;
        far = Math.max(4, Math.min(400, far)) * 0.93f;
        float size = Math.min(far * 0.16f, 14);
        gesture("standard.wiggle", dt);
        stand(unit(cam.fx * 0.8f + cam.ux * 0.6f, cam.fy * 0.8f + cam.uy * 0.6f, cam.fz * 0.8f + cam.uz * 0.6f),
                unit(cam.fx * 0.6f - cam.ux * 0.8f, cam.fy * 0.6f - cam.uy * 0.8f, cam.fz * 0.6f - cam.uz * 0.8f),
                size / LENGTH, new float[] {-185, -10, 60}, o[0] + d[0] * far, o[1] + d[1] * far, o[2] + d[2] * far);
        return body;
    }

    private void follow(float gx, float gy, float gz, float rate, float dt) {
        float k = placed ? Math.min(1, rate * dt) : 1;
        placed = true;
        x += (gx - x) * k;
        y += (gy - y) * k;
        z += (gz - z) * k;
    }

    private void gesture(String name, float dt) {
        Clip c = files.clip(name);
        body.pose.play(c == null ? files.clip("standard.wiggle") : c, 0);
        body.pose.advance(dt);
    }

    /** Where this gesture holds things, in the model's units. */
    private float[] grip() {
        float[] b = body.pose.bones(skeleton);
        return b == null ? new float[] {-160, -310, 130} : new float[] {b[GRIP * 12 + 9], b[GRIP * 12 + 10], b[GRIP * 12 + 11]};
    }

    /** Turns the hand so its fingers and palm face these ways, with one point of the model at a place. */
    private void stand(float[] fingers, float[] palm, float s, float[] at, float wx, float wy, float wz) {
        float[] m = body.m;
        float side = mirrored ? -1 : 1;            // thumb = fingers x palm
        m[0] = side * (fingers[1] * palm[2] - fingers[2] * palm[1]);
        m[1] = side * (fingers[2] * palm[0] - fingers[0] * palm[2]);
        m[2] = side * (fingers[0] * palm[1] - fingers[1] * palm[0]);
        System.arraycopy(fingers, 0, m, 3, 3);
        System.arraycopy(palm, 0, m, 6, 3);
        body.scale = s;
        body.x = wx - s * (at[0] * m[0] + at[1] * m[3] + at[2] * m[6]);
        body.y = wy - s * (at[0] * m[1] + at[1] * m[4] + at[2] * m[7]);
        body.z = wz - s * (at[0] * m[2] + at[1] * m[5] + at[2] * m[8]);
    }

    private static float[] unit(float a, float b, float c) {
        float l = (float) Math.sqrt(a * a + b * b + c * c);
        return new float[] {a / l, b / l, c / l};
    }

    private static float dist(float[] a, float[] b) {
        return (float) Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
    }
}
