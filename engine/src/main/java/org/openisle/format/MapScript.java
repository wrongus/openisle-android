package org.openisle.format;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Reader for map scripts: text files of NAME(arg, "arg", ...) lines that place things on a landscape. */
public final class MapScript {
    public enum Kind { TREE, BUILDING, PLANNED, VILLAGER, ANIMAL, CREATURE, OBJECT }

    /** Something the script puts on the land. */
    public static final class Placement {
        public final Kind kind;
        public final String command;
        public String key;           // key = the object's name in the script, or ""
        public final float x, z;
        public int type = -1;
        /** The village it belongs to, or -1. */
        public int town = -1;
        public String owner = "";                  // PLAYER_ONE and so on, or ""
        /** For people: their age, and where they live. For buildings: what is stored there. */
        public float age = 25, food, wood;
        public float[] home;
        public float yaw, tiltX, tiltZ, lift, scale = 1;

        public Placement(Kind kind, String command, String key, float x, float z) {
            this.kind = kind;
            this.command = command;
            this.key = key;
            this.x = x;
            this.z = z;
        }

        public String label() {
            String c = command.replaceFirst("^CREATE_(NEW_)?", "").toLowerCase().replace('_', ' ');
            return c + (key.isEmpty() ? type < 0 ? "" : " " + type : ": " + key);
        }
    }

    /** As written in the script, e.g. .\Data\Landscape\Land1.lnd, or null if there is none. */
    public String landscape;
    public final List<Placement> placements = new ArrayList<>();
    /** Each village by its number: whose it is, and its people. */
    public final Map<Integer, String[]> towns = new TreeMap<>();
    /** Where each village is. */
    public final Map<Integer, float[]> centres = new TreeMap<>();
    /** Fields and fishing grounds: village, x, z, kind of crop or -1 for fish, angle. */
    public final List<float[]> plots = new ArrayList<>();
    /** The miracles each village has. */
    public final Map<Integer, List<String>> spells = new TreeMap<>();
    /** How much each village believes in each god to begin with, and the most it ever will. */
    public final Map<Integer, Map<String, Float>> belief = new TreeMap<>(), caps = new TreeMap<>();
    /** How far villages' and gods' own power reaches on this land; villages that differ; and the land's other rules by number. */
    public float townInfluence = 1, playerInfluence = 1;
    public final Map<Integer, Float> townsInfluence = new TreeMap<>(), balance = new TreeMap<>();
    /** Where fireflies gather, and how likely each miracle is to be what they leave. */
    public final List<float[]> fireflies = new ArrayList<>();
    public final Map<String, Float> rewards = new TreeMap<>();
    /** Each stream as a line of x, z points, by stream number. */
    public final Map<Integer, List<float[]>> streams = new TreeMap<>();

    public static MapScript read(Path file) throws IOException {
        MapScript m = new MapScript();
        for (String line : new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1).split("\\r?\\n")) {
            line = line.trim();
            int open = line.indexOf('('), close = line.lastIndexOf(')');
            if (open <= 0 || close < open) continue;      // comments and blank lines
            String cmd = line.substring(0, open).trim();
            if (!cmd.matches("[A-Z_]+")) continue;
            List<String> args = split(line.substring(open + 1, close));
            if (cmd.equals("LOAD_LANDSCAPE") && !args.isEmpty()) m.landscape = args.get(0);
            if (cmd.equals("CREATE_STREAM_POINT") && args.size() == 2 && args.get(0).matches("\\d{1,6}") && position(args.get(1)) != null) {
                m.streams.computeIfAbsent(Integer.parseInt(args.get(0)), k -> new ArrayList<>()).add(position(args.get(1)));
            }
            if (cmd.equals("CREATE_TOWN") && args.size() == 5 && args.get(0).matches("\\d{1,6}")) {
                m.towns.put(Integer.parseInt(args.get(0)), new String[] {args.get(2), args.get(4)});
                if (position(args.get(1)) != null) m.centres.put(Integer.parseInt(args.get(0)), position(args.get(1)));
            }
            if (cmd.equals("CREATE_NEW_TOWN_SPELL") && args.size() == 2 && args.get(0).matches("\\d{1,6}")) m.spells.computeIfAbsent(Integer.parseInt(args.get(0)), k -> new ArrayList<>()).add(args.get(1));
            if (cmd.equals("CREATE_FIRE_FLY") && !args.isEmpty() && position(args.get(0)) != null) m.fireflies.add(position(args.get(0)));
            if (cmd.equals("FIRE_FLY_SPELL_REWARD_PROB") && args.size() == 2) try {
                float p = Float.parseFloat(args.get(1));
                if (p > 0 && !args.get(0).equals("NONE")) m.rewards.put(args.get(0), p);
            } catch (NumberFormatException e) { /* never, then */ }
            if ((cmd.equals("CREATE_NEW_TOWN_FIELD") || cmd.equals("CREATE_TOWN_FISH_FARM")) && args.size() >= 3 && args.get(0).matches("\\d{1,6}") && position(args.get(1)) != null) try {
                float[] at = position(args.get(1));
                m.plots.add(new float[] {Float.parseFloat(args.get(0)), at[0], at[1], cmd.endsWith("FARM") ? -1 : Float.parseFloat(args.get(2)), args.size() > 3 ? Float.parseFloat(args.get(3)) : 0});
            } catch (NumberFormatException e) { /* not one of these after all */ }
            if (cmd.matches("SET_.*(BELIEF|BELIEF_CAP|INFLUENCE_MULTIPLIER|LAND_BALANCE)") && !args.isEmpty()) try {
                float last = Float.parseFloat(args.get(args.size() - 1));
                int first = (int) Float.parseFloat(args.get(0));
                if (cmd.equals("SET_TOWN_INFLUENCE_MULTIPLIER")) m.townInfluence = last;
                else if (cmd.equals("SET_PLAYER_INFLUENCE_MULTIPLIER")) m.playerInfluence = last;
                else if (cmd.equals("SET_A_TOWNS_INFLUENCE_MULTIPLIER") && args.size() == 2) m.townsInfluence.put(first, last);
                else if (cmd.equals("SET_GLOBAL_LAND_BALANCE") && args.size() == 2) m.balance.put(first, last);
                else if (cmd.startsWith("SET_TOWN_BELIEF") && args.size() == 3) (cmd.endsWith("CAP") ? m.caps : m.belief).computeIfAbsent(first, k -> new TreeMap<>()).put(args.get(1), last);
            } catch (NumberFormatException e) { /* not one of these after all */ }
            Kind kind = kind(cmd);
            if (kind != null) m.place(kind, cmd, args);
        }
        return m;
    }

    private static Kind kind(String c) {
        switch (c) {
            case "CREATE_NEW_TREE": case "CREATE_DEAD_TREE": case "CREATE_NEW_BIG_FOREST":
                return Kind.TREE;
            case "CREATE_ABODE": case "CREATE_TOWN_CENTRE": case "CREATE_CITADEL": case "CREATE_WORSHIP_SITE":
            case "CREATE_SPELL_DISPENSER": case "CREATE_CREATURE_ISLES_BUILDING":
                return Kind.BUILDING;
            case "CREATE_PLANNED_ABODE": case "CREATE_PLANNED_CITADEL":
                return Kind.PLANNED;
            case "CREATE_VILLAGER_POS": case "CREATE_TOWN_VILLAGER":
                return Kind.VILLAGER;
            case "CREATE_NEW_ANIMAL":
                return Kind.ANIMAL;
            case "CREATE_CREATURE_FROM_FILE":
                return Kind.CREATURE;
            case "CREATE_MOBILE_STATIC": case "CREATE_MOBILEOBJECT": case "CREATE_NEW_FEATURE": case "CREATE_POT":
            case "CREATE_ANIMATED_STATIC": case "CREATE_STREET_LANTERN": case "CREATE_BONFIRE": case "CREATE_SCAFFOLD":
                return Kind.OBJECT;
            default:
                return null;                              // weather, streams, rules and so on: not used yet
        }
    }

    private void place(Kind kind, String cmd, List<String> args) {
        int at = 0;
        while (at < args.size() && position(args.get(at)) == null) at++;
        if (at == args.size()) return;
        float[] pos = position(args.get(at));
        String key = "";
        for (String a : args) if (a.matches("[A-Za-z][A-Za-z0-9_ ]*") && !a.startsWith("PLAYER_")) key = a;
        Placement p = new Placement(kind, cmd, key, pos[0], pos[1]);
        for (String a : args) if (a.startsWith("PLAYER_")) p.owner = a;
        // Numbers that follow the position, skipping names. Whole-number angles and scales are in thousandths.
        List<Float> n = new ArrayList<>();
        for (int i = at + 1; i < args.size(); i++) {
            try { n.add(Float.parseFloat(args.get(i))); } catch (NumberFormatException e) { /* a name or second position */ }
        }
        float[] v = new float[8];
        for (int i = 0; i < v.length; i++) v[i] = i < n.size() ? n.get(i) : 0;
        switch (cmd) {
            case "CREATE_NEW_TREE":
                p.type = (int) v[0]; p.yaw = v[2]; p.scale = v[3]; break;
            case "CREATE_DEAD_TREE":
                p.type = (int) v[0]; p.scale = v[1]; p.tiltX = v[2]; p.yaw = v[3]; p.tiltZ = v[4]; break;
            case "CREATE_NEW_BIG_FOREST":
                p.type = (int) v[0]; p.lift = v[1]; p.yaw = v[2]; p.scale = v[3]; break;
            case "CREATE_MOBILE_STATIC":
                p.type = (int) v[0]; p.lift = v[1]; p.tiltX = v[2]; p.yaw = v[3]; p.tiltZ = v[4]; p.scale = v[5]; break;
            case "CREATE_MOBILEOBJECT":
                p.type = (int) v[0]; p.yaw = v[1] / 1000; p.scale = v[2] / 1000; break;
            case "CREATE_ABODE":
                p.yaw = v[0] / 1000; p.scale = v[1] / 1000; p.food = v[2]; p.wood = v[3]; break;
            case "CREATE_PLANNED_ABODE": case "CREATE_TOWN_CENTRE": case "CREATE_NEW_FEATURE":
            case "CREATE_ANIMATED_STATIC": case "CREATE_CREATURE_ISLES_BUILDING":
                p.yaw = v[0] / 1000; p.scale = v[1] / 1000; break;
            case "CREATE_WORSHIP_SITE": case "CREATE_CITADEL": case "CREATE_PLANNED_CITADEL":
                p.yaw = v[1] / 1000; p.scale = v[2] / 1000; break;
            case "CREATE_SPELL_DISPENSER":
                p.yaw = v[0]; p.scale = v[1]; break;
            case "CREATE_NEW_ANIMAL": case "CREATE_STREET_LANTERN":
                p.type = (int) v[0]; p.yaw = (pos[0] * 7 + pos[1] * 13) % 6.2832f; break;
            case "CREATE_VILLAGER_POS": case "CREATE_TOWN_VILLAGER":
                for (int i = at + 1; i < args.size() && p.home == null; i++) p.home = position(args.get(i));
                if (!n.isEmpty()) p.age = v[0];
                p.yaw = (pos[0] * 7 + pos[1] * 13) % 6.2832f; break;
            default: break;
        }
        if (!(p.scale > 0.01f && p.scale < 50)) p.scale = 1;
        if ((cmd.contains("ABODE") || cmd.contains("TOWN_") || cmd.contains("WORSHIP")) && args.get(0).matches("\\d{1,6}")) p.town = Integer.parseInt(args.get(0));
        placements.add(p);
    }

    private static float[] position(String s) {
        int c = s.indexOf(',');
        if (c < 0) return null;
        try {
            float x = Float.parseFloat(s.substring(0, c).trim()), z = Float.parseFloat(s.substring(c + 1).trim());
            return Float.isNaN(x + z) || Float.isInfinite(x + z) ? null : new float[] {x, z};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Splits on commas outside quotes and removes the quotes. */
    private static List<String> split(String s) {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        boolean quoted = false;
        for (char c : s.toCharArray()) {
            if (c == '"') quoted = !quoted;
            else if (c == ',' && !quoted) { out.add(b.toString().trim()); b.setLength(0); }
            else b.append(c);
        }
        if (b.length() > 0 || !out.isEmpty()) out.add(b.toString().trim());
        return out;
    }
}
