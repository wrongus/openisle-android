package org.openisle.script;

import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.openisle.creature.Creature;
import org.openisle.creature.Species;
import org.openisle.format.AnimationArchive.Clip;
import org.openisle.format.GameText;
import org.openisle.format.HandDemo;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ObjectInfo;
import org.openisle.format.ScriptArchive;
import org.openisle.format.ScriptArchive.Script;
import org.openisle.format.Viewpoints.Track;
import org.openisle.render.Camera;
import org.openisle.script.Machine.Task;
import org.openisle.world.Scene;
import org.openisle.world.Scene.Instance;
import org.openisle.world.Terrain;

/**
 * Where quests happen: carries out what the game's scripts ask for. The meaning of each numbered request was worked
 * out from how the scripts use it (see docs/SCRIPT_FORMAT.md); sounds, weather and music are still silent.
 */
public final class Stage implements Machine.Natives {
    /** What a stage needs from the rest of the program. */
    public interface Host {
        Camera camera();
        /** Tyke, as he was when he went back into his egg, or new; null if his files are missing. */
        default Creature young(float x, float z) { return creature(Species.CHICKEN, x, z); }
        /** Whether he may come to the lands of the story; and that he has been raised, so that from now on he may. */
        default boolean young() { return true; }
        default void raised() { }
        /** One of the game's files of zones, such as a race track, or null. */
        default byte[] zones(String file) { return null; }
        Model model(int id);
        /** One of the game's numbered camera positions: where to stand, what to look at; null if missing. */
        float[] viewpoint(int number);
        /** Someone new on the map, by the kind of person map scripts call them; null if they can't be made. */
        Instance person(String kind, float x, float z);
        /** A creature standing on the land, not yet the player's; null if its files are missing. */
        Creature creature(Species s, float x, float z);
        /** The player's creature and another change bodies. */
        default void exchange(Creature mine, Creature other) { }
        /** Another god's temple, put up here; or null. */
        default Instance temple(float x, float z) { return null; }
        /** The Brotherhood's band. */
        default Model band() { return null; }
        /** Whether the world is to be heard. */
        default void world(boolean on) { }
        /** The player's own creature, brought here; null if there is none. */
        Creature own(float x, float z);
        /** The player has chosen. */
        void chosen(Creature c);
        /** The world as the camera sees it now, for the Challenge Room. */
        BufferedImage picture();
        /** Speaks a line by its name in the game's text. Returns its length in seconds, or 0 if it has no recording. */
        float say(String key);
        void hush();
        /** Music and sounds by the numbers scripts use; music 0 is none. */
        void music(int number);
        /** The music that people and things carry about with them, the first to be heard first, and how far off each is. */
        /** Whether the left mouse button is down, or the right one. */
        default boolean button(boolean left) { return false; }
        default void carried(int[] numbers, float[] distances) { }
        void sound(int number, int bank, float[] at); // null = heard everywhere
        /** Speaks a line over whoever else is talking. Returns its length, or 0 if it has no recording. */
        float call(String key);
        /** A loose model or movement among the game's files; null if missing. */
        Model figure(String file);
        Clip movement(String file);
        /** One of the game's numbered paths, or null. */
        Track track(int number);
        /** One of the recorded lessons in using the hand, or null. */
        HandDemo lesson(String name);
        /** Shows a film over everything, and says when it is over. */
        void film(String file, Runnable after);
        /** Whether the player is in their temple. */
        boolean inside();
        /** One of the map scripts' numbered rocks and carvings, new on the land; null if it can't be made. */
        Instance rock(int type, float x, float z, float yaw);
        /** The body of anything map scripts could put on the land; null if there is none. */
        default Model body(Placement p) { return null; }
        default ObjectInfo info() { return null; }
        /** A numbered text: who says it, the words, and its name; and the number of one by its name. */
        default String[] words(int number) { return new String[] {"", "", ""}; }
        default int number(String key) { return 0; }
    }

    static final class Thing {
        Instance body;                             // null for places, timers and the like
        Creature creature;
        Puppet puppet;
        float x, y, z, until, sink;                // seconds left of going into the ground
        float[] values = new float[64];
        boolean highlight, clicked, twice, seen, gone, board;
        void click(double now) { clicked = true; seen = false; pressed = now; }
        double pressed;                            // when it was clicked: scripts look only now and then
        float[] glow;                              // the size, number and colour of the rings of light it sends up
        int tune;                                  // the music it carries with it
        int score = -1;                            // what is on it, for a board
        int scroll = SCROLL;
        Flock flock;
        int town = -1;
        String owner;                              // the quest whose scroll it is
        String sign;                               // what is written on it, for a signpost
        Model plain;                               // its everyday body, while it has a finer one
        org.openisle.world.Influence.Patch patch;  // the power it gives round it
        org.openisle.world.Effects.Effect look;    // the game's own effect, for one of those
        float[] flung;                             // where it is being sent, and how long that takes yet
        Thing glint;                               // what it makes sparkle, for a sparkle
        Thing beam;                                // and what it reaches across to
        boolean village;                           // a village, to belong to
        boolean spell;                             // a miracle that is ready in the hand
        float homeX, homeZ;                        // the village it belongs to, or 0
        double touch, began;                       // until when a script wants to know of clicks on it; when a timer was set
        List<Instance> pieces;                     // of a race track
        boolean brittle;                           // can be knocked off where it stands
        Creature charmed;                          // whoever a script's own miracle is at work on, and which it is
        String charm;
        float spent = -1;                          // when a sparkle is over, or -1 for never
        boolean carried;                           // the player has moved it since a script last took charge of it
    }

    /** People who go about together; or a dance, whose people stand in a ring. */
    private static final class Flock {
        final List<Thing> members = new ArrayList<>();
        final Map<Thing, float[]> places = new IdentityHashMap<>(); // where each one keeps, from the middle
        Thing leader;
        float x, z, least = 1, most = 4;
        boolean dance, building;
    }

    /** Something being said. */
    public static final class Line {
        public String speaker, text;
        String key;
        /** Whether it is being heard as well as read. */
        public boolean heard;
        public float left;
    }

    private static final int SCROLL = 402;         // the gold scroll in AllMeshes.h; the next is the same one in use
    private static final float TURN = 0.1f;

    private final Host host;
    private final Scene scene;
    private final GameText text;
    private final Machine machine;
    public final Journal journal;
    final Map<Integer, Thing> things = new HashMap<>();
    private final Map<Object, Integer> numbers = new IdentityHashMap<>();
    private int next = 1;
    private double clock;
    private float turn;

    private final Deque<Line> lines = new ArrayDeque<>();
    private Line said;                             // the one being said now
    private boolean goodOut, evilOut;              // which spirits a script has called
    private int pointing;                          // which of them is pointing: 1 good, 2 evil
    private final Quests quests;
    private Task speaking;                         // whose turn it is to talk
    private boolean control, wide;
    private float[] from = new float[6], to = new float[6], look = new float[6];
    private float[] moved = new float[2], length = new float[2]; // for the camera's place and what it looks at
    private final Thing[] after = new Thing[2];     // what the camera goes along with, and what it watches
    private boolean led;                           // a script has the camera
    private float aim;
    private int mine;                              // the player's creature
    private float lift;                            // how far the camera is raised above where it was told to be
    private float fade, fadeTo, fadeRate;
    private int fadeColour;
    private float[] pointer;

    public Stage(Host host, Scene scene, ScriptArchive archive, GameText text, Journal journal) {
        this.host = host;
        this.scene = scene;
        this.text = text;
        this.journal = journal;
        machine = new Machine(archive, this, Stage::known);
        quests = new Quests(this, scene, host);
    }

    /** Scripts whose every request is understood. The rest are passed over. */
    private static boolean known(Script s) {
        return s.source.equals("CreatureIsleIntro.txt") || Quests.known(s.name, s.source) || s.name.equals(MENU) || s.name.equals("CustomIntroCamera") || s.name.equals("CustomGetInput") || s.source.equals("LostBrother.txt") || s.name.equals("ChallengeHighlightNotify") || s.name.equals("ZoomReminder")
                || s.source.equals("FollowUs.txt") || s.source.equals("CitadelGuide.txt") || s.source.equals("HandDemos.txt") || s.source.equals("ChooseYourCreature.txt") || s.source.equals("TheSculptor.txt") || s.source.equals("ProtectGateKeys.txt") || s.name.equals("DidYouKnow") || s.name.equals("PlaceInitialLand1DYKS")
                || s.name.equals("CreaturesInGlade") || s.name.equals("CreaturesPlayVarietyOfAnims") || s.name.equals("SetupLand1");
    }

    // ---- starting and stopping

    private static final String MENU = "CustomBlackAndWhiteIntroMenu";
    private boolean menu, dived;                   // this is the scene behind the start menu; it is being left

    /** The scene behind the start menu: the player's creature, a dusk sky, and a camera that waits. */
    public boolean intro() {
        menu = machine.start(MENU) != null;
        fade = 1;                                  // it opens on black
        return menu;
    }
    /** Whether the menu itself should be showing by now. */
    public boolean ready() { return menu && !dived && machine.get("StartGame") == 2; }
    /** Off to a new game: the scene ends by itself. */
    public void go(boolean isle, int begin) {
        dived = true;
        machine.set("LoadCreatureIsle", isle ? 1 : 0);
        machine.set("IsKeepingOldCreature", begin >= 2 ? 1 : 0);
        machine.set("StartGame", 1);
    }
    /** Whether the scene has gone dark and the new game can be loaded. */
    public boolean gone() { return dived && fade >= 1 && fadeRate == 0; }
    public boolean menu() { return menu; }
    /** How many orders and lines of the scripts have been run since this was last asked. */
    public long[] worked() { long[] w = {machine.orders, machine.lines}; machine.orders = machine.lines = 0; return w; }

    private float lens = 85, lensFrom = 85, lensTo = 85, lensTime, lensDone;
    /** How wide the view is from side to side, in degrees, or 0 to leave it alone. */
    public float lens() { return menu || greeting() ? lens : 0; }
    /** The original's view from top to bottom on the screens of its day, for the scenes made with it in mind. */
    public static final float TALL = 1.2f;
    private float[] window;
    /** The part of the screen that isn't black, as left, top, width and height from 0 to 1; or null. */
    public float[] window() { return window; }
    private float[] frameFrom, frameTo;
    private float frameTime, frameDone;
    /** The black closes in, or draws back, over some seconds. */
    private void frame(float[] to, float seconds) {
        frameFrom = window == null ? new float[] {0, 0, 1, 1} : window;
        frameTo = to;
        frameTime = Math.max(0.01f, seconds);
        frameDone = 0;
    }

    /** Words written across the picture, as scripts ask for them. */
    public static final class Title { public String text; public float x, y, wide, high, size, alpha; public int colour; int number; float in; }
    public final List<Title> titles = new ArrayList<>();
    private int ink = 0xFFFFFF;
    private float fades = -1;

    private void titles(float dt) {
        for (Title t : titles) t.alpha = fades > 0 ? Math.max(0, t.alpha - dt / fades) : Math.min(1, t.alpha + dt / Math.max(0.05f, t.in));
        if (fades > 0) { titles.removeIf(t -> t.alpha <= 0); if (titles.isEmpty()) fades = -1; }
        if (frameTo == null) return;
        float k = Math.min(1, (frameDone += dt) / frameTime);
        window = new float[4];
        for (int i = 0; i < 4; i++) window[i] = frameFrom[i] + (frameTo[i] - frameFrom[i]) * k;
        if (k < 1) return;
        if (window[2] >= 1 && window[3] >= 1) window = null;
        frameTo = null;
    }

    private static final String GREETING = "GreetingsFromTheBrotherHood";
    /** Whether the Brotherhood is introducing itself. */
    private boolean greeting() { return onIsle && machine.running(GREETING) && machine.get("KCGreetinsCompleted") == 0 && greeted; }
    private boolean onIsle, greeted, met;
    /** They have met already. */
    public void known() { met = true; machine.set("KCGreetinsCompleted", 1); }
    private boolean bowling, bowled;
    /** They have won the bowling already, and may play it for fun. */
    public void bowled() { bowled = true; }
    private float[] mark;
    /** Where the player's symbol hangs, or null. */
    public float[] mark() { return mark; }

    /** Sets out what the first land's own set-up script asks for, including where the sister's house is. */
    public void prepare() {
        machine.set("NotifyDistance", 150);
        machine.start("SetupLand1");
        machine.turn();
        machine.turn();
        Thing house = things.get((int) machine.get("LostBrotherHouse"));
        Instance stone = house == null || house.body == null ? null : nearest(8, 49, house.body.x, house.body.z, 20);
        if (stone != null) machine.set("GateKey1", number(stone));
    }

    // ---- the three stones that open the gates

    private static final String GATES = "ChooseYourCreature";
    private static final String[] PROGRESS = {"GateKey1Present", "GateKey2Present", "GateKey3Present", "GateKeysAllPresent", "QuarryRockPresent", "QuarryRockDeleted",
        "CreatureRetrieveFinished", "HighlightQuarryRockActive"};
    private static final int LAST_STONE = 51;      // the one the sculptor carves
    private Instance plinth, gate;
    private final List<Instance> stack = new ArrayList<>();
    private float sunk, opening = -1;              // stones' worth; seconds since the gates began to open
    private boolean struck;

    /** The keeper of the gates asks for three stones. Returns false if the scripts can't do it. */
    public boolean gates(Map<String, Float> before, boolean brotherDone) {
        float x = before.getOrDefault("stone x", 0f), z = before.getOrDefault("stone z", 0f);
        if (x != 0) {
            Instance i = host.rock(LAST_STONE, x, z, before.getOrDefault("stone yaw", 0f));
            if (i != null) machine.set("GateKey3", number(i));
        }
        for (String s : PROGRESS) if (before.containsKey(s)) machine.set(s, before.get(s));
        machine.set("ProtectGateKeysFlag", 1);
        if (!machine.running("ProtectGateKeys")) machine.start("ProtectGateKeys");
        if (machine.start(GATES) == null) return false;
        if (before.isEmpty()) return true;
        // It has all been said before: straight on to where the player had got to.
        machine.set("HighlightGateKey2Active", 0);
        hurry = true;
        for (int i = 0; i < 9000 && (machine.get("HighlightGateKey2Active") == 0 || control); i++) {
            for (Thing t : things.values()) if (t.highlight && t.sign == null && !t.gone && Math.hypot(t.x - 1779.63, t.z - 2805.83) < 5) t.click(clock);
            step(0.1f);
        }
        hurry = false;
        fade = fadeRate = fadeTo = 0;
        led = false;
        boolean second = machine.get("GateKey2Present") == 1, first = machine.get("GateKey1Present") == 1;
        if (second && !brotherDone) machine.start("LostBrother");
        if (brotherDone) { Thing k = things.get((int) machine.get("GateKey1")); if (k != null && k.body != null) k.body.fixed = false; }
        if (second && first && machine.get("CreatureRetrieveFinished") == 0) machine.start("TheSculptor");
        return true;
    }

    /** How far the player has got with it, for a saved game; empty if it hasn't begun. */
    public Map<String, Float> progress() {
        Map<String, Float> m = new java.util.LinkedHashMap<>();
        if (oldCreature >= 0) m.put("old creature", (float) oldCreature);
        quests.trials.keep(machine, m);
        if (!machine.running(GATES) || machine.get("HighlightGateKey2Active") == 0) return m;
        for (String s : PROGRESS) m.put(s, machine.get(s));
        Thing k = things.get((int) machine.get("GateKey3"));
        if (k != null && k.body != null && !k.gone) { m.put("stone x", k.body.x); m.put("stone z", k.body.z); m.put("stone yaw", k.body.yaw); }
        return m;
    }

    private Instance feature(String name) {
        for (Instance i : scene.instances) if (i.placement.command.equals("CREATE_ANIMATED_STATIC") && i.placement.key.equals(name)) return i;
        return null;
    }

    /** The gates stand open: they were opened before. */
    public void opened() {
        gate = feature("Norse Gate");
        opening = 1000;
    }

    /** Whether it is one of the carved stones. */
    private static boolean carved(Instance i) { return i.placement.command.equals("CREATE_MOBILE_STATIC") && (i.placement.type == 49 || i.placement.type == 51 || i.placement.type == 52); }

    private void stones(float dt) {
        if (plinth == null) plinth = feature("Gate Stone Plinth");
        if (plinth != null) {
            for (Instance i : scene.instances) {
                if (i.hidden || stack.contains(i) || !carved(i) || i.held && !scene.flights.has(i)) continue;
                if (Math.hypot(i.x - plinth.x, i.z - plinth.z) > 5) continue;
                scene.flights.stop(i);             // caught in the frame
                i.fixed = true;
                i.yaw = plinth.yaw;
                i.upright();
                stack.add(i);
            }
            stack.removeIf(i -> i.hidden);
            sunk += Math.max(-dt * 0.6f, Math.min(dt * 0.6f, stack.size() - sunk));
            Clip c = scene.life == null ? null : scene.life.clip(plinth, "GATE_TOTEM_PLINTHE");
            float low = c == null ? 0 : c.seconds * 0.99f * Math.min(1, sunk / 3);
            if (c != null) plinth.pose.hold(c, low);
            float y = plinth.y + (5.9f - 5.6f * Math.min(1, sunk / 3)) * plinth.scale;
            for (Instance i : stack) {
                i.x = plinth.x;
                i.z = plinth.z;
                i.y = y;
                i.place();
                y += i.model.height * i.scale * 0.97f;
            }
        }
        if (opening >= 0 && gate != null) {
            opening += dt;
            Clip c = scene.life == null ? null : scene.life.clip(gate, "NORS_GATE");
            if (c != null) gate.pose.hold(c, Math.min(c.seconds * 0.99f, opening));
        }
    }

    /** Which stones the plinth has: 1, 2 and 4 for the first, second and third, once they have settled. */
    private int held(Thing where) {
        if (Math.abs(sunk - stack.size()) >= 0.05f) return settled; // still sinking: nothing has changed yet
        int v = 0;
        for (Instance i : stack) v |= i.placement.type == 49 ? 1 : i.placement.type == 52 ? 2 : 4;
        return settled = v;
    }
    private int settled;

    /** Things that should catch the eye, as x, y, z and size. */
    public List<float[]> glints() {
        List<float[]> l = new ArrayList<>();
        for (Thing t : things.values()) if (t.glint != null && !t.gone && exists(t.glint) && t.glint.body != null) {
            Instance b = t.glint.body;
            l.add(new float[] {b.x, b.y, b.z, b.model.height * b.scale});
        }
        return l;
    }

    // ---- the opening story

    private String telling = "";                   // which part of it is being told
    private boolean hurry, held;                   // hurrying through it; waiting for a film
    private final List<Thing> goers = new ArrayList<>(); // on their way home

    /** The family on the beach, and all that follows. Returns false if the scripts can't do it. */
    public boolean open() {
        if (machine.start("FollowUs") == null) return false;
        telling = "FollowUs";
        fade = 1;
        fadeColour = 0;
        if (scene.temple != null) { scene.temple.hidden = true; built = 0; }
        entry = false;
        return true;
    }

    /** Whether the opening is still going on. */
    public boolean telling() { return !telling.isEmpty(); }
    /** Whether the player may go into their temple yet. */
    public boolean entry() { return entry && (built < 0 || built >= 1); }
    private boolean entry = true;

    /** Straight on to the next time the player has something to do. */
    public void hurry() {
        if (!control || held) return;
        hurry = true;
        host.hush();
        lines.clear();
        for (int i = 0; i < 9000 && control; i++) step(0.1f);
        hurry = false;
        float s = 0.4f;
        if (fade > 0) { fadeTo = 0; fadeRate = 1 / s; }
    }

    private void tell(float dt) {
        if (!machine.running(telling)) {
            telling = telling.equals("FollowUs") && machine.start("CitadelGuide") != null ? "CitadelGuide" : "";
            if (telling.isEmpty()) { built(1); entry = true; built = -1; arm(null); }
        }
        if (dawn < dawnTime) {
            dawn = Math.min(dawnTime, dawn + dt);
            scene.hour = dawnFrom + (dawnTo - dawnFrom) * dawn / dawnTime;
        }
        reach(dt);
        raise(dt);
    }

    private float dawn, dawnTime, dawnFrom, dawnTo;
    private final java.util.LinkedList<Thing> players = new java.util.LinkedList<>(); // whoever music comes from, the latest first, as openblack has it (Sound/GameMusic, GPL-3.0)

    private void carry() {
        players.removeIf(t -> t.gone);
        Camera c = host.camera();
        int[] n = new int[players.size()];
        float[] far = new float[n.length];
        int k = 0;
        for (Thing t : players) {
            float[] p = where(t);
            n[k] = t.tune;
            far[k++] = (float) Math.sqrt((p[0] - c.x) * (p[0] - c.x) + (p[1] - c.y) * (p[1] - c.y) + (p[2] - c.z) * (p[2] - c.z));
        }
        host.carried(n, far);
    }

    /** Heights near the family's beach, and at sea, in scripts are from a lower shore than the one that was shipped. */
    private float[] shore(float[] p) {
        if (telling.isEmpty() || p[1] > 40) return p;
        for (Thing t : things.values()) if (t.puppet != null && !t.gone && Math.hypot(t.body.x - p[0], t.body.z - p[2]) < 0.35) return p;
        double d = Math.hypot(p[0] - 1496, p[2] - 2095);
        float lift = d < 40 ? 1.84f * (float) Math.max(0, Math.min(1, (26 - d) / 13)) : d < 400 && scene.terrain.heightAt(p[0], p[2]) < Terrain.SEA ? Terrain.SEA : 0;
        return new float[] {p[0], p[1] + lift, p[2]};
    }

    // The temple going up: only as much of it is there as has been built.
    private float built = -1;                      // -1: not our concern
    private Model whole, part;

    private void built(float b) {
        Instance t = scene.temple;
        if (t == null || built < 0) return;
        built = Math.max(0, Math.min(1, b));
        if (t.model != part) whole = t.model;      // it has changed to suit the player
        if (built >= 1) { t.model = whole; part = null; return; }
        t.model = part = whole.upTo(built);
    }

    private float raised, wood;
    private Thing crew;
    /** Builders raise it bit by bit; how fast is our own guess. */
    private void raise(float dt) {
        if (built < 0 || built >= 1 || scene.temple == null || scene.temple.hidden) return;
        for (Thing t : things.values()) if (t.flock != null && t.flock.building && !t.gone) raised += dt * (t == crew ? 0.0075f : 0.003f) * Math.max(0.3f, Math.min(1, t.flock.members.size() / 8f));
        if ((wood -= dt) < 0) {                    // a tree left beside them is wood to build with
            wood = 1;
            for (Instance i : scene.instances) if (i.placement.kind == Kind.TREE && !i.hidden && !i.held && Math.hypot(i.x - scene.temple.x, i.z - scene.temple.z) < 40 && Math.hypot(i.x - i.placement.x, i.z - i.placement.z) > 5) { i.hidden = true; raised += 0.06f; }
            if (scene.villages != null) raised += scene.villages.use(scene.temple.x, scene.temple.z, 35) * 0.00009f;
        }
        if (raised >= 0.01f) { built(built + raised); raised = 0; }
        if (built >= 1 && crew != null) { disband(crew); crew = null; }
    }

    // The hand that comes down out of the sky for the boy.
    private static final int THUMB = 21, FINGER = 10; // the last bone of each
    private static final float CENTIMETRE = 0.01f, LOW = 1.9f, HANG = 1.4f, OPENS = 1.75f; // seconds into putting him down
    private Instance arm;
    private Thing caught;
    private int reaching;                          // 1 on its way down, 2 picking up, 3 with him, 4 putting down
    private float reached;
    private float[] spot;
    private Clip pick, put;

    private float pause;                           // scripts wait this long, for something of ours to finish

    private void arm(Instance i) {
        if (arm != null) scene.instances.remove(arm);
        arm = i;
        if (i != null) scene.instances.add(i);
        if (i == null) { reaching = 0; if (caught != null) caught.puppet.carried = false; caught = null; }
    }

    private static final float[] SAFE = {1494.9f, 2093}; // where the script has him lie

    private Thing boy() { return things.get(son); }
    private int son;

    /** 2: it is on its way; 4: it puts him down; 5: it goes. */
    private void reach(int what) {
        Thing b = boy();
        if (what == 2) {
            Model m = host.figure("Data/Misc/hand_intro.l3d");
            pick = host.movement("Data/Misc/hand_intro2.anm");
            put = host.movement("Data/Misc/hand_intro.anm");
            if (m == null || pick == null || put == null || b == null || b.body == null) return;
            Instance i = new Instance(m, new Placement(Kind.OBJECT, "CREATE_ARM", "", b.body.x, b.body.z), 0, 1);
            i.scale = CENTIMETRE;
            i.scripted = i.fixed = true;
            arm(i);
            caught = b;
            spot = new float[] {b.body.x, Terrain.SEA, b.body.z};
            arm.yaw = 0.9f;                        // from the north-east, like the path it comes by
            arm.pose.play(pick, 0);
            reaching = 1;
            reached = 0;
        } else if (what == 4 && arm != null) {
            reaching = 4;
            reached = 0;
            b.puppet.carried = true;
            arm.yaw = (float) Math.atan2(-(SAFE[0] - 1416.3f), SAFE[1] - 2053.5f); // along the line from the sea to the beach
            arm.pose.set(put);
            arm.pose.advance(OPENS);               // so that he is over the right spot when it lets go
            arm.x = arm.y = arm.z = 0;
            arm.place();
            float[] g = grip();
            if (g == null) g = new float[3];
            spot = new float[] {SAFE[0] - g[0], scene.terrain.heightAt(SAFE[0], SAFE[1]) - g[1], SAFE[1] - g[2]};
            arm.pose.set(put);
            pause = put.seconds;
        }         else if (what == 5) arm(null);
    }

    private void reach(float dt) {
        if (arm == null) return;
        reached += dt;
        arm.pose.advance(dt);
        float x = spot[0], y = spot[1], z = spot[2];
        if (reaching == 1) {
            arm.pose.set(pick);                    // open, as it is before it closes
            Track t = host.track(23);
            float k = reached / 6.7f;
            if (t == null || k >= 1) { reaching = 2; reached = 0; }
            else {
                float[] p = t.at(k * 0.87f);       // most of the way along, it passes over him
                float s = Math.max(0, (k - 0.75f) * 4);
                s = s * s * (3 - 2 * s);
                x = p[0] + (x - p[0]) * s; y = p[1] + (y - p[1]) * s; z = p[2] + (z - p[2]) * s;
            }
        } else if (reaching == 2 && reached >= pick.seconds) { reaching = 3; reached = 0; }
        else if (reaching == 3) y += reached * reached * 6;
        arm.x = x; arm.y = y - (reaching < 4 ? LOW : 0); arm.z = z;
        arm.place();
        if (reaching == 4 && reached >= OPENS && caught != null) {
            caught.puppet.carried = false;
            caught.puppet.act(scene.life.clip(caught.body, 337), -1);
            caught = null;
        }
        if (caught == null || reaching != 3 && reaching != 4 || arm.model.parts.isEmpty()) return;
        float[] g = grip();
        if (g == null) return;
        Instance b = caught.body;
        caught.puppet.carried = true;
        b.x = g[0];
        b.y = Math.max(scene.terrain.heightAt(g[0], g[2]), g[1]);
        b.z = g[2];
        b.place();
    }

    /** Between its thumb and its fingers. */
    private float[] grip() {
        int[] parents = arm.model.bones();
        float[] w = parents == null ? null : arm.pose.bones(parents);
        if (w == null) return null;
        float[] c = new float[3];
        for (int k = 0; k < 3; k++) c[k] = (w[THUMB * 12 + 9 + k] + w[FINGER * 12 + 9 + k]) / 2 * arm.scale;
        float[] m = arm.m;
        return new float[] {arm.x + c[0] * m[0] + c[1] * m[3] + c[2] * m[6], arm.y + c[0] * m[1] + c[1] * m[4] + c[2] * m[7] - HANG, arm.z + c[0] * m[2] + c[1] * m[5] + c[2] * m[8]};
    }

    // The recorded lessons.
    private HandDemo lesson;
    private int frame, cues;
    private float shown;
    private boolean moving, acting;
    private String shownName = "";

    private void lesson(int number) {
        shownName = number == 48 ? "drag" : number == 0 ? "rotate" : number == 7 ? "pitch" : number == 53 ? "zoom" : number == 13 ? "givewood" : "";
        lesson = shownName.isEmpty() || hurry ? null : host.lesson(shownName);
        frame = cues = 0;
        shown = 0;
        moving = acting = false;
    }

    /** Where the hand is being shown, from 0 to 1 across and down, and whether it is holding: 1 the land, 2 something else; null if no lesson is on. */
    public float[] shown() { return lesson == null || !led ? null : new float[] {lesson.x[frame], lesson.y[frame], moving ? 1 : acting ? 2 : 0}; }
    /** The lesson's name, for telling a turn from a pull. */
    public String lesson() { return lesson == null ? "" : shownName; }

    private void teach(float dt) {
        if (lesson == null) return;
        if (cues > 0) dt = 0;                      // it waits until what is being said about this part has been said
        shown += dt;
        while (frame + 1 < lesson.time.length && lesson.time[frame + 1] <= shown) {
            frame++;
            int e = lesson.event[frame];
            if (e == HandDemo.MOVE || e == HandDemo.MOVED) moving = e == HandDemo.MOVE;
            if (e == HandDemo.ACT || e == HandDemo.ACTED) acting = e == HandDemo.ACT;
            if (lesson.cue[frame]) { cues++; shown = lesson.time[frame]; break; }
        }
        float[] v = lesson.view[frame], n = lesson.view[Math.min(lesson.time.length - 1, frame + 1)];
        float gap = lesson.time[Math.min(lesson.time.length - 1, frame + 1)] - lesson.time[frame], k = gap <= 0 ? 0 : Math.max(0, Math.min(1, (shown - lesson.time[frame]) / gap));
        length[0] = length[1] = 0;
        for (int i = 0; i < 6; i++) look[i] = v[i] + (n[i] - v[i]) * k;
    }

    // ---- crowds

    private Thing person(Instance i) {
        Thing t = things.get(number(i));
        if (t.puppet == null) t.puppet = new Puppet(scene, i);
        t.gone = false;
        goers.remove(t);
        return t;
    }

    /** Someone who lives in a village, or belongs to a crowd; 0 if there is nobody. */
    private int anyone(Thing from) {
        if (from.flock != null) return from.flock.members.isEmpty() ? 0 : number(from.flock.members.get((int) (Math.random() * from.flock.members.size())).body);
        List<Instance> all = new ArrayList<>();
        for (Instance i : scene.instances) {
            if (i.placement.kind != Kind.VILLAGER || i.hidden || i.held || i.health <= 0 || i.scripted) continue;
            if (from == NOTHING || Math.hypot(i.x - from.x, i.z - from.z) < 260) all.add(i);
        }
        if (all.isEmpty()) return 0;
        return number(person(all.get((int) (Math.random() * all.size()))).body);
    }

    private void join(Thing who, Thing group, boolean leads) {
        Flock f = group.flock;
        if (f == null || who.body == null) return;
        if (who.puppet == null) who.puppet = new Puppet(scene, who.body);
        if (onIsle && who.body.placement.command.equals("CREATE_NEW_ANIMAL")) { // out of one flock and into another
            for (Thing g : things.values()) if (g.flock != null && g.flock != f) g.flock.members.remove(who);
            who.puppet.wander(f.x, f.z, f.most);
            who.puppet.speed = 0.1f;
        }
        if (!f.members.contains(who)) f.members.add(who);
        if (leads) f.leader = who;
        if (f.dance) ring(f);
        else {
            double a = f.members.size() * 2.4, r = f.least + (f.most - f.least) * Math.random();
            f.places.put(who, new float[] {(float) (Math.cos(a) * r), (float) (Math.sin(a) * r)});
        }
    }

    /** Everyone in the dance to their place in the ring. */
    private void ring(Flock f) {
        int n = f.members.size();
        float r = Math.max(4, n * 1.7f / (2 * (float) Math.PI) + 2);
        for (int i = 0; i < n; i++) {
            if (f.members.get(i) == f.leader) continue;
            double a = 2 * Math.PI * i / n;
            float[] p = {(float) (Math.cos(a) * r), (float) (Math.sin(a) * r)};
            f.places.put(f.members.get(i), p);
            f.members.get(i).puppet.speed = 0.15f;
            f.members.get(i).puppet.walk(f.x + p[0], f.z + p[1], 0);
        }
    }

    private float calls;

    /** Those who follow a leader keep near them. */
    private void follow(Thing group) {
        Flock f = group.flock;
        if (f.leader == null || f.leader.body == null || f.leader.gone || f.dance || f.building) return;
        Instance l = f.leader.body;
        f.x = group.x = l.x;
        f.z = group.z = l.z;
        group.y = l.y;
        f.members.removeIf(t -> t.gone || t.body.hidden || t.body.health <= 0);
        if (l.placement.key.endsWith("SHEPHERD") && !l.held && (calls -= 1 / 30f) < 0) { // strays come to a shepherd
            calls = 1;
            Instance i = quests.find(6, 4, new float[] {l.x, l.y, l.z}, 25, true);
            if (i != null) join(things.get(number(i)), group, false);
            for (Thing g : new ArrayList<>(things.values())) { // and those the player has brought from some other flock
                if (g.flock == null || g == group || g.flock.leader != null) continue;
                for (Thing o : new ArrayList<>(g.flock.members)) if (o.carried && !o.gone && o.body.placement.command.equals("CREATE_NEW_ANIMAL") && !o.body.held && Math.hypot(o.body.x - l.x, o.body.z - l.z) < 25) { g.flock.members.remove(o); join(o, group, false); }
            }
        }
        for (Thing t : f.members) {
            if (t == f.leader || t.puppet == null || t.body.held || !t.puppet.ready() && !t.puppet.dancing()) continue;
            boolean busy = false;              // in the ring round him already
            for (Thing g : things.values()) busy |= g.flock != null && g.flock.dance && !g.gone && g.flock.leader == f.leader && g.flock.members.contains(t);
            if (busy) continue;
            float[] q = f.places.get(t);
            float x = l.x + (q == null ? 0 : q[0]), z = l.z + (q == null ? 0 : q[1]);
            double d = Math.hypot(t.body.x - x, t.body.z - z);
            if (d < Math.max(2, f.most * 0.5f)) continue;
            t.puppet.speed = d > 12 ? 0.3f : 0.2f;
            t.puppet.walk(x, z, 0.6f);
        }
    }

    private void crowd(Flock f) {
        for (int i = 0; i < f.members.size(); i++) {
            Thing t = f.members.get(i);
            if (t.gone || t.puppet == null || !t.puppet.ready() || f.dance && t == f.leader) continue;
            boolean woman = t.body.placement.key.endsWith("HOUSEWIFE");
            if (f.dance) {
                t.puppet.face(f.x, f.z);
                t.puppet.act(scene.life.clip(t.body, "P_" + (woman ? "F" : "M") + "_DANCE_" + "ABC".charAt((int) (clock / 12 + i / 4) % 3)), 1);
            } else if (f.building && scene.temple != null) {
                Instance h = scene.temple;
                double a = i * 2.4 + (int) (clock / 40 + i * 0.37) * 1.1;
                float r = 15 + i % 3 * 1.5f, x = h.x + (float) Math.cos(a) * r, z = h.z + (float) Math.sin(a) * r;
                if (Math.hypot(x - t.body.x, z - t.body.z) > 2) { t.puppet.speed = 0.13f; t.puppet.walk(x, z, 0.5f); continue; }
                t.puppet.face(h.x, h.z);
                t.puppet.act(scene.life.clip(t.body, i % 4 == 0 ? "P_SAW_WOOD" : i % 4 == 1 ? "P_SLEDGEHAMMER" : "P_HAMMERING"), 3);
            }
        }
    }

    /** They are to live in a village from now on. */
    private void belong(Thing who, Thing town) {
        if (who == null || who.body == null) return;
        who.homeX = town.x + (float) (Math.random() * 24 - 12);
        who.homeZ = town.z + (float) (Math.random() * 24 - 12);
        boolean busy = false;
        for (Thing t : things.values()) busy |= t.flock != null && !t.gone && t.flock.members.contains(who);
        if (busy || who.body.placement.key.startsWith("SPECIAL")) return;
        release(who);
    }

    private void disband(Thing group) {
        if (group.flock == null) return;
        for (Thing t : new ArrayList<>(group.flock.members)) if (!t.gone && t.puppet != null && t != group.flock.leader) { if (t.homeX != 0) t.puppet.home(t.homeX, t.homeZ); t.puppet.leave(); goers.add(t); }
        group.flock.members.clear();
        group.gone = true;
    }

    /** The glade where three creatures wait to be chosen from. Returns false if the scripts can't do it. */
    public boolean choose() {
        machine.set("IsSkippingToCreatureSelect", 1);
        return machine.start("CreaturesInGlade") != null;
    }

    /** The woman whose brother has not come home. Until it is over, what she keeps in the house stays there. */
    public boolean lostBrother() {
        Thing stone = things.get((int) machine.get("GateKey1"));
        if (machine.get("LostBrotherHouse") == 0 || stone == null || machine.start("LostBrother") == null) return false;
        return true;
    }

    /** Sets the land's other quests going: those that wait for nothing, or those that wait for the player's creature. */
    /** The number of the creature the player last gave up, or -1. */
    public int oldCreature = -1;
    public List<String> side(boolean creature, java.util.Collection<String> done) {
        List<String> l = new ArrayList<>();
        for (String s : creature ? Quests.LATER : Quests.FIRST) if (!done.contains(s) && (!creature || Quests.after(s, "")) && !machine.running(s) && machine.start(s) != null) l.add(s);
        if (creature && !machine.running("CreatureBreeder")) { // the man who swaps creatures is always about
            machine.set("GlobalOldCreature", oldCreature);
            machine.start("RunCreatureBreederLand", 1);
        }
        machine.set("ThrowingStonesStart", 1);
        Instance balanced = creature ? null : quests.find(33, 25, new float[] {2031.13f, 0, 2327.41f}, 5, false);
        if (balanced != null) things.get(number(balanced)).brittle = true;
        if (creature) for (String s : new String[] {"ChooseYourCreatureFinished"}) machine.set(s, 1);
        if (!creature && !ringed && done.contains("SingingStoneCircle")) for (int i = 0; i < 8; i++) { // it still stands
            ringed = true;
            double a = i * Math.PI / 4;
            float x = 2496.67f + (float) Math.cos(a) * 17.4f, z = 2246.33f + (float) Math.sin(a) * 17.4f;
            for (int type = 6; type >= 5; type--) { Instance r = host.rock(type, x, z, (float) Math.atan2(2496.67 - x, -(2246.33 - z))); if (r != null) r.fixed = true; }
        }
        return l;
    }

    private boolean ringed;

    // ---- what the player's creature is to learn, one thing after another

    private final Deque<String> ahead = new ArrayDeque<>();
    private final List<String> learnt = new ArrayList<>(), begun = new ArrayList<>();
    private String subject;
    private java.util.Collection<String> before = new ArrayList<>();

    /** The lessons with the creature, from wherever the player had got to, and between them the quests that wait for them. */
    public void lessons(java.util.Collection<String> done) {
        ahead.clear();
        before = new ArrayList<>(done);
        subject = null;
        Creature c = scene.creatures.isEmpty() ? null : scene.creatures.get(0);
        if (c == null || c.guest || c.unchosen) return;
        ahead.addAll(java.util.Arrays.asList(Quests.LESSONS));
        machine.set("MyCreature", number(c));
        if (done.contains("CreatureDevGuideTeachesFight")) machine.set("CreatureDevelopment_Fight", 1);
        if (done.contains("TheStorm")) machine.set("OpenVortexL1", 1);
        machine.set("CitadelEntrancePos", place(new float[] {1906.84f, 18.09f, 2514.38f}));
        if (!done.contains("GuideAsksToMeetYourCreature")) machine.start("MoveTheGuideAround");
        onward();
    }

    private void onward() {
        if (subject != null && subject.equals("TheStorm") && machine.get("OpenVortexL1") == 1) { learnt.add(subject); before.add(subject); subject = ""; } // it blows for as long as the player stays
        if (subject != null && (subject.isEmpty() || machine.running(subject))) return;
        if (subject != null) { learnt.add(subject); before.add(subject); subject = null; }
        while (!ahead.isEmpty()) {
            String s = ahead.poll();
            boolean over = before.contains(s);
            if (!over && Quests.guided(s) && !quests.guide()) { ahead.clear(); over = true; } // its files are missing
            if (!over) { quests.ready(s, machine, before); subject = machine.start(s) == null ? null : s; }
            if (subject != null) return;
            if (s.equals("CreatureDevPunishment")) { machine.set("SingingStonesStart", 1); quests.trials.egg(machine); }
            if (s.equals("CreatureDevLeashAttachToHouse")) machine.set("LostFlockWanted", 1);
            for (String q : Quests.LATER) if (Quests.after(q, s) && !before.contains(q) && !machine.running(q) && machine.start(q) != null) begun.add(q);
        }
    }

    // ---- Creature Isle

    private boolean isle;
    /** Spot visuals by the number scripts give them, as openblack names them, and the game's effect for each. */
    private static final String[] VISUALS = {"", "", "GripLandscape", "", "FailedCast", "FireWorks", "FireWorks", "FireWorks", "FireWorks", "MagicObjectCreated", "", "FailedApply", "CreatureTarget", "", "TeleportVillager", "", "", "", "", "",
            "SimpleBeam", "SimpleBeamCitadel", "Steam", "Smoke", "FlockGroundDust", "Bonfire", "EvilSmoke", "MagicObjectCreated2", "MagicObjectCreated2", "SmokeExplode", "", "PlayerIconFountain", "BeamExplosionCitadel", "", "", "LightningSingleStrike", "BeamExplosionFX", "Butterflies", "", "Flies", "", "", "Flash", "TickerTape", "ForestCreated", "SingingStonesHeal"};
    private final Map<Thing, Float> fading = new HashMap<>();

    /** Begins the isle's story: how the player comes to it, or, if that has been seen, just who is there. */
    public boolean isle(boolean seen) {
        Creature c = scene.creatures.isEmpty() ? null : scene.creatures.get(0);
        if (c == null) return false;
        machine.set("MyCreature", number(c));
        isle = onIsle = true;
        return machine.start(seen ? "CreatureIsleIntroSkipIntro" : "CreatureIsleIntro") != null;
    }

    private void drift(float dt) {
        if (isle && !machine.running("CreatureIsleIntro") && !machine.running("CreatureIsleIntroSkipIntro")) { isle = false; learnt.add("CreatureIsleIntro"); }
        for (java.util.Iterator<Map.Entry<Thing, Float>> i = fading.entrySet().iterator(); i.hasNext(); ) { Map.Entry<Thing, Float> e = i.next(); Instance b = e.getKey().body; b.fade = Math.min(1, b.fade + dt / e.getValue()); if (b.fade >= 1) i.remove(); }
        if (onIsle && !met && !isle) {              // then the Brotherhood
            if (!machine.running(GREETING) && machine.get("KCGreetinsCompleted") == 0) { if (machine.start(GREETING) != null) begun.add(GREETING); else met = true; }
            if (machine.get("KCGreetinsCompleted") != 0) { met = true; learnt.add(GREETING); window = null; titles.clear(); }
        }
        if (onIsle && met && !isle) {              // and its Trials
            if (!bowling && !machine.running(Trials.BOWLING)) {
                bowling = true;
                quests.trials.dojo(machine);
                machine.set("MyCreature", scene.creatures.isEmpty() ? 0 : number(scene.creatures.get(0)));
                machine.set("BowlingReadyToStart", 1);
                if (bowled) { machine.set("BowlingTrialCompleted", 1); machine.set("BowlingIntroPlayed", 1); }
                if (machine.start(Trials.BOWLING) != null && !bowled) begun.add(Trials.BOWLING);
            }
            if (!bowled && machine.get("BowlingTrialCompleted") != 0) { bowled = true; learnt.add(Trials.BOWLING); }
            quests.trials.beaten(machine, learnt);
        }
        titles(dt);
        quests.fall(dt);
        for (Thing t : things.values()) if (t.flung != null && t.body != null) {
            float[] f = t.flung;
            float k = Math.min(1, dt / f[3]);
            t.body.x += (f[0] - t.body.x) * k; t.body.y += (f[1] - t.body.y) * k; t.body.z += (f[2] - t.body.z) * k;
            t.body.place();
            if ((f[3] -= dt) <= 0) t.flung = null;
        }
    }

    /** Those that a script has raised off the ground stay up, whatever else they do. */
    private void aloft() {
        for (Thing t : things.values()) if (t.puppet != null && t.body != null && t.values[26] != 0 && t.flung == null && !t.gone) if (scene.flights.has(t.body)) t.values[26] = 0; else { t.body.y = scene.terrain.heightAt(t.body.x, t.body.z) + t.values[26]; t.body.place(); }
    }

    /** Whether the player has gone through the vortex. */
    public boolean leaving() { return machine.get("LeaveLandNow") == 1; }

    /** Lessons learnt, and quests begun, since this was last asked. */
    public List<String> learnt() { List<String> l = new ArrayList<>(learnt); learnt.clear(); return l; }
    public List<String> begun() { List<String> l = new ArrayList<>(begun); begun.clear(); return l; }

    // ---- the ring

    /** The player's creature, if it is fighting. */
    public Creature fighting() { return quests.fight == null || quests.fight.over || scene.creatures.isEmpty() || scene.creatures.get(0).bout != quests.fight ? null : scene.creatures.get(0); }

    /** The Action Button, in a fight: what it is on, and for how long it was down. */
    public boolean fight(float[] o, float[] d, float[] ground, float held) {
        Creature c = fighting();
        if (c == null) return false;
        Creature foe = quests.fight.against(c);
        float a = on(foe, o, d), b = on(c, o, d);
        if (a >= 0 && (b < 0 || Math.hypot(foe.body.x - o[0], foe.body.z - o[2]) < Math.hypot(c.body.x - o[0], c.body.z - o[2]))) quests.fight.strike(c, a, 1 + Math.min(1, held / 1.2f));
        else if (b >= 0) quests.fight.block(c);
        else if (ground != null) quests.fight.step(c, ground[0], ground[2]);
        return true;
    }

    /** How high up a creature a ray meets it, from 0 to 1, or -1. */
    private static float on(Creature c, float[] o, float[] d) {
        float x = c.body.x - o[0], z = c.body.z - o[2], k = (x * d[0] + z * d[2]) / Math.max(1e-5f, d[0] * d[0] + d[2] * d[2]), up = (o[1] + d[1] * k - c.body.y) / c.height();
        return k > 0 && up > -0.05f && up < 1.1f && Math.hypot(d[0] * k - x, d[2] * k - z) < c.height() * 0.3f ? Math.max(0, Math.min(1, up)) : -1;
    }

    boolean machineRunning(String s) { return machine.running(s); }
    public boolean running(String quest) { return machine.running(quest); }

    /** Hands the view back after a scene that the game would follow with another map. */
    public void raise() {
        control = led = wide = false;
        lines.clear();
        fadeTo = 0;
        fadeRate = 0.7f;
        goodOut = evilOut = false;
        pointer = null;
    }

    /** The player has the view again, whatever was left over from a scene. */
    public void free() { control = led = false; if (fade > 0) { fadeTo = 0; fadeRate = 1; } }

    public boolean choosing() { return machine.running("CreaturesInGlade"); }
    /** Anything that went wrong in a script, once. */
    public String problem() { String p = machine.problem; machine.problem = null; return p; }

    // ---- what the screen shows

    public Line line() { return lines.peek(); }
    boolean saying(String key) { Line l = lines.peek(); return l != null && l.key.equals(key); }
    /** Whether the player should keep their hands to themselves for now. */
    public boolean busy() { return control; }
    public boolean leading() { return led; }
    public boolean wide() { return wide; }
    /** 0 = clear, 1 = covered. */
    public float fade() { return fade; }
    public int fadeColour() { return fadeColour; }
    /** What an advisor is pointing at, or null. */
    public float[] pointer() { return pointer; }

    /** Something a spirit says of its own accord, when nobody else is talking. False if now isn't the time. */
    public boolean remark(String key) {
        if (!lines.isEmpty() || control || led || !text.has(key)) return false;
        String[] s = text.said(key);
        Line l = new Line();
        l.speaker = s[0];
        l.text = s[1];
        l.key = s[2];
        l.left = Math.max(2.4f, 1.2f + l.text.length() * 0.065f);
        lines.add(l);
        return true;
    }

    /** On to the next thing that is said. */
    public boolean skip() {
        if (lines.poll() == null) return false;
        host.hush();
        return true;
    }

    /** Whether the good (1) or evil (2) spirit should be here, and whether it is the one talking or pointing. */
    public boolean out(int spirit) { return (spirit == 1 ? goodOut : evilOut) || talks(spirit) || pointer != null && pointing == spirit; }
    public boolean talks(int spirit) { Line l = lines.peek(); return l != null && l.speaker.startsWith(spirit == 1 ? "Good" : "Evil"); }
    private final float[][] spots = new float[2][];
    private final Map<Integer, Double> cries = new HashMap<>(); // when each thing called out will have been said
    /** Where on the screen a script has put a spirit, from 0 to 1 across and down, or null. */
    public float[] spot(int spirit) { return spots[spirit - 1]; }
    public boolean points(int spirit) { return pointer != null && pointing == spirit; }

    public void lead(Camera c) {
        c.x = look[0];
        c.z = look[2];
        float low = 0;                             // close shots may be from the ground; journeys go over the hills
        boolean far = length[0] > 0 && Math.hypot(to[0] - from[0], to[2] - from[2]) > 60;
        if (telling()) far = false;                // these were drawn up for this very land
        if (far) {
            float s = moved[0] / length[0], edge = Math.min(1, Math.min(s, 1 - s) * 20);
            for (int k = 0; k < 9; k++) {
                float x = c.x + (k % 3 - 1) * 14, z = c.z + (k / 3 - 1) * 14;
                low = Math.max(low, (scene.terrain.heightAt(x, z) + 10 - look[1]) * edge);
            }
        }
        lift += (low - lift) * (low > lift ? 0.35f : 0.12f);
        c.y = Math.max(look[1] + lift, Math.max(Terrain.SEA, scene.terrain.heightAt(c.x, c.z)) + (telling() || isle || greeting() ? 0.15f : 0.9f));
        float chest = 0;                           // a shot of someone's feet is meant to be of them
        if (!telling()) for (Thing t : things.values()) {
            if (t.puppet == null || t.gone || Math.hypot(t.body.x - look[3], t.body.z - look[5]) > 1.5) continue;
            chest = Math.max(chest, Math.min(1.1f, t.body.y + 1.1f - look[4]));
        }
        aim += (chest - aim) * 0.1f;
        float quake = shaking > 0 ? shakes * shaking / shaken * 4 : 0; // the ground, and so the view, shivers and then settles
        c.y += quake * (float) Math.sin(clock * 61);
        float dx = look[3] - c.x, dy = look[4] + aim - c.y + quake * (float) Math.sin(clock * 47), dz = look[5] - c.z;
        c.yaw = (float) Math.atan2(dx, dz);
        c.pitch = (float) Math.atan2(dy, Math.hypot(dx, dz));
        c.update();
    }

    // ---- pointing and pressing

    /** The scroll or waiting creature a ray meets, as a label; "" if none. */
    public String over(float[] o, float[] d) {
        Thing t = hit(o, d);
        return t == null ? "" : t.sign != null ? "TOOLTIP_10" : t.highlight ? "TOOLTIP_17" : t.creature.name();
    }

    public boolean press(float[] o, float[] d) {
        if (gate != null || (gate = feature("Norse Gate")) != null) { // knocking on the gates
            float k = ((gate.x - o[0]) * d[0] + (gate.z - o[2]) * d[2]) / Math.max(1e-4f, d[0] * d[0] + d[2] * d[2]);
            float px = o[0] + d[0] * k - gate.x, py = o[1] + d[1] * k - gate.y, pz = o[2] + d[2] * k - gate.z;
            if (k > 0 && k < 200 && Math.hypot(px, pz) < 11 && py > -1 && py < 16) struck = true;
        }
        Thing t = hit(o, d);
        if (t == null) { touch(o, d); return false; }
        t.click(clock);
        if (t.sign != null && lines.isEmpty()) {
            Line l = new Line();
            l.speaker = "";
            l.text = text.get(t.sign);
            l.key = t.sign;
            l.left = 4 + l.text.length() * 0.065f;
            lines.add(l);
        }
        return true;
    }

    private float[] pressed;
    /** Where on the land the player has just clicked, or null. */
    float[] pressed() { return pressed; }
    private float[] grasp;
    boolean onIsle() { return onIsle; }
    float global(String name) { return machine.get(name); }
    /** Those of the Brotherhood who have been beaten before, by their plinths. */
    public void beaten(List<String> done) { quests.trials.recall(done); }
    /** Tyke's lessons, as far as they had got. */
    public void young(Map<String, Float> m) { quests.trials.young(m); }
    /** The Trial's clock, and where on the screen it goes: 1 top left, 2 bottom left, 3 top right, 4 bottom right, 5 middle, 6 top, 7 bottom; 0 for nowhere. */
    public int clockAt() { return quests.trials.clockAt(); }
    public float clock() { return quests.trials.clock(); }
    String words(int at) { return machine.text(at); }
    void halt(int at) { machine.halt(machine.text(at)); }
    List<Thing> members(Thing t) { return t.flock == null ? new ArrayList<>() : t.flock.members; }

    /** A click on something that isn't a scroll, but that a script is asking about. */
    private void touch(float[] o, float[] d) {
        pressed = scene.terrain.pick(o[0], o[1], o[2], d[0], d[1], d[2]);
        Instance head = onIsle ? quests.trials.plinth(o, d) : null;
        if (head != null) {                        // the hand is on a plinth of the Dojo's
            Thing dojo = things.get((int) machine.get("Dojo"));
            if (dojo != null) dojo.click(clock);
            grasp = new float[] {head.x, scene.terrain.heightAt(head.x, head.z), head.z};
            return;
        }
        Thing best = null;
        float near = 1e9f;
        for (Thing t : things.values()) {
            if (t.body == null || t.gone || t.body.hidden || t.touch < clock) continue;
            float tall = t.body.model.height * t.body.scale, half = Math.max(0.8f, Math.min(9, t.body.model.radius * t.body.scale * 0.7f));
            float x = t.body.x - o[0], y = t.body.y + tall / 2 - o[1], z = t.body.z - o[2], k = x * d[0] + y * d[1] + z * d[2];
            float px = d[0] * k - x, py = d[1] * k - y, pz = d[2] * k - z;
            if (k < 1 || k > near || Math.hypot(px, pz) > half + k * 0.01f || Math.abs(py) > tall / 2 + 0.5f + k * 0.01f) continue;
            near = k;
            best = t;
        }
        if (best == null) return;
        best.click(clock);
        quests.click(best);
    }

    private Thing hit(float[] o, float[] d) {
        Thing best = null;
        float near = 1e9f;
        for (Thing t : things.values()) {
            boolean waiting = t.creature != null && t.creature.unchosen;
            if (t.body == null || t.gone || t.board || !t.highlight && !waiting) continue;
            float tall = waiting ? t.creature.height() : 3, half = waiting ? tall * 0.35f : 1.8f;
            float x = t.body.x - o[0], y = t.body.y + tall / 2 - o[1], z = t.body.z - o[2], k = x * d[0] + y * d[1] + z * d[2];
            float px = d[0] * k - x, py = d[1] * k - y, pz = d[2] * k - z, slack = half + k * 0.01f;
            if (k < 1 || k > near || Math.hypot(px, pz) > slack || Math.abs(py) > tall / 2 + k * 0.01f) continue;
            near = k;
            best = t;
        }
        return best;
    }

    // ---- every frame

    @Override public double now() { return clock; }

    private float speed = 1;
    /** How fast time goes: scripts slow it down for a last blow. */
    public float speed() { return speed; }

    public void step(float dt) {
        drift(dt);
        if (held) return;                          // while a film is on, the world waits
        float real = dt;                           // which is how fast people talk
        if (speed != 1 && !led && !control) speed = 1;
        dt *= speed;
        clock += dt;
        for (turn += dt; turn >= TURN; turn -= TURN) {
            if (pause > 0) { pause -= TURN; continue; }
            machine.turn();
            for (Thing t : things.values()) if (!t.clicked) t.seen = false; else if (!t.seen && clock - t.pressed < 1) continue; else if (!t.twice && "CustomTykeManager".equals(t.owner)) t.twice = true; else t.clicked = t.twice = t.seen = false; // the egg's script looks twice
            pressed = grasp = null;
            if (telling.equals("FollowUs") && son == 0) son = (int) machine.own("FollowUs", "Son");
        }
        Line l = lines.peek();
        if (l != said) {
            said = l;
            if (l != null) {
                if (hurry) l.left = 0;
                float voice = hurry ? 0 : host.say(l.key);
                l.heard = voice > 0;
                if (l.heard) l.left = voice + 0.25f;
            }
        }
        if (l != null && (l.left -= real) <= 0) lines.poll();
        if (!telling.isEmpty()) tell(dt);
        carry();
        stones(dt);
        quests.step(dt);
        onward();
        teach(dt);
        goers.removeIf(t -> { boolean home = t.gone || t.puppet == null || t.puppet.left(); if (home && !t.gone) release(t); return home; });
        for (Thing t : new ArrayList<>(things.values())) {
            if (t.gone) continue;
            if (t.spent >= 0 && clock > t.spent) { t.gone = true; if (t.look != null) t.look.close(); continue; }
            if (t.body != null && t.body.held) t.carried = true;
            if (t.flock != null && scene.life != null) { crowd(t.flock); follow(t); }
            if (t.puppet != null) t.puppet.step(dt);
            if (t.sink > 0) {                      // our stand-in for gates that swing
                t.sink -= dt;
                t.body.y -= t.body.model.height * t.body.scale * dt / 4;
                t.body.place();
                if (t.sink <= 0) t.body.hidden = true;
            }
            if (t.highlight && t.sign == null && !t.board) { t.body.yaw += dt * 1.2f; t.body.place(); }
        }
        aloft();
        for (int i = 0; i < 2; i++) {
            if (length[i] <= 0) continue;
            moved[i] = Math.min(length[i], moved[i] + dt);
            float s = moved[i] / length[i], k = s * s * (3 - 2 * s);
            for (int a = i * 3; a < i * 3 + 3; a++) look[a] = from[a] + (to[a] - from[a]) * k;
            if (moved[i] >= length[i]) length[i] = 0;
        }
        if (lensDone < lensTime) {
            lensDone = Math.min(lensTime, lensDone + dt);
            lens = lensFrom + (lensTo - lensFrom) * lensDone / lensTime;
        }
        for (int i = 0; i < 2 && led; i++) {
            if (after[i] == null || !exists(after[i])) continue;
            float[] p = where(after[i]);
            if (i == 0 && chase > 0) {             // close behind, a little to one side
                float a = after[0].body.yaw + chaseTurn, s = 1 - (float) Math.exp(-6 * dt);
                float[] q = {p[0] - (float) Math.sin(a) * chase, p[1] + 1.4f, p[2] + (float) Math.cos(a) * chase, p[0], p[1] + 0.9f, p[2]};
                for (int k = 0; k < 6; k++) look[k] += (q[k] - look[k]) * s;
                continue;
            }
            float dx = p[0] - look[i * 3], dy = p[1] + (i == 0 ? 5 : 1) - look[i * 3 + 1], dz = p[2] - look[i * 3 + 2], d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            float k = i == 0 ? Math.max(0, d - 13) / Math.max(1, d) : 1;
            k *= 1 - (float) Math.exp(-3 * dt);
            look[i * 3] += dx * k; look[i * 3 + 1] += dy * k; look[i * 3 + 2] += dz * k;
        }
        trials().view(dt);
        shaking = Math.max(0, shaking - dt);
        if (led && !control && length[0] <= 0 && length[1] <= 0) led = false; // the player has it back
        if (fadeRate > 0) {
            float step = fadeRate * dt;
            fade = fade < fadeTo ? Math.min(fadeTo, fade + step) : Math.max(fadeTo, fade - step);
            if (fade == fadeTo) fadeRate = 0;
        }
        if ((tidy += dt) > 5) {
            tidy = 0;
            for (Thing t : new ArrayList<>(things.values())) if (t.highlight && t.sign == null && !t.gone && (Quests.ours(t.owner) || Quests.lesson(t.owner)) && !machine.running(t.owner)) remove(t); // it is over
            things.values().removeIf(t -> t.gone && (t.glint != null || t.look != null)); }
        if (machine.running("CreatureBreeder")) oldCreature = (int) machine.get("GlobalOldCreature");
        if ((beamed += dt) > 0.1f) { beamed = 0; for (Thing t : things.values()) if (t.beam != null && !t.gone && t.glint != null && exists(t.beam) && exists(t.glint)) beam(t.glint.body, t.beam.body); }
        if (speaking != null && speaking.done) endTalk(); // it stopped without saying so
    }

    private float beamed;
    /** Light leaps from one body to another. */
    private void beam(Instance a, Instance b) {
        if (a == null || b == null) return;
        float[] p = {a.x, a.y + a.model.height * a.scale * (0.35f + 0.5f * (float) Math.random()), a.z}, q = {b.x, b.y + b.model.height * b.scale * (0.35f + 0.5f * (float) Math.random()), b.z};
        float hump = 1 + 0.25f * (float) Math.hypot(p[0] - q[0], p[2] - q[2]);
        for (int i = 0; i < 10; i++) {
            float k = i / 10f, n = (i + 1) / 10f, h = (float) Math.sin(k * Math.PI) * hump, m = (float) Math.sin(n * Math.PI) * hump;
            scene.sparks.line(p[0] + (q[0] - p[0]) * k, p[1] + (q[1] - p[1]) * k + h, p[2] + (q[2] - p[2]) * k, p[0] + (q[0] - p[0]) * n, p[1] + (q[1] - p[1]) * n + m, p[2] + (q[2] - p[2]) * n, 0.14f, 0.5f, 0xC8D8FF, 0.7f).bright();
        }
    }

    private void endTalk() { speaking = null; pointer = null; goodOut = evilOut = false; }

    // ---- things and their numbers

    private float tidy;

    int number(Object o) {
        Integer n = numbers.get(o);
        if (n != null) return n;
        Thing t = new Thing();
        if (o instanceof Instance) t.body = (Instance) o;
        if (o instanceof Creature) { t.creature = (Creature) o; t.body = t.creature.body; }
        numbers.put(o, next);
        things.put(next, t);
        return next++;
    }

    int add(Thing t) {
        things.put(next, t);
        return next++;
    }

    int place(float[] p) {
        Thing t = new Thing();
        t.x = p[0]; t.y = p[1]; t.z = p[2];
        return add(t);
    }

    private static final Thing NOTHING = new Thing();
    /** Somewhere that people can be told they belong to. */
    int town(float x, float z) { int n = place(new float[] {x, scene.terrain.heightAt(x, z), z}); things.get(n).village = true; return n; }

    /** The player's creature does what scripts say, until they let it go. */
    void hold(Creature c) { if (scene.leash != null && scene.leash.creature() == c && scene.leash.inHand()) scene.leash.drop(); c.scripted = true; }

    void share(String name, float v) { machine.set(name, v); }

    void point(int spirit, float[] p) { pointer = p; pointing = spirit; }

    /** Sees that a script can lead it about. */
    Puppet actor(Thing o) {
        if (o.puppet == null && o.body != null && !o.gone && o.creature == null && (o.body.placement.kind == Kind.VILLAGER || o.body.placement.command.equals("CREATE_NEW_ANIMAL"))) { o.puppet = new Puppet(scene, o.body); goers.remove(o); }
        if (o.creature != null && scene.creatures.contains(o.creature) && !o.creature.scripted) o.creature.scripted = true;
        return o.puppet;
    }

    Thing thing(Task t) { return things.getOrDefault(t.whole(), NOTHING); }

    private boolean exists(Thing t) { return t != NOTHING && !t.gone && (t.body == null || !t.body.hidden); }

    float[] where(Thing t) { return t.body != null ? new float[] {t.body.x, t.body.y, t.body.z} : new float[] {t.x, t.y, t.z}; }

    /** The nearest thing of a kind the map put here: 2 homes, 3 features, 8 fixed objects of one type. */
    private Instance nearest(int kind, int type, float x, float z, float within) {
        Instance best = null;
        double near = within;
        for (Instance i : scene.instances) {
            String c = i.placement.command;
            boolean fits = kind == 2 ? c.equals("CREATE_ABODE") : kind == 3 ? c.equals("CREATE_NEW_FEATURE") || c.equals("CREATE_ANIMATED_STATIC") : kind == 8 && c.equals("CREATE_MOBILE_STATIC") && i.placement.type == type;
            double d = kind == 8 && type != 5 ? Math.hypot(i.placement.x - x, i.placement.z - z) : Math.hypot(i.x - x, i.z - z); // it may have been carried off
            if (type == 5 && i.held) continue;
            if (fits && !i.hidden && d < near) { near = d; best = i; }
        }
        return best;
    }

    /** The nearest rock that no script has charge of. */
    private int loose(int kind, int type, float[] p, float within) {
        if (kind == 2) {                           // any one of them
            List<Instance> l = new ArrayList<>();
            for (Instance i : scene.instances) if (!i.hidden && i.placement.command.equals("CREATE_ABODE") && !i.placement.key.endsWith("STORAGE_PIT") && Math.hypot(i.x - p[0], i.z - p[2]) < within) l.add(i);
            return l.isEmpty() ? 0 : number(l.get((int) (Math.random() * l.size())));
        }
        if (kind != 8 && kind != 33) { Instance i = quests.find(kind, type, p, within, true); return i == null ? 0 : number(i); }
        Instance best = null;
        double near = within;
        for (Instance i : scene.instances) {
            if (i.hidden || i.held || !i.placement.command.equals("CREATE_MOBILE_STATIC") || carved(i) || scene.solids.takes(i) || i.placement.type == 50 || i.placement.type == 58) continue;
            if (kind == 8 ? i.placement.type != type : i.placement.type < 2) continue;
            Integer n = numbers.get(i);
            double d = Math.hypot(i.x - p[0], i.z - p[2]);
            if (d >= near || n != null && !things.get(n).carried) continue;
            near = d;
            best = i;
        }
        if (best == null) return 0;
        int n = number(best);
        things.get(n).carried = false;
        return n;
    }

    /** The number of the nearest thing of a kind; 0 if there is none. Besides the map's own: 9 villages, 18 temples, 37 signposts and scrolls. */
    private int find(int kind, int type, float[] p, float within) {
        if (kind == 18) return scene.temple != null && Math.hypot(scene.temple.x - p[0], scene.temple.z - p[2]) < Math.max(60, within) ? number(scene.temple) : 0;
        if (kind == 37) {
            for (Map.Entry<Integer, Thing> e : things.entrySet()) if (e.getValue().highlight && !e.getValue().gone && Math.hypot(e.getValue().x - p[0], e.getValue().z - p[2]) < Math.min(5, within)) return e.getKey();
            return 0;
        }
        if (kind == 9) return town(p[0], p[2]);
        if (kind == 12) { for (Creature c : scene.creatures) if (c.species.number() == type && Math.hypot(c.body.x - p[0], c.body.z - p[2]) < Math.max(3, within) && c != scene.creatures.get(0) || c.master != null && c.species.number() == type) return number(c); return 0; }
        if (kind == 2 && type != 5000 || kind == 8 && type != 49 && type != 50 && type != 52 && type != 5 || kind == 33 || kind == 4 || kind == 5 || kind == 6 || kind == 13 || kind == 16 || kind == 20) {
            Instance i = quests.find(kind, type, p, within, false);
            return i == null ? 0 : number(i);
        }
        Instance i = nearest(kind, type, p[0], p[2], within);
        return i == null ? 0 : number(i);
    }

    int create(int kind, int type, float[] p) {
        if (kind == 4) {
            Instance i = host.person(ObjectInfo.person(type), p[0], p[2]);
            if (i == null) return place(p);
            int n = number(i);
            things.get(n).puppet = new Puppet(scene, i);
            return n;
        }
        if (kind == 12 && Species.numbered(type) != null) {
            Creature c = host.creature(Species.numbered(type), p[0], p[2]);
            if (c == null) return place(p);
            c.scripted = true;
            if (type < 3 && !onIsle) c.unchosen = true; else c.guest = true;
            return number(c);
        }
        if (kind == 47 && Species.numbered(type) != null) { // somebody of Creature Isle's
            greeted |= machine.running(GREETING);
            Creature c = host.creature(Species.numbered(type), p[0], p[2]);
            if (c == null) return place(p);
            c.scripted = c.guest = true;
            return number(c);
        }
        if (kind == 26) {
            Model m = host.model(116);
            if (m == null) return place(p);
            Instance i = new Instance(m, new Placement(Kind.ANIMAL, "CREATE_SHARK", "", p[0], p[2]), Terrain.SEA, 1);
            i.scripted = i.fixed = true;
            scene.instances.add(i);
            int n = number(i);
            things.get(n).puppet = new Puppet(scene, i);
            return n;
        }
        int other = quests.create(kind, type, p, 1, 0);
        if (kind == 8 && type == 59) {             // a campfire
            if (other == 0) other = place(p);
            things.get(other).look = scene.effects.start("Bonfire", p[0], scene.terrain.heightAt(p[0], p[2]), p[2], 1.3f);
        }
        return other != 0 ? other : place(p);      // markers, and things such as weather that aren't made yet
    }

    private void remove(Thing t) {
        disband(t);
        t.gone = true;
        if (t.look != null) t.look.close();
        quests.shut(t);
        if (t.pieces != null) scene.instances.removeAll(t.pieces);
        if (t.charmed != null) t.charmed.spells().remove(t.charm);
        if (t.patch != null && scene.villages != null && scene.villages.influence != null) scene.villages.influence.patches.remove(t.patch);
        if (t.body == null) return;
        if (scene.villages != null && scene.villages.influence != null) scene.villages.influence.patches.removeIf(q -> q.on == t.body); // the power round it goes with it
        if (stack.contains(t.body)) { numbers.remove(t.body); return; } // the plinth has it now
        t.body.hidden = true;
        if (t.creature != null) scene.creatures.remove(t.creature);
        if (t.highlight || t.puppet != null || t.creature != null) scene.instances.remove(t.body);
        if (scene.villages != null) scene.villages.forget(t.body);
        numbers.remove(t.creature != null ? t.creature : t.body);
    }

    private float property(int p, Thing t) {
        if (t == NOTHING || t.gone) return 0;
        switch (p) {
            case 1: return t.body == null ? 1 : t.body.health;
            case 26: if (!t.highlight && t.look == null && (t.puppet == null || scene.flights.has(t.body)) && onIsle) { float[] at = where(t); return at[1] - scene.terrain.heightAt(at[0], at[2]); } return t.values[26]; // how high off the ground
            case 2: return trials().aims(t.body) ? t.values[2] : t.body == null ? 0 : (float) Math.toDegrees(t.body.yaw);
            case 6: return t.body != null && !t.body.held && scene.terrain.heightAt(t.body.x, t.body.z) < Terrain.SEA - 0.2f ? 1 : 0; // in the water
            case 8: return t.creature != null ? quests.tall(t) : t.body == null ? 0 : t.body.scale;
            case 5: return t.body != null && (scene.flights.has(t.body) || scene.solids.moving(t.body)) ? 1 : 0;
            case 3: if (t.body != null && scene.solids.takes(t.body)) return (float) Math.toDegrees(Math.atan2(t.body.m[5], t.body.m[4])); return t.values[3]; // how far it leans
            case 9: return t.body != null && (t.body == quests.inHand() || t.body.hidden && t.body.placement.command.equals("CREATE_NEW_ANIMAL")) ? 1 : 0; // in the hand, or eaten
            case 12: return t.puppet == null ? 0 : t.puppet.speed;
            case 4: case 32: case 35: case 37: if (p == 4 && t.body != null && scene.solids.takes(t.body)) return (float) Math.toDegrees(Math.atan2(t.body.m[3], t.body.m[4])); if (t.creature != null) return quests.feeling(p, t.creature); return t.values[p];
            case 23: { org.openisle.world.Villages.Village v = quests.village(t); return v != null && v.yours() ? 1 : 0; }
            case 24: return t.body != null && t.body == scene.temple && built >= 0 ? built : t.body != null && t.body != scene.temple && t.values[24] > 0 ? t.values[24] : 1;
            case 19: return t.creature != null ? t.creature.goodness() : t.body != null && t.body == scene.temple ? scene.morals.god : 0;
            case 20: if (onIsle && t.creature != null) return quests.tall(t);
            case 29: if (t.glow != null) return t.glow[1]; return t.values[p];
            case 28: return t.creature != null ? t.creature.height() * 0.35f : t.body == null ? t.values[p] : t.body.model.radius * t.body.scale; // how far round it is; a creature's is our guess
            case 21: if (t.glow != null) return t.glow[0]; return t.creature != null ? t.creature.height() : t.body == null ? 0 : t.body.model.height * t.body.scale;
            default: return p >= 0 && p < t.values.length ? t.values[p] : 0;
        }
    }

    private void property(int p, Thing t, float v) {
        if (p >= 0 && p < t.values.length) t.values[p] = v;
        if (t.glow != null && (p == 21 || p == 29)) { t.glow[p == 21 ? 0 : 1] = v; return; }
        if ((p == 2 || p == 3) && trials().aims(t.body)) return; // it is looked up when it is drawn
        if (p == 1 && t.body != null) {
            t.body.health = v;
            if (v <= 0 && t.puppet != null && scene.life != null && !scene.life.dying(t.body)) scene.life.perish(t.body);
        }
        if (p == 12 && t.creature != null) t.creature.swift = v >= 1;
        if (p == 12 && t.homeX == 0 && actor(t) != null) t.puppet.speed = v;
        if (p == 8 && t.look != null) t.look.size = v;
        if (p == 8 && t.body != null && t.creature == null) { t.body.scale = v; t.body.place(); }
        if (p == 17) quests.grow(t, v);
        if (t.creature != null) quests.feeling(p, t.creature, v);
        if (p == 19 && t.creature != null) t.creature.look(Math.max(-1, Math.min(1, v)), t.creature.fatness(), t.creature.strength());
        if (p == 20 && t.creature != null && onIsle) { if (v > 0) quests.feeling(8, t.creature, v); } else if (p == 20 && t.creature != null && v > 0.5f) t.creature.grow(v);
        if (p == 24 && t.body != null && t.body == scene.temple) built(v);
        else if (p == 24 && t.body != null) {
            t.values[24] = Math.max(0.01f, Math.min(1, v));
            if (t.plain == null) t.plain = t.body.model;
            t.body.model = v >= 1 ? t.plain : t.plain.upTo(t.values[24]);
            t.body.model.radius = t.plain.radius;
        }
        if (p == 3 && t.body != null) t.body.upright();
        if (p == 26 && t.body != null && !t.highlight) { t.body.y = scene.terrain.heightAt(t.body.x, t.body.z) + v; t.body.place(); }
        if (p == 26 && t.highlight) t.body.y = t.y + (t.board ? v : v * 0.7f);
    }

    // ---- the camera

    private Trials trials() { return quests.trials; }
    float[] view() { return look; }
    boolean led() { return led; }
    /** The view is somebody else's to move, until a script next says where it should be. */
    void steer() { take(); after[0] = after[1] = null; length[0] = length[1] = 0; chase = 0; }

    // ---- a scope to aim through, for whoever shows the game

    /** Whether the view is being aimed by hand just now, with neither the hand nor the menu to be had. */
    public boolean aiming() { return led && trials().aiming(); }
    /** Whether Escape is for a script to hear. */
    public boolean leaves() { return trials().leaves(); }
    public void quits() { trials().quits(); }
    /** The mouse has gone this far. */
    public void aim(float dx, float dy) { trials().aim(dx, dy); }
    /** How open the scope is, the power, and which way it looks; or null. */
    public float[] scope() { return trials().scope(); }

    private float chase, chaseTurn;                // how far behind someone to stay, and at what angle

    private Task holder;                           // whose view it is
    private float shaking, shaken = 1, shakes;     // the ground: for how long yet, for how long in all, and how hard

    private void take() {
        if (led) return;
        Camera c = host.camera();
        look = new float[] {c.x, c.y, c.z, c.x + c.fx * 30, c.y + c.fy * 30, c.z + c.fz * 30};
        length = new float[2];
        after[0] = after[1] = null;
        led = true;
    }

    void camera(int part, float[] p, float seconds) {
        take();
        p = shore(p);
        if (chase > 0) { chase = 0; after[0] = null; }
        if (length[part] > 0 && seconds > 0 && to[part * 3] == p[0] && to[part * 3 + 1] == p[1] && to[part * 3 + 2] == p[2]) return; // already on its way
        after[part] = null;
        trials().unfollow();
        for (int i = 0; i < 3; i++) { from[part * 3 + i] = look[part * 3 + i]; to[part * 3 + i] = p[i]; }
        moved[part] = 0;
        length[part] = seconds;
        if (seconds <= 0) System.arraycopy(p, 0, look, part * 3, 3);
    }

    private boolean inView(float[] p) {
        Camera c = host.camera();
        float x = p[0] - c.x, y = p[1] - c.y, z = p[2] - c.z, l = Math.max(0.1f, (float) Math.sqrt(x * x + y * y + z * z));
        return (x * c.fx + y * c.fy + z * c.fz) / l > 0.8f;
    }

    private void entry(int id, float success, float alignment, int title, int reminder) {
        boolean known = journal.has(id);
        if (known && scene != null) scene.morals.judged(alignment); // the player answers for how it goes
        Journal.Entry e = journal.entry(id);
        e.success = success;
        e.alignment = alignment;
        e.title = text.said(title)[1];
        e.reminder = text.said(reminder)[1];
    }

    Thing scroll(int kind, float[] p, String owner) {
        boolean sign = kind == 0;
        int scroll = Trials.sheet(kind);           // silver for challenges off the main story; the Brotherhood has its own
        Model m = host.model(scroll);
        if (m == null) return null;
        Thing o = new Thing();
        o.x = p[0]; o.y = scene.terrain.heightAt(p[0], p[2]); o.z = p[2];
        o.highlight = true;
        o.scroll = scroll;
        o.owner = owner;
        o.body = new Instance(m, new Placement(Kind.OBJECT, "CREATE_SCROLL", text.get("TOOLTIP_17"), p[0], p[2]), o.y + 6, 1);
        o.body.scale = 3 / Math.max(0.1f, m.height);
        if (Trials.board(kind)) { o.board = true; o.body.scale = 1; o.body.y = o.y; o.body.fixed = true; }
        if (sign) { o.body.scale = 1; o.body.y = o.y; o.sign = ""; o.body.fixed = true; o.body.place(); }
        o.body.scripted = true;
        scene.instances.add(o.body);
        return o;
    }

    // ---- what scripts ask for

    @Override public boolean call(int function, Task t) {
        switch (function) {
            // the start menu's scene
            case 145: case 147: case 437: t.pop(); break; // puts scripts away
            case 430: { float s = t.pop(); if (!menu) frame(new float[] {0, 0, 1, 1}, s); break; }
            case 14: case 426: {                   // words of the script's own: said, or put up
                if (function == 14) {
                    t.pop(); t.pop();
                    Line l = new Line();
                    l.speaker = "";
                    l.key = "";
                    l.text = machine.text(t.whole()).replaceAll("^\\*+ *| *\\*+$", "");
                    l.left = 2 + l.text.length() * 0.065f;
                    t.pop();
                    lines.add(l);
                    break;
                }
                Title w = new Title(); w.in = t.pop(); w.size = t.pop(); w.high = t.pop(); w.wide = t.pop(); w.y = t.pop(); w.x = t.pop(); w.text = machine.text(t.whole()); w.colour = ink; titles.add(w);
                break;
            }
            case 425: { Title w = new Title(); w.in = t.pop(); w.size = t.pop(); w.high = t.pop(); w.wide = t.pop(); w.y = t.pop(); w.x = t.pop(); w.number = t.whole(); w.text = text.said(w.number)[1]; w.colour = ink; titles.add(w); break; }
            case 427: fades = Math.max(0.05f, t.pop()); break;
            case 428: { int b = Math.round(t.pop()), g = Math.round(t.pop()), r = Math.round(t.pop()); ink = r << 16 | g << 8 | b; break; }
            case 63: speed = Math.max(0.05f, t.pop()); break; // how fast time goes
            case 185: { int type = t.whole(), kind = t.whole(); Thing o = thing(t); t.push(kind == 30 ? o.spell : kind == 12 ? o.creature != null && o.creature.species == Species.numbered(type) : (kind == 33 || kind == 8) && o.body != null && o.body.placement.command.equals("CREATE_MOBILE_STATIC") && o.body.placement.type == type); break; } // what is it? There are no ogres yet
            case 429: { float s = t.pop(), h = t.pop(), w = t.pop(), y = t.pop(), x = t.pop(); if (menu) window = new float[] {x, y, w, h}; else frame(new float[] {x, y, w, h}, s); break; }
            case 273: {
                float s = t.pop(), v = t.pop();
                if (v == lensTo) break;
                lensFrom = lens;
                lensTo = v;
                lensTime = s;
                lensDone = 0;
                if (s <= 0) lens = v;
                break;
            }
            case 243: {
                float[] p = t.place();
                if (!menu && quests.trials.back(p)) break;
                Creature c = host.own(p[0], p[2]);
                if (c != null) { c.scripted = c.unchosen = true; mine = number(c); }
                break;
            }
            case 443: { t.pop(); t.push(scene.temple == null ? new float[3] : new float[] {scene.temple.x, scene.temple.y, scene.temple.z}); break; }
            case 449: {                            // in front of a player's temple, this far out and this high up
                float up = t.pop(), out = t.pop();
                t.pop();
                Instance h = scene.temple;
                float a = h == null ? 0 : h.yaw + 3.7f;
                t.push(h == null ? new float[3] : new float[] {h.x + (float) Math.sin(a) * out, h.y + up, h.z + (float) Math.cos(a) * out});
                break;
            }
            case 304: drop(t, 2); break;           // brings on another player, whose symbol this scene shows
            case 306: { t.pop(); mark = t.place(); t.pop(); break; }

            // the opening
            case 60: case 132: case 299: case 421: t.pop(); break; // which parts of the screen are lit up
            case 406: entry = t.yes(); break;
            // the stones
            case 313: t.push(held(thing(t))); break;
            case 186: struck = false; scene.solids.forget(); break;
            case 187: { Thing o = thing(t); t.push(struck && (o.body == null || o.body == gate) || quests.struck(o)); break; }
            case 59: {                             // how strong a god is at a place
                float[] p = t.place();
                t.pop();
                int who = t.whole();
                org.openisle.world.Influence f = scene.villages == null ? null : scene.villages.influence;
                String[] gods = {"", "PLAYER_ONE", "PLAYER_TWO", "PLAYER_THREE", "PLAYER_FOUR"};
                t.push(f == null ? who <= 1 ? 1 : 0 : who < 1 || who > 4 ? 0 : f.at(gods[who], p[0], p[2]));
                break;
            }
            case 103: drop(t, 4); break;
            case 284: case 314: drop(t, 2); break;
            case 397: t.push(host.inside()); break;
            case 297: t.push(t.script.name.equals("MagicMushroom")); break; // some setting of the program's: this is all it hides on this land
            case 133: { float[] p = t.place(); t.pop(); pointer = null; break; } // a spirit looks at something: they always look about
            case 159: case 160: { float y = t.pop(), x = t.pop(); int s = t.whole(); if (s == 1 || s == 2) spots[s - 1] = new float[] {x, y}; break; }
            case 293: case 294: if (t.whole() == 1) goodOut = function == 293; else evilOut = function == 293; break;
            case 319: {
                int what = t.whole();
                if (what == 1 && !hurry) { held = true; host.film("Data/INTRO.bik", () -> held = false); }
                if (what == 2 || what == 4 || what == 5) reach(what);
                if (what == 6) quests.cast_off();
                if ((what == 31 || what == 32) && scene.villages != null && scene.villages.influence != null) scene.villages.influence.veil(what == 32);
                t.rest();
                break;
            }
            case 333: {
                t.pop();
                t.place();
                int n = t.whole();
                t.pop();
                String[] s = text.said(n);
                float voice = hurry ? 0 : host.call(s[2]);
                if (voice == 0 && !hurry) {        // to be read instead
                    Line l = new Line();
                    l.speaker = s[0]; l.text = s[1]; l.key = s[2];
                    l.left = voice = Math.max(2.4f, 1.2f + l.text.length() * 0.065f);
                    boolean written = false;       // it may be there to be read already
                    for (Title w : titles) written |= w.number == n;
                    if (!written) lines.add(l);
                }
                cries.put(n, clock + voice);
                break;
            }
            case 450: { int n = t.whole(); t.pop(); t.push(cries.getOrDefault(n, 0.0) > clock); break; }
            case 173: { boolean on = t.yes(); chaseTurn = (float) Math.toRadians(t.pop()); t.pop(); chase = t.pop(); if (!on) chase = 0; break; }
            case 271: { chase = t.pop(); Thing o = thing(t); take(); after[0] = o; length[0] = length[1] = 0; break; }
            case 282: { dawnTime = t.pop(); dawnTo = t.pop(); dawnFrom = scene.hour; dawn = 0; break; }
            case 283: {                            // a finer body, for being seen close to
                Thing o = thing(t);
                boolean fine = t.yes();
                if (o.body == null) break;
                if (fine && o.plain == null && !o.body.placement.key.startsWith("SPECIAL")) { // only the family had them
                    String k = o.body.placement.key;
                    Model m = host.figure("Data/Misc/Intro/nors_" + (k.endsWith("HOUSEWIFE") ? "woman" : o.body.model.height * o.body.scale < 1.45f || o.values[17] == 8 ? "boy" : "man") + ".l3d");
                    if (m == null || m.bones() == null || o.body.model.bones() == null || m.bones().length != o.body.model.bones().length) break;
                    o.plain = o.body.model;
                    o.body.model = m;
                } else if (!fine && o.plain != null) { o.body.model = o.plain; o.plain = null; }
                break;
            }
            case 342: { int n = (int) t.pop(); Thing o = thing(t); int what = t.whole(); t.pop(); if (onIsle && what == 22 && o.body != null) quests.trials.raise(n, false); break; } // finer points of a body's drawing, or a plinth of the Dojo's
            case 170: {
                float to = t.pop(), from = t.pop();
                Track k = host.track(t.whole());
                t.pop();
                Thing o = thing(t);
                if (k != null && o.puppet != null) o.puppet.follow(k, from, to);
                break;
            }
            case 124: {                            // a temple is to be built here
                t.pop();
                float[] p = t.place();
                Instance h = scene.temple;
                if (h != null && Math.hypot(h.x - p[0], h.z - p[2]) < 60 && h.hidden) { h.hidden = false; built(Math.max(0.02f, built)); }
                else if (h != null && built > 0 && built < 1 && crew == null) { // the village sees to the rest
                    crew = new Thing();
                    crew.flock = new Flock();
                    crew.flock.building = true;
                    add(crew);
                    Thing town = new Thing();
                    town.x = h.x - 50; town.z = h.z + 130;
                    for (Thing o : new ArrayList<>(goers)) if (crew.flock.members.size() < 8 && !o.gone && o.puppet != null) { goers.remove(o); o.puppet.stay(); join(o, crew, false); }
                    for (int i = crew.flock.members.size(), n; i < 8 && (n = anyone(town)) != 0; i++) join(things.get(n), crew, false);
                }
                break;
            }
            case 128: drop(t, 3); t.push(0); break; // hands someone wood or food
            case 43: { Thing o = thing(t); o.tune = t.whole(); if (o != NOTHING && !players.contains(o)) players.addFirst(o); break; }
            case 44: players.remove(thing(t)); break;

            // crowds
            case 33: { float[] p = t.place(); Thing o = new Thing(); o.flock = new Flock(); o.flock.x = o.x = p[0]; o.y = p[1]; o.flock.z = o.z = p[2]; t.push(add(o)); break; }
            case 53: { t.pop(); float most = t.pop(), least = t.pop(); Flock f = thing(t).flock; if (f != null) { f.least = least; f.most = most; } break; }
            case 34: { boolean leads = t.yes(); Thing group = thing(t); int who = t.whole(); if (group.village) belong(things.get(who), group); else if (things.containsKey(who)) join(things.get(who), group, leads); t.push(who); break; }
            case 35: { Thing group = thing(t); int who = t.whole(); if (who == 0 && group.flock != null && !group.flock.members.isEmpty()) who = number(group.flock.members.get(group.flock.members.size() - 1).body); if (group.flock != null) group.flock.members.remove(things.get(who)); t.push(who); break; }
            case 36: disband(thing(t)); break;
            case 37: { Thing o = thing(t); org.openisle.world.Villages.Village v = quests.village(o); t.push(v != null ? v.size() : o.flock == null ? 0 : o.flock.members.size()); break; }
            case 51: {
                t.pop();
                float[] p = t.place();
                t.pop();
                Thing who = thing(t), o = new Thing();
                o.flock = new Flock();
                o.flock.dance = true;
                o.flock.x = o.x = p[0]; o.y = p[1]; o.flock.z = o.z = p[2];
                int n = add(o);
                if (who.body != null && who.body.placement.key.startsWith("SPECIAL")) { o.flock.leader = who; o.flock.members.add(who); } // they dance round him
                else if (who.body != null) join(who, o, false);
                t.push(n);
                break;
            }
            case 52: {
                t.pop();
                Thing from = thing(t);
                t.pop();
                int kind = t.whole(), n = 0;
                if (from.flock != null && kind == 4) { for (Thing o : from.flock.members) if (o.body != null && !o.gone && o.body.placement.kind == Kind.VILLAGER) n = number(o.body); t.push(n); } else t.push(anyone(from));
                break;
            }

            // the camera
            case 1: camera(0, t.place(), 0); break;
            case 2: camera(1, t.place(), 0); break;
            case 3: { float s = t.pop(); camera(0, t.place(), s); break; }
            case 4: { float s = t.pop(); camera(1, t.place(), s); break; }
            case 5: { Camera c = host.camera(); t.push(led ? new float[] {look[0], look[1], look[2]} : new float[] {c.x, c.y, c.z}); break; }
            case 6: { Camera c = host.camera(); t.push(led ? new float[] {look[3], look[4], look[5]} : new float[] {c.x + c.fx * 30, c.y + c.fy * 30, c.z + c.fz * 30}); break; }
            case 27: if (control && holder != null && holder != t.root() && !holder.done) { t.push(false); break; } take(); control = true; holder = t.root(); t.push(true); break; // one at a time
            case 28: if (holder != null && holder != t.root() && !holder.done) break; control = false; holder = null; if (onIsle && led) lead(host.camera()); break; // the player goes on from the last view
            case 46: { Thing o = thing(t); take(); after[1] = o; length[1] = 0; break; } // keeps it in view
            case 269: case 270: { Thing o = thing(t); take(); after[270 - function] = o; length[270 - function] = 0; break; } // watch someone; go along with someone
            case 32: t.push(length[0] <= 0 && length[1] <= 0); break;
            case 29: wide = t.yes(); break;
            case 78: case 79: {                    // where a numbered viewpoint stands; what it looks at
                float[] v = host.viewpoint(t.whole());
                take();
                if (v == null) v = look;           // stay put
                int k = function == 78 ? 0 : 3;
                t.push(new float[] {v[k], v[k + 1], v[k + 2]});
                break;
            }
            case 300: {
                Thing o = thing(t);
                if (o.body != null && o.body.placement.key.startsWith("Piper Cave")) { quests.door(o, t.yes()); break; }
                if (o.body != null && scene.life != null && scene.life.clip(o.body, "NORS_GATE") != null) { if (t.yes()) { gate = o.body; if (opening < 0) opening = 0; } break; }
                if (trials().aims(o.body)) { trials().pull(!t.yes()); break; }
                if (t.yes() && o.body != null && o.body.model.height * o.body.scale > 8) o.sink = 4;
                break;
            }
            case 11: { Thing o = thing(t); t.push(exists(o) && inView(where(o))); break; }
            case 12: t.push(inView(t.place())); break;
            case 194: { shaken = Math.max(0.05f, t.pop()); shakes = t.pop(); t.pop(); t.place(); shaking = shaken; break; } // shakes the view
            case 234: {                            // to a colour, over some seconds
                fadeRate = 1 / Math.max(0.05f, t.pop());
                int b = t.whole(), g = t.whole(), r = t.whole();
                fadeColour = (r & 255) << 16 | (g & 255) << 8 | b & 255;
                fadeTo = 1;
                break;
            }
            case 235: fadeRate = 1 / Math.max(0.05f, t.pop()); fadeTo = 0; break;
            case 236: t.push(fadeRate == 0); break;

            // talking
            case 13: {
                t.pop();
                t.pop();
                int which = t.whole();
                String[] s = text.said(which);
                t.pop();
                if (which < 2) break;              // no words at all
                Line l = new Line();
                l.speaker = s[0];
                l.text = s[1];
                l.key = s[2];
                l.left = Math.max(2.4f, 1.2f + l.text.length() * 0.065f);
                lines.add(l);
                break;
            }
            case 15: t.push(lines.isEmpty()); break;
            case 149: case 403: case 404: if (!lines.isEmpty()) host.hush(); lines.clear(); break;
            case 114:                              // one conversation at a time
                if (speaking == null) speaking = t.root();
                t.push(speaking == t.root());
                break;
            case 115: if (speaking == t.root()) endTalk(); break;
            case 116: t.push(speaking == null || speaking == t.root()); break;
            case 7: case 8: if (t.whole() == 1) goodOut = function == 7; else evilOut = function == 7; break; // a spirit comes out, or goes back in
            case 9: t.pop(); pointer = t.place(); pointing = t.whole(); break;
            case 10: t.pop(); pointer = where(thing(t)); pointing = t.whole(); break;
            case 131: t.pop(); pointer = null; break;
            case 490: t.push(!onIsle); break;

            // things
            case 24: { float[] p = t.place(); int type = t.whole(); t.push(create(t.whole(), type, p)); break; }
            case 245: { float[] p = t.place(); int type = t.whole(), kind = t.whole(); float size = t.pop();
                float turn = (float) Math.toRadians(t.pop());
                if (kind != 8) { int n = quests.create(kind, type, p, size <= 0 ? 1 : size, turn); if (n != 0) { t.push(n); break; } }
                Instance i = kind == 8 ? host.rock(type, p[0], p[2], turn) : null;
                if (i != null) { i.scripted = true; if (onIsle && size > 0) { i.scale = size; i.place(); } }
                t.push(i == null ? create(kind, type, p) : number(i));
                break;
            }
            case 23: { t.pop(); float[] p = t.place(); int type = t.whole(); t.push(find(t.whole(), type, p, 60)); break; }
            case 48: { boolean free = t.yes(); float r = t.pop(); float[] p = t.place(); int type = t.whole(); int kind = t.whole(); t.push(free ? loose(kind, type, p, r) : find(kind, type, p, r)); break; }
            case 18: { Thing o = thing(t); t.push(property(t.whole(), o)); break; }
            case 19: { float v = t.pop(); Thing o = thing(t); property(t.whole(), o, v); break; }
            case 20: t.push(where(thing(t))); break;
            case 21: { float[] p = t.place(); move(thing(t), p); break; }
            case 22: { float[] b = t.place(), a = t.place(); t.push((float) Math.hypot(a[0] - b[0], a[2] - b[2])); break; }
            case 144: { float[] p = t.place(); t.push(scene.terrain.heightAt(p[0], p[2]) - Terrain.SEA); break; }
            case 45: { int how = t.whole(); Thing o = thing(t); if (quests.trials.away(o, t.root().script.name)) break; if (how == 3 && o.body != null && o.body.placement.command.equals("CREATE_CITADEL")) quests.doom(o.body); else remove(o); break; }
            case 249: t.push(exists(thing(t))); break;
            case 16: { Thing o = thing(t); o.touch = clock + 2; if (o.clicked) o.seen = true; t.push(o.clicked); break; }
            case 265: {                            // the scroll that starts a challenge
                float[] p = t.place();
                int kind = t.whole();
                t.pop();
                Thing o = scroll(kind, p, t.root().script.name);
                if (o == null) return false;
                t.push(add(o));
                break;
            }
            case 161: { Thing o = thing(t); boolean on = t.yes(); if (o.body != null && scene.solids.takes(o.body)) scene.solids.movable(o.body, on); else if (o.body != null) o.body.fixed = !on; break; } // may be moved
            case 162: { Thing o = thing(t); boolean on = t.yes(); if (o.body != null) o.body.fixed = !on; break; } // may be picked up
            case 152: release(thing(t)); break;

            // people and creatures
            case 30: {
                float near = t.pop();
                float[] p = t.place();
                Thing o = thing(t);
                actor(o);
                if (o.flock != null) {
                    o.flock.x = p[0]; o.flock.z = p[2];
                    for (Thing m : o.flock.members) {
                        float[] q = o.flock.places.get(m);
                        float x = p[0] + (q == null ? 0 : q[0]), z = p[2] + (q == null ? 0 : q[1]);
                        if (m != o.flock.leader && m.puppet != null && !m.gone && (!m.puppet.ready() || Math.hypot(m.body.x - x, m.body.z - z) > 2)) m.puppet.walk(x, z, near + 0.3f);
                    }
                } else if (quests.blow(o, p)) { }
                else if (o.puppet != null) o.puppet.walk(p[0], p[2], near); else if (o.creature != null) {
                    double far = Math.hypot(o.creature.body.x - p[0], o.creature.body.z - p[2]);
                    if (!o.creature.guest && !o.creature.unchosen && far > 14 && Quests.lesson(t.root().script.name)) { // called for a lesson: it would be a long wait
                        float k = (float) (12 / far);
                        o.creature.hasty = true;
                        if (far > 20 && !inView(where(o))) o.creature.stand(p[0] + (o.creature.body.x - p[0]) * k, p[2] + (o.creature.body.z - p[2]) * k);
                    }
                    else o.creature.hasty = onIsle && (control || t.script.name.equals("MoveCreatureToDojoCave") || t.script.name.equals("WolfTrial")) && o.creature.guest && far > 30; // nobody wants to watch a whole journey
                    o.creature.walkTo(p[0], p[2]);
                }
                break;
            }
            case 31: { float[] p = t.place(); Thing o = thing(t); actor(o); if (o.puppet == null && o.creature == null && o.body != null && !o.body.held && !o.highlight) { o.body.yaw = (float) Math.atan2(p[0] - o.body.x, o.body.z - p[2]); o.body.place(); } else if (o.flock != null) { for (Thing m : o.flock.members) m.puppet.face(p[0], p[2]); } else if (o.puppet != null) o.puppet.face(p[0], p[2]); else if (o.creature != null) { if (onIsle && o.creature.guest) o.creature.heed(); o.creature.lookAt(p[0], p[2]); } break; }
            case 456: {
                int times = t.whole(), clip = t.whole();
                Thing o = thing(t);
                actor(o);
                if (o.puppet != null && scene.life != null) o.puppet.act(scene.life.clip(o.body, clip), times);
                else if (o.creature != null) o.creature.show(clip, times);
                break;
            }
            case 457: { t.pop(); float r = t.pop(); t.pop(); float[] p = t.place(); t.pop(); Thing o = thing(t); actor(o); if (o.puppet != null) o.puppet.wander(p[0], p[2], Math.max(4, r)); break; }
            case 61: { Thing o = thing(t); Boolean b = quests.brewed(o); t.push(b != null ? b : o.puppet != null ? o.puppet.ready() : o.creature == null || o.creature.ready()); break; }
            case 17: { int state = t.whole(); Thing o = thing(t); if (o.flock != null) o.flock.building = state == 244; if (state == 27 && onIsle && o.body != null && o.body.placement.command.equals("CREATE_NEW_ANIMAL") && actor(o) != null) { for (Thing g : things.values()) if (g.flock != null && !g.gone && g.flock.members.contains(o)) { o.puppet.roam(g.flock.x, g.flock.z, g.flock.most); break; } } if (state == 4 && actor(o) != null) o.puppet.still(); if (state == 27 && o.homeX != 0 && actor(o) != null) { o.puppet.home(o.homeX, o.homeZ); o.puppet.leave(); goers.add(o); } break; } // what someone is doing, by number: their health already says it
            case 72: {                             // one of a creature's hundreds of actions: they only watch the player for now
                Thing with = thing(t), at = thing(t);
                int what = t.whole();
                Thing o = thing(t);
                if (o.creature != null && scene.creatures.contains(o.creature) && quests.act(o.creature, what, at, with)) break;
                if (o.creature != null && scene.creatures.contains(o.creature) && (what == 64 || what == 67)) { hold(o.creature); if (what == 64 && at.body != null) o.creature.fetch(at.body); else o.creature.putDown(); break; }
                if (o.creature != null) { Camera c = host.camera(); o.creature.lookAt(c.x, c.z); }
                break;
            }
            case 80: { Thing o = thing(t); t.pop(); if (o.creature != null) host.chosen(o.creature); break; }
            case 39: { Instance h = scene.hand; t.push(grasp != null ? grasp : h == null ? new float[3] : new float[] {h.x, h.y, h.z}); break; }
            case 190: { boolean me = t.whole() == 1; t.push(!me ? 0 : menu ? mine : !scene.creatures.isEmpty() && !scene.creatures.get(0).guest && !scene.creatures.get(0).unchosen && !choosing() ? number(scene.creatures.get(0)) : 0); break; }

            // time and chance
            case 26: t.push((float) clock); break;
            case 139: { Thing o = new Thing(); o.began = clock; o.until = (float) clock + t.pop(); t.push(add(o)); break; }
            case 138: { float s = t.pop(); Thing o = thing(t); o.began = clock; o.until = (float) clock + s; if (o.body != null && scene.miracles != null) scene.miracles.dispenser(o.body, null, s); break; }
            case 140: t.push(Math.max(0, thing(t).until - (float) clock)); break;
            case 25: { float b = t.pop(), a = t.pop(); t.push((int) (a + Math.random() * (b - a + 1))); break; } // whole numbers, both ends included
            case 62: { int b = t.whole(), a = t.whole(); t.push(a + (int) (Math.random() * (b - a + 1))); break; }
            case 107: t.push(12); break;

            // the Challenge Room
            case 54: {
                int reminder = 0;
                for (int n = t.whole(); n > 0; n--) reminder = t.whole(); // there may be none
                t.pop();
                int title = t.whole();
                float good = t.pop(), success = t.pop();
                t.place();
                t.place();
                t.pop();
                int id = t.whole();
                entry(id, success, good, title, reminder);
                journal.entry(id).picture = host.picture();
                break;
            }
            case 55: t.push(t.whole() == 0 ? scene.morals.god : 0); break; // how good a god is
            case 56: { int who = t.whole(); float by = t.pop(); if (who == 0) scene.morals.moved(by); break; }
            case 231: {
                int reminder = 0;
                for (int n = t.whole(); n > 0; n--) reminder = t.whole(); // there may be none
                t.pop();
                int title = t.whole();
                float good = t.pop(), success = t.pop();
                entry(t.whole(), success, good, title, reminder);
                break;
            }

            // how the hand works
            case 259: { t.pop(); t.pop(); lesson(t.whole()); break; }
            case 260: { boolean over = lesson == null || cues == 0 && frame + 1 >= lesson.time.length; if (over) lesson = null; else if (cues > 0) cues = 0; t.push(over); break; }
            case 329: { boolean there = lesson == null || cues > 0; if (cues > 0) cues--; t.push(there); break; }
            case 327: { t.pop(); int n = t.whole(); Thing o = thing(t); if (o.highlight) o.sign = text.said(n)[2]; break; }

            // seen only as weather, light and influence: accepted, and nothing done
            case 122: case 123: break;
            case 42: host.music(0); break;
            case 41: t.pop(); quests.song(); host.music(t.whole()); break;
            case 40: { boolean there = t.yes(); float[] p = t.place(); int bank = t.whole(), n = t.whole(); if (!hurry) host.sound(n, bank, there ? p : null); break; } // or everywhere
            case 49: {                             // a burst of light
                float s = t.pop();
                float[] p = t.place();
                int type = t.whole();
                int what = type;
                Thing seen = new Thing();
                seen.x = p[0]; seen.y = p[1]; seen.z = p[2];
                seen.look = hurry || what < 0 || what >= VISUALS.length ? null : scene.effects.start(VISUALS[what], p[0], Math.max(p[1], scene.terrain.heightAt(p[0], p[2])), p[2], 1);
                if (seen.look != null) { seen.spent = (float) clock + (s > 0 ? s : 3); t.push(add(seen)); break; }
                if (!hurry) for (int i = 0; i < 40; i++) scene.sparks.add(org.openisle.world.Sparks.Kind.STAR, p[0], p[1] + 1, p[2], 0.5f, Math.min(3, 0.6f + s * 0.2f), 0xFFF0B0, 1).moving(org.openisle.world.Sparks.about(5), org.openisle.world.Sparks.any() * 6, org.openisle.world.Sparks.about(5)).bright();
                t.push(0);
                break;
            }
            case 50: { float s = t.pop(); Thing o = thing(t), g = new Thing(); t.pop(); g.glint = o; if (s >= 0) g.spent = (float) clock + Math.max(0.5f, s); t.push(add(g)); break; } // a sparkle round something
            case 57: case 58: {                    // power for the player, or none, round something or at a place
                boolean against = t.yes();
                t.pop();
                float r = t.pop();
                float[] p = function == 58 ? t.place() : null;
                Thing on = function == 57 ? thing(t) : null;
                org.openisle.world.Influence.Patch q = new org.openisle.world.Influence.Patch();
                q.r = r;
                q.against = against;
                if (p != null) { q.x = p[0]; q.z = p[2]; } else { q.on = on.body; q.x = on.x; q.z = on.z; }
                int n = place(new float[] {q.x, 0, q.z});
                things.get(n).patch = q;
                if (scene.villages != null && scene.villages.influence != null) scene.villages.influence.patches.add(q);
                t.push(n);
                break;
            }
            case 65: { int n = t.whole(); Thing o = thing(t); if (o.puppet != null && scene.life != null) o.puppet.gait(scene.life.clip(o.body, n)); break; }
            case 125: case 216: case 247: case 291: drop(t, function == 216 ? 4 : 2); break;
            case 248: {                            // a scroll that has been read opens out
                boolean active = t.yes();
                Thing o = thing(t);
                Model m = o.highlight && o.sign == null && o.body != null ? host.model(active ? Trials.read(o.scroll) : o.scroll) : null;
                if (m != null) { o.body.model = m; o.body.scale = 3 / Math.max(0.1f, host.model(o.scroll).height); }
                break;
            }
            case 68: { float share = t.pop(); boolean knows = t.yes(); int what = t.whole(), sort = t.whole(); quests.trials.teach(thing(t).creature, sort, what, knows ? share : 0); break; }
            case 106: { float h = t.pop(); if (menu || telling() || isle || greeting()) scene.hour = h; break; }
            case 113: case 136: case 198: case 281: t.pop(); break;
            case 126: t.push(true); break;         // whether the black bars have finished moving
            case 246: case 431: t.pop(); break;    // whether the spirits offer help; saving, which we do ourselves
            case 292: drop(t, 2); break;           // what may be left out of the picture
            case 377: { float s = t.pop(); Thing o = thing(t); if (o.body != null) { o.body.fade = 0.01f; fading.put(o, Math.max(0.1f, s)); } break; }
            case 416: drop(t, 3); break;           // a noise is to stop
            case 244: {                            // a village comes to believe in somebody
                float much = t.pop();
                int who = t.whole();
                Thing o = thing(t);
                if (who == 1 && much > 0 && scene.villages != null) for (org.openisle.world.Villages.Village v : scene.villages.all) if (Math.hypot(v.x - o.x, v.z - o.z) < 5) { scene.villages.claim(v); break; }
                break;
            }
            case 169: { float s = t.pop(); float[] p = t.place(); Thing o = thing(t); if (o.body != null) o.flung = new float[] {p[0], p[1], p[2], Math.max(0.1f, s)}; break; }
            case 117: drop(t, 6); break;
            case 118: { float hi = t.pop(), lo = t.pop(); t.pop(); t.pop(); quests.bolts(thing(t), lo, hi); break; } // how many seconds between bolts
            case 119: case 334: drop(t, 3); break;
            case 120: drop(t, 4); break;
            default: return quests.call(function, t);
        }
        return true;
    }

    private static void drop(Task t, int n) { while (n-- > 0) t.pop(); }

    private void move(Thing o, float[] p) {
        o.x = p[0]; o.y = p[1]; o.z = p[2];
        if (o.body == null) return;
        float ground = scene.terrain.heightAt(p[0], p[2]);
        if (o.creature != null) { o.creature.stand(p[0], p[2]); return; }
        o.body.x = p[0];
        o.body.z = p[2];
        o.body.y = o.puppet != null ? ground : ground + Math.max(0, o.body.placement.lift);
        o.body.light = scene.terrain.lightAt(p[0], p[2]);
        o.body.place();
        if (o.puppet != null) o.puppet.still();
    }

    /** A script has finished with it: people go back to ordinary lives. */
    private void release(Thing o) {
        if (o.creature != null && !o.creature.guest) o.creature.scripted = false;
        if (o.puppet == null) return;
        o.puppet = null;
        o.body.scripted = false;
        if (!o.body.hidden && o.body.health > 0 && scene.life != null) scene.life.adopt(o.body);
    }
}
