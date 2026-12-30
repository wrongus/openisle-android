package org.openisle.format;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.openisle.format.MapScript.Placement;

/**
 * Finds which model an object uses, from the tables in info.dat. Each table is located by the name of its
 * first entry; record sizes and field positions are for Creature Isle's and Ultimate's version of the file.
 */
public final class ObjectInfo {
    private static final List<String> TRIBES = Arrays.asList("CELTIC", "AFRICAN", "AZTEC", "JAPANESE", "INDIAN", "EGYPTIAN", "GREEK", "NORSE", "TIBETAN");
    private static final List<String> ABODES = Arrays.asList("A", "B", "C", "D", "E", "F", "TOTEM", "STORAGE_PIT", "CRECHE", "WORKSHOP",
            "WONDER", "GRAVEYARD", "TOWN_CENTRE", "FOOTBALL_PITCH", "SPELL_DISPENSER", "FIELD");
    private static final List<String> JOBS = Arrays.asList("HOUSEWIFE", "FORESTER", "FISHERMAN", "FARMER", "SHEPHERD", "LEADER", "TRADER");
    private static final int TOWNLIGHT = 485;      // lanterns point at an empty model and are special-cased

    private final byte[] data;
    private final ByteBuffer b;
    private final int abodes, trees, statics, mobiles, animals, people;

    private ObjectInfo(byte[] data) throws IOException {
        this.data = data;
        b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        abodes = find("ABODE_A", 0);
        trees = find("Beech Tree", 0);
        statics = find("Short Celtic Fence", 0);
        mobiles = find("Mobile Egyptian Barrel", 0);
        animals = find("Lion", 0);
        people = find("Celtic Housewife Female", 0);
        if (Math.min(Math.min(Math.min(abodes, trees), Math.min(statics, mobiles)), Math.min(animals, people)) < 0
                || find("ABODE_B", 0) - abodes != 444 || find("Birch Tree", 0) - trees != 306) {
            throw new IOException("info.dat is not the Creature Isle or Ultimate version");
        }
    }

    public static ObjectInfo read(Path file) throws IOException { return new ObjectInfo(Files.readAllBytes(file)); }

    /** What map scripts call a kind of person that quest scripts know by number, such as NORSE_HOUSEWIFE; or "". */
    public static String person(int number) {
        return number < 0 || number >= 87 ? "" : number >= 63 ? "SPECIAL_" + number : TRIBES.get(number / 7) + "_" + JOBS.get(number % 7);
    }

    /** The key of a house or other village building that quest scripts know by number, such as NORSE_ABODE_SPELL_DISPENSER. */
    public static String abode(int number) { return number < 0 || number >= 144 ? "" : TRIBES.get(number / 16) + "_ABODE_" + ABODES.get(number % 16); }

    /** The name of a numbered feature, or "". */
    public String feature(int number) { int first = find("Aztec Olmechead Feature", 0); return first < 0 || number < 0 || number > 100 ? "" : text(first + number * 280); }

    /** The name of a miracle by the number scripts use, which is its place in the table. */
    public String miracle(int number) { int first = find("FIRE", 0); return first < 0 || number < 1 || number > 43 ? "" : text(first + (number - 1) * 272); }

    /** What a chest can hold. */
    public static final class Reward {
        public float food, wood;
        /** The miracle in it, or null; the numbered rock-like thing, or 0; and the number of the words said of it. */
        public String spell;
        public int toy, words;
    }

    /** By the number quest scripts use. Which field is which is our reading. */
    public Reward reward(int number) {
        int o = find("Reward None", 0) + number * 292;
        if (o < 0 || number < 1 || number > 60 || o + 292 > data.length) return null;
        Reward r = new Reward();
        r.food = Math.max(0, b.getFloat(o + 80));
        r.wood = Math.max(0, b.getInt(o + 84));
        r.toy = Math.max(0, b.getInt(o + 276));
        r.words = b.getInt(o + 268);
        String n = text(o).replace("Reward ", "").replace("Gesture ", "").replaceAll(" (Spell|PU)$", "");
        String[][] all = {{"FireBall", "FIRE"}, {"Bolt", "LIGHTNING_BOLT"}, {"Explosion", "BEAM_EXPLOSION"}, {"Heal", "HEAL"}, {"Teleport", "TELEPORT"}, {"Food", "FOOD"}, {"Storm", "STORM"}, {"Shield", "SHIELD"}, {"Physical Shield", "PHYSICAL_SHIELD"},
            {"Wood", "WOOD"}, {"Magic Water", "WATER"}, {"Magic Flock Flying", "FLYING_FLOCK"}, {"Magic Flock Ground", "GROUND_FLOCK"}};
        for (String[] a : all) if (a[0].equals(n)) r.spell = a[1];
        if (n.startsWith("Creature ")) r.spell = "CREATURE_SPELL_" + n.substring(9).toUpperCase();
        return r;
    }

    /** The miracle in a seed, by the number scripts use for seeds. */
    public String seed(int number) {
        int first = find("Reward None", 0);
        for (int i = 3; first >= 0 && number > 0 && i < 58; i++) if (b.getInt(first + i * 292 + 256) == number) return reward(i).spell;
        return null;
    }

    /** Model number, or -1 when there is none we know of. */
    public int model(Placement p) {
        switch (p.command) {
            case "CREATE_NEW_TREE": case "CREATE_DEAD_TREE": return entry(trees, 306, p.type, 24, 236);
            case "CREATE_MOBILE_STATIC": return p.type == 7 ? TOWNLIGHT : entry(statics, 288, p.type, 89, 268);
            case "CREATE_STREET_LANTERN": return TOWNLIGHT;
            case "CREATE_MOBILEOBJECT": return entry(mobiles, 264, p.type, 41, 244);
            case "CREATE_POT": return entry(mobiles, 264, p.type == 9 ? 13 : 12, 22, 244); // a pile of wood by a house, or of food
            case "CREATE_NEW_ANIMAL": return entry(animals, 704, p.type, 17, 488);
            case "CREATE_BONFIRE": return named("Bonfire", 268);
            case "CREATE_NEW_BIG_FOREST": return named("BigForest" + (p.type + 1), 268);
            case "CREATE_NEW_FEATURE": case "CREATE_ANIMATED_STATIC": case "CREATE_CREATURE_ISLES_BUILDING": return named(p.key, 268);
            case "CREATE_WORSHIP_SITE": return p.key.isEmpty() ? -1 : named(p.key.charAt(0) + p.key.substring(1).toLowerCase() + " Worship Site", 272);
            default: break;
        }
        if (p.key.matches("SPECIAL_\\d\\d")) return entry(people, 920, Integer.parseInt(p.key.substring(8)), 87, 508); // the piper, the hermit and so on
        int u = p.key.indexOf('_');
        int tribe = u < 0 ? -1 : TRIBES.indexOf(p.key.substring(0, u));
        if (tribe < 0) return -1;
        String rest = p.key.substring(u + 1);
        if (rest.startsWith("ABODE_")) {
            int k = ABODES.indexOf(rest.substring(6));
            return k < 0 ? -1 : entry(abodes, 444, tribe * 16 + k, 144, 52);
        }
        int job = JOBS.indexOf(rest);
        return job < 0 ? -1 : entry(people, 920, tribe * 7 + job, 63, p.age < GROWN ? 496 : 508); // children have bodies of their own
    }

    /** The age at which children become men and women. */
    public static final int GROWN = 13;

    private int tribe(String key) { int u = key.indexOf('_'); return u < 0 ? -1 : TRIBES.indexOf(key.substring(0, u)); }
    private int house(String key) {
        int t = tribe(key), k = key.contains("_ABODE_") ? ABODES.indexOf(key.substring(key.indexOf("_ABODE_") + 7)) : -1;
        return t < 0 || k < 0 ? -1 : abodes + (t * 16 + k) * 444;
    }

    /** How many grown people and how many children a kind of house sleeps. */
    public int[] beds(String key) { int o = house(key); return o < 0 ? new int[2] : new int[] {b.getInt(o + 76), b.getInt(o + 80)}; }
    /** How much wood a kind of house takes to build. */
    public float cost(String key) { int o = house(key); return o < 0 ? 0 : b.getInt(o - 192); }

    /** What a kind of building adds to its village's influence, in metres. The number is the game's; its meaning is our reading. */
    public float reach(String key) { int o = house(key); return o < 0 ? 0 : b.getFloat(o - 12); }
    /** How far a temple's influence reaches; also our reading. */
    public float temple() { int o = find("Citadel Heart", 0); return o < 0 ? 250 : b.getFloat(o + 308); }

    /** How impressive it is to see something of this name fly past, or be given. */
    public float awe(String name) { int o = find(name, 0); return o < 0 ? 0.0015f : awe(o); }
    private float awe(int o) { float f = b.getFloat(o + 208); return f > 0.0005f && f < 0.02f ? f : 0.0015f; }
    public float awe(Placement p) {
        switch (p.command) {
            case "CREATE_NEW_TREE": case "CREATE_DEAD_TREE": return p.type < 0 || p.type >= 24 ? 0.0011f : awe(trees + p.type * 306);
            case "CREATE_MOBILE_STATIC": return p.type < 0 || p.type >= 89 ? 0.0015f : awe(statics + p.type * 288);
            case "CREATE_MOBILEOBJECT": return p.type < 0 || p.type >= 22 ? 0.0015f : awe(mobiles + p.type * 264);
            case "CREATE_NEW_ANIMAL": return p.type < 0 || p.type >= 17 ? 0.0021f : awe(animals + p.type * 704);
            case "CREATE_VILLAGER_POS": case "CREATE_TOWN_VILLAGER": return awe(people);
            default: return 0.0015f;
        }
    }

    /** One miracle, as the game's tables have it. */
    public static final class Spell {
        /** As map scripts write it, such as WATER_PU1; without the ending for a stronger one; and how strong, from 0. */
        public String name, base;
        public int level;
        /** Prayer power to charge it, and to keep it going for a second; metres; harm; seconds. */
        public float cost, upkeep, radius, damage, lasts;
        public boolean evil;
        /** What each person who sees it thinks the more of the god for it. */
        public float awe;
        /** The body that stands for it, and how large. */
        public int icon;
        public float size;
        public boolean creature() { return base.startsWith("CREATURE_SPELL_"); }
    }

    private java.util.Map<String, Spell> spells;

    /** Every miracle in the tables, by name. Which number means what is our reading of them. */
    public synchronized java.util.Map<String, Spell> spells() {
        if (spells != null) return spells;
        spells = new java.util.LinkedHashMap<>();
        int first = find("FIRE", 0), looks = -1;
        if (first < 0) return spells;
        java.util.Map<String, Integer> icons = new java.util.HashMap<>();
        for (int o = find("STORM", 0); o >= 0 && looks < 0; o = find("STORM", o + 1)) if (find("NATURE", o) == o + 388) looks = o;
        for (int i = 0; looks >= 0 && i < 32; i++) icons.put(text(looks + i * 388), looks + i * 388);
        for (int o = first; o + 272 < data.length && (looks < 0 || o < looks); o += 272) {
            String n = text(o);
            if (!n.matches("[A-Z_0-9]{4,40}")) break;
            if (n.equals("NONE")) continue;
            Spell s = new Spell();
            s.name = n;
            s.base = n.replaceFirst("_PU\\d$", "");
            s.level = n.equals(s.base) ? 0 : n.charAt(n.length() - 1) - '0';
            s.lasts = b.getFloat(o + 48);
            s.cost = b.getFloat(o + 68);
            s.radius = b.getFloat(o + 76);
            s.damage = b.getFloat(o + 80);
            s.evil = b.getInt(o + 100) == 2;
            s.upkeep = b.getFloat(o + 140);
            s.awe = b.getFloat(o + 144);
            Integer q = icons.get(s.base);
            s.icon = q == null ? -1 : value(q + 300);
            s.size = q == null ? 1 : b.getFloat(q + 304);
            if (s.base.equals("FIRE")) s.icon = 391; // the table shares the mega blast's; AllMeshes.h has one named for the fireball
            if (s.cost > 0) spells.put(n, s);
        }
        return spells;
    }

    private String text(int o) {
        int e = o;
        while (e < data.length && isText(data[e])) e++;
        return new String(data, o, e - o, StandardCharsets.ISO_8859_1);
    }

    private int healed = -1;
    /** How many times a creature has to see a miracle before it knows it. The table is openblack's finding (CreatureMagicActionKnownAboutEntry, GPL-3.0). */
    public synchronized float sightings(String base) {
        int o = healed;
        for (int i = 0; i < data.length - 0x100 && o < 0; i++) if (data[i] == 'H' && data[i + 0x60] == 'H' && text(i).equals("Heal") && text(i + 0x60).equals("HealPU1")) o = i;
        healed = o;
        if (o < 0) return 15;
        String[] rows = {"FIRE", "", "", "LIGHTNING_BOLT", "", "", "BEAM_EXPLOSION", "", "", "HEAL", "", "TELEPORT", "NATURE", "FOOD", "", "STORM", "", "", "SHIELD", "PHYSICAL_SHIELD", "WOOD", "WATER", "", "FLYING_FLOCK", "GROUND_FLOCK",
                "FREEZE", "SMALL", "BIG", "WEAK", "STRONG", "", "", "INVISIBLE", "COMPASSION", "ANGRY", "", "", "", "", "", "ITCHY", "ANTI_SPELL", "FAST"};
        int n = java.util.Arrays.asList(rows).indexOf(base.replace("CREATURE_SPELL_", ""));
        return n < 0 ? 15 : b.getInt(o + (n - 9) * 0x60 + 0x44);
    }

    /** The first tree in the table of this name, and how many are called so. */
    public int tree(String name) { for (int i = 0; i < 24; i++) if (text(trees + i * 306).startsWith(name)) return i; return -1; }

    /** How much wood a tribe's worship site takes to build. */
    public float shrine(String tribe) {
        int o = tribe.isEmpty() ? -1 : find(tribe.charAt(0) + tribe.substring(1).toLowerCase() + " Worship Site", 0);
        return o < 0 ? 700 : Math.max(100, b.getInt(o + 84));
    }
    /** The life in a person or an animal, which an altar turns into prayer power. */
    public float life(Placement p) { return p.command.equals("CREATE_NEW_ANIMAL") ? food(p) : b.getFloat(people + 80); }

    /** What something is worth as wood or as food when it goes into a village store; 0 for nothing. */
    public float wood(Placement p) { return p.command.equals("CREATE_NEW_TREE") && p.type >= 0 && p.type < 24 ? Math.max(0, b.getInt(trees + p.type * 306 + 84)) * p.scale : 0; }
    public float food(Placement p) { return p.command.equals("CREATE_NEW_ANIMAL") && p.type >= 0 && p.type < 11 ? b.getFloat(animals + p.type * 704 + 80) : 0; }

    /**
     * A desire's strength and trigger level, by name, e.g. Hunger. The numbers are the game's; which number
     * means what is our reading of them. Null if unknown.
     */
    public float[] desire(String name) {
        int first = find("DesireToImpress", 0);
        for (int i = 0; first >= 0 && i < 40; i++) {
            int o = first + i * 432;
            if (o + 432 <= data.length && find(name, o) == o) return new float[] {b.getFloat(o - 52), b.getFloat(o - 36)}; // a record's numbers come before its name
        }
        return null;
    }

    /** The numbers that say what is good and what is evil. */
    public final class Morals {
        /** The most the player and a creature can change in a turn; what a story, a tree, and any effect at all are worth; and a creature's deeds. */
        public float pace, script, tree, addition, creaturePace, eager, give, take;
        /** For each way of dying; and for each desire, what a turn spent on it does to a creature. */
        public final float[] deaths = new float[10], desires = new float[40];
        /** The most birds about a temple. */
        public int birds;
        private int at;

        /** How much it counts that such a thing is burnt, crushed, hit or healed. */
        public float weigh(int how, int type) { return type < 0 || type > 13 ? 0 : b.getFloat(at + (how * 14 + type) * 4); }

        /** Which sort of thing this is to the table: 0 a gentle animal, 1 a fierce one, 2 a creature, 5 a person, 6 a building, 7 a tree. */
        public int type(Placement p) {
            switch (p.kind) {
                case VILLAGER: return 5;
                case BUILDING: return 6;
                case CREATURE: return 2;
                case TREE: return 7;
                case ANIMAL: return p.type < 0 || p.type >= 17 ? 0 : b.getInt(animals + p.type * 704 - 4);
                default: return p.command.equals("CREATE_FIELD") ? 8 : p.command.equals("CREATE_MOBILE_STATIC") && p.type >= 0 && p.type < 89 ? b.getInt(statics + p.type * 288 - 4) : 10;
            }
        }

        /** How much seeing one of these moves the player for each who sees it; which want it is measured by, or -1; how near they must be; and how many turns before they take notice again. */
        public float[] reaction(int i) {
            int o = at + 392 + i * 80;
            return new float[] {b.getFloat(o + 72), b.getInt(o + 68), b.getFloat(o + 28), b.getInt(o + 8)};
        }

        /** The numbers of what the spirits may say of something. */
        public int[] remarks(int row) {
            int o = at - 3020 + row * 136, n = 0;
            while (n < 33 && b.getInt(o + n * 4) > 0) n++;
            int[] l = new int[n];
            for (int i = 0; i < n; i++) l[i] = b.getInt(o + i * 4);
            return l;
        }
    }

    /** What sets one kind of creature apart. */
    public final class Breed {
        /** Its strength; how badly blows and falls hurt it; how many times more often than usual it must see a miracle to know it. */
        public float strength = 0.3f, hurt = 0.11f, sightings = 1;
        /** What it is born with, 0 to 1: kindness, aggression, laziness, friendliness, talkativeness, and one that nothing uses. */
        public final float[] traits = {0.1f, 0.05f, 0.05f, 0.1f, 0.01f, 0.1f};
        /** The body of it that stands on village centres. */
        public int icon = 267;
    }

    /** By the number scripts use. Where these are comes from openblack's InfoConstants.h (GPL-3.0). */
    public Breed breed(int number) {
        Breed r = new Breed();
        int row = animals + 21820 + number * 904, balance = animals + 38992 + number * 92;
        if (number < 0 || number > 18 || balance + 92 > data.length || b.getInt(row + 0x1e4) != number) return r;
        r.strength = b.getFloat(balance + 24);
        r.hurt = b.getFloat(balance + 68);
        r.sightings = Math.max(0.1f, b.getFloat(balance + 84));
        for (int i = 0; i < 6; i++) r.traits[i] = b.getFloat(row + 0x340 + i * 4);
        int icon = value(row + 0x334);
        r.icon = number == 10 ? 281 : icon < 0 ? 267 : icon; // Ultimate gives the polar bear its own, which the file never had
        return r;
    }

    private Morals morals;

    /** Where these are comes from openblack's InfoConstants.h (GPL-3.0). Null if they aren't where they should be. */
    public synchronized Morals morals() {
        if (morals != null) return morals;
        Morals m = new Morals();
        search:
        for (int o = 4000; o + 4000 < data.length; o += 4) { // what healing does is the opposite of what burning does
            if (b.getFloat(o + 20) >= -0.01f || b.getFloat(o + 20) < -50) continue;
            for (int i = 0; i < 14; i++) if (b.getFloat(o + i * 4) != -b.getFloat(o + 168 + i * 4)) continue search;
            m.at = o;
            break;
        }
        int player = m.at - 3168, first = find("DesireToImpress", 0), one = find("Aztec Olmechead Feature", 0), heart = find("Citadel Heart", 0), race = animals + 21820;
        if (m.at == 0 || first < 0 || one < 0 || heart < 0) return null;
        m.pace = b.getFloat(player); m.script = b.getFloat(player + 4); m.tree = b.getFloat(player + 8); m.addition = b.getFloat(player + 12);
        for (int i = 0; i < 10; i++) m.deaths[i] = b.getFloat(player + 16 + i * 4);
        for (int i = 0; i < 40; i++) m.desires[i] = b.getFloat(first + i * 432 - 40);
        m.give = b.getFloat(one - 1244); m.take = b.getFloat(one - 1240);
        m.birds = b.getInt(heart + 296);
        m.creaturePace = b.getFloat(race + 0x338);
        m.eager = b.getFloat(race + 17172 + 0x58);
        if (!(m.pace > 0 && m.pace < 0.1f && m.deaths[7] < 0 && m.creaturePace > 0 && m.creaturePace < 0.1f && m.eager > 0 && m.eager <= 20 && m.give > 0 && m.give < 10 && m.birds >= 0 && m.birds < 200)) return null;
        return morals = m;
    }

    private int entry(int table, int size, int i, int count, int field) {
        return i < 0 || i >= count ? -1 : value(table + i * size + field);
    }

    private int named(String name, int field) {
        for (int o = find(name, 0); o >= 0; o = find(name, o + 1)) {
            int v = value(o + field);
            if (v > 0) return v;
        }
        return -1;
    }

    private int value(int at) {
        if (at < 0 || at + 4 > data.length) return -1;
        int v = b.getInt(at);
        return v > 0 && v < 4096 ? v : -1;
    }

    /** Position of a whole zero-terminated string. */
    private int find(String s, int from) {
        byte[] k = s.getBytes(StandardCharsets.ISO_8859_1);
        if (k.length == 0) return -1;
        outer:
        for (int i = Math.max(1, from); i < data.length - k.length; i++) {
            if (data[i + k.length] != 0 || isText(data[i - 1])) continue;
            for (int j = 0; j < k.length; j++) if (data[i + j] != k[j]) continue outer;
            return i;
        }
        return -1;
    }

    private static boolean isText(byte c) { return c >= 32 && c < 127; }

    private java.util.Map<String, Integer> doings;
    /** The number scripts know something a creature does by, or 0. */
    public synchronized int doing(String name) {
        if (doings == null) {
            doings = new java.util.HashMap<>();
            int from = seek("Undefined\0", 0);
            while (from >= 0 && !letters(from + 256).equals("MoveToPos")) from = seek("Undefined\0", from + 1);
            for (int n = 0; from >= 0 && n < 400 && from + n * 256 + 256 <= data.length; n++) { String t = letters(from + n * 256); if (!t.isEmpty()) doings.putIfAbsent(t, n); }
        }
        return doings.getOrDefault(name, 0);
    }
    private int seek(String s, int from) {
        byte[] k = s.getBytes(StandardCharsets.ISO_8859_1);
        for (int i = from; i + k.length <= data.length; i++) { int n = 0; while (n < k.length && data[i + n] == k[n]) n++; if (n == k.length) return i; }
        return -1;
    }
    private String letters(int at) {
        int to = at;
        while (to < data.length && to < at + 64 && data[to] > 31) to++;
        return at < 0 || at >= data.length ? "" : new String(data, at, to - at, StandardCharsets.ISO_8859_1);
    }
}
