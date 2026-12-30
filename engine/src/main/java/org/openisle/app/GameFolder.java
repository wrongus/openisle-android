package org.openisle.app;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.prefs.Preferences;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.openisle.format.MapScript;

/** Finds the player's own installed copy of the game. Read-only: nothing is ever written there. */
final class GameFolder {
    private static final String KEY = "gameFolder";
    private GameFolder() {}

    static boolean valid(Path p) { return p != null && Files.isDirectory(p.resolve("Data").resolve("Landscape")); }

    static Path find() {
        List<String> tries = new ArrayList<>();
        String home = System.getProperty("user.home");
        try { tries.add(Preferences.userRoot().node("openisle").get(KEY, "")); } catch (RuntimeException e) { /* no saved settings */ }
        tries.add(home + "/Documents/Black & White");
        tries.add(home + "/OneDrive/Documents/Black & White");
        for (String base : new String[] {"C:/Program Files (x86)/", "C:/Program Files/"}) {
            tries.add(base + "Lionhead Studios Ltd/Black & White");
            tries.add(base + "Lionhead Studios/Black & White");
        }
        for (String s : tries) if (!s.isEmpty() && valid(Paths.get(s))) return Paths.get(s);
        return null;
    }

    static void remember(Path p) {
        try { Preferences.userRoot().node("openisle").put(KEY, p.toString()); } catch (RuntimeException e) { /* not important */ }
    }

    /** A playable map: a script plus its landscape, or a bare landscape no script uses. */
    static final class GameMap {
        final String edition, name;
        final Path script, landscape;

        GameMap(String edition, String name, Path script, Path landscape) {
            this.edition = edition;
            this.name = name;
            this.script = script;
            this.landscape = landscape;
        }
    }

    /**
     * Ultimate is the master version: its maps come first and replace the ones they are based on. What it
     * leaves to the rest of the package (tutorial land, multiplayer maps) follows. Without Ultimate, the
     * original game and Creature Isle are listed in full.
     */
    static List<GameMap> maps(Path game) throws IOException {
        List<GameMap> out = new ArrayList<>();
        boolean ultimate = Files.isDirectory(game.resolve("Ultimate/Scripts"));
        String[][] editions = ultimate ? new String[][] {{"Ultimate", "Ultimate"}, {"More from the original game", ""}}
                : new String[][] {{"Black & White", ""}, {"Creature Isle", "CreatureIsle"}};
        Set<String> replaced = new HashSet<>();
        for (String[] e : editions) {
            Path root = e[1].isEmpty() ? game : game.resolve(e[1]);
            if (!Files.isDirectory(root)) continue;
            Set<Path> used = new HashSet<>();
            for (String dir : new String[] {"Scripts", "Scripts/Playgrounds", "Scripts/CreatureIsles"}) {
                for (Path script : files(root.resolve(dir), ".txt", 1)) {
                    String land = MapScript.read(script).landscape;
                    if (land == null) continue;
                    // Scripts name files relative to either the edition's folder or the main game's.
                    Path p = resolve(root, land);
                    if (p == null) p = resolve(game, land);
                    if (p == null) continue;       // leftover developer scripts point at files that never shipped
                    used.add(p);
                    String name = stem(script);
                    if (ultimate && e[1].isEmpty() && replaced.contains(name)) continue;
                    if (name.startsWith("UltimateLand")) replaced.add(name.substring("Ultimate".length()));
                    out.add(new GameMap(e[0], name, script, p));
                }
            }
            for (String dir : new String[] {"Data/Landscape", "Scripts/Landscape"}) {
                for (Path p : files(root.resolve(dir), ".lnd", 3)) {
                    if (!used.contains(p)) out.add(new GameMap(e[0], stem(p) + " (land only)", null, p));
                }
            }
        }
        // Main story lands first, then Hard Mode and the rest. The sort keeps each menu together.
        out.sort(Comparator.comparingInt(m -> (m.edition.startsWith("More") || m.edition.startsWith("Creature") ? 10 : 0)
                + (m.name.contains("land only") ? 3 : m.name.startsWith("FailSafe") ? 2 : m.name.startsWith("Hard") ? 1 : 0)));
        return out;
    }

    /** Finds a data file the way Ultimate does: its own folder first, then the rest of the package. Null if missing. */
    static Path asset(Path game, String name) throws IOException {
        for (String e : new String[] {"Ultimate", "CreatureIsle", "."}) {
            Path root = game.resolve(e).normalize();
            Path p = Files.isDirectory(root) ? resolve(root, name) : null;
            if (p != null) return p;
        }
        return null;
    }

    private static String stem(Path p) { return p.getFileName().toString().replaceAll("\\.[^.]*$", ""); }

    private static List<Path> files(Path dir, String ext, int depth) throws IOException {
        if (!Files.isDirectory(dir)) return Collections.emptyList();
        try (Stream<Path> s = Files.walk(dir, depth)) {
            return s.filter(f -> f.toString().toLowerCase().endsWith(ext)).sorted().collect(Collectors.toList());
        }
    }

    /** Finds a script-style path under root, ignoring letter case. Never leaves root. */
    private static Path resolve(Path root, String name) throws IOException {
        Path p = root;
        for (String part : name.split("[\\\\/]+")) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..") || part.contains(":") || !Files.isDirectory(p)) return null;
            Path next = null;
            try (DirectoryStream<Path> d = Files.newDirectoryStream(p)) {
                for (Path c : d) if (c.getFileName().toString().equalsIgnoreCase(part)) next = c;
            }
            if (next == null) return null;
            p = next;
        }
        return Files.isRegularFile(p) ? p : null;
    }
}
