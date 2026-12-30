package org.openisle.app;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.openisle.app.GameFolder.GameMap;
import org.openisle.creature.Creature;
import org.openisle.creature.Opinions;
import org.openisle.creature.Species;
import org.openisle.format.SpiritFile;
import org.openisle.guide.Spirit;
import org.openisle.audio.Sounds;
import org.openisle.format.AnimationArchive;
import org.openisle.format.CreatureFiles;
import org.openisle.format.GameText;
import org.openisle.format.LndFile;
import org.openisle.format.MapScript;
import org.openisle.format.MapScript.Kind;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ObjectInfo;
import org.openisle.format.ScriptArchive;
import org.openisle.format.TempleFiles;
import org.openisle.hand.Hand;
import org.openisle.world.Scene;
import org.openisle.world.Scene.Instance;
import org.openisle.world.Terrain;

/** Loads maps, sharing one copy of the models between them. */
final class Library {
    private final Path game;
    private ModelArchive models;
    private ObjectInfo info;
    private AnimationArchive clips;
    private final Map<Species, CreatureFiles> species = new EnumMap<>(Species.class);
    private Opinions lessons;
    private Species chosen;                        // the player's one creature; null before it has been picked
    private boolean remembered;
    private boolean tried;
    /** Why a creature is missing, or null. */
    String creatureProblem;
    /** Why models or movement are unavailable, or null. */
    String problem;

    Library(Path game) { this.game = game; }

    /** Set when the next map begins a new game, so the menu's choices about its people apply. */
    volatile boolean fresh;
    private boolean intro;

    synchronized Scene load(GameMap m) throws IOException {
        if (!tried) {
            tried = true;
            try {
                Path g3d = GameFolder.asset(game, "Data/AllMeshes.g3d"), dat = GameFolder.asset(game, "Scripts/info.dat");
                if (g3d == null || dat == null) throw new IOException("model files not found");
                info = ObjectInfo.read(dat);
                models = ModelArchive.read(g3d);
                Path anm = GameFolder.asset(game, "Data/AllAnims.anm");
                if (anm == null) throw new IOException("animation file not found, so nothing will move");
                clips = AnimationArchive.read(anm);
            } catch (IOException e) {
                problem = e.getMessage();          // maps still work, with simple shapes
            }
        }
        MapScript script = m.script == null ? new MapScript() : MapScript.read(m.script);
        if (fresh) settle(script);
        fresh = false;
        List<Placement> p = script.placements;
        Scene s = new Scene(new Terrain(LndFile.read(m.landscape)), p, models, info, clips);
        s.addStreams(script.streams.values());
        if (!skied) { skied = true; sky = org.openisle.format.SkyFiles.read(this::find); }
        s.sky = sky;
        s.clear = choices.distance;
        intro = m.name.equals("UltimateIntro");
        if (m.script != null) addTemples(s);
        s.scripted = s.instances.size();
        if (s.life != null && info != null && !intro && !script.towns.isEmpty()) s.villages = new org.openisle.world.Villages(s, script, info, models::model);
        if (s.villages != null) {
            s.villages.walls = this::wall;
            s.villages.statues = o -> !o.equals("PLAYER_ONE") || s.creatures.isEmpty() ? 0 : info.breed(s.creatures.get(0).species.number()).icon; // B_PLAYER_ICON_... in AllMeshes.h
        }
        if (s.life != null) s.life.settle();
        if (s.villages != null && m.script != null) {
            s.miracles = new org.openisle.world.Miracles(s, script, info, models::model, models::glow, choices.rgb());
            shapes(s.sparks);
            s.pictures = this::square;
            s.effects.own = choices.rgb();
            try { Path at = find("Data/PhysicsConstants.txt"); if (at != null) s.solids.stuff(new String(Files.readAllBytes(at), StandardCharsets.ISO_8859_1)); } catch (IOException e) { /* nothing rolls, then */ }
            s.effects.files = n -> { try { Path at = find("Data/Spells/ZSpellFiles/SF_" + n + "_txt.zzz"); return at == null ? null : Files.readAllBytes(at); } catch (IOException e) { return null; } };
            s.effects.bodies = this::mesh;
            if (s.temple != null) s.villages.influence = new org.openisle.world.Influence(s, s.villages, script, info, choices.rgb());
        }
        if (m.script != null && !intro) addCreature(s); // there, the scene's own script brings it
        return s;
    }

    private byte[][] sheets;

    /** The game's little pictures of stars, smoke and flames. */
    private void shapes(org.openisle.world.Sparks s) {
        if (sheets == null) {
            sheets = new byte[2][];
            try {
                Path p = find("Data/blobs.raw"), q = find("Data/blobsa.raw");
                if (p != null && q != null) {
                    byte[] a = Files.readAllBytes(q);
                    if (a.length == 256 * 256) sheets[0] = java.util.Arrays.copyOf(a, a.length + 256 + 1);
                }
            } catch (IOException e) { /* round ones, then */ }
            org.openisle.format.ModelArchive.Texture f = models == null ? null : models.skin(0x79);
            if (f != null && f.size == 256) {
                sheets[1] = new byte[256 * 257 + 1];
                for (int i = 0; i < 256 * 256; i++) { int c = f.mips[0][i]; sheets[1][i] = (byte) (Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255)) * (c >>> 24) / 255); }
            }
        }
        s.shapes = sheets[0];
        s.flames = sheets[1];
    }

    /** Where our own files go: lessons and saved games. */
    static Path data() { return home != null ? home : root(); }
    /** The folder of whoever is playing, if it isn't the first. */
    static volatile Path home;

    /** Another player: nothing the last one had is theirs. */
    synchronized void changed() {
        settings = null;
        lessons = null;
        chosen = null;
        remembered = false;
        recall();
    }

    /** What is drawn on the player's creature. */
    final List<org.openisle.creature.Tattoo> tattoos = new ArrayList<>();
    private BufferedImage signs;
    synchronized BufferedImage signs() { return signs == null ? signs = texture("ChooseSymbol") : signs; }

    static Path root() { return Paths.get(System.getProperty("openisle.data", System.getProperty("user.home") + "/.openisle")); }

    /** The player's character, from -1 for evil to 1 for good: it shapes the temple. */
    float goodness;

    private Model band;
    /** The band the Creature Brotherhood wears, or null. */
    synchronized Model band() {
        try {
            Path p = band != null ? null : find("Data/MISC/fille.l3d");
            if (p != null) band = org.openisle.format.ModelArchive.readSingle(p);
        } catch (IOException e) { /* they go without */ }
        return band;
    }

    /** The tower as it should look now. Null if its files are missing. */
    synchronized Model tower(float good, int style) {
        try {
            int shape = Math.round(2 - 2 * good), look = good > 0.33f ? 0 : good < -0.33f ? 2 : 1;
            return TempleFiles.shell(intro ? 0 : 2, shape, look, style, n -> GameFolder.asset(game, n));
        } catch (IOException e) {
            return null;
        }
    }

    /** The wall round a worship site beside this player's temple. */
    synchronized Model wall(String owner) {
        try {
            int style = owner.equals("PLAYER_ONE") ? choices.temple - 1 : Math.max(0, Arrays.asList("PLAYER_ONE", "PLAYER_TWO", "PLAYER_THREE", "PLAYER_FOUR").indexOf(owner));
            return TempleFiles.wall(!owner.equals("PLAYER_ONE") ? 1 : goodness > 0.33f ? 0 : goodness < -0.33f ? 2 : 1, style, n -> GameFolder.asset(game, n));
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Stands a temple wherever the script has one. A new game only plans the player's temple and has villagers
     * build it; there is no building yet, so ours is finished from the start.
     */
    private void addTemples(Scene s) {
        List<Placement> sites = new ArrayList<>();
        Placement own = null;
        for (Placement p : s.placements) if (p.command.equals("CREATE_CITADEL")) { sites.add(p); if (own == null && p.owner.equals("PLAYER_ONE")) own = p; }
        for (Placement p : s.placements) if (own == null && p.command.equals("CREATE_PLANNED_CITADEL")) sites.add(own = p);
        if (own == null) own = sites.isEmpty() ? stand(s) : sites.get(0);
        if (own == null) return;
        if (!sites.contains(own)) sites.add(own);
        List<String> names = Arrays.asList("PLAYER_ONE", "PLAYER_TWO", "PLAYER_THREE", "PLAYER_FOUR");
        for (Placement p : sites) {
            Model m = tower(p == own ? goodness : 0, p == own ? choices.temple - 1 : Math.max(0, names.indexOf(p.owner)));
            if (m == null) return;
            Instance i = s.build(m, p);
            if (p == own) s.temple = i;
        }
    }

    /** Somewhere open and level near the first village, for maps whose scripts leave the temple out. */
    private static Placement stand(Scene s) {
        float[] at = null;
        for (String c : new String[] {"CREATE_TOWN_CENTRE", "CREATE_ABODE"}) for (Placement q : s.placements) if (at == null && q.command.equals(c)) at = new float[] {q.x, q.z};
        if (at == null) return null;
        float best = 1e9f, bx = 0, bz = 0;
        for (int r = 60; r <= 200; r += 20) for (int k = 0; k < 24; k++) {
            float x = at[0] + (float) Math.cos(k * Math.PI / 12) * r, z = at[1] + (float) Math.sin(k * Math.PI / 12) * r, lo = 1e9f, hi = -1e9f;
            for (int e = 0; e < 16; e++) {
                float h = s.terrain.heightAt(x + (float) Math.cos(e * Math.PI / 8) * 26, z + (float) Math.sin(e * Math.PI / 8) * 26);
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
            }
            if (lo < Terrain.SEA + 1) continue;
            float cost = (hi - lo) * 3 + r * 0.05f;
            for (Instance i : s.instances) if (i.placement.kind == Kind.BUILDING && Math.hypot(i.x - x, i.z - z) < 38) cost += 30;
            if (cost < best) { best = cost; bx = x; bz = z; }
        }
        return best > 1e8f ? null : new Placement(Kind.BUILDING, "CREATE_CITADEL", "", bx, bz);
    }

    // ---- the inside of the temple

    private GameText text;

    synchronized GameText text() {
        if (text == null) {
            Path t = null, c = null, n = null;
            try {
                t = GameFolder.asset(game, "Scripts/InfoScript2.txt");
                n = GameFolder.asset(game, "Scripts/InfoScript1.txt");
                c = GameFolder.asset(game, "Scripts/CreatureIsles/Challenge.chl");
                if (c == null) c = GameFolder.asset(game, "Scripts/Quests/challenge.chl");
            } catch (IOException e) { /* names will be made up from keys */ }
            text = GameText.read(t, c, n);
        }
        return text;
    }

    private final Map<String, java.util.concurrent.FutureTask<TempleFiles.Room>> rooms = new HashMap<>();

    private java.util.concurrent.FutureTask<TempleFiles.Room> reading(String name) {
        synchronized (rooms) { return rooms.computeIfAbsent(name, n -> new java.util.concurrent.FutureTask<>(() -> TempleFiles.room(n, f -> GameFolder.asset(game, f)))); }
    }

    TempleFiles.Room room(String name) throws IOException {
        java.util.concurrent.FutureTask<TempleFiles.Room> t = reading(name);
        t.run();                                   // does nothing if it is already being read
        try {
            return t.get();
        } catch (InterruptedException | java.util.concurrent.ExecutionException e) {
            throw e.getCause() instanceof IOException ? (IOException) e.getCause() : new IOException(e.getMessage(), e);
        }
    }

    /** Reads the rest of the temple while the player looks round the first room, so no doorway keeps them waiting. */
    void rooms() {
        Thread t = new Thread(() -> { for (String r : org.openisle.temple.Temple.rooms()) reading(r).run(); }, "temple rooms");
        t.setDaemon(true);
        t.start();
    }

    // ---- sound, and the two spirits

    private Sounds sounds;

    synchronized Sounds sounds() {
        if (sounds == null) sounds = new Sounds(this::find);
        return sounds;
    }

    Path find(String name) throws IOException { return GameFolder.asset(game, name); }

    /** Null if its file is missing or damaged. */
    Spirit spirit(boolean good) {
        try {
            Path p = find("Data/HelpSprite/" + (good ? "markgood" : "markevil") + ".hd");
            return p == null ? null : new Spirit(SpiritFile.read(p), good);
        } catch (IOException e) {
            return null;
        }
    }

    private Map<String, String> settings;

    /** Small choices that last, such as how loud the music is. */
    synchronized float setting(String name, float usual) {
        if (settings == null) {
            settings = new java.util.TreeMap<>();
            try {
                Path p = data().resolve("settings.txt");
                if (Files.exists(p)) for (String l : Files.readAllLines(p, StandardCharsets.UTF_8)) if (l.contains("=")) settings.put(l.substring(0, l.indexOf('=')), l.substring(l.indexOf('=') + 1));
            } catch (IOException e) { /* the usual ones, then */ }
        }
        try { return settings.containsKey(name) ? Float.parseFloat(settings.get(name)) : usual; } catch (NumberFormatException e) { return usual; }
    }

    synchronized void setting(String name, float value, boolean keep) {
        setting(name, value);
        settings.put(name, "" + value);
        if (!keep) return;
        List<String> l = new ArrayList<>();
        for (Map.Entry<String, String> e : settings.entrySet()) l.add(e.getKey() + "=" + e.getValue());
        try {
            Files.createDirectories(data());
            Files.write(data().resolve("settings.txt"), l, StandardCharsets.UTF_8);
        } catch (IOException e) { /* until the program closes */ }
    }

    // ---- the start menu, and what it sets

    final org.openisle.start.Choices choices = new org.openisle.start.Choices();
    private final org.openisle.start.Choices.Store store = new org.openisle.start.Choices.Store() {
        @Override public float get(String n, float usual) { return setting(n, usual); }
        @Override public void set(String n, float v) { setting(n, v, false); }
    };
    void recall() { choices.read(store); }
    void keep() { choices.write(store); setting("temple", choices.temple, true); }

    private org.openisle.format.GameFont font;
    /** The game's own lettering, or null. */
    synchronized org.openisle.format.GameFont font() {
        try {
            Path m = find("Data/j0.met"), f = find("Data/j0.fnt");
            if (font == null && m != null && f != null) font = org.openisle.format.GameFont.read(m, f);
        } catch (IOException e) { /* a plain one, then */ }
        return font;
    }

    /** A picture from the game, or null. */
    BufferedImage picture(String name) {
        try {
            Path p = find(name);
            return p == null ? null : javax.imageio.ImageIO.read(p.toFile());
        } catch (IOException e) {
            return null;
        }
    }

    /** One of the game's square textures with its clear parts, or null. */
    BufferedImage texture(String name) {
        try {
            Path p = find("Data/Textures/" + name + ".raw"), q = find("Data/Textures/" + name + "a.raw");
            if (p == null || q == null) return null;
            byte[] b = Files.readAllBytes(p), a = Files.readAllBytes(q);
            int n = (int) Math.round(Math.sqrt(a.length));
            if (n * n != a.length || b.length < a.length * 3) return null;
            BufferedImage im = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
            for (int i = 0; i < a.length; i++) im.setRGB(i % n, i / n, a[i] << 24 | (b[i * 3] & 255) << 16 | (b[i * 3 + 1] & 255) << 8 | b[i * 3 + 2] & 255);
            return im;
        } catch (IOException e) {
            return null;
        }
    }

    /** The game's picture of its leashes, or null. */
    org.openisle.format.ModelArchive.Texture strap() { return square("leash"); }

    /** The numbers of the bodies that effects ask for by name, from the game's own list. */
    private java.util.Map<String, Integer> numbered;
    private Model mesh(String name) {
        if (!name.startsWith("MSH_")) return figure("Data/Spells/Meshes/" + name + ".l3d");
        if (numbered == null) {
            numbered = new java.util.HashMap<>();
            try {
                Path p = find("Data/AllMeshes.h");
                if (p != null) for (String l : new String(Files.readAllBytes(p), java.nio.charset.StandardCharsets.ISO_8859_1).split("\n")) {
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\s*(MSH_\\w+)\\s*=\\s*(\\d+).*").matcher(l.trim());
                    if (m.matches()) numbered.put(m.group(1), Integer.parseInt(m.group(2)));
                }
            } catch (IOException e) { /* then they aren't drawn */ }
        }
        Integer n = numbered.get(name);
        return n == null || models == null ? null : name.startsWith("MSH_S_") ? models.glow(n) : models.model(n);
    }

    private final java.util.Map<String, org.openisle.format.ModelArchive.Texture> squares = new java.util.HashMap<>();
    private org.openisle.format.ModelArchive.Texture square(String name) {
        return squares.computeIfAbsent(name, n -> {
            BufferedImage im = texture(n);
            return im == null || im.getWidth() != 256 ? null : new org.openisle.format.ModelArchive.Texture(256, im.getRGB(0, 0, 256, 256, null, 0, 256));
        });
    }

    /** Someone else's people in a village: its houses and its villagers. */
    private void settle(MapScript m) {
        if (choices.tribe == 0 && !choices.tribes || info == null) return;
        Map<Integer, String> now = new HashMap<>();
        java.util.Random chance = new java.util.Random(choices.seed);
        for (Map.Entry<Integer, String[]> e : m.towns.entrySet()) {
            boolean mine = e.getValue()[0].equals("PLAYER_ONE");
            if (mine && choices.tribe > 0) now.put(e.getKey(), org.openisle.start.Choices.TRIBES[choices.tribe]);
            else if (choices.tribes) now.put(e.getKey(), org.openisle.start.Choices.TRIBES[1 + chance.nextInt(8)]);
        }
        List<Placement> homes = new ArrayList<>();
        for (Placement p : m.placements) if (p.town >= 0 && p.kind == Kind.BUILDING) homes.add(p);
        for (Placement p : m.placements) {
            int town = p.town;
            if (town < 0 && p.kind == Kind.VILLAGER) {
                double near = 250;
                for (Placement h : homes) { double d = Math.hypot(h.x - p.x, h.z - p.z); if (d < near) { near = d; town = h.town; } }
            }
            String t = now.get(town), was = p.key;
            int u = was.indexOf('_');
            if (t == null || u < 0 && !p.command.equals("CREATE_WORSHIP_SITE") || was.startsWith("SPECIAL")) continue;
            p.key = u < 0 ? t : t + was.substring(u);
            if (info.model(p) < 0) p.key = was;    // these people have no such thing
        }
    }

    private org.openisle.format.SkyFiles sky;
    private boolean skied;

    private final Map<String, Model> pins = new HashMap<>();

    Model pin(String name) {
        return pins.computeIfAbsent(name, n -> {
            try {
                Path p = GameFolder.asset(game, "Data/Citadel/icons/" + n + ".l3d");
                return p == null ? null : ModelArchive.readSingle(p);
            } catch (IOException e) {
                return null;
            }
        });
    }

    private BufferedImage paper;

    /** The game's scroll, without the coloured line down each side that marks where to cut it. */
    BufferedImage paper() {
        if (paper != null) return paper;
        try {
            Path p = GameFolder.asset(game, "Data/Textures/ChallengeScroll.raw");
            if (p == null) return null;
            byte[] b = Files.readAllBytes(p);
            if (b.length < 256 * 256 * 3) return null;
            BufferedImage im = new BufferedImage(246, 256, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < 256; y++) for (int x = 0; x < 246; x++) {
                int o = (y * 256 + x + 5) * 3;
                im.setRGB(x, y, (b[o] & 255) << 16 | (b[o + 1] & 255) << 8 | b[o + 2] & 255);
            }
            return paper = im;
        } catch (IOException e) {
            return null;
        }
    }

    // ---- the player's one creature

    /** What it has been taught stays with it, even in another body. */
    private Opinions opinions() {
        if (lessons != null) return lessons;
        lessons = new Opinions();
        Path file = data().resolve("creature-lessons.txt");
        if (chosen != null && !Files.exists(file)) { // before there was only one, each kind had its own
            Path old = data().resolve(chosen.title.toLowerCase() + "-lessons.txt");
            try { if (Files.exists(old)) Files.copy(old, file); } catch (IOException e) { /* it starts afresh */ }
        }
        lessons.keepIn(file);
        return lessons;
    }

    /** Which creature the player has, or null if they are still to choose. */
    synchronized Species chosen() {
        if (remembered) return chosen;
        remembered = true;
        try {
            Path p = data().resolve("creature.txt");
            if (Files.exists(p)) chosen = Species.valueOf(new String(Files.readAllBytes(p), StandardCharsets.UTF_8).trim());
        } catch (IOException | IllegalArgumentException e) { /* ask again */ }
        return chosen;
    }

    /** For a new game: another is to be chosen. What was taught to the last one goes with it once that happens. */
    synchronized void forget() {
        remembered = true;
        chosen = null;
    }

    synchronized void choose(Species s) {
        remembered = true;
        chosen = s;
        try {
            Files.createDirectories(data());
            Files.write(data().resolve("creature.txt"), s.name().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) { /* it is still theirs until the program closes */ }
    }

    /** Makes a creature and puts it on the map. Returns null, with creatureProblem set, if its files are missing. */
    synchronized Creature creature(Scene s, Species k, float x, float z, float tall) { return creature(s, k, x, z, tall, opinions()); }

    private Creature creature(Scene s, Species k, float x, float z, float tall, Opinions mind) {
        try {
            if (!species.containsKey(k)) species.put(k, CreatureFiles.read(k.file, n -> GameFolder.asset(game, n)));
            CreatureFiles f0 = species.get(k);
            if (f0.ink == null) f0.ink = (part, skin) -> k != chosen || tattoos.isEmpty() ? skin : org.openisle.creature.Tattoo.ink(skin, part, k, tattoos, signs());
            if (paths == null || pathsFor != s) { paths = new org.openisle.world.Paths(s); pathsFor = s; }
            float[] spot = paths.near(x, z);
            if (spot == null) return null;
            Creature c = new Creature(k, species.get(k), info, s, paths, models == null ? null : models.model(439), mind, spot[0], spot[1], tall);
            s.creatures.add(c);
            s.instances.add(c.body);
            if (k == chosen && choices.ring) c.band(band());
            return c;
        } catch (IOException e) {
            creatureProblem = k.title + ": " + e.getMessage();
            return null;
        }
    }

    private org.openisle.world.Paths paths;
    private Scene pathsFor;

    /** The same mind in another body, where the old one stood. */
    synchronized Creature swap(Scene s, Species k) {
        Creature old = s.creatures.isEmpty() ? null : s.creatures.get(0);
        if (old != null && old.species == k) return old;
        float[] at = old != null ? new float[] {old.body.x, old.body.z} : home(s);
        if (at == null) return null;
        Creature c = creature(s, k, at[0], at[1], old == null ? START : old.height());
        if (c == null) return null;
        if (old != null) {
            c.recall(old.record());
            s.creatures.remove(old);
            s.creatures.remove(c);
            s.creatures.add(0, c);                 // the player's own is always first
            s.instances.remove(old.body);
            old.body.hidden = true;
        }
        choose(k);
        return c;
    }

    /** Tyke: his kind, then all there is to know of him; or a new one. */
    synchronized Creature young(Scene s, List<String> l, float x, float z) {
        Species k = Species.CHICKEN;
        if (l != null && !l.isEmpty()) try { k = Species.valueOf(l.get(0)); } catch (IllegalArgumentException e) { /* a kind from some later version */ }
        Opinions own = new Opinions();             // a mind of his own, which knows no right from wrong: that is for the older creature to teach
        Creature c = creature(s, k, x, z, 3.6f, own);
        if (c == null) return null;
        c.look(1, 0, 0);                           // a chick, all yellow: the game's script has him start out as good as can be
        if (l != null) {
            List<String> thinks = new ArrayList<>();
            for (String r : l) if (r.startsWith("thinks\t")) thinks.add(r.substring(7));
            if (!thinks.isEmpty()) own.recall(thinks);
            c.recall(l.subList(1, l.size()));
            for (String r : l) if (r.startsWith("name\t")) c.name = r.substring(5);
        }
        if (c.name == null) c.name = "Tyke";
        return c;
    }

    /** Two creatures change bodies: what the player's has learnt goes on in the other, which becomes theirs. */
    synchronized void exchange(Scene s, Creature mine, Creature other) {
        List<String> a = mine.record(), b = other.record();
        other.guest = other.unchosen = false;
        other.minded(a);
        mine.minded(b);
        mine.guest = true;
        s.creatures.remove(other);
        s.creatures.add(0, other);                 // the player's own is always first
        choose(other.species);
        mine.band(null);
        ring(s);
    }

    /** The player's creature wears the Brotherhood's band if they have asked for that. */
    synchronized void ring(Scene s) { if (!s.creatures.isEmpty() && s.creatures.get(0).banded() != choices.ring) s.creatures.get(0).band(choices.ring ? band() : null); }

    /** How tall a new creature is, in metres. */
    static final float START = 3.5f;

    // ---- quests

    private ScriptArchive quests;
    private boolean looked;

    synchronized ScriptArchive quests() {
        if (looked) return quests;
        looked = true;
        try {
            Path p = GameFolder.asset(game, "Scripts/CreatureIsles/Challenge.chl");
            if (p != null) quests = ScriptArchive.read(p);
        } catch (IOException e) {
            problem = e.getMessage();
        }
        return quests;
    }

    private org.openisle.format.Viewpoints viewpoints;

    synchronized float[] viewpoint(int n) { return viewpoints().get(n); }
    org.openisle.format.Viewpoints.Track track(int n) { return viewpoints().track(n); }

    /** A loose model, movement or lesson among the game's files; null if missing or damaged. */
    Model figure(String file) {
        try { Path p = find(file); return p == null ? null : ModelArchive.readSingle(p); } catch (IOException e) { return null; }
    }
    AnimationArchive.Clip movement(String file) {
        try { Path p = find(file); return p == null ? null : AnimationArchive.single(p); } catch (IOException e) { return null; }
    }
    org.openisle.format.HandDemo lesson(String name) {
        try { Path p = find("Data/HandDemo/" + name + ".hnd"); return p == null ? null : org.openisle.format.HandDemo.read(p); } catch (IOException e) { return null; }
    }

    private synchronized org.openisle.format.Viewpoints viewpoints() {
        if (viewpoints == null) {
            viewpoints = new org.openisle.format.Viewpoints();
            try {
                Path p = GameFolder.asset(game, "Data/camera.edt");
                if (p != null) viewpoints = org.openisle.format.Viewpoints.read(p);
            } catch (IOException e) { /* scenes stay where they are */ }
        }
        return viewpoints;
    }

    Model body(Placement p) { return models == null || info == null ? null : models.model(info.model(p)); }
    ObjectInfo info() { return info; }
    Model model(int id) { return models == null ? null : models.model(id); }

    /** A numbered rock or carving that wasn't on the map; null if it has no body. */
    Instance rock(Scene s, int type, float x, float z, float yaw) {
        Placement q = new Placement(Kind.OBJECT, "CREATE_MOBILE_STATIC", "", x, z);
        q.type = type;
        q.yaw = yaw;
        Model m = models == null ? null : models.model(info.model(q));
        if (m == null) return null;
        Instance i = new Instance(m, q, s.terrain.heightAt(x, z), s.terrain.lightAt(x, z));
        i.scripted = true;
        s.instances.add(i);
        return i;
    }

    /** Someone who wasn't on the map; null if there is no body for them. */
    Instance person(Scene s, String key, float x, float z) { return person(s, key, x, z, 25); }

    Instance person(Scene s, String key, float x, float z, float age) {
        Placement q = new Placement(Kind.VILLAGER, "CREATE_VILLAGER_POS", key, x, z);
        q.age = age;
        Model m = models == null ? null : models.model(info.model(q));
        if (m == null || s.life == null) return null;
        Instance i = new Instance(m, q, s.terrain.heightAt(x, z), s.terrain.lightAt(x, z));
        s.instances.add(i);
        return i;
    }

    /** The player's hand, or null if its files are missing. */
    synchronized Hand hand() {
        try {
            return new Hand(CreatureFiles.readHand(n -> GameFolder.asset(game, n)));
        } catch (IOException e) {
            return null;
        }
    }

    /** By the player's temple, or failing that the first town; null if the map has neither. */
    private static float[] home(Scene s) {
        if (s.temple != null) return new float[] {s.temple.x + s.temple.model.base + 14, s.temple.z};
        for (String c : new String[] {"CREATE_TOWN_CENTRE", "CREATE_ABODE"}) {
            for (Placement q : s.placements) if (q.command.equals(c)) return new float[] {q.x + 22, q.z};
        }
        return null;
    }

    private void addCreature(Scene s) {
        float[] at = home(s);
        if (chosen() != null && at != null) creature(s, chosen, at[0], at[1], START);
    }
}
