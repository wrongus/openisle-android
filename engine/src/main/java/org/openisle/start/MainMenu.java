package org.openisle.start;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import org.openisle.format.GameFont;
import org.openisle.world.Tally;

/** The game's own menu: at the start for a returning player, and on Escape after that. Its words are read from the game, and everything is where Ultimate has it. */
public final class MainMenu extends Panel {
    /** What the menu needs to know, and what it can bring about. */
    public interface Host {
        void resume();
        void fresh();
        void quit();
        /** The settings, by name. */
        float get(String name, float usual);
        void set(String name, float value);
        List<String> players();
        int player();
        void play(int n);
        /** Makes a new player. Returns null, or the name of the words that say why not. */
        String create(String name, int symbol);
        void delete(int n);
        int symbol();
        void symbol(int n);
        String creature();
        void creature(String name);
        /** Opens the page for tattoos; false if there is no creature to draw on. */
        boolean tattoos();
        Tally tally();
        /** The creature's own numbers: damage, hunger, tiredness, age, alignment, people, animals, battles, battles won, poos, mushrooms; or null. */
        float[] beast();
        /** The creature as it stands, turned so far round; or null. */
        BufferedImage portrait(int w, int h, float turn);
    }

    private static final int MAIN = 0, OPTIONS = 1, PLAYERS = 2, ADVANCED = 3, CONTROLS = 4, STATS = 5; // to 9: player, creature, town, miracle, tech
    private static final float[][] THREE = {{104.6f, 212.7f}, {226.2f, 333.7f}}, FIVE = {{104.6f, 212.7f}, {226.2f, 333.7f}, {347.2f, 454.6f}, {468.1f, 575.5f}, {589.1f, 696.5f}},
            SIX = {{104.6f, 192.8f}, {205.6f, 293.8f}, {306.6f, 394.1f}, {407.7f, 495.2f}, {508.7f, 596.2f}, {609.7f, 696.5f}};
    private static final Color DARK = new Color(18, 18, 18, 225), CHOSEN = new Color(118, 120, 120, 235);

    private final Function<String, String> words;
    private final Host host;
    private final BufferedImage signs, own, mice;
    private int page;
    // a question over the menu: 1 a new game, 2 quitting, 3 deleting a player, 4 a new player's name, 5 a new key, 6 only something to read
    private int asking;
    private String typed = "", said = "";
    private int sign, going;                       // the new player's symbol; the player to be deleted
    private Keys redefined;
    private boolean naming;                        // the creature's name is being typed
    private final float[] scroll = new float[10];
    private boolean numeric;
    private final int[] picked = {110, -1, -1, 65, 11};  // which statistic is lit on each page
    private final int[][] shown = {{Tally.SHARE, Tally.PEOPLE, 110}, {-1}, {43, 49, 32}, {63, 64, 65}, {11, 10, 9}};
    private final int[] chart = {2, 0, 2, 2, 0};   // and in which of its pictures

    /** signs: the sixteen symbols; own: the one the game's files hold; mice: the little mice. Any may be null. */
    public MainMenu(GameFont font, Function<String, String> words, BufferedImage signs, BufferedImage own, BufferedImage mice, Host host) {
        super(font);
        this.words = words;
        this.host = host;
        this.signs = signs;
        this.own = own;
        this.mice = mice;
        tall = 412;
        screen = 768;
    }

    private String say(String key) { return words.apply(key).trim(); }

    public void draw(Graphics2D to, int w, int h) {
        begin(to, w, h);
        if (asking > 0) { ask(); end(); return; }
        float[][] at = page == MAIN ? THREE : page < STATS ? FIVE : SIX;
        String[] names = page == MAIN ? new String[] {say("DIALOG_ADDITION_88"), say("PAUSE_STATS_151")}
                : page < STATS ? new String[] {say("DIALOG_ADDITION_88"), say("PAUSE_STATS_146"), say("PAUSE_STATS_147"), say("PAUSE_STATS_148"), say("PAUSE_STATS_149")}
                : new String[] {say("DIALOG_ADDITION_88"), say("DIALOG_ADDITION_111"), say("DIALOG_ADDITION_46"), say("DIALOG_ADDITION_138"), say("DIALOG_ADDITION_87"), say("DIALOG_ADDITION_124")};
        lettering = page < STATS ? 17.6f : 16;
        high = 25;
        sheet(98, 13, 702, 430, names, at, page == MAIN ? 0 : page < STATS ? page : page - STATS + 1, null, n -> go(page == MAIN ? n == 0 ? MAIN : STATS : n == 0 ? MAIN : page < STATS ? n : STATS + n - 1));
        if (page == MAIN) main();
        else if (page == OPTIONS) options();
        else if (page == PLAYERS) players();
        else if (page == ADVANCED) advanced();
        else if (page == CONTROLS) controls();
        else stats(page - STATS);
        end();
    }

    private void go(int p) { page = p; naming = false; }

    /** Back to the first page, for the next time it is opened. */
    public void home() { go(MAIN); asking = 0; }

    // ---- the pages

    private void main() {
        String[] s = split(say("DIALOG_CI_WELCOME").replace("%s", host.players().get(host.player())), 540, 28);
        for (int i = 0; i < s.length; i++) words(s[i], 120, 20 + i * 27, 680, 50 + i * 27, 28, PALE, 0);
        String[] names = {"DIALOG_CONTINUEGAME", "DIALOG_ADDITION_169", "DIALOG_JOINGONLINE", "DIALOG_OPTIONS", "CI_QUIT"};
        Runnable[] acts = {host::resume, null, null, () -> go(OPTIONS), () -> asking = 2};
        for (int i = 0; i < 5; i++) button(say(names[i]), 230, 86 + i * 62, 570, 138 + i * 62, 28, acts[i]);
    }

    private void head(String key) { words(say(key), 120, 32.6f - 15, 680, 32.6f + 15, 28, PALE, 0); }
    private void back(Runnable r) { arrow(say("DIALOG_BACK"), 118.8f, 386.2f, 138, 412.5f, false, 17.6f, 120, r); }

    private void options() {
        head("DIALOG_SOUNDANDVIDEOCONTROL");
        volume("DIALOG_MASTERVOLUME", 83.1f, "effects", 0.8f);
        volume("DIALOG_MUSICVOLUME", 129.4f, "music", 0.6f);
        words(say("DIALOG_VIDEOCONTROL"), 120, 206.2f - 15, 680, 206.2f + 15, 28, PALE, 0);
        choice("DIALOG_DETAIL_0", new int[] {0, 1, 2, 3, 4}, 246.8f, "detail", 4);
        option(say("DIALOG_AUTOSAVE"), 313, 324.3f, 321.6f, host.get("autosave", 1) > 0, flip("autosave", 1));
        option(say("DIALOG_ADDITION_116"), 467.4f, 324.3f, 477.4f, host.get("push", 0) > 0, flip("push", 0));
        back(() -> go(MAIN));
        arrow(say("QUIT_CI_FULL"), 662.3f, 386.2f, 681.5f, 412.5f, true, 17.6f, 260, () -> asking = 2);
    }

    private Runnable flip(String name, float usual) { return () -> host.set(name, host.get(name, usual) > 0 ? 0 : 1); }

    private void volume(String key, float y, String name, float usual) {
        float x0 = 286, x1 = 516.5f, y1 = y + 22;
        boolean lit = inside(x0, y, x1, y1);
        fill(x0, y, x1, y1, DARK);
        frame(x0, y, x1, y1, lit ? EDGE : LINE);
        words(say(key), x0, y, x1, y1, 17.6f, lit ? ORANGE : PALE, 0);
        float at = x0 + 3 + (x1 - x0 - 21) * Math.max(0, Math.min(1, host.get(name, usual)));
        fill(at, y + 3.5f, at + 15, y + 18.5f, new Color(14, 14, 14));
        g.setColor(LINE);
        g.setStroke(new java.awt.BasicStroke(px(1.6f)));
        g.drawRect(x(at), y(y + 3.5f), px(15), px(15));
        drag(x0 + 10, y, x1 - 10, y1, (a, b) -> host.set(name, Math.max(0, Math.min(1, a))));
    }

    /** One of several, with an arrow either side. */
    private void choice(String key, int[] which, float y, String name, int usual) {
        int n = 0, now = Math.round(host.get(name, usual));
        for (int i = 0; i < which.length; i++) if (which[i] == now) n = i;
        choice(say(key + which[n]), y, turn(name, which, n, which.length - 1), turn(name, which, n, 1));
    }
    private void choice(String s, float y, Runnable less, Runnable more) {
        arrow("", 296, y - 1.4f, 312.3f, y + 20, false, 10, 1, less);
        fill(324.4f, y, 478.1f, y + 21.5f, DARK);
        frame(324.4f, y, 478.1f, y + 21.5f, LINE);
        words(s, 324.4f, y, 478.1f, y + 21.5f, 17.6f, PALE, 0);
        arrow("", 488.7f, y - 1.4f, 505.1f, y + 20, true, 10, 1, more);
    }
    private Runnable turn(String name, int[] which, int n, int by) { return () -> host.set(name, which[(n + by) % which.length]); }

    private void players() {
        head("DIALOG_SELECT_A_PLAYER");
        List<String> l = host.players();
        float x0 = 246.9f, x1 = 555.6f, y0 = 68.2f, y1 = 190.6f, row = 20;
        fill(x0, y0, x1, y1, DARK);
        int most = 6, from = Math.max(0, Math.min(l.size() - most, Math.round(scroll[PLAYERS])));
        for (int i = from; i < Math.min(l.size(), from + most); i++) {
            float y = y0 + (i - from) * row;
            int n = i;
            boolean lit = inside(x0, y, x1, y + row);
            if (i == host.player()) { fill(x0, y, x1, y + row, CHOSEN); g.setColor(LINE); g.setStroke(new java.awt.BasicStroke(px(1))); g.drawRect(x(x0), y(y), x(x1) - x(x0), y(y + row) - y(y)); }
            words(l.get(i), x0 + 8, y, x1 - 8, y + row - 3, 17.6f, lit ? ORANGE : PALE, 0);
            if (i != host.player()) spot(x0, y, x1, y + row, () -> host.play(n));
        }
        frame(x0, y0, x1, y1, LINE);
        words(say("DIALOG_PLAYER"), 234.8f, 226.8f - 15, 371.4f, 226.8f + 15, 28, PALE, 1);
        words(say("DIALOG_SYMBOL"), 431.8f, 226.8f - 15, 590.5f, 226.8f + 15, 28, PALE, -1);
        symbol(host.symbol(), 402, 228.3f, 21, () -> host.symbol((host.symbol() + 1) % 16));
        words(say("DIALOG_CREATURENAME"), 106.7f, 275.2f - 10, 239, 275.2f + 10, 17.6f, PALE, 1);
        field(246.9f, 262.4f, 555.6f, 290.9f, host.creature(), naming, 17.6f);
        spot(246.9f, 262.4f, 555.6f, 290.9f, () -> naming = true);
        option(say("DIALOG_CREATENEWPLAYER"), 198.5f, 324.3f, 207, false, () -> { asking = 4; typed = ""; sign = 0; naming = false; });
        option(say("DIALOG_DELETEPLAYER"), 328, 324.3f, 337.2f, false, l.size() < 2 ? null : () -> { asking = 3; going = host.player(); });
        option(say("DIALOG_EDITTATOO"), 456.7f, 324.3f, 466, false, () -> { naming = false; host.tattoos(); });
        option(say("DIALOG_STARTGAME"), 586.2f, 324.3f, 596.2f, false, () -> asking = 1);
        back(() -> go(MAIN));
    }

    private void field(float x0, float y0, float x1, float y1, String s, boolean live, float size) {
        fill(x0, y0, x1, y1, DARK);
        frame(x0, y0, x1, y1, live ? Color.WHITE : LINE);
        words(s + (live && System.nanoTime() / 400_000_000L % 2 == 0 ? "|" : ""), x0 + 3, y0, x1 - 3, y1 - 3, size, PALE, -1);
    }

    private void symbol(int n, float x, float y, float r, Runnable act) {
        BufferedImage im = n < 0 ? own : sign(n);
        boolean lit = inside(x - r, y - r, x + r, y + r);
        if (im != null) g.drawImage(tint(im, lit ? 0xD08A20 : 0xE0E0DC), x(x - r), y(y - r), px(r * 2), px(r * 2), null);
        spot(x - r, y - r, x + r, y + r, act);
    }

    private BufferedImage sign(int n) { return signs == null ? null : signs.getSubimage(n % 4 * 64, n / 4 * 64, 64, 64); }
    private final java.util.Map<String, BufferedImage> tints = new java.util.HashMap<>();
    private BufferedImage tint(BufferedImage im, int c) {
        return tints.computeIfAbsent(System.identityHashCode(im.getRaster().getDataBuffer()) + "/" + im.getRaster().getSampleModelTranslateX() + "/" + im.getRaster().getSampleModelTranslateY() + "/" + c, k -> {
            BufferedImage o = new BufferedImage(im.getWidth(), im.getHeight(), BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < im.getHeight(); y++) for (int x = 0; x < im.getWidth(); x++) o.setRGB(x, y, im.getRGB(x, y) & 0xFF000000 | c);
            return o;
        });
    }

    private void advanced() {
        head("DIALOG_HELPCONTROLS");
        String[][] names = {{"DIALOG_NOHELP", "DIALOG_LOWHELP", "DIALOG_MIDDLEHELP", "DIALOG_HIGHHELP", "DIALOG_ALLHELP"}, {"DIALOG_NOTEXT", "DIALOG_STORYTEXT", "DIALOG_ALLTEXT"},
            {"DIALOG_NOTOOLTIPS", "DIALOG_MINIMUMTOOLTIPS", "DIALOG_INTELLIGENTNOTOOLTIPS", "DIALOG_ALLTOOLTIPS"}};
        String[] keys = {"help", "text", "tips"};
        int[] usual = {3, 1, 0}; // nothing over the play unless it is asked for
        float[] y = {91, 141.5f, 191.3f};
        for (int i = 0; i < 3; i++) {
            int[] all = new int[names[i].length];
            for (int k = 0; k < all.length; k++) all[k] = k;
            int n = Math.max(0, Math.min(all.length - 1, Math.round(host.get(keys[i], usual[i]))));
            choice(say(names[i][n]), y[i], turn(keys[i], all, n, all.length - 1), turn(keys[i], all, n, 1));
        }
        option(say("DIALOG_LEFTHANDED"), 234.8f, 324.3f, 244, host.get("lefthand", 0) > 0, flip("lefthand", 0));
        option(say("DIALOG_CREATUREHELP"), 389.9f, 324.3f, 399.1f, host.get("creaturehelp", 0) > 0, flip("creaturehelp", 0));
        option(say("DIALOG_ADDITION_126"), 545, 324.3f, 554.9f, host.get("textbottom", 0) > 0, flip("textbottom", 0));
        back(() -> go(MAIN));
    }

    private void controls() {
        head("DIALOG_CONTROLTITLE");
        Keys[] all = Keys.values();
        float x0 = 169.3f, x1 = 613.2f, y0 = 68.2f, y1 = 314.3f, row = 26.45f, most = all.length * row + 3 - (y1 - y0);
        scroll[CONTROLS] = Math.max(0, Math.min(most, scroll[CONTROLS]));
        fill(x0, y0, x1, y1, DARK);
        float off = scroll[CONTROLS];
        within(x0, y0, x1, y1, off > 0 ? 12 : 0, off < most ? 12 : 0, () -> {
            for (int i = 0; i < all.length; i++) {
                float y = y0 - 3 + i * row - off;
                if (y > y1 || y < y0 - row) continue;
                Keys k = all[i];
                boolean lit = inside(x0, Math.max(y0, y), x1, Math.min(y1, y + row));
                String a = k.title(words) + " : ", b = "";
                int c = k.now(), pic = -1;
                boolean mouse = (c & Keys.MOUSE) != 0;
                if (k == Keys.ZOOM) { a += Keys.name(c, words); pic = 10; }
                else if (mouse) { pic = new int[] {0, 90, 11, 9, 14, 13}[Math.min(5, c & 15)]; b = "(" + Keys.name(c, words) + ")"; }
                else a += Keys.name(c, words);
                float w = width(a, 21.7f), v = width(b, 21.7f), gap = pic < 0 ? 0 : 26, s = (x0 + x1 - w - v - gap) / 2;
                Color ink = lit ? ORANGE : PALE;
                words(a, s, y, x1, y + row, 22.4f, ink, -1);
                if (pic >= 0 && mice != null) {
                    int n = pic % 80, at = x(s + w), sz = px(26);
                    BufferedImage im = mice.getSubimage(n % 4 * 64, n / 4 * 64, 64, 64);
                    if (pic >= 80) { n = pic - 81; im = mice.getSubimage(n % 4 * 64, n / 4 * 64, 64, 64); g.drawImage(im, at + sz, y(y - 1), -sz, sz, null); } else g.drawImage(im, at, y(y - 1), sz, sz, null);
                }
                words(b, s + w + gap, y, x1, y + row, 22.4f, ink, -1);
            }
        });
        spot(x0, y0, x1, y1, () -> {
            int i = (int) (((my - top) / scale - y0 + 4 + scroll[CONTROLS]) / row);
            if (clicks > 1 && i >= 0 && i < all.length) { redefined = all[i]; asking = 5; }
        });
        frame(x0, y0, x1, y1, LINE);
        bar(616.8f, y0, 633.2f, y1, most, CONTROLS);
        button(say("DIALOG_LOADDEFAULTS"), 293.1f, 386.2f, 508.7f, 414.6f, 17.6f, () -> { Keys.usual(); host.set("keys", 1); });
        back(() -> go(MAIN));
    }


    /** The bar beside a list; most = how far the list can go. */
    private void bar(float x0, float y0, float x1, float y1, float most, int which) {
        fill(x0, y0, x1, y1, DARK);
        frame(x0, y0, x1, y1, LINE);
        if (most <= 0) return;
        float room = y1 - y0 - 4, size = Math.max(14, room * (y1 - y0) / (y1 - y0 + most)), at = y0 + 2 + (room - size) * scroll[which] / most;
        fill(x0 + 2.5f, at, x1 - 2.5f, at + size, new Color(128, 128, 126));
        g.setColor(LINE);
        g.setStroke(new java.awt.BasicStroke(px(1.6f)));
        g.drawRect(x(x0 + 2.5f), y(at), x(x1 - 2.5f) - x(x0 + 2.5f), y(at + size) - y(at));
        drag(x0, y0, x1, y1, (a, b) -> scroll[which] = Math.max(0, Math.min(most, (b * (y1 - y0) - size / 2) / (room - size) * most)));
    }

    // ---- statistics

    private static final int[][] ROWS = {{110, 111, 112, 113, 114, 115, 116, 117, 118, 119, 120}, {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10}, count(30, 62), miracles(), tech()};
    private static final String[] BEAST = {"48", "68", "137", "158", "159", "160", "161", "163", "164", "165", "166"};
    private static int[] count(int from, int to) { int[] n = new int[to - from + 1]; for (int i = 0; i < n.length; i++) n[i] = from + i; return n; }
    private static int[] miracles() { int[] n = new int[41]; for (int i = 0; i < 38; i++) n[i] = 63 + i; n[38] = 106; n[39] = 107; n[40] = 108; return n; }
    private static int[] tech() { int[] n = new int[20]; for (int i = 0; i < 3; i++) n[i] = 9 + i; for (int i = 3; i < 20; i++) n[i] = 10 + i; return n; }

    private String value(int kind, int id, float[] beast) {
        Tally t = host.tally();
        if (kind == 1) return beast == null ? "" : id < 3 ? String.format(Locale.ROOT, "%.2f%%", beast[id] * 100) : id == 4 ? String.format(Locale.ROOT, "%.2f", beast[id]) : "" + Math.round(beast[id]);
        if (t == null) return "0";
        double v = t.get(id);
        switch (id) {
            case 111: return Math.round(v) + "/" + 0;
            case 112: case 119: case 43: return String.format(Locale.ROOT, "%.2f", v);
            case 118: return String.format(Locale.ROOT, "%.2f%%", v);
            case 10: case 11: case 107: return String.format(Locale.ROOT, "%.1f", v);
            case 33: case 34: return Math.round(v) + "/" + Math.round(t.get(32));
            case 37: case 38: return Math.round(v) + "/" + Math.round(t.get(36));
            case 40: case 41: return Math.round(v) + "/" + Math.round(t.get(39));
            case 14: return "" + (int) (v / 60);   // minutes
            default: return "" + Math.round(v);
        }
    }

    private void stats(int kind) {
        fill(122.4f, 20.5f, 680.1f, 41.9f, new Color(90, 85, 78, 60));
        words(say("DIALOG_ADDITION_61"), 120, 30.5f - 10, 680, 30.5f + 10, 17.6f, PALE, 0);
        float[] beast = kind == 1 ? host.beast() : null;
        if (kind == 0) {
            chart(0, 0, 122.4f, 51.8f, 485.9f, 128.7f, say("PAUSE_STATS_05"));
            chart(0, 1, 122.4f, 152.8f, 485.9f, 229.7f, say("PAUSE_STATS_06"));
            chart(0, 2, 510.8f, 51.8f, 680.1f, 229.7f, null);
        } else if (kind == 1) {
            float x0 = 122.4f, y0 = 51.8f, x1 = 502.3f, y1 = 230.4f;
            fill(x0, y0, x1, y1, new Color(226, 224, 216, 196));
            BufferedImage im = host.portrait(px(x1 - x0), px(y1 - y0), (System.nanoTime() / 1_000_000L % 1_000_000L) / 1000f * 0.9f);
            if (im != null) g.drawImage(im, x(x0), y(y0), x(x1) - x(x0), y(y1) - y(y0), null);
            fill(510.8f, 51.8f, 680.1f, 229.7f, DARK);
            frame(510.8f, 51.8f, 680.1f, 229.7f, LINE);
        } else for (int i = 0; i < 3; i++) chart(kind, i, new float[] {122.4f, 316.6f, 510.8f}[i], 51.8f, new float[] {292.4f, 485.9f, 680.1f}[i], 229.7f, null);
        words(say("PAUSE_STATS_03"), 554.9f, 248.2f - 9, 648.8f, 248.2f + 9, 16, QUIET, 0);

        int[] rows = ROWS[kind];
        int which = STATS + kind;
        float x0 = 122.4f, x1 = 659.5f, y0 = 258.1f, y1 = 372.7f, row = 20.2f, most = Math.max(0, rows.length * row + 3 - (y1 - y0));
        scroll[which] = Math.max(0, Math.min(most, scroll[which]));
        float off = scroll[which];
        fill(x0, y0, x1, y1, DARK);
        within(x0, y0, x1, y1, off > 0 ? 9 : 0, off < most ? 12 : 0, () -> {
            for (int i = 0; i < rows.length; i++) {
                float y = y0 - 1 + i * row - off;
                if (y > y1 || y < y0 - row) continue;
                int id = rows[i];
                boolean lit = inside(x0, Math.max(y0, y), x1, Math.min(y1, y + row)), on = kind != 1 && id == picked[kind];
                if (on) { fill(x0, y, x1, y + row, CHOSEN); g.setColor(LINE); g.setStroke(new java.awt.BasicStroke(px(1))); g.drawRect(x(x0), y(y), x(x1) - x(x0), y(y + row) - y(y)); }
                words(say(kind == 1 ? "DIALOG_ADDITION_" + BEAST[id] : String.format("PAUSE_STATS_%02d", id)), x0 + 3, y, 419.7f, y + row - 2, 16, lit ? ORANGE : on ? Color.WHITE : new Color(0xD8D8D4), -1);
                if (numeric || id == 112 || id == 119 || kind == 1 && id == 5) words(value(kind, id, beast), 533.6f, y, 654.5f, y + row - 2, 16, new Color(0xD0D0CC), id < 0 ? 1 : 0);
                else meter(y + 3, kind == 1 ? beast == null ? 0 : id < 3 || id == 4 ? beast[id] : beast[id] > 0 ? 1 : 0 : part(id), kind == 1 && id < 3 ? 20 : 4);
            }
        });
        if (kind != 1) spot(x0, y0, x1, y1, () -> {
            int i = (int) (((my - top) / scale - y0 + 2 + scroll[which]) / row);
            if (i >= 0 && i < rows.length) { picked[kind] = rows[i]; shown[kind][chart[kind]] = rows[i]; }
        });
        frame(x0, y0, x1, y1, LINE);
        bar(663, y0, 680.1f, y1, most, which);
        arrow(say("DIALOG_BACK"), 111, 386.2f, 130.2f, 412.5f, false, 17.6f, 120, () -> go(MAIN));
        boolean a = inside(315.9f, 384.1f, 377.1f, 401.1f), b = inside(422.6f, 384.1f, 485.2f, 401.1f);
        tick(315.9f, 386.2f, !numeric, a, true);
        words(say("PAUSE_STATS_07"), 334.4f, 392.6f - 10, 405.5f, 392.6f + 10, 17.6f, a ? ORANGE : PALE, -1);
        spot(315.9f, 384.1f, 377.1f, 401.1f, () -> numeric = false);
        tick(471.7f, 386.2f, numeric, b, true);
        words(say("PAUSE_STATS_08"), 391.3f, 392.6f - 10, 468.8f, 392.6f + 10, 17.6f, b ? ORANGE : PALE, 1);
        spot(422.6f, 384.1f, 485.2f, 401.1f, () -> numeric = true);
    }

    /** How much of the most it has ever been. */
    private float part(int id) {
        if (host.tally() == null) return 0;
        float most = 0;
        for (float v : host.tally().past(id)) most = Math.max(most, v);
        return most <= 0 ? 0 : (float) Math.max(0, Math.min(1, host.tally().get(id) / most));
    }

    private void meter(float y, float part, int marks) {
        float x0 = 429, x1 = 655.2f, y1 = y + 14;
        fill(x0, y, x1, y1, new Color(4, 6, 6));
        float end = x0 + (x1 - x0) * part;
        for (int i = 0; i < 7 && part > 0; i++) { int c = 255 - Math.abs(i - 3) * 26; fill(x0, y + i * 2, end, y + i * 2 + 2, new Color(c, c, c)); }
        for (int i = 1; i < marks; i++) { float x = x0 + (x1 - x0) * i / marks; fill(x, y, x + 0.8f, y1, x < end ? new Color(190, 190, 190) : new Color(48, 50, 50)); }
        g.setColor(LINE);
        g.setStroke(new java.awt.BasicStroke(px(1.4f)));
        g.drawRect(x(x0), y(y), x(x1) - x(x0), y(y1) - y(y));
    }

    /** One of a page's pictures of how something has gone since the start. */
    private void chart(int kind, int n, float x0, float y0, float x1, float y1, String name) {
        int id = shown[kind][n];
        float[] v = host.tally() == null ? new float[] {0} : host.tally().past(id);
        boolean share = id == Tally.SHARE, line = kind == 0 && n == 1, lit = inside(x0, y0, x1, y1);
        float most = share ? 1 : 0;
        for (float f : v) most = Math.max(most, f);
        float top0 = most;
        fill(x0, y0, x1, y1, DARK);
        within(x0, y0, x1, y1, 0, 0, () -> {
            int w = x(x1) - x(x0), h = y(y1) - y(y0);
            int[] xs = new int[v.length * 2 + 2], ys = new int[v.length * 2 + 2];
            for (int i = 0; i < v.length; i++) for (int k = 0; k < 2; k++) { xs[i * 2 + k] = v.length == 1 ? k * w : i * w / (v.length - 1); ys[i * 2 + k] = top0 <= 0 ? h : Math.round(h * (1 - Math.max(0, v[i]) / top0)); }
            xs[v.length * 2] = w; ys[v.length * 2] = h; xs[v.length * 2 + 1] = 0; ys[v.length * 2 + 1] = h;
            if (!line && top0 > 0) { g.setPaint(new java.awt.GradientPaint(0, 0, Color.WHITE, 0, h, new Color(share ? 0x202020 : 0x606060))); g.fillPolygon(xs, ys, xs.length); }
            int marks = share ? 1 : top0 <= 4 ? 4 : 12;
            g.setColor(new Color(255, 255, 255, 70));
            g.setStroke(new java.awt.BasicStroke(1));
            for (int i = 1; i < marks; i++) g.drawLine(0, h * i / marks, w, h * i / marks);
            if (line) { g.setColor(Color.WHITE); g.setStroke(new java.awt.BasicStroke(px(1.4f))); g.drawPolyline(xs, ys, v.length * 2); }
        });
        frame(x0, y0, x1, y1, LINE);
        words(name != null ? name : say(String.format("PAUSE_STATS_%02d", id)), x0 - 14, y1 + 0.5f, x1 + 14, y1 + 14.5f, 16, lit ? ORANGE : PALE, 0);
        if (lit) {                                 // how high up the hand is
            float f = 1 - ((my - top) / scale - y0) / (y1 - y0);
            words(share || top0 <= 0 ? Math.round(f * 100) + "%" : top0 < 10 ? String.format(Locale.ROOT, "%.1f", f * top0) : "" + Math.round(f * top0), x0 - 40, y0 + (1 - f) * (y1 - y0) - 8, x0 - 1, y0 + (1 - f) * (y1 - y0) + 8, 14, PALE, 1);
        }
        if (name == null) spot(x0, y0, x1, y1, () -> { chart[kind] = n; picked[kind] = shown[kind][n]; });
    }

    // ---- questions

    private void ask() {
        if (asking == 4) {
            sheet(168.4f, 51.8f, 633.5f, 361.2f, new String[0], null, 0, null, null);
            words(say("DIALOG_PLEASETYPENAME"), 180, 109 - 15, 620, 109 + 15, 28, PALE, 0);
            field(246.2f, 153, 554.8f, 189.6f, typed, true, 24);
            words(say("DIALOG_PLAYER"), 200, 230.9f - 15, 363.5f, 230.9f + 15, 28, PALE, 1);
            words(say("DIALOG_SYMBOL"), 438.5f, 230.9f - 15, 620, 230.9f + 15, 28, PALE, -1);
            symbol(sign, 401.9f, 231.8f, 21, () -> sign = (sign + 1) % 16);
            arrow(say("REQUESTER_BOXES_04"), 210.6f, 283.4f, 231.2f, 313.4f, false, 28, 150, this::made);
            arrow(say("REQUESTER_BOXES_03"), 568.8f, 283.4f, 589.5f, 313.4f, true, 28, 150, () -> asking = 0);
            return;
        }
        String s = asking == 1 ? say("DIALOG_ADDITION_20") : asking == 2 ? say("DIALOG_CI_QUIT_QUESTION") : asking == 3 ? say("DIALOG_AERYOUSUREDELETE").replace("%s", host.players().get(Math.min(going, host.players().size() - 1)))
                : asking == 5 ? say("DIALOG_KEYREMINDER") + " " + redefined.title(words) : said;
        String[] l = split(s.replace("\\n", " "), 340, 24);
        float high = 105 + l.length * 25;
        sheet(206, 100, 594, 100 + high, new String[0], null, 0, null, null);
        for (int i = 0; i < l.length; i++) words(l[i], 220, 112 + i * 27, 580, 139 + i * 27, 24, PALE, 0);
        float y = 100 + high - 50;
        if (asking == 5) button(say("REQUESTER_BOXES_03"), 325, y, 475, y + 35, 22, () -> asking = 0);
        else if (asking == 6) button(say("REQUESTER_BOXES_04"), 325, y, 475, y + 35, 22, () -> asking = 4);
        else {
            int a = asking;
            button(say("PAUSE_STATS_145"), 230, y, 380, y + 35, 22, () -> { asking = 0; if (a == 1) host.fresh(); else if (a == 2) host.quit(); else host.delete(going); });
            button(say("PAUSE_STATS_144"), 420, y, 570, y + 35, 22, () -> asking = 0);
        }
    }

    private void made() {
        String wrong = host.create(typed, sign);
        if (wrong == null) { asking = 0; return; }
        said = say(wrong);
        asking = 6;
    }

    /** Whether the next key or button pressed is to be given to an action. */
    public boolean listening() { return asking == 5; }
    /** The same for a mouse button, unless it is over the way out. */
    public boolean listening(int x, int y) { move(x, y); return asking == 5 && !inside(325, 100, 475, 330); }
    public void heard(int code) {
        redefined.set(code);
        asking = 0;
        host.set("keys", 1);
    }

    @Override public void press(int x, int y) {
        naming = false;
        super.press(x, y);
    }

    @Override public void wheel(float by) { if (asking == 0) scroll[page] += page == PLAYERS ? by : by * 26; }

    @Override public boolean key(int code, char c) {
        if (code == KeyEvent.VK_ESCAPE) {
            if (asking > 0) asking = asking == 6 ? 4 : 0;
            else if (naming) naming = false;
            else if (page != MAIN) go(MAIN);
            else host.resume();
            return true;
        }
        if (asking == 4) { if (code == KeyEvent.VK_ENTER) made(); else typed = type(typed, code, c, 30); return true; }
        if (asking == 6 && code == KeyEvent.VK_ENTER) asking = 4;
        if (naming) { if (code == KeyEvent.VK_ENTER) naming = false; else host.creature(type(host.creature(), code, c, 30)); }
        if (page == CONTROLS || page >= STATS) scroll[page] += code == KeyEvent.VK_DOWN ? 26 : code == KeyEvent.VK_UP ? -26 : code == KeyEvent.VK_PAGE_DOWN ? 110 : code == KeyEvent.VK_PAGE_UP ? -110 : 0;
        return true;
    }

    private static String type(String s, int code, char c, int most) {
        if (code == KeyEvent.VK_BACK_SPACE) return s.isEmpty() ? s : s.substring(0, s.length() - 1);
        return c >= ' ' && c != KeyEvent.CHAR_UNDEFINED && c != 127 && s.length() < most ? s + c : s;
    }
}
