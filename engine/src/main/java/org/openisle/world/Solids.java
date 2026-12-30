package org.openisle.world;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ModelArchive.Part;
import org.openisle.world.Scene.Instance;

/**
 * Things that roll and topple, as in the bowling. Each is a cloud of points, its model's own corners; each point is a stiff spring
 * with friction wherever it touches the land or the face of another thing. The numbers come from the game's PhysicsConstants.txt,
 * and the method is openblack's (Physics/Body and DynamicsSystem, GPL-3.0), which follows the original's.
 */
public final class Solids {
    private static final float STEP = 0.005f, GRAVITY = 9.81f, AHEAD = 0.06f, FASTEST = 124, SPINS = (float) (3 * Math.PI);

    /** Density, stiffness, damping, friction, share of spin kept each second, and drag, for each sort of stuff. */
    private float[][] stuff = new float[0][];

    /** Takes the game's numbers: a version, how many rows, then six numbers a row. */
    public void stuff(String text) {
        String[] w = text.trim().split("\\s+");
        try {
            int n = Integer.parseInt(w[1]);
            float[][] rows = new float[n][6];
            for (int i = 0; i < n * 6; i++) rows[i / 6][i % 6] = Float.parseFloat(w[2 + i]);
            stuff = rows;
        } catch (RuntimeException e) { /* then nothing rolls */ }
    }

    /** What a thing is made of, how heavy it is at its plain size, and how easily it comes to rest; or null if it isn't one of these. */
    private float[][] made(Instance i) {
        if (!i.placement.command.equals("CREATE_MOBILE_STATIC")) return null;
        int row = i.placement.type == 56 ? 19 : i.placement.type == 57 ? 20 : -1;
        return row < 0 || row >= stuff.length ? null : new float[][] {stuff[row], {row == 19 ? 250 : 2000, row == 19 ? 0.5f : 1}};
    }

    private static final class Point {
        float lx, ly, lz, far, x, y, z, reach;     // about its middle; how far out; where it will be; how far out then
        float depth, first, cx, cy, cz, ax, ay, az, nx, ny, nz;
        Body other;
    }

    private static final class Body {
        final Instance thing;
        final boolean moves;
        float x, y, z, vx, vy, vz, lx, ly, lz;     // its middle, how fast it goes, and its turning
        final float[] a = new float[9];            // its axes, a row each
        float mx, my, mz, scale, mass, stiff, damp, grip, keep, drag, radius, calm;
        final float[][] un = new float[3][3], in = new float[3][3];
        Point[] points;
        int[] face;
        float[] flat, normal;
        float fx, fy, fz, tx, ty, tz, gx, gy, gz, speed;
        int touching, age;
        boolean rests, touched;

        Body(Instance i, float[] stuff, float weight, float calm, boolean moves) {
            thing = i;
            this.moves = moves;
            this.calm = calm;
            scale = i.scale;
            List<Part> parts = new ArrayList<>();
            for (Part p : i.model.parts) if ((p.detail & Part.NEAR) != 0) parts.add(p);
            int n = 0, f = 0;
            for (Part p : parts) { n += p.pos.length / 3; f += p.index.length; }
            points = new Point[n];
            face = new int[f];
            n = f = 0;
            for (Part p : parts) {
                for (int k : p.index) face[f++] = n + k;
                for (int k = 0; k < p.pos.length; k += 3) { mx += p.pos[k]; my += p.pos[k + 1]; mz += p.pos[k + 2]; Point q = points[n++] = new Point(); q.lx = p.pos[k]; q.ly = p.pos[k + 1]; q.lz = p.pos[k + 2]; }
            }
            mx /= n; my /= n; mz /= n;
            for (Point p : points) {
                p.lx = (p.lx - mx) * scale; p.ly = (p.ly - my) * scale; p.lz = (p.lz - mz) * scale;
                p.far = p.reach = (float) Math.sqrt(p.lx * p.lx + p.ly * p.ly + p.lz * p.lz);
                radius = Math.max(radius, p.far);
            }
            mass = Math.max(1, weight * scale * scale * scale);
            stiff = mass * stuff[1]; damp = mass * stuff[2]; grip = stuff[3];
            keep = (float) Math.pow(stuff[4], STEP);
            drag = radius * radius * stuff[5] * 0.3f;
            double[][] t = new double[3][3];
            double each = mass / n;
            for (Point p : points) {
                t[0][0] += (p.ly * p.ly + p.lz * p.lz) * each; t[1][1] += (p.lx * p.lx + p.lz * p.lz) * each; t[2][2] += (p.lx * p.lx + p.ly * p.ly) * each;
                t[0][1] -= p.lx * p.ly * each; t[0][2] -= p.lx * p.lz * each; t[1][2] -= p.ly * p.lz * each;
            }
            t[1][0] = t[0][1]; t[2][0] = t[0][2]; t[2][1] = t[1][2];
            double det = 0;
            for (int k = 0; k < 3; k++) det += t[0][k] * (t[1][(k + 1) % 3] * t[2][(k + 2) % 3] - t[1][(k + 2) % 3] * t[2][(k + 1) % 3]);
            for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) {
                in[r][c] = (float) t[r][c];
                un[c][r] = (float) ((t[(r + 1) % 3][(c + 1) % 3] * t[(r + 2) % 3][(c + 2) % 3] - t[(r + 1) % 3][(c + 2) % 3] * t[(r + 2) % 3][(c + 1) % 3]) / det);
            }
            flat = new float[face.length];
            normal = new float[face.length];
            double out = 0;                        // whether its faces are drawn from outside or in
            for (int turn = 0; turn < 2; turn++) {
                out = 0;
                for (int k = 0; k < face.length; k += 3) {
                    Point p = points[face[k]], q = points[face[k + 1]], r = points[face[k + 2]];
                    float ux = q.lx - p.lx, uy = q.ly - p.ly, uz = q.lz - p.lz, wx = r.lx - p.lx, wy = r.ly - p.ly, wz = r.lz - p.lz;
                    float nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx;
                    out += nx * p.lx + ny * p.ly + nz * p.lz;
                    float l = Math.max(1e-9f, (float) Math.sqrt(nx * nx + ny * ny + nz * nz));
                    flat[k] = nx / l; flat[k + 1] = ny / l; flat[k + 2] = nz / l;
                }
                if (out >= 0 || !moves) break;
                for (int k = 0; k < face.length; k += 3) { int s = face[k + 1]; face[k + 1] = face[k + 2]; face[k + 2] = s; }
            }
            age = -Math.round(scale * i.model.height / 2 * 1000);
            sit();
        }

        /** Takes its place from the thing itself. */
        void sit() {
            for (int r = 0; r < 9; r += 3) {
                float l = (float) Math.sqrt(thing.m[r] * thing.m[r] + thing.m[r + 1] * thing.m[r + 1] + thing.m[r + 2] * thing.m[r + 2]);
                for (int k = 0; k < 3; k++) a[r + k] = thing.m[r + k] / l;
            }
            float px = mx * scale, py = my * scale, pz = mz * scale;
            x = thing.x + px * a[0] + py * a[3] + pz * a[6];
            y = thing.y + px * a[1] + py * a[4] + pz * a[7];
            z = thing.z + px * a[2] + py * a[5] + pz * a[8];
            place(0, 0, 0);
            for (Point p : points) { p.cx = p.ax = p.x; p.cy = p.ay = p.y; p.cz = p.az = p.z; p.first = p.depth = 0; }
        }

        private void place(float ox, float oy, float oz) {
            for (Point p : points) {
                float wx = p.lx * a[0] + p.ly * a[3] + p.lz * a[6] + ox, wy = p.lx * a[1] + p.ly * a[4] + p.lz * a[7] + oy, wz = p.lx * a[2] + p.ly * a[5] + p.lz * a[8] + oz;
                p.x = x + wx; p.y = y + wy; p.z = z + wz;
                p.reach = Math.max(0.001f, (float) Math.sqrt(wx * wx + wy * wy + wz * wz));
            }
            for (int k = 0; k < flat.length; k += 3) for (int c = 0; c < 3; c++) normal[k + c] = flat[k] * a[c] + flat[k + 1] * a[3 + c] + flat[k + 2] * a[6 + c];
        }

        /** Looks a little way ahead along its path, and starts adding up what pushes it. */
        void begin(Terrain land) {
            touched = false;
            fx = fy = fz = tx = ty = tz = 0;
            gx = x; gy = y; gz = z;
            touching = 0;
            if (!moves) return;
            if (rests) { for (Point p : points) { p.cx = p.x; p.cy = p.y; p.cz = p.z; p.depth = 0; } return; }
            place(vx * AHEAD, vy * AHEAD, vz * AHEAD);
            gx += vx * AHEAD; gy += vy * AHEAD; gz += vz * AHEAD;
            fx -= vx * speed * drag; fy -= vy * speed * drag + mass * GRAVITY; fz -= vz * speed * drag;
            for (Point p : points) {
                float h = land.heightAt(p.x, p.z);
                p.depth = h - p.y;
                p.other = null;
                p.cx = p.x; p.cy = p.y; p.cz = p.z;
                if (p.depth < 0) continue;
                touching++;
                touched = true;
                p.cy = h;
                float sx = land.heightAt(p.x + 0.5f, p.z) - land.heightAt(p.x - 0.5f, p.z), sz = land.heightAt(p.x, p.z + 0.5f) - land.heightAt(p.x, p.z - 0.5f), l = (float) Math.sqrt(sx * sx + 1 + sz * sz);
                p.nx = -sx / l; p.ny = 1 / l; p.nz = -sz / l;
            }
        }

        private boolean inner(Point s, Point e, float px, float py, float pz, float nx, float ny, float nz) {
            float dx = e.x - s.x, dy = e.y - s.y, dz = e.z - s.z, ox = px - s.x, oy = py - s.y, oz = pz - s.z;
            return (dx * oy - ox * dy) * nz + (dz * ox - oz * dx) * ny + (dy * oz - oy * dz) * nx > 0;
        }

        /** Pushes its points out of the faces of another. */
        boolean meet(Body o) {
            boolean hit = false;
            for (Point p : points) {
                float wx = p.x - o.x, wy = p.y - o.y, wz = p.z - o.z;
                if (wx * wx + wy * wy + wz * wz >= o.radius * o.radius) continue;
                float dx = p.x - x, dy = p.y - y, dz = p.z - z, best = -1, hx = 0, hy = 0, hz = 0;
                int found = -1;
                for (int k = 0; k < o.face.length; k += 3) {
                    float nx = o.normal[k], ny = o.normal[k + 1], nz = o.normal[k + 2], facing = nx * dx + nz * dz + ny * dy;
                    if (facing >= -0.0001f) continue;
                    Point a = o.points[o.face[k]];
                    float t = -((p.z - a.z) * nz + (p.y - a.y) * ny + (p.x - a.x) * nx) / facing;
                    if (t >= 0 || t <= best) continue;
                    float qx = p.x + t * dx, qy = p.y + t * dy, qz = p.z + t * dz;
                    Point b = o.points[o.face[k + 1]], c = o.points[o.face[k + 2]];
                    if (!o.inner(a, b, qx, qy, qz, nx, ny, nz) || !o.inner(b, c, qx, qy, qz, nx, ny, nz) || !o.inner(c, a, qx, qy, qz, nx, ny, nz)) continue;
                    best = t; found = k; hx = qx; hy = qy; hz = qz;
                }
                if (found < 0) continue;
                touching++;
                p.cx = hx; p.cy = hy; p.cz = hz;
                p.other = o;
                p.nx = o.normal[found]; p.ny = o.normal[found + 1]; p.nz = o.normal[found + 2];
                float depth = p.reach - ((hz - z) * dz + (hy - y) * dy + (hx - x) * dx) / p.reach;
                if (p.depth < depth) { p.depth = depth; touched = o.touched = hit = true; }
            }
            return hit;
        }

        void push() {
            age += 5;
            if (touching == 0) return;
            for (Point p : points) {
                if (p.depth <= 0) { p.ax = p.cx; p.ay = p.cy; p.az = p.cz; p.first = 0; continue; }
                float k = stiff, d = damp, g = grip;
                if (p.other != null) { k = Math.min(k, p.other.stiff); d = Math.min(d, p.other.damp); g = Math.min(g, p.other.grip) * 0.3f; }
                float push;
                if (p.first == 0) { p.first = p.depth; push = p.depth * k; }
                else push = Math.max(0, k * p.first + (p.depth - p.first) * 200 * (p.reach / p.far) * d);
                float most = push * g, hx = (p.ax - p.cx) * k, hy = (p.ay - p.cy) * k, hz = (p.az - p.cz) * k, h = hx * hx + hy * hy + hz * hz;
                if (most * most < h) {             // it slides
                    float s = most / (float) Math.sqrt(h);
                    hx *= s; hy *= s; hz *= s;
                    p.ax = p.cx + hx / k; p.ay = p.cy + hy / k; p.az = p.cz + hz / k;
                }
                float ox = p.nx * push + hx, oy = p.ny * push + hy, oz = p.nz * push + hz;
                fx += ox; fy += oy; fz += oz;
                float rx = p.x - gx, ry = p.y - gy, rz = p.z - gz;
                tx += ry * oz - rz * oy; ty += rz * ox - rx * oz; tz += rx * oy - ry * ox;
                Body o = p.other;
                if (o == null) continue;
                o.fx -= ox; o.fy -= oy; o.fz -= oz;
                rx = p.x - o.x; ry = p.y - o.y; rz = p.z - o.z;
                o.tx -= ry * oz - rz * oy; o.ty -= rz * ox - rx * oz; o.tz -= rx * oy - ry * ox;
            }
        }

        /** Moves it on. True if it has just come to rest. */
        boolean move() {
            if (!moves || rests && !touched) return false;
            lx = (lx + tx * STEP) * keep; ly = (ly + ty * STEP) * keep; lz = (lz + tz * STEP) * keep;
            float bx = lx * a[0] + ly * a[1] + lz * a[2], by = lx * a[3] + ly * a[4] + lz * a[5], bz = lx * a[6] + ly * a[7] + lz * a[8];
            float ox = bx * un[0][0] + by * un[1][0] + bz * un[2][0], oy = bx * un[0][1] + by * un[1][1] + bz * un[2][1], oz = bx * un[0][2] + by * un[1][2] + bz * un[2][2];
            float spin = ox * ox + oy * oy + oz * oz;
            if (spin > SPINS * SPINS) { float s = SPINS / (float) Math.sqrt(spin); ox *= s; oy *= s; oz *= s; }
            vx += fx / mass * STEP; vy += fy / mass * STEP; vz += fz / mass * STEP;
            speed = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
            if (speed > FASTEST) { float s = FASTEST / speed; vx *= s; vy *= s; vz *= s; speed = FASTEST; }
            float slow = (rests ? 4 : age > 15000 ? age / 15000f : 1) * calm;
            if (touching != 0 && speed < slow && spin < slow * slow * 0.25f) {
                float s = 1 / (radius * radius * mass);
                if ((tx * tx + ty * ty + tz * tz) * s * s < slow * slow && (rests || age > 0)) {
                    vx = vy = vz = lx = ly = lz = speed = 0;
                    boolean fresh = !rests;
                    rests = true;
                    if (fresh) place(0, 0, 0);
                    return fresh;
                }
            }
            rests = false;
            float wx = (ox * a[0] + oy * a[3] + oz * a[6]) * STEP, wy = (ox * a[1] + oy * a[4] + oz * a[7]) * STEP, wz = (ox * a[2] + oy * a[5] + oz * a[8]) * STEP;
            float angle = (float) Math.sqrt(wx * wx + wy * wy + wz * wz);
            if (angle > 1e-5f) {
                wx /= angle; wy /= angle; wz /= angle;
                float c = (float) Math.cos(angle), s = (float) Math.sin(angle);
                for (int r = 0; r < 9; r += 3) {
                    float ux = a[r], uy = a[r + 1], uz = a[r + 2], along = (ux * wx + uy * wy + uz * wz) * (1 - c);
                    a[r] = ux * c + (wy * uz - wz * uy) * s + wx * along;
                    a[r + 1] = uy * c + (wz * ux - wx * uz) * s + wy * along;
                    a[r + 2] = uz * c + (wx * uy - wy * ux) * s + wz * along;
                }
                for (int r = 0; r < 9; r += 3) { float l = (float) Math.sqrt(a[r] * a[r] + a[r + 1] * a[r + 1] + a[r + 2] * a[r + 2]); a[r] /= l; a[r + 1] /= l; a[r + 2] /= l; }
            }
            x += vx * STEP; y += vy * STEP; z += vz * STEP;
            return false;
        }

        /** Stands the thing itself where this is. */
        void show(Scene scene) {
            System.arraycopy(a, 0, thing.m, 0, 9);
            float px = mx * scale, py = my * scale, pz = mz * scale;
            thing.x = x - px * a[0] - py * a[3] - pz * a[6];
            thing.y = y - px * a[1] - py * a[4] - pz * a[7];
            thing.z = z - px * a[2] - py * a[5] - pz * a[8];
            thing.light = scene.terrain.lightAt(thing.x, thing.z);
        }
    }

    private final Scene scene;
    private final List<Body> bodies = new ArrayList<>();
    private final Set<Instance> free = new HashSet<>();
    private float left;
    private Instance hit, hitter;

    Solids(Scene scene) { this.scene = scene; }

    /** Whether this rolls and topples, rather than only falling. */
    public boolean takes(Instance i) { return made(i) != null; }

    /** Whether it gives way when it is hit. */
    public void movable(Instance i, boolean on) { if (on) free.add(i); else { free.remove(i); bodies.removeIf(b -> b.thing == i && b.rests); } }

    /** Whether it is on the move. */
    public boolean moving(Instance i) { for (Body b : bodies) if (b.thing == i) return b.moves && !b.rests; return false; }

    /** The last thing to be hit by another, or null; and that other. */
    public Instance hit() { return hit; }
    public Instance hitter() { return hitter; }
    public void forget() { hit = hitter = null; }

    /** Lets it go, with a speed in metres a second. */
    public void launch(Instance i, float vx, float vy, float vz) {
        float[][] m = made(i);
        stop(i);
        i.held = false;
        Body b = new Body(i, m[0], m[1][0], m[1][1], true);
        float low = 0;                             // not from under the ground
        for (Point p : b.points) low = Math.max(low, scene.terrain.heightAt(p.x, p.z) - p.y);
        b.y += low;
        b.vx = vx; b.vy = vy; b.vz = vz;
        b.speed = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
        bodies.add(b);
    }

    /** Takes it out of all this, where it is. */
    public void stop(Instance i) { bodies.removeIf(b -> b.thing == i); }

    void step(float dt) {
        bodies.removeIf(b -> b.thing.hidden || b.thing.held || !scene.instances.contains(b.thing));
        boolean any = false;
        for (Body b : bodies) any |= b.moves && !b.rests;
        if (!any) { bodies.clear(); left = 0; return; }
        for (Instance i : scene.instances) {       // whatever is in the way
            boolean still = i.placement.command.equals("CREATE_NEW_FEATURE") && i.placement.key.equals("Bowling End");
            if (i.hidden || i.held || !still && !free.contains(i)) continue;
            boolean in = false, near = false;
            for (Body b : bodies) { in |= b.thing == i; near |= b.moves && !b.rests && Math.hypot(b.x - i.x, b.z - i.z) < i.model.radius * i.scale + b.radius + 4 + b.speed * 0.2f; }
            if (in || !near) continue;
            float[][] m = still ? new float[][] {stuff[0], {1e5f, 1}} : made(i);
            if (m == null) continue;
            Body b = new Body(i, m[0], m[1][0], m[1][1], !still);
            b.rests = true;
            bodies.add(b);
        }
        left = Math.min(0.25f, left + dt);
        for (; left >= STEP; left -= STEP) {
            for (Body b : bodies) b.begin(scene.terrain);
            for (Body a : bodies) if (a.moves) for (Body b : bodies) {
                if (a == b || a.rests && b.rests) continue;
                float dx = a.x - b.x, dy = a.y - b.y, dz = a.z - b.z, r = a.radius + b.radius;
                if (dx * dx + dy * dy + dz * dz >= (r + 0.1f) * (r + 0.1f) + (a.speed + b.speed) * 0.2f || !a.meet(b)) continue;
                if (hit != b.thing || hitter != a.thing) { hit = b.thing; hitter = a.thing; }
            }
            for (Body b : bodies) b.push();
            for (Body b : bodies) if (b.moves) b.move();
        }
        for (Body b : bodies) if (b.moves) b.show(scene);
    }
}
