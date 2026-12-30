package org.openisle.app;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.openisle.creature.Creature;
import org.openisle.format.MapScript.Kind;
import org.openisle.render.Camera;
import org.openisle.script.Journal;
import org.openisle.temple.Temple.Slot;
import org.openisle.world.Scene;
import org.openisle.world.Scene.Instance;
import org.openisle.world.Terrain;

/**
 * Our own saved games: one small folder each, with a picture and a plain text file. They live beside the
 * creatures' lessons, never in the game folder, and are not the original game's format.
 */
final class SaveGames {
    private static final String HEAD = "openisle save 1";
    private final java.util.function.Supplier<Path> root; // whose they are can change

    SaveGames(java.util.function.Supplier<Path> root) { this.root = root; }

    /** What was in a file, ready to put back once its map is loaded. */
    static final class Saved {
        final List<String[]> challenges = new ArrayList<>();
        final List<String> done = new ArrayList<>();
        String species;                            // null in saves from when there were three
        String title = "", edition = "", map = "";
        float goodness;
        String[] leash;
        float[] camera;
        final List<String[]> tally = new ArrayList<>();
        final List<String[]> village = new ArrayList<>();
        final Map<String, Float> gates = new LinkedHashMap<>(); // the quest for the three stones
        final List<String> tyke = new ArrayList<>();
        String[] began;                            // the start menu's choices, or null in older saves
        final List<String[]> things = new ArrayList<>(), litter = new ArrayList<>();
        final Map<String, List<String>> creatures = new LinkedHashMap<>(), opinions = new LinkedHashMap<>();
    }

    private Path folder(int n) { return root.get().resolve("saves").resolve(String.format("%02d", n)); }

    /** The game saved last, or -1. */
    int latest() {
        int best = -1;
        long when = 0;
        for (int n = 0; n < 100; n++) {
            java.io.File f = folder(n).resolve("save.txt").toFile();
            if (f.isFile() && f.lastModified() > when) { when = f.lastModified(); best = n; }
        }
        return best;
    }

    Slot slot(int n) {
        Path f = folder(n).resolve("save.txt");
        if (!Files.isRegularFile(f)) return null;
        Slot s = new Slot();
        try {
            s.title = read(n).title;
            Path p = folder(n).resolve("picture.png");
            if (Files.isRegularFile(p)) s.picture = ImageIO.read(p.toFile());
        } catch (IOException e) {
            s.title = "(" + e.getMessage() + ")";
        }
        return s;
    }

    void save(int n, String title, GameFolder.GameMap map, Scene s, Camera c, float goodness, BufferedImage picture, Journal journal, List<String> done, org.openisle.start.Choices c0, Map<String, Float> gates) throws IOException {
        List<String> l = new ArrayList<>();
        l.add(HEAD);
        l.add("title\t" + title.replaceAll("\\s+", " ").trim());
        l.add("map\t" + map.edition + "\t" + map.name);
        l.add(String.join("\t", "camera", "" + c.x, "" + c.y, "" + c.z, "" + c.yaw, "" + c.pitch));
        l.add("goodness\t" + goodness);
        l.add(String.join("\t", "began", "" + c0.isle, "" + c0.hard, "" + c0.tribes, "" + c0.spells, "" + c0.begin, "" + c0.tribe, "" + c0.seed, "" + c0.tyke));
        for (int i = 0; i < s.instances.size(); i++) {
            Instance t = s.instances.get(i);
            if (t.placement.kind == Kind.CREATURE || (t.scripted || t.placement.kind == Kind.ANIMAL) && i >= s.scripted) continue; // miracles and temples bring their own birds and beasts
            boolean gone = t.hidden && (s.villages == null || !s.villages.indoors(t)) || s.life != null && s.life.dying(t);
            if (i >= s.scripted) {
                if (t.placement.kind == Kind.VILLAGER) { if (!gone) l.add(String.join("\t", "person", t.placement.key, "" + t.x, "" + t.z, "" + (s.villages == null ? 25 : s.villages.age(t)))); }
                else if (!gone) l.add(String.join("\t", "litter", "" + t.x, "" + t.z, "" + t.scale));
            } else if (gone || t.x != t.placement.x || t.z != t.placement.z) {
                l.add(String.join("\t", "thing", "" + i, "" + t.x, "" + t.y, "" + t.z, "" + t.yaw, gone ? "gone" : "here"));
            }
        }
        if (s.villages != null) {
            l.addAll(s.villages.record());
            for (int i = 0; i < s.scripted; i++) if (s.instances.get(i).placement.kind == Kind.VILLAGER && !s.instances.get(i).hidden) l.add("age\t" + i + "\t" + s.villages.age(s.instances.get(i)));
        }
        if (s.miracles != null) l.addAll(s.miracles.record());
        l.addAll(s.tally.record());
        if (s.leash != null) l.addAll(s.leash.record());
        if (!s.creatures.isEmpty()) l.add("chosen\t" + s.creatures.get(0).species.name());
        if (gates != null) for (Map.Entry<String, Float> g : gates.entrySet()) l.add("gates\t" + g.getKey() + "\t" + g.getValue());
        for (String d : done) l.add("done\t" + d);
        for (Journal.Entry e : journal.entries) {
            l.add(String.join("\t", "challenge", "" + e.id, "" + e.success, "" + e.alignment, e.title.replaceAll("\\s+", " "), e.reminder.replaceAll("\\s+", " ")));
            if (e.picture != null) {
                Files.createDirectories(folder(n));
                ImageIO.write(e.picture, "png", folder(n).resolve("challenge-" + e.id + ".png").toFile());
            }
        }
        for (int i = 0; i < s.scripted; i++) if (s.instances.get(i).health < 1 && !s.instances.get(i).hidden) l.add("health\t" + i + "\t" + s.instances.get(i).health);
        for (Creature k : s.creatures) {
            if (k.guest || k.master != null) continue;
            for (String r : k.record()) l.add("creature\t" + k.species.name() + "\t" + r);
            for (String r : k.opinions.record()) l.add("opinion\t" + k.species.name() + "\t" + r);
            l.add("opinion\t" + k.species.name() + "\t");
        }
        for (String r : young(s)) l.add("tyke\t" + r);
        Path dir = folder(n), part = dir.resolve("save.part");
        Files.createDirectories(dir);
        if (picture != null) ImageIO.write(picture, "png", dir.resolve("picture.png").toFile());
        Files.write(part, l, StandardCharsets.UTF_8); // finish writing before it counts as a save
        Files.move(part, dir.resolve("save.txt"), StandardCopyOption.REPLACE_EXISTING);
    }

    /** Tyke, out or in his egg: which, then his kind, then the rest of him; empty if there is none. */
    static List<String> young(Scene s) {
        List<String> l = new ArrayList<>();
        for (Creature k : s.creatures) if (k.master != null) {
            l.add("out");
            l.add(k.species.name());
            l.addAll(k.record());
            if (k.name != null) l.add("name\t" + k.name);
            for (String r : k.opinions.record()) l.add("thinks\t" + r);
            l.add("thinks\t");
            return l;
        }
        if (s.tucked != null) { l.add("in"); l.addAll(s.tucked); }
        return l;
    }

    Saved read(int n) throws IOException {
        List<String> lines = Files.readAllLines(folder(n).resolve("save.txt"), StandardCharsets.UTF_8);
        if (lines.isEmpty() || !lines.get(0).equals(HEAD)) throw new IOException("not a saved game I can read");
        Saved s = new Saved();
        List<String[]> later = new ArrayList<>();
        try {
            for (String line : lines.subList(1, lines.size())) {
                String[] f = line.split("\t", -1);
                switch (f[0]) {
                    case "title": s.title = f[1]; break;
                    case "map": s.edition = f[1]; s.map = f[2]; break;
                    case "goodness": s.goodness = Float.parseFloat(f[1]); break;
                    case "camera":
                        s.camera = new float[5];
                        for (int i = 0; i < 5; i++) s.camera[i] = Float.parseFloat(f[i + 1]);
                        break;
                    case "began": s.began = f; break;
                    case "thing": s.things.add(f); break;
                    case "litter": case "person": s.litter.add(f); break;
                    case "health": s.things.add(f); break;
                    case "chosen": s.species = f[1]; break;
                    case "hour": case "village": case "house": case "totem": case "shrine": s.village.add(f); break;
                    case "larder": case "heap": case "age": case "dispenser": case "seed": case "lasting": case "tree": later.add(f); break;
                    case "tally": case "tallied": case "past": s.tally.add(f); break;
                    case "leash": s.leash = f; break;
                    case "gates": s.gates.put(f[1], Float.parseFloat(f[2])); break;
                    case "done": s.done.add(f[1]); break;
                    case "tyke": s.tyke.add(line.substring(5)); break;
                    case "challenge": s.challenges.add(f); break;
                    case "creature": case "opinion": {
                        List<String> l = (f[0].equals("creature") ? s.creatures : s.opinions).computeIfAbsent(f[1], k -> new ArrayList<>());
                        String rest = line.split("\t", 3)[2];
                        if (!rest.isEmpty()) l.add(rest);
                        break;
                    }
                    default: break;                // from a later version
                }
            }
        } catch (RuntimeException e) {
            throw new IOException("the saved game is damaged", e);
        }
        s.village.addAll(later);
        return s;
    }

    /** Puts everything back where it was, on a freshly loaded copy of the same map. */
    static void restore(Saved v, Scene s) throws IOException {
        try {
            for (String[] f : v.things) {
                int i = Integer.parseInt(f[1]);
                if (i < 0 || i >= s.scripted) continue;
                Instance t = s.instances.get(i);
                if (f[0].equals("health")) {
                    t.health = Float.parseFloat(f[2]);
                    if (t.placement.kind == Kind.BUILDING) { t.lean((1 - t.health) * 0.1f); t.y -= (1 - t.health) * t.model.height * t.scale * 0.2f; }
                    continue;
                }
                t.x = Float.parseFloat(f[2]);
                t.y = Float.parseFloat(f[3]);
                t.z = Float.parseFloat(f[4]);
                t.yaw = Float.parseFloat(f[5]);
                t.hidden = f[6].equals("gone");
                boolean lands = t.placement.kind == Kind.VILLAGER || t.placement.kind == Kind.ANIMAL && t.placement.type < 11;
                if (lands) t.y = Math.max(Terrain.SEA, s.terrain.heightAt(t.x, t.z)); // may have been in the air or in the hand
                if (s.life != null) s.life.moved(t); else t.place();
            }
            if (s.villages != null) for (String[] f : v.village) {
                if (f[0].equals("age")) { int i = Integer.parseInt(f[1]); if (i >= 0 && i < s.scripted) s.villages.age(s.instances.get(i), Float.parseFloat(f[2])); }
                else if (f[0].equals("dispenser") || f[0].equals("seed") || f[0].equals("lasting") || f[0].equals("tree")) { if (s.miracles != null) s.miracles.recall(f); }
                else s.villages.recall(f);
            }
            for (Creature c : s.creatures) {
                List<String> r = v.creatures.get(c.species.name()), o = v.opinions.get(c.species.name());
                if (r != null) c.recall(r);
                if (o != null) c.opinions.recall(o);
            }
            s.tally.recall(v.tally);
            if (v.leash != null && s.leash != null) s.leash.recall(v.leash);
            if (!s.creatures.isEmpty()) for (String[] f : v.litter) if (f[0].equals("litter")) s.creatures.get(0).drop(Float.parseFloat(f[1]), Float.parseFloat(f[2]), Float.parseFloat(f[3]));
        } catch (RuntimeException e) {
            throw new IOException("the saved game is damaged", e);
        }
    }

    /** The Challenge Room as it was. */
    Journal journal(int n, Saved v) throws IOException {
        Journal j = new Journal();
        try {
            for (String[] f : v.challenges) {
                Journal.Entry e = j.entry(Integer.parseInt(f[1]));
                e.success = Float.parseFloat(f[2]);
                e.alignment = Float.parseFloat(f[3]);
                e.title = f[4];
                e.reminder = f[5];
                Path p = folder(n).resolve("challenge-" + e.id + ".png");
                if (Files.isRegularFile(p)) e.picture = ImageIO.read(p.toFile());
            }
        } catch (RuntimeException e) {
            throw new IOException("the saved game is damaged", e);
        }
        return j;
    }

    void delete(int n) throws IOException {
        if (Files.isDirectory(folder(n))) try (java.nio.file.DirectoryStream<Path> d = Files.newDirectoryStream(folder(n), "challenge-*.png")) {
            for (Path p : d) Files.delete(p);
        }
        for (String f : new String[] {"save.txt", "picture.png", "save.part"}) Files.deleteIfExists(folder(n).resolve(f));
        Files.deleteIfExists(folder(n));
    }
}
