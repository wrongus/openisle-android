package org.openisle.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** Everyone who plays here. The first keeps their things where they always were; each other has a folder of their own. */
final class Players {
    static final class Player {
        final String folder;                       // "" for the first
        String name, creature = "";
        int symbol = -1;                           // -1 = the one the game's own files hold
        final List<String> tattoos = new ArrayList<>();
        Player(String folder, String name) { this.folder = folder; this.name = name; }
        Path home() { return folder.isEmpty() ? Library.root() : Library.root().resolve("players").resolve(folder); }
    }

    final List<Player> all = new ArrayList<>();
    Player now;

    Players() {
        String last = null;
        try {
            Path p = Library.root().resolve("players").resolve("last.txt");
            if (Files.isRegularFile(p)) last = new String(Files.readAllBytes(p), StandardCharsets.UTF_8).trim();
        } catch (IOException e) { /* the first of them, then */ }
        if (!Files.exists(Library.root().resolve("players").resolve("first-gone.txt"))) all.add(read(new Player("", System.getProperty("user.name", "Player"))));
        java.io.File[] f = Library.root().resolve("players").toFile().listFiles(java.io.File::isDirectory);
        if (f != null) { java.util.Arrays.sort(f); for (java.io.File d : f) all.add(read(new Player(d.getName(), d.getName()))); }
        if (all.isEmpty()) all.add(read(new Player("", System.getProperty("user.name", "Player"))));
        now = all.get(0);
        for (Player p : all) if (p.folder.equals(last)) now = p;
        Library.home = now.home();
    }

    private static Player read(Player p) {
        try {
            Path f = p.home().resolve("player.txt");
            if (Files.isRegularFile(f)) for (String l : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                int i = l.indexOf('=');
                String v = l.substring(i + 1);
                if (l.startsWith("name=") && !v.isEmpty()) p.name = v;
                else if (l.startsWith("symbol=")) p.symbol = Math.max(-1, Math.min(15, Integer.parseInt(v)));
                else if (l.startsWith("creature=")) p.creature = v;
                else if (l.startsWith("tattoo=")) p.tattoos.add(v);
            }
        } catch (IOException | RuntimeException e) { /* what could be read */ }
        return p;
    }

    void keep(Player p) {
        List<String> l = new ArrayList<>();
        l.add("name=" + p.name);
        l.add("symbol=" + p.symbol);
        l.add("creature=" + p.creature);
        for (String t : p.tattoos) l.add("tattoo=" + t);
        try {
            Files.createDirectories(p.home());
            Files.write(p.home().resolve("player.txt"), l, StandardCharsets.UTF_8);
        } catch (IOException e) { /* until the program closes */ }
    }

    void choose(Player p) {
        now = p;
        Library.home = p.home();
        try {
            Path d = Library.root().resolve("players");
            Files.createDirectories(d);
            Files.write(d.resolve("last.txt"), p.folder.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) { /* asked again next time */ }
    }

    /** Null if the name can't be used. */
    Player add(String name, int symbol) {
        String folder = name.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
        if (folder.isEmpty() || folder.length() > 40 || folder.toLowerCase().matches("con|prn|aux|nul|com\\d|lpt\\d")) return null; // Windows keeps these for itself
        Player p = new Player(folder, name.trim());
        p.symbol = symbol;
        try {                                      // how loud, which keys and so on begin as they were
            Files.createDirectories(p.home());
            Path s = Library.data().resolve("settings.txt");
            if (Files.isRegularFile(s)) Files.copy(s, p.home().resolve("settings.txt"));
        } catch (IOException e) { if (!Files.isDirectory(p.home())) return null; }
        keep(p);
        all.add(p);
        return p;
    }

    boolean known(String name) {
        String folder = name.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
        for (Player p : all) if (p.name.equalsIgnoreCase(name.trim()) || p.folder.equalsIgnoreCase(folder)) return true;
        return false;
    }

    /** Takes away this player and everything they saved. Only files this program makes are touched. */
    void remove(Player p) throws IOException {
        if (all.size() < 2) return;
        SaveGames s = new SaveGames(p::home);
        for (int n = 0; n < 100; n++) s.delete(n);
        for (String f : new String[] {"player.txt", "settings.txt", "creature.txt", "creature-lessons.txt"}) Files.deleteIfExists(p.home().resolve(f));
        if (p.folder.isEmpty()) {
            Files.createDirectories(Library.root().resolve("players"));
            Files.write(Library.root().resolve("players").resolve("first-gone.txt"), new byte[0]);
        } else {
            Files.deleteIfExists(p.home().resolve("saves"));
            try { Files.deleteIfExists(p.home()); } catch (IOException e) { /* they kept something of their own in it */ }
        }
        all.remove(p);
        if (now == p) choose(all.get(0));
    }
}
