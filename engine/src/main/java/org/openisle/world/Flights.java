package org.openisle.world;

import java.util.ArrayList;
import java.util.List;
import org.openisle.format.MapScript.Kind;
import org.openisle.world.Scene.Instance;

/** Things that have left the hand: they fall, bounce, roll and settle. */
public final class Flights {
    private static final float GRAVITY = 14, DEADLY = 20;  // our own feel, not the game's numbers

    private final class Flight {
        final Instance body;
        float vx, vy, vz, spin, rest, hardest, fresh = 0.4f;
        private final java.util.Map<Villages.Village, Float> over = new java.util.HashMap<>(); // how near it has come to each village; -1 once they have marvelled at it

        /** Things that fly over people's heads impress them. */
        void awe(boolean down) {
            for (Villages.Village v : scene.villages.all) {
                if (v.yours() || v.centre == null) continue;
                float d = (float) Math.hypot(v.centre.x - body.x, v.centre.z - body.z), was = over.getOrDefault(v, 90f);
                if (was < 0 || d > 90) continue;
                boolean fast = Math.hypot(vx, vz) > 7;
                if (fast && d < was) { over.put(v, d); if (d > 20) continue; }
                if (!over.containsKey(v) || !down && d < was + 3 && d > 20) continue;
                over.put(v, -1f);
                scene.villages.influence.impress("throw", scene.villages.info.awe(body.placement), body.x, body.z, 60);
            }
        }

        Flight(Instance body, float vx, float vy, float vz) {
            this.body = body;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            spin = (float) Math.hypot(vx, vz) * 0.12f;
        }

        boolean shot;

        /** Someone a script has fired off: he flies as the game's own bodies do, by openblack's figures (IsleLandingPos, GPL-3.0), and comes to no lasting harm. */
        private boolean soar(float dt) {
            boolean man = body.placement.kind == Kind.VILLAGER;
            float v = (float) Math.sqrt(vx * vx + vy * vy + vz * vz), k = v > FASTEST ? FASTEST / v : 1;
            vx *= k; vy *= k; vz *= k;
            body.x += vx * dt; body.y += vy * dt; body.z += vz * dt;
            vy -= FALL * dt;
            float h = scene.terrain.heightAt(body.x, body.z);
            if (h < Terrain.SEA - 0.3f && body.y < Terrain.SEA) {
                body.y = Terrain.SEA;
                scene.ear.heard("land", body, 20);
                if (man) scene.ear.heard("drown", body, 1);
                body.y = Terrain.SEA - 1;
                if (man && scene.life != null) scene.life.drown(body); else body.hidden = true;
                return true;
            }
            if (Math.hypot(vx, vz) > 1) body.yaw = (float) Math.atan2(vx, -vz);
            if (body.y > h) return false;
            body.y = h;
            float e = 0.5f, sx = (scene.terrain.heightAt(body.x + e, body.z) - scene.terrain.heightAt(body.x - e, body.z)) / (2 * e);
            float sz = (scene.terrain.heightAt(body.x, body.z + e) - scene.terrain.heightAt(body.x, body.z - e)) / (2 * e);
            float l = (float) Math.sqrt(sx * sx + 1 + sz * sz), into = (-vx * sx + vy - vz * sz) / l;
            if (into < 0) {
                if (into < -4) { if (man) body.health = 0.5f; scene.ear.heard("land", body, -into); }
                float back = into < -3 ? 0.12f : 0, kept = into < -4 ? 0.35f : 0.75f; // he lands like a sack: our own feel
                vx = (vx + (1 + back) * into * sx / l) * kept; vy = (vy - (1 + back) * into / l) * kept; vz = (vz + (1 + back) * into * sz / l) * kept;
            }
            rest = vx * vx + vy * vy + vz * vz < 2 ? rest + dt : 0;
            if (rest < 0.15f && (fresh -= dt) > -60) return false;
            if (man && scene.life != null) scene.life.landed(body, false);
            return true;
        }

        /** Returns true once it has come to rest. */
        boolean step(float dt) {
            if (shot) return soar(dt);
            boolean alive = body.placement.kind == Kind.VILLAGER || body.placement.kind == Kind.ANIMAL;
            boolean tree = body.placement.kind == Kind.TREE;
            vy -= GRAVITY * dt;
            float ox = body.x, oy = body.y, oz = body.z;
            body.x += vx * dt;
            body.y += vy * dt;
            body.z += vz * dt;
            float[] off = scene.miracles == null ? null : scene.miracles.shielded(false, ox, oy, oz, body.x, body.y, body.z);
            if (off != null) {                     // a shield throws it back
                float in = vx * off[0] + vy * off[1] + vz * off[2];
                vx -= 1.6f * in * off[0]; vy -= 1.6f * in * off[1]; vz -= 1.6f * in * off[2];
                body.x = ox; body.y = oy; body.z = oz;
                if (in < -3) scene.ear.heard("land", body, -in);
            }
            if (!tree) body.yaw += spin * dt;
            if (!alive && !tree && !body.placement.command.equals("CREATE_HEAP") && !body.placement.command.startsWith("CREATE_SPELL")) crash(this);
            float h = scene.terrain.heightAt(body.x, body.z);
            if (h < Terrain.SEA - 0.3f && body.y < Terrain.SEA) { // into the sea
                body.y = Terrain.SEA;
                scene.ear.heard("land", body, 20);
                if (alive) scene.ear.heard("drown", body, 1);
                body.y = alive ? Terrain.SEA - 1 : h - body.model.height * body.scale * 0.3f;
                if (alive) { scene.morals.effect(Morality.HIT, body, Math.max(0, body.health)); body.health = 0; if (scene.villages != null) scene.villages.blame(body, Morality.DROWNED); }
                if (alive && scene.life != null) scene.life.drown(body); else body.hidden = !tree && body.model.height * body.scale < 1.5f;
                return true;
            }
            if (body.y > h) return false;
            body.y = h;
            if (vy < 0) landed = body;
            if (body.placement.command.equals("CREATE_HEAP")) return true; // it bursts
            // Bounce off the slope it landed on.
            float e = 0.5f, sx = (scene.terrain.heightAt(body.x + e, body.z) - scene.terrain.heightAt(body.x - e, body.z)) / (2 * e);
            float sz = (scene.terrain.heightAt(body.x, body.z + e) - scene.terrain.heightAt(body.x, body.z - e)) / (2 * e);
            float l = (float) Math.sqrt(sx * sx + 1 + sz * sz), nx = -sx / l, ny = 1 / l, nz = -sz / l;
            float into = vx * nx + vy * ny + vz * nz;
            if (into < 0) {
                hardest = Math.max(hardest, -into);
                if (-into > 2.5f) scene.ear.heard("land", body, -into);
                float back = tree ? 0 : alive ? 0.2f : 0.4f;
                vx -= (1 + back) * into * nx;
                vy -= (1 + back) * into * ny;
                vz -= (1 + back) * into * nz;
                float grip = tree ? 0 : alive ? 0.55f : 0.78f;
                vx *= grip; vy *= -into < 1.5f ? 0 : 1; vz *= grip;
                spin *= 0.6f;
            }
            rest = vx * vx + vy * vy + vz * vz < 1.2f ? rest + dt : 0;
            if (rest < 0.15f && !tree) return false;
            body.y = h + (alive ? 0 : Math.max(-1, Math.min(0.5f, body.placement.lift)));
            if (alive && hardest > 8) {
                float d = (hardest - 8) / (DEADLY - 8);
                scene.morals.effect(Morality.HIT, body, Math.min(d, Math.max(0, body.health)));
                body.health -= d;
                if (scene.villages != null) scene.villages.blame(body, Morality.THROWN);
            }
            if (tree && hardest < 9 && scene.morals.doer == Morality.PLAYER) set.add(body);
            if (alive && scene.life != null) scene.life.landed(body, hardest > DEADLY);
            return true;
        }
    }

    private final Scene scene;
    private final List<Flight> flights = new ArrayList<>();
    private final List<Instance> down = new ArrayList<>(), set = new ArrayList<>();

    Flights(Scene scene) { this.scene = scene; }

    /** The last thing to come down on the land, or null. */
    public Instance landed;

    public int size() { return flights.size(); }

    /** Something has caught it. */
    public void stop(Instance i) { if (flights.removeIf(f -> f.body == i)) i.held = false; }

    /** Whether this is in the air. */
    public boolean has(Instance i) {
        for (Flight f : flights) if (f.body == i) return true;
        return false;
    }

    /** How fast it is going, in metres a second. */
    public float[] speed(Instance i) { for (Flight f : flights) if (f.body == i) return new float[] {f.vx, f.vy, f.vz}; return new float[3]; }

    /** Something heavy meets a wall: it bounces off, and the building suffers for it. */
    private boolean crash(Flight f) {
        Instance b = f.body;
        for (Instance i : scene.instances) {
            if (i.placement.kind != Kind.BUILDING || i.model.base > 0 || i.hidden) continue;
            float r = Math.min(7, i.model.radius * i.scale * 0.6f), dx = b.x - i.x, dz = b.z - i.z, d = (float) Math.hypot(dx, dz);
            if (d > r || b.y > i.y + i.model.height * i.scale) continue;
            float speed = (float) Math.sqrt(f.vx * f.vx + f.vy * f.vy + f.vz * f.vz), into = -(f.vx * dx + f.vz * dz) / Math.max(0.1f, d);
            if (into <= 0 && f.vy > -3) continue;  // on its way out already
            float hurt = Math.min(0.6f, speed * Math.min(3, b.model.radius * b.scale) * 0.014f);
            scene.ear.heard("crash", b, speed);
            if (speed > 7 && hurt > 0.04f) {
                scene.morals.effect(Morality.HIT, i, Math.min(i.health, hurt));
                i.health = Math.max(0, i.health - hurt);
                i.lean((dx > 0 ? 1 : -1) * hurt * 0.12f);
                i.y -= hurt * i.model.height * i.scale * 0.22f;
            }
            float nx = dx / Math.max(0.1f, d), nz = dz / Math.max(0.1f, d);
            f.vx = nx * speed * 0.3f;
            f.vz = nz * speed * 0.3f;
            f.vy = Math.abs(f.vy) * 0.2f;
            return true;
        }
        return false;
    }

    static final float FALL = 9.81f, FASTEST = 124;

    /** A script fires someone off. */
    public void shoot(Instance i, float vx, float vy, float vz) {
        flights.removeIf(f -> f.body == i);
        i.held = true;
        Flight f = new Flight(i, vx, vy, vz);
        f.shot = true;
        flights.add(f);
        if (scene.life == null || i.placement.kind != Kind.VILLAGER) return;
        org.openisle.format.AnimationArchive.Clip c = scene.life.clip(i, "P_FLYING_MULE_DUDE");
        if (c != null) i.pose.set(c); else scene.life.act(i, Life.Act.THROWN);
    }

    /** Where something shot from one place towards another at a speed comes down. */
    public float[] lands(float[] from, float[] to, float speed) {
        float x = from[0], y = from[1], z = from[2], dx = to[0] - x, dy = to[1] - y, dz = to[2] - z, l = Math.max(0.001f, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
        dx *= speed / l; dy *= speed / l; dz *= speed / l;
        for (float t = 0; t < 60; t += 0.01f) {
            float v = (float) Math.sqrt(dx * dx + dy * dy + dz * dz), k = v > FASTEST ? FASTEST / v : 1;
            dx *= k; dy *= k; dz *= k;
            x += dx * 0.01f; y += dy * 0.01f; z += dz * 0.01f;
            dy -= FALL * 0.01f;
            float h = t > 1 ? scene.terrain.heightAt(x, z) : -1e9f;
            if (y < h + 1) return new float[] {x, h, z};
        }
        return from.clone();
    }

    /** Lets go of something with a speed in metres per second. */
    public void launch(Instance i, float vx, float vy, float vz) {
        if (scene.solids.takes(i)) { scene.solids.launch(i, vx, vy, vz); return; }
        scene.morals.thrown(i, scene.morals.doer);
        i.held = true;                             // stays out of everyone else's hands until it lands
        flights.add(new Flight(i, vx, vy, vz));
        if (scene.life != null && vx * vx + vy * vy + vz * vz > 9) scene.life.act(i, Life.Act.THROWN);
    }

    void step(float dt) {
        int n = Math.max(1, (int) Math.ceil(dt * 90));
        flights.removeIf(f -> {
            boolean[] over = {false};
            scene.morals.by(scene.morals.thrower(f.body), () -> { for (int i = 0; i < n && !over[0]; i++) over[0] = f.step(dt / n); });
            boolean done = over[0];
            if (scene.villages != null && scene.villages.influence != null && (f.fresh -= dt) < 0) f.awe(done);
            f.body.pose.advance(dt);
            f.body.light = scene.terrain.lightAt(f.body.x, f.body.z);
            f.body.place();
            if (done) f.body.held = false;
            if (done && scene.villages != null) down.add(f.body);
            return done;
        });
        for (Instance i : down) { scene.morals.by(scene.morals.thrower(i), () -> scene.villages.landed(i)); scene.morals.rests(i); if (set.contains(i) && !i.hidden) scene.morals.tree(true); }
        down.clear();
        set.clear();
    }
}
