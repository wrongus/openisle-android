package org.openisle.creature;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.openisle.format.AnimationArchive.Clip;
import org.openisle.format.CreatureFiles;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ObjectInfo;
import org.openisle.world.Paths;
import org.openisle.world.Scene;
import org.openisle.world.Scene.Instance;
import org.openisle.world.Terrain;

/**
 * A creature that looks after itself. It picks its strongest desire, chooses something to do about it, walks
 * there and does it. Action names are the game's own; the choices are ours until opinions and learning exist.
 */
public final class Creature {
    /** One animation in an action, with something that happens partway through. */
    private static final class Beat {
        final String clip;
        final float seconds, at;                   // seconds 0 = play once through
        final Runnable effect;

        Beat(String clip, float seconds, float at, Runnable effect) {
            this.clip = clip;
            this.seconds = seconds;
            this.at = at;
            this.effect = effect;
        }
    }

    public final Species species;
    /** What sets its kind apart, or null. */
    final ObjectInfo.Breed breed;
    /** How strong it is for a blow: its kind, and what it has made of itself. */
    float might() { return strength + (breed == null ? 0.3f : breed.strength); }
    public final Mind mind;
    public final Instance body;
    final CreatureFiles files;
    /** How it moves, for what it has become. */
    CreatureFiles.Gait gait;
    private final Face face0;
    final Scene scene;
    final Paths paths;
    private final Model droppings;
    final Random random;
    private float goodness, fatness, strength, tall;

    Desire desire;
    /** Everything it can do beyond looking after itself. */
    public final Deeds deeds;
    public final Opinions opinions;
    private String action = "BeIdle", about = "", group = "";
    private Desire lastDesire;
    private String lastAction = "", lastKind = "", lastGroup = "";
    private float sinceAction;
    private Deque<float[]> route = new ArrayDeque<>();
    Instance target;                       // what it is walking to, if that is an object
    private float targetX, targetZ, reach, faceX, faceZ;
    private boolean face, asleep;
    private final Deque<Beat> beats = new ArrayDeque<>();
    private Beat beat;
    private float clock, sinceRoute, stuck;
    private boolean fired;
    private final Map<Desire, Float> giveUp = new EnumMap<>(Desire.class);

    public Creature(Species species, CreatureFiles files, ObjectInfo info, Scene scene, Paths paths, Model droppings, Opinions opinions, float x, float z, float tall) {
        this.opinions = opinions;
        this.species = species;
        this.files = files;
        gait = files.gait(0, 0);
        this.scene = scene;
        this.paths = paths;
        this.droppings = droppings;
        this.tall = tall;
        random = new Random(species.ordinal() * 7919L + 17);
        breed = info == null ? null : info.breed(species.number());
        mind = new Mind(info, random, breed == null ? new float[6] : breed.traits);
        deeds = new Deeds(this, info);
        Placement p = new Placement(Kind.CREATURE, "CREATE_CREATURE", species.title, x, z);
        body = new Instance(files.shape(0, 0, 0), p, scene.terrain.heightAt(x, z), 1);
        grow(tall);
        body.yaw = random.nextFloat() * 6.28f;
        body.pose.play(gait.clip("move.stand"), 0);
        body.place();
        face0 = new Face(files, body, false);
    }

    /** In a quest script's care: it does as it is told and thinks of nothing. */
    public boolean scripted;
    private float[] told;                          // where it has been told to go
    private Clip show;
    private int shows;
    private float shown, lookX, lookZ;
    private boolean looking;

    /** Somebody else's: a guide, who only ever does as a script says. */
    public boolean guest;
    /** One of those waiting to be chosen, or shown behind the menu: not the player's yet. */
    public boolean unchosen;
    /** The older creature a young one belongs to, and whether it goes about with it; or null. */
    public Creature master;
    public boolean follows = true;
    /** What it is doing with another, or null; the last such thing it thought of; and the last it saw through. */
    Together with;
    String lastTogether = "", done = "";
    /** The name of whatever it is doing with another, or null. */
    public String together() { return with == null ? null : with.action; }
    /** Sets about something with its young one or its elder, by the game's name for it. */
    public boolean together(String action) { Creature f = Together.friend(this, 200); return f != null && Together.ready(this) && Together.start(this, f, action, Desire.FRIENDS); }
    public String lastDone() { return done; }
    private boolean owing;                         // it has done something that those who look up to it may learn from
    /** What is left of its strength in a fight, 0 to 1. */
    public float vigour = 1;
    /** It has been called, and comes at a run. */
    public boolean hasty;
    /** A script has it go as fast as it can. */
    public boolean swift;
    /** The fight it is in, or null. */
    public Fight bout;
    Creature holder;                               // a bigger creature that has picked it up
    private Deque<float[]> way = new ArrayDeque<>(); // round what is between here and there, when told to go far
    private int[] after;
    private boolean dozing;

    public void walkTo(float x, float z) {
        if (told != null && told[0] == x && told[1] == z) return;
        told = new float[] {x, z};
        show = null;
        after = null;
        dozing = false;
        way.clear();
        if (Math.hypot(x - body.x, z - body.z) > 20) { Deque<float[]> r = paths.route(body.x, body.z, x, z, 4, 30); if (r != null) way = r; }
    }
    public void lookAt(float x, float z) {
        float up = 1;
        for (Creature c : scene.creatures) if (c != this && Math.hypot(c.body.x - x, c.body.z - z) < c.tall * 0.3f) up = c.tall * 0.8f;
        sight = new float[] {x, scene.terrain.heightAt(x, z) + up, z};
        lookX = x; lookZ = z; looking = true; }

    /** Breaks off whatever it was showing over and over. */
    public void heed() { if (show != null && (shows < 0 || shows > 1)) { show = null; after = null; } }

    void stop() { sight = null; hasty = false; told = null; show = null; after = null; looking = false; dozing = false; way.clear(); }

    /** Plays this one next. */
    public void then(int clip, int times) { after = new int[] {clip, times}; }

    public void then(String clip, int times) { then(files.number(clip), times); }

    /** Lies down and sleeps until told to do something else. */
    public void doze() { if (dozing) return; perform(files.number("static.start_sleep"), 1); then(files.number("static.sleep"), -1); dozing = true; }
    /** Falls, and lies where it fell. */
    public void fall() { perform(files.number("fight_extra.faint"), 1); then(files.number("static.sleep"), -1); dozing = true; }
    /** Whether it can stand at a place, or near enough. */
    public boolean canReach(float x, float z) { float[] p = paths.near(x, z); return p != null && Math.hypot(p[0] - x, p[1] - z) < 4; }
    public void rouse() { if (dozing) { perform(files.number("static.end_sleep"), 1); dozing = false; } else if (show != null && shows < 0) show = null; }
    public void sit() { perform(files.number("static.start_sit"), 1); then(files.number("static.sit"), 1); }
    /** Plays one of its animations by name, if it has it. */
    public String clipName(int n) { return files.called(n); }
    /** A movement that a script asks for by its number. Some have it let go of what it holds: the zebra drops his friend, and is ashamed of it. */
    public void show(int clip, int times) {
        perform(clip, times);
        if ((files.called(clip).startsWith("object_remove.put") || files.called(clip).equals("individual.embarrassed")) && deeds.holding() != null) { fetching = null; deeds.release(); }
    }
    public void perform(String clip, int times) { perform(files.number(clip), times); }
    /** Takes hold of another creature. */
    public void lift(Creature c) { perform("pickup.front_right", 1); then(files.number("object_keep.examine"), -1); c.stop(); c.holder = this; }
    /** Sets down whoever it had hold of. */
    public void lower() {
        for (Creature c : scene.creatures) if (c.holder == this) {
            c.holder = null;
            c.stand(body.x + (float) Math.sin(body.yaw) * tall * 0.4f, body.z - (float) Math.cos(body.yaw) * tall * 0.4f);
            perform("object_remove.put_down", 1);
        }
    }

    private int wish;                              // the one desire a script would have it feel, counted as the game does
    private float wishes;
    /** For so many seconds it wants just this. */
    public void want(int desire, float seconds) {
        wish = desire;
        wishes = seconds;
        Desire d = null;
        for (Desire o : Desire.values()) if (o.number == desire + 1) d = o;
        if (d != null) mind.add(d, 1);
    }
    public void please() { wishes = 0; }
    /** Whether it has been put in the mood for looking at things rather than eating them. */
    boolean gentle() { return wishes > 0 && (wish == 1 || wish == 6); }

    public float feels(Desire d) { return mind.level(d); }
    public void feel(Desire d, float v) { mind.add(d, v - mind.level(d)); }
    /** How many times it has eaten. */
    public int meals;
    /** Whether the player's hand is on it. */
    public boolean handled() { return handFor > 0; }
    /** What the player's last few strokes (more than 0) or slaps (less) came to, once the hand has left it. */
    public float verdict() { return handFor > 0 || lessonAge > 15 ? 0 : lessonSum; }

    /** Plays one of its animations, by its place in the game's list, so many times; -1 = over and over. */
    public void perform(int clip, int times) {
        Clip c = gait.clip(clip);
        if (c == null) return;
        told = null;
        way.clear();
        after = null;
        dozing = false;
        show = c;
        shows = times;
        shown = 0;
    }

    private Instance fetching;
    /** Goes and picks someone or something up, and keeps hold of it. */
    public void fetch(Instance i) { walkTo(i.x, i.z); fetching = i; }
    /** Puts down what it is holding. */
    public void putDown() { fetching = null; perform(files.number("object_remove.put_down"), 1); deeds.release(); }

    public boolean ready() { return bout != null && bout.told ? bout.idle(this) : told == null && after == null && (show == null || shows > 0 && shown >= shows * show.seconds); }

    /** Puts it somewhere at once, or as near as there is open ground. */
    public void stand(float x, float z) {
        float[] p = paths.near(x, z);
        body.x = p == null ? x : p[0];
        body.z = p == null ? z : p[1];
        told = null;
        show = null;
        cancel();
        ground();
        body.place();
    }

    private void obey(float dt) {
        handFor -= dt;
        lessonAge += dt;
        Clip c = gait.clip("move.stand");
        if (told != null) {
            while (!way.isEmpty() && Math.hypot(way.peek()[0] - body.x, way.peek()[1] - body.z) < 3 + tall * 0.2f) way.poll();
            float[] to = way.isEmpty() ? told : way.peek();
            float dx = to[0] - body.x, dz = to[1] - body.z, d = (float) Math.hypot(dx, dz);
            Clip w = gait.clip((fetching != null || hasty || swift) && gait.clip("move.run") != null ? "move.run" : "move.walk");
            float pace = pace(w) * dt;
            if (fetching != null) {
                told[0] = fetching.x; told[1] = fetching.z;
                if (fetching.hidden || fetching.held && !scripted) { fetching = null; told = null; }
                else if (fetching.held || scene.solids.moving(fetching)) d = 1e9f; // it waits until that comes to rest
                else if (d < Math.max(1, tall * 0.42f)) { Instance i = fetching; fetching = null; told = null; perform(files.number("pickup.front_right"), 1); deeds.hold(i); }
            }
            if (told == null || d > 1e8f) { }
            else if (to == told && d < Math.max(0.3f, pace)) { body.x = told[0]; body.z = told[1]; told = null; } // exactly there, which scripts wait for
            else {
                float off = turn(dx, dz, 3 * dt);
                pace *= Math.max(0.1f, 1 - off);
                body.x += Math.sin(body.yaw) * pace;
                body.z -= Math.cos(body.yaw) * pace;
                c = w;
            }
        } else if (show != null) {
            c = show;
            shown += dt;
            if (shows >= 0 && shown >= shows * show.seconds) { show = null; if (after != null) { int[] a = after; boolean d = dozing; perform(a[0], a[1]); dozing = d; } }
        }
        if (told == null && looking) looking = turn(lookX - body.x, lookZ - body.z, 2.5f * dt) > 0.05f;
        ground();
        body.pose.play(c, 0);
    }

    /** What it has done so far, for the scrolls in its cave. */
    public int people, animals, poos;

    /** A copy of its body standing at ease, for showing elsewhere. */
    public Instance portrait() {
        Instance i = new Instance(body.model, body.placement, 0, 1);
        i.scale = body.scale;
        Face f = new Face(files, i, true);
        f.nature = shows();
        f.real = body.scale;
        i.pose.play(gait.clip("extra_stands.relaxed") == null ? gait.clip("move.stand") : gait.clip("extra_stands.relaxed"), 0);
        return i;
    }

    /** How tall it is by rights, while a script has it another size; else 0. */
    public float really;

    /** Everything about it worth saving, except its opinions. */
    public List<String> record() {
        List<String> l = new ArrayList<>();
        l.add(String.join("\t", "body", "" + body.x, "" + body.z, "" + body.yaw, "" + (really > 0 ? really : tall / swollen), "" + goodness, "" + fatness, "" + strength, "" + people, "" + animals, "" + poos));
        l.addAll(mind.record());
        l.addAll(deeds.record());
        return l;
    }

    public void recall(List<String> lines) {
        cancel();
        action = "BeIdle";
        about = "";
        desire = null;
        lastAction = "";
        handFor = 0;
        mind.forget();
        deeds.forget();
        for (String s : lines) {
            String[] f = s.split("\t", -1);
            if (!f[0].equals("body") || f.length < 11) { mind.recall(f); deeds.recall(f); continue; }
            body.x = Float.parseFloat(f[1]);
            body.z = Float.parseFloat(f[2]);
            body.yaw = Float.parseFloat(f[3]);
            grow(Float.parseFloat(f[4]));
            look(Float.parseFloat(f[5]), Float.parseFloat(f[6]), Float.parseFloat(f[7]));
            people = Integer.parseInt(f[8]);
            animals = Integer.parseInt(f[9]);
            poos = Integer.parseInt(f[10]);
            ground();
            body.place();
        }
    }

    /** Takes on another's mind and build; its body and its size stay its own. */
    public void minded(List<String> other) {
        float x = body.x, z = body.z, yaw = body.yaw, size = tall / swollen, good = goodness;
        recall(other);
        body.x = x; body.z = z; body.yaw = yaw;
        grow(size);
        look(good, fatness, strength);
        ground();
        body.place();
    }

    public String action() { return action; }
    /** What the action is about, such as "tree 3", or "". */
    public String about() { return about; }
    public Desire desire() { return desire; }
    public float height() { return tall; }
    public float goodness() { return goodness; }
    public float fatness() { return fatness; }
    public float strength() { return strength; }

    /** Changes its looks. Each runs from -1 to 1. */
    public void look(float goodness, float fatness, float strength) {
        this.goodness = goodness;
        this.fatness = fatness;
        this.strength = strength;
        body.model = files.shape(goodness, fatness, strength);
        settle();
    }

    /** Moves from now on as what it has become would. */
    private void settle() {
        gait = files.gait(shows(), fatness);
        body.pose.change(c -> gait.clip(c.name));
        if (show != null) show = gait.clip(show.name);
        if (bout != null) bout.changed(this);
        face0.nature = shows();
    }

    /** Puts its skin on afresh, as after a tattoo. */
    public void dress() { body.model = files.shape(mood == 0 ? goodness : mood, fatness, might == 0 ? strength : might); }

    public void grow(float metres) {
        tall = metres;
        body.scale = tall / files.height;
        if (body.pose != null) body.pose.larger = files.larger(files.size(body.scale));
    }

    // ---- under a miracle

    private final Map<String, Float> spells = new java.util.TreeMap<>();
    private float swollen = 1, mood, might;        // how much larger; how much kinder; how much stronger
    private float itch;

    /** The miracles at work on it, and for how many seconds more. */
    public Map<String, Float> spells() { return spells; }

    /** A miracle meant for creatures. False if it is proof against them. */
    public boolean enchant(String name, float seconds) {
        if (name.equals("ANTI_SPELL")) { spells.clear(); spells.put(name, seconds); return true; }
        if (spells.containsKey("ANTI_SPELL")) return false;
        String[][] against = {{"BIG", "SMALL"}, {"STRONG", "WEAK"}, {"ANGRY", "COMPASSION"}, {"FAST", "FREEZE"}};
        for (String[] a : against) for (int i = 0; i < 2; i++) if (name.equals(a[i])) spells.remove(a[1 - i]);
        spells.put(name, seconds);
        return true;
    }

    private void spelled(float dt) {
        spells.replaceAll((n, t) -> t - dt);
        spells.values().removeIf(t -> t <= 0);
        float k = Math.min(1, dt * 1.5f), size = spells.containsKey("BIG") ? 1.7f : spells.containsKey("SMALL") ? 0.45f : 1;
        if (Math.abs(size - swollen) > 0.002f) { tall /= swollen; swollen += (size - swollen) * k; if (Math.abs(size - swollen) < 0.004f) swollen = size; grow(tall * swollen); }
        float m = spells.containsKey("COMPASSION") ? 1 : spells.containsKey("ANGRY") ? -1 : 0, s = spells.containsKey("STRONG") ? 1 : spells.containsKey("WEAK") ? -1 : 0;
        if (m != mood || s != might) {
            mood = m; might = s;
            body.model = files.shape(m == 0 ? goodness : m, fatness, s == 0 ? strength : s);
            settle();
        }
        body.ghost = spells.containsKey("INVISIBLE");
        if (spells.containsKey("ITCHY") && !scripted && (itch -= dt) < 0) { itch = 6; cancel(); action = "Itches"; play("individual.scratch", 4); }
    }

    public void step(float dt) {
        if (!spells.isEmpty() || swollen != 1 || body.ghost || mood != 0 || might != 0) spelled(dt);
        if (spells.containsKey("FREEZE")) return;
        gaze(dt);
        live(dt);
        tread();
    }

    private float trodX, trodZ;
    private int down;                              // the foot that is lower: 1 the right, 2 the left, 0 not known

    /** Leaves a print under a foot as it takes the weight. */
    private void tread() {
        float dx = body.x - trodX, dz = body.z - trodZ;
        if (files.foot < 0 || holder != null || body.held || dx * dx + dz * dz < 0.0004f * tall) return;
        trodX = body.x; trodZ = body.z;
        if (dx * dx + dz * dz > tall * tall) { down = 0; return; } // it was put here
        float[] b = body.model.bones() == null ? null : body.pose.bones(body.model.bones());
        int r = files.foot * 12, l = files.mirror == null || files.foot >= files.mirror.length ? r : files.mirror[files.foot] * 12;
        if (b == null || r + 11 >= b.length || l + 11 >= b.length || l == r) return;
        float margin = 0.004f * tall / body.scale, lower = b[l + 10] - b[r + 10];
        int now = lower < -margin ? 2 : lower > margin ? 1 : down;
        if (now != down && down != 0) {
            int o = (now == 2 ? l : r) + 9;
            float x = b[o] * body.scale, z = b[o + 2] * body.scale;
            scene.prints.leave(species.number(), height(), body.x + x * body.m[0] + z * body.m[6], body.z + x * body.m[2] + z * body.m[8], body.yaw, now == 2);
        }
        down = now;
    }

    private float[] sight;                         // what a script last had it look at

    /** Where its eyes turn, and how open they are. */
    private void gaze(float dt) {
        String now = body.pose.clip() == null ? "" : body.pose.clip().name;
        boolean out = asleep || now.equals("static.sleep") || now.equals("fight_extra.faint");
        face0.mode = out ? Face.Mode.SHUT : now.equals("individual.frightened") ? Face.Mode.WIDE : Face.Mode.CALM;
        face0.open = Math.max(-1, Math.min(0.73f, 1 - 2 * mind.level(Desire.TIREDNESS)));
        face0.watching = handled();                // whoever is touching it
        Instance at = bout != null ? bout.against(this).body : target;
        Creature elder = with != null ? with.a == this ? with.b : with.a : master; // a young one's eyes are on its master
        if (at == null && !scripted && elder != null && !elder.body.hidden && Together.gap(this, elder) < (with != null ? 200 : 90)) { face0.at = new float[] {elder.body.x, elder.body.y + elder.tall * 0.85f, elder.body.z}; face0.advance(dt); return; }
        face0.at = at != null ? new float[] {at.x, at.y + at.model.height * at.scale * 0.7f, at.z} : scripted ? sight : null;
        face0.advance(dt);
    }

    /** While it is doing something with another. False if that has just come to an end, or it has something of its own to do for it. */
    private boolean drawn(float dt) {
        if (with.a == this) with.step(dt);
        if (with == null) return false;
        if (!route.isEmpty()) walk(dt); else if (beat != null || !beats.isEmpty()) act(dt); else with.rest(this, dt);
        return true;
    }
    /** Leaves off whatever it is at, but not whom it is with. */
    void still() { route.clear(); beats.clear(); beat = null; target = null; face = false; asleep = false; }
    void fed(float food) { eat(food); }
    /** Squats for this long. */
    void squat(float seconds) {
        play("static.start_poo", 0);
        play("static.poo", seconds, 0.7f, () -> { mind.add(Desire.POO, -1); poos++; float back = tall * 0.15f; if (droppings != null) drop(body.x - (float) Math.sin(body.yaw) * back, body.z + (float) Math.cos(body.yaw) * back, tall / 7); });
        play("static.end_poo", 0);
    }

    private void live(float dt) {
        echoFor -= dt;
        for (int i = 0; i < seenTo.length; i++) seenTo[i] -= dt;
        boolean moving = !route.isEmpty();
        if (holder != null) { held(); return; }
        if (!guest) { mind.live(dt, moving, asleep); deeds.live(dt); }
        wishes -= dt;
        if (bout == null) vigour = Math.min(1, vigour + dt / 45); // it gets its breath back
        giveUp.replaceAll((d, t) -> t - dt);
        giveUp.values().removeIf(t -> t <= 0);
        if (action.equals("BeIdle")) sinceAction += dt; else sinceAction = 0;
        if (judged != 0 && master != null && bout == null && !scripted) heeds();
        if (bout != null) { }                      // which moves it about
        else if (scripted) obey(dt);
        else if (reacting(dt)) { deeds.touched(); }
        else if (with != null && drawn(dt)) { }
        else if (deeds.pulled()) { if (!route.isEmpty()) walk(dt); else body.pose.play(gait.clip("move.stand"), 0); }
        else if (!route.isEmpty()) walk(dt);
        else if (beat != null || !beats.isEmpty()) act(dt);
        else if (!deeds.more()) { if (owing) { owing = false; for (Creature c : scene.creatures) if (c.master == this) c.deeds.lesson(lastAction, lastDesire, lastKind, lastGroup); } if (!mothering()) think(); }
        deeds.shine(dt);
        deeds.grip();
        body.pose.advance(dt * (body.pose.clip() == null ? 1 : bout != null ? Fight.pace(body.pose.clip().name) : body.pose.clip().name.startsWith("move.") ? quick : 1));
        quick = 1;
        body.light += (scene.terrain.lightAt(body.x, body.z) - body.light) * Math.min(1, 2 * dt);
        body.place();
        clasp();
    }

    /** In a bigger creature's hands. */
    private void held() {
        float f = holder.tall * 0.3f, s = (float) Math.sin(holder.body.yaw), c = -(float) Math.cos(holder.body.yaw);
        body.x = holder.body.x + s * f;
        body.z = holder.body.z + c * f;
        body.y = holder.body.y + holder.tall * 0.5f;
        body.yaw = holder.body.yaw + (float) Math.PI;
        body.pose.play(gait.clip("individual.confused"), 0);
        body.pose.advance(0.016f);
        body.place();
    }

    // ---- deciding

    /** How far from its master a young one may be, which grows as it does. The numbers are openblack's (Creature/TykeFollow). */
    private float tether() { return 50 + Math.min(150, tall * 4); }
    private double apart() { return master == null || !follows || master.body.hidden ? 0 : Math.hypot(master.body.x - body.x, master.body.z - body.z); }
    /** In no state to be following anyone. */
    boolean unwell() { return body.health < 0.4f || mind.level(Desire.HUNGER) > 0.8f || mind.level(Desire.TIREDNESS) > 0.8f; }

    // What passes between the two is after openblack's Creature/TykeLearning and CreatureMindTyke (GPL-3.0).

    private String echo = "", echoKind = "", echoGroup = "";
    private float echoFor;
    private final float[] seenTo = new float[5];   // seconds until it will see to its young one's wounds, hunger or tiredness again; praise it; scold it

    /** Sets about copying what it has just seen done. */
    void copy(Desire d, String action, String kind, String group) {
        echo = action;
        echoKind = kind;
        echoGroup = group;
        echoFor = 40;
        if (d != null) mind.add(d, 1);
    }

    /** What it thinks of doing this, from -1 to 1: what it has been taught, and for a while what it has seen its master do. */
    float leaning(String action, String kind, String group) {
        float v = opinions.of(action, kind, group);
        if (echoFor > 0 && echo.equals(action) && (echoKind.equals(kind) || !group.isEmpty() && echoGroup.equals(group))) v += 1;
        return Math.max(-1, Math.min(1, v));
    }

    /** It keeps an eye on its young one, before it thinks of itself. True when there was something to do. */
    private boolean mothering() {
        Creature y = null;
        for (Creature c : scene.creatures) if (c.master == this) { y = c; break; }
        if (y == null || guest || scripted || unwell() || deeds.leash != null || y.scripted || y.asleep || y.body.hidden || Math.hypot(y.body.x - body.x, y.body.z - body.z) > 150) return false;
        if (y.body.health < 0.4f && seenTo[0] <= 0) { seenTo[0] = 30; if (deeds.aid("HEAL", y.body.x, y.body.z)) return true; }
        if (y.mind.level(Desire.HUNGER) > 0.6f && seenTo[1] <= 0) { seenTo[1] = 30; if (deeds.aid("FOOD", y.body.x, y.body.z)) return true; }
        if (y.mind.level(Desire.TIREDNESS) > 0.6f && seenTo[2] <= 0) { seenTo[2] = 30; y.mind.add(Desire.TIREDNESS, 1); desire = Desire.TIREDNESS; if (sleep()) return true; }
        return false;
    }

    /** What it would make of somebody doing this, from what it has been taught itself and, where someone is hurt, from its nature. */
    private float verdict(String action, String kind, String group, Desire d) {
        float v = opinions.of(action, kind, group) + (d == null ? 0 : 0.5f * mind.taught(d));
        if (CRUEL.contains(action) && !group.equals("animals")) v -= 0.6f * goodness;
        return Math.max(-1, Math.min(1, v));
    }
    private static final List<String> CRUEL = java.util.Arrays.asList("EatAlive", "Stomp", "Destroy", "Hurl", "CastFireball", "CastLightningBolt");

    private int judged;                            // by its master, just now: 1 for well done, -1 for a scolding

    /** Its master sees what the young one has set about, and lets it know. All it learns of right and wrong comes from this, or from the player's hand. */
    private void watched() {
        Creature m = master;
        if (m == null || with != null || m.with != null || scripted || deeds.leash != null || m.body.hidden || Math.hypot(m.body.x - body.x, m.body.z - body.z) > 90) return;
        float v = m.verdict(lastAction, lastKind, lastGroup, lastDesire);
        int way = v < -0.2f ? -1 : v > 0.2f ? 1 : 0;
        if (way == 0 || m.seenTo[way < 0 ? 4 : 3] > 0 || !m.tell(this, way)) return;
        m.seenTo[way < 0 ? 4 : 3] = way < 0 ? 5 : 20;
        judged = way;
        opinions.learn(lastAction, lastKind, lastGroup, way * (0.2f + 0.3f * Math.abs(v)));
        if (lastDesire != null) mind.teach(lastDesire, way * 0.12f);
    }

    /** Leaves whatever it was about, to praise its young one or scold it. False if it can't just now. */
    private boolean tell(Creature y, int way) {
        if (guest || scripted || with != null || asleep || bout != null || holder != null || handFor > 0 || deeds.engaged()) return false;
        cancel();
        action(way > 0 ? "NoticeHelpfulAction" : "ShowCreatureYouHateHim");
        face(y.body.x - body.x, y.body.z - body.z);
        play(way < 0 ? random.nextBoolean() ? "individual.taunt" : "individual.angry" : random.nextBoolean() ? "individual.happy" : "misc.aha", 2.5f);
        return true;
    }

    /** Takes its master's word to heart: a scolding stops it there and then. */
    private void heeds() {
        if (judged == 0) return;
        if (judged < 0) cancel();
        if (judged < 0) { action("BeIdle"); face(master.body.x - body.x, master.body.z - body.z); play("individual.sad", 2.5f); }
        else play("individual.feeling_nice", 1.5f);
        judged = 0;
    }

    private boolean trail() {
        double d = apart();
        if (d < tether() || unwell()) return false;
        if (d > 260) {                             // the game has it use teleport stones; ours just turns up
            float a = random.nextFloat() * 6.28f;
            stand(master.body.x + (float) Math.cos(a) * 25, master.body.z + (float) Math.sin(a) * 25);
            return false;
        }
        action = "FollowCreature";
        desire = null;
        return go(master.body.x, master.body.z, 12, 25);
    }

    private void think() {
        if (master != null && deeds.leash == null && trail()) return;
        face = false;
        target = null;
        about = "";
        if (deeds.bidden()) return;
        if (wishes > 0 && wish == 27) { action = "BeIdle"; play("individual.sad", 3); return; } // miserable, and going nowhere
        if (wishes > 0 && wish == 4) { nibble(); return; }
        Set<Desire> skip = giveUp.isEmpty() ? EnumSet.noneOf(Desire.class) : EnumSet.copyOf(giveUp.keySet());
        desire = mind.strongest(skip);
        if (desire == null) { idle(); return; }
        boolean ok;
        switch (desire) {
            case HUNGER: ok = feed(); break;
            case THIRST: ok = drink(); break;
            case TIREDNESS: ok = sleep(); break;
            case POO: ok = poo(); break;
            case CURIOSITY: ok = explore(); break;
            default: ok = deeds.act(desire); break;
        }
        if (!ok) {                                 // nothing to be done about it here: try again later
            giveUp.put(desire, 20f);
            idle();
        }
    }

    private void idle() {
        action = "BeIdle";
        String[] ways = {"extra_stands.relaxed", "individual.scratch", "move.stand", "individual.feeling_nice", "concurrent.yawn"};
        play(ways[random.nextInt(mind.level(Desire.TIREDNESS) > 0.2f ? 5 : 4)], 2 + random.nextFloat() * 3);
    }

    private static final class Meal {
        final Instance food;
        final String action, kind, group;
        final float score;

        Meal(Instance food, String action, String kind, String group, float score) {
            this.food = food;
            this.action = action;
            this.kind = kind;
            this.group = group;
            this.score = score;
        }
    }

    void action(String a) { action = a; about = ""; }
    /** Whether it is already on its way somewhere this near to here. */
    boolean heading(float x, float z, float within) { return !route.isEmpty() && Math.hypot(targetX - x, targetZ - z) < within; }
    /** Whether it is in the middle of something. */
    boolean busy() { return !route.isEmpty() || beat != null || !beats.isEmpty(); }
    /** Turns its nature a little. */
    public void sway(float by) { float g = Math.max(-1, Math.min(1, goodness + by)); if (Math.abs(g - shownGoodness) > 0.04f) { shownGoodness = g; look(g, fatness, strength); } goodness = g; }
    private float shownGoodness;
    /** A change to its nature that waits for the end of the turn; and specks still to be shed. */
    public float waiting, puffs;
    /** Its nature as its body has it, which a miracle may have changed. */
    public float shows() { return mood == 0 ? goodness : mood; }
    /** The desire it is seeing to, or null; and whoever it is about to eat, or has in its mouth, or null. */
    public Object[] deed() {
        if (scripted || asleep || desire == null || action.equals("BeIdle") || !busy()) return new Object[2];
        return new Object[] {desire, desire == Desire.HUNGER && target != null && target.placement.kind == Kind.VILLAGER ? target : null};
    }
    /** What a script calls it, or null. */
    public String name;
    public String name() { return name == null ? species.title : name; }
    /** The Brotherhood's band, while it wears one. */
    private Instance band;
    public boolean banded() { return band != null; }

    public void band(Model m) {
        if (band != null) { scene.instances.remove(band); band = null; }
        if (m == null || files.hand < 0) return;
        band = new Instance(m, new Placement(Kind.OBJECT, "CREATE_TOOL", "band", body.x, body.z), body.y, 1);
        band.fixed = band.scripted = true;
        scene.instances.add(band);
        clasp();
    }

    /** Keeps the band on its limb. The places and sizes for each kind are openblack's (CreatureMarkLooks, GPL-3.0). */
    private void clasp() {
        if (band == null) return;
        if (!scene.creatures.contains(this)) { scene.instances.remove(band); band = null; return; }
        band.hidden = body.hidden || body.ghost;
        float limb = 0.3f, other = 0.7f, size = 1, up = 0, back = 0;
        int end = files.hand, behind = 0;
        switch (species) {
            case TIGER: limb = 0.1f; other = 0.9f; size = 0.5f; break;
            case LEOPARD: case WOLF: case LION: case HORSE: end = files.mirror[files.foot]; behind = 2; limb = 0.9f; other = 0.1f; size = 0.65f; up = -0.375f; break;
            case TORTOISE: case BEAR: limb = 0.05f; other = 0.95f; size = 0.3f; back = -0.172f; break;
            case CHIMP: size = 0.5f; break;
            case MANDRILL: end = files.mirror[files.hand]; back = -0.26f; break;
            case CHICKEN: end = files.mirror[files.foot]; limb = other = 0.5f; size = 0.5f; up = -0.8f; back = -0.4f; break;
            case CROCODILE: size = 0.82f; break;
            default: break;
        }
        float[] b = body.pose.bones(body.model.bones());
        if (b == null || end < 1 || end < behind) return;
        int a = (end - 1) * 12, c = (end - behind) * 12;
        float big = tall / 15;                     // a creature of size one stands fifteen metres
        float[] axes = new float[9];
        for (int i = 0; i < 3; i++) {
            float[] v = new float[3];
            for (int k = 0; k < 3; k++) v[k] = b[a + i * 3] * body.m[k] + b[a + i * 3 + 1] * body.m[3 + k] + b[a + i * 3 + 2] * body.m[6 + k];
            float l = Math.max(1e-6f, (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]));
            for (int k = 0; k < 3; k++) axes[i * 3 + k] = v[k] / l;
        }
        float[] p = new float[3];
        for (int k = 0; k < 3; k++) for (int j = 0; j < 3; j++) p[k] += (b[a + 9 + j] * limb + b[c + 9 + j] * other) * body.scale * body.m[j * 3 + k];
        band.x = body.x + p[0] + big * (axes[3] * up - axes[6] * back);
        band.y = body.y + p[1] + big * (axes[4] * up - axes[7] * back);
        band.z = body.z + p[2] + big * (axes[5] * up - axes[8] * back);
        band.scale = big * 4 * size;
        band.light = body.light;
        System.arraycopy(axes, 0, band.m, 0, 9);
    }

    /** Whether it has a movement of this name. */
    public boolean has(String clip) { return gait.clip(clip) != null; }
    /** How long into bowling it lets go. */
    public float letsGo() { return files.bowls > 0 ? files.bowls : 0.8f; }

    /** Where its right hand is, or null if that isn't known. */
    float[] palm() {
        float[] b = files.hand < 0 ? null : body.pose.bones(body.model.bones());
        if (b == null) return null;
        int o = files.hand * 12 + 9;
        float x = b[o] * body.scale, y = b[o + 1] * body.scale, z = b[o + 2] * body.scale;
        return new float[] {body.x + x * body.m[0] + y * body.m[3] + z * body.m[6], body.y + x * body.m[1] + y * body.m[4] + z * body.m[7], body.z + x * body.m[2] + y * body.m[5] + z * body.m[8]};
    }

    /** Somewhere about its body: one of its bones. */
    public float[] spot() {
        float[] b = body.model.bones() == null ? null : body.pose.bones(body.model.bones());
        if (b == null) return new float[] {body.x, body.y + tall * random.nextFloat(), body.z};
        int o = random.nextInt(b.length / 12) * 12 + 9;
        float x = b[o] * body.scale, y = b[o + 1] * body.scale, z = b[o + 2] * body.scale;
        return new float[] {body.x + x * body.m[0] + y * body.m[3] + z * body.m[6], body.y + x * body.m[1] + y * body.m[4] + z * body.m[7], body.z + x * body.m[2] + y * body.m[5] + z * body.m[8]};
    }
    boolean sleeping() { return asleep; }
    void heal(float by) { body.health = Math.min(1, body.health + by); }
    Clip clip(String name) { return gait.clip(name); }

    /** Weighs up what is around: its nature, what it has been taught, how far it is, and a little whim. */
    boolean feed() {
        if (species.trees > 0.3f && deeds.knows(Deeds.FIELD) && random.nextFloat() < 0.5f && deeds.graze()) return true;
        List<Meal> menu = new ArrayList<>();
        for (Instance i : nearest(i -> i.placement.command.equals("CREATE_NEW_TREE"), 8)) weigh(menu, i, "EatFromTree", "a tree", "trees", species.trees);
        for (Instance i : nearest(i -> i.placement.kind == Kind.ANIMAL && i.placement.type < 11, 14)) weigh(menu, i, "EatAlive", name(i), "animals", species.animals);
        for (Instance i : nearest(i -> i.placement.kind == Kind.VILLAGER, 8)) weigh(menu, i, "EatAlive", "a villager", "villagers", species.villagers);
        menu.sort((a, b) -> Float.compare(b.score, a.score));
        float least = mind.level(Desire.HUNGER) > 0.9f ? -0.3f : 0.05f; // starving creatures are less fussy
        for (int i = 0; i < Math.min(8, menu.size()); i++) {
            Meal m = menu.get(i);
            if (m.score < least) return false;
            if (take(m)) return true;
        }
        return false;
    }

    private boolean edible(Instance i) {
        if (i.hidden || i == body) return false;
        if (i.placement.command.equals("CREATE_HEAP")) return scene.villages != null && scene.villages.amount(i) > 0;
        if (i.scripted) return false;
        return i.placement.kind == Kind.VILLAGER || i.placement.kind == Kind.ANIMAL && i.placement.type < 11 || i.placement.command.equals("CREATE_NEW_TREE");
    }

    /** So hungry that it will try whatever has been put near it. */
    private void nibble() {
        desire = Desire.HUNGER;
        Instance best = null;
        for (Instance i : scene.instances) if (!i.held && edible(i) && dist(i) < 16 && (i.placement.kind != Kind.TREE || Math.hypot(i.x - i.placement.x, i.z - i.placement.z) > 3) && (best == null || dist(i) < dist(best))) best = i;
        if (best != null && feed(best)) return;
        action = "BeIdle";
        play("individual.hungry", 3);
    }

    /** Food held out to it. True if it takes it. */
    public boolean offer(Instance i) {
        if (scripted || asleep || bout != null || deeds.holding() != null || !edible(i)) return false;
        cancel();
        desire = Desire.HUNGER;
        boolean heap = i.placement.command.equals("CREATE_HEAP"), tree = i.placement.kind == Kind.TREE;
        begin(tree ? "EatFromTree" : heap ? "EatFromFoodPile" : "EatAlive", tree ? "a tree" : heap ? "grain" : name(i), tree ? "trees" : heap ? "things" : group(i));
        deeds.hold(i);
        play("pickup.from_hand", 0);
        play("object_remove.eat", 0, 0.6f, () -> {
            deeds.eaten();
            if (heap) scene.villages.forget(i);
            i.hidden = true;
            if (i.placement.kind == Kind.VILLAGER) { people++; if (scene.villages != null) scene.morals.by(this, () -> scene.villages.killed(i, org.openisle.world.Morality.ANIMAL)); } else if (i.placement.kind == Kind.ANIMAL) animals++;
            eat(i.placement.kind == Kind.VILLAGER ? 0.35f : 0.65f);
        });
        return true;
    }

    /** Eats what it has been given to eat. */
    boolean feed(Instance i) {
        boolean tree = i.placement.kind == Kind.TREE;
        if (i.placement.command.equals("CREATE_HEAP")) {
            if (!go(i.x, i.z, tall * 0.5f, tall + 3)) return false;
            target = i;
            begin("EatFromFoodPile", "grain", "things");
            play("pickup.front_right", 0);
            play("object_remove.eat", 0, 0.6f, () -> { if (scene.villages.gather(i, 300) > 0) eat(0.4f); });
            return true;
        }
        return take(new Meal(i, tree ? "EatFromTree" : "EatAlive", tree ? "a tree" : name(i), tree ? "trees" : group(i), 1));
    }

    private boolean take(Meal m) {
        boolean tree = m.group.equals("trees");
        if (!go(m.food.x, m.food.z, tall * (tree ? 0.45f : 0.4f))) return false;
        target = m.food;
        begin(m.action, m.kind, m.group);
        if (tree) {
            play("pickup.front_right", 0);
            play("object_remove.eat", 0, 0.6f, () -> eat(0.3f));
            play("pickup.front_left", 0);
            play("object_remove.eat", 0, 0.6f, () -> eat(0.3f));
        } else {
            play("pickup.front_right", 0, 0.5f, () -> {
                m.food.hidden = true;
                if (m.group.equals("villagers")) { people++; if (scene.villages != null) scene.villages.killed(m.food, org.openisle.world.Morality.ANIMAL); } else animals++;
            });
            play("object_remove.eat", 0, 0.6f, () -> eat(m.group.equals("villagers") ? 0.35f : 0.65f));
        }
        return true;
    }

    private void weigh(List<Meal> menu, Instance i, String action, String kind, String group, float nature) {
        float taught = leaning(action, kind, group);
        if (taught < -0.6f && mind.level(Desire.HUNGER) < 0.97f) return; // firmly learned not to
        menu.add(new Meal(i, action, kind, group, nature + 1.3f * taught + 0.45f * random.nextFloat() - dist(i) / 500));
    }

    private void eat(float food) {
        meals++;
        mind.add(Desire.HUNGER, -food);
        mind.add(Desire.POO, food * 0.45f);
    }

    boolean drink() {
        List<float[]> w = new ArrayList<>(scene.water);
        w.sort((a, b) -> Double.compare(Math.hypot(a[0] - body.x, a[1] - body.z), Math.hypot(b[0] - body.x, b[1] - body.z)));
        float[] s = paths.shore(body.x, body.z);
        double sea = s == null ? Double.MAX_VALUE : Math.hypot(s[0] - body.x, s[1] - body.z);
        boolean there = false;
        for (int i = 0; i < Math.min(5, w.size()) && !there; i++) {
            float[] p = w.get(i);
            if (Math.hypot(p[0] - body.x, p[1] - body.z) > sea || !go(p[0], p[1], 2)) continue;
            there = true;
            begin("DrinkFromStream", "", "");       // our own name: the game's list only has the sea
            face((float) Math.sin(body.yaw), -(float) Math.cos(body.yaw));
        }
        if (!there) {
            if (s == null || !go(s[0], s[1], 2)) return false;
            begin("DrinkFromTheSea", "", "");
            face(s[2], s[3]);
        }
        play("individual.drink", 7, 1, () -> {
            mind.add(Desire.THIRST, -1);
            mind.add(Desire.POO, 0.08f);
        });
        return true;
    }

    private boolean sleep() {
        String where = place("SleepOnTheSpot");
        if (where == null) return false;
        begin("SleepOnTheSpot", where, "");
        play("static.start_sleep", 0, 1, () -> asleep = true);
        play("static.sleep", Math.max(12, mind.level(Desire.TIREDNESS) * 45), 1, () -> asleep = false);
        play("static.end_sleep", 0);
        return true;
    }

    /** Leaves some poo lying here. */
    public void drop(float x, float z, float size) {
        if (droppings == null) return;
        Placement p = new Placement(Kind.OBJECT, "CREATE_MOBILEOBJECT", "Mobile Lump of Poo", x, z);
        Instance i = new Instance(droppings, p, scene.terrain.heightAt(x, z), 1);
        i.scale = size;
        i.place();
        scene.instances.add(i);
    }

    private boolean poo() {
        String where = place("Q9Poo");
        if (where == null) return false;
        begin("Q9Poo", where, "");
        play("static.start_poo", 0);
        play("static.poo", 4, 0.7f, () -> {
            mind.add(Desire.POO, -1);
            poos++;
            if (droppings == null) return;
            float back = tall * 0.15f, x = body.x - (float) Math.sin(body.yaw) * back, z = body.z + (float) Math.cos(body.yaw) * back;
            drop(x, z, tall / 7);
        });
        play("static.end_poo", 0);
        return true;
    }

    private boolean explore() {
        if (random.nextFloat() < 0.17f * (1 + opinions.of("LookOutToSea", "", ""))) {
            float[] s = paths.shore(body.x, body.z);
            if (s != null && go(s[0], s[1], 2)) {
                begin("LookOutToSea", "", "");
                face(s[2], s[3]);
                play("extra_stands.relaxed", 6, 0.8f, () -> mind.add(Desire.CURIOSITY, -0.8f));
                return true;
            }
        }
        Instance best = null;
        float score = 0;
        for (Instance i : nearest(i -> i.placement.kind != Kind.TREE && i.placement.kind != Kind.CREATURE && i.placement.kind != Kind.PLANNED && !i.placement.command.equals("CREATE_STREAM")
                && !(i.placement.kind == Kind.ANIMAL && i.placement.type >= 11), 60)) {
            float s = mind.interest(kind(i)) * (0.4f + random.nextFloat()) / (1 + dist(i) / 120)
                    * (1 + 0.95f * opinions.of("ExamineByLooking", name(i), group(i)));
            if (s > score) { score = s; best = i; }
        }
        if (best == null) return false;
        Instance thing = best;
        if (!go(thing.x, thing.z, tall * 0.5f + Math.min(8, thing.model.radius * thing.scale * 0.6f))) return false;
        target = thing;
        begin("ExamineByLooking", name(thing), group(thing));
        boolean fresh = mind.interest(kind(thing)) == 1;
        play(fresh ? "individual.confused" : "extra_stands.relaxed", 3.5f);
        play(random.nextInt(3) == 0 ? "individual.feel_playful" : random.nextBoolean() ? "individual.happy" : "move.stand", 2.5f, 0.9f, () -> {
            mind.add(Desire.CURIOSITY, -0.9f);
            mind.examined(kind(thing));
        });
        return true;
    }

    // ---- helpers for choosing

    interface Test { boolean ok(Instance i); }

    float dist(Instance i) { return (float) Math.hypot(i.x - body.x, i.z - body.z); }

    List<Instance> nearest(Test t, int most) {
        List<Instance> l = new ArrayList<>();
        for (Instance i : scene.instances) if (!i.hidden && !i.held && !i.scripted && i != body && t.ok(i) && dist(i) < 700 && deeds.allows(i.x, i.z)) l.add(i);
        l.sort((a, b) -> Float.compare(dist(a), dist(b)));
        return l.size() > most ? new ArrayList<>(l.subList(0, most)) : l;
    }

    /** Starts on something, remembering what it was in case the player has feelings about it. */
    void begin(String action, String kind, String group) {
        this.action = action;
        about = kind;
        this.group = group;
        sinceAction = 0;
        stuck = 0;
        lastAction = action;
        lastKind = kind;
        lastGroup = group;
        lastDesire = desire;
        owing = true;
        watched();
    }

    boolean village(float x, float z) {
        for (Instance i : scene.instances) if (i.placement.kind == Kind.BUILDING && Math.hypot(i.x - x, i.z - z) < 45) return true;
        return false;
    }

    /**
     * Whether here will do for this, given what it has been taught, moving off first if not. Returns the kind
     * of place, or null to hold on for now.
     */
    private String place(String act) {
        String in = "in the village", out = "in the wild";
        float a = opinions.of(act, in, ""), b = opinions.of(act, out, "");
        boolean here = village(body.x, body.z);
        String now = here ? in : out;
        if ((here ? a - b : b - a) > -0.2f) {
            return (here ? a : b) < -0.5f && desire != null && mind.level(desire) < 0.93f ? null : now;
        }
        for (int i = 0; i < 14; i++) {             // the other sort of place is better: look for one
            double t = random.nextDouble() * 2 * Math.PI, r = 50 + random.nextDouble() * 140;
            float x = body.x + (float) (Math.cos(t) * r), z = body.z + (float) (Math.sin(t) * r);
            if (village(x, z) != here && go(x, z, 4)) return here ? out : in;
        }
        return now;
    }

    static String group(Instance i) {
        return i.placement.kind == Kind.ANIMAL ? "animals" : i.placement.kind == Kind.VILLAGER ? "villagers"
                : i.placement.kind == Kind.BUILDING ? "buildings" : "things";
    }

    // ---- the player's hand

    private static final float MEMORY = 15;        // seconds after which it no longer knows what a slap was for
    private String handClip;
    private float handFor, handX, handZ, lessonAge = 99, lessonSum;
    private String lesson = "";

    /** Pays attention while being touched: stops and turns to the player. */
    public void attend(float dx, float dz) {
        handX = dx;
        handZ = dz;
        if (handFor <= 0.25f) handFor = 0.25f;
        if (handClip == null) handClip = "move.stand";
    }

    /** Stroked at a height from 0 (feet) to 1 (head), for a moment. */
    public void stroke(float height, float dt, float dx, float dz) {
        String c = height > 0.74f ? "reward.head" : height > 0.58f ? "reward.armpit_r" : height > 0.3f ? "reward.belly" : "reward.foot_r";
        if (asleep) c = "static.sleep";            // carries on dozing, contentedly
        handClip = c;
        attend(dx, dz);
        handFor = 0.7f;
        judge(dt * 0.3f);
    }

    public void slap(float height, boolean hard, float dx, float dz) {
        handClip = "punish." + (height > 0.7f ? "head" : height > 0.32f ? "waist" : "feet") + (hard ? "_slap_r" : "_gentle_r");
        attend(dx, dz);
        Clip c = gait.clip(handClip);
        handFor = c == null ? 1 : Math.min(2.5f, c.seconds);
        judge(hard ? -0.34f : -0.17f);
        if (desire != null) giveUp.put(desire, 12f); // whatever it was up to, it stops
        cancel();
        action = "BeIdle";
        about = "";
    }

    public void letGo() { opinions.save(); }

    /** Credits what it is doing, or was doing just now, with the player's approval or displeasure. */
    private void judge(float amount) {
        if (lessonAge > 4 || lessonSum * amount < 0) lessonSum = 0;
        lessonAge = 0;
        lessonSum += amount;
        if (lastAction.isEmpty() || sinceAction > MEMORY) {
            lesson = amount > 0 ? "enjoys it, but doesn't connect it with anything" : "doesn't know what that was for";
            return;
        }
        opinions.learn(lastAction, lastKind, lastGroup, amount);
        if (lastDesire != null) deeds.taught(lastDesire, mind.teach(lastDesire, amount * 0.35f));
        lesson = (lessonSum > 0 ? "good: " : "bad: ") + Opinions.words(lastAction, lastKind);
    }

    /** What the last few strokes or slaps taught it, or "". */
    public String lesson() { return lessonAge < 8 ? lesson : ""; }

    /** Reacts to the hand. Returns true while that is all it is doing. */
    private boolean reacting(float dt) {
        lessonAge += dt;
        if (handFor <= 0) { handClip = null; return false; }
        handFor -= dt;
        if (!asleep) turn(handX, handZ, 2.5f * dt);
        Clip c = gait.clip(handClip);
        body.pose.play(c == null ? gait.clip("move.stand") : c, 0);
        return true;
    }

    static String kind(Instance i) { return i.placement.key.isEmpty() ? i.placement.command + i.placement.type : i.placement.key; }

    private static final String[] ANIMALS = {"a lion", "a tiger", "a wolf", "a leopard", "a sheep", "a sheep", "a tortoise", "a zebra", "a cow", "a horse", "a pig"};

    static String name(Instance i) {
        if (i.placement.kind == Kind.ANIMAL) return i.placement.type < ANIMALS.length ? ANIMALS[Math.max(0, i.placement.type)] : "a bird";
        if (i.placement.kind == Kind.VILLAGER) return "a villager";
        String c = i.placement.command;
        if (c.contains("LANTERN")) return "a lantern";
        if (c.contains("MOBILE_STATIC")) return i.placement.type > 1 ? "a rock" : "an object";
        if (c.contains("TREE")) return "a tree";
        String n = i.placement.key.isEmpty() ? i.placement.label().replaceAll(" \\d+$", "") : i.placement.key.toLowerCase().replace('_', ' ');
        return ("aeiou".indexOf(n.charAt(0)) < 0 ? "a " : "an ") + n;
    }

    // ---- moving

    boolean go(float x, float z, float reach) { return go(x, z, reach, reach); }

    /** As near as it can get, if there is no way right up to it. */
    boolean go(float x, float z, float reach, float enough) {
        if (!deeds.allows(x, z)) return false;
        Deque<float[]> r = paths.route(body.x, body.z, x, z, reach, enough);
        if (r == null) return false;
        route = r;
        targetX = x;
        targetZ = z;
        this.reach = reach;
        sinceRoute = 0;
        if (route.isEmpty()) route.add(new float[] {body.x, body.z});
        return true;
    }

    /** Straight there, through whatever is in the way. */
    void straight(float x, float z) { route.clear(); route.add(new float[] {x, z}); targetX = x; targetZ = z; reach = 1; sinceRoute = 0; }

    /** Dragged a little way straight towards somewhere, when there is no walking there. */
    void haul(float x, float z) {
        float dx = x - body.x, dz = z - body.z, d = Math.max(0.1f, (float) Math.hypot(dx, dz)), s = Math.min(8, d) / d;
        if (scene.terrain.heightAt(body.x + dx * s, body.z + dz * s) < Terrain.SEA) return;
        route.clear();
        route.add(new float[] {body.x + dx * s, body.z + dz * s});
    }

    void face(float dx, float dz) { face = true; faceX = dx; faceZ = dz; }

    /** Metres a second, walking and running, for how tall it is: openblack's finding (Creature/CreatureLocomotion, GPL-3.0). Its kind makes no difference. */
    private float briskly() { return 8 * size(); }
    private float size() { return spells.containsKey("FAST") ? 2 : 0.875f * tall / 12 + 0.25f; }
    private float quick = 1;                       // how much faster than drawn its legs have to go to keep up

    private float pace(Clip c) {
        float v = c.name.equals("move.run") ? 22 * size() : briskly(), drawn = c.speed() * body.scale;
        quick = drawn > 0.01f ? Math.max(0.4f, Math.min(3, v / drawn)) : 1;
        return v;
    }

    private void walk(float dt) {
        if (target != null && (target.hidden || target.held)) { cancel(); return; } // somebody else got there first
        if (target != null) {
            sinceRoute += dt;
            if (sinceRoute > 2 && Math.hypot(target.x - targetX, target.z - targetZ) > 4 && !go(target.x, target.z, reach)) { if (!target.scripted) { cancel(); return; } straight(target.x, target.z); }
        }
        double left = target == null ? Double.MAX_VALUE : Math.hypot(target.x - body.x, target.z - body.z);
        float[] p = route.peek();
        float dx = p[0] - body.x, dz = p[1] - body.z, d = (float) Math.hypot(dx, dz);
        boolean last = route.size() == 1;
        if (left < reach || d < (last ? 1.5f : 3)) {
            if (left < reach) route.clear(); else route.poll();
            if (route.isEmpty()) return;
            p = route.peek();
            dx = p[0] - body.x;
            dz = p[1] - body.z;
        }
        if (master != null && with == null && deeds.leash == null && !action.equals("FollowCreature") && apart() > tether() + 20 && !unwell()) { cancel(); return; }
        boolean hurry = action.equals("FollowCreature") || deeds.hurried() || desire != null && mind.level(desire) > 0.85f && desire != Desire.CURIOSITY;
        Clip c = gait.clip(hurry && gait.clip("move.run") != null ? "move.run" : "move.walk");
        body.pose.play(c, 0);
        float off = turn(dx, dz, 2.2f * dt), pace = Math.max(pace(c), action.equals("FollowCreature") && master != null ? master.briskly() : 0) * dt * Math.max(0.1f, 1 - off * 0.8f);
        if (with != null && with.b == this && with.a.height() > tall * 1.4f) pace = Math.max(pace, with.a.briskly() * dt * 0.9f); // the small one keeps up
        body.x += Math.sin(body.yaw) * pace;
        body.z -= Math.cos(body.yaw) * pace;
        ground();
        stuck += dt;
        if (stuck > 240) {                         // it keeps getting away: think of something else
            if (desire != null) giveUp.put(desire, 20f);
            cancel();
        }
    }

    void ground() { body.y = Math.max(Terrain.SEA - tall * 0.1f, scene.terrain.heightAt(body.x, body.z)); }

    float turn(float dx, float dz, float rate) {
        double off = Math.IEEEremainder(Math.atan2(dx, -dz) - body.yaw, 2 * Math.PI);
        body.yaw += (float) Math.max(-rate, Math.min(rate, off));
        return (float) Math.abs(off);
    }

    void cancel() {
        if (with != null) { with.end(); return; }
        if (deeds != null) deeds.stop();
        owing = false;
        route.clear();
        beats.clear();
        beat = null;
        target = null;                             // or it would stop as soon as it was near the last thing
        face = false;
        asleep = false;
    }

    // ---- doing

    void play(String clip, float seconds) { play(clip, seconds, 2, null); }

    void play(String clip, float seconds, float at, Runnable effect) { beats.add(new Beat(clip, seconds, at, effect)); }

    private void act(float dt) {
        if (beat == null) {
            if (target != null && !face) face(target.x - body.x, target.z - body.z);
            if (face && turn(faceX, faceZ, 2.5f * dt) > 0.15f) { body.pose.play(gait.clip("move.stand"), 0); return; }
            beat = beats.poll();
            clock = 0;
            fired = false;
        }
        Clip c = gait.clip(beat.clip);
        if (c == null) c = gait.clip("move.stand"); // this species has no such animation
        body.pose.play(c, 0);
        float length = beat.seconds > 0 ? beat.seconds : c.seconds;
        clock += dt;
        if (!fired && beat.effect != null && clock >= length * beat.at) { fired = true; beat.effect.run(); }
        if (clock < length) return;
        if (!fired && beat.effect != null) beat.effect.run();
        beat = null;
        if (beats.isEmpty()) { face = false; target = null; }
    }
}
