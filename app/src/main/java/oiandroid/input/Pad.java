package oiandroid.input;

import oiandroid.awt.event.KeyEvent;

/** Makes a game controller into the game's mouse and keys. On the game's own thread, like Fingers. */
public final class Pad {
    public enum Button { A, B, X, Y, L1, R1, UP, DOWN, LEFT, RIGHT, START, SELECT, L3, R3 }

    private final Mouse mouse;
    private float lx, ly, rx, ry, out, in, x, y;
    private final boolean[] walking = new boolean[4];
    private static final int[] WAYS = {KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_UP, KeyEvent.VK_DOWN};
    private boolean placed;

    public Pad(Mouse mouse) { this.mouse = mouse; }

    /** Down and right are above 0; the triggers go from 0 to 1. */
    public void sticks(float lx, float ly, float rx, float ry, float leftTrigger, float rightTrigger) {
        this.lx = lx; this.ly = ly; this.rx = rx; this.ry = ry;
        out = leftTrigger;
        in = rightTrigger;
    }

    /** A finger has taken over: the next time the hand starts in the middle. */
    public void rest() { placed = false; }

    private static float bent(float v) { float a = Math.abs(v); return a < 0.15f ? 0 : Math.signum(v) * (a - 0.15f) / 0.85f * (a - 0.15f) / 0.85f; }

    public void step(float dt) {
        boolean menu = mouse.where() == Mouse.MENU;
        float[] way = {menu ? 0 : -lx, menu ? 0 : lx, menu ? 0 : -ly, menu ? 0 : ly};
        for (int i = 0; i < 4; i++) {
            boolean on = way[i] > (walking[i] ? 0.3f : 0.4f);
            if (on != walking[i]) mouse.key(WAYS[i], (char) 0, on);
            walking[i] = on;
        }
        float px = bent(rx) + (menu ? bent(lx) : 0), py = bent(ry) + (menu ? bent(ly) : 0);
        if (px != 0 || py != 0) {
            place();
            float speed = mouse.high() * 1.1f * dt;
            x += px * speed;
            y += py * speed;
            if (mouse.where() == Mouse.AIM) placed = false; // nothing to run into; back to the middle afterwards
            else { x = Math.max(0, Math.min(mouse.wide() - 1, x)); y = Math.max(0, Math.min(mouse.high() - 1, y)); }
            mouse.move(x, y);
        }
        float zoom = bent(in) - bent(out);
        if (zoom != 0) mouse.wheel(-zoom * dt * 9);
    }

    private void place() {
        if (placed) return;
        placed = true;
        x = mouse.wide() / 2f;
        y = mouse.high() / 2f;
        mouse.land(x, y);
    }

    public void button(Button b, boolean down) {
        int where = mouse.where();
        switch (b) {
            case A:
                place();
                if (down) mouse.press(where == Mouse.LAND ? Mouse.RIGHT : Mouse.LEFT, 1);
                else { mouse.release(Mouse.RIGHT); mouse.release(Mouse.LEFT); }
                break;
            case X:
                place();
                if (down) mouse.press(Mouse.LEFT, 1); else mouse.release(Mouse.LEFT);
                break;
            case B: case START: key(KeyEvent.VK_ESCAPE, down); break;
            case SELECT: key(KeyEvent.VK_SPACE, down); break;
            case Y: key(KeyEvent.VK_C, down); break;
            case L1: key(KeyEvent.VK_Z, down); break;
            case R1: key(KeyEvent.VK_U, down); break;
            case UP: key(where == Mouse.MENU ? KeyEvent.VK_UP : KeyEvent.VK_A, down); break;
            case DOWN: key(where == Mouse.MENU ? KeyEvent.VK_DOWN : KeyEvent.VK_Q, down); break;
            case LEFT: key(KeyEvent.VK_L, down); break;
            case RIGHT: key(KeyEvent.VK_ENTER, down); break;
            case L3: key(KeyEvent.VK_R, down); break;
            case R3: if (down) { placed = false; place(); } break;
            default: break;
        }
    }

    private void key(int code, boolean down) { mouse.key(code, (char) 0, down); }

    /** The controller is gone, or the app is. */
    public void release() {
        sticks(0, 0, 0, 0, 0, 0);
        for (int i = 0; i < 4; i++) if (walking[i]) { walking[i] = false; mouse.key(WAYS[i], (char) 0, false); }
        mouse.release(Mouse.RIGHT);
        mouse.release(Mouse.LEFT);
    }
}
