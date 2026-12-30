package org.openisle.script;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** Challenges the player has met, as shown in the Challenge Room. The scripts say what goes in. */
public final class Journal {
    public static final class Entry {
        public final int id;
        public String title = "", reminder = "";
        public float success, alignment;           // 0 to 1; -1 to 1
        public BufferedImage picture;

        public Entry(int id) { this.id = id; }
        public boolean complete() { return success >= 1; }
    }

    public final List<Entry> entries = new ArrayList<>();

    public boolean complete(int id) {
        for (Entry e : entries) if (e.id == id) return e.complete();
        return false;
    }

    public boolean has(int id) { for (Entry e : entries) if (e.id == id) return true; return false; }

    public Entry entry(int id) {
        for (Entry e : entries) if (e.id == id) return e;
        Entry e = new Entry(id);
        entries.add(e);
        return e;
    }
}
