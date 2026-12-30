package org.openisle.world;

import java.util.ArrayList;
import java.util.List;
import org.openisle.format.AnimationArchive.Clip;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.ModelArchive.Model;
import org.openisle.world.Scene.Instance;

/** What is alight, and what becomes of it. The flames and the movements are the game's; how fast things burn is ours. */
public final class Fires {
    private static final int MOST = 60;

    static final class Fire {
        Instance body;                             // null for a patch of ground
        Object by;                                 // whoever is answerable for it
        float lasts;
        Villages.Plot crop;
        float x, y, z, size, tall, left, spread = 3, owed, angle;
        float[] was;                               // light and scale before it caught
        boolean person;
    }

    private final Scene scene;
    private final Villages villages;
    final List<Fire> all = new ArrayList<>();
    /** What a tree looks like afterwards, or null. */
    Model cinder;

    Fires(Scene scene, Villages villages) { this.scene = scene; this.villages = villages; }

    static boolean burns(Instance i) {
        if (i.hidden || i.held || i.fixed || i.health <= 0) return false;
        switch (i.placement.kind) {
            case TREE: return !i.placement.command.equals("CREATE_NEW_BIG_FOREST");
            case VILLAGER: case ANIMAL: return !i.scripted; // those in a story are safe
            case BUILDING: return i.placement.command.equals("CREATE_ABODE");
            default: return false;
        }
    }

    boolean has(Instance i) { for (Fire f : all) if (f.body == i) return true; return false; }

    /** Sets something alight for about this many seconds. */
    public void catches(Instance i, float seconds) {
        if (all.size() >= MOST || !burns(i) || has(i)) return;
        Fire f = new Fire();
        f.body = i;
        Kind k = i.placement.kind;
        f.person = k == Kind.VILLAGER;
        float s = i.model.radius * i.scale;
        f.size = k == Kind.TREE ? Math.min(3, i.model.height * i.scale * 0.17f) : k == Kind.BUILDING ? Math.min(6, s * 0.55f) : 0.35f;
        f.tall = Math.min(14, i.model.height * i.scale) * (k == Kind.TREE ? 0.85f : k == Kind.BUILDING ? 0.7f : 0.8f);
        f.left = k == Kind.TREE ? seconds * 1.3f : k == Kind.BUILDING ? seconds * 1.7f : 5;
        f.was = new float[] {i.light, i.scale};
        f.angle = Sparks.any() * 6.28f;
        f.by = scene.morals.doer;
        f.lasts = f.left;
        all.add(f);
        if (f.person) { i.scripted = true; run(i); }
    }

    private void run(Instance i) {
        if (scene.life == null) return;
        Clip c = scene.life.clip(i, "P_ON_FIRE_RUN");
        if (c != null) i.pose.play(c, 0);
    }

    /** Lights the ground here, and everything within reach that can burn. */
    void light(float x, float z, float reach, float seconds) {
        for (Instance i : new ArrayList<>(scene.instances)) if (Math.hypot(i.x - x, i.z - z) < reach + (i.placement.kind == Kind.BUILDING ? i.model.radius * i.scale * 0.5f : 0)) catches(i, seconds);
        for (Villages.Village v : villages.all) for (Villages.Plot p : v.plots) {
            boolean lit = p.fish || p.grown < 0.1f || Math.hypot(p.x - x, p.z - z) > reach + 5;
            for (Fire f : all) lit |= f.crop == p;
            if (lit || all.size() >= MOST) continue;
            Fire f = new Fire();
            f.crop = p; f.x = p.x; f.y = p.y; f.z = p.z; f.size = 4.5f; f.tall = 1.4f; f.left = seconds; f.by = scene.morals.doer;
            all.add(f);
        }
        ground(x, z, Math.min(2.5f, reach * 0.5f), 3 + 2 * Sparks.any());
    }

    void ground(float x, float z, float size, float seconds) {
        float h = scene.terrain.heightAt(x, z);
        if (h < Terrain.SEA || all.size() >= MOST) return;
        Fire f = new Fire();
        f.x = x; f.y = h; f.z = z; f.size = size; f.tall = 0.5f; f.left = seconds;
        all.add(f);
    }

    public boolean burning(Instance i) { for (Fire f : all) if (f.body == i) return true; return false; }

    /** Water falls on this place: so many seconds less of burning. */
    public void douse(float x, float z, float reach, float by) {
        for (Fire f : new ArrayList<>(all)) {
            float fx = f.body == null ? f.x : f.body.x, fz = f.body == null ? f.z : f.body.z;
            if (Math.hypot(fx - x, fz - z) > reach + f.size) continue;
            f.left -= by;
            if (Sparks.any() < 0.3f) scene.sparks.add(Sparks.Kind.SMOKE, fx + Sparks.about(f.size), (f.body == null ? f.y : f.body.y) + 1, fz + Sparks.about(f.size), 0.8f, 1.4f, 0xE8EEF2, 0.4f).moving(0, 2, 0).growing(1.3f);
            if (f.left > 0) continue;
            all.remove(f);
            scene.morals.shown(Morality.DOUSED, fx, fz);
            if (f.person) { f.body.scripted = false; Clip c = scene.life == null ? null : scene.life.act(f.body, "P_ON_FIRE_DOUSED"); scene.life.moved(f.body, c); }
        }
    }

    /** The nearest burning house of a village, for someone to put out; or null. */
    Fire near(float x, float z, float within) {
        Fire best = null;
        double near = within;
        for (Fire f : all) if (f.body != null && f.body.placement.kind == Kind.BUILDING) { double d = Math.hypot(f.body.x - x, f.body.z - z); if (d < near) { near = d; best = f; } }
        return best;
    }

    void step(float dt) {
        for (Fire f : new ArrayList<>(all)) {
            if (all.contains(f)) scene.morals.by(f.by, () -> burn(f, dt));
        }
    }

    private void burn(Fire f, float dt) {
            Instance i = f.body;
            if (i != null) { f.x = i.x; f.y = i.y; f.z = i.z; }
            if (i != null && (i.hidden || i.health <= 0 && i.placement.kind != Kind.BUILDING)) { all.remove(f); if (f.person) i.scripted = false; return; }
            f.left -= dt;
            if (i != null && scene.terrain.heightAt(i.x, i.z) < Terrain.SEA - 0.4f && i.y < Terrain.SEA) f.left = Math.min(f.left, 0);
            show(f, dt);
            if (i == null) {
                if (f.crop != null) f.crop.grown = Math.max(0, f.crop.grown - dt * 0.06f);
                if (f.left <= 0 || f.crop != null && f.crop.grown <= 0) all.remove(f);
                return;
            }
            Kind k = i.placement.kind;
            if (f.person && !i.held) {             // round and round in a panic
                f.angle += (Sparks.any() - 0.5f) * 6 * dt;
                i.yaw = f.angle;
                float ox = i.x, oz = i.z;
                i.x += (float) Math.sin(i.yaw) * 4.2f * dt;
                i.z -= (float) Math.cos(i.yaw) * 4.2f * dt;
                if (scene.life != null && !scene.life.passable(ox, oz, i.x, i.z)) { i.x = ox; i.z = oz; f.angle += 2; }
                i.y = scene.terrain.heightAt(i.x, i.z);
                i.pose.advance(dt);
                i.place();
            }
            if (k == Kind.BUILDING || k == Kind.TREE) i.light = Math.max(f.was[0] * 0.25f, i.light - dt * 0.03f);
            if (k == Kind.BUILDING) villages.hurt(i, dt * 0.018f, Morality.BURN); else scene.morals.effect(Morality.BURN, i, Math.min(1, dt / f.lasts));
            if ((f.spread -= dt) < 0) {
                f.spread = 3;
                if (!f.person) for (Instance o : new ArrayList<>(scene.instances)) if (o != i && Sparks.any() < 0.12f && Math.hypot(o.x - i.x, o.z - i.z) < 3.5f + f.size) catches(o, 16);
            }
            if (f.left > 0) return;
            all.remove(f);
            if (k == Kind.TREE) {                  // a black trunk is all that is left
                villages.burnt(i);
                if (cinder != null) { i.model = cinder; i.light = Math.max(0.4f, f.was[0]); } else i.hidden = true;
            } else if (k != Kind.BUILDING) {
                i.scripted = false;
                villages.killed(i);
                if (scene.life != null) { scene.life.perish(i); if (f.person) scene.life.act(i, "P_ON_FIRE_DIE"); }
            }
    }

    private void show(Fire f, float dt) {
        float wane = Math.min(1, 0.35f + f.left / 5);
        f.owed += dt * (5 + f.size * 9) * wane;
        for (; f.owed >= 1; f.owed--) {
            float a = Sparks.any() * 6.283f, r = (float) Math.sqrt(Sparks.any()) * f.size, up = Sparks.any() * f.tall;
            float px = f.x + (float) Math.cos(a) * r * (1 - 0.4f * up / Math.max(1, f.tall)), pz = f.z + (float) Math.sin(a) * r * (1 - 0.4f * up / Math.max(1, f.tall)), py = f.y + up + 0.3f;
            if (f.body == null) py = scene.terrain.heightAt(px, pz) + 0.35f;
            float s = (0.5f + 0.28f * f.size * Sparks.any()) * wane;
            scene.sparks.add(Sparks.Kind.FLAME, px, py + s * 0.5f, pz, s, 0.45f + 0.5f * Sparks.any(), 0xFF7A1C, 0.85f).moving(Sparks.about(0.3f), 1.3f + Sparks.any(), Sparks.about(0.3f)).bright();
            if (Sparks.any() < 0.22f) scene.sparks.add(Sparks.Kind.SMOKE, px, py + s * 1.5f, pz, 0.6f + 0.2f * f.size, 2.6f, 0x2E2A28, 0.4f).moving(0.7f + Sparks.about(0.4f), 2.4f, Sparks.about(0.4f)).growing(0.9f);
            if (Sparks.any() < 0.12f) scene.sparks.add(Sparks.Kind.DOT, px, py, pz, 0.05f, 1.2f, 0xFFB347, 1).moving(Sparks.about(1.2f), 3 + Sparks.any() * 2, Sparks.about(1.2f)).bright();
        }
    }
}
