package org.openisle.script;

import org.openisle.format.AnimationArchive.Clip;
import org.openisle.format.Viewpoints.Track;
import org.openisle.world.Life;
import org.openisle.world.Scene;
import org.openisle.world.Scene.Instance;
import org.openisle.world.Terrain;

/** A person, or a fish, who does as a script says. */
final class Puppet {
    private static final int SHARK_SWIM = 154;     // in AllMeshes.h

    final Instance body;
    private final Scene scene;
    private final Life life;
    private final boolean woman;
    float speed = 0.12f;                           // the script's own measure: metres per tenth of a second
    private float goalX, goalZ, near, homeX, homeZ, range, rest, faceX, faceZ;
    private boolean walking, turning, wandering;
    private Clip act, gait;
    private int times;                             // -1 = until told otherwise
    private float played;
    private Track track;
    private float along, from, to;
    /** Where it lived before it was called for. */
    private float bornX, bornZ;
    void home(float x, float z) { bornX = x; bornZ = z; }
    /** Carried by something else: the script's own hand has it. */
    boolean carried;
    /** Goes home by itself, and is then finished with. */
    private boolean leaving;

    Puppet(Scene scene, Instance body) {
        this.scene = scene;
        this.body = body;
        life = scene.life;
        woman = body.placement.key.endsWith("HOUSEWIFE");
        bornX = body.x;
        bornZ = body.z;
        if (life != null) life.interrupt(body);
        body.scripted = true;
        if (fish()) act(life == null ? null : life.clip(body, SHARK_SWIM), -1); else stand();
    }

    private boolean fish() { return body.placement.command.equals("CREATE_SHARK"); }

    private void play(String... names) {
        String beast = body.placement.command.equals("CREATE_NEW_ANIMAL") && life != null ? life.beast(body) : null;
        for (String n : names) {
            if (beast != null) n = "A_" + beast + (n.equals("P_STAND") ? "_STAND" : "_WALK");
            Clip c = life == null ? null : life.clip(body, n);
            if (c != null) { body.pose.play(c, 0); return; }
        }
    }

    private void stand() { play("P_STAND"); }

    void walk(float x, float z, float near) {
        if (walking && goalX == x && goalZ == z) { this.near = near; return; }
        goalX = x;
        goalZ = z;
        this.near = near;
        walking = true;
        wandering = false;
        act = null;
        track = null;
    }

    /** How it goes about from now on. */
    void gait(Clip c) { if (c != null) gait = c; }

    void wander(float x, float z, float range) {
        homeX = x;
        homeZ = z;
        this.range = range;
        wandering = true;
        walking = false;
        act = null;
        rest = 1;
    }

    /** Left to itself among its kind, wherever they are now. */
    void roam(float x, float z, float range) {
        if (!wandering && walking) return;
        if (!wandering) { wander(x, z, range); rest = 1 + (float) Math.random() * 6; speed = 0.1f; }
        homeX = x;
        homeZ = z;
        this.range = range;
    }

    void face(float x, float z) {
        faceX = x - body.x;
        faceZ = z - body.z;
        turning = Math.hypot(faceX, faceZ) > 0.05;
    }

    void act(Clip c, int times) {
        if (c == null) return;
        walking = wandering = false;
        act = c;
        this.times = times;
        played = 0;
        body.pose.play(c, 0);
    }

    /** Along one of the game's numbered paths, from one part of it to another. */
    void follow(Track t, float from, float to) {
        track = t;
        along = 0;
        this.from = from;
        this.to = to;
    }

    void still() { walking = wandering = false; act = null; track = null; stand(); }

    /** Back to where it came from; true from then on once it has got there. */
    void leave() {
        gait = null;
        speed = 0.12f + (float) Math.random() * 0.03f;
        still();
        walk(bornX, bornZ, 2);
        leaving = true;
    }
    /** On second thoughts. */
    void stay() { leaving = false; still(); }
    boolean left() { return leaving && !walking; }

    /** Whether it is dancing, which it can leave off at any time. */
    boolean dancing() { return act != null && act.name.contains("_DANCE_"); }

    /** Whether it has finished what it was last told to do. */
    boolean ready() { return !walking && track == null && (act == null || times > 0 && played >= times * act.seconds); }

    /** How far under the water it is: up to the shoulders, or all but the fin. */
    private float ground() {
        float h = scene.terrain.heightAt(body.x, body.z);
        return fish() ? Terrain.SEA - body.model.height * body.scale * 0.55f : Math.max(h, Terrain.SEA - 0.5f);
    }

    void step(float dt) {
        if (carried) { body.pose.advance(dt); body.place(); return; }
        if (body.held) { walking = false; act = null; return; } // in the hand, or in the air
        if (body.health <= 0 || life != null && life.dying(body)) return;
        if (track != null) {
            along += dt / Math.max(1, track.seconds);
            float k = from + (to - from) * Math.min(1, along);
            float[] p = track.at(k), q = track.at(Math.min(1, k + 0.01f));
            body.x = p[0];
            body.z = p[2];
            if (Math.hypot(q[0] - p[0], q[2] - p[2]) > 0.01) body.yaw = (float) Math.atan2(q[0] - p[0], -(q[2] - p[2]));
            if (along >= 1) track = null;
        }
        if (turning) {
            double off = Math.IEEEremainder(Math.atan2(faceX, -faceZ) - body.yaw, 2 * Math.PI);
            body.yaw += (float) Math.max(-6 * dt, Math.min(6 * dt, off));
            turning = Math.abs(off) > 0.03;
        }
        if (wandering && !walking && (rest -= dt) <= 0) {
            double a = Math.random() * 2 * Math.PI, r = Math.random() * range;
            walk(homeX + (float) (Math.cos(a) * r), homeZ + (float) (Math.sin(a) * r), 0.5f);
            wandering = true;
            rest = 2 + (float) Math.random() * 5;
        }
        if (walking) {
            float dx = goalX - body.x, dz = goalZ - body.z, d = (float) Math.hypot(dx, dz), pace = speed * 10 * dt;
            if (d <= Math.max(near, pace)) {
                if (near <= pace) { body.x = goalX; body.z = goalZ; } // exactly there, which scripts wait for
                walking = false;
                stand();
            } else if (pace > 0) {
                body.x += dx * pace / d;
                body.z += dz * pace / d;
                double off = Math.IEEEremainder(Math.atan2(dx, -dz) - body.yaw, 2 * Math.PI);
                body.yaw += (float) (off * Math.min(1, dt * 12));
                turning = false;
                if (gait != null) body.pose.play(gait, 0);
                else if (speed > 0.22f) play(woman ? "P_RUN_WOMAN" : "P_RUN_MAN", woman ? "P_WALK_WOMAN" : "P_WALK_MAN");
                else play(woman ? "P_WALK_WOMAN" : "P_WALK_MAN");
            } else stand();
        } else if (act != null) {
            played += dt;
            if (times >= 0 && played >= times * act.seconds) { act = null; stand(); }
        } else if (body.pose.clip() == null || body.pose.clip().name.contains("LANDED") && body.pose.finished()) stand();
        body.y = ground();
        body.pose.advance(dt);
        body.light = scene.terrain.lightAt(body.x, body.z);
        body.place();
    }
}
