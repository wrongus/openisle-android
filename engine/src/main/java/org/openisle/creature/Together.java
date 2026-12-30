package org.openisle.creature;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.openisle.format.MapScript.Kind;
import org.openisle.world.Scene.Instance;
import org.openisle.world.Villages.Village;

/**
 * Something two creatures do with each other: one asks, and the other does as it is told until it is over. Which things there are for
 * wanting to be friends, teaching and missing someone comes from the game's own table of actions for each desire.
 * What happens in each, step by step, and for how long, is ported from openblack's Creature/CreatureFriendAgendas (GPL-3.0).
 * How likely each is, is our own guess.
 */
final class Together {
    private static final class Step {
        final BooleanSupplier begin;
        final float most;
        Step(BooleanSupplier begin, float most) { this.begin = begin; this.most = most; }
    }

    final Creature a, b;                           // the one who asked, and its friend
    final String action;
    private final Desire wish;
    private final Deque<Step> steps = new ArrayDeque<>();
    private float left;
    private boolean begun, over;
    private Instance toy;

    private Together(Creature a, Creature b, String action, Desire wish) { this.a = a; this.b = b; this.action = action; this.wish = wish; }

    // ---- who, and what

    /** The other one of its family, if it is about and has nothing better to do; or null. */
    static Creature friend(Creature me, float within) {
        for (Creature c : me.scene.creatures) if ((c.master == me || me.master == c) && ready(c) && gap(me, c) < within) return c;
        return null;
    }
    /** One who is there, whatever it is doing. */
    static Creature kin(Creature me) { for (Creature c : me.scene.creatures) if ((c.master == me || me.master == c) && !c.body.hidden) return c; return null; }

    static boolean ready(Creature c) {
        return fit(c) && c.with == null && !c.sleeping() && !c.handled() && !c.deeds.engaged() && !c.unwell() && (c.master == null || c.follows);
    }
    private static boolean fit(Creature c) { return !c.scripted && !c.guest && !c.unchosen && c.bout == null && c.holder == null && !c.body.hidden && !c.body.held && c.scene.creatures.contains(c); }
    static double gap(Creature a, Creature b) { return Math.hypot(a.body.x - b.body.x, a.body.z - b.body.z); }

    /** Thinks of something to do with a friend, and asks it. */
    static boolean start(Creature me, Desire d) {
        Creature f = friend(me, 200);
        if (f == null || !ready(me)) return false;
        List<Object[]> ways = new ArrayList<>();
        if (d == Desire.TEACH) {
            for (String[] s : SHOWN) if (me.deeds.casts(s[0]) && !f.deeds.casts(s[0])) ways.add(way(me, s[1], 1.5f));
            ways.add(way(me, "ConfuseFriend", 0.15f));
            if (me.scene.temple != null && Math.hypot(me.scene.temple.x - me.body.x, me.scene.temple.z - me.body.z) < 350) ways.add(way(me, "ShowFriendCitadel", 0.25f));
        } else if (d == Desire.MISS) {
            ways.add(way(me, "PineForFriend", 1));
            ways.add(way(me, "LookForFriend", 1.2f));
        } else {
            Mind m = me.mind, n = f.mind;
            float glad = 1 - Math.max(m.level(Desire.HUNGER), m.level(Desire.TIREDNESS));
            ways.add(way(me, "DanceWithFriend", 1.3f * glad));
            ways.add(way(me, "SmileAtFriend", 0.35f));
            ways.add(way(me, "WaveAtFriend", 0.6f));
            ways.add(way(me, "KissFriend", 0.5f + 0.4f * me.goodness()));
            ways.add(way(me, "BeHappyWithFriend", 0.6f * glad));
            ways.add(way(me, "TalkToFriend", 0.6f));
            ways.add(way(me, "TellFriendAJoke", 0.6f));
            ways.add(way(me, "ShowOffToFriend", 0.4f));
            ways.add(way(me, "HowlAtFriend", me.species == Species.WOLF ? 0.8f : 0.15f));
            ways.add(way(me, "ArgueWithFriend", 0.15f + 0.8f * m.level(Desire.ANGER)));
            ways.add(way(me, "MopeAboutWithFriend", 0.1f + 0.7f * (1 - glad)));
            ways.add(way(me, "SitWithFriend", 0.4f + m.level(Desire.REST)));
            ways.add(way(me, "SleepWithFriend", 1.6f * m.level(Desire.TIREDNESS)));
            ways.add(way(me, "DrinkWithFriend", 1.6f * m.level(Desire.THIRST) + 0.6f * n.level(Desire.THIRST)));
            ways.add(way(me, "PooWithFriend", 1.6f * m.level(Desire.POO)));
            ways.add(way(me, "EatFromFieldWithFriend", 1.6f * m.level(Desire.HUNGER) + 0.6f * n.level(Desire.HUNGER)));
            ways.add(way(me, "PlayThrowingGameWithFriend", 1.1f * glad));
            ways.add(way(me, "GiveFriendToy", 0.5f));
            ways.add(way(me, "HelpTownWithFriend", 0.3f + 0.4f * me.goodness()));
            ways.add(way(me, "AttackWithFriend", 0.15f - 0.5f * me.goodness()));
            for (Creature o : me.scene.creatures) if (o != me && o != f && !o.body.hidden && gap(me, o) < 90) { ways.add(way(me, "ExamineOtherCreatureWithFriend", 0.7f)); break; }
        }
        ways.removeIf(w -> (float) w[0] <= 0.02f);
        ways.sort((p, q) -> Float.compare((float) q[0], (float) p[0]));
        for (Object[] w : ways) if (start(me, f, (String) w[1], d)) return true;
        return false;
    }

    private static final String[][] SHOWN = {{"FOOD", "ShowFriendSpellMagicFood"}, {"WOOD", "ShowFriendSpellMagicWood"}, {"FIRE", "ShowFriendSpellFireball"}, {"LIGHTNING_BOLT", "ShowFriendSpellLightningBolt"}, {"STORM", "ShowFriendSpellLightningStorm"}};

    private static Object[] way(Creature me, String action, float much) {
        float taught = me.leaning(action, "", "");
        return new Object[] {taught < -0.6f ? 0 : much * (1 + 0.9f * taught) * (action.equals(me.lastTogether) ? 0.15f : 1) * (0.3f + me.random.nextFloat()), action};
    }

    static boolean start(Creature me, Creature f, String action, Desire d) {
        Together t = new Together(me, f, action, d);
        if (!t.plan()) return false;
        me.cancel();
        f.cancel();
        me.with = f.with = t;
        me.lastTogether = action;
        me.desire = d;
        f.desire = Desire.FRIENDS;
        me.begin(action, "", "");
        f.begin(action, "", "");
        return true;
    }

    // ---- the parts they are made of

    private void step(float most, BooleanSupplier s) { steps.add(new Step(s, most)); }
    private void step(float most, Runnable r) { step(most, () -> { r.run(); return true; }); }

    /** One goes near a place, and the other to another; or either stays where it is. */
    private void go(Creature c, float x, float z, float reach) { step(40, () -> gap(c, x, z) < reach || c.go(x, z, reach, reach + 8)); }
    private static double gap(Creature c, float x, float z) { return Math.hypot(c.body.x - x, c.body.z - z); }
    private void near(float heights) { step(40, () -> gap(a, b) < heights * a.height() + b.height() * 0.4f || a.go(b.body.x, b.body.z, heights * a.height(), heights * a.height() + 8)); }
    /** Both at once: each to its own place. */
    private void places(float ax, float az, float bx, float bz) {
        step(40, () -> {
            boolean p = gap(a, ax, az) < a.height() * 0.5f || a.go(ax, az, a.height() * 0.4f, a.height() + 4), q = gap(b, bx, bz) < b.height() * 0.5f || b.go(bx, bz, b.height() * 0.4f, b.height() + 4);
            return p && q;
        });
    }
    /** Side by side: from halfway between them, each its own height along the map. */
    private void beside(float x, float z) { float s = a.body.x >= b.body.x ? 1 : -1; places(x + s * a.height(), z, x - s * b.height(), z); }
    private void beside() { beside((a.body.x + b.body.x) / 2, (a.body.z + b.body.z) / 2); }
    private void about(float x, float z, float r) { float s = a.body.x >= b.body.x ? 1 : -1; places(x + s * r / 4, z + r / 4, x - s * r / 4, z - r / 4); }

    private static void act(Creature c, String clip, float seconds) { c.play(clip, seconds); }
    private static void look(Creature c, float x, float z, float seconds) { c.face(x - c.body.x, z - c.body.z); c.play("move.stand", seconds); }
    private void eye(Creature c, float seconds) { Creature o = c == a ? b : a; look(c, o.body.x, o.body.z, seconds); }
    private void faces(float seconds) { step(seconds + 4, () -> { eye(a, seconds); eye(b, seconds); }); }
    /** One does something towards the other. */
    private void does(Creature c, String clip, float seconds) { step(seconds + 12, () -> { Creature o = c == a ? b : a; c.face(o.body.x - c.body.x, o.body.z - c.body.z); act(c, clip, seconds); }); }
    private void both(String clip, float seconds) { step(seconds + 12, () -> { act(a, clip, seconds); act(b, clip, seconds); }); }
    private float extra(float s) { return a.random.nextFloat() * s; }
    private boolean half() { return a.random.nextBoolean(); }

    private void show(String clips, float seconds, Creature c) { String[] l = clips.split(" "); step(seconds * l.length + 12, () -> { for (String s : l) act(c, s, seconds); }); }

    /** The beginning that arguing, moping and showing off share. */
    private void closeUp() { near(3); step(12, () -> { eye(b, 1); eye(a, 1); }); }

    private boolean plan() {
        float mx = (a.body.x + b.body.x) / 2, mz = (a.body.z + b.body.z) / 2, h = a.height();
        switch (action) {
            case "SmileAtFriend": step(5, () -> eye(a, 0.6f)); does(a, "individual.feeling_nice", 2); does(b, "individual.feeling_nice", 2); return true;
            case "WaveAtFriend": step(5, () -> eye(b, 0.1f)); step(6, () -> eye(a, 1.4f)); step(14, () -> { act(a, "individual.friendly_wave", 3); act(b, "individual.friendly_wave", 3); }); return true;
            case "HowlAtFriend": step(6, () -> eye(a, 2)); does(a, "misc.howl", 3); return true;
            case "PineForFriend": step(6, () -> eye(a, 2)); does(a, "point.hi_right", 2); does(a, "individual.sad", 0); return true;
            case "LookForFriend": does(a, "point.hi_right", 2); does(a, "individual.sad", 0); near(3); does(a, "individual.happy", 2); return true;
            case "DanceWithFriend": {
                near(2);
                step(5, () -> eye(a, 0.1f));
                does(a, "individual.happy", 0);
                faces(0.1f);
                step(34, () -> { dance(a); dance(b); }); // twenty seconds, as when a creature dances alone
                return true;
            }
            case "BeHappyWithFriend": beside(); faces(0.1f); both("individual.happy", 0); return true;
            case "PooWithFriend":
                beside();
                step(20, () -> { a.squat(4); b.squat(4); });
                step(12, () -> { eye(a, 4 + extra(4)); eye(b, 4); });
                does(a, "individual.happy", 0);
                return true;
            case "SitWithFriend": case "SitOnTopOfHillWithFriend": {
                about(mx, mz, 1.7f * (h + b.height()));
                faces(0.1f);
                step(28, () -> { sit(a, 10 + extra(5)); sit(b, 10 + extra(5)); });
                faces(0.1f);
                does(a, "individual.happy", 0);
                return true;
            }
            case "SleepWithFriend":
                if (half()) does(a, "concurrent.yawn", 2);
                about(mx, mz, 2 * (h + b.height()));
                faces(0.1f);
                step(40, () -> { nap(a); nap(b); });
                does(a, "individual.confused", 0);
                return true;
            case "DrinkWithFriend": {
                float[] s = a.paths.shore(a.body.x, a.body.z);
                if (s == null || gap(a, s[0], s[1]) > 260) return false;
                step(60, () -> { boolean ok = a.go(s[0], s[1], 2, 8); b.go(s[0] - (s[3] >= 0 ? 1 : -1) * h * 0.8f, s[1] + (s[2] >= 0 ? 1 : -1) * h * 0.8f, 2, h); return ok; });
                step(22, () -> { for (Creature c : new Creature[] {a, b}) { c.face(s[2], s[3]); c.play("individual.drink", 7, 1, () -> { c.mind.add(Desire.THIRST, -1); c.mind.add(Desire.POO, 0.08f); }); } });
                step(12, () -> eye(a, 4 + extra(4)));
                return true;
            }
            case "KissFriend": {
                near(0.9f);
                step(6, () -> { float d = Math.max(0.5f, (float) gap(a, b)), want = 0.3f * (a.height() + b.height()) * 0.8f, k = want / d; float x = b.body.x + (a.body.x - b.body.x) * k, z = b.body.z + (a.body.z - b.body.z) * k; if (d > want) a.straight(x, z); });
                faces(0.1f);
                step(14, () -> { boolean tall = a.height() > b.height() * 1.15f; act(a, tall ? "misc.kiss_lo" : "misc.kiss_hi", 0); act(b, tall ? "misc.kiss_hi" : "misc.kiss_lo", 0); });
                if (half()) { step(14, () -> { eye(a, 10); eye(b, 10); }); does(a, "individual.happy", 0); }
                return true;
            }
            case "TalkToFriend": case "TellFriendAJoke": {
                boolean joke = action.startsWith("Tell");
                near(3);
                step(14, () -> { eye(a, 4 + extra(4)); eye(b, 4); });
                step(16, () -> { act(a, "concurrent.talk", 4); if (!joke) act(b, "concurrent.talk", 4); });
                if (joke) does(b, "misc.laugh", 3);
                return true;
            }
            case "ArgueWithFriend":
                closeUp();
                step(14, () -> { eye(a, 4 + extra(4)); eye(b, 4); });
                does(a, "point.hi_right", 2);
                both("individual.angry", 0);
                step(12, () -> { act(a, "move.stand", 5); act(b, "move.stand", 5); });
                step(6, () -> { eye(a, 2); a.mind.add(Desire.ANGER, -0.4f); b.mind.add(Desire.ANGER, -0.3f); });
                does(a, "individual.happy", 0);
                return true;
            case "MopeAboutWithFriend":
                closeUp();
                step(14, () -> { eye(a, 4 + extra(4)); eye(b, 4); });
                does(b, "individual.sad", 0);
                does(a, "individual.sad", 0);
                if (half()) does(a, "individual.happy", 0);
                return true;
            case "ShowOffToFriend": case "ConfuseFriend": {
                Instance home = a.scene.temple;
                closeUp();
                step(12, () -> eye(a, 4 + extra(4)));
                step(14, () -> { if (home != null) a.face(home.x - a.body.x, home.z - a.body.z); act(a, home == null ? "individual.impress" : "point.hi_right", 3); });
                step(6, () -> { if (home != null) look(b, home.x, home.z, 1); });
                does(a, "point.hi_right", 2);
                does(b, "individual.confused", 0);
                if (action.startsWith("Show")) does(a, "individual.happy", 0);
                return true;
            }
            case "ShowFriendCitadel": {
                Instance t = a.scene.temple;
                if (t == null) return false;
                float r = 1.2f * Math.min(45, t.model.radius * t.scale) + 1.5f * h;
                near(3);
                step(90, () -> { boolean p = a.go(t.x, t.z, r, r + 40); b.go(t.x, t.z, r, r + 45); return p; });
                step(14, () -> { a.face(t.x - a.body.x, t.z - a.body.z); act(a, "point.hi_right", 3); });
                step(12, () -> { look(b, t.x, t.z, 5 + extra(8)); look(a, b.body.x, b.body.z, 5 + extra(8)); });
                return true;
            }
            case "ExamineOtherCreatureWithFriend": {
                Creature o = null;
                for (Creature c : a.scene.creatures) if (c != a && c != b && !c.body.hidden && gap(a, c) < 90) o = c;
                if (o == null) return false;
                Creature who = o;
                step(4, () -> { look(a, who.body.x, who.body.z, 0.1f); look(b, who.body.x, who.body.z, 0.1f); });
                step(8, () -> { a.face(who.body.x - a.body.x, who.body.z - a.body.z); b.face(who.body.x - b.body.x, who.body.z - b.body.z); act(a, "point.hi_right", 1); act(b, "point.hi_right", 1); });
                if (half()) does(b, "individual.happy", 0);
                if (half()) does(a, "individual.happy", 0);
                return true;
            }
            case "HelpTownWithFriend": case "AttackWithFriend": {
                boolean kind = action.startsWith("Help");
                Village v = a.deeds.town(kind);
                if (v == null) return false;
                float x = v.store == null ? v.x : v.store.x, z = v.store == null ? v.z : v.store.z;
                step(5, () -> eye(a, 0.1f));
                does(a, "individual.happy", 0);
                step(10, () -> { a.face(x - a.body.x, z - a.body.z); act(a, "point.hi_right", 2); });
                step(80, () -> { boolean p = a.go(x, z, 14 + h, 40 + h); b.go(x, z, 14 + h, 45 + h); return p; });
                faces(0.1f);
                step(1, () -> { for (Creature c : new Creature[] {a, b}) c.mind.add(kind ? Desire.KINDNESS : Desire.ANGER, 1); });
                return true;
            }
            case "EatFromFieldWithFriend": {
                Village v = a.deeds.town(true);
                float[] p = v == null || v.store == null ? null : a.scene.villages.ripe(v, a.body.x, a.body.z);
                if (p == null || gap(a, p[0], p[1]) > 300) return false;
                step(70, () -> { boolean ok = a.go(p[0] + 4, p[1], 4, 14); b.go(p[0] - 4, p[1], 4, 14); return ok; });
                step(4, () -> { look(a, p[0], p[1], 0.1f); look(b, p[0], p[1], 0.1f); });
                step(16, () -> { for (Creature c : new Creature[] {a, b}) c.play("pickup.front_right", 0, 0.6f, () -> { if (a.scene.villages.reap(v, p[0], p[1], 200 * c.height()) > 0) c.fed(0.5f); }); });
                both("object_remove.eat", 0);
                step(1, () -> { a.deeds.sawWork(Deeds.FIELD, 0.25f); b.deeds.sawWork(Deeds.FIELD, 0.25f); });
                does(a, "individual.happy", 0);
                return true;
            }
            case "PlayThrowingGameWithFriend": case "GiveFriendToy": {
                List<Instance> l = a.nearest(Deeds::small, 6);
                for (Instance i : l) if (toy == null && a.dist(i) < 160 || toy != null && !plaything(toy) && plaything(i)) toy = i;
                if (toy == null) return false;
                Instance t = toy;
                step(60, () -> !t.held && !t.hidden && a.go(t.x, t.z, h * 0.42f, h * 0.42f + 6));
                step(12, () -> { a.face(t.x - a.body.x, t.z - a.body.z); a.play("pickup.front_right", 0, 0.6f, () -> a.deeds.take(t)); });
                if (action.startsWith("Give")) {
                    step(40, () -> a.deeds.holding() == t && (gap(a, b) < h || a.go(b.body.x, b.body.z, h * 0.8f, h + 6)));
                    step(6, () -> eye(a, 0.1f));
                    step(12, () -> a.play("object_remove.put_down", 0, 0.7f, () -> a.deeds.letDrop()));
                    step(6, () -> { eye(a, 1.5f); eye(b, 1.5f); }); // until it has come to rest
                    step(50, () -> !t.held && b.go(t.x, t.z, b.height() * 0.42f, b.height() * 0.42f + 6));
                    step(12, () -> { b.face(t.x - b.body.x, t.z - b.body.z); b.play("pickup.front_right", 0, 0.6f, () -> b.deeds.take(t)); });
                    step(12, () -> { b.play("object_keep.examine", 4); eye(a, 5); });
                    step(12, () -> b.play("throw.bowl", 0, 0.55f, () -> b.deeds.toss(b.body.x + 9 * (float) Math.sin(b.body.yaw), b.body.z - 9 * (float) Math.cos(b.body.yaw), 0)));
                    does(b, "individual.happy", 0);
                    return true;
                }
                step(40, () -> a.deeds.holding() == t && (Math.abs(gap(a, b) - 5 * h * 0.6f) < h || a.go(b.body.x, b.body.z, 5 * h * 0.6f, 5 * h)));
                step(6, () -> { eye(a, 0.1f); eye(b, 0.1f); });
                for (int n = 0; n < 2; n++) {
                    Creature from = n == 0 ? a : b, to = n == 0 ? b : a;
                    step(12, () -> { from.face(to.body.x - from.body.x, to.body.z - from.body.z); eye(to, 2); from.play("throw.hurl_high", 0, 0.55f, () -> from.deeds.toss(to.body.x, to.body.z, 0.82f * to.height())); });
                    step(5, () -> { eye(a, 3); eye(b, 3); });
                    if (n == 1) break;
                    step(50, () -> !t.held && !t.hidden && b.go(t.x, t.z, b.height() * 0.42f, b.height() * 0.42f + 6));
                    step(12, () -> { b.face(t.x - b.body.x, t.z - b.body.z); b.play("pickup.front_right", 0, 0.6f, () -> b.deeds.take(t)); });
                    step(6, () -> b.deeds.holding() == t);
                }
                both("individual.happy", 2);
                return true;
            }
            default: break;
        }
        for (String[] s : SHOWN) if (s[1].equals(action)) return showing(s[0]);
        return false;
    }

    /** Works a miracle where the other can see how it is done. */
    private boolean showing(String base) {
        boolean makes = base.equals("FOOD") || base.equals("WOOD");
        float x, z, h = a.height();
        if (makes) {
            Village v = a.deeds.town(true);
            if (v == null || v.store == null || gap(a, v.store.x, v.store.z) > 400) return false;
            x = v.store.x; z = v.store.z;
        } else {
            List<Instance> l = a.nearest(i -> i.placement.command.equals("CREATE_NEW_TREE") && a.dist(i) < 250, 60);
            l.removeIf(i -> i.scripted || a.village(i.x, i.z)); // nothing that would set the village alight
            if (l.isEmpty()) return false;
            Instance t = l.get(Math.min(3, l.size() - 1));
            x = t.x; z = t.z;
        }
        near(makes ? 3.5f : 1.5f);
        step(4, () -> eye(a, 0.1f));
        float away = makes ? 12 + h : 5 * h * 0.6f;
        step(80, () -> { boolean p = a.go(x, z, away, away + 20); b.go(x, z, away * 0.9f, away + 25); return p; });
        step(10, () -> { a.face(x - a.body.x, z - a.body.z); act(a, "point.hi_right", 2); });
        step(4, () -> look(b, a.body.x, a.body.z, 0.1f));
        step(4, () -> look(b, x, z, 0.1f));
        step(40, () -> a.deeds.demonstrate(base, x, z));
        faces(0.5f);
        return true;
    }

    private static boolean plaything(Instance i) { String s = (i.placement.label() + i.placement.key).toLowerCase(); return s.contains("toy") || s.contains("ball"); }

    private static void dance(Creature c) {
        c.play("dance.start", 0);
        for (int i = 0; i < 4; i++) c.play("dance." + (char) ('a' + c.random.nextInt(5)), 5);
        c.play("dance.finish", 0);
    }
    private static void sit(Creature c, float seconds) { c.play("static.start_sit", 0); c.play("static.sit", seconds, 0.9f, () -> { c.mind.add(Desire.REST, -1); c.mind.add(Desire.TIREDNESS, -0.03f); }); c.play("static.end_sit", 0); }
    private static void nap(Creature c) { c.play("static.start_sleep", 0); c.play("static.sleep", 17, 0.95f, () -> c.mind.add(Desire.TIREDNESS, -0.5f)); c.play("static.end_sleep", 0); }

    // ---- as it goes on

    /** Called every turn by the one who asked. */
    void step(float dt) {
        if (over) return;
        if (!fit(a) || !fit(b) || a.deeds.leash != null || b.deeds.leash != null || gap(a, b) > 260) { end(); return; }
        if (a.handled() || b.handled()) return;    // the player has them for a moment
        if (begun) {
            if ((left -= dt) > 0 && (a.busy() || b.busy())) return;
            if (left <= 0) { a.still(); b.still(); }
        }
        begun = true;
        Step s = steps.poll();
        if (s == null) { finish(); return; }
        left = s.most;
        if (!s.begin.getAsBoolean()) end();
    }

    /** One with nothing to do just now watches the other. */
    void rest(Creature c, float dt) {
        Creature o = c == a ? b : a;
        c.turn(o.body.x - c.body.x, o.body.z - c.body.z, 2.5f * dt);
        c.body.pose.play(c.clip("move.stand"), 0);
    }

    private void finish() {
        a.mind.add(wish, -1);
        b.mind.add(Desire.FRIENDS, -0.7f);
        a.mind.add(Desire.MISS, -1);
        b.mind.add(Desire.MISS, -1);
        if (action.startsWith("Dance")) { a.deeds.sawWork(Deeds.DANCE, 0.25f); b.deeds.sawWork(Deeds.DANCE, 0.25f); }
        a.done = action;
        end();
    }

    /** It is over, one way or another. */
    void end() {
        if (over) return;
        over = true;
        a.mind.add(wish, -0.3f);
        for (Creature c : new Creature[] {a, b}) if (c.with == this) { c.with = null; c.deeds.letDrop(); c.cancel(); }
    }
}
