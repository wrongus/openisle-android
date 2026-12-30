package org.openisle.script;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.openisle.creature.Creature;
import org.openisle.creature.Fight;
import org.openisle.format.AnimationArchive.Clip;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ObjectInfo;
import org.openisle.format.ObjectInfo.Reward;
import org.openisle.format.ObjectInfo.Spell;
import org.openisle.script.Machine.Task;
import org.openisle.script.Stage.Thing;
import org.openisle.world.Scene;
import org.openisle.world.Scene.Instance;
import org.openisle.world.Sparks;
import org.openisle.world.Terrain;
import org.openisle.world.Villages.Village;
import org.openisle.world.Vortex;

/** What the first land's other quests need beyond the main story: rewards, dispensers, flocks of sheep, a cauldron, an ark. */
final class Quests {
    /** The scripts, in the order the land's own control script starts them, and what has to be so before each will show its scroll. */
    static final String[] FIRST = {"SingingStoneCircle", "ThrowingStones", "TheLostFlock"};
    static final String[] LATER = {"TheMissionaries", "MagicMushroom", "HermitMain", "CreatureSavingPeople", "PiedPiper", "CreatureGuardian", "LeaveThroughVortexL1"};
    private static final Set<String> SOURCES = new HashSet<>(java.util.Arrays.asList("SingingStoneCircle.txt", "ThrowingStones.txt", "TheLostFlock.txt", "TheHermit.txt", "PiedPiper.txt",
            "TheMissionaries.txt", "CreatureSavingPeople.txt", "MagicMushroom.txt", "CreatureDevelopment.txt", "CreatureGuide.txt", "CreatureHelp.txt", "CreatureGuardian.txt", "LeaveThroughVortexl1.txt", "Reward.txt", "ChallengeNotify.txt", "DidYouKnow.txt", "CreatureBreeder.txt", "SwapCreatures.txt", "GreetingsFromTheBrotherHood.txt", "Bowling.txt", "Dojo.txt", "DojoReminder.txt", "CreatureHerder.txt", "TheRaces.txt", "TykesNest.txt", "TykesComingOfAge.txt", "BabySitter.txt", "CustomTykeManager.txt", "ZebraChallenge.txt", "ZediFight.txt"));
    /** What the creature is taught, in the land's own order. */
    static final String[] LESSONS = {"CreatureDevSeeHome", "CreatureDevLearnToEat", "CreatureDevPunishment", "CreatureDevLeashIntro", "CreatureDevLeashAttachToHouse",
            "MeetTheGuide", "GuideAsksToMeetYourCreature", "GuideImpressTownLesson", "GuideImpressTownNextLesson", "CreatureDevGuideTeachesFight", "TheStorm"};
    static boolean lesson(String s) { return java.util.Arrays.asList(LESSONS).contains(s); }
    /** Whether a lesson needs the guide. */
    static boolean guided(String s) { return java.util.Arrays.asList(LESSONS).indexOf(s) > 4; }
    /** Whether a quest comes once a lesson is over; "" for those that wait for none. */
    static boolean after(String quest, String lesson) {
        String l = quest.equals("MagicMushroom") ? "CreatureDevPunishment" : quest.equals("HermitMain") ? "CreatureDevLeashIntro" : quest.equals("CreatureSavingPeople") ? "CreatureDevLeashAttachToHouse" : quest.equals("PiedPiper") ? "GuideImpressTownLesson" : quest.equals("CreatureGuardian") || quest.equals("LeaveThroughVortexL1") ? "CreatureDevGuideTeachesFight" : "";
        return l.equals(lesson);
    }
    static boolean ours(String quest) { return java.util.Arrays.asList(FIRST).contains(quest) || java.util.Arrays.asList(LATER).contains(quest); }
    static boolean known(String name, String source) { return name.equals("TykeRestraint") || name.equals("ChallengeHighlightNotifyWithScriptLockedCreature") || name.equals("TrialNotifyWithScriptLockedCreature") || SOURCES.contains(source) || name.equals("HelpJustTalk") || name.equals("SetupCreatureIsleCreature") || name.equals("DisableCreatureIsleCreature") || name.equals("ChallengeHighlightNotifyCI") || name.equals("ScriptLockedHighlight") || name.equals("ScaleCreature") || name.equals("CreatureDropsHeldObject") || name.equals("KeepCreatureHealthy") || name.equals("HealFightVictorOverTime") || name.equals("HelpJustTalkMaybeWithSpirits"); }

    // By their place in AllMeshes.h.
    private static final int CHEST = 681, ARK = 425, CAULDRON = 437, MUSHROOM = 463, OPENING = 219, CLOSING = 218;
    static final float GROWN = 12;         // metres: a creature's full height, against which scripts measure it

    private final Stage stage;
    private final Scene scene;
    private final Stage.Host host;
    final Trials trials;
    private final Map<Instance, Integer> chests = new HashMap<>(); // what is in each
    private final Map<Thing, float[]> falling = new HashMap<>();
    private final Map<Thing, Integer> magic = new HashMap<>(); // which miracle a dispenser gives
    private Instance cave;                         // whose door is moving
    private float door;
    private boolean ajar;
    private double sung;                           // when the song now playing began
    private Instance ark;
    private float sailed = -1;

    Quests(Stage stage, Scene scene, Stage.Host host) { this.stage = stage; this.scene = scene; this.host = host; trials = new Trials(stage, scene, host); }

    private int readyNumber;
    private double magical = -9;

    void song() { sung = stage.now(); }

    // ---- making things

    Instance make(Kind kind, String command, String key, int type, float x, float z, float scale, float yaw) {
        Placement p = new Placement(kind, command, key, x, z);
        p.type = type;
        p.scale = scale;
        p.yaw = yaw;
        Model m = host.body(p);
        if (m == null) return null;
        Instance i = new Instance(m, p, scene.terrain.heightAt(x, z), scene.terrain.lightAt(x, z));
        scene.instances.add(i);
        return i;
    }

    private Instance shape(int mesh, String command, float x, float z) {
        Model m = host.model(mesh);
        if (m == null) return null;
        Instance i = new Instance(m, new Placement(Kind.OBJECT, command, "", x, z), scene.terrain.heightAt(x, z), scene.terrain.lightAt(x, z));
        i.scripted = true;
        scene.instances.add(i);
        return i;
    }

    /** Something of a kind that the main story never makes; 0 if it isn't one of ours. */
    int create(int kind, int type, float[] p, float scale, float yaw) {
        Instance i = null;
        float x = p[0], z = p[2];
        switch (kind) {
            case 3: if (type == 68) { i = shape(ARK, "CREATE_TOOL", x, z); if (i != null) { i.scripted = i.fixed = true; i.scale = scale; i.place(); } break; } else { String n = host.info() == null ? "" : host.info().feature(type); if (!n.isEmpty()) i = make(Kind.BUILDING, "CREATE_NEW_FEATURE", n, 0, x, z, scale, yaw); break; }
            case 5: i = host.person(ObjectInfo.person(type), x, z); if (i != null) age(i, 8); break;
            case 6:
                i = make(Kind.ANIMAL, "CREATE_NEW_ANIMAL", "", type, x, z, scale, yaw);
                if (i != null && scene.life != null) scene.life.hatch(i);
                break;
            case 8: case 33:
                i = host.rock(type, x, z, yaw);
                if (i != null) {
                    i.scale = scale;
                    if (type == 8 || type == 6) i.fixed = true;
                    i.place();
                }
                break;
            case 30: {                             // a miracle in its bubble
                String s = host.info() == null ? null : host.info().seed(type);
                Spell a = s == null || scene.miracles == null ? null : scene.miracles.book().get(s);
                if (a != null) i = scene.miracles.plant(a, x, z);
                break;
            }
            case 20: i = make(Kind.OBJECT, "CREATE_MOBILEOBJECT", "", type, x, z, scale, yaw); if (i != null) { i.scripted = true; i.fixed = type != 40; } break; // a marker is there to be thrown
            case 15: { int n = stage.place(p); winds.put(stage.things.get(n), new float[] {x, z, 1e9f, 1e9f, 1e9f}); return n; }
            case 23: { scene.vortex = new Vortex(scene, x, z).dressed(scene.pictures); scene.vortex.still = stage.machineRunning("CreatureIsleIntro"); int n = stage.place(p); gate = stage.things.get(n); return n; }
            case 22: i = make(Kind.TREE, "CREATE_NEW_TREE", "", type, x, z, scale, yaw); if (i != null) i.scripted = true; break;
            case 32: return puzzle(x, z);
            case 41: if (type != 16) return 0; i = trials.ballista(x, z); break;
            case 48: if (type < 0 || type >= Trials.FLOWERS.length) return 0; i = shape(Trials.FLOWERS[type], "CREATE_FLOWERS", x, z); if (i != null) i.fixed = true; break;
            case 35: i = make(Kind.OBJECT, "CREATE_FIELD", "", 0, x, z, scale, yaw); if (i != null) i.scripted = i.fixed = true; break;
            case 36:
                i = make(Kind.BUILDING, "CREATE_SPELL_DISPENSER", ObjectInfo.abode(type), 0, x, z, scale, yaw);
                if (i != null) i.scripted = i.fixed = true;
                break;
            default: return 0;
        }
        return i == null ? stage.place(p) : stage.number(i);
    }

    private void age(Instance i, float years) {
        i.placement.age = years;
        Model m = host.body(i.placement);
        if (m != null) i.model = m;
    }

    // ---- a temple's end

    private Instance doomed;
    private float clock, beam;
    private boolean glows, bursts;

    /** This temple is to come down. */
    void doom(Instance t) { doomed = t; clock = -1; beam = 0; glows = bursts = false; }

    /**
     * Its last moments, by openblack's timetable (TempleDestruction, GPL-3.0): beams leap about it for fourteen seconds, faster and
     * faster, it glows at ten, fades from fourteen, and bursts at twenty-one and a half. The game starts that at once; ours waits
     * until the temple is in view, part of the way through, so that the end is seen.
     */
    void fall(float dt) {
        if (doomed == null) return;
        if (doomed.hidden) { doomed = null; return; }
        org.openisle.render.Camera c = host.camera();
        if (clock < 0) { if (Math.hypot(c.x - doomed.x, c.z - doomed.z) > 260) return; clock = 6; scene.ear.heard("plasma", doomed, 1); }
        clock += dt;
        float high = doomed.model.height * doomed.scale;
        for (; clock < 14 && beam < clock; beam = Math.max(beam, clock - 0.4f) + 0.4f - 0.2f * clock / 14) {
            float[] a = side(high), b = side(high), was = a;
            for (int i = 1; i <= 8; i++) {
                float k = i / 8f, out = 1 + 0.6f * (float) Math.sin(k * Math.PI);
                float[] p = {doomed.x + (a[0] + (b[0] - a[0]) * k - doomed.x) * out, a[1] + (b[1] - a[1]) * k + Sparks.about(1), doomed.z + (a[2] + (b[2] - a[2]) * k - doomed.z) * out};
                scene.sparks.line(was[0], was[1], was[2], p[0], p[1], p[2], 0.35f, 0.7f, 0xFFD8A0, 0.3f + 0.5f * clock / 14).bright();
                was = p;
            }
        }
        if (clock > 10 && !glows) { glows = true; org.openisle.world.Effects.Effect e = scene.effects.start("MagicObjectCreated", doomed.x, doomed.y + high / 2, doomed.z, 14); if (e == null) scene.ear.heard("plasma", doomed, 1); }
        if (clock > 14) { doomed.fade = 1 - (clock - 14) / 20; for (int i = 0; i < 2; i++) { float[] p = side(high); scene.sparks.add(Sparks.Kind.SMOKE, p[0], p[1], p[2], 3, 2.5f, 0x4A3E36, 0.4f).moving(0, 3, 0).growing(1.5f); } }
        if (clock > 21.5f && !bursts) {
            bursts = true;
            scene.effects.start("BeamExplosionFX", doomed.x, doomed.y, doomed.z, 2);
            scene.effects.start("SmokeExplode", doomed.x, doomed.y + 6, doomed.z, 10);
            scene.ear.heard("blast", doomed, 1);
            for (int i = 0; i < 160; i++) { float[] p = side(high); float v = 8 + 22 * Sparks.any(), x = p[0] - doomed.x, z = p[2] - doomed.z, l = Math.max(1, (float) Math.hypot(x, z)); Sparks.Spark s = scene.sparks.add(i % 3 == 0 ? Sparks.Kind.SMOKE : Sparks.Kind.FLAME, p[0], p[1], p[2], 2 + 3 * Sparks.any(), 1.2f + Sparks.any(), i % 3 == 0 ? 0x4A3E36 : 0xFF8A2A, 0.9f).moving(x / l * v, 4 + 14 * Sparks.any(), z / l * v).growing(2); if (i % 3 != 0) s.bright(); }
        }
        if (clock > 22) { doomed.hidden = true; doomed = null; }
    }

    /** Somewhere on its walls. */
    private float[] side(float high) {
        double a = Math.random() * 6.28;
        float up = (float) Math.random(), r = (3 + 9 * (1 - up)) * doomed.scale;
        return new float[] {doomed.x + (float) Math.cos(a) * r, doomed.y + up * high, doomed.z + (float) Math.sin(a) * r};
    }

    // ---- finding things

    /** The nearest of a kind, alive and lying free: 4 grown people, 5 children, 6 animals, 13 trees, 16 heaps, 20 loose objects, 8 and 33 rocks. type 5000 = any. */
    Instance find(int kind, int type, float[] p, float within, boolean free) {
        Instance best = null;
        double near = within;
        for (Instance i : scene.instances) {
            if (i.hidden || i.held || i.health <= 0) continue;
            boolean fits;
            String c = i.placement.command;
            switch (kind) {
                case 4: fits = i.placement.kind == Kind.VILLAGER && i.placement.age >= ObjectInfo.GROWN && !i.placement.key.startsWith("SPECIAL"); break;
                case 5: fits = i.placement.kind == Kind.VILLAGER && i.placement.age < ObjectInfo.GROWN; break;
                case 6: fits = c.equals("CREATE_NEW_ANIMAL") && (type == 5000 || i.placement.type == type || type == 4 && i.placement.type == 5); break;
                case 2: fits = c.equals("CREATE_ABODE") && (type == 5000 || type == 119 && i.placement.key.endsWith("STORAGE_PIT")); break;
                case 13: fits = c.equals("CREATE_NEW_TREE") && Math.hypot(i.x - i.placement.x, i.z - i.placement.z) > 3; break; // one that has been brought
                case 16: { float a = scene.villages == null ? 0 : scene.villages.amount(i); fits = type == 9 ? a < 0 : a > 0; break; }
                case 20: fits = c.equals("CREATE_MOBILEOBJECT") && i.placement.type == type; break;
                case 8: case 33: fits = c.equals("CREATE_MOBILE_STATIC") && i.placement.type == type; break;
                default: return null;
            }
            if (!fits || free && i.scripted && kind != 16) continue;
            double d = Math.hypot(i.x - p[0], i.z - p[2]);
            if (d < near) { near = d; best = i; }
        }
        return best;
    }

    private Thing gate;                            // the vortex, as scripts know it
    void shut(Thing t) { if (t == gate && t != null) { gate = null; if (scene.vortex != null) scene.vortex.close(); } }

    /** What the player has in the hand, or null. */
    Instance inHand() {
        for (Instance i : scene.instances) if (i.held && !i.hidden && !scene.flights.has(i)) {
            boolean paw = false;
            for (Creature c : scene.creatures) paw |= c.deeds.holding() == i;
            if (!paw) return i;
        }
        return null;
    }

    private Creature mine(Thing t) { return t.creature != null && scene.creatures.contains(t.creature) ? t.creature : null; }

    // ---- the mushrooms

    private Instance cauldron, chosen;
    private final List<Instance> mushrooms = new ArrayList<>();
    private Thing brew;
    private int best;                              // which of them shakes the most

    private int puzzle(float x, float z) {
        cauldron = shape(CAULDRON, "CREATE_TOOL", x, z);
        if (cauldron == null) return stage.place(new float[] {x, 0, z});
        cauldron.fixed = true;
        if (scene.villages != null && scene.villages.influence != null) { // or it could not be played until the player's power reached this far
            org.openisle.world.Influence.Patch q = new org.openisle.world.Influence.Patch();
            q.r = 22; q.x = x; q.z = z;
            scene.villages.influence.patches.add(q);
        }
        int n = 7;
        best = (int) (Math.random() * n);
        for (int k = 0; k < n; k++) {
            double a = k * 6.283 / n + 0.4;
            float r = 8 + 5 * (float) Math.random();
            Instance m = shape(MUSHROOM, "CREATE_MOBILEOBJECT", x + (float) Math.cos(a) * r, z + (float) Math.sin(a) * r);
            m.placement.type = 18;
            mushrooms.add(m);
        }
        int id = stage.number(cauldron);
        brew = stage.things.get(id);
        return id;
    }

    /** Whether a mushroom has been dropped in; null for anything but the cauldron. */
    Boolean brewed(Thing t) { return t == brew && t != null ? chosen != null : null; }

    private void mushrooms() {
        if (cauldron == null || chosen != null) return;
        for (int k = 0; k < mushrooms.size(); k++) {
            Instance m = mushrooms.get(k);
            if (m.hidden || m.held) continue;
            if (Math.hypot(m.x - cauldron.x, m.z - cauldron.z) < cauldron.model.radius * cauldron.scale + 1.2f) {
                chosen = m;
                m.hidden = true;
                scene.ear.heard("land", cauldron, 5);
                for (int j = 0; j < 30; j++) scene.sparks.add(Sparks.Kind.SMOKE, cauldron.x, cauldron.y + 1.5f, cauldron.z, 0.6f, 1.6f, 0xA0E070, 0.6f).moving(Sparks.about(1.5f), 2 + Sparks.any() * 2, Sparks.about(1.5f));
                continue;
            }
            float f = ((k - best + mushrooms.size()) % mushrooms.size()) / (float) mushrooms.size(), much = f == 0 ? 0.3f : 0.17f * (1 - f); // the more they shake, the more powerful they are
            m.yaw = (float) Math.sin(stage.now() * 23 + k * 2) * much * 2;
            m.x += (float) Math.cos(stage.now() * 31 + k) * much * 0.03f;
            m.place();
        }
    }

    // ---- rewards

    private int reward(int type, float[] p, boolean sky) {
        Instance i = shape(CHEST, "CREATE_TOOL", p[0], p[2]);
        if (i == null) { open(type, p[0], p[2]); return stage.place(p); }
        i.fixed = true;
        i.yaw = 2.5f;
        i.place();
        chests.put(i, type);
        int n = stage.number(i);
        Thing t = stage.things.get(n);
        t.touch = 1e9;
        t.values[30] = type;
        if (sky) falling.put(t, new float[] {i.y, 0}); // comes down out of the sky
        if (sky) i.y += 60;
        i.place();
        return n;
    }

    /** The player has clicked on something of ours. True if that was all it was for. */
    boolean click(Thing t) {
        Integer type = t.body == null ? null : chests.remove(t.body);
        if (type == null) return false;
        falling.remove(t);
        t.body.hidden = true;
        for (int k = 0; k < 40; k++) scene.sparks.add(Sparks.Kind.STAR, t.body.x, t.body.y + 0.8f, t.body.z, 0.4f, 1.2f, 0xFFE9A0, 1).moving(Sparks.about(4), 2 + Sparks.any() * 5, Sparks.about(4)).bright();
        scene.ear.heard("spellpop", t.body, 1);
        open(type, t.body.x, t.body.z);
        return true;
    }

    private void open(int type, float x, float z) {
        Reward r = host.info() == null ? null : host.info().reward(type);
        if (r == null) return;
        float y = scene.terrain.heightAt(x, z) + 2;
        if (r.food > 0 && scene.villages != null) scene.villages.pour(true, x, y, z, r.food);
        if (r.wood > 0 && scene.villages != null) scene.villages.pour(false, x, y, z, r.wood);
        Spell s = r.spell == null || scene.miracles == null ? null : scene.miracles.book().get(r.spell);
        if (s != null) scene.miracles.plant(s, x, z);
        if (r.toy > 0) { Instance i = host.rock(r.toy, x, z, 0); if (i != null) i.scripted = false; }
    }

    // ---- the creatures

    Fight fight;
    private final Map<Creature, Thing> gazes = new HashMap<>();
    private Thing ready;                           // stands for the miracle in the hand
    private Creature thrower;
    private Thing thrown;
    private float[] target;
    private float swing = -1;
    private int meals = -1;

    private Creature guide;                        // others that aren't the player's may be about too
    private Creature guideBody() { return guide != null && scene.creatures.contains(guide) ? guide : null; }

    // Foul weather: where each storm is going, how often it throws down a bolt, and when the next is due.
    private final Map<Thing, float[]> winds = new HashMap<>();
    private static final float SPREAD = 70;

    /** Sends a storm somewhere. False if it isn't one. */
    boolean blow(Thing t, float[] to) { float[] w = winds.get(t); if (w == null) return false; w[0] = to[0]; w[1] = to[2]; return true; }
    void bolts(Thing t, float lo, float hi) { float[] w = winds.get(t); if (w == null) return; w[2] = lo; w[3] = hi; w[4] = Math.min(w[4], lo + (float) Math.random() * (hi - lo)); }

    private void weather(float dt) {
        for (Map.Entry<Thing, float[]> e : winds.entrySet()) {
            Thing t = e.getKey();
            if (t.gone || scene.miracles == null) continue;
            float[] w = e.getValue();
            float dx = w[0] - t.x, dz = w[1] - t.z, d = (float) Math.hypot(dx, dz), v = Math.max(2, t.values[12]) * dt;
            if (d <= v) { t.x = w[0]; t.z = w[1]; } else { t.x += dx / d * v; t.z += dz / d * v; }
            boolean bolt = (w[4] -= dt) < 0;
            if (bolt) w[4] = w[2] + (float) Math.random() * (w[3] - w[2]);
            scene.miracles.tempest(t.x, t.z, SPREAD, dt, bolt);
        }
        if (!winds.isEmpty() && stage.leading()) for (Creature c : scene.creatures) if (!c.guest) c.body.health = 1; // the scene means it no harm
    }

    private Thing jumper;                          // someone about to go through the vortex
    private float jump;
    private void leap(float dt) {
        if (jumper == null) return;
        Vortex v = scene.vortex;
        Instance b = jumper.body;
        jump += dt;
        if (v == null || b.hidden) { jumper = null; return; }
        if (jump < 0) { if (stage.saying(host.words(6129)[2])) jump = 0; return; } // when he is said to have gone
        float k = Math.min(1, jump / 1.6f), dx = v.x - b.x, dz = v.z - b.z;
        jumper.puppet.carried = true;
        b.x += dx * k * dt * 5; b.z += dz * k * dt * 5;
        b.y = scene.terrain.heightAt(b.x, b.z) + (float) Math.sin(k * 3.14f) * 5 + k * 4;
        if (jump > 1.6f) { b.hidden = true; scene.ear.heard("teleport", b, 1); jumper = null; }
    }


    /** Brings the guide to the land, if it isn't here. False if there can't be one. */
    boolean guide() {
        if (guideBody() != null) return true;
        Creature me = scene.creatures.get(0);
        int type = me.species == org.openisle.creature.Species.COW ? 11 : me.species == org.openisle.creature.Species.TIGER ? 5 : 9;
        Creature c = host.creature(org.openisle.creature.Species.numbered(type), 2401.23f, 2631.2f);
        if (c == null) return false;
        guide = c;
        c.scripted = c.guest = true;
        c.grow(2 * GROWN);
        stage.share("Guide", stage.number(c));
        return true;
    }

    /** Sees that what a lesson counts on from the ones before it is there. */
    void ready(String lesson, Machine m, java.util.Collection<String> done) {
        m.set("CreatureDevInterimReminderFlag", 0);
        m.set("TrainerDeleted", 0);
        if (lesson.equals("CreatureDevLeashAttachToHouse") && m.get("LeashTree") == 0) m.set("LeashTree", create(22, 8, new float[] {1962.06f, 28.412f, 2523.36f}, 1, 0));
        if (lesson.equals("MeetTheGuide")) m.set("MoveTheGuideState", 9);
        if (lesson.equals("GuideImpressTownLesson")) m.set("GuideNotImpressing", 0);
        if (lesson.equals("GuideImpressTownNextLesson")) { m.set("StopPopulating", 0); m.set("StopStayingTired", 0); for (String[] q : new String[][] {{"TheLostFlock", "LostFlock"}, {"TheMissionaries", "Missionaries"}, {"PiedPiper", "PiedPiper"}}) if (done.contains(q[0])) { m.set(q[1] + "Initiated", 1); m.set(q[1] + "CompletedNow", 1); } }
    }

    /** The village somebody means by a place, or null. */
    Village village(Thing t) {
        if (!t.village || scene.villages == null) return null;
        Village best = null;
        for (Village v : scene.villages.all) if (Math.hypot(v.x - t.x, v.z - t.z) < 120 && (best == null || Math.hypot(v.x - t.x, v.z - t.z) < Math.hypot(best.x - t.x, best.z - t.z))) best = v;
        return best;
    }

    float feeling(int p, Creature c) {
        switch (p) {
            case 4: return c.feels(org.openisle.creature.Desire.HUNGER) * 100;
            case 32: return 1 - c.feels(org.openisle.creature.Desire.HUNGER);
            case 35: return c.feels(org.openisle.creature.Desire.TIREDNESS);
            default: return c.vigour;
        }
    }

    void feeling(int p, Creature c, float v) {
        if (p == 32) c.feel(org.openisle.creature.Desire.HUNGER, 1 - v);
        if (p == 35 && !c.guest) c.feel(org.openisle.creature.Desire.TIREDNESS, v * 0.4f);
        if (p == 37) c.vigour = v;
        if (p == 8 && (c.guest || c.master != null || stage.onIsle())) c.grow(v * GROWN);
    }

    /** One of a creature's own actions, by the number the game's list of them gives it. False if it isn't one of these. */
    boolean act(Creature c, int what, Thing at, Thing with) {
        float[] p = stage.where(at);
        if (trials.act(c, what, p)) return true;
        org.openisle.render.Camera eye = host.camera();
        if (what != 21 && what != 81 && c.bout != null) return true; // it has other things to think about
        if (what != 82 || !c.guest) c.lookAt(p[0], p[2]);
        c.scripted = true;
        switch (what) {
            case 15:                               // Hurl
                if (with.body == null) return true;
                stage.actor(with);
                stage.hold(c);
                c.fetch(with.body);
                thrower = c; thrown = with; target = p; swing = 0;
                return true;
            case 17: c.doze(); return true;        // SleepAtHome
            case 20: c.perform("individual.confused", 1); return true; // ExamineByLooking
            case 21:                               // Fight
                if (at.creature == null || c.bout != null) return true;
                if (scene.leash != null) scene.leash.drop();
                at.creature.scripted = true;
                fight = new Fight(scene, c, at.creature);
                return true;
            case 60: c.perform("face.smile", 1); return true; // SmileAtFriend
            case 10:                               // ExamineByPickingUp
                if (at.body == null) return true;
                stage.actor(at);
                stage.hold(c);
                c.fetch(at.body);
                return true;
            case 90: c.rouse(); c.lookAt(eye.x, eye.z); c.perform("individual.friendly_wave", 1); return true; // WaveAtPlayer
            case 112:                              // CastMakeCreatureInvisible
                c.perform("static.start_cast", 1);
                c.then("static.cast", 1);
                trials.vanish(c);
                return true;
            case 64:                               // HoldObject
                if (at.creature == null) return false;
                c.lift(at.creature);
                return true;
            case 81:                               // SitDown
                if (c.bout != null) c.bout.end();
                c.sit();
                return true;
            case 82: case 161:                     // LookAtCamera, BeIdle
                c.rouse();
                c.lower();
                if (what == 82) c.lookAt(eye.x, eye.z);
                return true;
            case 91: case 260: c.perform("individual.friendly_wave", 1); return true; // WaveAtObject, WaveAtFriend
            case 102:                              // CastHealSpellPU1
                c.perform("static.start_cast", 1);
                c.then("static.cast", 1);
                if (at.body != null) { at.body.health = 1; for (int i = 0; i < 30; i++) scene.sparks.add(Sparks.Kind.STAR, at.body.x + Sparks.about(2), at.body.y + Sparks.any() * 4, at.body.z + Sparks.about(2), 0.4f, 1.6f, 0xB0FFC0, 1).moving(0, 1.5f, 0).bright(); }
                if (at.creature != null) at.creature.vigour = 1;
                return true;
            case 66:                               // EatFromContainer
                c.perform("pickup.front_right", 1);
                c.then("object_remove.eat", 1);
                return true;
            case 72: c.perform("concurrent.shiver", 1); return true; // Shiver
            case 78: c.doze(); return true;        // SleepByObject
            case 158:                              // EatFromFoodPile
                c.perform("pickup.front_right", 1);
                c.then("object_remove.eat", 2);
                return true;
            case 261: c.lower(); c.fall(); return true; // DeadForever
            case 163: c.perform("point.hi_right", 1); return true; // PointAtObject
            case 168: c.rouse(); c.lookAt(eye.x, eye.z); return true; // PointAtCamera: awake again
            case 174: c.perform("individual.frightened", 1); return true; // BeFrightenedOnTheSpot
            case 188: case 189: return true;       // LookButDontApproach, LookForever
            default: return false;
        }
    }

    /** Winds up, and lets fly. */
    private void hurl(float dt) {
        if (swing < 0) return;
        if (swing == 0) {
            if (thrown.body.hidden || thrown.gone) { swing = -1; return; }
            if (thrower.deeds.holding() == thrown.body && thrower.ready()) { thrower.perform("throw.hurl_high", 1); thrower.lookAt(target[0], target[2]); swing = 0.001f; }
            return;
        }
        if ((swing += dt) < 0.8f) return;
        swing = -1;
        Instance i = thrown.body;
        thrower.putDown();                         // out of its hand, and away
        float dx = target[0] - i.x, dz = target[2] - i.z, time = Math.max(0.9f, (float) Math.hypot(dx, dz) / 14);
        scene.flights.launch(i, dx / time, 5 * time, dz / time);
        hurt = thrown;
    }
    private Thing hurt;                            // someone who comes to no harm by it

    private void creatures(float dt) {
        for (Map.Entry<Creature, Thing> e : gazes.entrySet()) { float[] p = stage.where(e.getValue()); e.getKey().lookAt(p[0], p[2]); }
        hurl(dt);
        weather(dt);
        leap(dt);
        if (hurt != null) { if (hurt.body.health > 0) hurt.body.health = 1; if (!scene.flights.has(hurt.body)) hurt = null; }
        if (fight != null) { if (fight.over) fight = null; else fight.step(dt); }
    }

    /** What a store has in it: food or wood; or null if this is no store. */
    private Village store(Thing t) {
        if (scene.villages == null || t.body == null) return null;
        for (Village v : scene.villages.all) if (v.store == t.body || v.store != null && Math.hypot(v.store.x - t.body.x, v.store.z - t.body.z) < 4) return v;
        return null;
    }

    // ---- every frame

    void step(float dt) {
        mushrooms();
        trials.step(dt);
        if (scene.miracles != null && scene.miracles.held() != null) magical = stage.now(); // and until what it does has come down
        creatures(dt);
        for (Map.Entry<Thing, float[]> e : new ArrayList<>(falling.entrySet())) {
            Instance i = e.getKey().body;
            float[] v = e.getValue();
            v[1] = Math.min(26, v[1] + 14 * dt);
            i.y = Math.max(v[0], i.y - v[1] * dt);
            i.place();
            if (i.y <= v[0]) { falling.remove(e.getKey()); scene.ear.heard("land", i, 9); }
        }
        if (cave != null && scene.life != null) {
            Clip c = scene.life.clip(cave, ajar ? OPENING : CLOSING);
            door += dt;
            if (c != null) cave.pose.hold(c, Math.min(c.seconds * 0.99f, door));
        }
        if (sailed >= 0) sail(dt);
        for (Thing t : new ArrayList<>(stage.things.values())) {
            if (t.gone || !t.brittle || t.body == null || t.body.held) continue;
            for (Instance i : scene.instances) {   // a stone thrown at it knocks it off
                if (i == t.body || !i.held || !scene.flights.has(i)) continue;
                float dx = t.body.x - i.x, dy = t.body.y + t.body.model.height * t.body.scale * 0.5f - i.y, dz = t.body.z - i.z, r = i.model.radius * i.scale * 0.7f + t.body.model.radius * t.body.scale * 0.7f + 0.3f;
                if (dx * dx + dy * dy + dz * dz > r * r) continue;
                float[] v = scene.flights.speed(i);
                scene.flights.launch(t.body, v[0] * 0.6f, Math.max(2, v[1] * 0.4f + 2), v[2] * 0.6f);
                scene.ear.heard("crash", t.body, 12);
                break;
            }
        }
    }

    /** Whether something flying is up against it now. */
    boolean struck(Thing t) {
        if (t.body == null) return false;
        for (Instance i : scene.instances) if (i.held && i != t.body && scene.flights.has(i) && Math.hypot(i.x - t.body.x, i.z - t.body.z) < t.body.model.radius * t.body.scale * 0.5f + 1.5f && i.y < t.body.y + t.body.model.height * t.body.scale) return true;
        return false;
    }

    private static final float DOCK_X = 1881, DOCK_Z = 3154, OUT_X = 1330, OUT_Z = 3168, DRAUGHT = 3.2f; // where the scene has it

    /** Down the slip and out to sea, past each place the scene looks from. */
    private void sail(float dt) {
        if (ark == null) return;
        sailed += dt;
        float k = sailed < 5 ? 0 : sailed < 19 ? (sailed - 5) * (sailed - 5) * 0.55f : 1e9f, x, z;
        if (k < 1e8f) { x = DOCK_X - k; z = DOCK_Z + k * 0.02f; }
        else { x = 1405 - (sailed - 19) * 3.9f; z = OUT_Z; }
        if (x < OUT_X - 200) { scene.instances.remove(ark); ark.hidden = true; ark = null; sailed = -1; return; }
        ark.x = x;
        ark.z = z;
        float slip = Math.max(0, Math.min(1, (x - 1840) / 40));
        ark.y = sailed < 19 ? 8.1f * slip - DRAUGHT * (1 - slip) : Terrain.SEA - DRAUGHT;
        ark.yaw = (float) (Math.PI * 1.5);
        ark.y += (float) Math.sin(sailed * 0.8) * 0.12f;
        ark.place();
    }

    void cast_off() {
        Model m = host.model(ARK);
        if (m == null) return;
        ark = new Instance(m, new Placement(Kind.OBJECT, "CREATE_TOOL", "", DOCK_X, DOCK_Z), 8, 1);
        ark.scripted = ark.fixed = true;
        scene.instances.add(ark);
        sailed = 0;
    }

    boolean door(Thing t, boolean open) {
        if (t.body == null || !t.body.placement.key.startsWith("Piper Cave")) return false;
        cave = t.body;
        ajar = open;
        door = 0;
        return true;
    }

    // ---- what the scripts ask

    boolean call(int function, Task t) {
        switch (function) {
            case 148: stage.halt(t.whole()); return true; // puts away every one of a script's that is running
            case 272: case 407: t.pop(); return true;
            case 345: case 418: t.pop(); t.pop(); return true;
            case 416: t.pop(); t.pop(); t.pop(); return true; // stops a sound: ours stop by themselves
            case 64: {                             // the nearest of a kind that belongs to something
                boolean free = t.yes();
                float r = t.pop();
                float[] p = t.place();
                t.pop();
                int type = t.whole(), kind = t.whole();
                Instance i = find(kind, type, p, r, free);
                t.push(i == null ? 0 : stage.number(i));
                return true;
            }
            case 73: { Creature c = mine(stage.thing(t)); Thing o = stage.thing(t); t.push(c != null && o.body != null && c.deeds.holding() == o.body); return true; }
            case 266: { Creature c = mine(stage.thing(t)); Instance i = c == null ? null : c.deeds.holding(); t.push(i == null ? 0 : stage.number(i)); return true; }
            case 95: { Thing o = stage.thing(t); stage.point(t.whole(), stage.where(o)); return true; }
            case 101: {                            // to face somebody, from so far off
                float s = t.pop(), far = t.pop();
                Thing o = stage.thing(t);
                if (o.body == null) return true;
                float tall = o.creature != null ? o.creature.height() : 1.6f;
                stage.camera(0, new float[] {o.body.x + (float) Math.sin(o.body.yaw) * far, o.body.y + tall, o.body.z - (float) Math.cos(o.body.yaw) * far}, s);
                stage.camera(1, new float[] {o.body.x, o.body.y + tall * 0.7f, o.body.z}, s);
                return true;
            }
            case 336: { String n = host.words(t.whole())[1]; Creature c = mine(stage.thing(t)); if (c != null && !n.isEmpty()) c.name = n; return true; }
            case 469: { float[] p = t.place(); t.pop(); Instance i = host.temple(p[0], p[2]); t.push(i == null ? stage.place(p) : stage.number(i)); return true; } // another god's
            case 496: { int what = t.whole(); Creature c = mine(stage.thing(t)); boolean on = t.yes(); if (c != null && what < 3) c.band(on ? host.band() : null); return true; } // the Brotherhood's band; there is a fighter's mark too
            case 498: case 519: { if (function == 498) t.pop(); t.pop(); return true; } // whether it can be leashed; the score boards
            case 350: host.world(t.yes()); return true;
            case 85: case 251: case 275: t.pop(); t.pop(); return true; // finer points of a creature's looks and name, and whether it is in lessons
            case 201: t.pop(); t.pop(); meals = -1; return true; // how far on it is
            case 298: case 310: t.pop(); return true; // whether the leash and its thoughts may be seen
            case 69: case 76: t.pop(); t.pop(); return true; // the makings of a creature that belongs to nobody: ours has one nature
            case 74: case 75: case 77: t.pop(); t.pop(); t.pop(); return true;
            case 121: {                            // sent somewhere at a speed; people are thrown out of the vortex, or into it
                for (int k = 0; k < 3; k++) t.pop();
                float speed = t.pop();
                float[] to = t.place();
                Thing o = stage.thing(t);
                if (o.body != null && scene.solids.takes(o.body)) {
                    float dx = to[0] - o.body.x, dy = to[1] - o.body.y, dz = to[2] - o.body.z, l = Math.max(0.01f, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
                    scene.solids.launch(o.body, dx / l * speed, dy / l * speed, dz / l * speed);
                    return true;
                }
                if (o.body != null && scene.vortex == null && (o.body.placement.kind == Kind.VILLAGER || o.body.placement.command.equals("CREATE_MOBILE_STATIC"))) {
                    float dx = to[0] - o.body.x, dy = to[1] - o.body.y, dz = to[2] - o.body.z, l = Math.max(0.01f, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
                    scene.flights.shoot(o.body, dx / l * speed, dy / l * speed, dz / l * speed);
                    return true;
                }
                if (o.body == null || scene.vortex == null) return true;
                stage.actor(o);
                o.puppet.act(scene.life.clip(o.body, "P_THROWN_VORTEX"), 1);
                for (int k = 0; k < 30; k++) scene.sparks.add(Sparks.Kind.STAR, o.body.x, o.body.y + 1, o.body.z, 0.5f, 1, 0xFFF0B0, 1).moving(Sparks.about(4), Sparks.any() * 6, Sparks.about(4)).bright();
                jumper = o;
                jump = -1e9f;
                return true;
            }
            case 165: t.pop(); return true;
            case 203: { Creature other = mine(stage.thing(t)), me = mine(stage.thing(t)); if (other != null && me != null) { stage.hold(me); host.exchange(me, other); } return true; } // two creatures change bodies
            case 290: { Thing at = stage.thing(t), beam = stage.thing(t); beam.beam = at; return true; }
            case 214: { Creature c = mine(stage.thing(t)); t.push(c == null ? 0 : c.species.number()); return true; }
            case 354: { Thing o = stage.thing(t); t.push(o.body == null || !chests.containsKey(o.body)); return true; } // whether a reward has been taken
            case 444: { float much = t.pop(); Creature c = mine(stage.thing(t)); t.pop(); if (c != null && c.guest) c.grow(much * GROWN); return true; }
            case 88: case 295: { Thing at = stage.thing(t); Creature c = mine(stage.thing(t)); if (c != null) gazes.put(c, at); return true; }
            case 90: gazes.clear(); return true;
            case 296: { Creature c = mine(stage.thing(t)); if (c != null) gazes.remove(c); return true; }
            case 129: {                            // takes food (0) or wood out of a store
                Village v = store(stage.thing(t));
                float much = t.pop();
                boolean food = t.whole() == 0;
                if (v == null || much <= 0) { t.push(0); return true; }
                much = Math.min(much, food ? v.food : v.wood);
                if (food) v.food -= much; else v.wood -= much;
                t.push(much);
                return true;
            }
            case 181: { float s = t.pop(); int d = t.whole(); Creature c = mine(stage.thing(t)); if (c != null && !c.guest) c.want(d, s); return true; }
            case 182: { Creature c = mine(stage.thing(t)); if (c != null) c.please(); return true; }
            case 215: { Creature c = mine(stage.thing(t)); t.push(c != null && c.deeds.leash != null); return true; }
            case 222: { Creature c = mine(stage.thing(t)); t.push(c != null && c.bout != null); return true; }
            case 240: { t.pop(); Village v = village(stage.thing(t)); t.push(v == null ? 0 : v.belief.getOrDefault("PLAYER_ONE", 0f)); return true; }
            case 242: t.pop(); t.pop(); return true;
            case 263: { Creature c = mine(stage.thing(t)); t.push(c == null ? 0 : c.verdict()); return true; }
            case 267: {                            // how often it has done something: only eating is counted, from when this is first asked
                Creature c = mine(stage.thing(t));
                int what = t.whole();
                if (c != null && meals < 0) meals = c.meals;
                t.push(c != null && what == 11 ? c.meals - meals : 0);
                return true;
            }
            case 268: {                            // which leash the player has: 1 of aggression, 2 of learning, 3 of compassion
                t.pop();
                org.openisle.world.Leash l = scene.leash;
                t.push(l == null || !l.taken() ? 0 : l.kind == org.openisle.world.Leash.Kind.LEARNING ? 2 : l.kind == org.openisle.world.Leash.Kind.AGGRESSION ? 1 : 3);
                return true;
            }
            case 335: { Creature c = mine(stage.thing(t)); t.push(c != null && c.handled()); return true; }
            case 383: { Creature c = mine(stage.thing(t)); boolean on = t.yes(); if (c != null && c.bout != null) c.bout.free(c, on); return true; }
            case 385: {                            // on the isle a move takes the place of those that waited, and is told how hard
                float share = stage.onIsle() ? t.pop() : 0;
                if (!stage.onIsle()) t.pop();
                int move = t.whole();
                Creature c = mine(stage.thing(t));
                if (c == null || c.bout == null) return true;
                if (stage.onIsle()) c.bout.order(c, move, share);
                else if (move > 2) { c.bout.strike(c, 0.75f, 1); c.bout.strike(c, 0.5f, 1); } else c.bout.strike(c, 0.5f, 1);
                return true;
            }
            case 386: { int spell = t.whole(); Creature c = mine(stage.thing(t)); if (c != null && c.bout != null) c.bout.cast(c, spell); return true; }
            case 387: { int clip = t.whole(); Creature c = mine(stage.thing(t)); if (c != null && c.bout != null) c.bout.show(c, clip); return true; }
            case 412: t.pop(); return true;        // whether the player may turn away from the ring: they always may
            case 497: { Creature c = mine(stage.thing(t)); if (c != null && c.bout != null) c.bout.clear(c); return true; }
            case 521: { boolean on = t.yes(); if (fight != null) fight.locked = on; return true; }
            case 527: { boolean on = t.yes(); if (fight != null) fight.told = on; return true; }
            case 213: { Instance i = stage.thing(t).body; Placement p = i == null ? null : i.placement; t.push(p == null ? 0 : p.command.startsWith("CREATE_SPELL") ? 30 : 0); return true; } // what sort of thing it is, by the scripts' own numbers
            case 167: t.pop(); stage.thing(t); return true; // how hot it is: being on fire says enough
            case 388: { Creature c = mine(stage.thing(t)); t.push(c == null || c.bout == null ? 0 : c.bout.doing(c)); return true; }
            case 389: { Creature c = mine(stage.thing(t)); t.push(c == null || c.bout == null ? 0 : c.bout.waiting(c)); return true; }
            case 127: { Thing o = stage.thing(t); Village store = store(o); if (store != null) { boolean food = t.whole() == 0; t.push(food ? store.food : store.wood); return true; } t.pop(); t.push(o.body == null || scene.villages == null ? 0 : Math.abs(scene.villages.amount(o.body))); return true; }
            case 137: t.pop(); t.push(chosen != null && mushrooms.indexOf(chosen) == best ? 0 : 1); return true;
            case 141: { Thing o = stage.thing(t); t.push((float) (stage.now() - o.began)); return true; }
            case 168: {
                float much = t.pop();
                Thing o = stage.thing(t);
                boolean on = t.yes();
                if (on && o.body != null && scene.miracles != null && o.body.placement.type != 8) scene.miracles.fires.catches(o.body, 4 + 12 * much);
                return true;
            }
            case 169: {                            // flung at a place
                float s = t.pop();
                float[] p = t.place();
                Thing o = stage.thing(t);
                if (o.body == null) return true;
                float dx = p[0] - o.body.x, dz = p[2] - o.body.z, d = Math.max(1, (float) Math.hypot(dx, dz)), time = Math.max(0.6f, d / 22);
                scene.flights.launch(o.body, dx / time, (p[1] - o.body.y) / time + 7 * time, dz / time);
                return true;
            }
            case 180: { Creature c = mine(stage.thing(t)); if (c != null) stage.hold(c); return true; }
            case 189: {
                for (int i = 0; i < 4; i++) t.pop();
                float[] from = t.place(), p = t.place();
                Spell s = scene.miracles == null || host.info() == null ? null : scene.miracles.book().get(host.info().miracle(t.whole()));
                if (s != null) { boolean far = Math.hypot(from[0] - p[0], from[2] - p[2]) > 1 && from[0] != 0; scene.miracles.send(s, far ? from[0] : p[0], far ? from[1] : p[1] + 30, far ? from[2] : p[2], p[0], p[2], null); }
                t.push(0);
                return true;
            }
            case 192: { Instance i = inHand(); if (i == null && stage.now() - magical < 4) { if (ready == null) { int n = stage.place(new float[3]); ready = stage.things.get(n); ready.spell = true; readyNumber = n; } t.push(readyNumber); return true; } t.push(i == null ? 0 : stage.number(i)); return true; }
            case 232: { boolean sky = t.yes(); float[] p = t.place(); t.push(reward(t.whole(), p, sky)); return true; }
            case 233: { boolean sky = t.yes(); float[] p = t.place(); t.pop(); t.push(reward(t.whole(), p, sky)); return true; }
            case 239: { String[] s = host.words(t.whole()); int who = t.whole(); t.push(s[0].startsWith(who == 1 ? "Good" : "Evil")); return true; }
            case 241: { Reward r = host.info() == null ? null : host.info().reward((int) stage.thing(t).values[30]); t.push(r == null ? 0 : r.words); return true; }
            case 262: { Thing o = stage.thing(t); Creature c = mine(stage.thing(t)); t.push(c != null && c.deeds.leash != null && o.body != null && c.deeds.leash.tied == o.body); return true; }
            case 309: {                            // the nearest dead one of a kind
                t.pop();
                float r = t.pop();
                float[] p = t.place();
                t.pop();
                int type = t.whole();
                t.pop();
                Instance best = null;
                for (Instance i : scene.instances) if (!i.hidden && i.health <= 0 && i.placement.command.equals("CREATE_NEW_ANIMAL") && i.placement.type == type && Math.hypot(i.x - p[0], i.z - p[2]) < r) best = i;
                t.push(best == null ? 0 : stage.number(best));
                return true;
            }
            case 328: { int line = t.whole(); t.push(stage.now() - sung > 2.5 + (line - 1) * 4.2); return true; }
            case 346: {
                float[] p = t.place();
                int tribe = t.whole();
                Instance i = host.person(ObjectInfo.person(tribe * 7 + (Math.random() < 0.5 ? 0 : 1)), p[0], p[2]);
                if (i == null) { t.push(0); return true; }
                age(i, 6);
                int n = stage.number(i);
                stage.actor(stage.things.get(n));
                t.push(n);
                return true;
            }
            case 347: t.pop(); if (scene.leash != null) scene.leash.drop(); return true;
            case 349: {                            // which miracle a dispenser gives
                t.pop();
                int n = t.whole();
                Thing o = stage.thing(t);
                magic.put(o, n);
                Spell s = scene.miracles == null || host.info() == null ? null : scene.miracles.book().get(host.info().miracle(n));
                if (s != null && o.body != null) scene.miracles.dispenser(o.body, s, 600);
                return true;
            }
            case 351: { Thing o = stage.thing(t); t.push(o.body != null && !o.body.placement.key.endsWith("HOUSEWIFE")); return true; }
            case 352: t.pop(); t.push(host.number("SPELL_DISPENSER_04")); return true;
            case 353: t.pop(); t.push(host.number("SPELL_DISPENSER_06")); return true;
            case 361: {
                int id = t.whole();
                if (scene.villages != null) for (Village v : scene.villages.all) if (v.id == id) { t.push(stage.town(v.x, v.z)); return true; }
                t.push(0);
                return true;
            }
            default: return trials.call(function, t);
        }
    }

    float tall(Thing t) { return t.creature.height() / GROWN; }
    void grow(Thing t, float years) { if (t.body != null && t.body.placement.kind == Kind.VILLAGER) age(t.body, years); }
}
