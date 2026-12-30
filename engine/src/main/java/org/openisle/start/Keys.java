package org.openisle.start;

import java.awt.event.KeyEvent;
import java.util.function.Function;

/** What each key and mouse button does, in the order the game lists them. */
public enum Keys {
    HELP("HELP", KeyEvent.VK_F1), MOVE("SELECT", 0x4001), ACTION("APPLY", 0x4003), OUT("ZOOMOUT", 0x4005), IN("ZOOMIN", 0x4004), TALK("TALK", KeyEvent.VK_T),
    ZOOM("ZOOMON", KeyEvent.VK_CONTROL), LEFT("MOVELEFT", KeyEvent.VK_LEFT), RIGHT("MOVERIGHT", KeyEvent.VK_RIGHT), FORWARD("MOVEFORWARD", KeyEvent.VK_UP),
    BACKWARD("MOVEBACKWARD", KeyEvent.VK_DOWN), UP("TILTUP", KeyEvent.VK_A), DOWN("TILTDOWN", KeyEvent.VK_Q), TURN_LEFT("ROTATELEFT", KeyEvent.VK_Z),
    TURN_RIGHT("ROTATERIGHT", KeyEvent.VK_U), TILT("TILTROTATEON", KeyEvent.VK_SHIFT), ROUND("TILTROTATEAROUNDMOUSE", 0x4002), TEMPLE("ZOOMTO_CITADEL", KeyEvent.VK_SPACE),
    CREATURE("ZOOMTO_CREATURE", KeyEvent.VK_C), REALM("ZOOMTO_REALM", KeyEvent.VK_F3), INSIDE("ZOOMTO_INSIDECITADEL", KeyEvent.VK_F4), CAVE("ZOOMTO_CREATUREROOM", KeyEvent.VK_F5),
    CHALLENGES("ZOOMTO_CHALLENGEROOM", KeyEvent.VK_F6), SAVES("ZOOMTO_SAVEGAMEROOM", KeyEvent.VK_F7), OPTIONS("ZOOMTO_OPTIONSROOM", KeyEvent.VK_F8),
    LIBRARY("ZOOMTO_MULTIPLAYERROOM", KeyEvent.VK_F9), LEASH("LEASH", KeyEvent.VK_L), NAMES("SHOWVILLAGERNAME", KeyEvent.VK_N), DETAILS("SHOWVILLAGERDETAILS", KeyEvent.VK_S),
    SAVE("TOOLTIP_155", 0x1000 | KeyEvent.VK_S), LOAD("TOOLTIP_154", 0x1000 | KeyEvent.VK_L), LEASH_BACK("PREVIOUS_LEASH", KeyEvent.VK_V), LEASH_ON("NEXT_LEASH", KeyEvent.VK_B),
    TYKE("ZOOMTO_TYKE", 0x2000 | KeyEvent.VK_C), PICTURE("CREATURE_SCREENSHOT", KeyEvent.VK_I);

    /** Added to a key that is held with another; or, for the mouse, to 1 left, 2 middle, 3 right, 4 wheel away, 5 wheel back. */
    public static final int CTRL = 0x1000, SHIFT = 0x2000, MOUSE = 0x4000;

    private final String word;
    private final int usual;
    private int now;

    Keys(String word, int usual) { this.word = word; this.usual = now = usual; }

    public String title(Function<String, String> words) { return words.apply(word.startsWith("TOOLTIP") ? word : "ACTIONS_" + word).trim(); }
    public int now() { return now; }
    public boolean is(int code) { return now == code; }

    /** The mouse button that does this: 1 left, 2 middle, 3 right; or 0 if none does. */
    public int button() { return (now & MOUSE) != 0 && (now & 15) < 4 ? now & 15 : 0; }

    /** Whatever did this before goes to the one that had the new key. */
    public void set(int code) {
        for (Keys k : values()) if (k != this && k.now == code) k.now = now;
        now = code;
    }

    public static Keys of(int code) { for (Keys k : values()) if (k.now == code) return k; return null; }
    public static void usual() { for (Keys k : values()) k.now = k.usual; }
    public static void read(Choices.Store s) { for (Keys k : values()) k.now = Math.round(s.get("key." + k.name(), k.usual)); }
    public static void write(Choices.Store s) { for (Keys k : values()) s.set("key." + k.name(), k.now); }

    /** What is written on a key, after any that are held with it; for a mouse button, what the game calls it. */
    public static String name(int code, Function<String, String> words) {
        if ((code & MOUSE) != 0) return words.apply("ACTIONS_" + new String[] {"", "LEFTMOUSEBUTTON", "MIDDLEMOUSEBUTTON", "RIGHTMOUSEBUTTON", "WHEEL_UP", "WHEEL_DOWN"}[Math.max(1, Math.min(5, code & 15))]);
        int k = code & 0xFFF;
        String n = k == KeyEvent.VK_CONTROL ? "Ctrl" : k == KeyEvent.VK_PAGE_UP ? "Page Up" : k == KeyEvent.VK_PAGE_DOWN ? "Page Down" : k == KeyEvent.VK_BACK_SPACE ? "Backspace" : null;
        if (n == null) for (java.lang.reflect.Field f : KeyEvent.class.getFields()) try { // not from Java, whose names follow the computer's language
            if (n == null && f.getName().startsWith("VK_") && f.getInt(null) == k) n = f.getName().charAt(3) + f.getName().substring(4).toLowerCase().replace('_', ' ');
        } catch (IllegalAccessException e) { /* not one of its keys */ }
        return ((code & CTRL) != 0 ? "Ctrl + " : "") + ((code & SHIFT) != 0 ? "Shift + " : "") + (n == null ? "?" : n);
    }
}
