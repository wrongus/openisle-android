package org.openisle.audio;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.openisle.audio.SoundBank.Sample;
import org.openisle.audio.Sounds.Playing;
import org.openisle.creature.Creature;
import org.openisle.format.MapScript.Kind;
import org.openisle.render.Camera;
import org.openisle.world.Scene;
import org.openisle.world.Scene.Instance;
import org.openisle.world.Terrain;

/** What the world sounds like from where the player is: weather and water, feet and voices, knocks and crashes, music. */
public final class Soundscape implements Scene.Ear {
    // Numbers from the game's SoundAction.h, SoundObject.h and the banks' own lists.
    private static final int STEP = 4, SCREAM = 6, ROAR = 7, SNORE = 8, SNEEZE = 11, SCRATCH = 13, SICK = 14, POO = 15, SNIFF = 16, BITE = 17, CHEW = 18,
            YAWN = 19, GRUNT = 20, SLAP_FACE = 23, SLAP_SIDE = 24, HURT = 25, LAND = 26, REWARD = 27, COLLIDE = 75, TAUNT = 79, HAPPY = 80, SCARED = 81, PLAYFUL = 82,
            PICK_ME = 83, ANGRY = 84, REWARD_MEDIUM = 88, REWARD_LONG = 89, ROAR_LONG = 93, DROWN = 134, NOISE = 149, KICKED = 150;
    private static final int HUMAN = 1, TREE = 20, ROCK = 22, POT = 23, ANIMAL = 24;
    private static final int GRASS = 1, WATER = 6, HOUSE = 9, GROUND = 16, SEA = 17;
    private static final String GAME = "SFX/Game/InGame", PLACES = "SFX/Game/editor";

    /** Moments in people's and animals' movements that make a sound, from the game's SmallSounds.sas. */
    private static final class Moment { float at; int object, action; }

    private final Sounds sounds;
    private final Map<String, List<Moment>> moments = new HashMap<>();
    private Scene scene;
    private final IdentityHashMap<Instance, float[]> times = new IdentityHashMap<>();
    private final IdentityHashMap<Creature, Object[]> clips = new IdentityHashMap<>();
    private final Map<String, Playing> hums = new HashMap<>();
    private final Map<String, Float> levels = new HashMap<>();
    private float next = 3, praise;
    private String script = "";                    // music a quest has asked for
    private boolean once;

    public Soundscape(Sounds sounds, Sounds.Finder finder) {
        this.sounds = sounds;
        try {
            Path p = finder.find("Data/SmallSounds.SAS");
            if (p != null) read(new String(Files.readAllBytes(p), StandardCharsets.ISO_8859_1));
        } catch (IOException | RuntimeException e) { moments.clear(); }
    }

    /** A name and what kind of thing it is, then lines of milliseconds, action, a number, and 1 if more follow. */
    private void read(String text) {
        List<Moment> l = null;
        int object = 0;
        for (String line : text.split("\\r?\\n")) {
            String[] f = line.trim().split("\\s+");
            if (f.length == 2) {
                l = new ArrayList<>();
                object = Integer.parseInt(f[1]);
                moments.put(f[0].toUpperCase(Locale.ROOT).replaceFirst("^M_", ""), l);
            } else if (f.length == 4 && l != null) {
                Moment m = new Moment();
                m.at = Integer.parseInt(f[0]) / 1000f;
                m.object = object;
                m.action = Integer.parseInt(f[1]);
                l.add(m);
            }
        }
    }

    public void enter(Scene s) {
        scene = s;
        s.ear = this;
        times.clear();
        clips.clear();
        script = "";
    }

    private Sample act(int size, int object, int surface, int action) {
        for (String b : new String[] {PLACES, GAME}) {
            SoundBank k = sounds.bank(b);
            Sample s = k == null ? null : k.act(size, object, surface, action);
            if (s != null) return s;
        }
        return null;
    }

    private Sample named(String bank, String stem) { SoundBank k = sounds.bank(bank); return k == null ? null : k.any(stem); }

    // ---- things that happen

    private static boolean child(Instance i) { return i.placement.key.contains("CHILD"); }
    private static int sex(Instance i) { return child(i) ? 3 : i.placement.key.contains("HOUSEWIFE") ? 2 : 1; }

    private static int beast(Instance i) {
        String k = i.placement.label().toUpperCase(Locale.ROOT);
        return k.contains("COW") ? 18 : k.contains("PIG") ? 36 : k.contains("SHEEP") ? 39 : k.contains("HORSE") || k.contains("ZEBRA") ? 40 : k.contains("WOLF") ? 41 : ANIMAL;
    }

    @Override public void heard(String what, Instance i, float force) {
        float x = i.x, y = i.y, z = i.z, wide = i.model.radius * i.scale;
        Kind kind = i.placement.kind;
        switch (what) {
            case "pickup":
                if (kind == Kind.VILLAGER) near(named(GAME, child(i) ? "g_pickupchild" : sex(i) == 2 ? "g_pickupwoman" : "g_pickupman"), i, 1);
                else if (kind == Kind.ANIMAL) near(act(-1, beast(i), -1, ROAR), i, 1);
                else if (kind == Kind.TREE) near(named(GAME, "g_treebreak"), i, 1);
                else near(named(GAME, "g_pickupobject"), i, 1);
                break;
            case "sacrifice": near(named(GAME, "g_sacrifice"), i, 1); break;
            case "leash": near(named(GAME, "g_leashattach"), i, 1); break;
            case "totem": near(named(GAME, "g_totummove"), i, 0.7f); break;
            case "food": near(named(GAME, force > 400 ? "g_pilefood" : "g_pilefoodsmall"), i, 0.8f); break;
            case "wood": near(named(GAME, force > 400 ? "g_pilewood" : "g_pilewoodsmall"), i, 0.8f); break;
            case "spellclick": near(named(GAME, "g_clickonspell"), i, 1); break;
            case "spellpop": near(named(GAME, "g_spellbubblepop"), i, 1); break;
            case "spellfail": near(named(GAME, "g_spellcastfailure"), i, 1); break;
            case "spellready": near(named(GAME, "g_spellpowerupband"), i, 1); break;
            case "gesture": near(named(GAME, "g_spellgesturerecognise"), i, 1); break;
            case "teleport": near(named(GAME, Math.random() < 0.5 ? "g_spellteleportenergisearrive" : "g_spellteleportenergisego"), i, force); break;
            case "fireball": near(named(GAME, "g_fireballpast"), i, 1); break;
            case "burst": near(named(GAME, "g_volcano"), i, 0.8f); near(named(GAME, "g_fire"), i, 0.8f); break;
            case "bolt": near(named(GAME, "g_citadelspark"), i, 1); if (force >= 1 && Math.random() < 0.3) near(named(GAME, "g_citadelexplodelow"), i, 0.6f); break;
            case "heal": near(named(GAME, "g_rewardsting"), i, 0.9f); break;
            case "influence": near(named(GAME, "g_handthroughinfluence"), i, 1); break;
            case "outofbounds": near(named(GAME, "g_outofbounds"), i, 1); break;
            case "takeover": near(named(GAME, "g_takeovertown"), i, 1); break;
            case "shield": near(named(GAME, "g_virtualinfluence"), i, 1); break;
            case "plasma": near(named(GAME, "g_citadelplasma"), i, 1); break;
            case "blast": near(named(GAME, "g_citadelexplode"), i, 1); break;
            case "grow": near(named(GAME, "g_treegrow"), i, 1); break;
            case "water": near(named(GAME, "g_waterflow"), i, 0.6f); break;
            case "steam": near(named(GAME, "splashsizzle"), i, 1); break;
            case "throw": near(named(GAME, "g_woosh"), i, Math.min(1, force / 30)); break;
            case "land": {
                boolean sea = y <= Terrain.SEA + 0.1f;
                int size = wide > 3 ? 1 : wide > 1.2f ? 2 : 3;
                if (sea) near(act(-1, -1, SEA, COLLIDE), i, 1);
                else if (kind == Kind.VILLAGER) near(act(sex(i), HUMAN, GRASS, LAND), i, Math.min(1, force / 12));
                else if (kind == Kind.ANIMAL) near(act(2, ANIMAL, GROUND, COLLIDE), i, Math.min(1, force / 12));
                else if (kind == Kind.TREE) near(act(size, TREE, -1, COLLIDE), i, 1);
                else near(act(size, ROCK, GROUND, COLLIDE), i, Math.min(1, force / 14));
                break;
            }
            case "crash": near(act(1, ROCK, HOUSE, COLLIDE), i, Math.min(1, force / 15)); break;
            case "drown": near(act(sex(i), kind == Kind.VILLAGER ? HUMAN : ANIMAL, -1, DROWN), i, 1); break;
            case "slap": case "stroke": {
                Creature c = owner(i);
                if (c == null) break;
                if (what.equals("slap")) {
                    body(c, force > 1 ? SLAP_FACE : SLAP_SIDE);
                    voice(c, HURT);
                } else if (praise <= 0) {
                    voice(c, REWARD, REWARD_MEDIUM, HAPPY, REWARD_LONG);
                    praise = 4;
                }
                break;
            }
            default: break;
        }
    }

    private Creature owner(Instance i) {
        for (Creature c : scene.creatures) if (c.body == i) return c;
        return null;
    }

    private void near(Sample s, Instance i, float loud) { sounds.at(s, i.x, i.y, i.z, loud); }

    private static int size(Creature c) { return c.height() > 12 ? 1 : c.height() > 6 ? 2 : 3; }

    /** The first of these the creature has a voice for; failing that, a grunt or a roar. */
    private void voice(Creature c, int... actions) {
        SoundBank b = sounds.bank("SFX/Creature/" + c.species.voice);
        if (b == null) return;
        int who = c.species.speaker;
        Sample s = null;
        for (int a : actions) if (s == null) s = b.act(size(c), who, -1, a);
        for (int a : new int[] {GRUNT, ROAR}) if (s == null) s = b.act(size(c), who, -1, a);
        near(s, c.body, 1);
    }

    private void body(Creature c, int action) {
        SoundBank b = sounds.bank("SFX/Creature/creature");
        boolean wet = c.body.y < Terrain.SEA + 0.4f;
        if (b != null) near(b.act(size(c), -1, wet ? WATER : GRASS, action), c.body, 1);
    }

    /** The hand taking hold of the land. */
    public void grab() { sounds.here(named(GAME, "g_handgrabland"), 0.6f); }
    public void click(boolean down) { sounds.here(named(GAME, down ? "g_citadelbuttondown" : "g_citadelbuttonup"), 0.8f); }
    public void door(boolean open) { sounds.here(named(GAME, open ? "g_citadeldooropen" : "g_citadeldoorclose"), 0.9f); }
    public void scroll() { sounds.here(named(GAME, "g_scrollsqueak"), 0.5f); }
    /** A shape drawn with the hand has been understood. */
    public void recognised() { sounds.here(named(GAME, "g_spellgesturerecognise"), 0.9f); }
    public void challenge() { sounds.here(named(GAME, "g_clickonscroll"), 1); }

    // ---- what quests ask for

    /** Music by the number scripts use, in the order of the game's own list. Numbers whose music isn't known play nothing. */
    private static final String[] PEOPLES = {"Celt_", "Aztc_", "Japn_", "Indn_", "Egpt_", "Grek_", "", "Tbtn_"};
    private static final String[] MOODS = {"Evil", "Neutral", "Good"};
    private static final String[] TUNES = {
        "Script/PiperTune_M", "Script/Pipercave_M", "Script/Hermit", "Script/MissionariesBackground", "Dialogue/MissionariesVerse1", "Dialogue/MissionariesVerse2", "Dialogue/MissionariesVerse3", "INTRO/intro",
        "Script/SingingStonesA", "Script/FollowUsWelcome", "Script/Script01", "Script/Script02", "Script/Script03", "Script/Script04",
        "Script/Epic01", "Script/Epic02", "Script/Epic03", "Script/Epic04", "Script/CreatureChosen", "Script/Funeral", "Script/CreatureGuide",
        "Script/khazar", "Script/Nemesis", "Script/Twinkle", "Script/WhistleFuneral", "Script/WhistleTwinkle", "Script/Sleg",
        "Script/CreatureFight", "Script/CreatureBigFight", "Script/GuardianStone", "OUTRO/Outro", "Script/Failure", "Script/Gregorian",
        "Script/Christmas", "Script/Gregorian3D", "Script/Circus", "Script/Circus3D", "Script/CreatureEndSequence", "Script/MissionariesAreBack",
        "Script/CampFire", "Script/CreatureGuide", "Script/Chase", "Script/skeleton", "", "Script/MissionariesBackgroundBlowScript"}; // from 47

    static String tune(int number) {
        if (number >= 1 && number <= 3) return "ALIGN/" + MOODS[number - 1];
        if (number >= 4 && number <= 27) return "ALIGN/" + PEOPLES[(number - 4) / 3] + MOODS[(number - 4) % 3];
        if (number >= 28 && number <= 43) return "CHANT/" + (number / 2 == 20 ? "nrse_" : PEOPLES[(number - 28) / 2].toLowerCase(Locale.ROOT)) + "chant" + (number % 2 == 1 ? "_vox" : "");
        if (number == 90) return "CHANT/marauder_chant";
        if (number >= 44 && number <= 46) return "CITADEL/citadel";
        return number >= 47 && number - 47 < TUNES.length ? TUNES[number - 47] : "";
    }

    public void music(int number) { script = tune(number); SoundBank.Sample s = head(script); once = s != null && !s.loops; if (s == null) script = ""; }
    public void quiet() { script = ""; }

    // Which music is heard, and how far each kind carries, is after openblack (Sound/GameMusic, GPL-3.0): a script's own comes
    // first, then whatever somebody near carries with them, and the land's only when no scene is being played.

    /** The first piece of a tune, which speaks for all of it: how loud, whether it goes round, and how far it carries. */
    private SoundBank.Sample head(String name) {
        SoundBank b = name.isEmpty() ? null : sounds.tunes(name);
        return b == null || b.samples.isEmpty() ? null : b.samples.get(0);
    }

    private String carried = "";
    private float reach;
    /** Whether a scene is being played, and the land keeps its music to itself. */
    public boolean scenes;

    public void carried(int[] numbers, float[] distances) {
        carried = "";
        for (int i = 0; i < numbers.length; i++) {
            String n = tune(numbers[i]);
            SoundBank.Sample s = head(n);
            if (s == null) continue;
            float far = s.far > 0 ? s.far : 100;
            if (distances[i] >= far) continue;
            carried = n;
            reach = distances[i] <= s.near ? 1 : (far - distances[i]) / (far - s.near);
            return;
        }
    }
    /** Whether the world makes any sound of its own: some scenes hush it. */
    public boolean world = true;

    /** A sound by the number and bank scripts use. Bank 1 is the game's, bank 5 the scripts' own. */
    public void effect(int number, int bank, float[] at) {
        SoundBank b = bank == 5 ? sounds.bank("SFX/Script/Scriptsfx") : bank == 1 ? sounds.bank("SFX/Game/InGame") : null;
        if (b == null || number < 1 || number > b.samples.size()) return;
        if (at == null) sounds.here(b.samples.get(number - 1), 1); else sounds.at(b.samples.get(number - 1), at[0], at[1], at[2], 1);
    }

    // ---- every frame

    /** inside: nothing outdoors is heard. temple: and that is because it is the temple. */
    public void step(float dt, Camera c, boolean inside, float goodness, boolean temple) {
        sounds.listen(c.x, c.y, c.z, c.rx, c.rz);
        praise -= dt;
        if (!script.isEmpty() && once && sounds.finished()) script = "";
        boolean home = inside && temple;
        String want = home ? "CITADEL/citadel" : !script.isEmpty() ? script : !carried.isEmpty() ? carried : scene == null || scenes ? "" : land(c, goodness);
        boolean asked = !home && !want.isEmpty() && (want.equals(script) || want.equals(carried));
        SoundBank.Sample s = asked ? head(want) : null;
        sounds.music(want, home || !want.equals(script) || !once);
        sounds.loud(s == null ? 0.63f : s.loud * (want.equals(script) ? 1 : reach), asked); // the land's own is the quieter, 80 to 127
        sounds.step();
        surroundings(dt, c, inside || !world);
        if (scene == null || inside || !world) return;
        for (Instance i : scene.instances) if (i.pose.clip() != null && !i.hidden && Math.abs(i.x - c.x) < 90 && Math.abs(i.z - c.z) < 90) moves(i);
        for (Creature k : scene.creatures) creature(k);
    }

    /** The land's own music: by good or evil, in the style of whoever lives nearest. */
    private String land(Camera c, float goodness) {
        String mood = goodness > 0.33f ? "Good" : goodness < -0.33f ? "Evil" : "Neutral", people = "";
        double best = 400;
        for (Instance i : scene.instances) {
            if (!i.placement.command.equals("CREATE_ABODE")) continue;
            double d = Math.hypot(i.x - c.x, i.z - c.z);
            if (d >= best) continue;
            best = d;
            String k = i.placement.key.split("_")[0];
            switch (k) {
                case "CELTIC": people = "Celt_"; break;
                case "AZTEC": people = "Aztc_"; break;
                case "EGYPTIAN": people = "Egpt_"; break;
                case "GREEK": people = "Grek_"; break;
                case "INDIAN": people = "Indn_"; break;
                case "JAPANESE": people = "Japn_"; break;
                case "TIBETAN": people = "Tbtn_"; break;
                default: people = ""; break;
            }
        }
        return "ALIGN/" + people + mood;
    }

    private float among;                           // when the surroundings were last looked at

    private void surroundings(float dt, Camera c, boolean inside) {
        if ((among -= dt) <= 0) {
            among = 0.5f;
            levels.clear();
            if (scene != null && !inside) {
                Terrain t = scene.terrain;
                float up = c.y - Math.max(Terrain.SEA, t.heightAt(c.x, c.z)), low = Math.max(0, 1 - up / 140);
                int wet = 0;
                for (int i = 0; i < 12; i++) {
                    double a = i * Math.PI / 6, r = 25 + 40 * (i % 3);
                    if (t.heightAt(c.x + (float) (Math.cos(a) * r), c.z + (float) (Math.sin(a) * r)) < Terrain.SEA) wet++;
                }
                levels.put("shore", wet > 0 && wet < 11 ? low * 0.8f : 0);
                levels.put("ocean", wet >= 9 ? low * 0.8f : 0);
                levels.put("country", low * 0.6f * (12 - wet) / 12);
                levels.put("high", Math.min(1, Math.max(0, up - 120) / 200) * 0.9f);
                float near = 1e9f;
                for (float[] w : scene.water) near = Math.min(near, sounds.distance(w[0], t.heightAt(w[0], w[1]), w[1]));
                levels.put("stream", Math.max(0, 1 - near / 70) * 0.8f);
                near = 1e9f;                       // the player's own storms
                if (scene.miracles != null) for (org.openisle.world.Miracles.Lasting l : scene.miracles.lasting) if (l.spell.base.equals("STORM")) near = Math.min(near, Math.max(0, sounds.distance(l.x, l.y, l.z) - l.r));
                levels.put("rain", Math.max(0, 1 - near / 90));
                levels.put("wind", Math.max(0, 1 - near / 120) * 0.7f);
            }
        }
        for (String s : new String[] {"country", "shore", "ocean", "high", "stream", "rain", "wind"}) {
            float v = levels.getOrDefault(s, 0f);
            Playing p = hums.get(s);
            if (p == null && v > 0.02f && !hums.containsKey(s)) {
                SoundBank b = sounds.bank("SFX/Atmos/" + s);
                p = b == null || b.samples.isEmpty() ? null : sounds.hum(b.samples.get(0));
                hums.put(s, p);
            }
            if (p != null) p.volume(v * hums(s));
        }
        if ((next -= dt) > 0) return;              // now and then a bird, a wave or a gust
        next = 1.5f + (float) Math.random() * 5;
        String loudest = "";
        float most = 0.1f;
        for (Map.Entry<String, Float> e : levels.entrySet()) if (!e.getKey().equals("stream") && !e.getKey().equals("rain") && !e.getKey().equals("wind") && e.getValue() * Math.random() > most) { most = e.getValue(); loudest = e.getKey(); }
        SoundBank b = loudest.isEmpty() ? null : sounds.bank("SFX/Atmos/" + loudest);
        if (b == null || b.samples.size() < 2) return;
        double a = Math.random() * 2 * Math.PI;
        sounds.at(b.samples.get(1 + (int) (Math.random() * (b.samples.size() - 1))), c.x + (float) Math.cos(a) * 22, c.y, c.z + (float) Math.sin(a) * 22, levels.getOrDefault(loudest, 0f));
    }

    private float hums(String s) { SoundBank b = sounds.bank("SFX/Atmos/" + s); return b == null ? 0 : b.samples.get(0).loud; }

    /** Sounds at set moments of a movement. */
    private void moves(Instance i) {
        List<Moment> l = moments.get(i.pose.clip().name.toUpperCase(Locale.ROOT));
        if (l == null) return;
        float now = i.pose.through();
        float[] was = times.computeIfAbsent(i, k -> new float[] {now, 0});
        float from = was[0], id = System.identityHashCode(i.pose.clip());
        was[0] = now;
        if (was[1] != id) { was[1] = id; from = 0; }
        for (Moment m : l) {
            boolean passed = from <= now ? m.at >= from && m.at < now : m.at >= from || m.at < now;
            if (!passed || now == from) continue;
            boolean wet = i.y < Terrain.SEA + 0.2f;
            near(act(m.object == HUMAN ? sex(i) : -1, m.object, m.action == NOISE ? -1 : wet ? WATER : GRASS, m.action), i, 1);
        }
    }

    private void creature(Creature c) {
        if (c.body.pose.clip() == null) return;
        String name = c.body.pose.clip().name;
        Object[] was = clips.computeIfAbsent(c, k -> new Object[] {"", 0f, 0f});
        float now = c.body.pose.through(), before = (Float) was[1], long_ = c.body.pose.clip().seconds;
        boolean fresh = !name.equals(was[0]), round = now < before;
        was[0] = name;
        was[1] = now;
        if (name.equals("move.walk") || name.equals("move.run")) {
            for (float at : new float[] {0.02f, 0.52f}) if (!fresh && (round ? at * long_ >= before || at * long_ < now : at * long_ >= before && at * long_ < now)) body(c, STEP);
            return;
        }
        was[2] = (Float) was[2] - 1 / 30f;
        if (!fresh && !(round && (Float) was[2] <= 0)) return;
        was[2] = 3f;                               // the same again only after a while
        switch (name) {
            case "static.sleep": body(c, SNORE); break;
            case "static.poo": body(c, POO); break;
            case "static.puke": body(c, SICK); break;
            case "individual.drink": body(c, 127); break;
            case "object_remove.eat": body(c, Math.random() < 0.5 ? BITE : CHEW); break;
            case "object_keep.smell": body(c, SNIFF); break;
            case "individual.scratch": body(c, SCRATCH); break;
            case "individual.sneeze": body(c, SNEEZE); break;
            case "individual.tired": case "static.start_sleep": body(c, YAWN); break;
            case "individual.angry": voice(c, ANGRY, ROAR); break;
            case "individual.happy": case "individual.feeling_nice": case "individual.friendly_wave": voice(c, HAPPY, REWARD); break;
            case "individual.frightened": case "face.scared": voice(c, SCARED); break;
            case "individual.feel_playful": case "individual.play_action": voice(c, PLAYFUL, HAPPY); break;
            case "individual.taunt": voice(c, TAUNT, ANGRY); break;
            case "individual.pick_me": case "individual.look_at_me": voice(c, PICK_ME, HAPPY); break;
            case "individual.impress": case "individual.summon": voice(c, ROAR_LONG, ROAR); break;
            case "individual.confused": case "individual.sad": case "individual.hungry": case "individual.embarrassed": voice(c, GRUNT, ROAR); break;
            default: break;
        }
    }
}
