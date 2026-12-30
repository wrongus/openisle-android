package org.openisle.creature;

import java.util.ArrayDeque;
import java.util.Deque;
import org.openisle.format.AnimationArchive.Clip;
import org.openisle.world.Scene;
import org.openisle.world.Sparks;

/**
 * Two creatures in a ring. The player points: at the other creature to strike there, at their own to block, at the ground
 * to step aside; left to itself each does as it sees fit. The movements are the game's; how much a blow
 * hurts comes from openblack; how fast they think and the ring itself are our own guesses.
 */
public final class Fight {
    /** What one is doing, by the numbers scripts know them by. */
    public static final int NOTHING = 0, BLOCK = 1, STEP = 2, STRIKE = 3, HIGH = 6, MIDDLE = 7, LOW = 8;
    private static final String[] BLOWS = {"fight.attack_high", "fight.attack_eye", "fight.attack_belly", "fight.attack_pelvis", "fight.attack_knee"};
    private static final int MOST = 5;             // blows waiting their turn

    private static final class Move {
        final int kind, part;
        final float power, x, z;
        Move(int kind, int part, float power, float x, float z) { this.kind = kind; this.part = part; this.power = power; this.x = x; this.z = z; }
    }

    private static final class Fighter {
        final Creature c;
        final Deque<Move> next = new ArrayDeque<>();
        Move now;
        int doing;
        float clock, length, think = 3;
        boolean landed, mind = true;
        Clip clip;
        Fighter(Creature c) { this.c = c; }
    }

    private final Fighter[] side = new Fighter[2];
    private final Scene scene;
    public final float x, z, size;
    private float glow;
    public boolean over;

    public Fight(Scene scene, Creature a, Creature b) {
        this.scene = scene;
        side[0] = new Fighter(a);
        side[1] = new Fighter(b);
        x = (a.body.x + b.body.x) / 2;
        z = (a.body.z + b.body.z) / 2;
        size = 2.6f * Math.max(a.height(), b.height());
        for (Fighter f : side) { f.c.bout = this; f.c.cancel(); f.c.stop(); }
    }

    private Fighter of(Creature c) { return side[0].c == c ? side[0] : side[1]; }
    private Fighter other(Fighter f) { return side[0] == f ? side[1] : side[0]; }
    public Creature against(Creature c) { return other(of(c)).c; }

    public int doing(Creature c) { return of(c).doing; }
    /** How many blows it has yet to strike, with the one it is striking. */
    public int waiting(Creature c) { Fighter f = of(c); int n = f.doing == STRIKE ? 1 : 0; for (Move m : f.next) if (m.kind == STRIKE) n++; return n; }
    /** Whether it may do things of its own accord. */
    public void free(Creature c, boolean on) { of(c).mind = on; }

    /** height: from 0 at the feet to 1 at the head. */
    public void strike(Creature c, float height, float power) {
        Fighter f = of(c);
        if (f.doing == BLOCK) f.now = null;
        if (waiting(c) < MOST) f.next.add(new Move(STRIKE, height > 0.82f ? 0 : height > 0.66f ? 1 : height > 0.42f ? 2 : height > 0.24f ? 3 : 4, power, 0, 0));
    }
    public void block(Creature c) { Fighter f = of(c); f.next.clear(); f.next.add(new Move(BLOCK, 0, 0, 0, 0)); if (f.doing != STRIKE && f.doing < HIGH) f.now = null; }
    public void step(Creature c, float x, float z) {
        Fighter f = of(c);
        f.next.clear();
        float d = (float) Math.hypot(x - this.x, z - this.z), k = d > size * 0.9f ? size * 0.9f / d : 1; // not out of the ring
        f.next.add(new Move(STEP, 0, 0, this.x + (x - this.x) * k, this.z + (z - this.z) * k));
        if (f.doing < HIGH) f.now = null;
    }

    /** Its body is not what it was, and nor is the way it moves. */
    void changed(Creature c) { Fighter f = of(c); if (f != null && f.clip != null) f.clip = c.gait.clip(f.clip.name); }

    /** It is called off. */
    public void end() { over = true; for (Fighter f : side) f.c.bout = null; }

    public void step(float dt) {
        if (over) return;
        for (Fighter f : side) if (f.c.body.hidden) { end(); return; }
        for (Fighter f : side) turn(f, dt);
        if ((glow -= dt) < 0) {                    // the ring
            glow = 0.12f;
            for (int i = 0; i < 9; i++) {
                double a = Math.random() * 2 * Math.PI;
                float px = x + (float) Math.cos(a) * size, pz = z + (float) Math.sin(a) * size;
                scene.sparks.add(Sparks.Kind.STAR, px, scene.terrain.heightAt(px, pz) + 0.3f, pz, 0.5f, 1.4f, 0xFFD070, 0.9f).moving(0, 1.2f, 0).bright();
            }
        }
        for (Fighter f : side) if (f.c.vigour <= 0 && !over) {
            Creature c = f.c, o = other(f).c;
            end();
            c.perform(c.files.number("fight_extra.faint"), 1);
            c.then(c.files.number("fight_extra.get_up"), 1);
            o.perform(o.files.number("individual.happy"), 1);
        }
    }

    private void start(Fighter f, Move m, int doing, String clip, float seconds) {
        f.now = m;
        f.doing = doing;
        f.clock = 0;
        f.landed = false;
        f.clip = f.c.gait.clip(clip);
        if (f.clip == null) f.clip = f.c.gait.clip(clip + "2"); // not every creature has them all
        if (f.clip == null && doing == STRIKE) f.clip = f.c.gait.clip(BLOWS[0]);
        if (f.clip == null) f.clip = f.c.gait.clip("move.stand");
        f.length = seconds > 0 ? seconds : f.clip.seconds;
    }

    private void turn(Fighter f, float dt) {
        Fighter o = other(f);
        Creature c = f.c;
        float dx = o.c.body.x - c.body.x, dz = o.c.body.z - c.body.z, apart = (float) Math.hypot(dx, dz), reach = (c.height() + o.c.height()) * 0.34f, pace = c.height() * 0.8f * dt;
        c.turn(dx, dz, 5 * dt);
        f.clock += dt;
        if (f.now == null && !f.next.isEmpty()) {
            Move m = f.next.poll();
            if (m.kind == BLOCK) { start(f, m, BLOCK, "fight.block", 1e6f); c.body.pose.play(f.clip, 0); return; }
            if (m.kind == STEP) start(f, m, STEP, "fight.step_right", 6);
            else start(f, m, STRIKE, "fight.step_forward", 1e6f);
        }
        if (f.now == null) {
            f.doing = NOTHING;
            if (apart > reach * 1.7f) { go(f, dx, dz, pace, "fight.step_forward"); return; } // they close in
            f.clip = c.gait.clip("fight.stance");
            c.body.pose.play(f.clip == null ? c.gait.clip("move.stand") : f.clip, 0);
            if (f.mind && (f.think -= dt) < 0) {
                f.think = 1.5f + (float) Math.random() * 3;
                if (Math.random() < 0.25) { block(c); f.think = 2; } else strike(c, (float) Math.random(), 1);
            }
            return;
        }
        if (f.doing == BLOCK) {
            c.body.pose.play(f.clip, 0);
            if (f.mind && f.clock > 2 && Math.random() < dt) f.now = null;
            return;
        }
        if (f.doing == STEP) {
            float sx = f.now.x - c.body.x, sz = f.now.z - c.body.z, d = (float) Math.hypot(sx, sz);
            if (d < pace * 2 || f.clock > f.length) { f.now = null; return; }
            float cross = dx * sz - dz * sx, along = dx * sx + dz * sz;
            go(f, sx, sz, pace * 1.3f, Math.abs(along) > Math.abs(cross) ? along > 0 ? "fight.step_forward" : "fight.step_back" : cross > 0 ? "fight.step_right" : "fight.step_left");
            return;
        }
        if (f.doing == STRIKE) {
            if (f.length > 1e5f) {                 // not near enough yet
                if (apart > reach) { go(f, dx, dz, pace * 1.4f, "fight.step_forward"); return; }
                start(f, f.now, STRIKE, BLOWS[f.now.part], 0);
            }
            if (!f.landed && f.clock > f.length * 0.5f) { f.landed = true; if (apart < reach * 1.25f) hit(f, o); }
        }
        c.body.pose.play(f.clip, 0);
        if (f.clock >= f.length) f.now = null;
    }

    private void go(Fighter f, float dx, float dz, float pace, String clip) {
        float d = Math.max(0.01f, (float) Math.hypot(dx, dz));
        f.c.body.x += dx / d * Math.min(d, pace);
        f.c.body.z += dz / d * Math.min(d, pace);
        f.c.ground();
        Clip w = f.c.gait.clip(clip);
        f.c.body.pose.play(w == null ? f.c.gait.clip("move.walk") : w, 0);
    }

    private void hit(Fighter f, Fighter o) {
        Move m = f.now;
        boolean blocked = o.doing == BLOCK;
// Ported from openblack's CreatureFight (GPL-3.0): the two strengths, then the sizes, then how long the blow was held back.
        float much = (f.c.might() + 3) / (o.c.might() + 3) * (f.c.height() / o.c.height()) * m.power;
        float hurt = (m.part < 2 ? 0.05f : 0.03f) * Math.max(0.04f, Math.min(2, much)) * (blocked ? 0.1f : 1) * (o.c.breed == null ? 1 : o.c.breed.hurt / 0.11f);
        o.c.vigour = Math.max(0, o.c.vigour - hurt);
        scene.ear.heard("slap", o.c.body, blocked ? 1 : 2);
        for (int i = 0; i < 8; i++) scene.sparks.add(Sparks.Kind.SMOKE, o.c.body.x, o.c.body.y + o.c.height() * (0.9f - m.part * 0.18f), o.c.body.z, 0.3f, 0.7f, 0xD8C8A8, 0.4f).moving(Sparks.about(2), Sparks.any() * 2, Sparks.about(2));
        if (blocked || o.doing == STRIKE && o.c.height() > 1.3f * f.c.height()) return; // nor does a big one let a small one stop its arm
        int where = m.part < 2 ? HIGH : m.part == 2 ? MIDDLE : LOW;
        start(o, m, where, "recoil." + (where == HIGH ? "hi" : where == MIDDLE ? "mi" : "lo"), 0);
    }
}
