package org.openisle.guide;

import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.SpiritFile;
import org.openisle.format.SpiritFile.Layer;
import org.openisle.render.Camera;
import org.openisle.world.Scene.Instance;

/** One of the player's two advisors: it floats just in front of them, talks, and points things out. */
public final class Spirit {
    // Places in the file, the same for both.
    private static final int HOVER = 2, BLINK_LEFT = 6, BLINK_RIGHT = 7, AAA = 8, OOO = 9, EEE = 10, SMILE = 12, LOOK_ACROSS = 19, LOOK_UP = 20,
            LEFT_IN = 28, LEFT_UP = 29, RIGHT_IN = 30, RIGHT_UP = 31;
    /** Things to do with the hands while talking. */
    private static final int[] GESTURES = {21, 23, 38, 39, 43, 56};
    private static final float DEEP = 1.3f, TALL = 0.27f; // how far off it floats, and how tall it looks there

    private final SpiritFile file;
    public final Instance body;
    private final float side;                      // -1 on the left of the screen, 1 on the right
    private float shown, clock, blink = 2, mouth, wide, arm, across, up, doing = -1;
    private int gesture;
    private boolean leftArm, wasTalking;
    private float x, y;

    public Spirit(SpiritFile file, boolean good) {
        this.file = file;
        side = good ? 1 : -1;
        body = new Instance(file.model, new Placement(Kind.OBJECT, "SPIRIT", "", 0, 0), 0, 1);
        body.scripted = true;
        body.scale = TALL / file.height;
        clock = good ? 0 : 0.6f;
    }

    /** Whether there is anything of it to draw. */
    public boolean visible() { return shown > 0.01f; }

    /**
     * out: whether it should be there. talk: how open its mouth is and how wide, or null when silent. target: what to
     * point at in the world, or null. spot: where on the screen to be, from 0 to 1 across and down, or null.
     */
    public void step(float dt, boolean out, float[] talk, float[] target, float[] spot, Camera c, float aspect) {
        clock += dt;
        shown += Math.max(-dt * 1.6f, Math.min(dt * 1.6f, (out ? 1 : 0) - shown));
        if (!visible()) { arm = 0; doing = -1; return; }
        float half = (float) Math.tan(c.fov / 2) * DEEP, ease = shown * shown * (3 - 2 * shown);
        // Off to its own side and above the words; it comes in from beyond the edge.
        float px = side * (half * aspect * 0.72f + (1 - ease) * half * 1.1f), py = -half * 0.12f + (1 - ease) * half * 0.5f;
        if (spot != null) {
            float ax = (spot[0] * 2 - 1) * half * aspect, ay = Math.max((1 - spot[1] * 2) * half + TALL * 0.5f, -half * 0.35f); // its feet there, but clear of the words
            px = ax + side * (1 - ease) * half * 1.1f;
            py = ay + (1 - ease) * half * 0.5f;
        }
        if (shown < 0.05f) { x = px; y = py; }
        x += (px - x) * Math.min(1, dt * 4);       // from one place to another it flies
        y += (py - y) * Math.min(1, dt * 4);
        px = x;
        py = y;
        y += Math.sin(clock * 1.7) * 0.012f;

        // Which way is the thing it points at, from where it floats?
        float turn = side * 0.35f, wantAcross = 0, wantUp = 0;
        boolean pointing = false;
        if (target != null) {
            float dx = target[0] - c.x, dy = target[1] - c.y, dz = target[2] - c.z;
            float r = dx * c.rx + dz * c.rz, u = dx * c.ux + dy * c.uy + dz * c.uz, f = dx * c.fx + dy * c.fy + dz * c.fz;
            float a = f > 0.5f ? r / f * DEEP - px : Math.signum(r) * 2, h = f > 0.5f ? u / f * DEEP - py - TALL * 0.6f : 0;
            pointing = true;
            if (arm < 0.05f) leftArm = a > 0;      // it faces us, so its left is our right
            wantAcross = Math.max(-1, Math.min(1, a * 1.4f));
            wantUp = Math.max(-1, Math.min(1, (float) Math.atan2(h, Math.abs(a) + 0.15f) / 1.2f));
            turn = -wantAcross * 0.12f;
        }
        float k = Math.min(1, dt * 5);
        across += (wantAcross - across) * k;
        up += (wantUp - up) * k;
        arm += Math.max(-dt * 1.5f, Math.min(dt * 1.5f, (pointing ? 1 : 0) - arm));

        float[] pose = file.start();
        Layer hover = file.layer(HOVER);
        if (hover != null) file.lay(pose, hover, clock / hover.seconds % 1, 1, false);
        boolean talking = talk != null;
        if (talking && !wasTalking && !pointing && Math.random() < 0.7) { gesture = GESTURES[(int) (Math.random() * GESTURES.length)]; doing = 0; }
        wasTalking = talking;
        Layer g = doing < 0 ? null : file.layer(gesture);
        if (g != null) {
            doing += dt;
            float t = doing / g.seconds;
            if (t >= 1 || pointing) doing = -1;
            else file.lay(pose, g, t, Math.min(1, Math.min(t, 1 - t) * 6), false);
        }
        file.lay(pose, file.layer(LOOK_ACROSS), 0.5f + across * 0.22f, arm * 0.8f, false);
        if (arm > 0) {
            file.lay(pose, file.layer(leftArm ? LEFT_IN : RIGHT_IN), arm, Math.min(1, arm * 4), false);
            if (arm >= 0.99f) file.lay(pose, file.layer(leftArm ? LEFT_UP : RIGHT_UP), 0.5f + up * 0.5f, 1, false);
        }
        if ((blink -= dt) < 0) blink = 2 + (float) Math.random() * 4;
        if (blink < 0.18f) for (int b : new int[] {BLINK_LEFT, BLINK_RIGHT}) file.lay(pose, file.layer(b), 1 - Math.abs(blink - 0.09f) / 0.09f, 1, true);
        float open = talk == null ? 0 : talk[0];
        mouth += (open - mouth) * Math.min(1, dt * 22);
        wide += ((talk == null ? 0 : talk[1]) - wide) * Math.min(1, dt * 12);
        file.lay(pose, file.layer(wide > 0.45f ? EEE : wide < 0.2f ? OOO : AAA), 1, mouth, true);
        if (!talking) file.lay(pose, file.layer(SMILE), 1, 0.35f, true);
        body.pose.set(file.clip(pose));

        // Standing square to the player, whichever way they look, then turned a little.
        float s = (float) Math.sin(turn), n = (float) Math.cos(turn);
        float[] m = body.m;
        m[0] = c.rx * n - c.fx * s; m[1] = -c.fy * s; m[2] = c.rz * n - c.fz * s;
        m[3] = c.ux; m[4] = c.uy; m[5] = c.uz;
        m[6] = c.rx * s + c.fx * n; m[7] = c.fy * n; m[8] = c.rz * s + c.fz * n;
        float low = y - TALL * 0.5f;
        body.x = c.x + c.rx * x + c.ux * low + c.fx * DEEP;
        body.y = c.y + c.uy * low + c.fy * DEEP;
        body.z = c.z + c.rz * x + c.uz * low + c.fz * DEEP;
    }
}
