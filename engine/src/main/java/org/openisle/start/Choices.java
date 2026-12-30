package org.openisle.start;

/** Everything the start menu can set. The first group belongs to a new game; the rest lasts from game to game. */
public final class Choices {
    public interface Store { float get(String name, float usual); void set(String name, float value); }

    public static final String[] TRIBES = {"", "NORSE", "CELTIC", "AZTEC", "INDIAN", "GREEK", "JAPANESE", "EGYPTIAN", "TIBETAN", "AFRICAN"};
    public static final int NEW = 0, SELECT = 1, TUTORIAL = 2, SECOND = 3;

    public boolean isle, hard, tribes, spells;
    /** Whether Tyke may come to the lands of the story. */
    public boolean tyke;
    /** Where the game begins, and which people are the player's: 0 = as the map says. */
    public int begin, tribe;

    /** So that the same shuffle can be made again when a game is loaded. */
    public long seed;

    public final int[] colour = {255, 70, 70};
    /** Which of the four temples, from 1. */
    public int temple = 1;
    public boolean ring, distance, eternal, building;

    public void reset() {
        isle = hard = tribes = spells = tyke = ring = distance = false;
        begin = tribe = 0;
        colour[0] = 255;
        colour[1] = colour[2] = 70;
        temple = 1;
        eternal = building = true;
    }

    public Choices() { reset(); }

    /** The choices a saved game began with, as they were written down; null for the usual ones. */
    public void begun(String[] f) {
        isle = f != null && Boolean.parseBoolean(f[1]);
        hard = f != null && Boolean.parseBoolean(f[2]);
        tribes = f != null && Boolean.parseBoolean(f[3]);
        spells = f != null && Boolean.parseBoolean(f[4]);
        begin = f == null ? 0 : Math.max(0, Math.min(3, Integer.parseInt(f[5])));
        tribe = f == null ? 0 : Math.max(0, Math.min(TRIBES.length - 1, Integer.parseInt(f[6])));
        seed = f == null ? 0 : Long.parseLong(f[7]);
        tyke = f != null && f.length > 8 && Boolean.parseBoolean(f[8]);
    }

    public void read(Store s) {
        for (int i = 0; i < 3; i++) colour[i] = Math.max(0, Math.min(255, (int) s.get("colour" + i, colour[i])));
        temple = Math.max(1, Math.min(4, (int) s.get("temple", temple)));
        ring = s.get("ring", 0) != 0;
        distance = s.get("distance", 0) != 0;
        eternal = s.get("eternal", 1) != 0;
        building = s.get("building", 1) != 0;
    }

    public void write(Store s) {
        for (int i = 0; i < 3; i++) s.set("colour" + i, colour[i]);
        s.set("temple", temple);
        s.set("ring", ring ? 1 : 0);
        s.set("distance", distance ? 1 : 0);
        s.set("eternal", eternal ? 1 : 0);
        s.set("building", building ? 1 : 0);
    }

    public int rgb() { return colour[0] << 16 | colour[1] << 8 | colour[2]; }
}
