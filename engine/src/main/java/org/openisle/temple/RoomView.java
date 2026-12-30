package org.openisle.temple;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ModelArchive.Part;
import org.openisle.format.ModelArchive.Texture;
import org.openisle.format.TempleFiles.Room;
import org.openisle.world.Scene.Instance;

/** A room split into its pieces, so each can be hidden, pressed, written on or skipped when out of sight. */
final class RoomView {
    /** Light that leaves colours as they are, for things we add. */
    static final Texture PLAIN = plain();
    static final int BUTTONS = 0xf762332e, SCROLLS = 0xfa0fe8f5; // the game's skins for each

    private static Texture plain() {
        int[] p = new int[256 * 256];
        Arrays.fill(p, 0xFF76746A);
        return new Texture(256, p);
    }

    /** One piece of a room. */
    static final class Thing {
        Instance body, mirror;
        Part part;                                 // null for whole models
        float x, y, z, w, h;                       // middle, width across, height
        float u0 = 9, u1 = -9, v0 = 9, v1 = -9;    // which bit of the skin it shows
        boolean glass;
        String label;
        java.util.function.Consumer<float[]> act;  // given the point that was pressed
        Page page;
        boolean flat;                              // worth a closer look when pressed

        int triangles() { return part == null ? 0 : part.index.length / 3; }
        void show(boolean yes) { body.hidden = !yes; if (mirror != null) mirror.hidden = !yes; }
    }

    final Room room;
    final List<Thing> things = new ArrayList<>();
    final float midX, midZ;
    private boolean shiny;                         // a see-through floor: what is above shows in it
    private final List<Instance> out = new ArrayList<>();

    RoomView(Room r) {
        room = r;
        midX = (r.low[0] + r.high[0]) / 2;
        midZ = (r.low[2] + r.high[2]) / 2;
        for (Part p : r.solid.parts) add(p, false);
        for (Part p : r.glass.parts) add(p, true);
        for (Thing t : things) shiny |= t.glass && t.h < 0.5f && t.w > 40 && Math.abs(t.y) < 1;
        if (shiny) for (Thing t : things) if (!t.glass) reflect(t);
    }

    Thing add(Part p, boolean glass) {
        float[] lo = {1e9f, 1e9f, 1e9f}, hi = {-1e9f, -1e9f, -1e9f};
        for (int i = 0; i < p.pos.length; i++) {
            lo[i % 3] = Math.min(lo[i % 3], p.pos[i]);
            hi[i % 3] = Math.max(hi[i % 3], p.pos[i]);
        }
        Thing t = new Thing();
        t.glass = glass;
        t.part = p;
        t.x = (lo[0] + hi[0]) / 2;
        t.y = (lo[1] + hi[1]) / 2;
        t.z = (lo[2] + hi[2]) / 2;
        t.w = (float) Math.hypot(hi[0] - lo[0], hi[2] - lo[2]);
        t.h = hi[1] - lo[1];
        for (int i = 0; i < p.uv.length; i += 2) {
            t.u0 = Math.min(t.u0, p.uv[i]); t.u1 = Math.max(t.u1, p.uv[i]);
            t.v0 = Math.min(t.v0, p.uv[i + 1]); t.v1 = Math.max(t.v1, p.uv[i + 1]);
        }
        Model m = new Model();
        m.parts.add(p);
        for (int i = 0; i < p.pos.length; i += 3) { // about its own middle, so it can be skipped when out of sight
            p.pos[i] -= t.x; p.pos[i + 1] -= t.y; p.pos[i + 2] -= t.z;
            m.radius = Math.max(m.radius, (float) Math.sqrt(p.pos[i] * p.pos[i] + p.pos[i + 1] * p.pos[i + 1] + p.pos[i + 2] * p.pos[i + 2]));
        }
        m.height = t.h;
        t.body = body(m, t.x, t.y, t.z);
        if (p.skin == -1 && p.index.length == 3) t.body.hidden = true; // markers over the doors, not scenery
        things.add(t);
        return t;
    }

    /** Puts a whole model into the room. */
    Thing add(Instance i, float width, float height) {
        Thing t = new Thing();
        t.body = i;
        t.x = i.x; t.y = i.y; t.z = i.z; t.w = width; t.h = height;
        if (shiny) reflect(t);
        things.add(t);
        return t;
    }

    void remove(Thing t) { things.remove(t); }

    static Instance body(Model m, float x, float y, float z) { return new Instance(m, new Placement(Kind.BUILDING, "ROOM", "", x, z), y, 1); }

    private void reflect(Thing t) {
        t.mirror = body(t.body.model, t.x, -t.y, t.z);
        t.mirror.hidden = t.body.hidden;
        copy(t);
    }

    /** Keeps a reflection with what it reflects. */
    static void follow(Thing t) { if (t.mirror != null) copy(t); }

    private static void copy(Thing t) {
        Instance a = t.body, b = t.mirror;
        b.x = a.x; b.y = -a.y; b.z = a.z; b.scale = a.scale; b.hidden = a.hidden;
        for (int r = 0; r < 9; r += 3) { b.m[r] = a.m[r]; b.m[r + 1] = -a.m[r + 1]; b.m[r + 2] = a.m[r + 2]; }
    }

    /** A flat surface facing the middle of the room, standing upright. */
    Thing board(float x, float y, float z, float nx, float nz, float w, float h, Texture skin, boolean glass) {
        float l = (float) Math.hypot(nx, nz), rx = -nz / l, rz = nx / l; // to the right, seen from in front
        Part p = new Part();
        p.detail = Part.NEAR | Part.MIDDLE | Part.FAR;
        p.texture = skin;
        p.blend = glass;
        p.lightMap = PLAIN;
        p.uv2 = new float[8];
        p.pos = new float[12];
        p.normal = new float[12];
        p.uv = new float[] {0, 0, 1, 0, 0, 1, 1, 1};
        for (int i = 0; i < 4; i++) {
            float a = (i % 2 == 0 ? -0.5f : 0.5f) * w;
            p.pos[i * 3] = x + rx * a;
            p.pos[i * 3 + 1] = y + (i < 2 ? 0.5f : -0.5f) * h;
            p.pos[i * 3 + 2] = z + rz * a;
            p.normal[i * 3] = nx / l;
            p.normal[i * 3 + 2] = nz / l;
        }
        p.index = new int[] {0, 1, 2, 2, 1, 3};
        return add(p, glass);
    }

    /** Everything to draw, in order: solid things nearest first, their reflections, then what can be seen through. */
    List<Instance> visible(float cx, float cy, float cz) {
        out.clear();
        List<Thing> solid = new ArrayList<>(), glass = new ArrayList<>();
        for (Thing t : things) (t.glass ? glass : solid).add(t);
        java.util.Map<Thing, Float> far = new java.util.IdentityHashMap<>();
        for (Thing t : things) {
            Instance i = t.body;
            float dx = i.x - cx, dy = i.y - cy, dz = i.z - cz;
            far.put(t, (float) Math.sqrt(dx * dx + dy * dy + dz * dz) - (t.glass ? 0 : i.model.radius * i.scale));
        }
        solid.sort((a, b) -> Float.compare(far.get(a), far.get(b)));
        glass.sort((a, b) -> Float.compare(far.get(b), far.get(a)));
        for (Thing t : solid) out.add(t.body);
        for (Thing t : solid) if (t.mirror != null) { if (t.part == null) copy(t); out.add(t.mirror); }
        for (Thing t : glass) out.add(t.body);
        return out;
    }

    /** What a ray meets first: the thing, with hit[0] set to how far along. Null if nothing. */
    Thing hit(float[] o, float[] d, float[] hit) {
        Thing best = null;
        float near = 1e9f;
        for (Thing t : things) {
            Instance b = t.body;
            if (b.hidden || t.glass && t.act == null && t.label == null) continue;
            float dx = b.x - o[0], dy = b.y - o[1], dz = b.z - o[2], along = dx * d[0] + dy * d[1] + dz * d[2], r = b.model.radius * b.scale;
            float off = dx * dx + dy * dy + dz * dz - along * along;
            if (off > r * r || along < -r || along - r > near) continue;
            if (t.part == null && b.model.parts.size() > 0 && t.w < 12) { // a figure or a pin: anywhere close will do
                float mx = dx, my = dy + t.h / 2, mz = dz, k = mx * d[0] + my * d[1] + mz * d[2];
                float px = d[0] * k - mx, py = d[1] * k - my, pz = d[2] * k - mz;
                if (k > 0 && k < near && Math.hypot(px, pz) < t.w / 2 && Math.abs(py) < t.h / 2) { near = k; best = t; }
                continue;
            }
            // Into the model's own space, whose axes are at right angles.
            float[] m = b.m;
            float s = 1 / b.scale;
            float ax = -(dx * m[0] + dy * m[1] + dz * m[2]) * s, ay = -(dx * m[3] + dy * m[4] + dz * m[5]) * s, az = -(dx * m[6] + dy * m[7] + dz * m[8]) * s;
            float ex = (d[0] * m[0] + d[1] * m[1] + d[2] * m[2]) * s, ey = (d[0] * m[3] + d[1] * m[4] + d[2] * m[5]) * s, ez = (d[0] * m[6] + d[1] * m[7] + d[2] * m[8]) * s;
            for (Part p : b.model.parts) {
                float k = meet(p, ax, ay, az, ex, ey, ez, near);
                if (k < near) { near = k; best = t; }
            }
        }
        hit[0] = near;
        return best;
    }

    private static float meet(Part p, float ox, float oy, float oz, float dx, float dy, float dz, float best) {
        float[] v = p.pos;
        for (int i = 0; i < p.index.length; i += 3) {
            int a = p.index[i] * 3, b = p.index[i + 1] * 3, c = p.index[i + 2] * 3;
            float e1x = v[b] - v[a], e1y = v[b + 1] - v[a + 1], e1z = v[b + 2] - v[a + 2], e2x = v[c] - v[a], e2y = v[c + 1] - v[a + 1], e2z = v[c + 2] - v[a + 2];
            float px = dy * e2z - dz * e2y, py = dz * e2x - dx * e2z, pz = dx * e2y - dy * e2x, det = e1x * px + e1y * py + e1z * pz;
            if (Math.abs(det) < 1e-9f) continue;
            float tx = ox - v[a], ty = oy - v[a + 1], tz = oz - v[a + 2], u = (tx * px + ty * py + tz * pz) / det;
            if (u < 0 || u > 1) continue;
            float qx = ty * e1z - tz * e1y, qy = tz * e1x - tx * e1z, qz = tx * e1y - ty * e1x, w = (dx * qx + dy * qy + dz * qz) / det;
            if (w < 0 || u + w > 1) continue;
            float t = (e2x * qx + e2y * qy + e2z * qz) / det;
            if (t > 0.05f && t < best) best = t;
        }
        return best;
    }
}
