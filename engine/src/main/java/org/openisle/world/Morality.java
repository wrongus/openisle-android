package org.openisle.world;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import org.openisle.creature.Creature;
import org.openisle.creature.Desire;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.ObjectInfo;
import org.openisle.format.ObjectInfo.Morals;
import org.openisle.world.Scene.Instance;

/**
 * How good or evil the player's god and the creature are, from -1 to 1, and what moves them. Every number comes from
 * info.dat. The rules are ported from openblack (GPL-3.0): AlignmentSystem, AreaEffect, TreeAlignment,
 * CreatureDeedAlignment, CreatureAlignmentMotes, VillagerDeathRules, GuidanceRules and the resource stores.
 *
 * What is done adds to a change that waits. Each turn, a tenth of a second, what waits is held to one whole, moves the
 * alignment by that share of a small step, and is gone: so no single deed is ever worth much, and a habit is.
 */
public final class Morality {
    /** What an effect does to a thing: the rows of the game's table. */
    public static final int BURN = 0, CRUSH = 1, HIT = 2, HEAL = 3;
    /** What someone has died of. */
    public static final int STARVING = 1, SPELL = 2, ANIMAL = 3, CHANT = 4, THROWN = 5, DROWNED = 6, SACRIFICE = 7, EXHAUSTION = 8, OLD = 9;
    /** What people react to. */
    public static final int FLEE_SPELL = 3, FOOD = 7, WOOD = 12, SHIELD = 13, CRUSHED = 18, NICE_SPELL = 21, DOUSED = 34;
    /** Whoever does a thing: the player, a creature, or null for nobody. */
    public static final Object PLAYER = "the player";
    private static final float TURN = 0.1f;

    private final Scene scene;
    private Morals rules;
    /** Who is answerable for what is happening just now. */
    public Object doer;
    /** What the player's god is, and what still waits to change it. */
    public float god, waiting;
    /** The land where the eye is, and the sky, which follows it: 0 good, 1 neither, 2 evil. */
    public float land = 1, sky = 1;
    private float clock, drift, spared;
    private String word;
    private final Map<Instance, Object> hands = new java.util.IdentityHashMap<>(); // who threw what
    private final Deque<float[]> late = new ArrayDeque<>(); // people take a moment to see things
    private final Map<Resident, float[]> seen = new java.util.WeakHashMap<>();

    Morality(Scene scene) { this.scene = scene; }

    public void rules(ObjectInfo info) { rules = info == null ? null : info.morals(); }
    public Morals rules() { return rules; }

    /** A change grows smaller the further it goes the way one already leans, and larger the other way. */
    static float damped(float change, float now) {
        float lean = Math.abs(now) * 0.5f;
        return change >= 0 == now >= 0 ? change * (1 - lean) : change * (1 + lean);
    }

    private void add(Object who, float change) {
        if (rules == null || change == 0) return;
        if (who == PLAYER) waiting += damped(change, god);
        else if (who instanceof Creature && !((Creature) who).guest) { Creature c = (Creature) who; c.waiting += damped(change, c.goodness()); }
    }

    // ---- what is done

    /** Does something that this one is answerable for. */
    public void by(Object who, Runnable r) {
        Object was = doer;
        doer = who;
        try { r.run(); } finally { doer = was; }
    }

    /** Something has gained or lost this much of its life. */
    public void effect(int how, Instance what, float life) {
        if (rules == null || doer == null || life == 0) return;
        float much = Math.abs(life);
        add(doer, much * rules.weigh(how, rules.type(what.placement)) * (much + rules.addition));
        if (how != HEAL && what.placement.kind == Kind.BUILDING && what.health > 0 && what.health - much <= 0) shown(CRUSHED, what.x, what.z);
    }

    /** One of a village's people is dead: whoever looks after them answers for it, whoever did it. A child counts twice. */
    void died(Resident r, int cause) {
        if (rules == null || !r.village.yours() || cause < 0 || cause >= rules.deaths.length) return;
        waiting += rules.deaths[cause] * (r.child() ? 2 : 1);
    }

    /** Something other than a person given up at an altar by the player. */
    void sacrificed(Instance i) { if (rules != null && i.placement.kind == Kind.ANIMAL) waiting += rules.deaths[SACRIFICE]; }

    /** The player has pulled up a tree, or planted one. */
    public void tree(boolean planted) { if (rules != null) add(PLAYER, planted ? rules.tree : -rules.tree); }

    /** A village's want of something has gone down, or up, because of what was put in its store or taken out of it. */
    public void store(boolean given, float less) { if (rules != null && doer != null) add(doer, less * (given ? rules.give : rules.take)); }

    /** A story has judged the player. */
    public void judged(float how) { if (rules != null) god = held(god + damped(how * rules.script, god)); }
    /** A script moves the player at once. */
    public void moved(float by) { if (by >= -1 && by <= 1) god = held(god + by); }

    /** Something that people take notice of: each who sees it moves the player a little, by how much their village wants it. */
    public void shown(int what, float x, float z) {
        if (rules == null || doer == null || scene.villages == null) return;
        float[] r = rules.reaction(what);          // how much, which want, how far, how long before they'd take notice again
        for (Villages.Village v : scene.villages.all) for (Resident p : v.people) {
            if (p.indoors || p.asleep() || p.body.held || p.body.scripted || Math.hypot(p.body.x - x, p.body.z - z) > r[2]) continue;
            float[] last = seen.computeIfAbsent(p, k -> new float[41]);
            if (last[what] > clock) continue;
            last[what] = clock + r[3] * TURN + 0.1f;
            int want = r[1] == 0 ? Villages.FOOD : r[1] == 1 ? Villages.WOOD : r[1] == 5 ? Villages.HOMES : r[1] == 8 ? Villages.CHILDREN : -1;
            float much = r[1] < 0 ? r[0] : want < 0 ? 0 : r[0] * v.needs[want];
            if (much != 0) late.add(new float[] {clock + (float) Math.random() * 2, much});
        }
    }

    /** What has left somebody's hands: whatever it does before it comes to rest is theirs. */
    void thrown(Instance i, Object who) { if (who != null) hands.put(i, who); else hands.remove(i); }
    Object thrower(Instance i) { return hands.get(i); }
    void rests(Instance i) { hands.remove(i); }

    // ---- time

    void step(float dt) {
        scene.creatures.forEach(c -> motes(c, dt));
        if (rules == null) return;
        clock += dt;
        for (java.util.Iterator<float[]> i = late.iterator(); i.hasNext(); ) { float[] f = i.next(); if (f[0] <= clock) { i.remove(); add(PLAYER, f[1]); } }
        for (spared += dt; spared >= TURN; spared -= TURN) turn();
    }

    private void turn() {
        drift = 0.95f * drift + waiting * rules.pace;
        god = held(god + held(waiting) * rules.pace);
        waiting = 0;
        remark();
        for (Creature c : scene.creatures) {
            if (c.guest || c.unchosen) continue;
            Object[] deed = c.deed();              // what it is about, and what it is eating
            Desire d = (Desire) deed[0];
            float per = deed[1] != null ? rules.weigh(BURN, rules.type(((Instance) deed[1]).placement)) : d == null ? 0 : rules.desires[d.number - 1];
            c.waiting += damped(per * rules.eager, c.goodness());
            if (c.waiting != 0) c.sway(held(c.waiting) * rules.creaturePace);
            c.waiting = 0;
        }
    }

    private static float held(float v) { return v >= -1 ? Math.min(1, v) : -1; }

    /** Where the eye is: the land there takes after whoever has most power over it, and the sky follows within a second. */
    public void look(float x, float z, float dt) {
        float good = 0;
        if (scene.villages != null && scene.villages.influence != null) {
            float own = scene.villages.influence.at(Influence.PLAYER, x, z), other = 0;
            for (String o : new String[] {"PLAYER_TWO", "PLAYER_THREE", "PLAYER_FOUR"}) other = Math.max(other, scene.villages.influence.at(o, x, z));
            if (own > 0 && own >= other) good = god;
        }
        land = 1 - good;
        float step = dt;
        sky = land > sky ? Math.min(land, sky + step) : Math.max(land, sky - step);
    }
    /** The land here as music hears it: -1 evil, 1 good. */
    public float mood() { return 1 - land; }

    // ---- what the spirits make of it

    private final float[] quiet = new float[4];
    private float hush;

    private void remark() {
        if (clock < hush || Math.abs(drift) <= 2 * rules.pace) return;
        boolean same = god * drift > 0;
        if (Math.abs(god) <= (same ? 0.75f : 0.4f)) return;
        int row = !same ? god > 0 ? 16 : 17 : god > 0 ? 19 : 20; // good doing evil, evil doing good, very good, very evil
        int k = row == 16 ? 0 : row == 17 ? 1 : row == 19 ? 2 : 3;
        if (clock < quiet[k]) return;
        say(row);
        quiet[k] = clock + (same ? 1000 : 500);
    }

    private float killing;
    /** The player has killed someone in plain sight. */
    void killed(Resident r) {
        if (rules == null || doer != PLAYER || clock < hush || clock < killing) return;
        killing = clock + 50;
        say(15);
    }

    private void say(int row) {
        int[] l = rules.remarks(row);
        if (l.length == 0) return;
        said = l[(int) (Math.random() * l.length)];
        hush = clock + 10;
    }
    private int said;
    /** The number of a line for a spirit to say, once; or 0. */
    public int word() { int w = said; said = 0; return w; }

    // ---- how it shows

    private static final int[] PALE = {0xFF9090, 0x90FF90, 0x9090FF, 0xFFFF90, 0x90FFFF, 0xFF90FF}, DARK = {0x300000, 0x003000, 0x000030, 0x303000, 0x003030, 0x300030};
    private float owed;

    /** Specks of light hang about a good creature, and dark smoke rises off an evil one: three a turn. */
    private void motes(Creature c, float dt) {
        float g = c.shows();
        if (Math.abs(g) <= 0.2f || c.body.hidden || c.body.ghost) return;
        float size = c.height() / 4;               // as tall as the game's creature of size one, near enough
        for (float n = c.puffs += dt / TURN * 3; n >= 1; n--, c.puffs--) {
            float[] p = c.spot();
            float x = p[0] + Sparks.about(0.75f * size), y = p[1] + Sparks.about(0.75f * size), z = p[2] + Sparks.about(0.75f * size);
            if (g > 0) scene.sparks.add(Sparks.Kind.DOT, x, y, z, 0.16f * size, 1.1f, PALE[(int) (Math.random() * 6)], 0.75f * g).bright();
            else scene.sparks.add(Sparks.Kind.SMOKE, x, y, z, 0.7f * size, 1.6f, DARK[(int) (Math.random() * 6)], -0.28f * g).moving(0, 2, 0).growing(0.5f);
        }
    }

    private final List<Instance> birds = new ArrayList<>();
    private float flutter;
    /** Doves about a good god's temple, bats about an evil one's: the further from neither, the more. */
    void flock(float dt) {
        if (rules == null || scene.villages == null || (flutter -= dt) > 0) return;
        flutter = 1;
        Instance t = scene.temple;
        int kind = god >= 0 ? 12 : 16, n = t == null || t.hidden ? 0 : (int) (Math.abs(god) * rules.birds);
        for (Instance b : new ArrayList<>(birds)) if (b.placement.type != kind || b.health <= 0) away(b);
        if (birds.size() > n) away(birds.get(0));
        else if (birds.size() < n) { Instance b = scene.villages.bird(kind, t); if (b == null) flutter = 1e9f; else birds.add(b); }
    }
    private void away(Instance b) { birds.remove(b); scene.villages.remove(b); if (scene.life != null) scene.life.leave(b); }
}
