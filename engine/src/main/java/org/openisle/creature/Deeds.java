package org.openisle.creature;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ObjectInfo;
import org.openisle.format.ObjectInfo.Spell;
import org.openisle.world.Leash;
import org.openisle.world.Scene.Instance;
import org.openisle.world.Sparks;
import org.openisle.world.Terrain;
import org.openisle.world.Villages;
import org.openisle.world.Villages.Village;

/**
 * What a creature does for others, to others and for fun, and how it learns to: miracles by watching the player, everyday
 * work by watching villagers, as the game's own texts say. Actions have the names the game gives them.
 */
public final class Deeds {
    /** Work it can pick up from villagers, numbered as in the game's texts. */
    public static final int BUILD = 1, FIELD = 2, STORE = 4, FISH = 5, DANCE = 6;
    // Miracles, by their number in the texts about learning them.
    private static final String CHARM = "CREATURE_SPELL_";
    private static final String[] BASES = {"FIRE", "LIGHTNING_BOLT", "BEAM_EXPLOSION", "HEAL", "NATURE", "FOOD", "STORM", "SHIELD", "PHYSICAL_SHIELD", "WOOD", "WATER", "FLYING_FLOCK", "GROUND_FLOCK",
            CHARM + "FREEZE", CHARM + "SMALL", CHARM + "BIG", CHARM + "WEAK", CHARM + "STRONG", CHARM + "INVISIBLE", CHARM + "COMPASSION", CHARM + "ANGRY", CHARM + "ITCHY", CHARM + "ANTI_SPELL", CHARM + "FAST"};
    private static final int[] NUMBERS = {2, 5, 8, 10, 13, 14, 18, 21, 22, 23, 24, 26, 27, 28, 29, 30, 31, 32, 35, 36, 37, 43, 44, 45};
    private static final String[] ACTIONS = {"CastFireball", "CastLightningBolt", "CastExplosion", "CastHealSpell", "CastMagicForest", "CastMagicFood", "CastLightningStorm", "CastShield", "CastPhysicalShield", "CastMagicWood", "CastMagicWater", "CastImpressiveSpell", "CastImpressiveSpell",
            "CastMakeCreatureFreeze", "CastMakeCreatureSmall", "CastMakeCreatureBig", "CastMakeCreatureWeak", "CastMakeCreatureStrong", "CastMakeCreatureInvisible", "CastMakeCreatureNice", "CastMakeCreatureAngry", "CastMakeCreatureItchy", "CastAmusingSpellOnCreature", "CastAmusingSpellOnCreature"};

    private final Creature me;
    private final float awe;
    private final ObjectInfo info;
    private final Map<String, Float> lastSaw = new TreeMap<>(); // when it last saw each miracle
    private float now;
    private final Map<String, Float> known = new TreeMap<>(); // W for work, M for miracles, then the number: 1 = learnt
    private final Deque<String> news = new ArrayDeque<>();
    private Runnable next;                         // once what it is doing is done
    private Instance carried;
    private float look, sinceTouch, afraidX, afraidZ;
    private String copying = "";
    private Instance told;                         // what the leash has pointed out to it
    private float[] toldPlace;
    private boolean hurry;
    private float again;                           // until it bothers again with what it is tied to
    /** The leash it is on, or null. */
    public Leash leash;
    /** Where the player is looking from, or null. */
    public static volatile float[] eye;

    Deeds(Creature me, ObjectInfo info) {
        this.me = me;
        this.info = info;
        awe = info == null ? 0.0015f : info.awe(me.species.known());
    }

    // ---- what it knows

    public boolean knows(int work) { return known.getOrDefault("W" + work, 0f) >= 1; }
    public boolean casts(String base) { int i = Arrays.asList(BASES).indexOf(base); return i >= 0 && known.getOrDefault("M" + NUMBERS[i], 0f) >= 1; }
    /** Everything learnt, or partly: the game's words for it, and how far. magic: miracles, or else work. */
    public Map<String, Float> learnt(boolean magic) {
        Map<String, Float> m = new TreeMap<>();
        known.forEach((k, v) -> { if (k.startsWith("M") == magic) m.put(String.format(magic ? "CREATURE_LESSON_LEARN_MAGIC_ACTION_%02d" : "CREATURE_LESSON_LEARN_NORMAL_ACTION_%02d", Integer.parseInt(k.substring(1))), v); });
        return m;
    }
    /** Something the player should be told, by its name among the game's texts; or null. */
    public String news() { return news.poll(); }
    private void say(String key) { if (news.size() < 3 && !news.contains(key)) news.add(key); }

    private void learn(String what, float by) {
        float was = known.getOrDefault(what, 0f);
        if (was >= 1) return;
        known.put(what, Math.min(1, was + by));
        if (ideaIs >= 1 && ideaFor > 1.5f && !what.equals(ideaOf) && was + by < 1) { } // it has only just got the last one
        else if (!what.equals(ideaOf) || was + by >= 1 || Math.floor((was + by) * 20) > Math.floor(was * 20) || ideaFor > 0.5f) { ideaOf = what; ideaIs = Math.min(1, was + by); ideaFor = was + by >= 1 ? 5 : 3; }
        if (was + by < 1) return;
        say(String.format("CREATURE_LESSON_LEARN_%s_ACTION_%02d", what.startsWith("M") ? "MAGIC" : "NORMAL", Integer.parseInt(what.substring(1))));
        for (int i = 0; i < 30; i++) me.scene.sparks.add(Sparks.Kind.STAR, me.body.x, me.body.y + me.height(), me.body.z, 0.35f, 1.4f, 0xFFF0B0, 1).moving(Sparks.about(3), 1 + Sparks.any() * 3, Sparks.about(3)).bright();
    }

    private static final int BULB = 457;           // MSH_O_LIGHT_BULB in AllMeshes.h
    private String ideaOf = "";
    private float ideaIs, ideaFor;
    private Instance bulb;

    /** While it is taking something in: how much of it it has learnt, and where the light bulb over its head is; or null. */
    public float[] idea() { return bulb == null ? null : new float[] {ideaIs, bulb.x, bulb.y + bulb.model.height * bulb.scale, bulb.z}; }

    void shine(float dt) {
        ideaFor -= dt;
        if (ideaFor <= 0 || me.scene.villages == null) {
            if (bulb != null) { me.scene.instances.remove(bulb); bulb = null; }
            return;
        }
        if (bulb == null) {
            org.openisle.format.ModelArchive.Model m = me.scene.villages.mesh(BULB);
            if (m == null) return;
            bulb = new Instance(m, new Placement(Kind.OBJECT, "CREATE_TOOL", "", me.body.x, me.body.z), me.body.y, 1);
            bulb.fixed = bulb.scripted = true;
            bulb.light = 1;
            me.scene.instances.add(bulb);
        }
        bulb.scale = me.height() * 0.3f / Math.max(0.1f, bulb.model.height);
        bulb.x = me.body.x;
        bulb.z = me.body.z;
        bulb.y = me.body.y + me.height() * 1.12f;
        bulb.yaw += dt * 1.5f;
        bulb.place();
    }

    /** How well it knows a miracle, from 0 to 1. */
    public float skill(String base) { int i = Arrays.asList(BASES).indexOf(base); return i < 0 ? 0 : known.getOrDefault("M" + NUMBERS[i], 0f); }
    /** Has it know something, or not, or partly. */
    public void set(int work, float much) { known.put("W" + work, much); }
    public void set(String base, float much) { int i = Arrays.asList(BASES).indexOf(base); if (i >= 0) known.put("M" + NUMBERS[i], much); }
    /** Lights the bulb over its head. */
    public void idea(float much) { ideaOf = ""; ideaIs = Math.min(1, much); ideaFor = 4; }

    /** The one it looks up to has done something. How near it must be, and that it may take up the same wish, are openblack's (Creature/TykeLearning, GPL-3.0). */
    void lesson(String action, Desire d, String kind, String group) {
        Creature m = me.master;
        if (m == null || me.scripted || me.sleeping() || Math.hypot(m.body.x - me.body.x, m.body.z - me.body.z) > 300) return;
        int work = action.equals("EatFromContainer") ? FIELD : action.equals("HelpBuildHouse") ? BUILD : action.contains("Dance") ? DANCE : action.startsWith("GiveFish") ? FISH : 0;
        if (work > 0) learn("W" + work, 0.25f);
        if (action.endsWith("ToStoragePit")) learn("W" + STORE, 0.25f);
        if (action.isEmpty() || d == null) return;
        if (me.random.nextInt(100) > 50) me.copy(d, action, kind, group); // the same again, for itself
        else if (d != Desire.OBEY && d != Desire.ATTENTION && d != Desire.SHOW) me.mind.add(d, 1); // or it only catches the mood
    }

    /** It has seen a miracle worked. How many times each kind has to be seen comes from the game's tables; that the learning leash makes each count three times,
     * that nothing counts twice within five seconds, and that a young one needs only three in ten, whatever its kind, are openblack's
     * (Creature/CreatureWatching and ScriptHeaders/IsleNativeRules, GPL-3.0). */
    void sees(String base) {
        int m = Arrays.asList(BASES).indexOf(base);
        if (m < 0) return;
        boolean again = now - lastSaw.getOrDefault(base, -99f) < 5;
        lastSaw.put(base, now);
        if (again) return;
        float times = info == null ? 15 : info.sightings(base);
        times = Math.max(1, (float) Math.floor(me.master != null ? times * 0.3f : times * (me.breed == null ? 1 : me.breed.sightings)));
        learn("M" + NUMBERS[m], (on(Leash.Kind.LEARNING) ? 3 : 1) / times + 1e-4f);
    }

    /** Works a miracle for another to see. */
    boolean demonstrate(String base, float x, float z) { return casts(base) && cast(base, x, z); }
    void sawWork(int work, float much) { learn("W" + work, much); }
    Village town(boolean kind) { return kind ? mine() : strangers(320); }

    /** Takes something real into its hand, if it is still there to take. */
    void take(Instance i) { if (!i.held && !i.hidden && Math.hypot(i.x - me.body.x, i.z - me.body.z) < me.height() + 4) hold(i); }
    void letDrop() { release(); }
    /** Throws what it holds so that it comes down there, or a little above. */
    void toss(float x, float z, float up) {
        Instance i = giveUp();
        if (i == null) return;
        float dx = x - i.x, dz = z - i.z, d = (float) Math.hypot(dx, dz), t = Math.max(0.8f, Math.min(2.4f, d / 15)), y = me.scene.terrain.heightAt(x, z) + up;
        me.scene.flights.launch(i, dx / t, (y - i.y) / t + 7 * t, dz / t);
        me.scene.ear.heard("throw", i, 9);
    }

    /** Works one of the creature miracles on another. */
    private boolean charm(String base, Creature on) {
        Spell s = me.scene.miracles == null ? null : me.scene.miracles.book().get(base);
        if (s == null || on == null || !go(on.body.x, on.body.z, me.height() * 1.2f + on.height() * 0.5f)) return false;
        me.begin(ACTIONS[Arrays.asList(BASES).indexOf(base)], "", "");
        me.face(on.body.x - me.body.x, on.body.z - me.body.z);
        me.play("static.start_cast", 0);
        me.play("static.cast", 1.6f, 0.8f, () -> {
            me.scene.miracles.charm(on, s, me);
            shown(base);
            me.mind.add(Desire.TIREDNESS, 0.06f);
            done(s.evil ? Desire.ANGER : Desire.PLAY, 0.7f);
        });
        me.play("static.end_cast", 0);
        me.play("misc.laugh", 2);
        return true;
    }

    /** Any other creature near enough to have seen that has had a lesson. */
    private void shown(String base) {
        for (Creature c : me.scene.creatures) if (c != me && !c.guest && !c.scripted && !c.sleeping() && Together.gap(me, c) < (c.master == me ? 300 : 120)) c.deeds.sees(base);
    }

    /** Eats what is growing in a village's fields. */
    boolean graze() {
        Village v = mine();
        float[] p = v == null || v.store == null ? null : me.scene.villages.ripe(v, me.body.x, me.body.z);
        if (p == null || Math.hypot(p[0] - me.body.x, p[1] - me.body.z) > 400 || !go(p[0], p[1], me.height() * 0.4f + 1)) return false;
        me.begin("EatFromContainer", "grain", "things");
        me.play("pickup.front_right", 0, 0.6f, () -> { if (me.scene.villages.reap(v, p[0], p[1], 200 * me.height()) > 0) me.mind.add(Desire.HUNGER, -0.5f); });
        me.play("object_remove.eat", 0);
        return true;
    }

    void taught(Desire d, int way) { if (way != 0) say(String.format("CREATURE_LESSON_%s_DESIRE_%02d", way > 0 ? "INCREASE" : "DECREASE", d.number)); }

    private boolean on(Leash.Kind k) { return leash != null && leash.kind == k; }

    /** The player has done something where it can be seen. action: the game's name for it, or a miracle's. */
    public void watch(String action, float x, float z) {
        boolean pupil = on(Leash.Kind.LEARNING);
        if (me.sleeping() || me.scripted || Math.hypot(x - me.body.x, z - me.body.z) > (pupil ? 200 : 70)) return;
        int m = Arrays.asList(BASES).indexOf(action);
        if (m >= 0) sees(action);
        boolean cruel = action.equals("FIRE") || action.equals("LIGHTNING_BOLT") || action.equals("BEAM_EXPLOSION") || action.equals("GROUND_FLOCK") || action.equals("Hurl");
        Desire d = cruel ? Desire.ANGER : action.equals("ThrowAround") ? Desire.PLAY : Desire.KINDNESS;
        me.mind.add(d, pupil ? 0.3f : 0.1f);
        if (me.mind.teach(d, pupil ? 0.06f : 0.02f) > 0) say(String.format("CREATURE_LESSON_INCREASE_DESIRE_FROM_PLAYER_%02d", d.number));
        if (cruel && !pupil && me.goodness() > -0.3f && Math.hypot(x - me.body.x, z - me.body.z) < 40) { me.mind.add(Desire.FEAR, 0.4f); afraidX = x; afraidZ = z; }
        if (!pupil) return;
        copying = action;
        me.mind.add(Desire.MIMIC, 1);
    }

    /** Looks about: who needs help, what the villagers are doing, how dark it is. */
    void live(float dt) {
        sinceTouch += dt;
        now += dt;
        again -= dt;
        if (carried != null) carry();
        if (on(Leash.Kind.AGGRESSION)) { me.mind.add(Desire.ANGER, dt / 14); me.mind.add(Desire.KINDNESS, -dt / 5); }
        if (on(Leash.Kind.COMPASSION)) { me.mind.add(Desire.KINDNESS, dt / 14); me.mind.add(Desire.ANGER, -dt / 5); me.mind.add(Desire.FEAR, -dt / 10); }
        if ((look -= dt) > 0) return;
        look = 1;
        Creature kin = Together.kin(me);
        double gap = kin == null ? 0 : Together.gap(me, kin);
        me.mind.company = kin != null && gap < 200;
        me.mind.parted = kin != null && me.master == null && kin.follows && gap > 120;
        me.mind.pupil = false;
        if (kin != null && kin.master == me) for (String s : new String[] {"FOOD", "WOOD", "FIRE", "LIGHTNING_BOLT", "STORM"}) if (casts(s) && !kin.deeds.casts(s)) me.mind.pupil = true;
        Mind m = me.mind;
        m.hurt = Math.max(0, Math.min(1, 1 - me.body.health));
        m.ignored = sinceTouch;
        m.nature = me.goodness();
        m.dark = me.scene.hour > 21 || me.scene.hour < 5 ? 1 : 0;
        Villages all = me.scene.villages;
        if (all == null || me.sleeping()) return;
        Village v = mine();
        m.need = v == null ? 0 : Math.max(v.needs[Villages.FOOD], v.needs[Villages.WOOD]);
        m.strangers = strangers(220) == null ? 0 : 1;
        for (Instance i : me.scene.instances) {
            if (i.placement.kind != Kind.VILLAGER || i.hidden || me.dist(i) > 45) continue;
            String job = all.job(i);
            int w = job.equals("farm") ? FIELD : job.equals("build") ? BUILD : job.equals("store") || job.equals("supply") ? STORE : job.equals("fish") ? FISH : job.equals("worship") ? DANCE : 0;
            if (w > 0) learn("W" + w, leash != null && leash.tied == i ? 1 / 12f : on(Leash.Kind.LEARNING) ? 1 / 40f : 1 / 150f);
        }
    }

    void touched() { sinceTouch = 0; }

    // ---- the leash

    /** Whether the leash would let it go there. */
    boolean allows(float x, float z) {
        float[] c = leash == null || leash.inHand() ? null : leash.end();
        return c == null || Math.hypot(x - c[0], z - c[2]) < leash.length;
    }

    /** Pulls it along when the leash is tight. True while that is all it does. */
    boolean pulled() {
        float[] c = leash == null ? null : leash.end();
        if (c == null || me.scripted) return false;
        double d = Math.hypot(c[0] - me.body.x, c[2] - me.body.z);
        boolean tight = d > leash.length + (tugged ? -leash.length * 0.35f : 1.5f);
        if (!tight) { if (tugged) { tugged = false; me.cancel(); } return false; }
        if (told != null || toldPlace != null || !tugged && me.heading(c[0], c[2], leash.length + 1)) return false; // it is on its way somewhere it was sent
        if (!tugged || Math.hypot(c[0] - tugX, c[2] - tugZ) > 3 || !me.busy()) {
            me.cancel();
            next = null;
            tugged = true;
            tugX = c[0]; tugZ = c[2];
            Leash l = leash;
            leash = null;                          // the way there is not held against it
            me.action("FollowPlayer");
            if (!me.go(c[0], c[2], Math.max(3, l.length * 0.5f), Math.max(4, l.length * 0.64f))) me.haul(c[0], c[2]);
            leash = l;
        }
        return true;
    }
    private boolean tugged;
    private float tugX, tugZ;

    boolean hurried() {
        float[] c = hurry || leash == null ? null : leash.end();
        return hurry || c != null && Math.hypot(c[0] - me.body.x, c[2] - me.body.z) > leash.length + 2;
    }

    /** The player points something out with the leash, or a place. */
    public void order(Instance thing, float x, float z) {
        me.cancel();
        next = null;
        tugged = false;
        told = thing;
        toldPlace = thing == null ? new float[] {x, z} : null;
        hurry = thing == null;
        me.mind.add(Desire.OBEY, 1);
    }

    /** Whatever the leash asks for comes before its own wishes. */
    boolean bidden() {
        if (told != null || toldPlace != null) {
            Instance t = told;
            float[] p = toldPlace;
            told = null;
            toldPlace = null;
            me.desire = Desire.OBEY;
            if (lifted != null && kept) {          // carries it there, and puts it down
                float x = t != null ? t.x : p[0], z = t != null ? t.z : p[1];
                Leash l = leash;
                leash = null;
                if (!me.go(x, z, 2)) me.straight(x, z);
                leash = l;
                me.begin("PutDown", "", "");
                me.play("object_remove.put_down", 0, 0.7f, () -> { hurry = false; release(); });
                return true;
            }
            if (t != null) { if (!with(t)) { me.begin("LookConfused", "", ""); me.play("individual.confused", 2); } return true; }
            Leash l = leash;
            leash = null;
            boolean ok = go(p[0], p[1], 2);
            leash = l;
            if (!ok) { hurry = false; return false; }
            me.begin("MoveToPos", "", "");
            me.play("move.stand", 0.6f, 0.5f, () -> hurry = false);
            float[] s = me.paths.shore(p[0], p[1]);
            if (s != null && Math.hypot(s[0] - p[0], s[1] - p[1]) < 9 && me.mind.level(Desire.THIRST) > 0.15f) then(me::drink); // taken to the water
            return true;
        }
        hurry = false;
        if (lifted != null && kept) { me.action("Hold"); me.play("move.stand", 1); return true; }
        if (leash == null || leash.tied == null || again > 0) return false;
        if (me.mind.level(Desire.HUNGER) > 0.8f || me.mind.level(Desire.THIRST) > 0.8f || me.mind.level(Desire.TIREDNESS) > 0.85f || me.mind.level(Desire.POO) > 0.8f) return false;
        again = 8 + me.random.nextFloat() * 10;
        me.desire = Desire.OBEY;
        return with(leash.tied);                   // it takes an interest in whatever it is tied to
    }

    /** Does something with a thing it has been shown, according to the leash. */
    private boolean with(Instance i) {
        boolean angry = on(Leash.Kind.AGGRESSION), kind = on(Leash.Kind.COMPASSION);
        Villages all = me.scene.villages;
        Village v = all == null ? null : all.of(i);
        if (v == null && i.placement.kind == Kind.BUILDING && all != null) for (Village o : all.all) if (o.id == i.placement.town) v = o;
        switch (i.placement.kind) {
            case BUILDING:
                if (v != null && !v.yours()) return angry ? smash(i) : showOff(v, i);
                if (angry) { say("CREATURE_WONT_ATTACK_OWN_TOWN_01"); return false; }
                return v != null && help(v, true) || lookAt(i);
            case VILLAGER:
                if (i.scripted && !angry) return carryOff(i); // somebody a quest is about
                if (angry) return ours(i) ? refuse() : stomp(i);
                return kind ? stroke(i) : lookAt(i);
            case ANIMAL: return angry ? stomp(i) : kind ? stroke(i) : me.mind.level(Desire.HUNGER) > 0.35f && !me.gentle() ? me.feed(i) : pickUp(i);
            case TREE: return angry ? kick(i) : me.mind.level(Desire.HUNGER) > 0.35f && me.species.trees > 0.3f ? me.feed(i) : pickUp(i);
            default:
                if (i.placement.command.startsWith("CREATE_SPELL_SEED") || me.scene.miracles != null && me.scene.miracles.seed(i)) return burst(i);
                return angry && small(i) ? hurl(i) : small(i) ? pickUp(i) : lookAt(i);
        }
    }

    private boolean refuse() { say("CREATURE_WONT_ATTACK_OWN_TOWN_01"); return false; }

    /** Pops a miracle's bubble: it goes off where it is. */
    private boolean burst(Instance i) {
        Spell s = me.scene.miracles.icon(i);
        if (s == null || !go(i.x, i.z, me.height() * 0.6f)) return false;
        me.begin("PickUpAndCastOneOffSpell", "", "");
        me.play("pickup.front_right", 0, 0.6f, () -> { if (me.scene.miracles.uproot(i)) { me.scene.miracles.stow(); } });
        me.play("static.cast", 1.5f, 0.5f, () -> me.scene.miracles.cast(s, me.body.x, me.body.z, me));
        return true;
    }

    private boolean go(float x, float z, float reach) { return me.go(x, z, reach, Math.max(reach, 7) + 9); }

    // ---- what it does of its own accord

    boolean act(Desire d) {
        switch (d) {
            case FRIENDS: case TEACH: case MISS: return Together.start(me, d);
            case KINDNESS: { Creature k = Together.kin(me); if (k != null && k.body.health < 0.6f && Together.gap(me, k) < 200 && aid("HEAL", k.body.x, k.body.z)) return true; Village v = mine(); return v != null && help(v, false) || soothe(); }
            case ANGER: return rage();
            case IMPRESS: { Village v = strangers(400); return v != null && showOff(v, null); }
            case PLAY: return play();
            case FEAR: return cower();
            case HEAL: return mend();
            case ATTENTION: return wave();
            case SHOW: return tell();
            case SCRATCH: me.begin("Scratch", "", ""); me.play("individual.scratch", 4, 0.8f, () -> me.mind.add(Desire.SCRATCH, -1)); return true;
            case REST:
                me.begin("SitDown", "", "");
                me.play("static.start_sit", 0); me.play("static.sit", 9, 0.9f, () -> { me.mind.add(Desire.REST, -1); me.mind.add(Desire.TIREDNESS, -0.03f); }); me.play("static.end_sit", 0);
                return true;
            case MIMIC: return mimic();
            default: return false;
        }
    }

    private Village mine() { return me.scene.villages == null ? null : nearest(true, 900); }
    private Village strangers(float within) { return me.scene.villages == null ? null : nearest(false, within); }
    private Village nearest(boolean ours, float within) {
        Village best = null;
        double d = within;
        for (Village v : me.scene.villages.all) {
            if (v.yours() != ours || v.size() == 0 || v.store == null && v.centre == null) continue;
            double q = Math.hypot(v.x - me.body.x, v.z - me.body.z);
            if (q < d) { d = q; best = v; }
        }
        return best;
    }
    private boolean ours(Instance i) {
        Village v = me.scene.villages == null ? null : me.scene.villages.home(i);
        return v != null && v.yours();
    }

    private void then(java.util.function.BooleanSupplier s) { next = () -> s.getAsBoolean(); }
    /** Goes on to the next part of something. */
    boolean more() {
        if (next == null) return false;
        Runnable r = next;
        next = null;
        r.run();
        return me.busy();
    }

    private float likes(String action, String kind, String group) { return 1 + 1.2f * me.leaning(action, kind, group); }

    /** Fetches what a village lacks, or works a miracle for it. asked: whether or not it is needed. */
    private boolean help(Village v, boolean asked) {
        if (v.store == null) return false;
        float food = Math.max(asked ? 0.3f : 0, v.needs[Villages.FOOD]), wood = Math.max(asked ? 0.25f : 0, v.needs[Villages.WOOD]);
        List<Object[]> ways = new ArrayList<>();   // how much it feels like each, and how
        Villages all = me.scene.villages;
        float[] field = knows(FIELD) && knows(STORE) ? all.ripe(v, me.body.x, me.body.z) : null, site = knows(BUILD) ? all.site(v) : null, shore = knows(FISH) && knows(STORE) ? me.paths.shore(v.store.x, v.store.z) : null;
        if (field != null) ways.add(new Object[] {food * likes("GiveFoodFromFieldToStoragePit", "", "") + 0.1f, (java.util.function.BooleanSupplier) () -> reap(v, field)});
        if (shore != null) ways.add(new Object[] {food * 0.8f * likes("GiveFishToStoragePit", "", ""), (java.util.function.BooleanSupplier) () -> fish(v, shore)});
        if (knows(STORE)) ways.add(new Object[] {wood * likes("GiveWoodFromTreeToStoragePit", "", ""), (java.util.function.BooleanSupplier) () -> fell(v, false)});
        if (site != null) ways.add(new Object[] {(0.3f + v.needs[Villages.HOMES]) * likes("HelpBuildHouse", "", ""), (java.util.function.BooleanSupplier) () -> fell(v, true)});
        if (casts("FOOD")) ways.add(new Object[] {food * 1.1f * likes("CastMagicFood", "", ""), (java.util.function.BooleanSupplier) () -> cast("FOOD", v.store.x, v.store.z)});
        if (casts("WOOD")) ways.add(new Object[] {wood * 1.1f * likes("CastMagicWood", "", ""), (java.util.function.BooleanSupplier) () -> cast("WOOD", v.store.x, v.store.z)});
        if (casts("WATER") && all.thirsty(v, me.body.x, me.body.z) != null) ways.add(new Object[] {(0.2f + food * 0.7f) * likes("CastMagicWater", "", ""), (java.util.function.BooleanSupplier) () -> { float[] p = all.thirsty(v, me.body.x, me.body.z); return p != null && cast("WATER", p[0], p[1]); }});
        if (casts("HEAL") && all.ailing(v) != null) ways.add(new Object[] {0.8f * likes("CastHealSpell", "", ""), (java.util.function.BooleanSupplier) () -> { Instance i = all.ailing(v); return i != null && cast("HEAL", i.x, i.z); }});
        ways.removeIf(w -> (float) w[0] < 0.08f);
        ways.sort((a, b) -> Float.compare((float) b[0], (float) a[0]));
        for (Object[] w : ways) if (((java.util.function.BooleanSupplier) w[1]).getAsBoolean()) return true;
        return false;
    }

    private void done(Desire d, float by) { me.mind.add(d, -by); }

    private boolean reap(Village v, float[] p) {
        if (!go(p[0], p[1], me.height() * 0.4f + 1)) return false;
        me.begin("GiveFoodFromFieldToStoragePit", "", "");
        float[] got = {0};
        me.play("pickup.front_right", 0, 0.6f, () -> { got[0] = me.scene.villages.reap(v, p[0], p[1], 300 * me.height()); hold(me.scene.villages.sheaf()); });
        then(() -> got[0] > 0 && deliver(v, true, got[0]));
        return true;
    }

    private boolean fish(Village v, float[] s) {
        if (!go(s[0], s[1], 2)) return false;
        me.begin("GiveFishToStoragePit", "", "");
        me.face(s[2], s[3]);
        me.play("pickup.front_right", 0);
        me.play("pickup.front_left", 0, 0.6f, () -> hold(me.scene.villages.sheaf()));
        then(() -> deliver(v, true, 110 * me.height()));
        return true;
    }

    /** Pulls up a tree and takes it to the store, or to whatever is being built. */
    private boolean fell(Village v, boolean toSite) {
        for (Instance t : me.nearest(i -> i.placement.kind == Kind.TREE && i.placement.command.equals("CREATE_NEW_TREE"), 5)) {
            if (!go(t.x, t.z, me.height() * 0.45f)) continue;
            me.target = t;
            me.begin(toSite ? "HelpBuildHouse" : "GiveWoodFromTreeToStoragePit", "", "");
            float[] got = {0};
            me.play("pickup.front_right", 0, 0.6f, () -> { got[0] = me.scene.villages.timber(t); if (got[0] > 0) { hold(t.model); carried.scale = Math.min(t.scale, me.height() * 0.9f / Math.max(1, t.model.height)); } });
            then(() -> got[0] > 0 && deliver(v, toSite, got[0], toSite));
            return true;
        }
        return false;
    }

    private boolean deliver(Village v, boolean food, float much) { return deliver(v, food, much, false); }
    private boolean deliver(Village v, boolean food, float much, boolean toSite) {
        float[] p = toSite ? me.scene.villages.site(v) : null;
        if (p == null) p = new float[] {v.store.x, v.store.z};
        boolean building = toSite && me.scene.villages.site(v) != null;
        if (!go(p[0], p[1], me.height() * 0.4f + (building ? 6 : 7))) { drop(); return false; }
        me.face(p[0] - me.body.x, p[1] - me.body.z);
        me.play("object_remove.put_down", 0, 0.6f, () -> {
            drop();
            if (building) me.scene.villages.supply(v, much, 0.25f); else me.scene.morals.by(me, () -> me.scene.villages.bring(v, food, much));
            done(Desire.KINDNESS, 0.8f);
            impress("creature help", 2, v.store.x, v.store.z);
        });
        me.play("individual.happy", 2);
        return true;
    }

    private void hold(org.openisle.format.ModelArchive.Model m) {
        drop();
        if (m == null) return;
        carried = new Instance(m, new Placement(Kind.OBJECT, "CREATE_TOOL", "", me.body.x, me.body.z), me.body.y, 1);
        carried.fixed = true;
        carried.scale = Math.max(1, me.height() / 4) / Math.max(1, m.height / 1.5f);
        me.scene.instances.add(carried);
        carry();
    }

    private void carry() {
        float s = (float) Math.sin(me.body.yaw), c = -(float) Math.cos(me.body.yaw), f = me.height() * 0.34f;
        carried.x = me.body.x + s * f;
        carried.z = me.body.z + c * f;
        carried.y = me.body.y + me.height() * 0.5f;
        carried.yaw = me.body.yaw;
        carried.light = me.body.light;
        carried.place();
    }

    /** It thinks better of whatever it was about. */
    void stop() { next = null; drop(); }
    private void drop() {
        if (carried != null) { me.scene.instances.remove(carried); carried = null; }
    }

    /** Whether the player has it on the leash, has sent it somewhere, or it has its hands full. */
    boolean engaged() { return leash != null || told != null || toldPlace != null || lifted != null || keeping > 0 && kept; }

    /** A miracle for somebody in need, if it knows one. */
    boolean aid(String base, float x, float z) { return casts(base) && cast(base, x, z); }

    private boolean cast(String base, float x, float z) {
        Spell s = me.scene.miracles == null ? null : me.scene.miracles.book().get(base);
        int n = Arrays.asList(BASES).indexOf(base);
        boolean far = base.equals("FIRE") || base.equals("LIGHTNING_BOLT") || base.equals("BEAM_EXPLOSION");
        if (s == null || !go(x, z, far ? 30 : 11)) return false;
        me.begin(ACTIONS[n], "", "");
        me.face(x - me.body.x, z - me.body.z);
        me.play("static.start_cast", 0);
        me.play("static.cast", 1.6f, 0.8f, () -> {
            me.scene.miracles.send(s, me.body.x, me.body.y + me.height() * 0.8f, me.body.z, x, z, me);
            shown(base);
            me.mind.add(Desire.TIREDNESS, 0.06f);
            me.mind.add(Desire.HUNGER, 0.05f);
            done(s.evil ? Desire.ANGER : Desire.KINDNESS, 0.8f);
        });
        me.play("static.end_cast", 0);
        return true;
    }

    private boolean soothe() {
        List<Instance> l = me.nearest(i -> i.placement.kind == Kind.VILLAGER && me.leaning("Stroke", Creature.name(i), Creature.group(i)) > -0.6f, 6); // firmly taught not to, it leaves them be
        return !l.isEmpty() && stroke(l.get(me.random.nextInt(l.size())));
    }

    private boolean stroke(Instance i) {
        if (!go(i.x, i.z, me.height() * 0.45f)) return false;
        me.target = i;
        me.begin("Stroke", Creature.name(i), Creature.group(i));
        me.play("object_keep.stroke", 3, 0.8f, () -> { done(Desire.KINDNESS, 0.5f); impress("creature kind", 1, i.x, i.z); });
        me.play("individual.feeling_nice", 2);
        return true;
    }

    private boolean lookAt(Instance i) {
        if (!go(i.x, i.z, me.height() * 0.5f + Math.min(9, i.model.radius * i.scale * 0.7f))) return false;
        me.target = i;
        me.begin("ExamineByLooking", Creature.name(i), Creature.group(i));
        me.play("extra_stands.relaxed", 3, 0.9f, () -> me.mind.add(Desire.CURIOSITY, -0.4f));
        return true;
    }

    static boolean small(Instance i) { return !i.fixed && (i.placement.command.equals("CREATE_MOBILEOBJECT") || i.placement.command.equals("CREATE_MOBILE_STATIC") && i.placement.type > 1) && i.model.radius * i.scale < 4; }

    private boolean pickUp(Instance i) {
        if (!go(i.x, i.z, me.height() * 0.42f)) return false;
        me.target = i;
        me.begin("ExamineByPickingUp", Creature.name(i), Creature.group(i));
        float was = i.y;
        me.play("pickup.front_right", 0, 0.6f, () -> { if (!i.held && !i.hidden) { i.held = true; lifted = i; } });
        me.play("object_keep.examine", 3);
        me.play("object_remove.put_down", 0, 0.7f, () -> { if (lifted == i) { lifted = null; me.scene.flights.launch(i, 0, 0, 0); } me.mind.add(Desire.CURIOSITY, -0.5f); });
        return true;
    }
    private Instance lifted;                       // something real in its hand

    private boolean kept;                          // and it is not to let go of it until told
    private float keeping;

    /** What it has picked up, or null. */
    public Instance holding() { return lifted; }
    void hold(Instance i) { i.held = true; lifted = i; kept = true; keeping = 40; }
    /** What it had in its hand has gone down its throat. */
    void eaten() { if (lifted != null) lifted.held = false; lifted = null; kept = false; }
    /** Has it out of its hand, for something else to deal with. */
    public Instance giveUp() { Instance i = lifted; lifted = null; kept = false; if (i != null) i.held = false; return i; }
    void release() { if (lifted == null) return; Instance i = lifted; lifted = null; kept = false; me.scene.flights.launch(i, 0, 0, 0); }

    /** Goes to fetch someone, through water if need be. */
    private boolean carryOff(Instance i) {
        if (!me.go(i.x, i.z, me.height() * 0.42f)) me.straight(i.x, i.z);
        me.target = i;
        me.begin("ExamineByPickingUp", Creature.name(i), Creature.group(i));
        me.play("pickup.front_right", 0, 0.6f, () -> { if (!i.held && !i.hidden && Math.hypot(i.x - me.body.x, i.z - me.body.z) < me.height() + 2) hold(i); });
        return true;
    }

    /** Keeps what it has picked up in its hand; called as it moves. */
    void grip() {
        if (lifted == null) return;
        if (kept) { if (!me.scripted && (leash == null || !leash.inHand()) && (keeping -= 0.016f) < 0) { release(); return; } } // it can't hold on for ever
        else if (!me.busy()) { Instance i = lifted; lifted = null; me.scene.flights.launch(i, 0, 0, 0); return; }
        float s = (float) Math.sin(me.body.yaw), c = -(float) Math.cos(me.body.yaw), f = me.height() * 0.34f;
        lifted.x = me.body.x + s * f; lifted.z = me.body.z + c * f; lifted.y = me.body.y + me.height() * 0.5f - lifted.model.height * lifted.scale * 0.4f;
        float[] palm = me.palm();                  // in its hand, once it has reached it
        if (palm != null) { lifted.x = palm[0]; lifted.y = palm[1] - lifted.model.height * lifted.scale * 0.5f; lifted.z = palm[2]; }
        lifted.pose.advance(0.016f);
        lifted.place();
    }

    // ---- anger

    private boolean rage() {
        Village v = strangers(320);
        if (v != null) {
            if (casts("FIRE") && me.random.nextFloat() < 0.35f * likes("CastFireball", "", "") && cast("FIRE", v.x, v.z)) return true;
            if (casts("LIGHTNING_BOLT") && me.random.nextFloat() < 0.3f * likes("CastLightningBolt", "", "") && cast("LIGHTNING_BOLT", v.x, v.z)) return true;
            List<Instance> l = me.nearest(i -> i.placement.kind == Kind.BUILDING && i.health > 0 && i.placement.town == v.id, 4);
            if (!l.isEmpty() && me.random.nextFloat() < 0.7f * likes("Destroy", "a building", "buildings") && smash(l.get(me.random.nextInt(l.size())))) return true;
            for (Instance i : me.nearest(i -> i.placement.kind == Kind.VILLAGER && !ours(i), 3)) if (stomp(i)) return true;
        }
        for (Instance i : me.nearest(Deeds::small, 3)) if (hurl(i)) return true;
        for (Instance i : me.nearest(i -> i.placement.command.equals("CREATE_NEW_TREE"), 3)) if (kick(i)) return true;
        me.begin("BeCrossWithPlayer", "", "");
        me.play("individual.angry", 4, 0.8f, () -> me.mind.add(Desire.ANGER, -0.5f));
        return true;
    }

    private boolean smash(Instance b) {
        if (b.health <= 0 || !go(b.x, b.z, me.height() * 0.35f + Math.min(12, b.model.radius * b.scale * 0.75f))) return false;
        me.target = b;
        me.begin("Destroy", "a building", "buildings");
        for (int n = 0; n < 3; n++) me.play(n == 1 ? "destroy.front_left" : "destroy.front_right", 1.1f, 0.6f, () -> {
            me.scene.morals.by(me, () -> me.scene.villages.hurt(b, 0.035f * Math.min(10, me.height()) * (1 + 0.4f * me.strength())));
            me.scene.ear.heard("crash", b, 14);
            for (int k = 0; k < 14; k++) me.scene.sparks.add(Sparks.Kind.SMOKE, b.x + Sparks.about(4), b.y + Sparks.any() * 3, b.z + Sparks.about(4), 1.2f, 1.6f, 0xB0A08A, 0.6f).moving(Sparks.about(2), 1.5f, Sparks.about(2));
            impress("creature rage", 1.5f, b.x, b.z);
        });
        me.play("individual.angry", 2, 0.7f, () -> done(Desire.ANGER, 0.7f));
        return true;
    }

    private boolean stomp(Instance i) {
        if (!go(i.x, i.z, me.height() * 0.35f)) return false;
        me.target = i;
        me.begin("Stomp", Creature.name(i), Creature.group(i));
        me.play("destroy.kick_low", 0.9f, 0.6f, () -> {
            if (Math.hypot(i.x - me.body.x, i.z - me.body.z) > me.height() * 0.6f + 1 || i.held) return; // it got away
            me.scene.morals.by(me, () -> me.scene.morals.effect(org.openisle.world.Morality.CRUSH, i, Math.min(0.6f, Math.max(0, i.health))));
            i.health -= 0.6f;
            if (i.health <= 0) { if (i.placement.kind == Kind.VILLAGER) { me.people++; me.scene.villages.killed(i, org.openisle.world.Morality.ANIMAL); } else me.animals++; if (me.scene.life != null) me.scene.life.perish(i); }
            me.scene.ear.heard("land", i, 12);
            impress("creature rage", 1, i.x, i.z);
        });
        me.play("individual.taunt", 1.5f, 0.6f, () -> done(Desire.ANGER, 0.5f));
        return true;
    }

    private boolean kick(Instance t) {
        if (!go(t.x, t.z, me.height() * 0.42f)) return false;
        me.target = t;
        me.begin("KickTree", "a tree", "trees");
        me.play("destroy.kick_low", 1.1f, 0.6f, () -> { me.scene.ear.heard("land", t, 9); if (!t.held) { t.lean(0.05f); t.place(); } });
        me.play("individual.feel_playful", 1.5f, 0.6f, () -> { me.mind.add(Desire.ANGER, -0.35f); me.mind.add(Desire.PLAY, -0.6f); });
        return true;
    }

    /** Picks something up and throws it: at others when angry, anywhere when playing. */
    private boolean hurl(Instance i) {
        if (!go(i.x, i.z, me.height() * 0.42f)) return false;
        me.target = i;
        boolean angry = me.desire == Desire.ANGER || on(Leash.Kind.AGGRESSION);
        me.begin(angry ? "Hurl" : "ThrowAround", Creature.name(i), Creature.group(i));
        me.play("pickup.front_right", 0, 0.6f, () -> { if (!i.held && !i.hidden) { i.held = true; lifted = i; } });
        me.play(angry ? "throw.hurl_high" : "throw.bowl", 0, 0.55f, () -> {
            if (lifted != i) return;
            lifted = null;
            Village v = angry ? strangers(90) : null;
            float a = v != null ? (float) Math.atan2(v.x - me.body.x, -(v.z - me.body.z)) : me.body.yaw, p = angry ? 19 : 9;
            me.scene.morals.by(me, () -> me.scene.flights.launch(i, (float) Math.sin(a) * p, angry ? 9 : 4, -(float) Math.cos(a) * p));
            me.scene.ear.heard("throw", i, p);
            done(angry ? Desire.ANGER : Desire.PLAY, 0.6f);
        });
        me.play("individual.happy", 1.5f);
        return true;
    }

    // ---- the rest of its moods

    private boolean play() {
        float r = me.random.nextFloat();
        Creature f = Together.friend(me, 120);
        if (f != null && me.random.nextFloat() < 0.35f * likes("CastAmusingSpellOnCreature", "", "")) for (String s : new String[] {"SMALL", "BIG", "ITCHY", "FAST", "INVISIBLE"}) if (casts(CHARM + s) && me.random.nextBoolean() && charm(CHARM + s, f)) return true;
        if (knows(DANCE) && r < 0.45f) return dance("DanceOnYourOwnByTheSea", Desire.PLAY);
        if (r < 0.7f) for (Instance i : me.nearest(Deeds::small, 4)) if (hurl(i)) return true;
        if (r < 0.9f) for (Instance i : me.nearest(i -> i.placement.command.equals("CREATE_NEW_TREE"), 3)) if (kick(i)) return true;
        me.begin("PullSillyFaces", "", "");
        me.play("individual.feel_playful", 2.5f);
        me.play("individual.play_action", 2.5f, 0.8f, () -> me.mind.add(Desire.PLAY, -0.7f));
        return true;
    }

    private boolean dance(String as, Desire d) {
        me.begin(as, "", "");
        me.play("dance.start", 0);
        me.play("dance." + (char) ('a' + me.random.nextInt(5)), 5);
        me.play("dance." + (char) ('a' + me.random.nextInt(5)), 5, 0.9f, () -> me.mind.add(d, -0.9f));
        me.play("dance.finish", 0);
        return true;
    }

    private boolean showOff(Village v, Instance at) {
        float x = at != null ? at.x : v.centre != null ? v.centre.x : v.x, z = at != null ? at.z : v.centre != null ? v.centre.z : v.z;
        if (!go(x, z, 13)) return false;
        boolean nasty = on(Leash.Kind.AGGRESSION) || leash == null && me.goodness() < -0.35f;
        boolean dance = !nasty && knows(DANCE) && me.random.nextBoolean();
        me.begin(dance ? "DanceWithVillagers" : "ShowImpressiveAnimation", "", "");
        me.face(x - me.body.x, z - me.body.z);
        Runnable wow = () -> impress(dance ? "creature dance" : nasty ? "creature fright" : "creature show", 3, x, z);
        if (dance) { me.play("dance.start", 0); me.play("dance.a", 5, 0.5f, wow); me.play("dance.c", 5, 0.8f, wow); me.play("dance.finish", 0); }
        else { me.play(nasty ? "individual.angry" : "individual.impress", 3.5f, 0.5f, wow); me.play(nasty ? "individual.taunt" : "individual.friendly_wave", 2.5f, 0.8f, wow); }
        me.play("move.stand", 0.4f, 0.5f, () -> done(Desire.IMPRESS, 0.9f));
        return true;
    }

    private void impress(String how, float much, float x, float z) {
        if (me.scene.villages != null && me.scene.villages.influence != null) me.scene.villages.influence.impress(how, awe * much * Math.max(1, me.height() / 4), x, z, 60);
    }

    private boolean cower() {
        if (afraidX != 0 || afraidZ != 0) {
            float dx = me.body.x - afraidX, dz = me.body.z - afraidZ, l = Math.max(1, (float) Math.hypot(dx, dz));
            float x = me.body.x + dx / l * 60, z = me.body.z + dz / l * 60;
            afraidX = afraidZ = 0;
            hurry = true;
            if (me.scene.terrain.heightAt(x, z) > Terrain.SEA && go(x, z, 5)) {
                me.begin("RunAwayFromPos", "", "");
                me.play("individual.frightened", 3, 0.8f, () -> { hurry = false; me.mind.add(Desire.FEAR, -0.6f); });
                return true;
            }
            hurry = false;
        }
        me.begin("BeFrightenedOnTheSpot", "", "");
        me.play("individual.frightened", 4, 0.9f, () -> me.mind.add(Desire.FEAR, -0.6f));
        return true;
    }

    private boolean mend() {
        if (casts("HEAL") && cast("HEAL", me.body.x, me.body.z)) { me.play("individual.feeling_nice", 1, 0.5f, () -> me.heal(0.5f)); return true; }
        me.begin("RestToGetBetter", "", "");
        me.play("static.start_sit", 0);
        me.play("static.sit", 20, 0.95f, () -> me.heal(0.3f));
        me.play("static.end_sit", 0);
        return true;
    }

    private boolean wave() {
        float[] e = eye;
        if (e == null || Math.hypot(e[0] - me.body.x, e[2] - me.body.z) > 160) return false;
        me.begin("WaveAtPlayer", "", "");
        me.face(e[0] - me.body.x, e[2] - me.body.z);
        me.play(new String[] {"individual.friendly_wave", "individual.look_at_me", "individual.pick_me"}[me.random.nextInt(3)], 4, 0.8f, () -> me.mind.add(Desire.ATTENTION, -0.8f));
        return true;
    }

    /** Shows how it feels. */
    private boolean tell() {
        Mind m = me.mind;
        String c = m.level(Desire.HUNGER) > 0.45f ? "individual.hungry" : m.level(Desire.THIRST) > 0.4f ? "concurrent.thirsty" : m.level(Desire.TIREDNESS) > 0.45f ? "individual.tired" : m.level(Desire.POO) > 0.3f ? "individual.need_a_poo"
                : m.hurt > 0.2f ? "individual.sad" : m.level(Desire.ANGER) > 0.4f ? "individual.angry" : "individual.happy";
        me.begin("CommunicateState", "", "");
        if (eye != null) me.face(eye[0] - me.body.x, eye[2] - me.body.z);
        me.play(c, 3, 0.8f, () -> m.add(Desire.SHOW, -0.9f));
        return true;
    }

    /** Does what it has just seen the player do. */
    private boolean mimic() {
        String a = copying;
        copying = "";
        me.mind.add(Desire.MIMIC, -1);
        if (a.isEmpty()) return false;
        Village v = mine();
        if (a.equals("ThrowAround") || a.equals("Hurl")) { for (Instance i : me.nearest(Deeds::small, 4)) if (hurl(i)) return true; return play(); }
        if (casts(a) && a.startsWith(CHARM)) return charm(a, Together.friend(me, 200));
        if (casts(a)) {
            if (v != null && v.store != null && (a.equals("FOOD") || a.equals("WOOD"))) return cast(a, v.store.x, v.store.z);
            double t = me.random.nextDouble() * 6.28;
            return cast(a, me.body.x + (float) Math.cos(t) * 18, me.body.z + (float) Math.sin(t) * 18);
        }
        if (Arrays.asList(BASES).contains(a)) {    // it goes through the motions, but nothing comes of it yet
            me.begin("GestureScribble", "", "");
            me.play("static.start_cast", 0); me.play("static.cast", 1.5f); me.play("static.end_cast", 0); me.play("individual.confused", 2);
            return true;
        }
        return v != null && help(v, true);
    }

    // ---- saved with the rest of it

    List<String> record() {
        List<String> l = new ArrayList<>();
        known.forEach((k, v) -> l.add("knows\t" + k + "\t" + v));
        return l;
    }
    void recall(String[] f) { if (f.length > 2 && f[0].equals("knows") && f[1].matches("[WM]\\d+")) known.put(f[1], Math.max(0, Math.min(1, Float.parseFloat(f[2])))); }
    void forget() { known.clear(); news.clear(); stop(); }
}
