package oiandroid.awt.event;

import oiandroid.awt.Component;

public class MouseEvent extends InputEvent {
    public static final int MOUSE_PRESSED = 501, MOUSE_RELEASED = 502, MOUSE_MOVED = 503, MOUSE_DRAGGED = 506, MOUSE_WHEEL = 507, NOBUTTON = 0, BUTTON1 = 1, BUTTON2 = 2, BUTTON3 = 3;
    private final int x, y, clicks, button;
    public MouseEvent(Component source, int id, long when, int modifiers, int x, int y, int clicks, boolean popup, int button) { super(id, when, modifiers); this.x = x; this.y = y; this.clicks = clicks; this.button = button; }
    public int getX() { return x; }
    public int getY() { return y; }
    public int getClickCount() { return clicks; }
    public int getButton() { return button; }
}
