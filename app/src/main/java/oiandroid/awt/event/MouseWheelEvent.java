package oiandroid.awt.event;

import oiandroid.awt.Component;

public class MouseWheelEvent extends MouseEvent {
    private final double turned;
    /** turned: above 0 is towards you. */
    public MouseWheelEvent(Component source, long when, int modifiers, int x, int y, double turned) { super(source, MOUSE_WHEEL, when, modifiers, x, y, 0, false, NOBUTTON); this.turned = turned; }
    public double getPreciseWheelRotation() { return turned; }
    public int getWheelRotation() { return (int) Math.signum(turned); }
}
