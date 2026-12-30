package org.openisle.creature;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What a creature has been taught, from -1 (bad) to 1 (good), for doing a thing to a kind of target. A lesson
 * about one kind also counts, more weakly, for its group: learning that sheep are good to eat says something
 * about other animals. A plain table for now; the original grew decision trees.
 */
public final class Opinions {
    private static final float GROUP = 0.4f;
    private final Map<String, Float> table = new TreeMap<>();
    private Path file;
    private boolean changed;

    /** Remembers lessons in this file from now on, starting with what is already there. */
    public void keepIn(Path file) {
        this.file = file;
        if (!Files.isRegularFile(file)) return;
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                int t = line.lastIndexOf('\t');
                if (t <= 0) continue;
                float v = Float.parseFloat(line.substring(t + 1));
                if (v >= -1 && v <= 1) table.put(line.substring(0, t), v);
            }
        } catch (IOException | NumberFormatException e) { /* start afresh */ }
    }

    public void save() {
        if (!changed || file == null) return;
        List<String> out = new ArrayList<>();
        table.forEach((k, v) -> out.add(k + "\t" + v));
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, out, StandardCharsets.UTF_8);
            changed = false;
        } catch (IOException e) { /* the lessons still hold until the program closes */ }
    }

    public List<String> record() {
        List<String> out = new ArrayList<>();
        table.forEach((k, v) -> out.add(k + "\t" + v));
        return out;
    }

    /** Replaces everything it knows. */
    public void recall(List<String> lines) {
        table.clear();
        for (String s : lines) {
            int t = s.lastIndexOf('\t');
            if (t > 0) table.put(s.substring(0, t), Math.max(-1, Math.min(1, Float.parseFloat(s.substring(t + 1)))));
        }
        changed = true;
        save();
    }

    /** What it has come to like doing, for actions that start like this: the things, not the actions. */
    public List<String> likes(String action, int most) {
        List<Map.Entry<String, Float>> l = new ArrayList<>(table.entrySet());
        l.removeIf(e -> !e.getKey().startsWith(action) || e.getValue() < 0.15f);
        l.sort((a, b) -> Float.compare(b.getValue(), a.getValue()));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(most, l.size()); i++) out.add(l.get(i).getKey().replaceFirst("^[^|]*\\|", ""));
        return out;
    }

    public void forget() { table.clear(); changed = true; save(); }

    private static String key(String action, String what) { return action + "|" + what; }

    void learn(String action, String kind, String group, float amount) {
        nudge(key(action, kind), amount);
        if (!group.isEmpty() && !group.equals(kind)) nudge(key(action, group), amount * GROUP);
        changed = true;
    }

    /** The closer an opinion is to certain, the less one more lesson moves it. */
    private void nudge(String k, float amount) {
        float v = table.getOrDefault(k, 0f), room = amount > 0 ? 1 - v : 1 + v;
        table.put(k, Math.max(-1, Math.min(1, v + amount * Math.min(1, room))));
    }

    public float of(String action, String kind, String group) {
        float v = table.getOrDefault(key(action, kind), 0f);
        return group.isEmpty() || group.equals(kind) ? v : Math.max(-1, Math.min(1, v + 0.5f * table.getOrDefault(key(action, group), 0f)));
    }

    /** The firmest opinions, in words. */
    public List<String> strongest(int most) {
        List<Map.Entry<String, Float>> l = new ArrayList<>(table.entrySet());
        l.removeIf(e -> Math.abs(e.getValue()) < 0.08f);
        l.sort((a, b) -> Float.compare(Math.abs(b.getValue()), Math.abs(a.getValue())));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(most, l.size()); i++) {
            String[] k = l.get(i).getKey().split("\\|", 2);
            out.add(String.format("%s  %+d%%", words(k[0], k[1]), Math.round(l.get(i).getValue() * 100)));
        }
        return out;
    }

    static String words(String action, String what) {
        switch (action) {
            case "EatAlive": case "EatFromTree": return "eating " + what;
            case "Q9Poo": return "pooing " + what;
            case "SleepOnTheSpot": return "sleeping " + what;
            case "ExamineByLooking": return "looking at " + what;
            case "GiveFoodFromFieldToStoragePit": return "bringing grain to the store";
            case "GiveWoodFromTreeToStoragePit": return "bringing wood to the store";
            case "Stroke": return "stroking " + what;
            case "Stomp": return "stamping on " + what;
            case "Destroy": return "smashing " + what;
            case "Hurl": case "ThrowAround": return "throwing " + what;
            case "KickTree": return "kicking trees";
            case "ShowImpressiveAnimation": return "showing off";
            case "DanceWithVillagers": case "DanceOnYourOwnByTheSea": return "dancing";
            case "ExamineByPickingUp": return "picking up " + what;
            case "LookOutToSea": return "gazing out to sea";
            default: return action.startsWith("Drink") ? "drinking" : action + " " + what;
        }
    }
}
