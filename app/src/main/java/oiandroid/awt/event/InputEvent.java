package oiandroid.awt.event;

public abstract class InputEvent {
    public static final int SHIFT_DOWN_MASK = 64, CTRL_DOWN_MASK = 128, ALT_DOWN_MASK = 512, BUTTON1_DOWN_MASK = 1024, BUTTON2_DOWN_MASK = 2048, BUTTON3_DOWN_MASK = 4096;
    private final int id, modifiers;
    private final long when;
    private boolean consumed;
    InputEvent(int id, long when, int modifiers) { this.id = id; this.when = when; this.modifiers = modifiers; }
    public int getID() { return id; }
    public long getWhen() { return when; }
    public int getModifiersEx() { return modifiers; }
    public void consume() { consumed = true; }
    public boolean isConsumed() { return consumed; }
}
