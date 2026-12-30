package org.openisle.temple;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.openisle.creature.Creature;
import org.openisle.creature.Desire;
import org.openisle.creature.Species;
import org.openisle.format.GameText;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.TempleFiles.Light;
import org.openisle.format.TempleFiles.Room;
import org.openisle.render.Camera;
import org.openisle.script.Journal;
import org.openisle.temple.RoomView.Thing;
import org.openisle.world.Scene;
import org.openisle.world.Scene.Instance;

/**
 * Inside the temple. The rooms, lights, flights through the doors, buttons and words are the game's; which
 * button does what was worked out from their pictures and the advisors' lines. See docs/TEMPLE_FORMAT.md.
 */
public final class Temple {
    public static final int SLOTS = 21;            // picture frames in the Save Game Room

    /** A saved game as it hangs on the wall. */
    public static final class Slot {
        public String title = "";
        public BufferedImage picture;
    }

    /** What the temple needs from the rest of the program. */
    public interface Host {
        Scene scene();
        /** 1 to 5, 9 for Creature Isle, or 0. */
        int land();
        Room room(String name) throws IOException;
        /** One of the pins in Data/Citadel/icons, or null. */
        Model pin(String name);
        BufferedImage paper();
        Slot slot(int n);                          // null if empty
        void save(int n);
        void load(int n);
        void delete(int n);
        Journal journal();
        /** A door, a button or a scroll. */
        void sound(String what);
        /** Back outside: to this place on the land, or where we came from if null. */
        void leave(float[] place);
    }

    private static final String MAIN = "main";
    private static final String[] ROOMS = {MAIN, "savegame", "creature", "challenge", "options", "credits", "multi"};
    private static final String[] TITLES = {"ROOM_WORLD_TITLE", "ROOM_SAVEGAME_TITLE", "ROOM_CREATURE_TITLE", "ROOM_CHALLENGE_TITLE",
        "ROOM_GAMEOPTIONS_TITLE", "ROOM_CREDITS_TITLE", "ROOM_UNIVERSE_TITLE"};

    private final Host host;
    private final GameText text;
    private final Map<String, RoomView> views = new HashMap<>();
    private RoomView view;
    private String room = MAIN;

    // Where we are and where we are going.
    private float x, y, z, yaw, pitch;
    private Route route;                           // the flight we are on, or null
    private float clock;
    private String goal = MAIN;                    // where it ends
    private int doors;                             // how many doorways of it are behind us
    private float driftX, driftY, driftZ;          // walking about gathers and loses speed too
    private Thing close;                           // what we have gone up to for a better look
    private float[] stand;                         // where we were before that

    private Relief relief;
    private Scene mapped;
    private final List<Thing> pins = new ArrayList<>();
    private final boolean[] shown = {true, true, true, true, true}; // creatures, challenges, temples, influence, miracles
    private Creature chosen;
    private final List<Thing> bodies = new ArrayList<>();
    private Thing over;
    private final float[] overAt = {0};

    public Temple(Host host, GameText text) {
        this.host = host;
        this.text = text;
    }

    public String title() { return text.get(TITLES[Arrays.asList(ROOMS).indexOf(room)]); }
    public String room() { return room; }
    public static String[] rooms() { return ROOMS.clone(); }
    public boolean moving() { return route != null; }
    /** What the pointer is on, in the game's words, or "". */
    public String label() { return over == null || over.label == null ? "" : over.label; }
    /** How far away the pointer meets the room. */
    public float reach() { return overAt[0]; }

    // ---- coming, going and looking around

    public void enter(String first) throws IOException {
        route = null;
        driftX = driftY = driftZ = 0;
        go(first);
        goal = first;
        float[][] p = view.room.path;
        jump(p[0]);
        fly(new Route().along(p, view.room.seconds), 14);
    }

    private String said = "";                      // a reminder that was asked for

    private void go(String name) throws IOException {
        said = "";
        RoomView v = views.get(name);
        if (v == null) views.put(name, v = furnish(new RoomView(host.room(name)), name));
        view = v;
        room = name;
        close = null;
        over = null;
        refresh();
    }

    private float[] pose() { return new float[] {x, y, z, x + (float) (Math.sin(yaw) * Math.cos(pitch)) * 30, y + (float) Math.sin(pitch) * 30, z + (float) (Math.cos(yaw) * Math.cos(pitch)) * 30}; }

    private void jump(float[] p) {
        x = p[0]; y = p[1]; z = p[2];
        yaw = (float) Math.atan2(p[3] - x, p[5] - z);
        pitch = (float) Math.atan2(p[4] - y, Math.hypot(p[3] - x, p[5] - z));
    }

    private void fly(Route r, float from) {
        route = r.ready(from);
        clock = 0;
        doors = 0;
    }

    /** A route that starts where we are, looking the way we look. */
    private Route here(float speed) { return new Route().by(x, y, z, new float[] {pose()[3], pose()[4], pose()[5]}, speed); }

    private static float ease(float t) { return t * t * (3 - 2 * t); }

    private static float[] blend(float[] a, float[] b, float t) {
        float[] o = new float[6];
        // Blend directions, not targets, so the view turns evenly however far off they are.
        float la = length(a), lb = length(b);
        for (int i = 0; i < 3; i++) {
            o[i] = a[i] + (b[i] - a[i]) * t;
            o[i + 3] = o[i] + 30 * ((a[i + 3] - a[i]) / la * (1 - t) + (b[i + 3] - b[i]) / lb * t);
        }
        return o;
    }

    private static float length(float[] p) { return Math.max(0.01f, (float) Math.sqrt((p[3] - p[0]) * (p[3] - p[0]) + (p[4] - p[1]) * (p[4] - p[1]) + (p[5] - p[2]) * (p[5] - p[2]))); }

    /** Skips to the end of a flight. */
    public void hurry() { if (route != null) clock = route.seconds(); update(0, 0, 0, 0); }

    public void update(float dt, float forward, float right, float up) {
        if (route != null) {
            clock += dt;
            float at = Math.min(clock, route.seconds()) * Route.RATE;
            int i = Math.min(route.at.length - 2, (int) at);
            while (doors < route.doors.size() && at >= route.doors.get(doors)) {
                arrive(route.rooms.get(doors++));
            }
            float[] a = route.at[i], b = route.at[i + 1];
            float k = at - i;
            x = a[0] + (b[0] - a[0]) * k;
            y = a[1] + (b[1] - a[1]) * k;
            z = a[2] + (b[2] - a[2]) * k;
            yaw = a[3] + (b[3] - a[3]) * k;
            pitch = a[4] + (b[4] - a[4]) * k;
            if (clock >= route.seconds()) route = null;
        } else {
            float sy = (float) Math.sin(yaw), cy = (float) Math.cos(yaw), l = Math.max(1, (float) Math.sqrt(forward * forward + right * right + up * up)), k = 1 - (float) Math.exp(-7 * dt);
            if (forward != 0 || right != 0 || up != 0) close = null;
            driftX += ((sy * forward + cy * right) / l * 24 - driftX) * k;
            driftY += (up / l * 24 - driftY) * k;
            driftZ += ((cy * forward - sy * right) / l * 24 - driftZ) * k;
            float speed = (float) Math.sqrt(driftX * driftX + driftY * driftY + driftZ * driftZ), s = speed * dt;
            if (speed > 0.05f) {
                float[] d = {driftX / speed, driftY / speed, driftZ / speed}, far = {0};
                view.hit(new float[] {x, y, z}, d, far); // stop short of walls
                if (far[0] > s + 3 && far[0] < 1e8f) { x += d[0] * s; y += d[1] * s; z += d[2] * s; } else driftX = driftY = driftZ = 0;
                y = Math.max(view.room.low[1] + 2, Math.min(view.room.high[1] - 2, y));
            }
        }
        leaves(clock * Route.RATE, dt);
        for (Thing t : bodies) {
            t.body.pose.advance(dt);
        }
        for (Thing t : pins) if (view == views.get(MAIN)) { t.body.yaw += dt * 0.8f; t.body.place(); }
    }

    public void look(float across, float down) {
        if (route != null) return;
        yaw += across;
        pitch = Math.max(-1.3f, Math.min(1.3f, pitch + down));
    }

    public void camera(Camera c) {
        c.x = x; c.y = y; c.z = z; c.yaw = yaw; c.pitch = pitch;
        c.update();
    }

    /** Everything to draw. Both rooms, while passing from one to the other. */
    public List<Instance> visible() {
        List<Instance> l = new ArrayList<>(view.visible(x, y, z));
        if (route == null) return l;
        int at = (int) (clock * Route.RATE);
        if (doors < route.doors.size() && route.doors.get(doors) - at < Route.RATE * 3f) {
            RoomView v = views.get(route.rooms.get(doors));
            if (v != null && v != view) l.addAll(v.visible(x, y, z));
        }
        if (doors > 0 && at - route.doors.get(doors - 1) < Route.RATE * 2.3f && behind != null && behind != view) l.addAll(behind.visible(x, y, z));
        return l;
    }

    // ---- pointing and pressing

    public void point(float[] dir) {
        float[] o = {x, y, z};
        over = view.hit(o, dir, overAt);
        if (over != null && over.label != null) return;
        String door = door(o, dir, overAt[0]);
        if (door == null) return;
        over = new Thing();
        over.label = door.equals("exit") ? text.get("TOOLTIP_38") : text.get(TITLES[Arrays.asList(ROOMS).indexOf(door)]);
        over.act = p -> {
            if (door.equals("exit")) host.leave(null); else walk(door);
        };
    }

    /** The doorway a ray goes through, if any: in the World Room they are all around, elsewhere there is one. */
    private String door(float[] o, float[] d, float far) {
        String best = null;
        float near = 8;
        for (String r : ROOMS) {
            if (room.equals(MAIN) == r.equals(MAIN) && !room.equals(MAIN)) continue;
            float[] p = doorway(room.equals(MAIN) ? r : room);
            float dx = p[0] - o[0], dy = 9 - o[1], dz = p[2] - o[2], k = dx * d[0] + dy * d[1] + dz * d[2];
            if (k < 3 || far < k - 14) continue;
            float px = d[0] * k - dx, py = (d[1] * k - dy) * 0.8f, pz = d[2] * k - dz, off = (float) Math.sqrt(px * px + py * py + pz * pz);
            if (off < near) { near = off; best = room.equals(MAIN) ? r.equals(MAIN) ? "exit" : r : MAIN; }
        }
        return best;
    }

    /** The start of the game's flight into a room is its doorway; for the World Room, the way in from outside. */
    private float[] doorway(String name) {
        // Known before the room is loaded, from the lights the game points at each door.
        float[][] at = {{0, 0, 60}, {-53, 0, -53}, {77, 0, -1}, {53, 0, -53}, {53, 0, 54}, {-77, 0, 0}, {-53, 0, 53}};
        return !name.equals(MAIN) && views.containsKey(name) ? views.get(name).room.path[0] : at[Arrays.asList(ROOMS).indexOf(name)];
    }

    public void press(float[] dir) {
        if (route != null) { hurry(); return; }
        point(dir);
        if (over == null) return;
        float[] at = {x + dir[0] * overAt[0], y + dir[1] * overAt[0], z + dir[2] * overAt[0]};
        Thing t = over;
        if (t.part != null && t.part.skin == RoomView.BUTTONS) host.sound("button");
        if (t.act != null) t.act.accept(at);
        else if (t.flat && t != close) approach(t);
        else if (close != null) {                  // stepping back again
            close = null;
            fly(here(45).by(stand[0], stand[1], stand[2], new float[] {stand[3], stand[4], stand[5]}, 45), 0);
        }
    }

    /** Turns a page. Returns false if there was none under the pointer. */
    public boolean wheel(float[] dir, float notches) {
        if (route != null) return true;
        point(dir);
        if (over == null || over.page == null) {
            float d = Math.max(-6, Math.min(6, -notches * 4)); // otherwise move along the line of sight
            if (overAt[0] - d > 4 && overAt[0] < 1e8f) { driftX += dir[0] * d * 7; driftY += dir[1] * d * 7; driftZ += dir[2] * d * 7; }
            return false;
        }
        if (over.page.scroll(notches * 90)) { over.part.texture = over.page.paint(host.paper()); host.sound("scroll"); }
        return true;
    }

    /** Goes up to something flat until it fills the view. */
    private void approach(Thing t) {
        if (close == null) stand = pose();
        close = t;
        float nx = view.midX - t.x, nz = view.midZ - t.z, l = (float) Math.hypot(nx, nz);
        float d = Math.max(t.h, t.w * 0.62f) * 1.08f;
        float low = t.triangles() == 2 ? 1.6f : 0; // leave room for the buttons under a picture
        d = Math.min(d + low * 2.4f, l * 1.4f);
        fly(here(45).by(t.x + nx / l * d, t.y - low, t.z + nz / l * d, new float[] {t.x, t.y - low, t.z}, 45), 0);
    }

    private static final float WALK = 36;

    /** Walks to another room, through the World Room if need be, in one go. */
    public void walk(String name) {
        if (route == null ? name.equals(room) : name.equals(goal)) return;
        if (name.equals(room)) { hurry(); if (name.equals(room)) return; } // changed our mind back again: just finish
        float speed = route == null ? 0 : route.at[Math.min(route.at.length - 1, (int) (clock * Route.RATE))][5];
        goal = name;
        try {
            left = room;
            Route r = here(WALK);
            float[] from = {x, y, z};
            if (!room.equals(MAIN)) {              // back the way we came in
                float[][] in = view.room.path;
                int near = 0;
                for (int i = 0; i < in.length; i++) if (far(in[i]) < far(in[near])) near = i;
                for (int i = near; i > 0; i -= 6) r.by(in[i][0], in[i][1], in[i][2], null, WALK);
                float[] d = in[0];
                float l = (float) Math.hypot(d[0], d[2]);
                r.by(d[0], Math.min(d[1], 13), d[2], null, WALK).door(MAIN);
                from = new float[] {d[0] * (l - 12) / l, 11, d[2] * (l - 12) / l};
                r.by(from[0], from[1], from[2], null, WALK);
                if (!views.containsKey(MAIN)) views.put(MAIN, furnish(new RoomView(host.room(MAIN)), MAIN));
            }
            if (name.equals(MAIN)) {
                float[][] p = views.get(MAIN).room.path;
                float[] end = p[p.length - 1];
                around(r, from, new float[] {end[0], end[1], end[2]}, false);
                r.by(end[0], end[1], end[2], new float[] {end[3], end[4], end[5]}, 22);
            } else {
                if (!views.containsKey(name)) views.put(name, furnish(new RoomView(host.room(name)), name));
                RoomView v = views.get(name);
                float[][] in = v.room.path;
                around(r, from, in[0], true);
                r.door(name).along(in, v.room.seconds);
            }
            close = null;
            driftX = driftY = driftZ = 0;
            ready(MAIN);
            ready(name);
            fly(r, speed);
        } catch (IOException e) { /* a room whose files are missing stays shut */ }
    }

    /** Fills a room's frames and scrolls before it comes into sight through its doorway. */
    private void ready(String name) {
        RoomView v = view, w = views.get(name);
        String was = room;
        if (w == null || w == v) return;
        view = w;
        room = name;
        refresh();
        view = v;
        room = was;
    }

    private double far(float[] p) { return Math.hypot(Math.hypot(p[0] - x, p[1] - y), p[2] - z); }

    /** Across the World Room, round the pool rather than through walls and pillars. */
    private static void around(Route route, float[] from, float[] to, boolean out) {
        float ring = 27, r = (float) Math.hypot(from[0], from[2]), end = (float) Math.hypot(to[0], to[2]);
        double a = Math.atan2(from[0], from[2]), turn = Math.IEEEremainder(Math.atan2(to[0], to[2]) - a, 2 * Math.PI);
        if (r > ring + 4) for (float k = r - 6; k > ring + 4; k -= 6) route.by((float) Math.sin(a) * k, from[1] + (11 - from[1]) * (r - k) / (r - ring), (float) Math.cos(a) * k, null, WALK);
        int n = (int) (Math.abs(turn) * 8);
        for (int i = 1; i <= n; i++) {
            double b = a + turn * i / (n + 1);
            float t = i / (float) (n + 1), start = Math.min(r, ring), stop = out ? ring : Math.min(end, ring), k = start + (stop - start) * t;
            if (out && r < ring) k = r + (ring - r) * Math.min(1, t * 3);
            route.by((float) Math.sin(b) * k, 11, (float) Math.cos(b) * k, null, WALK);
        }
        if (!out) return;
        a = Math.atan2(to[0], to[2]);
        for (float k = ring + 4; k < end - 3; k += 6) route.by((float) Math.sin(a) * k, 11 + (to[1] - 11) * (k - ring) / (end - ring), (float) Math.cos(a) * k, null, WALK);
    }

    // ---- the doors

    private static final int LEAF = 0xf79ccf2a;    // the game's skin for them
    private static final class Leaf { Thing body; float hingeX, hingeZ, x, z, way; }
    private final Map<String, List<Leaf>> hung = new HashMap<>();
    private final Map<String, Float> open = new HashMap<>();

    /** Finds each doorway's two leaves in the World Room, and which edge of each is hung. */
    private void hang(RoomView v) {
        for (int i = 1; i < ROOMS.length; i++) {
            float[] d = doorway(ROOMS[i]);
            double a = Math.atan2(d[0], d[2]);
            List<Leaf> pair = new ArrayList<>();
            float mx = 0, mz = 0;
            for (Thing t : v.things) {
                if (t.part == null || t.part.skin != LEAF || Math.abs(Math.IEEEremainder(Math.atan2(t.x, t.z) - a, 2 * Math.PI)) > 0.2) continue;
                Leaf l = new Leaf();
                l.body = t;
                l.x = t.x;
                l.z = t.z;
                mx += t.x;
                mz += t.z;
                pair.add(l);
            }
            if (pair.size() != 2) continue;
            mx /= 2;
            mz /= 2;
            for (Leaf l : pair) {
                l.hingeX = mx + (l.x - mx) * 2;
                l.hingeZ = mz + (l.z - mz) * 2;
                float vx = mx - l.hingeX, vz = mz - l.hingeZ; // from the hinge to where the leaves meet
                l.way = Math.signum(-vz * mx + vx * mz); // so that they open away from the pool
            }
            hung.put(ROOMS[i], pair);
        }
    }

    /** Swings the doors a flight is about to pass through, or has just passed. */
    private void leaves(float at, float dt) {
        for (Map.Entry<String, List<Leaf>> e : hung.entrySet()) {
            float want = 0;
            if (route != null) for (int i = 0; i < route.doors.size(); i++) {
                String to = route.rooms.get(i), side = to.equals(MAIN) ? left : to;
                if (!side.equals(e.getKey())) continue;
                float t = (route.doors.get(i) - at) / Route.RATE; // seconds until we are in the doorway
                want = Math.max(want, t > 0 ? Math.max(0, Math.min(1, (1.7f - t) / 1.1f)) : Math.max(0, Math.min(1, (2.2f + t) / 1.2f)));
            }
            float was = open.getOrDefault(e.getKey(), 0f);
            want = Math.max(was - dt * 1.4f, Math.min(was + dt * 1.4f, want));
            if (want == was) continue;
            if (was == 0) host.sound("door");
            if (want == 0) host.sound("doorclose");
            open.put(e.getKey(), want);
            for (Leaf l : e.getValue()) {
                float a = l.way * ease(want) * 1.75f, c = (float) Math.cos(a), s = (float) Math.sin(a), dx = l.x - l.hingeX, dz = l.z - l.hingeZ;
                Instance b = l.body.body;
                b.x = l.hingeX + dx * c - dz * s;
                b.z = l.hingeZ + dx * s + dz * c;
                b.yaw = a;
                b.place();
                RoomView.follow(l.body);
            }
        }
    }

    private String left = MAIN;                    // the room a flight set out from

    private RoomView behind;                       // the room we have just left

    private void arrive(String name) {
        behind = view;
        try { go(name); } catch (IOException e) { /* already loaded by now */ }
    }

    // ---- what is in each room

    private RoomView furnish(RoomView v, String name) {
        List<Thing> pages = new ArrayList<>(), frames = new ArrayList<>();
        for (Thing t : new ArrayList<>(v.things)) {
            boolean whole = t.part.skin == -1 || t.part.skin == RoomView.SCROLLS;
            whole &= t.u1 - t.u0 > 0.95f && t.v1 - t.v0 > 0.95f && t.h > 10;
            if (whole && t.triangles() == 12) pages.add(t);
            if (whole && t.triangles() == 2) frames.add(t);
            if (t.part.skin == RoomView.BUTTONS) button(t, name);
            if (name.equals(MAIN) && t.part.skin == RoomView.SCROLLS && t.triangles() == 116 && t.h < 5) sign(v, t);
        }
        double turn = Math.atan2(v.room.path[0][0] - v.midX, v.room.path[0][2] - v.midZ); // clockwise from the door
        pages.sort((a, b) -> Double.compare(around(v, a, turn), around(v, b, turn)));
        for (Thing t : pages) { t.flat = true; t.part.lightMap = RoomView.PLAIN; }
        sort(v, frames);
        if (name.equals("creature")) {             // end a little lower than the game does, as our three stand on the ground
            float[] e = v.room.path[v.room.path.length - 1].clone();
            e[4] -= 9;
            float[][] p = Arrays.copyOf(v.room.path, v.room.path.length + 30);
            for (int i = 0; i < 30; i++) p[v.room.path.length + i] = blend(v.room.path[v.room.path.length - 1], e, ease((i + 1) / 30f));
            v.room.path = p;
        }
        if (name.equals(MAIN)) hang(v);
        parts.put(name, new Thing[][] {pages.toArray(new Thing[0]), frames.toArray(new Thing[0])});
        if (name.equals("creature")) {
            String[] heads = {"ROOM_ACTIONS_LEARNT_SCROLL_TITLE", "ROOM_MAGIC_SCROLL_TITLE", "ROOM_LIKES_SCROLL_TITLE", "ROOM_CREATURE_SCROLL_TITLE"};
            headers(v, pages, heads);
        }
        if (name.equals("credits")) {
            String[] heads = new String[7];
            for (int i = 0; i < 7; i++) heads[i] = "LIBRARY_ROOM_0" + (i + 1);
            headers(v, pages, heads);
        }
        return v;
    }

    private final Map<String, Thing[][]> parts = new HashMap<>();

    private static double around(RoomView v, Thing t, double from) {
        double a = Math.atan2(t.x - v.midX, t.z - v.midZ) - from;
        return (a % (2 * Math.PI) + 2 * Math.PI) % (2 * Math.PI);
    }

    /** Puts picture frames in the order of the spotlights the game numbers for them. */
    private static void sort(RoomView v, List<Thing> frames) {
        List<Light> spots = v.room.lights("PICTURE SPOT");
        List<Thing> left = new ArrayList<>(frames), out = new ArrayList<>();
        for (Light l : spots) {
            Thing best = null;
            double d = 40;
            for (Thing t : left) {
                double q = Math.hypot(Math.hypot(t.x - l.to[0], t.z - l.to[2]), (t.y - l.to[1]) * 2);
                if (q < d) { d = q; best = t; }
            }
            if (best != null) { out.add(best); left.remove(best); }
        }
        out.addAll(left);
        frames.clear();
        frames.addAll(out);
        for (Thing t : frames) { t.flat = true; t.part.lightMap = RoomView.PLAIN; }
    }

    /** The small rolls above the scrolls in the cave and the Library carry their titles. */
    private void headers(RoomView v, List<Thing> pages, String[] names) {
        for (int i = 0; i < pages.size() && i < names.length; i++) {
            Thing p = pages.get(i), best = null;
            for (Thing t : v.things) {
                if (t.part == null || t.triangles() != 284 || t.part.skin != RoomView.SCROLLS) continue;
                if (best == null || Math.hypot(t.x - p.x, t.z - p.z) < Math.hypot(best.x - p.x, best.z - p.z)) best = t;
            }
            if (best == null) continue;
            float nx = v.midX - best.x, nz = v.midZ - best.z, l = (float) Math.hypot(nx, nz), h = best.h * 0.5f, w = best.w * 0.62f;
            v.board(best.x + nx / l * best.h * 0.35f, best.y, best.z + nz / l * best.h * 0.35f, nx, nz, w, h, Page.sign(text.get(names[i]), w / h), true);
        }
    }

    private void sign(RoomView v, Thing t) {
        double a = Math.atan2(t.x, t.z);
        String best = "exit";
        double d = 0.5;
        for (int i = 1; i < ROOMS.length; i++) {
            float[] p = doorway(ROOMS[i]);
            double q = Math.abs(Math.IEEEremainder(Math.atan2(p[0], p[2]) - a, 2 * Math.PI));
            if (q < d) { d = q; best = ROOMS[i]; }
        }
        String to = best, words = text.get(to.equals("exit") ? "ROOM_EXIT_TITLE" : TITLES[Arrays.asList(ROOMS).indexOf(to)]);
        float l = (float) Math.hypot(t.x, t.z), nx = -t.x / l, nz = -t.z / l, w = t.w * 0.84f, h = t.h * 0.62f;
        Thing b = v.board(t.x + nx * 0.7f, t.y, t.z + nz * 0.7f, nx, nz, w, h, Page.sign(words, w / h), true);
        b.label = t.label = words;
        b.act = t.act = p -> { if (to.equals("exit")) host.leave(null); else walk(to); };
    }

    private int nearest(Thing t, String name) {
        Thing[] f = parts.get(name)[1];
        int best = 0;
        for (int i = 1; i < f.length; i++) if (gap(f[i], t) < gap(f[best], t)) best = i;
        return best;
    }

    private static double gap(Thing f, Thing t) { return Math.hypot(f.x - t.x, f.z - t.z) + Math.abs(f.y - f.h * 0.6f - t.y); }

    // Which of the pictures on the button skin a button shows.
    private static final int CREATURES = 0, CHALLENGES = 1, TEMPLES = 2, INFLUENCE = 3, MIRACLES = 4;
    private static final int CROSS = 10, IN = 11, OUT = 12;

    private static int symbol(Thing t) {
        float u = (t.u0 + t.u1) / 2, v = (t.v0 + t.v1) / 2;
        if (v > 0.8f) return u < 0.6f ? CROSS : OUT;
        if (v > 0.62f && u > 0.6f) return IN;
        if (v > 0.55f) return CREATURES;
        if (v < 0.25f) return u < 0.35f ? TEMPLES : CHALLENGES;
        return u < 0.6f ? MIRACLES : INFLUENCE;
    }

    private void button(Thing t, String name) {
        int s = symbol(t);
        if (name.equals(MAIN) && s < 5) {
            t.label = text.get("TOOLTIP_" + (29 + s));
            t.act = p -> { shown[s] = !shown[s]; refresh(); };
        } else if (name.equals("savegame") && s >= CROSS) {
            t.label = text.get(s == IN ? "TOOLTIP_42" : s == OUT ? "TOOLTIP_43" : "TOOLTIP_44");
            t.act = p -> {
                int n = nearest(t, name);
                if (s == IN) host.save(n); else if (s == OUT) host.load(n); else host.delete(n);
                refresh();
            };
        } else if (name.equals("challenge") && s >= CROSS) {
            t.label = text.get("TOOLTIP_46");
            t.act = p -> {
                int n = nearest(t, name);
                if (n < host.journal().entries.size()) said = host.journal().entries.get(n).reminder;
            };
        }
    }

    /** Brings the words, pictures, buttons and map up to date. */
    public void refresh() {
        Thing[][] p = parts.get(room);
        if (p == null || host.scene() == null) return;
        switch (room) {
            case MAIN: map(); write(p[0], 0, text.get("ROOM_WORLD_TITLE"), people()); break;
            case "savegame": saves(p); break;
            case "creature": cave(p[0]); break;
            case "challenge": challenges(p); break;
            case "credits": library(p[0]); break;
            default: break;
        }
    }

    private void write(Thing[] pages, int i, String title, List<String> lines) {
        if (i >= pages.length) return;
        Thing t = pages[i];
        float at = t.page == null || !t.page.title.equals(title) ? 0 : t.page.at;
        t.page = new Page(title, lines, t.w / t.h);
        t.page.at = at;
        t.part.texture = t.page.paint(host.paper());
        t.part.alphaCut = 0;
    }

    private static int percent(float v) { return Math.round(Math.max(0, Math.min(1, v)) * 100); }

    private List<String> people() {
        Scene s = host.scene();
        int all = 0, men = 0, gone = 0, built = 0, dispensers = 0;
        String[] jobs = {"FISHERMAN", "FARMER", "FORESTER", "TRADER"}, keys = {"FISHERMEN", "FARMERS", "FORESTERS", "TRADERS"};
        int[] count = new int[jobs.length];
        for (Instance i : s.instances) {
            if (i.placement.kind == Kind.BUILDING && !i.placement.command.equals("CREATE_CITADEL")) built++;
            if (i.placement.kind != Kind.VILLAGER) continue;
            if (i.hidden) { gone++; continue; }
            all++;
            if (!i.placement.key.endsWith("HOUSEWIFE")) men++;
            for (int j = 0; j < jobs.length; j++) if (i.placement.key.endsWith(jobs[j])) count[j]++;
        }
        List<String> l = new ArrayList<>();
        l.add(text.get("ROOM_TOTAL_POPULATION", all));
        l.add(text.get("ROOM_PERCENT_OF_POPULATION_THAT_ARE_MALE", all == 0 ? 0 : men * 100 / all));
        l.add(text.get("ROOM_NUMBER_OF_DEATHS_IN_YOUR_REGION", gone));
        l.add(text.get("ROOM_NUMBER_OF_BUILDINGS_BUILT", built));
        for (int j = 0; j < jobs.length; j++) if (count[j] > 0) l.add(text.get("ROOM_NUMBER_OF_" + keys[j], count[j]));
        return l;
    }

    // ---- the map in the pool

    private static final float FLOOR = 0.3f;

    private void map() {
        RoomView v = views.get(MAIN);
        Scene s = host.scene();
        for (Thing t : pins) v.remove(t);
        pins.clear();
        if (mapped != s) {
            v.things.removeIf(t -> relief != null && t.body.model == relief.model);
            relief = new Relief(s.terrain, 10.8f);
            mapped = s;
            Thing t = v.add(RoomView.body(relief.model, 0, FLOOR, 0), 24, 6);
            t.label = text.get("TOOLTIP_03");
            t.act = p -> host.leave(relief.world(p[0], p[2]));
        }
        if (shown[CREATURES]) for (Creature c : s.creatures) pin("I_creature_on_map", c.body.x, c.body.z, c.species.title);
        if (shown[TEMPLES]) for (Instance i : s.instances) if (i.placement.command.equals("CREATE_CITADEL")) pin("I_citadel_on_map", i.x, i.z, text.get("ACTIONS_ZOOMTO_CITADEL"));
        if (shown[INFLUENCE] && s.villages != null && s.villages.influence != null) for (Map.Entry<String, List<float[]>> e : s.villages.influence.borders.entrySet()) {
            Model m = relief.line(e.getValue(), s.villages.influence.colour(e.getKey()));
            if (m != null) pins.add(v.add(RoomView.body(m, 0, FLOOR, 0), 0, 0));
        }
        for (Thing t : v.things) {                 // each button is two: raised when on, pressed in when off
            if (t.part == null || t.part.skin != RoomView.BUTTONS || t.act == null) continue;
            t.show(t.y > 1.15f == shown[symbol(t)]);
        }
    }

    private void pin(String name, float wx, float wz, String words) {
        Model m = host.pin(name);
        if (m == null) return;
        float[] at = relief.place(wx, wz);
        Instance i = RoomView.body(m, at[0], at[1] + FLOOR, at[2]);
        i.scale = 2.4f / m.height;
        Thing t = views.get(MAIN).add(i, 1.6f, 2.4f);
        t.label = words;
        t.act = p -> host.leave(new float[] {wx, wz});
        pins.add(t);
    }

    // ---- saved games

    private void saves(Thing[][] p) {
        List<String> l = new ArrayList<>();
        boolean[] full = new boolean[p[1].length];
        for (int i = 0; i < p[1].length; i++) {
            Slot s = i < SLOTS ? host.slot(i) : null;
            full[i] = s != null;
            Thing f = p[1][i];
            f.part.texture = Page.picture(s == null ? null : s.picture, s == null ? "" : s.title, f.w / f.h);
            if (s != null) l.add((i + 1) + ".  " + s.title);
        }
        for (Thing t : view.things) {
            if (t.part == null || t.part.skin != RoomView.BUTTONS || t.act == null) continue;
            t.show(full[nearest(t, "savegame")] == (symbol(t) != IN));
        }
        write(p[0], 0, text.get("ROOM_SAVEGAME_TITLE"), l);
    }

    // ---- the creatures' own room

    private void cave(Thing[] pages) {
        Scene s = host.scene();
        if (s.creatures.isEmpty()) return;
        if (chosen == null || !s.creatures.contains(chosen)) chosen = s.creatures.get(0);
        for (Thing t : bodies) view.remove(t);
        bodies.clear();
        float[] e = view.room.path[view.room.path.length - 1]; // they stand where the way in ends up looking
        float dx = e[3] - e[0], dz = e[5] - e[2], l = (float) Math.hypot(dx, dz);
        dx /= l; dz /= l;
        for (int i = 0; i < s.creatures.size() && i < 3; i++) {
            Creature c = s.creatures.get(i);
            if (c.guest) continue;
            float side = s.creatures.size() == 1 || s.creatures.get(1).guest ? 0 : (i - 1) * 0.3f, fx = dx + dz * side, fz = dz - dx * side, fy = c == chosen ? -0.24f : -0.2f;
            float n = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
            float[] far = {0}, down = {0};
            view.hit(new float[] {e[0], e[1], e[2]}, new float[] {fx / n, fy / n, fz / n}, far); // where the ground comes into view
            float d = Math.min(32, Math.max(12, far[0] - 2)) / n, px = e[0] + fx * d, pz = e[2] + fz * d;
            view.hit(new float[] {px, e[1] + 6, pz}, new float[] {0, -1, 0}, down);
            Instance b = c.portrait();
            b.x = px; b.z = pz;
            b.y = e[1] + 6 - Math.min(40, down[0]);
            b.scale *= 8.5f / c.height();
            b.yaw = (float) Math.atan2(e[0] - px, -(e[2] - pz));
            b.place();
            Thing t = view.add(b, 6, 8.5f);
            t.label = c.species.title;
            t.act = p -> { chosen = c; refresh(); };
            bodies.add(t);
        }
        Creature c = chosen;
        List<String> a = new ArrayList<>();
        a.add(text.get("ROOM_CREATURE_SCROLL_NAME", c.species.title));
        List<String> kinds = text.numbered("ALIGNMENT");
        if (!kinds.isEmpty()) a.add(text.get("ROOM_CREATURE_SCROLL_ALIGNMENT", kinds.get(Math.round((c.goodness() + 1) / 2 * (kinds.size() - 1)))));
        a.add(text.get("ROOM_CREATURE_SCROLL_ENERGY", 100 - percent(c.mind.level(Desire.HUNGER))));
        a.add(text.get("ROOM_CREATURE_SCROLL_STRENGTH", percent((c.strength() + 1) / 2)));
        a.add(text.get("ROOM_CREATURE_SCROLL_FATNESS", percent((c.fatness() + 1) / 2)));
        a.add(text.get("ROOM_CREATURE_SCROLL_EXHAUSTION", percent(c.mind.level(Desire.TIREDNESS))));
        a.add(text.get("ROOM_CREATURE_SCROLL_DEHYDRATION", percent(c.mind.level(Desire.THIRST))));
        a.add(text.get("ROOM_CREATURE_SCROLL_AMOUNTOFPOO", percent(c.mind.level(Desire.POO))));
        a.add(text.get("ROOM_CREATURE_SCROLL_NUMBEROFPOOS", c.poos));
        a.add(text.get("ROOM_CREATURE_SCROLL_NUMBEROFPEOPLEKILLED", c.people));
        a.add(text.get("ROOM_CREATURE_SCROLL_NUMBEROFANIMALSKILLED", c.animals));
        write(pages, 3, text.get(c.master != null ? "ROOM_TYKE_SCROLL_TITLE" : "ROOM_CREATURE_SCROLL_TITLE"), a);

        List<String> m = new ArrayList<>();
        m.add(text.get(c.desire() == null ? "CREATURE_CURRENT_MOOD_04" : String.format("CREATURE_CURRENT_DESIRE_%02d", c.desire().number)));
        for (String f : c.opinions.likes("Eat", 4)) m.add(text.get("ROOM_LIKES_SCROLL_EAT", f));
        for (Desire d : Desire.values()) if (c.mind.level(d) > 0.005f) m.add(d.title.substring(0, 1).toUpperCase(Locale.ROOT) + d.title.substring(1) + ": " + percent(c.mind.level(d)) + "%");
        write(pages, 2, text.get("ROOM_LIKES_SCROLL_TITLE"), m);
        List<String> work = new ArrayList<>(), magic = new ArrayList<>();
        String whose = c.master != null ? "TYKE_" : "CREATURE_";
        c.deeds.learnt(false).forEach((q, v) -> { String k = q.replace("CREATURE_", whose); work.add(v >= 1 ? text.get(k) : text.get(k.replace("_LEARN_", "_HASNT_LEARN_")) + " " + percent(v) + "%"); });
        work.addAll(c.opinions.strongest(30));
        c.deeds.learnt(true).forEach((k, v) -> magic.add(text.get(k.replace("CREATURE_", whose)).trim() + (v >= 1 ? "" : " " + percent(v) + "%")));
        write(pages, 0, text.get("ROOM_ACTIONS_LEARNT_SCROLL_TITLE"), work);
        write(pages, 1, text.get("ROOM_MAGIC_SCROLL_TITLE"), magic);
    }

    // ---- challenges and reading matter

    private void challenges(Thing[][] p) {
        List<String> l = new ArrayList<>();
        List<Journal.Entry> met = host.journal().entries;
        int won = 0;
        for (Journal.Entry e : met) if (e.complete()) won++;
        l.add(text.get("ROOM_CHALLENGE_LIST_NUMBER_OF_DISCOVERED_CHALLENGE" + (met.size() == 1 ? "" : "S"), met.size()));
        l.add(text.get("ROOM_CHALLENGE_LIST_NUMBER_OF_COMPLETED_CHALLENGE" + (won == 1 ? "" : "S"), won));
        l.add("");
        for (Journal.Entry e : met) l.add((e.complete() ? "\u2713 " : "") + e.title);
        l.add("");
        for (String s : text.challenges(host.land())) { // the rest of this land's, still to be met
            boolean known = false;
            for (Journal.Entry e : met) known |= e.title.equals(s);
            if (!known) l.add("\u2022 " + s);
        }
        write(p[0], 0, text.get("ROOM_CHALLENGE_TITLE"), l);
        for (int i = 0; i < p[1].length; i++) p[1][i].part.texture = i < met.size() ? Page.picture(met.get(i).picture, met.get(i).title, p[1][i].w / p[1][i].h) : Page.picture(null, "", 1);
        for (Thing t : view.things) if (t.part != null && t.part.skin == RoomView.BUTTONS) { // a reminder for each one unfinished
            int n = nearest(t, "challenge");
            t.show(n < met.size() && !met.get(n).complete());
        }
    }

    private void library(Thing[] pages) {
        List<List<String>> l = new ArrayList<>();
        for (int i = 0; i < 7; i++) l.add(new ArrayList<>());
        l.get(0).addAll(text.numbered("INGAME_CREDITS"));
        for (String s : text.numbered("DYK")) {    // which scroll each tip belongs on is our own sorting
            String t = s.toLowerCase(Locale.ROOT);
            int to = t.matches("(?s).*(mouse|keyboard|key\\b|camera|action button|space bar|zoom).*") ? 1 : t.matches("(?s).*creature.*") ? 2
                    : t.matches("(?s).*(miracle|gesture|prayer).*") ? 4 : t.matches("(?s).*(village|people|disciple|building|scaffold|villager).*") ? 3 : 5;
            l.get(to).add(s);
            l.get(to).add("");
        }
        for (int i = 0; i < 7; i++) write(pages, i, text.get("LIBRARY_ROOM_0" + (i + 1)), l.get(i));
    }

    /** Words for the room as a whole, shown under the picture. */
    public String caption() { return !said.isEmpty() ? said : room.equals("multi") ? text.get(host.land() == 9 ? "CREATURE_ISLES_FUTURE_ROOM_DIALOG_BOX" : "FUTURE_ROOM_DIALOG_BOX") : ""; }
}
