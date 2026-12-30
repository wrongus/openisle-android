package org.openisle.start;

import java.awt.Color;
import java.awt.Graphics2D;
import org.openisle.format.GameFont;

/** Ultimate's start menu: what to play, how it looks, and a few settings. The places of everything are the original's. */
public final class Menu extends Panel {
    private static final String[] TABS = {"Play Game", "Appearance", "Settings"};
    private static final float[][] AT = {{198, 324}, {341, 467}, {483, 609}};
    private static final String[] BEGIN = {"Default (New Game)", "Start at Creature Select (New Creature)", "Start at Creature Tutorial (Keep Creature)", "Skip Land 1 (Keep Creature)"};
    private static final String[] TRIBE = {"Default", "Norse", "Celtic", "Aztec", "Indian", "Greek", "Japanese", "Egyptian", "Tibetan", "African"};

    public final Choices choices;
    private int open;
    /** A game is under way, so what it was started with can't be changed. */
    public boolean started;
    /** Told when Start Game is pressed, and when a choice changes. */
    public Runnable start = () -> { }, changed = () -> { };

    public Menu(GameFont font, Choices c) { super(font); choices = c; }

    public void open(int tab) { open = tab; }

    private Runnable then(Runnable r) { return () -> { r.run(); changed.run(); }; }
    private Runnable game(Runnable r) { return started ? null : then(r); }

    public void draw(Graphics2D to, int w, int h) {
        begin(to, w, h);
        Choices c = choices;
        sheet(188, 0, 612, 597, TABS, AT, open, null, n -> open = n);
        if (open == 0) {
            title("Story Type", 25);
            box("Vanilla", 290, 60, !c.isle, game(() -> c.isle = false));
            box("Creature Isle", 430, 60, c.isle, game(() -> { c.isle = true; c.hard = false; }));
            title("Difficulty", 115);
            box("Normal", 290, 150, !c.hard, game(() -> c.hard = false));
            if (!c.isle) box("Hard Mode", 430, 150, c.hard, game(() -> c.hard = true));
            title("Game Start", 205);
            turn(BEGIN[c.begin], 270, 240, 530, 194, game(() -> c.begin = (c.begin + 3) % 4), game(() -> c.begin = (c.begin + 1) % 4));
            title("Tribe", 300);
            turn(TRIBE[c.tribe], 310, 335, 490, 120, game(() -> c.tribe = (c.tribe + 9) % 10), game(() -> c.tribe = (c.tribe + 1) % 10));
            title("Randomiser", 395);
            box("Tribes", 290, 430, c.tribes, game(() -> c.tribes = !c.tribes));
            box("Spells", 430, 430, c.spells, game(() -> c.spells = !c.spells));
            if (!c.isle) box("Tyke", 290, 460, c.tyke, game(() -> c.tyke = !c.tyke)); // on the isle he has to be hatched
            if (started) words("Start a new game to change settings!", 200, 500, 600, 530, 22, PALE, 0);
            else button("Start Game", 260, 490, 538, 547, 36, start);
        } else if (open == 1) {
            title("Colour", 25);
            Color[] dark = {new Color(0x351A1A), new Color(0x1A351A), new Color(0x1A1A35)};
            String[] names = {"Red", "Green", "Blue"};
            for (int i = 0; i < 3; i++) {
                int k = i;
                slide(names[i], 254, 66 + i * 35, 544, 94 + i * 35, dark[i], c.colour[i], v -> { c.colour[k] = v; changed.run(); });
            }
            fill(253, 175, 545, 225, new Color(c.colour[0], c.colour[1], c.colour[2], 190));
            title("Temple", 235);
            turn("" + c.temple, 310, 272, 490, 120, then(() -> c.temple = (c.temple + 2) % 4 + 1), then(() -> c.temple = c.temple % 4 + 1));
            title("Creature", 320);
            box("Creature Isle Ring", 290, 355, c.ring, then(() -> c.ring = !c.ring));
        } else {
            title("Settings", 25);
            box("Unlimited Draw Distance", 290, 65, c.distance, then(() -> c.distance = !c.distance));
            box("Eternal Special Villagers", 290, 100, c.eternal, then(() -> c.eternal = !c.eternal));
            box("Creature Building", 290, 135, c.building, then(() -> c.building = !c.building));
        }
        button("Reset All", 332, 560, 459, 582, 15, then(() -> {
            boolean[] was = {c.isle, c.hard, c.tribes, c.spells, c.tyke};
            int begin = c.begin, tribe = c.tribe;
            c.reset();
            if (started) { c.isle = was[0]; c.hard = was[1]; c.tribes = was[2]; c.spells = was[3]; c.tyke = was[4]; c.begin = begin; c.tribe = tribe; }
        }));
        end();
    }
}
