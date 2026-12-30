package org.openisle.world;

import java.util.ArrayList;
import java.util.List;

/** Everything too small or too brief to have a body: falling grain, rain, flames, smoke, sparks and streaks of light. */
public final class Sparks {
    public enum Kind { DOT, STAR, SMOKE, FLAME, STREAK }
    private static final int MOST = 9000;

    public static final class Spark {
        public Kind kind;
        public float x, y, z, vx, vy, vz, x2, y2, z2; // a streak reaches from the first place to the second
        public float size, grow, alpha, age, life, heavy, floor = -1e9f, stay;
        public int colour, seed;
        public boolean bright;                     // adds light, and doesn't care how dark it is

        /** How solid it is now. */
        public float now() {
            float t = age / life;
            return alpha * Math.min(1, t * 12 + (kind == Kind.STREAK || heavy > 0 ? 1 : 0.1f)) * Math.min(1, (1 - t) * (heavy > 0 ? 8 : 2.2f));
        }
        public Spark moving(float vx, float vy, float vz) { this.vx = vx; this.vy = vy; this.vz = vz; return this; }
        public Spark growing(float g) { grow = g; return this; }
        /** Falls this fast, no lower than the floor, where it lies for a while. */
        public Spark falling(float pull, float floor, float stay) { heavy = pull; this.floor = floor; this.stay = stay; return this; }
        public Spark bright() { bright = true; return this; }
    }

    public final List<Spark> all = new ArrayList<>();
    /** Pictures of 256 by 256 dots, 32 to each: stars, smoke and flames. 0 to 255 for how solid each dot is; null for soft round ones. */
    public byte[] shapes, flames;
    private int count;

    public static float any() { return (float) Math.random(); }
    /** Between -r and r. */
    public static float about(float r) { return ((float) Math.random() * 2 - 1) * r; }

    public Spark add(Kind k, float x, float y, float z, float size, float life, int colour, float alpha) {
        Spark s = new Spark();
        s.kind = k;
        s.x = x; s.y = y; s.z = z;
        s.size = size;
        s.life = Math.max(0.01f, life);
        s.colour = colour;
        s.alpha = alpha;
        s.seed = count++ * 7;
        if (all.size() < MOST) all.add(s);
        return s;
    }

    /** A line of light, gone in a moment. */
    public Spark line(float x, float y, float z, float x2, float y2, float z2, float size, float life, int colour, float alpha) {
        Spark s = add(Kind.STREAK, x, y, z, size, life, colour, alpha);
        s.x2 = x2; s.y2 = y2; s.z2 = z2;
        return s;
    }

    void step(float dt) {
        int n = 0;
        for (int i = 0; i < all.size(); i++) {
            Spark s = all.get(i);
            s.age += dt;
            s.vy -= s.heavy * dt;
            s.x += s.vx * dt; s.y += s.vy * dt; s.z += s.vz * dt;
            if (s.kind == Kind.STREAK) { s.x2 += s.vx * dt; s.y2 += s.vy * dt; s.z2 += s.vz * dt; }
            s.size += s.grow * dt;
            if (s.y < s.floor && s.heavy > 0) {
                s.y = s.floor;
                if (s.stay <= 0) continue;
                s.vx = s.vy = s.vz = s.heavy = 0;
                s.life = Math.min(s.life, s.age + s.stay);
            }
            if (s.age < s.life && s.size > 0) all.set(n++, s);
        }
        all.subList(n, all.size()).clear();
    }
}
