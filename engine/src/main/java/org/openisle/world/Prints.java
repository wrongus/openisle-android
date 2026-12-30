package org.openisle.world;

import java.util.ArrayList;
import java.util.List;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ModelArchive.Part;
import org.openisle.format.ModelArchive.Texture;
import org.openisle.world.Scene.Instance;

/**
 * The prints that creatures leave as they walk, even those that can't be seen. Which picture each kind leaves, how big it is
 * and how fast it goes were found out by openblack (Creature/CreatureFootprints, GPL-3.0); the pictures are the top row of the
 * game's misc0, to which Ultimate has added a chicken's foot.
 */
public final class Prints {
    /** By the number scripts know each creature by. */
    private static final int[] CELL = {0, 2, 4, 4, 4, 4, 3, 5, 6, 1, 1, 2, 0, 0, 0, 2, 0, 7, 5};
    private static final int MOST = 256;
    private static final float HALF = 0.3f, PER_SIZE = 4, LIFT = 0.15f, SOLID = 128 / 255f, LASTS = 5.12f, SIZE = 12;

    private final Scene scene;
    private final List<Instance> all = new ArrayList<>();
    private final Model[] shapes = new Model[16];
    private Texture sheet;
    private boolean asked;

    Prints(Scene scene) { this.scene = scene; }

    void step(float dt) {
        for (Instance i : all) i.fade -= dt * SOLID / LASTS;
        all.removeIf(i -> { if (i.fade > 0.01f) return false; scene.instances.remove(i); return true; });
    }

    /** One foot comes down: whose, how tall it is, where, and which way it points. */
    public void leave(int species, float tall, float x, float z, float yaw, boolean left) {
        float ground = scene.terrain.heightAt(x, z);
        if (ground < Terrain.SEA + 0.05f || all.size() >= MOST) return;
        int cell = CELL[Math.max(0, Math.min(CELL.length - 1, species))];
        Model m = shape(cell, left);
        if (m == null) return;
        Instance i = new Instance(m, new Placement(Kind.OBJECT, "CREATE_PRINT", "", x, z), ground + LIFT, scene.terrain.lightAt(x, z));
        i.scripted = i.fixed = true;
        i.fade = SOLID;
        i.scale = tall / SIZE * PER_SIZE * (species == 0 ? 2 : 1);
        float r = HALF * i.scale, sin = (float) Math.sin(yaw), cos = (float) Math.cos(yaw); // forward is (sin, -cos)
        float ahead = (scene.terrain.heightAt(x + sin * r, z - cos * r) - scene.terrain.heightAt(x - sin * r, z + cos * r)) / (2 * r);
        float aside = (scene.terrain.heightAt(x + cos * r, z + sin * r) - scene.terrain.heightAt(x - cos * r, z - sin * r)) / (2 * r);
        float[] a = {cos, aside, sin}, b = {-sin, -ahead, cos}, up = {a[2] * b[1] - a[1] * b[2], a[0] * b[2] - a[2] * b[0], a[1] * b[0] - a[0] * b[1]};
        System.arraycopy(a, 0, i.m, 0, 3);         // it lies along the slope
        System.arraycopy(up, 0, i.m, 3, 3);
        System.arraycopy(b, 0, i.m, 6, 3);
        all.add(i);
        scene.instances.add(i);
    }

    private Model shape(int cell, boolean left) {
        if (!asked) {
            asked = true;
            Texture t = scene.pictures.apply("misc0");
            if (t != null) {                       // its shapes are white: they are laid down black
                int[] p = t.mips[0].clone();
                for (int k = 0; k < p.length; k++) p[k] &= 0xFF000000;
                sheet = new Texture(t.size, p);
            }
        }
        if (sheet == null) return null;
        int n = cell * 2 + (left ? 1 : 0);
        if (shapes[n] != null) return shapes[n];
        // the picture points along its own width; left feet are the right ones turned over
        float u = cell / 8f, w = 1 / 8f, near = left ? w : 0, far = left ? 0 : w;
        Part q = new Part();
        q.detail = Part.NEAR | Part.MIDDLE | Part.FAR;
        q.texture = sheet;
        q.blend = true;
        q.alphaCut = 8;
        q.pos = new float[] {-HALF, 0, HALF, -HALF, 0, -HALF, HALF, 0, -HALF, HALF, 0, HALF};
        q.normal = new float[] {0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0};
        q.uv = new float[] {u, near, u + w, near, u + w, far, u, far};
        q.index = new int[] {0, 1, 2, 0, 2, 3, 2, 1, 0, 3, 2, 0};
        Model m = shapes[n] = new Model();
        m.radius = HALF * 1.5f;
        m.height = 0.1f;
        m.parts.add(q);
        return m;
    }
}
