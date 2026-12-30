package oiandroid.input;

import java.util.ArrayDeque;

/**
 * Makes fingers into the game's mouse. Everything happens on the game's own thread: events come in as they were,
 * with their time, and step() is called before every picture.
 */
public final class Fingers {

    /** What one finger does when it moves over the land. */
    public enum Mode { MOVE, ACT, DRAW }

    private enum State { NONE, WAITING, HOLDING, HOVERING, TWO, OVER }

    static final long HOLD = 350, HOLD_MENU = 160, TWICE = 320; // milliseconds
    private static final float NOTCH = 0.14f;      // how much nearer one notch of the wheel goes
    private static final float ROUND = 0.006f;     // how far the game turns for a dot, with the middle button

    private final Mouse mouse;
    private final Runnable buzz;
    private float slop = 8;                        // how far a finger may shake, in the game's dots
    private Mode mode = Mode.MOVE;
    private State state = State.NONE;
    private int first = -1, second = -1, button;
    private long since, tapped = -10000;
    private float x, y, sx, sy, qx, qy, tapX, tapY;
    private final ArrayDeque<Runnable> queue = new ArrayDeque<>();

    /** buzz: called when a finger has been held still long enough to pick something up */
    public Fingers(Mouse mouse, Runnable buzz) {
        this.mouse = mouse;
        this.buzz = buzz;
    }

    public void slop(float dots) { slop = dots; }
    public Mode mode() { return mode; }
    public void mode(Mode m) { cancel(); mode = m; }

    public void down(int id, float px, float py, long now) {
        if (state == State.NONE) {
            while (!queue.isEmpty()) queue.poll().run();
            first = id;
            x = sx = px;
            y = sy = py;
            since = now;
            state = State.WAITING;
            mouse.land(px, py);
            return;
        }
        if (second >= 0 || state == State.OVER || state == State.HOLDING && button == Mouse.RIGHT) return; // the hand is busy
        if (state == State.HOLDING) mouse.release(button);
        second = id;
        qx = px;
        qy = py;
        state = State.TWO;
        beginTwo();
    }

    public void move(int id, float px, float py, long now) {
        if (id == first) { x = px; y = py; } else if (id == second) { qx = px; qy = py; } else return;
        if (state == State.TWO) { two(); return; }
        if (id != first) return;
        if (state == State.WAITING && Math.hypot(x - sx, y - sy) > slop) {
            int where = mouse.where();
            if (where == Mouse.WATCH || where == Mouse.AIM || where == 0 || where == Mouse.LAND && mode == Mode.DRAW) state = State.HOVERING;
            else hold(where == Mouse.LAND && mode == Mode.ACT ? Mouse.RIGHT : Mouse.LEFT);
        }
        if (state == State.HOLDING || state == State.HOVERING) mouse.move(x, y);
    }

    public void up(int id, float px, float py, long now) {
        if (id != first && id != second) return;
        if (state == State.WAITING && id == first) { tap(now); reset(); return; }
        if (state == State.HOLDING && id == first) { mouse.move(px, py); mouse.release(button); reset(); return; }
        if (state == State.TWO) { endTwo(); state = State.OVER; }
        if (id == first) first = -1; else second = -1;
        if (state == State.HOVERING || first < 0 && second < 0) reset();
    }

    /** All fingers are gone, and none of it was meant. */
    public void cancel() {
        if (state == State.HOLDING) mouse.release(button);
        if (state == State.TWO) endTwo();
        while (!queue.isEmpty()) queue.poll().run();
        reset();
    }

    /** Before every picture. */
    public void step(long now) {
        if (!queue.isEmpty()) { queue.poll().run(); return; }
        if (state != State.WAITING) return;
        int where = mouse.where();
        if (where == Mouse.LAND && now - since >= HOLD) {
            if (mode == Mode.DRAW) return;
            hold(Mouse.RIGHT);
            buzz.run();
        } else if (where == Mouse.MENU && now - since >= HOLD_MENU) hold(Mouse.LEFT);
    }

    private void reset() { state = State.NONE; first = second = -1; }

    private void hold(int b) {
        button = b;
        state = State.HOLDING;
        mouse.press(b, 1);
    }

    private void tap(long now) {
        if (mouse.where() == Mouse.AIM) return;    // there is a button to fire with
        boolean twice = now - tapped < TWICE && Math.hypot(x - tapX, y - tapY) < slop * 5;
        tapped = twice ? -10000 : now;
        tapX = x;
        tapY = y;
        // On the land a tap does something there, as the right button does. Two of them go there
        int b = mouse.where() != Mouse.LAND || twice && mode == Mode.MOVE ? Mouse.LEFT : Mouse.RIGHT;
        queue.add(() -> { });                      // the hand has to arrive first
        queue.add(() -> mouse.press(b, twice ? 2 : 1));
        queue.add(() -> mouse.release(b));
    }

    // ---- two fingers: pinch, twist, and drag to turn about a place

    private float cx, cy, wide, turned, vx, vy, slid, grown, spun;
    private boolean turning, zooming;

    private void beginTwo() {
        cx = (x + qx) / 2;
        cy = (y + qy) / 2;
        wide = Math.max(1, (float) Math.hypot(qx - x, qy - y));
        turned = (float) Math.atan2(qy - y, qx - x);
        slid = grown = spun = 0;
        sx = cx;
        sy = cy;
        turning = zooming = false;
        mouse.land(cx, cy);
    }

    private void two() {
        float nx = (x + qx) / 2, ny = (y + qy) / 2, w = Math.max(1, (float) Math.hypot(qx - x, qy - y)), a = (float) Math.atan2(qy - y, qx - x);
        float dx = nx - cx, dy = ny - cy, grew = (float) Math.log(w / wide), spin = a - turned;
        if (spin > Math.PI) spin -= (float) (2 * Math.PI);
        if (spin < -Math.PI) spin += (float) (2 * Math.PI);
        cx = nx; cy = ny; wide = w; turned = a;
        grown += grew;
        spun += spin;
        slid = (float) Math.hypot(cx - sx, cy - sy);
        int where = mouse.where();
        if (!zooming && Math.abs(grown) > 0.08f) { zooming = true; grew = 0; }
        if (where == Mouse.MENU || where == Mouse.TEMPLE) {
            float by = -dy / 34 - (where == Mouse.TEMPLE && zooming ? grew / NOTCH : 0);
            if (by != 0) mouse.wheel(by);
            return;
        }
        if (where != Mouse.LAND) return;
        if (!turning && (slid > slop * 2 || Math.abs(spun) > 0.14f)) {
            turning = true;
            vx = sx;
            vy = sy;
            mouse.press(Mouse.MIDDLE, 1);
        } else if (turning) {
            vx += dx - spin / ROUND;               // the land goes round with the fingers
            vy += dy;
            mouse.move(vx, vy);
        }
        if (zooming && grew != 0) mouse.wheel(-grew / NOTCH);
    }

    private void endTwo() { if (turning) mouse.release(Mouse.MIDDLE); turning = false; }
}
