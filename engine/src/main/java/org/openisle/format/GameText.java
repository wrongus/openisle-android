package org.openisle.format;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The game's own words, read from InfoScript2.txt while running, so none of them are in this program. */
public final class GameText {
    private static final Pattern LINE = Pattern.compile("ADD_TEXT\\([^,]*,\\s*HELP_TEXT_NARRATOR_(\\w+).*?\"HELP_TEXT_(\\w+)\"\\s*,\\s*\"(.*)\"\\s*\\)");
    private final Map<String, String> lines = new LinkedHashMap<>(), speakers = new java.util.HashMap<>();
    private final Map<Integer, String> numbers = new java.util.HashMap<>();
    /** Names of challenge source files in the script archive, by the land they were compiled under; 9 = Creature Isle. */
    private final Map<Integer, Set<String>> sources = new LinkedHashMap<>();

    /** Either file may be null or missing: names are then made from the keys, and no challenges are listed. */
    public static GameText read(Path text, Path challenges, Path numbers) {
        GameText t = new GameText();
        try {
            if (text != null) {
                byte[] b = Files.readAllBytes(text);
                Charset c = b.length > 1 && b[0] == -1 && b[1] == -2 ? StandardCharsets.UTF_16LE : b.length > 1 && b[1] == 0 ? StandardCharsets.UTF_16LE : StandardCharsets.ISO_8859_1;
                for (String s : new String(b, c).split("\\r?\\n")) {
                    Matcher m = LINE.matcher(s);
                    if (!m.find()) continue;
                    t.lines.put(m.group(2), clean(m.group(3)));
                    t.speakers.put(m.group(2), m.group(1));
                }
            }
            if (numbers != null) for (String s : new String(Files.readAllBytes(numbers), StandardCharsets.ISO_8859_1).split("\\r?\\n")) {
                String[] f = s.trim().split("\\s+");
                if (f.length == 2 && f[0].startsWith("HELP_TEXT_") && !f[0].startsWith("HELP_TEXT_NARRATOR_") && f[1].matches("\\d{1,6}")) t.numbers.put(Integer.parseInt(f[1]), f[0].substring(10));
            }
            if (challenges != null) t.sources(Files.readAllBytes(challenges));
        } catch (IOException e) { /* carry on with what there is */ }
        return t;
    }

    /** Drops codes for button pictures ($m2) and gestures ($g1), and turns written \n into real ones. */
    private static String clean(String s) { return s.replaceAll("\\s*\\$[mg]\\d+", "").replace("\\n", "\n").trim(); }

    /** The archive keeps "Name.txt" beside every compiled script, one land after another. */
    private void sources(byte[] b) {
        int land = 0;
        Matcher m = Pattern.compile("([A-Za-z0-9_]{3,40})\\.txt\0").matcher(new String(b, StandardCharsets.ISO_8859_1));
        Set<String> seen = new LinkedHashSet<>();
        while (m.find()) {
            String s = m.group(1);
            if (!seen.add(s)) continue;
            if (s.matches("SetupLand\\d")) land = s.charAt(9) - '0';
            if (s.equals("CreatureActions")) land = 9;
            sources.computeIfAbsent(land, k -> new LinkedHashSet<>()).add(plain(s.replaceAll("(?<=[a-z])(?=[A-Z])", " ")));
        }
    }

    private static String plain(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("^the ?", "").replaceAll("'s\\b", "").replaceAll("[^a-z0-9]", "");
    }

    /** Titles of the challenges we can tie to a land, 1 to 5, or 9 for Creature Isle. */
    public List<String> challenges(int land) {
        if (land == 9) return numbered("CREATURE_ISLE_TITLE");
        List<String> out = new ArrayList<>();
        Set<String> here = sources.get(land);
        if (here == null) return out;
        for (String title : numbered("TITLE")) {
            String p = plain(title);
            boolean match = false;
            for (String s : here) match |= s.equals(p) || p.length() > 5 && s.contains(p);
            if (match && !out.contains(title)) out.add(title);
        }
        return out;
    }

    /** Who says the text with this number, what, and its name: {"Good Spirit", "...", "LOST_BROTHER_05"}. */
    public String[] said(int number) {
        return said(numbers.get(number));
    }

    /** The same, by its name. */
    public String[] said(String key) {
        if (key == null || !lines.containsKey(key)) return new String[] {"", "", ""};
        String who = speakers.get(key);
        if (who == null || who.equals("NONE") || who.equals("DEFAULT")) return new String[] {"", lines.get(key), key};
        StringBuilder b = new StringBuilder();
        for (String w : who.toLowerCase(Locale.ROOT).split("_")) b.append(b.length() == 0 ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return new String[] {b.toString(), lines.get(key), key};
    }

    /** The number of a text, by its name; 0 if it has none. */
    public int number(String key) { for (Map.Entry<Integer, String> e : numbers.entrySet()) if (e.getValue().equals(key)) return e.getKey(); return 0; }

    public boolean has(String key) { return lines.containsKey(key); }

    /** The words for HELP_TEXT_key. $I and $s stand for args, in order. */
    public String get(String key, Object... args) {
        String s = lines.get(key);
        if (s == null) {                           // no text file: something readable made from the key
            String k = key.replaceFirst("_TITLE$", "").replaceFirst("^(ROOM|DIALOG|TOOLTIP)_", "").replace('_', ' ').toLowerCase(Locale.ROOT);
            s = Character.toUpperCase(k.charAt(0)) + k.substring(1);
            for (int i = 0; i < args.length; i++) s += " $s";
        }
        for (Object a : args) s = s.replaceFirst("\\$[Is]", Matcher.quoteReplacement(String.valueOf(a)));
        return s;
    }

    /** All texts called start_01, start_02 and so on. */
    public List<String> numbered(String start) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> e : lines.entrySet()) if (e.getKey().matches(Pattern.quote(start) + "_\\d+") && !e.getValue().isEmpty()) out.add(e.getValue());
        return out;
    }
}
