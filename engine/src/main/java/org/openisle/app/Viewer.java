package org.openisle.app;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.ButtonGroup;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import org.openisle.app.GameFolder.GameMap;
import org.openisle.creature.Creature;
import org.openisle.creature.Desire;
import org.openisle.creature.Species;
import org.openisle.format.GameText;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ObjectInfo.Spell;
import org.openisle.format.TempleFiles;
import org.openisle.hand.Hand;
import org.openisle.render.Camera;
import org.openisle.render.Renderer;
import org.openisle.render.SoftwareRenderer;
import org.openisle.script.Journal;
import org.openisle.script.Stage;
import org.openisle.temple.Temple;
import org.openisle.audio.Sounds;
import org.openisle.audio.Soundscape;
import org.openisle.guide.Spirit;
import org.openisle.start.Keys;
import org.openisle.world.Scene;
import org.openisle.world.Scene.Instance;
import org.openisle.world.Tally;
import org.openisle.world.Terrain;

/** The window: input, camera movement and the frame loop. */
final class Viewer extends JPanel {
    static final String VERSION = "0.33.0";
    private final Library library;
    private Opening opening;                       // the splash or a loading screen, while there is one
    private final org.openisle.start.Menu menu;    // Ultimate's own
    private org.openisle.start.MainMenu welcome;   // the game's own menu, while it is open
    private final org.openisle.start.MainMenu game;
    private boolean early;                         // it is what a returning player has met, not one opened with Escape
    private org.openisle.start.Tattoos skins;      // the page for tattoos
    private final Players players = new Players();
    private boolean asked;                         // the menu has been opened during a game
    private BufferedImage pointer, symbol;
    private final List<GameMap> maps;
    private final JFrame frame = new JFrame("OpenIsle");
    private Renderer renderer;
    private final Window window;                   // jMonkeyEngine's, or null for an ordinary one
    private org.openisle.start.Question question;  // to be answered before anything else
    private org.openisle.start.Tools tools;
    private final Camera cam = new Camera();
    private final BitSet keys = new BitSet();
    private Terrain terrain;
    private Scene scene;
    private boolean showThings = true, moving = true;
    private BufferedImage image;
    private Renderer.View view = Renderer.View.GROUND;
    private boolean lighting = true, help, turning;
    private boolean workings;                      // our own figures and panels, for finding faults: the game shows nothing of the kind
    private double detail = 1;
    private int pace = 1;                          // how many times real speed
    private int following = -1;                    // which creature the camera stays with
    private float distance = 24;
    private int mx, my;
    private float[] grab;                          // land point held by the hand
    private float[] marker;
    private final long start = System.nanoTime();
    private long last = start, fpsFrom = start;
    private int frames, fps, loadId;
    private String status = "";
    private JCheckBoxMenuItem pause;
    private final Hand hand;
    private boolean using;                         // the hand is holding or touching something

    private final GameText words;
    private final Temple temple;
    private final SaveGames saves = new SaveGames(Library::data);
    private float templeAt;                        // how far off the temple is under the mouse
    private boolean inside, knocking;              // in the temple; about to go in
    private int downX, downY;
    private boolean dragged;
    private BufferedImage picture;                 // the land as it looked on going in, for a saved game
    private GameMap map;
    private float goodness;
    private Stage stage;                           // where quests run; null on maps without any
    private Journal journal = new Journal();
    private List<String> done = new ArrayList<>(); // quests that are over
    private boolean started;                       // the Lost Brother is under way
    private boolean gating;                        // the stones for the gates are being gathered
    private java.util.Map<String, Float> gateway = new java.util.HashMap<>(); // how far a saved game had got with them
    private boolean telling;                       // the opening story is under way
    private org.openisle.film.Film film;           // being shown over everything
    private Runnable filmed;                       // what happens when it is over
    private BufferedImage still;
    private float filmAt;
    private boolean picking;                       // the player is choosing a creature
    private boolean left;                          // which hand
    private final Sounds sounds;
    private final Soundscape ears;
    private final Spirit[] spirits;                // good, then evil; null if missing
    private float chatter;                         // moves a mouth when a line has no recording

    /** A glide outside the temple, on the way in or out, with the screen going dark at one end. */
    private float[] passFrom, passTo;
    private float passed, passes;                  // seconds gone, and in all; 0 = none
    private boolean goingIn;
    private Runnable arrival;
    private float veil;                            // how dark the screen is
    private float[] outside;                       // where the camera was before going in
    private final List<Object[]> buttons = new ArrayList<>(); // areas of the options scroll and what each does

    Viewer(Library library, List<GameMap> maps) { this(library, maps, null, new SoftwareRenderer()); }

    Viewer(Library library, List<GameMap> maps, Window window, Renderer renderer) {
        this.window = window;
        this.renderer = renderer;
        card = window == null ? "" : ((org.openisle.render.JmeRenderer) renderer).card;
        this.library = library;
        this.maps = maps;
        hand = library.hand();
        words = library.text();
        temple = new Temple(new Inside(), words);
        sounds = library.sounds();
        sounds.volumes(library.setting("music", 0.6f), library.setting("effects", 0.8f), library.setting("voices", 1));
        ears = new Soundscape(sounds, library::find);
        library.recall();
        settle(players.now);
        menu = new org.openisle.start.Menu(library.font(), library.choices);
        menu.start = () -> stage.go(library.choices.isle, library.choices.begin);
        menu.changed = this::restyle;
        BufferedImage sheet = library.texture("Front_end_buttons"), signs = library.texture("PlayersSymbols");
        pointer = sheet == null ? null : sheet.getSubimage(34, 33, 30, 31);
        game = new org.openisle.start.MainMenu(library.font(), words::get, library.signs(), signs == null ? null : signs.getSubimage(0, 0, 64, 64), library.texture("mousehelp"), new Choosing());
        buttonsSheet = sheet;
        plain = signs == null ? null : signs.getSubimage(0, 0, 64, 64);
        resign();
        menu.click = () -> ears.click(true);
        game.click = menu.click;
        spirits = new Spirit[] {library.spirit(true), library.spirit(false)};
        if (hand != null) setCursor(getToolkit().createCustomCursor(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), new java.awt.Point(), "hand"));
        setPreferredSize(new Dimension(1280, 720));
        setBackground(Color.BLACK);
        setFocusable(true);
        MouseAdapter m = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                if (e.getButton() == MouseEvent.BUTTON1) pressed[0] = true; else if (e.getButton() == MouseEvent.BUTTON3) pressed[1] = true;
                if (aiming()) return;
                mx = downX = e.getX(); my = downY = e.getY();
                dragged = false;
                if (opening != null) return;
                int b = button(e);
                if (welcome != null && panel() == welcome && welcome.listening(mx, my)) { welcome.heard(Keys.MOUSE | b); return; }
                if (panel() != null) { panel().clicks = e.getClickCount(); panel().press(mx, my); return; }
                boolean other = (e.getModifiersEx() & (b == 1 ? java.awt.event.InputEvent.BUTTON3_DOWN_MASK : java.awt.event.InputEvent.BUTTON1_DOWN_MASK)) != 0;
                down(b == Keys.MOVE.button() ? 1 : b == Keys.ACTION.button() ? 3 : b == Keys.ROUND.button() ? 2 : 0, e.getClickCount(), other);
            }
            @Override public void mouseReleased(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1) pressed[0] = false; else if (e.getButton() == MouseEvent.BUTTON3) pressed[1] = false;
                if (panel() != null) panel().release();
                int b = button(e);
                up(b == Keys.MOVE.button() ? 1 : b == Keys.ACTION.button() ? 3 : b == Keys.ROUND.button() ? 2 : 0);
            }
            @Override public void mouseMoved(MouseEvent e) {
                int dx = e.getX() - mx, dy = e.getY() - my;
                if (window == null && aiming()) stage.aim(dx, dy);
                mx = e.getX(); my = e.getY();
                point();
                if (!shut() && !inside && !leading() && passes <= 0 && terrain != null) {
                    if (held(Keys.TILT)) { swing(dx, dy); return; }
                    if (held(Keys.ZOOM)) { closer(dy * -0.008f); return; }
                }
                sketch();
            }
            @Override public void mouseDragged(MouseEvent e) {
                if (aiming()) { if (window == null) stage.aim(e.getX() - mx, e.getY() - my); mx = e.getX(); my = e.getY(); return; }
                if (shut()) { mx = e.getX(); my = e.getY(); point(); return; }
                if (Math.hypot(e.getX() - downX, e.getY() - downY) > 6) dragged = true;
                if (inside) {
                    if (dragged) temple.look((mx - e.getX()) * 0.004f, (e.getY() - my) * 0.004f);
                    mx = e.getX(); my = e.getY();
                    return;
                }
                if (zooming && !leading() && passes <= 0) { closer((e.getY() - my) * -0.008f); mx = e.getX(); my = e.getY(); return; }
                if (pivot != null && !leading() && passes <= 0) { orbit((e.getX() - mx) * 0.006f, (e.getY() - my) * 0.004f); mx = e.getX(); my = e.getY(); return; }
                if (held(Keys.TILT) && grab == null && !using && !leading() && passes <= 0) { swing(e.getX() - mx, e.getY() - my); mx = e.getX(); my = e.getY(); return; }
                if (turning && !leading()) {
                    cam.yaw += (e.getX() - mx) * 0.005f;
                    cam.pitch -= (e.getY() - my) * 0.005f;
                    cam.update();
                }
                mx = e.getX(); my = e.getY();
                if (grab != null && !turning && !leading()) pull();
            }
            @Override public void mouseWheelMoved(MouseWheelEvent e) {
                int turned = Keys.MOUSE | (e.getPreciseWheelRotation() < 0 ? 4 : 5);
                if (welcome != null && panel() == welcome && welcome.listening(mx, my)) { welcome.heard(turned); return; }
                if (opening == null && panel() != null) { panel().wheel((float) e.getPreciseWheelRotation()); return; }
                if (shut()) return;
                if (inside) { temple.wheel(indoorRay(), (float) e.getPreciseWheelRotation()); return; }
                Keys k = Keys.of(turned);
                if (k == Keys.IN || k == Keys.OUT) near((k == Keys.IN ? 1 : -1) * (float) Math.abs(e.getPreciseWheelRotation())); else if (k != null) act(k);
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        addMouseWheelListener(m);
        addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                boolean again = keys.get(e.getKeyCode() & 0xFFFF);
                keys.set(e.getKeyCode() & 0xFFFF);
                int k = e.getKeyCode();
                if (film != null) { if (k == KeyEvent.VK_ESCAPE || k == KeyEvent.VK_SPACE || k == KeyEvent.VK_ENTER) endFilm(); return; }
                if (opening == null && question != null) { question.key(k, e.getKeyChar()); return; }
                if (k == KeyEvent.VK_F10 && window != null && opening == null) { tools = tools != null ? null : tools(); e.consume(); return; }
                if (tools != null) { if (k == KeyEvent.VK_ESCAPE) tools = null; return; }
                if (opening != null) { if (k == KeyEvent.VK_ESCAPE || k == KeyEvent.VK_SPACE || k == KeyEvent.VK_ENTER) opening.skip(); return; }
                boolean bare = k == KeyEvent.VK_CONTROL || k == KeyEvent.VK_SHIFT;
                int code = k | (bare ? 0 : (keys.get(KeyEvent.VK_CONTROL) ? Keys.CTRL : 0) | (keys.get(KeyEvent.VK_SHIFT) ? Keys.SHIFT : 0));
                if (welcome != null && panel() == welcome && welcome.listening()) {
                    if (k == KeyEvent.VK_ESCAPE) welcome.key(k, e.getKeyChar()); else if (!bare && k != 0) { keys.clear(); welcome.heard(code); }
                    return;                        // one that is only held with others counts once it is let go
                }
                if (skins != null || welcome != null) { panel().key(k, e.getKeyChar()); return; }
                Keys act = Keys.of(code);
                if (k == KeyEvent.VK_ADD || k == KeyEvent.VK_PLUS || act == null && k == KeyEvent.VK_EQUALS) { toggle(); return; }
                if (k == KeyEvent.VK_ESCAPE && stage != null && stage.leaves()) { stage.quits(); return; }
                if (k == KeyEvent.VK_ESCAPE && asked) { asked = false; return; }
                if (shut()) return;
                if (k == KeyEvent.VK_ESCAPE && telling && leading() && stage.busy()) { stage.hurry(); stage.lead(cam); return; }
                if (act == null && k == KeyEvent.VK_H) help = !help;
                if (k == KeyEvent.VK_F12) workings = !workings;
                if (passes > 0) return;
                if (inside) {
                    if (k == KeyEvent.VK_ESCAPE) leave(null);
                    else if (k == KeyEvent.VK_ENTER) temple.walk("main");
                    else if (act != null && !again) act(act);
                    return;
                }
                if (k == KeyEvent.VK_ESCAPE && choosing != 0) { choosing = 0; return; }
                if (k == KeyEvent.VK_ESCAPE) { pauseMenu(); return; }
                if (act == null && k == KeyEvent.VK_P) { if (library.choices.hard) pauseMenu(); else if (pause != null) pause.doClick(); return; }
                if (stage != null && k == KeyEvent.VK_SPACE && stage.skip() || leading()) return;
                if (k == KeyEvent.VK_ENTER) enter("main");
                if (act == null && k == KeyEvent.VK_R && !picking) { again(); return; }
                if (act != null && !again) act(act);
                if (act == null && k == KeyEvent.VK_HOME && terrain != null) { following = -1; Main.home(terrain, cam); }
            }
            @Override public void keyReleased(KeyEvent e) {
                int k = e.getKeyCode();
                boolean was = keys.get(k & 0xFFFF);
                keys.clear(k & 0xFFFF);
                if (was && welcome != null && panel() == welcome && welcome.listening() && (k == KeyEvent.VK_CONTROL || k == KeyEvent.VK_SHIFT)) { welcome.heard(k); return; }
                if (k == Keys.MOVE.now()) up(1); else if (k == Keys.ACTION.now()) up(3); else if (k == Keys.ROUND.now()) up(2);
            }
        });
        addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent e) { keys.clear(); grab = null; pivot = null; zooming = turning = false; letGo(); }
        });
    }

    private static int button(MouseEvent e) { return SwingUtilities.isLeftMouseButton(e) ? 1 : SwingUtilities.isRightMouseButton(e) ? 3 : 2; }

    /** A button is down, or a key that does the same: 1 = to move, 2 = to turn about a place, 3 = to act. */
    private void down(int what, int clicks, boolean other) {
        if (stage != null && stage.menu()) return;
        if (inside || passes > 0) return;
        if (scene != null) scene.tally.add(Tally.DEEDS, 1);
        if (stage != null && terrain != null) {
            cam.update();
            if (stage.press(new float[] {cam.x, cam.y, cam.z}, ray())) { ears.challenge(); return; }
            if (stage.line() != null && (stage.busy() || inBox())) { stage.skip(); return; }
            if (stage.leading()) return;
            if (what == 3 && stage.fighting() != null) { blow = System.nanoTime(); turning = false; return; } // it lands when the button comes up
        }
        if (what == 3 && scene != null && scene.leash != null && !picking && hand != null && hand.held() == null && !armed() && terrain != null) {
            cam.update();
            if (scene.leash.press(new float[] {cam.x, cam.y, cam.z}, ray(), pick(), clicks)) { turning = false; return; }
        }
        knocking = what == 3 && (hand == null || hand.held() == null) && !armed() && atTemple();
        if (knocking) { turning = true; return; }  // a drag from here still looks around
        fly = null;
        if (other && !using && what != 2) { zooming = true; turning = false; grab = null; count(Tally.ZOOMS); return; } // both buttons
        if (what == 2 && terrain != null) { following = -1; pivot = pick(); if (pivot == null) pivot = middle(); if (pivot != null) { count(Tally.TURNS); return; } }
        if (what == 1 && edge(mx, my) && middle() != null) { following = -1; pivot = middle(); count(mx < getHeight() / 24 || mx > getWidth() - getHeight() / 24 ? Tally.TURNS : Tally.TILTS); return; }
        if (what == 1 && clicks == 2) { travel(pick()); return; }
        if (what == 1) { following = -1; grab = pick(); if (grab != null) ears.grab(); }
        else if (what == 3 && hand != null && scene != null && grab == null) {
            aim(0);
            using = hand.press();
            turning = !using;                      // nothing under the hand: look around instead
        } else turning = true;
    }

    private long blow;                             // when the button went down, in a fight; or 0

    private void up(int what) {
        if (blow != 0 && what == 3) {
            float held = (System.nanoTime() - blow) / 1e9f;
            blow = 0;
            cam.update();
            if (stage != null && terrain != null) stage.fight(new float[] {cam.x, cam.y, cam.z}, ray(), pick(), Math.max(0, held - 0.2f));
            return;
        }
        menu.release();
        pivot = null;
        if (zooming) { zooming = false; return; }
        if (shut()) return;
        if (inside) {
            if (!dragged) press();
            return;
        }
        if (knocking && !dragged && what == 3) {
            turning = false;
            enter("main");
            return;
        }
        if (what == 1) grab = null;
        else {
            turning = false;
            if (using && what == 3) letGo();
        }
    }

    private void count(int what) { if (scene != null) scene.tally.add(what, 1); }

    /** Whether the key that does this is down. */
    private boolean held(Keys k) {
        int c = k.now();
        return (c & Keys.MOUSE) == 0 && keys.get(c & 0xFFF) && ((c & Keys.CTRL) == 0 || keys.get(KeyEvent.VK_CONTROL)) && ((c & Keys.SHIFT) == 0 || keys.get(KeyEvent.VK_SHIFT));
    }

    /** Looks round and up or down. */
    private void swing(float across, float down) {
        following = -1;
        cam.yaw += across * 0.005f;
        cam.pitch = Math.max(-1.5f, Math.min(1.2f, cam.pitch - down * 0.005f));
        cam.update();
    }

    private void near(float notches) {
        if (inside || leading() || passes > 0 || terrain == null) return;
        count(Tally.ZOOMS);
        if (following >= 0) distance = (float) Math.max(6, Math.min(300, distance * Math.pow(1.13, -notches)));
        else closer(notches * 0.15f);
    }

    /** Does what a key is for. Those for things that aren't here yet do nothing. */
    private void act(Keys k) {
        switch (k) {
            case HELP: help = !help; return;
            case INSIDE: enter("main"); return;
            case CAVE: enter("creature"); return;
            case CHALLENGES: enter("challenge"); return;
            case SAVES: enter("savegame"); return;
            case OPTIONS: enter("options"); return;
            case LIBRARY: enter("credits"); return;
            default: break;
        }
        if (inside || leading() || scene == null) return;
        switch (k) {
            case MOVE: case ACTION: case ROUND: downX = mx; downY = my; dragged = false; down(k == Keys.MOVE ? 1 : k == Keys.ACTION ? 3 : 2, 1, false); return;
            case IN: near(1); return;
            case OUT: near(-1); return;
            case TEMPLE: toTemple(); return;
            case CREATURE: if (!picking) watch(0); return;
            case TYKE: for (int i = 0; i < scene.creatures.size(); i++) if (scene.creatures.get(i).master != null) { following = -1; watch(i); return; } return;
            case REALM: following = -1; Main.home(terrain, cam); return;
            case LEASH: if (scene.leash != null && !picking) scene.leash.toggle(); return;
            case LEASH_ON: if (scene.leash != null) scene.leash.change(1); return;
            case LEASH_BACK: if (scene.leash != null) scene.leash.change(-1); return;
            case DETAILS: details = !details; return;
            case SAVE: if (store(98, words.get("TOOLTIP_155"))) status = words.get("DIALOG_SAVECOMPLETE_01"); return;
            case LOAD: if (saves.slot(98) != null) resume(98); return;
            case PICTURE: snap(); return;
            default: return;
        }
    }

    private boolean details;                       // how old and how well everyone is, over their heads

    /** Keeps a picture of the creature. */
    private void snap() {
        Creature c = watched();
        if (c == null) return;
        Camera v = new Camera();
        v.yaw = c.body.yaw + (float) Math.PI + 0.5f;
        v.pitch = -0.1f;
        v.update();
        float far = c.height() * 1.9f;
        v.x = c.body.x - v.fx * far; v.y = c.body.y + c.height() * 0.55f - v.fy * far; v.z = c.body.z - v.fz * far;
        v.y = Math.max(v.y, terrain.heightAt(v.x, v.z) + 1);
        BufferedImage p = new BufferedImage(1024, 768, BufferedImage.TYPE_INT_RGB);
        Instance h = scene.hand;
        scene.hand = null;
        easel.draw(scene, true, v, ((DataBufferInt) p.getRaster().getDataBuffer()).getData(), 1024, 768, Renderer.View.GROUND, true, null, 0);
        scene.hand = h;
        try {
            java.nio.file.Path d = Library.data().resolve("pictures"), f = d.resolve("creature " + new SimpleDateFormat("yyyy-MM-dd HH.mm.ss").format(new Date()) + ".png");
            java.nio.file.Files.createDirectories(d);
            javax.imageio.ImageIO.write(p, "png", f.toFile());
            status = f.toString();
        } catch (IOException e) { tell("The picture could not be saved: " + e.getMessage()); }
    }

    // ---- the menu on Escape

    private void pauseMenu() {
        if (scene == null || picking || passes > 0 || stage != null && stage.menu()) return;
        letGo();
        grab = pivot = null;
        turning = zooming = false;
        keys.clear();
        early = false;
        game.home();
        scene.tally.look(scene, goodness);
        welcome = game;
    }

    /** Saves the game as it stands. False if it can't be done just now. */
    private boolean store(int n, String title) {
        if (scene == null || scene.villages == null || telling || picking || gating || inside || leading() || passes > 0 || map == null || map.name.endsWith("Intro")) return false;
        try {
            saves.save(n, title, map, scene, cam, goodness, photo(), journal, done, library.choices, stage == null ? null : stage.progress());
            return true;
        } catch (IOException e) {
            tell("The game could not be saved: " + e.getMessage());
            return false;
        }
    }

    private void close() {
        if (library.setting("autosave", 1) > 0 && !(early && welcome != null)) store(99, words.get("DIALOG_AUTOSAVE"));
        if (window != null) window.close();
        frame.dispose();
        System.exit(0);
    }

    private BufferedImage buttonsSheet, plain;
    private void resign() {
        BufferedImage all = library.signs();
        int n = players.now.symbol;
        symbol = n < 0 || all == null ? plain : all.getSubimage(n % 4 * 64, n / 4 * 64, 64, 64);
    }

    private static final double[] FINE = {0.5, 0.62, 0.75, 0.88, 1};

    /** Everything as this player likes it. */
    private void settle(Players.Player p) {
        Keys.read(new org.openisle.start.Choices.Store() {
            @Override public float get(String n, float usual) { return library.setting(n, usual); }
            @Override public void set(String n, float v) { }
        });
        sounds.volumes(library.setting("music", 0.6f), library.setting("effects", 0.8f), library.setting("voices", 1));
        detail = FINE[Math.max(0, Math.min(4, (int) library.setting("detail", 4)))];
        left(library.setting("lefthand", 0) > 0);
        library.tattoos.clear();
        for (String t : p.tattoos) { org.openisle.creature.Tattoo k = org.openisle.creature.Tattoo.recall(t); if (k != null) library.tattoos.add(k); }
    }

    /** Someone else sits down: their last game, or a new one. */
    private void welcome(Players.Player p) {
        players.choose(p);
        library.changed();
        settle(p);
        resign();
        int n = saves.latest();
        early = true;
        game.home();
        welcome = game;
        if (n < 0 || !resume(n)) { welcome = null; load(introduction() == null ? maps.get(0) : introduction()); }
    }

    /** A body alone, clear all round. */
    private BufferedImage alone(Instance i, Camera c, int w, int h) {
        BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB), out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] a = ((DataBufferInt) im.getRaster().getDataBuffer()).getData(), b = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
        easel.drawRoom(java.util.Collections.singletonList(i), c, a, w, h);
        for (int k = 0; k < a.length; k++) if ((a[k] & 0xFFFFFF) != 0) b[k] = a[k] | 0xFF000000;
        return out;
    }

    private Instance model;                        // the creature as the menu shows it
    private Creature modelled;

    /** What the menu asks of the game. */
    private final class Choosing implements org.openisle.start.MainMenu.Host {
        @Override public void resume() { welcome = null; keys.clear(); }
        @Override public void fresh() { welcome = null; load(introduction() == null ? maps.get(0) : introduction()); }
        @Override public void quit() { close(); }
        @Override public float get(String n, float usual) { return library.setting(n, usual); }
        @Override public void set(String n, float v) {
            if (n.equals("keys")) {
                Keys.write(new org.openisle.start.Choices.Store() {
                    @Override public float get(String k, float usual) { return usual; }
                    @Override public void set(String k, float x) { library.setting(k, x, false); }
                });
                keys.clear();
            }
            library.setting(n, v, true);
            if (n.equals("effects")) library.setting("voices", v, true); // it has one control for both
            settle(players.now);
        }
        @Override public List<String> players() { List<String> l = new ArrayList<>(); for (Players.Player p : players.all) l.add(p.name); return l; }
        @Override public int player() { return Math.max(0, players.all.indexOf(players.now)); }
        @Override public void play(int n) { welcome(players.all.get(n)); }
        @Override public String create(String name, int symbol) {
            if (name.trim().isEmpty()) return "DIALOG_INVALIDPLAYERNAME";
            if (players.known(name)) return "DIALOG_PLAYERALREADYEXISTS";
            Players.Player p = players.add(name, symbol);
            if (p == null) return "DIALOG_INVALIDPLAYERNAME";
            welcome(p);
            return null;
        }
        @Override public void delete(int n) {
            Players.Player p = players.all.get(n);
            boolean mine = p == players.now;
            try { players.remove(p); } catch (IOException e) { tell("They could not be deleted: " + e.getMessage()); return; }
            if (mine) welcome(players.now);
        }
        @Override public int symbol() { return players.now.symbol; }
        @Override public void symbol(int n) { players.now.symbol = n; players.keep(players.now); resign(); }
        @Override public String creature() { return players.now.creature; }
        @Override public void creature(String s) { players.now.creature = s; players.keep(players.now); }
        @Override public boolean tattoos() {
            Creature c = scene == null || scene.creatures.isEmpty() || library.chosen() == null ? null : scene.creatures.get(0);
            if (c == null || library.signs() == null) return false;
            skins = new org.openisle.start.Tattoos(library.font(), words::get, c, library.tattoos, library.signs(), buttonsSheet, Viewer.this::alone);
            skins.click = menu.click;
            skins.changed = c::dress;
            skins.done = () -> {
                skins = null;
                modelled = null;
                players.now.tattoos.clear();
                for (org.openisle.creature.Tattoo t : library.tattoos) players.now.tattoos.add(t.record());
                players.keep(players.now);
            };
            return true;
        }
        @Override public Tally tally() { return scene == null ? null : scene.tally; }
        @Override public float[] beast() {
            if (scene == null || scene.creatures.isEmpty()) return null;
            Creature c = scene.creatures.get(0);
            return new float[] {1 - c.body.health, c.mind.level(org.openisle.creature.Desire.HUNGER), c.mind.level(org.openisle.creature.Desire.TIREDNESS), (float) (1 + scene.tally.get(Tally.TIME) / org.openisle.world.Villages.YEAR), (c.goodness() + 1) / 2,
                c.people, c.animals, 0, 0, c.poos, 0};
        }
        @Override public BufferedImage portrait(int w, int h, float turn) {
            if (scene == null || scene.creatures.isEmpty()) return null;
            Creature c = scene.creatures.get(0);
            if (modelled != c || model == null || model.model != c.body.model) { modelled = c; model = c.portrait(); model.scale = 1 / model.model.height; }
            model.x = model.y = model.z = 0;
            model.yaw = turn;
            model.place();
            Camera v = new Camera();
            v.fov = 0.35f;
            v.pitch = 0;
            v.yaw = 0;
            v.update();
            v.y = 1.5f;
            v.z = -1 / (0.56f * (float) Math.tan(v.fov / 2));
            return alone(model, v, w, h);
        }
    }

    private String card;                           // what does the drawing, if it isn't the processor

    /** Notes in graphics.txt how the drawing is done. */
    static void note(String how) {
        System.out.println(how);
        try { java.nio.file.Files.createDirectories(Library.root()); java.nio.file.Files.write(Library.root().resolve("graphics.txt"), (how + System.lineSeparator() + "Java " + System.getProperty("java.version") + ", " + System.getProperty("os.name") + System.lineSeparator()).getBytes(java.nio.charset.StandardCharsets.UTF_8)); } catch (IOException e) { /* only a note */ }
    }

    boolean handed() { return hand != null; }

    /** Has it done in the game's own turn, whichever window that is in. */
    private void later(Runnable r) { if (window != null) window.later(r); else SwingUtilities.invokeLater(r); }

    /** The switches along the top are out of date. */
    private void rebar() {
        if (window != null) return;                // there they are made afresh each time
        frame.setJMenuBar(menu());
        frame.validate();
    }

    private void tell(String s) { question = new org.openisle.start.Question(library.font(), s, null, new String[] {words.get("REQUESTER_BOXES_04")}, (n, t) -> question = null); }

    void open() {
        frame.setJMenuBar(menu());
        try (java.io.InputStream in = Viewer.class.getResourceAsStream("icon.png")) { if (in != null) frame.setIconImage(javax.imageio.ImageIO.read(in)); } catch (IOException e) { /* a plain one, then */ }
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.add(this);
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        requestFocusInWindow();
        startUp();
        new Timer(10, e -> tick()).start();
    }

    /** Everything from the maker's picture to the start menu; or straight to the first map without Ultimate, or if asked. */
    void startUp() {
        if (System.getProperty("openisle.skip") != null || introduction() == null || library.quests() == null) { load(maps.get(0)); return; }
        opening = new Opening(library, sounds, true);
        int n = saves.latest();
        if (n < 0 || !resume(n)) { load(introduction()); return; }
        early = true;
        welcome = game;
    }

    /** The land behind the start menu, or null. */
    private GameMap introduction() { return named("UltimateIntro"); }

    private GameMap named(String name) {
        for (GameMap m : maps) if (m.name.equals(name)) return m;
        return null;
    }

    private boolean resume(int n) {
        try {
            SaveGames.Saved s = saves.read(n);
            for (GameMap m : maps) if (m.name.equals(s.map) && m.edition.equals(s.edition)) { load(m, s, saves.journal(n, s)); return true; }
        } catch (IOException e) { /* begin afresh */ }
        return false;
    }

    /** Whichever window is up, or null. */
    private org.openisle.start.Panel panel() { return opening != null ? null : question != null ? question : skins != null ? skins : tools != null ? tools : welcome != null ? welcome : asked || stage != null && stage.ready() ? menu : null; }

    /** Whether the world is out of reach for now. */
    private boolean shut() { return film != null || opening != null || panel() != null || stage != null && stage.menu(); }

    private void point() {
        if (opening != null) opening.cursor(mx, my);
        else if (panel() != null) panel().move(mx, my);
    }

    /** Opens and closes the menu during a game. */
    private void toggle() {
        if (welcome != null || scene == null || inside || passes > 0 || stage != null && stage.menu()) return;
        asked = !asked;
        letGo();
        grab = null;
        turning = false;
        menu.started = true;
        menu.open(0);
    }

    /** Something in the menu has changed: show it, and remember it. */
    private void restyle() {
        library.keep();
        if (scene == null) return;
        scene.clear = library.choices.distance;
        library.ring(scene);
        Model m = scene.temple == null ? null : library.tower(goodness, library.choices.temple - 1);
        if (m != null) scene.temple.model = m;
        if (scene.villages != null) scene.villages.rewall();
    }

    /** Leaves the menu for the game that was asked for. */
    private void launch() {
        org.openisle.start.Choices c = library.choices;
        String land = c.isle ? "Isle01" : c.begin == org.openisle.start.Choices.SECOND ? (c.hard ? "Hard" : "") + "UltimateLand2" : "UltimateLand1";
        GameMap m = named(land);
        if (!c.isle && c.begin < 2) { library.forget(); goodness(0); }
        c.seed = System.nanoTime();
        library.fresh = true;
        load(m == null ? maps.get(0) : m);
    }

    private JMenuBar menu() {
        JMenuBar bar = new JMenuBar();
        ButtonGroup group = new ButtonGroup();
        JMenu edition = null;
        for (GameMap map : maps) {                 // one menu per edition; maps arrive grouped
            if (edition == null || !edition.getText().equals(map.edition)) bar.add(edition = new JMenu(map.edition));
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(map.name, map == (this.map == null ? maps.get(0) : this.map));
            item.addActionListener(e -> load(map));
            group.add(item);
            edition.add(item);
        }
        JMenu v = new JMenu("View");
        radio(v, new String[] {"Ground", "Land types", "Altitude"}, view.ordinal(), i -> view = Renderer.View.values()[i]);
        v.addSeparator();
        JCheckBoxMenuItem light = new JCheckBoxMenuItem("Original lighting", lighting);
        light.addActionListener(e -> lighting = light.isSelected());
        v.add(light);
        JCheckBoxMenuItem objects = new JCheckBoxMenuItem("Objects", showThings);
        objects.addActionListener(e -> showThings = objects.isSelected());
        v.add(objects);
        JCheckBoxMenuItem move = new JCheckBoxMenuItem("Movement (P)", moving);
        move.addActionListener(e -> moving = move.isSelected());
        v.add(move);
        pause = move;
        JMenuItem home = new JMenuItem("Reset camera (Home)");
        home.addActionListener(e -> { following = -1; if (terrain != null) Main.home(terrain, cam); });
        v.add(home);
        JMenu q = new JMenu("Resolution");
        radio(q, new String[] {"Full", "Three quarters", "Half (fastest)"}, detail > 0.9 ? 0 : detail > 0.6 ? 1 : 2, i -> detail = new double[] {1, 0.75, 0.5}[i]);
        bar.add(v);
        bar.add(templeMenu());
        bar.add(creatureMenu());
        if (hand != null) bar.add(handMenu());
        if (scene != null && scene.miracles != null && System.getProperty("openisle.test") != null) bar.add(charmMenu());
        bar.add(soundMenu());
        bar.add(q);
        return bar;
    }

    private org.openisle.start.Tools tools() {
        letGo();
        grab = null;
        turning = false;
        org.openisle.start.Tools t = new org.openisle.start.Tools(library.font(), this::menu);
        t.click = menu.click;
        t.close = () -> tools = null;
        return t;
    }

    private static void radio(JMenu menu, String[] names, int selected, Consumer<Integer> action) {
        ButtonGroup g = new ButtonGroup();
        for (int i = 0; i < names.length; i++) {
            int n = i;
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(names[i], i == selected);
            item.addActionListener(e -> action.accept(n));
            g.add(item);
            menu.add(item);
        }
    }

    private void load(GameMap m) { load(m, null); }

    /** Loads a map, then puts a saved game's changes onto it if there is one. */
    private void load(GameMap m, SaveGames.Saved saved) { load(m, saved, new Journal()); }

    private void load(GameMap m, SaveGames.Saved saved, Journal book) {
        if (saved != null) {
            goodness(saved.goodness);
            try { library.choices.begun(saved.began); } catch (RuntimeException e) { library.choices.begun(null); }
            library.fresh = saved.began != null;
            if (saved.species != null) library.choose(Species.valueOf(saved.species));
        }
        inside = picking = started = telling = gating = false;
        gateway = saved == null ? new java.util.HashMap<>() : new java.util.HashMap<>(saved.gates);
        if (film != null) { filmed = null; endFilm(); }
        stage = null;
        asked = false;
        int id = ++loadId;
        if (opening == null) opening = new Opening(library, sounds, false);
        opening.loaded = false;
        Scene[] got = new Scene[1];
        Exception[] failed = new Exception[1];
        Runnable over = () -> {
            if (id != loadId) return;          // a newer choice replaced this one
            status = "";
            opening.loaded = true;
            try {
                if (failed[0] != null) throw failed[0];
                scene = got[0];
                org.openisle.format.ModelArchive.Texture strap = library.strap();
                if (strap != null && scene.temple != null && hand != null) scene.leash = new org.openisle.world.Leash(scene, strap);
                map = m;
                terrain = scene.terrain;
                using = false;
                if (hand != null) hand.enter(scene);
                ears.enter(scene);
                sounds.hush();
                passes = 0;
                if (library.problem != null) status = library.problem;
                else if (library.creatureProblem != null) status = library.creatureProblem;
                grab = null;
                following = -1;
                Main.home(terrain, cam);
                if (saved != null) {
                    SaveGames.restore(saved, scene);
                    if (saved.camera != null) {
                        cam.x = saved.camera[0]; cam.y = saved.camera[1]; cam.z = saved.camera[2];
                        cam.yaw = saved.camera[3]; cam.pitch = saved.camera[4];
                        settle();
                    }
                    for (String[] f : saved.litter) if (f[0].equals("person")) {
                        Instance i = library.person(scene, f[1], Float.parseFloat(f[2]), Float.parseFloat(f[3]), f.length > 4 ? Float.parseFloat(f[4]) : 25);
                        if (i != null) scene.life.adopt(i);
                    }
                }
                scene.morals.god = goodness;
                scene.morals.sky = scene.morals.land = 1;
                journal = book;
                done = saved == null ? new ArrayList<>() : new ArrayList<>(saved.done);
                choosing = 0;
                if (saved == null && scene.villages != null && !map.name.endsWith("Intro")) {
                    scene.villages.people();
                    if (scene.miracles != null) scene.miracles.sow();
                }
                if (saved != null) hatch(saved.tyke);
                begin();
                if (leaving) arrive();
                if (window != null) window.title("OpenIsle - " + m.edition + " - " + m.name); else frame.setTitle("OpenIsle - " + m.edition + " - " + m.name);
            } catch (Exception e) {
                tell("Could not load " + m.name + ": " + e.getMessage());
            }
        };
        Thread t = new Thread(() -> {
            try { got[0] = library.load(m); } catch (Exception | StackOverflowError | OutOfMemoryError e) { failed[0] = e instanceof Exception ? (Exception) e : new IOException(e.toString()); }
            later(over);
        }, "loading");
        t.setDaemon(true);
        t.start();
    }

    // ---- quests, and the player's creature

    private static final int LOST_BROTHER = 19;    // the number its script gives the challenge

    private final boolean[] pressed = new boolean[2]; // the left mouse button, and the right
    private final Scope scope = new Scope();
    /** Whether the player is looking through a scope, and the mouse turns the view. */
    boolean aiming() { return stage != null && !inside && stage.aiming(); }
    void aim(float dx, float dy) { stage.aim(dx, dy); }
    private boolean leading() { return stage != null && !inside && (stage.menu() || stage.leading()); }

    /** Sets the map's quests going; on a first visit, the player picks a creature before anything else. */
    private void begin() {
        cam.fov = 1;
        if (renderer instanceof SoftwareRenderer) scene.effects.files = n -> null; // it can't draw them: the plain ones, then
        going.clear();
        if (map == introduction()) {
            stage = new Stage(new Cast(), scene, library.quests(), words, journal);
            menu.started = false;
            menu.open(0);
            if (stage.intro()) return;
            stage = null;
        }
        if (map.name.equals("Isle01") && scene.life != null && library.quests() != null) {
            stage = new Stage(new Cast(), scene, library.quests(), words, journal);
            if (library.chosen() == null && library.creatureProblem == null) ask(); else landing();
            rebar();
            return;
        }
        if (map.name.endsWith("Land1") && scene.life != null && library.quests() != null) {
            stage = new Stage(new Cast(), scene, library.quests(), words, journal);
            stage.prepare();
            stage.oldCreature = gateway.getOrDefault("old creature", -1f).intValue();
        }
        boolean whole = System.getProperty("openisle.skip") == null ? library.choices.begin == 0 : System.getProperty("openisle.story") != null;
        telling = stage != null && whole && library.chosen() == null && !done.contains("FollowUs") && stage.open();
        if (telling) { veil = 1; cam.fov = Stage.TALL; }
        if (telling) { rebar(); return; }
        if (stage != null && whole && library.chosen() == null && done.contains("FollowUs")) gating = stage.gates(gateway, done.contains("LostBrother"));
        if (gating) { going.addAll(stage.side(false, done)); rebar(); return; }
        if (stage != null && library.chosen() != null) stage.opened();
        if (library.chosen() == null) picking = stage != null && stage.choose();
        if (!picking && library.chosen() == null && library.creatureProblem == null) ask();
        if (!picking) quests();
        rebar();
    }

    /** Tyke is where he was: out and about, or in his egg. */
    private void hatch(List<String> l) {
        if (l.size() < 2 || scene.creatures.isEmpty()) return;
        List<String> rest = new ArrayList<>(l.subList(1, l.size()));
        if (l.get(0).equals("in")) { scene.tucked = rest; return; }
        Creature mine = scene.creatures.get(0), c = library.young(scene, rest, mine.body.x + 8, mine.body.z + 8);
        if (c != null) c.master = mine;
    }

    /** How the player comes to Creature Isle. */
    private void landing() {
        boolean seen = done.contains("CreatureIsleIntro") || System.getProperty("openisle.skip") != null && System.getProperty("openisle.story") == null;
        if (stage != null && done.contains("GreetingsFromTheBrotherHood")) stage.known();
        if (stage != null && done.contains("Bowling")) stage.bowled();
        if (stage != null) { stage.beaten(done); stage.young(gateway); }
        if (stage != null && !stage.isle(seen)) status = "The isle's story could not be started.";
    }

    private void quests() {
        if (stage != null) { going.addAll(stage.side(false, done)); going.addAll(stage.side(true, done)); if (map != null && map.name.endsWith("Land1")) stage.lessons(done); }
        if (stage != null && stage.running("LostBrother")) { started = true; return; }
        started = stage != null && !done.contains("LostBrother") && stage.lostBrother();
    }

    private boolean leaving;
    private List<String> young = new ArrayList<>(); // Tyke, on the way there with it
    private List<String> luggage;                  // the creature as it was, for the next land
    private org.openisle.world.Vortex hole;        // what went through it

    /** Through the vortex to the second land, with the creature and whatever was sent ahead. */
    private void depart() {
        luggage = scene.creatures.isEmpty() ? null : scene.creatures.get(0).record();
        young = SaveGames.young(scene);
        hole = scene.vortex;
        GameMap m = named((library.choices.hard ? "Hard" : "") + "UltimateLand2");
        if (m == null) { status = "There is no second land here."; stage.raise(); return; }
        load(m);
    }

    private static final float[] EXIT = {3379.69f, 3239.93f, 3366.69f, 3260.87f}; // where the game's own script has the vortex come out, and the creature

    private void arrive() {
        leaving = false;
        List<String> l = luggage;
        org.openisle.world.Vortex from = hole;
        luggage = null;
        hole = null;
        if (l == null && from == null) return;
        org.openisle.world.Vortex v = new org.openisle.world.Vortex(scene, EXIT[0], EXIT[1], p -> {
            Instance i = library.person(scene, p[0], EXIT[0], EXIT[1], Float.parseFloat(p[1]));
            if (i != null) scene.life.adopt(i);
            return i;
        });
        if (from != null) { v.food = from.food; v.wood = from.wood; v.people.addAll(from.people); }
        scene.vortex = v.dressed(scene.pictures);
        if (!scene.creatures.isEmpty()) {
            Creature c = scene.creatures.get(0);
            if (l != null) c.recall(l);
            c.stand(EXIT[2], EXIT[3]);
            hatch(young);
            for (Creature k : scene.creatures) if (k.master != null) k.stand(EXIT[2] + 9, EXIT[3] + 4);
        }
        young = new ArrayList<>();
        cam.x = EXIT[0] + 34; cam.z = EXIT[1] + 42; cam.y = terrain.heightAt(cam.x, cam.z) + 22;
        cam.yaw = (float) Math.atan2(EXIT[0] - cam.x, EXIT[1] - cam.z);
        cam.pitch = -0.28f;
        settle();
    }

    private final java.util.Set<String> going = new java.util.LinkedHashSet<>(); // the quests that are waiting, or under way

    /** The plain way to choose, for maps without the glade. */
    private void ask() {
        String[] all = {Species.APE.title, Species.COW.title, Species.TIGER.title};
        question = new org.openisle.start.Question(library.font(), "Which creature will be yours? You can change it later.", null, all, (n, t) -> {
            question = null;
            library.swap(scene, Species.values()[n]);
            if (map.name.equals("Isle01")) landing();
            if (library.creatureProblem != null) status = library.creatureProblem;
        });
        requestFocusInWindow();
    }

    private void change(Species s) {
        if (scene == null || picking || library.swap(scene, s) == null) return;
        if (hand != null) hand.enter(scene);       // it may have been touching the old one
        using = false;
        rebar();
    }

    /** Moves quests on, and notices when one is over. */
    private void play(float dt) {
        if (telling && passes > 0) return;         // on the way through the temple's door
        stage.step(dt);
        String p = stage.problem();
        boolean broken = p != null;
        if (stage.leaving() && !leaving) { leaving = true; depart(); return; }
        going.addAll(stage.begun());
        for (String q : stage.learnt()) if (!broken && !done.contains(q)) done.add(q);
        going.removeIf(q -> { boolean over = !stage.running(q); if (over && !broken && !done.contains(q)) done.add(q); return over; });
        if (p != null) status = p;
        if (telling && stage.running("CitadelGuide") && !done.contains("FollowUs")) done.add("FollowUs");
        if (telling && !stage.telling()) {         // on to the creatures
            telling = false;
            if (!done.contains("FollowUs")) done.add("FollowUs");
            if (inside) leave(null);
            passes = 0;
            stage.free();
            gating = stage.gates(new java.util.HashMap<>(), false);
            if (gating) going.addAll(stage.side(false, done));
            if (!gating) { picking = stage.choose(); if (!picking) { stage.raise(); ask(); quests(); } }
        }
        if (gating && stage.choosing()) { gating = false; picking = true; }
        if (!started && stage.running("LostBrother")) started = true;
        if (picking && !stage.choosing()) {
            picking = false;
            stage.raise();
            stage.opened();
            for (Creature c : new ArrayList<>(scene.creatures)) {
                c.scripted = c.unchosen = false;
                if (c.species == library.chosen()) continue;
                scene.creatures.remove(c);         // only ever one
                scene.instances.remove(c.body);
            }
            if (scene.creatures.isEmpty()) ask();
            watch(0);
            quests();
            rebar();
        } else if (started && !done.contains("LostBrother") && (!stage.running("LostBrother") || journal.complete(LOST_BROTHER))) done.add("LostBrother");
        if (stage.menu() && stage.gone()) { launch(); return; }
        if (!stage.menu()) {
            float want = telling && leading() && stage.shown() == null ? Stage.TALL : 1;
            cam.fov += Math.max(-dt * 0.25f, Math.min(dt * 0.25f, want - cam.fov));
        }
        if (leading()) {
            following = -1;
            grab = null;
            turning = false;
            empty();
            stage.lead(cam);
            if (stage.lens() > 0) cam.fov = 2 * (float) Math.atan(Math.tan(Math.toRadians(stage.lens() / 2)) * (stage.menu() ? getHeight() / (double) Math.max(1, getWidth()) : 0.75)); // scenes were framed for screens of four by three
        }
    }

    /** What quests ask of the window. */
    private final class Cast implements Stage.Host {
        @Override public Camera camera() { return cam; }
        @Override public float[] viewpoint(int n) { return library.viewpoint(n); }
        @Override public Model model(int id) { return library.model(id); }
        @Override public Instance person(String kind, float x, float z) { return library.person(scene, kind, x, z); }
        @Override public Creature creature(Species s, float x, float z) { return library.creature(scene, s, x, z, Library.START); }
        @Override public Creature own(float x, float z) { return library.creature(scene, library.chosen() == null ? Species.APE : library.chosen(), x, z, 12); } // grown, as a god's creature is
        @Override public void chosen(Creature c) { library.choose(c.species); }
        @Override public Creature young(float x, float z) { return library.young(scene, scene.tucked, x, z); }
        @Override public boolean young() { return library.choices.tyke || library.setting("tyke", 0) != 0; }
        @Override public void raised() { library.setting("tyke", 1, true); }
        @Override public byte[] zones(String file) { try { java.nio.file.Path p = library.find("Data/Zones/" + file); return p == null ? null : java.nio.file.Files.readAllBytes(p); } catch (IOException e) { return null; } }
        @Override public Model band() { return library.band(); }
        @Override public void world(boolean on) { ears.world = on; }
        @Override public Instance temple(float x, float z) {
            Model m = library.tower(0, 1);
            if (m == null) return null;
            Placement p = new Placement(org.openisle.format.MapScript.Kind.BUILDING, "CREATE_CITADEL", "", x, z);
            p.owner = "PLAYER_TWO";
            return scene.build(m, p);
        }
        @Override public void exchange(Creature mine, Creature other) { library.exchange(scene, mine, other); if (hand != null) hand.enter(scene); using = false; rebar(); }
        @Override public BufferedImage picture() { return photo(); }
        @Override public float say(String key) { return sounds.say(key); }
        @Override public void hush() { sounds.hush(); }
        @Override public Instance rock(int type, float x, float z, float yaw) { return library.rock(scene, type, x, z, yaw); }
        @Override public Model body(org.openisle.format.MapScript.Placement p) { return library.body(p); }
        @Override public org.openisle.format.ObjectInfo info() { return library.info(); }
        @Override public String[] words(int n) { return words.said(n); }
        @Override public int number(String key) { return words.number(key); }
        @Override public float call(String key) { return sounds.call(key); }
        @Override public Model figure(String file) { return library.figure(file); }
        @Override public org.openisle.format.AnimationArchive.Clip movement(String file) { return library.movement(file); }
        @Override public org.openisle.format.Viewpoints.Track track(int n) { return library.track(n); }
        @Override public org.openisle.format.HandDemo lesson(String name) { return library.lesson(name); }
        @Override public boolean inside() { return inside; }
        @Override public void film(String file, Runnable after) {
            try {
                java.nio.file.Path p = library.find(file);
                film = p == null ? null : new org.openisle.film.Film(p);
            } catch (IOException e) { film = null; }
            filmed = after;
            filmAt = 0;
            if (film == null) endFilm(); else still = new BufferedImage(film.width, film.height, BufferedImage.TYPE_INT_RGB);
        }
        @Override public boolean button(boolean left) { return left ? pressed[0] : pressed[1]; }
        @Override public void carried(int[] n, float[] far) { ears.carried(n, far); }
        @Override public void music(int number) { if (number == 0) ears.quiet(); else ears.music(number); }
        @Override public void sound(int number, int bank, float[] at) { ears.effect(number, bank, at); }
    }

    /** The next pictures of a film, as many as are due. */
    private void show(float dt) {
        filmAt += dt;
        int due = (int) (filmAt * film.rate) + 1;
        try {
            boolean fresh = false;
            for (int i = 0; i < 12 && film.at() < due; i++) {
                if (!film.next()) { endFilm(); return; }
                fresh = true;
            }
            if (film.at() < due - 12) filmAt = (float) (film.at() / film.rate); // too slow a computer: it waits for the pictures
            if (fresh) film.paint(((DataBufferInt) still.getRaster().getDataBuffer()).getData());
        } catch (IOException | RuntimeException e) { endFilm(); }
    }

    private void endFilm() {
        if (film != null) try { film.close(); } catch (IOException e) { /* nothing was being written */ }
        film = null;
        Runnable r = filmed;
        filmed = null;
        if (r != null) r.run();
    }

    private BufferedImage photo() {
        BufferedImage p = new BufferedImage(512, 340, BufferedImage.TYPE_INT_RGB);
        Instance h = scene.hand;
        scene.hand = null;
        renderer.draw(scene, true, cam, ((DataBufferInt) p.getRaster().getDataBuffer()).getData(), 512, 340, Renderer.View.GROUND, true, null, 0);
        scene.hand = h;
        return p;
    }

    /** Where a place is on the screen, and how many dots a metre is there; null if it is behind us. */
    private float[] seen(float px, float py, float pz) {
        float x = px - cam.x, y = py - cam.y, z = pz - cam.z, deep = x * cam.fx + y * cam.fy + z * cam.fz;
        if (deep < 1) return null;
        float s = (float) (getHeight() / 2.0 / Math.tan(cam.fov / 2) / deep);
        return new float[] {getWidth() / 2f + (x * cam.rx + z * cam.rz) * s, getHeight() / 2f - (x * cam.ux + y * cam.uy + z * cam.uz) * s, s};
    }

    /** Little lights round whatever a quest wants noticed. */
    private void twinkle(Graphics2D g0) {
        List<float[]> all = stage.glints();
        if (all.isEmpty()) return;
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        double time = (System.nanoTime() - start) / 1e9;
        for (float[] b : all) for (int i = 0; i < 9; i++) {
            double life = (time * 0.55 + i * 0.37) % 1, a = i * 2.4 + Math.floor(time * 0.55 + i * 0.37) * 1.7;
            float r = b[3] * (0.45f + 0.25f * (i % 3));
            float[] p = seen(b[0] + (float) Math.cos(a) * r, b[1] + b[3] * (0.1f + 1.1f * (float) life), b[2] + (float) Math.sin(a) * r);
            if (p == null) continue;
            float s = Math.max(1.5f, p[2] * 0.16f) * (float) Math.sin(life * Math.PI);
            if (s > 60 || s < 0.4f) continue;
            g.setColor(new Color(255, 240, 170, (int) (190 * Math.sin(life * Math.PI))));
            java.awt.geom.Path2D star = new java.awt.geom.Path2D.Float();
            for (int k = 0; k < 8; k++) {
                double w = k * Math.PI / 4;
                float l = k % 2 == 0 ? s * 1.8f : s * 0.35f;
                if (k == 0) star.moveTo(p[0] + l, p[1]); else star.lineTo(p[0] + Math.cos(w) * l, p[1] + Math.sin(w) * l);
            }
            star.closePath();
            g.fill(star);
        }
        g.dispose();
    }

    /** The light from the player's temple, and their symbol beside it, in their colour. */
    private void omens(Graphics2D g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        Color own = new Color(library.choices.rgb()), pale = new Color((own.getRed() + 255) / 2, (own.getGreen() + 235) / 2, (own.getBlue() + 225) / 2);
        Instance t = scene.temple;
        float[] p = t == null ? null : seen(t.x, t.y + t.model.height * t.scale * 0.93f, t.z);
        if (p != null) {
            int half = Math.max(1, Math.round(p[2] * 3.1f)), x = Math.round(p[0]), y = Math.round(p[1]);
            float[] at = {0, 0.2f, 0.8f, 1};
            int c = pale.getRGB() & 0xFFFFFF;
            g.setPaint(new java.awt.LinearGradientPaint(x - half, 0, x + half, 0, at, new Color[] {new Color(c, true), new Color(c | 0xA0000000, true), new Color(c | 0xA0000000, true), new Color(c, true)}));
            g.fillRect(x - half, 0, half * 2, y);
        }
        float[] m = stage.mark(), q = m == null ? null : seen(m[0], m[1], m[2]);
        if (q != null) {
            float r = q[2] * 2.1f, time = (System.nanoTime() - start) / 1e9f;
            int c = own.getRGB() & 0xFFFFFF;
            for (int i = 0; i < 9; i++) {          // rays, coming and going
                double a = i * 0.698 + Math.sin(time * 0.3 + i * 2) * 0.35;
                float far = r * (1.7f + 0.8f * (float) Math.sin(time * 1.3f + i * 2.4f)), wide = 0.16f;
                java.awt.geom.Path2D ray = new java.awt.geom.Path2D.Float();
                ray.moveTo(q[0], q[1]);
                ray.lineTo(q[0] + Math.cos(a - wide) * far, q[1] + Math.sin(a - wide) * far);
                ray.lineTo(q[0] + Math.cos(a + wide) * far, q[1] + Math.sin(a + wide) * far);
                ray.closePath();
                g.setPaint(new java.awt.RadialGradientPaint(q[0], q[1], Math.max(1, far), new float[] {0, 0.45f, 1}, new Color[] {new Color(c | 0xB0000000, true), new Color(c | 0x70000000, true), new Color(c, true)}));
                g.fill(ray);
            }
            g.setPaint(new java.awt.RadialGradientPaint(q[0], q[1], Math.max(1, r * 1.5f), new float[] {0, 0.6f, 1}, new Color[] {new Color(c | 0x90000000, true), new Color(c | 0x60000000, true), new Color(c, true)}));
            g.fillOval(Math.round(q[0] - r * 1.5f), Math.round(q[1] - r * 1.5f), Math.round(r * 3), Math.round(r * 3));
            if (symbol != null) g.drawImage(symbol, Math.round(q[0] - r), Math.round(q[1] - r), Math.round(r * 2), Math.round(r * 2), null);
        }
        g.dispose();
    }

    private Stage.Line shownLine;
    private float shownAt;

    private Rectangle box() {
        int w = Math.min(getWidth() - 40, 860);
        return new Rectangle((getWidth() - w) / 2, getHeight() - (stage != null && stage.wide() ? getHeight() / 9 + 112 : 150), w, 104);
    }

    private boolean inBox() { return box().contains(mx, my); }

    /** What is being said, what an advisor points at, and the dark bands and fades of a scene. */
    private void drama(Graphics2D g) {
        int w = getWidth(), h = getHeight();
        float[] p = stage.pointer();
        if (p != null) {
            float x = p[0] - cam.x, y = p[1] + 4 - cam.y, z = p[2] - cam.z, deep = x * cam.fx + y * cam.fy + z * cam.fz;
            double s = h / 2.0 / Math.tan(cam.fov / 2);
            if (deep > 1) {
                int sx = (int) (w / 2.0 + (x * cam.rx + z * cam.rz) / deep * s), sy = (int) (h / 2.0 - (x * cam.ux + y * cam.uy + z * cam.uz) / deep * s);
                sy += (int) (Math.sin(System.nanoTime() / 2e8) * 6) - 8;
                int[] ax = {sx, sx - 13, sx - 5, sx - 5, sx + 5, sx + 5, sx + 13}, ay = {sy, sy - 17, sy - 17, sy - 38, sy - 38, sy - 17, sy - 17};
                g.setColor(new Color(0xFFE082));
                g.fillPolygon(ax, ay, 7);
                g.setColor(new Color(0x3A2208));
                g.drawPolygon(ax, ay, 7);
            }
        }
        if (stage.menu()) omens(g); else twinkle(g);
        if (stage.fade() > 0) {
            g.setColor(new Color(stage.fadeColour() & 0xFFFFFF | Math.round(stage.fade() * 255) << 24, true));
            g.fillRect(0, 0, w, h);
        }
        float[] v = stage.window();
        if (v != null) {
            g.setColor(Color.BLACK);
            int y0 = Math.round(h * v[1]), y1 = Math.round(h * (v[1] + v[3])), x0 = Math.round(w * v[0]), x1 = Math.round(w * (v[0] + v[2]));
            g.fillRect(0, 0, w, y0);
            g.fillRect(0, y1, w, h - y1);
            g.fillRect(0, y0, x0, y1 - y0);
            g.fillRect(x1, y0, w - x1, y1 - y0);
        } else if (stage.wide()) {
            g.setColor(Color.BLACK);
            g.fillRect(0, 0, w, h / 9);
            g.fillRect(0, h - h / 9, w, h / 9);
        }
        for (Stage.Title t : stage.titles) {       // a line at a time, down from its corner
            float size = h * t.size, y = h * t.y;
            StringBuilder row = new StringBuilder();
            for (String word : (t.text + " \n").split(" ")) {
                String next = row.length() == 0 ? word : row + " " + word;
                boolean end = word.equals("\n");
                if (row.length() > 0 && (end || library.font() != null && library.font().width(next, size) > w * t.wide)) {
                    print(g, row.toString(), w * t.x + (library.font() == null ? 0 : library.font().width(row.toString(), size) / 2), y, size, t.colour, t.alpha);
                    y += size;
                    row.setLength(0);
                }
                if (!end) row.append(row.length() == 0 ? "" : " ").append(word);
            }
        }
        Stage.Line l = stage.line();
        if (l == null || l.text.isEmpty() || library.setting("text", 1) < 1) return;
        if (l != shownLine) { shownLine = l; shownAt = now(); }
        Rectangle r = box();
        if (library.setting("textbottom", 0) > 0) r.y += Math.round((getHeight() - r.y) * Math.pow(1 - Math.min(1, (now() - shownAt) * 2.5f), 2)); // it comes up from below
        g.setColor(new Color(20, 14, 8, 205));
        g.fillRoundRect(r.x, r.y, r.width, r.height, 16, 16);
        int y = r.y + 26;
        g.setFont(new java.awt.Font(java.awt.Font.SERIF, java.awt.Font.BOLD, 17));
        if (!l.speaker.isEmpty()) { g.setColor(new Color(0xFFD98A)); g.drawString(l.speaker, r.x + 20, y); y += 24; }
        g.setFont(new java.awt.Font(java.awt.Font.SERIF, java.awt.Font.PLAIN, 19));
        g.setColor(new Color(0xFFF3D6));
        StringBuilder row = new StringBuilder();
        for (String word : l.text.split(" ")) {
            if (row.length() > 0 && g.getFontMetrics().stringWidth(row + " " + word) > r.width - 40) {
                g.drawString(row.toString(), r.x + 20, y);
                y += 23;
                row.setLength(0);
            }
            row.append(row.length() == 0 ? "" : " ").append(word);
        }
        g.drawString(row.toString(), r.x + 20, y);
        g.setFont(getFont());
    }

    // ---- the temple

    private float[] ray() { return cam.ray(mx, my, getWidth(), getHeight()); }

    /** Whether the mouse is on the player's own temple, with no hill in the way. */
    private boolean atTemple() {
        if (scene == null || scene.temple == null || stage != null && !stage.entry()) return false;
        Instance t = scene.temple;
        cam.update();
        float[] d = ray(), g = pick();
        double far = g == null ? 1e9 : Math.sqrt((g[0] - cam.x) * (g[0] - cam.x) + (g[1] - cam.y) * (g[1] - cam.y) + (g[2] - cam.z) * (g[2] - cam.z));
        double flat = d[0] * d[0] + d[2] * d[2], k = ((t.x - cam.x) * d[0] + (t.z - cam.z) * d[2]) / Math.max(1e-6, flat);
        double y = cam.y + d[1] * k - t.y, off = Math.hypot(cam.x + d[0] * k - t.x, cam.z + d[2] * k - t.z);
        if (!(k > 0 && k < far + 20 && y > -2 && y < t.model.height * t.scale && off < (y < 14 ? 17 : 11) * t.scale)) return false;
        templeAt = (float) k;
        Instance o = hand == null ? null : hand.overCreature() != null ? hand.overCreature().body : hand.over();
        return o == null || Math.hypot(o.x - cam.x, o.z - cam.z) > k * Math.sqrt(flat) - 8; // something in front of it comes first
    }

    /** Brings the temple into view, as the game's shortcut does. */
    private void toTemple() {
        if (scene == null || scene.temple == null || scene.temple.hidden) return;
        following = -1;
        Instance t = scene.temple;
        cam.pitch = -0.12f;
        cam.update();
        cam.x = t.x - (float) Math.sin(cam.yaw) * 105;
        cam.z = t.z - (float) Math.cos(cam.yaw) * 105;
        cam.y = t.y + 45;
        settle();
    }

    private void enter(String room) {
        if (scene == null || picking || leading() || passes > 0 || stage != null && !stage.entry()) return;
        empty();
        grab = null;
        knocking = turning = false;
        if (!inside) {                             // what a saved game's picture will show
            picture = photo();
        }
        if (inside) { temple.walk(room); return; }
        outside = new float[] {cam.x, cam.y, cam.z, cam.yaw, cam.pitch};
        following = -1;
        ears.door(true);
        pass(true, outside, gate(), 1.5f, () -> {
            try {
                temple.enter(room);
                inside = true;
                library.rooms();
            } catch (IOException e) {
                tell("The temple can't be opened: " + e.getMessage());
            }
        });
    }

    /** Just before the temple's wall, on the side the player is coming from. */
    private float[] gate() {
        Instance t = scene.temple;
        if (t == null) return new float[] {cam.x, cam.y, cam.z, cam.yaw, cam.pitch};
        float dx = cam.x - t.x, dz = cam.z - t.z, l = Math.max(1, (float) Math.hypot(dx, dz)), r = 21 * t.scale;
        float yaw = cam.yaw + (float) Math.IEEEremainder(Math.atan2(-dx, -dz) - cam.yaw, 2 * Math.PI);
        return new float[] {t.x + dx / l * r, t.y + 9, t.z + dz / l * r, yaw, 0.02f};
    }

    /** Glides from one view to another, dark at the temple's end of it. */
    private void pass(boolean in, float[] from, float[] to, float seconds, Runnable then) {
        goingIn = in;
        passFrom = from;
        passTo = to;
        passes = seconds;
        passed = 0;
        arrival = then;
    }

    private void passing(float dt) {
        passed += dt;
        float t = Math.min(1, passed / passes), k = goingIn ? t * t * (2 - t) : 1 - (1 - t) * (1 - t) * (1 + t); // gathers speed going in, loses it coming out
        cam.x = passFrom[0] + (passTo[0] - passFrom[0]) * k;
        cam.y = passFrom[1] + (passTo[1] - passFrom[1]) * k;
        cam.z = passFrom[2] + (passTo[2] - passFrom[2]) * k;
        cam.yaw = passFrom[3] + (passTo[3] - passFrom[3]) * k;
        cam.pitch = passFrom[4] + (passTo[4] - passFrom[4]) * k;
        cam.y = Math.max(cam.y, Math.max(Terrain.SEA, terrain.heightAt(cam.x, cam.z)) + 3);
        cam.update();
        veil = goingIn ? Math.max(0, Math.min(1, (t - 0.62f) / 0.36f)) : Math.max(0, Math.min(1, 1 - t / 0.45f));
        if (t < 1) return;
        passes = 0;
        Runnable r = arrival;
        arrival = null;
        if (r != null) r.run();
    }

    private void leave(float[] place) {
        if (!inside) return;
        inside = false;
        ears.door(false);
        if (place == null) {
            if (outside == null || scene.temple == null) { veil = 1; return; }
            cam.x = outside[0]; cam.y = outside[1]; cam.z = outside[2]; cam.yaw = outside[3]; cam.pitch = outside[4];
            float[] g = gate();
            pass(false, g, new float[] {outside[0], outside[1], outside[2], outside[3], outside[4]}, 1.6f, null);
            passFrom[3] = passTo[3] + (float) Math.IEEEremainder(passFrom[3] - passTo[3], 2 * Math.PI);
            passing(0);
            return;
        }
        veil = 1;
        following = -1;
        cam.pitch = -0.5f;
        cam.update();
        cam.x = place[0] - cam.fx * 90;
        cam.z = place[1] - cam.fz * 90;
        cam.y = Math.max(Terrain.SEA, terrain.heightAt(place[0], place[1])) - cam.fy * 90;
        settle();
    }

    private void press() {
        for (Object[] b : new ArrayList<>(buttons)) if (((Rectangle) b[0]).contains(mx, my)) {
            ((Runnable) b[1]).run();
            rebar(); // so the menus agree
            return;
        }
        temple.press(indoorRay());
        requestFocusInWindow();                    // a question may have taken the keyboard away
    }

    private float[] indoorRay() {
        Camera c = new Camera();
        temple.camera(c);
        return c.ray(mx, my, getWidth(), getHeight());
    }

    /** Good, neutral or evil: the hand and the temple both show it. */
    private void goodness(float g) {
        if (scene != null) scene.morals.god = g;
        goodness = library.goodness = worn = g;
        if (hand != null) hand.look(g);
        if (scene == null || scene.temple == null) return;
        Model m = library.tower(g, library.choices.temple - 1);
        if (m != null) scene.temple.model = m;
        if (scene.villages != null) scene.villages.rewall();
    }

    private float worn;                           // the character the hand and the temple were last made for
    /** What the player has done tells on them, little by little. */
    private void ripen(float dt) {
        scene.morals.look(cam.x, cam.z, dt);
        goodness = library.goodness = scene.morals.god;
        if (Math.abs(goodness - worn) < 0.02f) return;
        boolean other = Math.round(2 - 2 * goodness) != Math.round(2 - 2 * worn) || side(goodness) != side(worn);
        if (other) { goodness(goodness); return; } // the temple as well
        worn = goodness;
        if (hand != null) hand.look(goodness);
    }
    private static int side(float g) { return g > 0.33f ? 1 : g < -0.33f ? -1 : 0; }

    /** What the temple asks of the window. */
    private final class Inside implements Temple.Host {
        private long squeak;
        @Override public void sound(String what) {
            if (what.startsWith("door")) ears.door(what.equals("door"));
            else if (what.equals("button")) ears.click(true);
            else if (System.currentTimeMillis() - squeak > 350) { squeak = System.currentTimeMillis(); ears.scroll(); }
        }
        @Override public Scene scene() { return scene; }
        @Override public TempleFiles.Room room(String name) throws IOException { return library.room(name); }
        @Override public Model pin(String name) { return library.pin(name); }
        @Override public BufferedImage paper() { return library.paper(); }
        @Override public Temple.Slot slot(int n) { return saves.slot(n); }
        @Override public Journal journal() { return journal; }
        @Override public void leave(float[] place) { Viewer.this.leave(place); }

        @Override public int land() {
            String n = map == null ? "" : map.name;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("Land(\\d)").matcher(n);
            return m.find() ? Integer.parseInt(m.group(1)) : n.contains("Isle") || n.contains("Intro") ? 9 : 0;
        }

        @Override public void save(int n) {
            // The game suggests the date and time in just this form.
            String now = new SimpleDateFormat("h:mm:ss a EEEE, MMMM d, yyyy", java.util.Locale.ENGLISH).format(new Date());
            question = new org.openisle.start.Question(library.font(), words.get("TOOLTIP_42"), now, new String[] {words.get("REQUESTER_BOXES_04"), words.get("PAUSE_STATS_144")}, (k, name) -> {
                question = null;
                if (k != 0) return;
                try {
                    saves.save(n, name.trim().isEmpty() ? now : name, map, scene, cam, goodness, picture, journal, done, library.choices, stage == null ? null : stage.progress());
                    status = words.get("DIALOG_SAVECOMPLETE_01");
                    temple.refresh();
                } catch (IOException e) {
                    tell("The game could not be saved: " + e.getMessage());
                }
            });
        }

        @Override public void load(int n) {
            try {
                SaveGames.Saved s = saves.read(n);
                for (GameMap m : maps) if (m.name.equals(s.map) && m.edition.equals(s.edition)) { Viewer.this.load(m, s, saves.journal(n, s)); return; }
                throw new IOException("its map, " + s.map + ", is not installed");
            } catch (IOException e) {
                tell("The game could not be loaded: " + e.getMessage());
            }
        }

        @Override public void delete(int n) {
            question = new org.openisle.start.Question(library.font(), words.get("TOOLTIP_44") + ": " + saves.slot(n).title + "?", null, new String[] {words.get("PAUSE_STATS_145"), words.get("PAUSE_STATS_144")}, (k, t) -> {
                question = null;
                if (k != 0) return;
                try {
                    saves.delete(n);
                    temple.refresh();
                } catch (IOException e) {
                    tell("It could not be deleted: " + e.getMessage());
                }
            });
        }
    }

    private JMenu templeMenu() {
        JMenu m = new JMenu("Temple");
        JMenuItem go = new JMenuItem(words.get("ACTIONS_ZOOMTO_CITADEL") + " (Space)");
        go.addActionListener(e -> { if (inside) leave(null); toTemple(); });
        m.add(go);
        m.addSeparator();
        String[] keys = {"INSIDECITADEL", "SAVEGAMEROOM", "CREATUREROOM", "CHALLENGEROOM", "OPTIONSROOM", "MULTIPLAYERROOM", null};
        String[] rooms = {"main", "savegame", "creature", "challenge", "options", "credits", "multi"};
        for (int i = 0; i < rooms.length; i++) {
            String r = rooms[i];
            JMenuItem it = new JMenuItem(keys[i] == null ? words.get("ROOM_UNIVERSE_TITLE") : words.get("ACTIONS_ZOOMTO_" + keys[i]) + (i == 0 ? " (Enter)" : ""));
            it.addActionListener(e -> enter(r));
            m.add(it);
        }
        return m;
    }

    /** Draws what is on top of the rooms: names, and the options scroll. */
    private void indoors(Graphics2D g) {
        buttons.clear();
        g.setFont(getFont().deriveFont(java.awt.Font.BOLD, 20f));
        if (workings) shadowed(g, temple.title(), 14, 30);
        g.setFont(getFont());
        if (help) {
            int y = 34;
            for (String s : new String[] {"Click: use a door, button, picture or scroll", "Drag: look around   Wheel: read on, or move closer", "Arrows: walk   Enter: World Room   Escape: leave the temple   H: hide this help   F12: figures for finding faults"}) shadowed(g, s, 14, y += 18);
        }
        if (!status.isEmpty()) shadowed(g, status, 14, getHeight() - 14);
        if (temple.moving()) return;
        g.setFont(new java.awt.Font(java.awt.Font.SERIF, java.awt.Font.BOLD, 22));
        String c = temple.caption();
        if (!c.isEmpty()) shadowed(g, c, (getWidth() - g.getFontMetrics().stringWidth(c)) / 2, getHeight() - 40);
        if (temple.room().equals("options")) options(g);
        g.setFont(getFont().deriveFont(java.awt.Font.BOLD, 15f));
        String l = temple.label();
        if (!l.isEmpty()) shadowed(g, l, Math.min(mx + 26, getWidth() - g.getFontMetrics().stringWidth(l) - 8), Math.max(20, my - 14));
    }

    private void options(Graphics2D g) {
        String align = words.get("ALIGNMENT_0" + (1 + Math.round((goodness + 1) * 3)));
        Object[][] rows = {
            {words.get("DIALOG_LEFTHANDED"), left ? "\u2713" : "\u2014", (Runnable) () -> left(!left)},
            {words.get("DIALOG_MASTERVOLUME"), LOUD[loud(sounds.effects())], (Runnable) () -> { float v = STEPS[(loud(sounds.effects()) + 1) % 4]; volume("effects", v); volume("voices", Math.min(1, v * 1.25f)); }},
            {words.get("DIALOG_MUSICVOLUME"), LOUD[loud(sounds.music())], (Runnable) () -> volume("music", STEPS[(loud(sounds.music()) + 1) % 4])},
            {words.get("DIALOG_VIDEODETAIL"), words.get(detail > 0.9 ? "DIALOG_DETAIL_03" : detail > 0.6 ? "DIALOG_DETAIL_02" : "DIALOG_DETAIL_01"),
                (Runnable) () -> detail = detail > 0.9 ? 0.5 : detail > 0.6 ? 1 : 0.75},
            {words.get("DIALOG_HELPCONTROLS"), words.get(help ? "DIALOG_ALLHELP" : "DIALOG_NOHELP"), (Runnable) () -> help = !help},
            {words.get("ROOM_CREATURE_SCROLL_ALIGNMENT", align), "", (Runnable) () -> { }},
        };
        int w = 430, h = 110 + rows.length * 46, x = 26, y = getHeight() / 2 - h / 2;
        BufferedImage paper = library.paper();
        if (paper != null) g.drawImage(paper, x, y, w, h, null); else { g.setColor(new Color(0xB98B4E)); g.fillRect(x, y, w, h); }
        g.setColor(new Color(0x3A2208));
        g.setFont(new java.awt.Font(java.awt.Font.SERIF, java.awt.Font.BOLD, 26));
        String t = words.get("ROOM_GAMEOPTIONS_TITLE");
        g.drawString(t, x + (w - g.getFontMetrics().stringWidth(t)) / 2, y + 46);
        g.setFont(new java.awt.Font(java.awt.Font.SERIF, java.awt.Font.BOLD, 18));
        for (int i = 0; i < rows.length; i++) {
            Rectangle r = new Rectangle(x + 22, y + 72 + i * 46, w - 44, 38);
            if (r.contains(mx, my)) { g.setColor(new Color(58, 34, 8, 45)); g.fillRoundRect(r.x, r.y, r.width, r.height, 8, 8); }
            g.setColor(new Color(0x3A2208));
            g.drawString((String) rows[i][0], r.x + 10, r.y + 25);
            String v = (String) rows[i][1];
            g.drawString(v, r.x + r.width - 10 - g.getFontMetrics().stringWidth(v), r.y + 25);
            buttons.add(new Object[] {r, rows[i][2]});
        }
    }

    private static final float[] STEPS = {0, 0.3f, 0.6f, 1};
    private static final String[] LOUD = {"\u2014", "\u25CF", "\u25CF\u25CF", "\u25CF\u25CF\u25CF"};

    private static int loud(float v) { return v < 0.05f ? 0 : v < 0.45f ? 1 : v < 0.9f ? 2 : 3; }

    private void volume(String what, float v) {
        library.setting(what, v, true);
        sounds.volumes(what.equals("music") ? v : sounds.music(), what.equals("effects") ? v : sounds.effects(), what.equals("voices") ? v : sounds.speech());
    }

    private JMenu soundMenu() {
        JMenu m = new JMenu("Sound");
        String[] names = {"Music", "Effects", "Voices"}, keys = {"music", "effects", "voices"};
        float[] now = {sounds.music(), sounds.effects(), sounds.speech()};
        for (int i = 0; i < 3; i++) {
            String k = keys[i];
            JMenu s = new JMenu(names[i]);
            radio(s, new String[] {"Off", "Quiet", "Medium", "Loud"}, loud(now[i]), n -> volume(k, STEPS[n]));
            m.add(s);
        }
        return m;
    }

    /** The two advisors: whichever a quest has called, or is speaking or pointing. */
    private String note = "";                      // what one of them has just said, where there is no story to say it in
    private float noted;
    private float quiet = 40;                      // seconds before the spirits speak of the worshippers again

    private void spirits(float dt) {
        scene.guides.clear();
        noted -= dt;
        if (stage == null) {                       // on lands whose story isn't here, they are heard but not seen
            String word = scene.miracles == null ? null : scene.miracles.word();
            if (word == null && power() != null) word = power().word();
            if (word != null && noted < 0 && words.has(word)) { note = words.said(word)[1]; noted = Math.max(3.5f, sounds.say(word) + 0.8f); }
            return;
        }
        String word = scene.miracles == null ? null : scene.miracles.word();
        if (word != null && !stage.telling()) stage.remark(word);
        word = power() == null ? null : power().word();
        if (word != null && !stage.telling()) stage.remark(word);
        int line = scene.morals.word();
        if (line > 0 && !stage.telling() && !picking) stage.remark(words.said(line)[2]);
        if ((quiet -= dt) < 0 && scene.villages != null && !picking && !stage.telling()) {
            quiet = 3;
            String news = scene.villages.news();
            if (news != null && stage.remark(news)) { scene.villages.told(); quiet = 150; }
        }
        chatter += dt;
        for (int i = 0; i < 2; i++) {
            Spirit s = spirits[i];
            if (s == null) continue;
            float[] talk = null;
            if (stage.talks(i + 1)) talk = stage.line().heard ? sounds.mouth() : new float[] {(float) Math.abs(Math.sin(chatter * 9) * Math.sin(chatter * 2.3)), 0.3f + 0.3f * (float) Math.sin(chatter * 5)};
            s.step(dt, stage.out(i + 1), talk, stage.points(i + 1) ? stage.pointer() : null, stage.spot(i + 1), cam, getWidth() / (float) Math.max(1, getHeight()));
            if (s.visible()) scene.guides.add(s.body);
        }
    }

    private static void shadowed(Graphics2D g, String s, int x, int y) {
        g.setColor(Color.BLACK);
        g.drawString(s, x + 1, y + 1);
        g.drawString(s, x + 2, y + 2);
        g.setColor(new Color(0xFFF3D6));
        g.drawString(s, x, y);
    }

    private void left(boolean l) {
        left = l;
        if (hand != null) hand.leftHanded(l);
    }

    private void letGo() {
        if (using) hand.release();
        using = false;
    }

    /** Nothing can stay in the hand through a scene, a door or a change of land. */
    private void empty() {
        if (scene != null && scene.leash != null && scene.leash.inHand()) scene.leash.drop();
        letGo();
        choosing = 0;
        if (hand != null) hand.clear();
    }

    private String lesson = "";                    // what the creature has just learnt
    private float lessonFor;

    /** The leash, and what there is to say about the creature on it. */
    private void leashed(float dt) {
        org.openisle.creature.Deeds.eye = new float[] {cam.x, cam.y, cam.z};
        org.openisle.world.Leash l = scene.leash;
        if (l != null && hand != null) {
            float[] p = hand.place();
            l.hand(p[0], p[1], p[2], pick());
            l.step(dt);
            hand.rope = l.inHand() ? l::drop : null;
        }
        lessonFor -= dt;
        Creature c = scene.creatures.isEmpty() ? null : scene.creatures.get(0);
        String n = c == null || lessonFor > 0 || !workings && library.setting("creaturehelp", 0) <= 0 ? null : c.deeds.news();
        if (n == null) for (Creature y : scene.creatures) if (y.master != null) { // what a young one has learnt has words of its own
            String m = y.deeds.news();
            if (m != null && m.startsWith("CREATURE_LESSON_LEARN_") && c != null && lessonFor <= 0 && (workings || library.setting("creaturehelp", 0) > 0)) n = m.replace("CREATURE_", "TYKE_");
        }
        if (n == null) return;
        if (n.startsWith("CREATURE_WONT") && stage != null && stage.remark(n)) return;
        lesson = words.get(n);
        lessonFor = 6;
    }

    /** Moves the hand to the mouse. */
    private void aim(float dt) {
        cam.update();
        if (scene.temple != null && !using && grab == null && !turning) {
            hand.update(new float[] {cam.x, cam.y, cam.z}, ray(), cam, Hand.Work.NONE, dt);
            if (atTemple()) hand.pointAt(new float[] {cam.x, cam.y, cam.z}, ray(), cam, templeAt - 12, dt);
            return;
        }
        hand.update(new float[] {cam.x, cam.y, cam.z}, cam.ray(mx, my, getWidth(), getHeight()), cam,
                grab != null ? Hand.Work.GRIP : turning || pivot != null || zooming ? Hand.Work.TURN : Hand.Work.NONE, dt);
    }

    private float[] pick() {
        if (terrain == null) return null;
        float[] d = cam.ray(mx, my, getWidth(), getHeight());
        return terrain.pick(cam.x, cam.y, cam.z, d[0], d[1], d[2]);
    }

    /** Moves the camera so the grabbed point stays under the cursor. */
    private void pull() {
        float[] d = cam.ray(mx, my, getWidth(), getHeight());
        if (d[1] > -0.03f || cam.y <= grab[1]) return;
        float t = (grab[1] - cam.y) / d[1];
        float dx = grab[0] - (cam.x + d[0] * t), dz = grab[2] - (cam.z + d[2] * t);
        float len = (float) Math.sqrt(dx * dx + dz * dz), k = len > 400 ? 400 / len : 1;
        cam.x += dx * k;
        cam.z += dz * k;
        scene.tally.add(Tally.DRAGGED, Math.min(400, len));
        settle();
    }

    // The original's other ways of getting about: both buttons to zoom, an edge of the screen to turn, twice to travel.
    private boolean zooming;
    private float[] pivot, fly;                    // turning about this; flying from here to there
    private float flown;

    private boolean edge(int x, int y) { int w = getWidth(), h = getHeight(), m = h / 24; return x < m || y < m || x > w - m || y > h - m; }

    /** The land in the middle of the view, or null. */
    private float[] middle() {
        cam.update();
        return terrain == null ? null : terrain.pick(cam.x, cam.y, cam.z, cam.fx, cam.fy, cam.fz);
    }

    private void closer(float by) {
        float[] p = pick();
        if (p == null) return;
        float k = Math.max(-0.6f, Math.min(0.6f, by));
        cam.x += (p[0] - cam.x) * k; cam.y += (p[1] - cam.y) * k; cam.z += (p[2] - cam.z) * k;
        settle();
    }

    private void orbit(float round, float over) {
        float dx = cam.x - pivot[0], dy = cam.y - pivot[1], dz = cam.z - pivot[2], d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        cam.yaw += round;
        cam.pitch = Math.max(-1.5f, Math.min(-0.08f, cam.pitch - over));
        cam.update();
        cam.x = pivot[0] - cam.fx * d; cam.y = pivot[1] - cam.fy * d; cam.z = pivot[2] - cam.fz * d;
        settle();
    }

    private void travel(float[] p) {
        if (p == null) return;
        cam.update();
        float d = 45;
        fly = new float[] {cam.x, cam.y, cam.z, p[0] - (float) Math.sin(cam.yaw) * d, p[1] + 24, p[2] - (float) Math.cos(cam.yaw) * d};
        flown = 0;
    }

    private void flying(float dt) {
        flown += dt / 1.2f;
        float k = Math.min(1, flown), s = k * k * (3 - 2 * k);
        cam.x = fly[0] + (fly[3] - fly[0]) * s; cam.y = fly[1] + (fly[4] - fly[1]) * s; cam.z = fly[2] + (fly[5] - fly[2]) * s;
        settle();
        if (k >= 1) fly = null;
    }

    /** Keeps the camera above ground and near the island. */
    private void settle() {
        cam.x = Math.max(terrain.minX - 3000, Math.min(terrain.maxX + 3000, cam.x));
        cam.z = Math.max(terrain.minZ - 3000, Math.min(terrain.maxZ + 3000, cam.z));
        cam.y = Math.min(5000, Math.max(cam.y, Math.max(Terrain.SEA, terrain.heightAt(cam.x, cam.z)) + 6));
    }

    private int pressed(Keys more, Keys less) { return (held(more) ? 1 : 0) - (held(less) ? 1 : 0); }
    private float sinceSave, saidAt;
    private String said = "";

    void tick() {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        if (opening != null) {
            opening.step(dt, getWidth(), getHeight());
            sounds.step();
            if (opening.over()) { opening = null; veil = 1; }
            if (window == null && frame.getJMenuBar().isVisible()) frame.getJMenuBar().setVisible(false);
            repaint();
            return;
        }
        if (film != null) {
            show(dt);
            ears.step(dt, cam, true, goodness, false);
            repaint();
            return;
        }
        boolean bar = welcome == null && !(telling && leading()) && !(stage != null && stage.menu());
        if (window == null && frame.getJMenuBar().isVisible() != bar) frame.getJMenuBar().setVisible(bar);
        if (picking && !leading() && scene.creatures.size() < 3) veil = 1.2f; // until the scene in the glade has begun
        if (passes <= 0 && veil > 0) veil = Math.max(0, veil - dt * 1.8f);
        if (inside) {
            ears.step(dt, cam, true, goodness, true);
            if (telling && stage != null) play(dt);
            if (!inside) return;
            temple.update(dt, pressed(Keys.FORWARD, Keys.BACKWARD), pressed(Keys.RIGHT, Keys.LEFT), pressed(Keys.UP, Keys.DOWN));
            Camera c = new Camera();
            temple.camera(c);
            float[] d = c.ray(mx, my, getWidth(), getHeight());
            temple.point(d);
            List<Instance> all = temple.visible();
            if (hand != null && !temple.moving()) all.add(hand.pointAt(new float[] {c.x, c.y, c.z}, d, c, temple.reach(), dt));
            canvas();
            int[] dots = image == null ? null : ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
            renderer.drawRoom(all, c, dots, wide, high);
            shown = true;
        } else if (terrain != null) {
            boolean led = leading() || passes > 0 || shut(), stopped = welcome != null && !early;
            float speed = led ? 0 : Math.max(60, cam.y - terrain.heightAt(cam.x, cam.z)) * dt;
            boolean tilt = held(Keys.TILT), zoom = held(Keys.ZOOM);
            int ahead = pressed(Keys.FORWARD, Keys.BACKWARD), across = pressed(Keys.RIGHT, Keys.LEFT);
            float round = led ? 0 : (pressed(Keys.TURN_RIGHT, Keys.TURN_LEFT) + (tilt ? across : 0)) * dt * 1.4f, over = led ? 0 : (pressed(Keys.UP, Keys.DOWN) + (tilt ? ahead : 0)) * dt;
            if (round != 0 || over != 0) { following = -1; cam.yaw += round; cam.pitch = Math.max(-1.5f, Math.min(1.2f, cam.pitch + over)); cam.update(); }
            if (zoom && ahead != 0 && !led) closer(ahead * dt * 1.5f);
            float f = tilt || zoom ? 0 : ahead * speed, r = tilt || zoom ? 0 : across * speed;
            if (!led && grab == null && !turning && pivot == null && library.setting("push", 0) > 0) { // the hand at an edge pushes the view along
                f += my < 3 ? speed : my > getHeight() - 4 ? -speed : 0;
                r += mx < 3 ? -speed : mx > getWidth() - 4 ? speed : 0;
            }
            if (f != 0 || r != 0) {
                following = -1;
                float sy = (float) Math.sin(cam.yaw), cy = (float) Math.cos(cam.yaw);
                cam.x += sy * f + cy * r;
                cam.z += cy * f - sy * r;
                settle();
            }
            if (!stopped && !shut() && !leading()) {
                scene.tally.step(scene, goodness, dt, fps, cam.pitch > 0.05f);
                scene.tally.put(Tally.COUNT, 113);
                if (stage != null) { long[] w = stage.worked(); scene.tally.add(Tally.ORDERS, w[0]); scene.tally.add(Tally.CODE, w[1]); }
                if (library.setting("autosave", 1) > 0 && (sinceSave += dt) > 300) { sinceSave = 0; store(99, words.get("DIALOG_AUTOSAVE")); }
            }
            if (!status.equals(said)) { said = status; saidAt = now(); } else if (!said.isEmpty() && now() - saidAt > 9) status = "";
            if (scene.villages != null) scene.villages.still = stage != null && (stage.telling() || stage.menu());
            if (moving && !stopped) for (int i = 0; i < pace; i++) scene.step(stage == null ? dt : dt * stage.speed());
            if (moving && !stopped && stage != null) play(Math.min(0.5f, dt * (stage.leading() ? 1 : pace)));
            follow();
            if (!stopped) ripen(dt);
            if (leading() || passes > 0) fly = null;
            if (fly != null) flying(dt);
            if (passes > 0) passing(dt);
            cam.update();
            ears.scenes = leading();
            ears.step(dt, cam, false, scene.morals.mood(), true);
            spirits(dt);
            marker = grab != null ? grab : turning ? null : pick();
            if (hand != null) aim(dt);
            leashed(stopped ? 0 : dt);
            drawing(dt);
            Instance h = scene.hand;
            float[] shown = stage == null ? null : stage.shown();
            if (shown != null && hand != null) {   // someone else has it, to show how
                cam.update();
                Hand.Work work = shown[2] == 0 ? Hand.Work.NONE : stage.lesson().equals("rotate") || stage.lesson().equals("pitch") ? Hand.Work.TURN : Hand.Work.GRIP;
                hand.update(new float[] {cam.x, cam.y, cam.z}, cam.ray(Math.round(shown[0] * getWidth()), Math.round(shown[1] * getHeight()), getWidth(), getHeight()), cam, work, dt);
            } else if (leading() || passes > 0 || shut()) scene.hand = null;      // not in the middle of a scene
            render((now - start) / 1e9f);
            scene.hand = h;
        }
        frames++;
        if (now - fpsFrom > 500_000_000L) {
            fps = (int) Math.round(frames * 1e9 / (now - fpsFrom));
            frames = 0;
            fpsFrom = now;
        }
        repaint();
    }

    private int wide, high;                        // how large the picture of the world is
    private boolean shown;                         // there has been one

    private void canvas() {
        double dots = window != null ? window.corner()[2] : getGraphicsConfiguration() == null ? 1 : getGraphicsConfiguration().getDefaultTransform().getScaleX(); // Windows may draw everything larger
        dots = Math.max(1, dots * ease);
        int w = Math.max(16, (int) Math.round(getWidth() * detail * dots)), h = Math.max(16, (int) Math.round(getHeight() * detail * dots));
        wide = w;
        high = h;
        if (window != null && view == Renderer.View.GROUND) { image = null; return; } // it goes straight to the window
        if (image == null || image.getWidth() != w || image.getHeight() != h) image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    }

    /** On screens with very fine dots: how many of them are used, so that it stays smooth on slower computers. */
    private double ease = 1;
    private float work;
    private int judged;

    private void render(float time) {
        canvas();
        long from = System.nanoTime();
        int w = wide, h = high;
        int[] dots = image == null ? null : ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        renderer.draw(scene, showThings, cam, dots, w, h, view, lighting, hand == null ? marker : null, time);
        shown = true;
        work += ((System.nanoTime() - from) / 1e6f - work) * 0.1f;
        if (++judged < 45) return;
        judged = 0;
        if (work > 34) ease = Math.max(0.4, ease - 0.15); else if (work < 15) ease = Math.min(1, ease + 0.1);
    }

    private void veil(Graphics2D g) {
        if (veil <= 0) return;
        g.setColor(new Color(0, 0, 0, Math.round(Math.min(1, veil) * 255)));
        g.fillRect(0, 0, getWidth(), getHeight());
    }

    @Override protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        if (film != null) {
            int w = getWidth(), h = getHeight(), tall = Math.min(h, w * film.height / film.width), across = tall * film.width / film.height;
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setColor(Color.BLACK);
            g.fillRect(0, 0, w, h);
            g.drawImage(still, (w - across) / 2, (h - tall) / 2, across, tall, null);
            return;
        }
        if (opening != null) { opening.draw(g, getWidth(), getHeight(), library.font()); return; }
        scenery(g);
        if (panel() == null) return;
        org.openisle.start.Panel up = panel();
        if (up == question) question.draw(g, getWidth(), getHeight()); else if (up == skins) skins.draw(g, getWidth(), getHeight()); else if (up == tools) tools.draw(g, getWidth(), getHeight()); else if (up == welcome) welcome.draw(g, getWidth(), getHeight()); else menu.draw(g, getWidth(), getHeight());
        if (pointer != null) g.drawImage(pointer, mx - 3, my - 3, getHeight() / 32, getHeight() / 32, null);
        else { g.setColor(Color.WHITE); g.fillPolygon(new int[] {mx, mx, mx + 11}, new int[] {my, my + 17, my + 12}, 3); }
    }

    /** The world, and what is written over it. */
    private void scenery(Graphics2D g) {
        if (image == null && shown) ((org.openisle.render.JmeBrush) g).world();
        else if (image != null) {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(image, 0, 0, getWidth(), getHeight(), null);
        }
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        if (inside) { indoors(g); veil(g); if (telling && stage != null) drama(g); return; }
        if (stage != null && stage.scope() != null) scope.draw(g, getWidth(), getHeight(), stage.scope(), library.texture("cannon"));
        if (stage != null) {
            drama(g);
            if (stage.menu()) { veil(g); return; }
            if (stage.wide()) return;
        }
        if (passes > 0 || welcome != null) { veil(g); return; }
        int y = 22;
        if (workings || !status.isEmpty()) text(g, status.isEmpty() ? fps + " fps" + (card.isEmpty() ? "" : "   " + card) : status, y);
        if (help) for (String s : new String[] {
                "Left drag: grab the land and pull   Twice: go there", "Left drag from an edge of the screen: turn around the middle   Right drag on empty ground: look around", "Wheel, or both buttons and pull: zoom to the hand",
                "Right-click a person, animal, tree or rock: pick up; again to put down, or flick as you let go to throw", "Hold right on a village store: take food or wood; the longer, the more", "Hold right on a village's totem and move up or down: how many go to worship; tap it to change them over",
                "Hold right on a creature: move slowly to stroke, fast to slap",
                words.get("ACTIONS_LEASH") + ": " + Keys.name(Keys.LEASH.now(), words::get) + ", or right-click a hoop by the pen and then the creature   Right-click the ground or a thing: go there, use it   Twice on a thing: tie it there   Shake: let go",
                "Miracles: right-click an icon on a stone hand, or draw a clockwise spiral and then the miracle's shape, no button held",
                "Cast it with the right button   A spiral makes it stronger   Shake the hand to put it back   Tap a glowing bubble to break it",
                words.get("ACTIONS_ZOOMTO_CITADEL") + ": " + Keys.name(Keys.TEMPLE.now(), words::get) + "   Go inside: right-click it, or press Enter",
                "Escape: the game's menu, where Options and then Controls shows every key", "Click a scroll: start its challenge   Space: skip what is being said", "P: pause   " + Keys.name(Keys.HELP.now(), words::get) + ": hide this help" + (window == null ? "" : "   Alt+Enter: whole screen   F10: other maps and tools")}) text(g, s, y += 18);
        beliefs(g);
        if (workings) mindPanel(g);
        if (workings && choosing == 0 && !armed()) villagePanel(g);
        charmPanel(g);
        veil(g);
        if (marker != null && workings) text(g, String.format("x %.0f   height %.1f   z %.0f", marker[0], marker[1], marker[2]), getHeight() - 12);
        if (marker != null && library.setting("tips", 0) > 0) { String t = near().trim(); if (!t.isEmpty() && !t.matches("(creature:|tree ).*")) print(g, t, mx + 40, my + 24, 18, 0xFFFFFF, 1); }
        if (details) ages(g);
    }

    // ---- influence and belief

    private org.openisle.world.Influence power() { return scene == null || scene.villages == null ? null : scene.villages.influence; }

    private org.openisle.world.Villages.Village rested; // the village whose centre the hand is resting on
    private float restedAt;

    /** Where on the screen a place in the world is, and how far away; or null if it is behind. */
    private float[] onScreen(float x, float y, float z) {
        x -= cam.x; y -= cam.y; z -= cam.z;
        float deep = x * cam.fx + y * cam.fy + z * cam.fz, k = getHeight() / 2f / (float) Math.tan(cam.fov / 2) / deep;
        return deep < 1 ? null : new float[] {getWidth() / 2f + (x * cam.rx + z * cam.rz) * k, getHeight() / 2f - (x * cam.ux + y * cam.uy + z * cam.uz) * k, deep};
    }

    private void print(Graphics2D g, String s, float x, float y, float size, int colour, float a) {
        org.openisle.format.GameFont f = library.font();
        if (f != null) { x -= f.width(s, size) / 2; f.draw(g, s, x + 1.5f, y + 1.5f, size, new Color(0, 0, 0, Math.round(a * 200))); f.draw(g, s, x, y, size, new Color(colour >> 16 & 255, colour >> 8 & 255, colour & 255, Math.round(a * 255))); return; }
        g.setFont(new java.awt.Font(java.awt.Font.SERIF, java.awt.Font.BOLD, Math.round(size)));
        g.setColor(new Color(colour >> 16 & 255, colour >> 8 & 255, colour & 255, Math.round(a * 255)));
        g.drawString(s, x - g.getFontMetrics().stringWidth(s) / 2f, y + size);
        g.setFont(getFont());
    }

    /** The Trials' clock. Its size, places, colours and blinking colon are openblack's findings (IsleCountdownClock, GPL-3.0). */
    private void countdown(Graphics2D g, int at, float seconds) {
        org.openisle.format.GameFont f = library.font();
        if (f == null || at > 7) return;
        float size = getWidth() * 0.05f, wide = 0;
        for (char c = '0'; c <= '9'; c++) wide = Math.max(wide, f.width("" + c, size) / size);
        int n = Math.abs(Math.round(seconds * 100)), colour = seconds < 10 ? 0xFF0000 : seconds < 15 ? 0xFFFF00 : seconds < 20 ? 0x00FF00 : 0xFFFFFF;
        String s = String.format("%02d%c%02d.%02d", n / 6000, n % 100 >= 50 ? ' ' : ':', n / 100 % 60, n % 100);
        float all = wide * size * 6.5f, x = at < 3 ? 2 : at < 5 ? getWidth() - all - 2 : (getWidth() - all) / 2, y = at == 2 || at == 4 || at == 7 ? getHeight() - size - 2 : at == 5 ? (getHeight() - size) / 2 : 2;
        for (int i = 0; i < s.length(); i++) {
            float z = i < 5 ? size : size * 0.66f, cell = wide * z * (i == 2 || i == 5 ? 0.5f : 1);
            if (i == 5) y += z * 0.35f;
            if (s.charAt(i) != ' ') print(g, "" + s.charAt(i), x + cell / 2, y, z, colour, 1);
            x += cell;
        }
    }

    /** Numbers over people who have been impressed; what a village still needs; and the cross over a hand with no power left. */
    private void beliefs(Graphics2D g) {
        if (stage != null && stage.clockAt() > 0 && !leading()) countdown(g, stage.clockAt(), stage.clock());
        if (stage == null && noted > 0) print(g, note, getWidth() / 2f, getHeight() - 84, 24, 0xFFF3D6, Math.min(1, noted * 2));
        for (Creature c : scene.creatures) {       // as much as it has learnt so far, by the bulb over its head
            float[] i = c.deeds.idea(), p = i == null ? null : onScreen(i[1], i[2], i[3]);
            if (p != null && p[2] < 400) { float size = Math.max(15, Math.min(40, 700 / p[2])); print(g, Math.round(i[0] * 100) + "%", p[0], p[1] - size * 1.25f, size, 0xFFFFFF, 1); }
        }
        if (lessonFor > 0 && (stage == null || stage.line() == null)) print(g, lesson, getWidth() / 2f, getHeight() - 118, 24, 0xFFF3D6, Math.min(1, lessonFor * 2));
        org.openisle.world.Influence f = power();
        if (f == null) return;
        for (org.openisle.world.Influence.Mark m : f.marks) {
            float[] p = m.age < 0 ? null : onScreen(m.x, m.y, m.z);
            if (p == null || p[2] > 420) continue;
            print(g, m.text, p[0], p[1], Math.max(13, Math.min(34, 1500 / p[2])), 0xFFE27A, Math.max(0, Math.min(1, 2.6f - m.age)));
        }
        org.openisle.world.Villages.Village v = null;
        if (hand != null && marker != null && hand.held() == null) for (org.openisle.world.Villages.Village w : scene.villages.all) if (w.centre != null && !w.centre.hidden && Math.hypot(w.centre.x - marker[0], w.centre.z - marker[2]) < 13) v = w;
        if (v != rested) { rested = v; restedAt = now(); }
        if (v != null && now() - restedAt > 2) {    // the game's own two seconds
            float[] p = onScreen(v.centre.x, v.centre.y + 15, v.centre.z);
            float left = Math.max(0, f.needed(v) - f.mine(v)) * org.openisle.world.Influence.SHOWN;
            if (p != null) print(g, v.yours() ? words.get("TOOLTIP_111").replaceAll("%[0-9.]*f", "" + Math.round(f.mine(v) * org.openisle.world.Influence.SHOWN)) : words.get("TOOLTIP_110").replaceAll("%[0-9.]*f", "" + Math.max(1, Math.round(left))), p[0], p[1], 26, 0xFFFFFF, 1);
        }
        if (hand != null && f.spent() && scene.hand != null && !leading() && (stage == null || stage.fighting() == null)) {
            float[] p = onScreen(scene.hand.x, scene.hand.y, scene.hand.z);
            int r = getHeight() / 34;
            Object smooth = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
            java.awt.Stroke was = g.getStroke();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setStroke(new java.awt.BasicStroke(r / 3f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            g.setColor(new Color(215, 25, 20, 220));
            g.drawLine(mx - r, my - r, mx + r, my + r);
            g.drawLine(mx - r, my + r, mx + r, my - r);
            g.setStroke(was);
            if (smooth != null) g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, smooth);
        }
    }

    // ---- miracles

    private int choosing;                          // 1 = miracles, -1 = the creature's; 0 = nothing being chosen
    private float chosenFor, still_;               // how long the choice has been open; since the hand last moved
    private final List<float[]> sketch = new ArrayList<>(); // where the mouse has been, and when
    private float[] inked;                         // the last place the glowing line reached

    /** Whether there is a miracle in the hand. */
    private boolean armed() { return scene != null && scene.miracles != null && scene.miracles.held() != null; }

    private float now() { return (System.nanoTime() - start) / 1e9f; }

    /** Notes where the hand goes, in case it is drawing something. */
    private void sketch() {
        if (scene == null || scene.miracles == null || inside || shut() || leading() || passes > 0 || picking || hand == null || hand.held() != null || using || turning || grab != null) { sketch.clear(); return; }
        float[] q = sketch.isEmpty() ? null : sketch.get(sketch.size() - 1);
        if (q != null && Math.hypot(q[0] - mx, q[1] - my) < 4) return;
        sketch.add(new float[] {mx, my, now()});
        still_ = 0;
        if (choosing != 0) return;
        while (!sketch.isEmpty() && sketch.get(0)[2] < now() - 2.6f) sketch.remove(0);
        int s = org.openisle.hand.Gestures.spiral(sketch);
        if (s == 0) return;
        if (armed()) {                             // drawn with a miracle in the hand, it asks for the stronger kind
            if (s > 0 && scene.miracles.strengthen()) { ears.recognised(); gleam(); } else sketch.clear();
            return;
        }
        gleam();
        if (scene.miracles.offered().isEmpty()) { ears.recognised(); return; } // as on the first land: nothing to choose from
        open(s);
    }

    /** Everything drawn just now lights up. */
    private void gleam() {
        count(Tally.GESTURES);
        for (float[] p : sketch) ink(p[0], p[1]);
        sketch.clear();
        inked = null;
    }

    private void open(int which) {
        if (scene == null || scene.miracles == null) return;
        choosing = which;
        chosenFor = still_ = 0;
        sketch.clear();
        inked = null;
        if (which != 0) ears.recognised();
    }

    /** A glowing line on the land, with sparks rising from it. */
    private void ink(float px, float py) {
        float[] d = cam.ray(px, py, getWidth(), getHeight()), g = terrain.pick(cam.x, cam.y, cam.z, d[0], d[1], d[2]);
        if (g == null) { inked = null; return; }
        g[1] = Math.max(g[1], Terrain.SEA) + 0.3f;
        float far = (float) Math.sqrt((g[0] - cam.x) * (g[0] - cam.x) + (g[1] - cam.y) * (g[1] - cam.y) + (g[2] - cam.z) * (g[2] - cam.z)), w = Math.max(0.12f, far * 0.013f);
        if (inked != null && Math.hypot(inked[0] - g[0], inked[2] - g[2]) < far) {
            scene.sparks.line(inked[0], inked[1], inked[2], g[0], g[1], g[2], w, 1.9f, 0xFF7A35, 0.75f).bright();
            for (int i = 0; i < 3; i++) { float t = (float) Math.random(); scene.sparks.add(org.openisle.world.Sparks.Kind.DOT, inked[0] + (g[0] - inked[0]) * t, g[1], inked[2] + (g[2] - inked[2]) * t, w * 0.35f, 1.1f, 0xFFC27A, 0.9f).moving(0, far * 0.03f * (0.5f + (float) Math.random()), 0).bright(); }
        }
        inked = g;
    }

    /** While a shape is being drawn: the line glows, and when the hand rests it is read. */
    private void drawing(float dt) {
        if (scene.miracles == null || choosing == 0) return;
        chosenFor += dt;
        still_ += dt;
        for (int i = Math.max(0, inkedTo); i < sketch.size(); i++) ink(sketch.get(i)[0], sketch.get(i)[1]);
        inkedTo = sketch.size();
        if (still_ > 0.38f && sketch.size() > 7) {
            String name = org.openisle.hand.Gestures.read(sketch);
            sketch.clear();
            inkedTo = 0;
            inked = null;
            if ("AGAIN".equals(name)) { ears.recognised(); choosing = 0; again(); return; }
            for (Spell s : choices()) if (s.base.equals(name)) { ears.recognised(); invoke(s); return; }
        } else if (still_ > 0.38f) { sketch.clear(); inkedTo = 0; inked = null; }
        if (chosenFor > 14) choosing = 0;
    }
    private int inkedTo;

    private List<Spell> choices() {
        List<Spell> l = new ArrayList<>();
        for (Spell s : scene.miracles.offered()) if (s.creature() == (choosing < 0)) l.add(s);
        return l;
    }

    private void invoke(Spell s) {
        choosing = 0;
        scene.miracles.begin(s);
    }

    private void again() { if (scene != null && scene.miracles != null && scene.miracles.last() != null) scene.miracles.begin(scene.miracles.book().get(scene.miracles.last().base)); }

    /** What the game calls it. */
    private String title(Spell s) {
        String[] names = {"FOOD", "52", "FOOD_PU1", "81", "WOOD", "53", "NATURE", "54", "STORM", "82", "STORM_PU1", "83", "STORM_PU2", "84", "SHIELD", "56", "PHYSICAL_SHIELD", "57", "HEAL", "58", "HEAL_PU1", "79", "FIRE", "59", "FIRE_PU1", "74", "FIRE_PU2", "91",
            "LIGHTNING_BOLT", "60", "LIGHTNING_BOLT_PU1", "75", "LIGHTNING_BOLT_PU2", "76", "BEAM_EXPLOSION", "61", "BEAM_EXPLOSION_PU1", "77", "BEAM_EXPLOSION_PU2", "77", "WATER", "62", "WATER_PU1", "78", "FLYING_FLOCK", "63", "GROUND_FLOCK", "64", "TELEPORT", "85",
            "CREATURE_SPELL_FREEZE", "65", "CREATURE_SPELL_INVISIBLE", "66", "CREATURE_SPELL_SMALL", "67", "CREATURE_SPELL_BIG", "68", "CREATURE_SPELL_ITCHY", "69", "CREATURE_SPELL_COMPASSION", "70", "CREATURE_SPELL_ANGRY", "71", "CREATURE_SPELL_STRONG", "72",
            "CREATURE_SPELL_WEAK", "73", "CREATURE_SPELL_ANTI_SPELL", "161", "CREATURE_SPELL_FAST", "162"};
        for (int i = 0; i < names.length; i += 2) if (names[i].equals(s.name)) return words.get("TOOLTIP_" + names[i + 1]).trim();
        return s.name;
    }

    /** The game's own instructions for it. */
    private String advice(Spell s) {
        String b = s.base.equals("FLYING_FLOCK") ? "FLOCK_FLYING_SPELL" : s.base.equals("GROUND_FLOCK") ? "FLOCK_GROUND_SPELL" : s.base + "_SPELL";
        String k = s.base.equals("FIRE") ? "NEW_HAND_11" : s.base.equals("LIGHTNING_BOLT") ? "NEW_HAND_17" : "QUESTION_" + b + "_02";
        return words.has(k) ? words.get(k) : "";
    }

    /** What the game says of the miracle in the hand; and, in the corner, the icons to choose from, each over its shape. */
    private void charmPanel(Graphics2D g) {
        if (scene == null || scene.miracles == null) return;
        org.openisle.world.Miracles m = scene.miracles;
        Spell s = m.held() != null ? m.held() : m.charging();
        List<Spell> l = new ArrayList<>();
        if (s != null && choosing == 0) {
            if (workings) {
            g.setFont(new java.awt.Font(java.awt.Font.SERIF, java.awt.Font.BOLD, 18));
            String t = m.held() == null ? title(s) + "   " + percent("TOOLTIP_122", m.charged()) : advice(s);
            shadowed(g, t, (getWidth() - g.getFontMetrics().stringWidth(t)) / 2, getHeight() - (stage != null && stage.line() != null ? 170 : 40));
            g.setFont(getFont());
            }
            Spell up = m.held() == null || m.fuel() < 1 ? null : m.stronger(s);
            if (up != null) l.add(up);             // power-ups show once the miracle is in the hand
        }
        if (choosing != 0) l = choices();
        if (l.isEmpty()) return;
        Object smooth = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        java.awt.Stroke was = g.getStroke();
        int size = 84, row = 132, across = Math.max(1, Math.min(l.size(), (getWidth() - 40) / size)), rows = (l.size() + across - 1) / across;
        for (int i = 0; i < l.size(); i++) {
            Spell p = l.get(i);
            int x = getWidth() - 14 - size * (Math.min(across, l.size() - i / across * across) - i % across), y = getHeight() - 34 - row * (rows - i / across);
            g.drawImage(symbol(p), x, y, size, size, null);
            float[][] q = choosing == 0 ? org.openisle.hand.Gestures.line("SPIRAL") : org.openisle.hand.Gestures.line(p.base);
            if (q == null) continue;
            java.awt.geom.Path2D line = new java.awt.geom.Path2D.Float();
            for (int k = 0; k < q.length; k++) { float a = x + size / 2f + q[k][0] * 38, b = y + size + 22 + q[k][1] * 38; if (k == 0) line.moveTo(a, b); else line.lineTo(a, b); }
            g.setStroke(new java.awt.BasicStroke(8, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            g.setColor(new Color(255, 110, 45, 90));
            g.draw(line);
            g.setStroke(new java.awt.BasicStroke(3, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            g.setColor(new Color(0xFFC27A));
            g.draw(line);
        }
        g.setStroke(was);
        if (smooth != null) g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, smooth);
    }

    private final java.util.Map<String, BufferedImage> symbols = new java.util.HashMap<>();
    private final Renderer easel = new SoftwareRenderer(); // its own, as the size is another

    /** A picture of a miracle's icon, in its bubble. */
    private BufferedImage symbol(Spell s) {
        return symbols.computeIfAbsent(s.base, b -> {
            int n = 168;
            Placement at = new Placement(org.openisle.format.MapScript.Kind.OBJECT, "", "", 0, 0);
            at.yaw = 0.5f;
            Model body = scene.miracles.body(s);
            Instance i = new Instance(body, at, 0, 1);
            Camera c = new Camera();
            float far = Math.max(1.6f, body.height * 0.6f + body.radius * 0.5f) * 1.75f;
            c.fov = 0.8f;
            c.pitch = -0.2f;
            c.update();
            c.x = -c.fx * far; c.y = body.height * 0.5f - c.fy * far; c.z = -c.fz * far;
            BufferedImage im = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB), out = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
            int[] px = ((DataBufferInt) im.getRaster().getDataBuffer()).getData();
            easel.drawRoom(java.util.Collections.singletonList(i), c, px, n, n);
            for (int k = 0; k < px.length; k++) if ((px[k] & 0xFFFFFF) != 0) {
                int c0 = px[k] & 0xFFFFFF, most = Math.max(c0 >> 16, Math.max(c0 >> 8 & 255, c0 & 255));
                out.setRGB(k % n, k / n, b.equals("TELEPORT") ? most << 24 | 0xF4F0FF : c0 | 0xFF000000); // light has no dark parts
            }
            byte[] sheet = b.equals("FIRE") ? scene.sparks.flames : b.equals("WATER") ? scene.sparks.shapes : null;
            if (sheet != null) for (int k = 0; k < 11; k++) {  // a little cluster of the game's flames, or of its smoke
                int cell = b.equals("FIRE") ? k * 7 % 64 : 16 + k % 16, w = 92, x0 = (int) (n / 2 - w / 2 + 26 * Math.sin(k * 2.4)), y0 = (int) (n / 2 - w / 2 + 26 * Math.cos(k * 2.4));
                for (int y = 0; y < w; y++) for (int x = 0; x < w; x++) {
                    int v = sheet[(cell / 8 * 32 + y * 32 / w) * 256 + cell % 8 * 32 + x * 32 / w] & 255, o = out.getRGB(x0 + x, y0 + y), oa = o >>> 24, a = v * 3 / 4;
                    if (a < 4) continue;
                    int col = b.equals("FIRE") ? v > 150 ? 0xFFE68A : 0xFF8A2A : 0xD2DDF6, all = Math.min(255, a + oa * (255 - a) / 255), rgb = 0;
                    for (int e = 0; e < 24; e += 8) rgb |= Math.min(255, ((col >> e & 255) * a + (o >> e & 255) * oa * (255 - a) / 255) / Math.max(1, all)) << e;
                    out.setRGB(x0 + x, y0 + y, all << 24 | rgb);
                }
            }
            return out;
        });
    }

    private JMenu charmMenu() {
        JMenu m = new JMenu("Miracles");
                JMenu plain = new JMenu("Try one, without prayer power"), beasts = new JMenu("Try one on the creature");
        for (Spell s : scene.miracles.book().values()) {
            JMenuItem it = new JMenuItem(title(s) + (s.name.equals("BEAM_EXPLOSION_PU2") ? " 2" : ""));
            it.addActionListener(e -> { if (!leading() && !inside && scene.miracles != null) scene.miracles.take(s, null, 1); });
            (s.creature() ? beasts : plain).add(it);
        }
        m.add(plain);
        m.add(beasts);
        return m;
    }

    private JMenu handMenu() {
        JMenu m = new JMenu("Hand");
        radio(m, new String[] {"Right hand", "Left hand"}, left ? 1 : 0, i -> { library.setting("lefthand", i, true); left(i == 1); });
        m.addSeparator();
        radio(m, new String[] {"Good", "Neutral", "Evil"}, goodness > 0 ? 0 : goodness < 0 ? 2 : 1, i -> goodness(1 - i));
        return m;
    }

    private JMenu creatureMenu() {
        JMenu m = new JMenu("Creature");
        JMenuItem w = new JMenuItem("Watch it");
        w.addActionListener(e -> { if (!picking) watch(0); });
        m.add(w);
        JMenu other = new JMenu("Change it for");
        Species mine = library.chosen();
        String[] kinds = new String[Species.values().length];
        for (int i = 0; i < kinds.length; i++) kinds[i] = Species.values()[i].title;
        radio(other, kinds, mine == null ? -1 : mine.ordinal(), i -> change(Species.values()[i]));
        m.add(other);
        m.addSeparator();
        String[][] looks = {{"Good", "Neutral", "Evil"}, {"Fat", "Medium build", "Thin"}, {"Strong", "Average strength", "Weak"}};
        for (int k = 0; k < 3; k++) {
            int kind = k;
            JMenu s = new JMenu(new String[] {"Alignment", "Build", "Strength"}[k]);
            for (int i = 0; i < 3; i++) {
                float v = 1 - i;
                JMenuItem it = new JMenuItem(looks[k][i]);
                it.addActionListener(e -> {
                    Creature c = watched();
                    if (c != null) c.look(kind == 0 ? v : c.goodness(), kind == 1 ? v : c.fatness(), kind == 2 ? v : c.strength());
                });
                s.add(it);
            }
            m.add(s);
        }
        JMenu size = new JMenu("Size");
        for (int metres : new int[] {4, 7, 14, 28}) {
            JMenuItem it = new JMenuItem(metres + " m");
            it.addActionListener(e -> { if (watched() != null) { watched().grow(metres); distance = metres * 3.4f; } });
            size.add(it);
        }
        m.add(size);
        m.addSeparator();
        JMenuItem forget = new JMenuItem("Forget everything it was taught");
        forget.addActionListener(e -> { if (watched() != null) watched().opinions.forget(); });
        m.add(forget);
        JMenu speed = new JMenu("Time");
        radio(speed, new String[] {"Normal", "5x", "20x"}, pace == 1 ? 0 : pace == 5 ? 1 : 2, i -> pace = new int[] {1, 5, 20}[i]);
        m.add(speed);
        return m;
    }

    /** The creature being watched, or the first one; null if there are none. */
    private Creature watched() {
        if (scene == null || scene.creatures.isEmpty()) return null;
        return scene.creatures.get(following >= 0 && following < scene.creatures.size() ? following : 0);
    }

    private void watch(int n) {
        if (scene == null || n >= scene.creatures.size()) return;
        if (following < 0) { cam.pitch = -0.3f; distance = scene.creatures.get(n).height() * 3.4f; }
        following = n;
    }

    private void follow() {
        if (following < 0 || following >= scene.creatures.size()) return;
        Creature c = scene.creatures.get(following);
        cam.update();
        cam.x = c.body.x - cam.fx * distance;
        cam.y = c.body.y + c.height() * 0.55f - cam.fy * distance;
        cam.z = c.body.z - cam.fz * distance;
        settle();
    }

    /** What the watched creature feels and is doing. */
    private void mindPanel(Graphics2D g) {
        Creature c = hand != null && hand.touched() != null ? hand.touched() : watched();
        if (c == null || following < 0 && (hand == null || hand.touched() == null)) return;
        List<String> taught = c.opinions.strongest(5);
        boolean lesson = !c.lesson().isEmpty();
        int w = 268, x = getWidth() - w - 12, y = 12;
        g.setColor(new Color(0, 0, 0, 150));
        List<Desire> felt = new ArrayList<>(java.util.Arrays.asList(Desire.values()));
        felt.removeIf(d -> c.mind.level(d) < 0.03f && d != c.desire());
        felt.sort((a, b) -> Float.compare(c.mind.level(b) / Math.max(0.01f, c.mind.trigger(b)), c.mind.level(a) / Math.max(0.01f, c.mind.trigger(a))));
        while (felt.size() > 8) felt.remove(8);
        g.fillRoundRect(x, y, w, 66 + felt.size() * 20 + (lesson ? 22 : 0) + (taught.isEmpty() ? 0 : 24 + taught.size() * 17), 10, 10);
        g.setColor(Color.WHITE);
        g.drawString(c == watched() && !players.now.creature.isEmpty() ? players.now.creature : c.species.title, x + 12, y + 20);
        g.drawString(c.action() + (c.about().isEmpty() ? "" : ": " + c.about()), x + 12, y + 38);
        g.setColor(new Color(0xCFD8DC));
        g.drawString(c.desire() == null ? "content" : "because of " + c.desire().title, x + 12, y + 55);
        int row = y + 66;
        for (Desire d : felt) {
            g.setColor(d == c.desire() ? new Color(0xFFD54F) : new Color(0xCFD8DC));
            g.drawString(d.title, x + 12, row + 11);
            g.setColor(new Color(255, 255, 255, 50));
            g.fillRect(x + 120, row + 2, 136, 9);
            g.setColor(c.mind.level(d) >= c.mind.trigger(d) ? new Color(0xFF8A65) : new Color(0x81C784));
            g.fillRect(x + 120, row + 2, Math.round(136 * c.mind.level(d)), 9);
            g.setColor(Color.WHITE);               // where it starts to act on this
            g.fillRect(x + 120 + Math.round(136 * c.mind.trigger(d)), row, 1, 13);
            row += 20;
        }
        if (lesson) {
            g.setColor(c.lesson().startsWith("good") ? new Color(0xA5D6A7) : c.lesson().startsWith("bad") ? new Color(0xEF9A9A) : new Color(0xCFD8DC));
            g.drawString(c.lesson(), x + 12, row + 13);
            row += 22;
        }
        if (taught.isEmpty()) return;
        g.setColor(Color.WHITE);
        g.drawString("What you have taught it", x + 12, row + 13);
        row += 18;
        for (String s : taught) {
            g.setColor(s.contains("-") && s.endsWith("%") && s.lastIndexOf('-') > s.lastIndexOf(' ') ? new Color(0xEF9A9A) : new Color(0xA5D6A7));
            g.drawString(s, x + 12, row + 13);
            row += 17;
        }
    }

    private static String count(float v) { return String.format("%,d", Math.round(Math.abs(v))); }

    /** What a village has and wants, while the hand is over its store or its centre. */
    private void villagePanel(Graphics2D g) {
        if (scene == null || scene.villages == null || hand == null || marker == null) return;
        org.openisle.world.Villages.Village v = scene.villages.of(hand.over());
        if (v == null) for (org.openisle.world.Villages.Village w : scene.villages.all) for (Instance i : new Instance[] {w.store, w.centre}) if (i != null && Math.hypot(i.x - marker[0], i.z - marker[2]) < 13) v = w;
        org.openisle.world.Villages.Village slid = hand.pulling() != null ? hand.pulling() : scene.villages.totem(hand.over());
        if (slid != null) v = slid;
        org.openisle.world.Shrine site = v != null ? null : scene.villages.shrine(marker[0], marker[2]);
        if (site != null) { worshipPanel(g, site); return; }
        if (v == null) return;
        String[] wants = {"HOME", "EXPAND", "FOOD", "REST", "WOOD"};
        int w = 330, x = getWidth() - w - 12, y = getHeight() - 262;
        g.setColor(new Color(20, 14, 8, 190));
        g.fillRoundRect(x, y, w, 228, 12, 12);
        java.awt.Font plain = getFont();
        g.setFont(new java.awt.Font(java.awt.Font.SERIF, java.awt.Font.BOLD, 17));
        g.setColor(new Color(0xFFD98A));
        g.drawString("Food " + count(v.food) + "    Wood " + count(v.wood), x + 14, y + 26);
        g.setFont(plain);
        g.setColor(new Color(0xFFF3D6));
        g.drawString(v.size() + " people, " + v.homes() + " homes" + (v.building() ? ", one more being built" : ""), x + 14, y + 46);
        for (int i = 0; i < wants.length; i++) {
            int r = y + 66 + i * 26;
            g.setColor(new Color(0xFFF3D6));
            g.drawString(words.get("QUESTION_TOWN_CENTRE_STATS_" + wants[i] + "_01").replace("$p", Math.round(v.needs[i] * 100) + "%"), x + 14, r + 4);
            g.setColor(new Color(255, 255, 255, 45));
            g.fillRect(x + 14, r + 9, w - 28, 5);
            g.setColor(new Color(0xFF8A65));
            g.fillRect(x + 14, r + 9, Math.round((w - 28) * v.needs[i]), 5);
        }
        bar(g, percent("TOOLTIP_121", v.level) + (v.shrine() == null ? "" : v.shrine().done ? "  (" + v.worshippers() + " of " + v.grown() + ")" : "  (the worship site is being built)"), v.level, x, y + 66 + wants.length * 26, w, 0xFFD98A);
    }

    private void bar(Graphics2D g, String s, float full, int x, int r, int w, int colour) {
        g.setColor(new Color(0xFFF3D6));
        g.drawString(s, x + 14, r + 4);
        g.setColor(new Color(255, 255, 255, 45));
        g.fillRect(x + 14, r + 9, w - 28, 5);
        g.setColor(new Color(colour));
        g.fillRect(x + 14, r + 9, Math.round((w - 28) * Math.min(1, full)), 5);
    }

    /** One of the game's labels with a number in it. */
    private String percent(String key, float v) { return words.get(key).replaceAll("%[0-9.]*f", Integer.toString(Math.round(v * (words.get(key).contains("%%") ? 100 : 1)))).replace("%%", "%"); }

    /** What a worship site has and lacks. */
    private void worshipPanel(Graphics2D g, org.openisle.world.Shrine s) {
        int w = 330, x = getWidth() - w - 12, y = getHeight() - 188;
        g.setColor(new Color(20, 14, 8, 190));
        g.fillRoundRect(x, y, w, 154, 12, 12);
        java.awt.Font plain = getFont();
        g.setFont(new java.awt.Font(java.awt.Font.SERIF, java.awt.Font.BOLD, 17));
        g.setColor(new Color(0xFFD98A));
        g.drawString(words.get("TITLE_114") + "    Food " + count(s.food), x + 14, y + 26);
        g.setFont(plain);
        g.setColor(new Color(0xFFF3D6));
        g.drawString(s.people() + " worshippers, " + s.dancing() + " dancing" + (s.hiding() > 0 ? ", " + s.hiding() + " hiding" : ""), x + 14, y + 48);
        g.drawString(percent("TOOLTIP_119", s.stored) + "   (+" + Math.round(s.power) + " a second)", x + 14, y + 68);
        bar(g, "Hunger", s.hunger, x, y + 88, w, 0xFF8A65);
        bar(g, "Tiredness", s.weary, x, y + 114, w, 0xFF8A65);
    }

    /** Name of the object closest to the hand, within the ring. */
    private String near() {
        org.openisle.world.Leash rope = scene.leash;
        if (rope != null && hand != null && hand.held() == null) {
            float[] o = {cam.x, cam.y, cam.z}, d = ray();
            org.openisle.world.Leash.Kind k = rope.over(o, d);
            if (k != null) return "   " + words.get(k == org.openisle.world.Leash.Kind.AGGRESSION ? "TOOLTIP_86" : k == org.openisle.world.Leash.Kind.COMPASSION ? "TOOLTIP_87" : "TOOLTIP_88");
            if (rope.inHand() && hand.overCreature() != null) return "   " + words.get(rope.creature() == null ? "TOOLTIP_50" : "TOOLTIP_49");
            if (rope.grabbed(o, d)) return "   " + words.get("TOOLTIP_16");
        }
        Instance load = hand == null || scene.villages == null ? null : hand.held() != null ? hand.held() : hand.over();
        if (load != null && org.openisle.world.Villages.stored(load)) return "   " + words.get("QUESTION_POT_INFO_" + (load.placement.key.equals("FOOD") ? "STORAGE_PIT_FOOD_PILE_01" : "WOOD_PILE_01"));
        Spell charm = load == null || scene.miracles == null ? null : scene.miracles.icon(load);
        if (charm != null) return "   " + title(charm) + (load.placement.command.endsWith("ICON") ? "   " + percent("TOOLTIP_119", charm.cost) : "");
        if (load != null && load.placement.command.equals("CREATE_TOTEM")) return "   " + words.get("TOOLTIP_143") + ": " + words.get("QUESTION_ABODE_INFO_TOTEM_02");
        if (load != null && scene.villages.amount(load) != 0) return "   " + words.get("QUESTION_POT_INFO_" + (scene.villages.amount(load) > 0 ? "FOOD" : "WOOD") + "_PILE_01") + " " + count(scene.villages.amount(load));
        String best = stage == null ? "" : stage.over(new float[] {cam.x, cam.y, cam.z}, ray());
        if (!best.isEmpty()) return "   " + (best.startsWith("TOOLTIP") ? words.get(best) : best);
        if (atTemple()) return "   " + words.get("TOOLTIP_11");
        float d = 12 * 12;
        if (showThings) {
            for (Instance i : scene.instances) {
                if (i.hidden || i.placement.command.matches("CREATE_(SPELL_.*|TOOL|SHRINE|STORED|HEAP|FIELD)")) continue;
                float dx = i.x - marker[0], dz = i.z - marker[2], q = dx * dx + dz * dz;
                if (q < d) { d = q; best = i.placement.label() + (i.pose.clip() == null ? "" : " (" + i.pose.clip().name + ")"); }
            }
            for (Placement p : scene.unknown) {
                float dx = p.x - marker[0], dz = p.z - marker[2], q = dx * dx + dz * dz;
                if (q < d) { d = q; best = p.label(); }
            }
        }
        return "   " + best;
    }

    /** How old and how well the people nearby are. */
    private void ages(Graphics2D g) {
        if (scene.villages == null) return;
        for (Instance i : scene.instances) {
            if (i.hidden || i.placement.kind != org.openisle.format.MapScript.Kind.VILLAGER) continue;
            float[] p = onScreen(i.x, i.y + i.model.height * i.scale + 0.8f, i.z);
            if (p == null || p[2] > 90) continue;
            float size = Math.max(11, Math.min(22, 700 / p[2]));
            print(g, String.format(java.util.Locale.ROOT, "A:%d L:%.2f F:%.2f", (int) scene.villages.age(i), i.health, scene.villages.fed(i)), p[0], p[1] - size, size, 0xFFF3D6, 1); // as the game has it
        }
    }

    private static void text(Graphics2D g, String s, int y) {
        g.setColor(Color.BLACK);
        g.drawString(s, 13, y + 1);
        g.setColor(Color.WHITE);
        g.drawString(s, 12, y);
    }
}
