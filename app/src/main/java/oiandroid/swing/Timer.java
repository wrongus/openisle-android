package oiandroid.swing;

import oiandroid.awt.event.ActionListener;

public class Timer {
    public Timer(int delay, ActionListener l) { }
    public void start() { throw new IllegalStateException("There is only the game's own thread"); }
}
