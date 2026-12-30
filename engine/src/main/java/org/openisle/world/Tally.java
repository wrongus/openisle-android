package org.openisle.world;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.openisle.format.ObjectInfo.Spell;

/** What has happened so far, for the game's Statistics screen. Everything is kept under the number of its name there. */
public final class Tally {
    public static final int CODE = 9, FASTEST = 10, SLOWEST = 11, OBJECTS = 13, TIME = 14, ORDERS = 15, COUNT = 16, DRAGGED = 17, SKY = 18, GROUND = 19, GESTURES = 20, ZOOMS = 21, TURNS = 22, TILTS = 23,
            DEEDS = 24, THROWN = 25, LIFTED = 26, BIRTHS = 30, DEATHS = 31, PEOPLE = 32, MEN = 33, WOMEN = 34, ROOM = 35, CONVERTED = 42, CONTENT = 43, TOWNS = 44, BUILDINGS = 45, ABODES = 46, CIVIC = 47,
            BUILT = 49, HOMES_BUILT = 50, CIVIC_BUILT = 51, EATEN = 61, WOOD = 62, CRUEL = 63, KIND = 64, CREATURELY = 65, CHANTS = 107, AREA = 110, GOODNESS = 112, KILLED = 113, BELIEF = 114, MOST_BELIEF = 115,
            LEAST_BELIEF = 116, GROWTH = 118, CREATURE_GOODNESS = 119, RUINS = 120, SHARE = 5;
    private static final int SIZE = 128, KEPT = 96;
    private static final String[] SPELLS = {"FIRE", "FIRE_PU1", "FIRE_PU2", "LIGHTNING_BOLT", "LIGHTNING_BOLT_PU1", "LIGHTNING_BOLT_PU2", "BEAM_EXPLOSION", "BEAM_EXPLOSION_PU1", "BEAM_EXPLOSION_PU2", "HEAL", "HEAL_PU1", "TELEPORT",
            "NATURE", "FOOD", "FOOD_PU1", "STORM", "STORM_PU1", "STORM_PU2", "SHIELD", "PHYSICAL_SHIELD", "WOOD", "WATER", "WATER_PU1", "FLYING_FLOCK", "GROUND_FLOCK", "CREATURE_SPELL_FREEZE", "CREATURE_SPELL_SMALL", "CREATURE_SPELL_BIG",
            "CREATURE_SPELL_WEAK", "CREATURE_SPELL_STRONG", "", "", "CREATURE_SPELL_INVISIBLE", "CREATURE_SPELL_COMPASSION", "CREATURE_SPELL_ANGRY", "", "", "", "", "", "CREATURE_SPELL_ITCHY"}; // from 66

    private final double[] all = new double[SIZE];
    private final List<float[]> past = new ArrayList<>(); // everything, at even steps of time
    private float step = 4, wait = 4;
    private boolean begun;
    private double goodness, creature, tall;       // as they were at the start

    public double get(int what) { return all[what]; }
    public void add(int what, double by) { all[what] += by; }
    public void put(int what, double v) { all[what] = v; }

    /** A miracle has been worked. */
    public void cast(Spell s) {
        int n = Arrays.asList(SPELLS).indexOf(s.name);
        if (n >= 0) all[66 + n]++;
        all[s.creature() ? CREATURELY : s.evil ? CRUEL : KIND]++;
    }

    /** How one of them has gone, oldest first, ending with now. */
    public float[] past(int what) {
        float[] v = new float[past.size() + 1];
        for (int i = 0; i < past.size(); i++) v[i] = past.get(i)[what];
        v[past.size()] = (float) all[what];
        return v;
    }

    public void step(Scene s, float good, float dt, int fps, boolean sky) {
        all[TIME] += dt;
        all[sky ? SKY : GROUND] += dt * 10;
        if (fps > 0 && all[TIME] > 10) { all[FASTEST] = Math.max(all[FASTEST], fps); all[SLOWEST] = all[SLOWEST] == 0 ? fps : Math.min(all[SLOWEST], fps); }
        if ((wait -= dt) > 0) return;
        wait = step;
        look(s, good);
        past.add(copy());
        if (past.size() < KEPT) return;
        for (int i = past.size() - 1; i > 0; i -= 2) past.remove(i); // half as many, twice as far apart
        step *= 2;
    }

    private float[] copy() { float[] f = new float[SIZE]; for (int i = 0; i < SIZE; i++) f[i] = (float) all[i]; return f; }

    /** Counts what can be counted at any time. */
    public void look(Scene s, float good) {
        int people = 0, women = 0, beds = 0, towns = 0, homes = 0, others = 0, ruins = 0, theirs = 0, mine = 0;
        float belief = 0, need = 0;
        if (s.villages != null) for (Villages.Village v : s.villages.all) {
            if (!v.yours()) continue;
            towns++;
            for (Resident r : v.people) { people++; if (r.woman) women++; }
            for (Villages.House h : v.houses) beds += h.men + h.children;
            homes += v.houses.size();
            for (float n : v.needs) need += n / v.needs.length;
            Influence f = s.villages.influence;
            if (f != null) belief += f.mine(v) * Influence.SHOWN;
            for (Scene.Instance i : s.instances) if (i.placement.kind == org.openisle.format.MapScript.Kind.BUILDING && i.placement.town == v.id && !i.hidden && !i.placement.command.equals("CREATE_ABODE")) others++;
        }
        for (Scene.Instance i : s.instances) if (i.placement.kind == org.openisle.format.MapScript.Kind.BUILDING && i.health <= 0) ruins++;
        all[PEOPLE] = people; all[WOMEN] = women; all[MEN] = people - women; all[ROOM] = beds;
        all[TOWNS] = towns; all[ABODES] = homes; all[CIVIC] = others; all[BUILDINGS] = homes + others; all[RUINS] = ruins;
        all[CONTENT] = towns == 0 ? 0 : 1 - need / towns;
        all[OBJECTS] = Math.max(all[OBJECTS], s.instances.size());
        all[BELIEF] = belief;
        Influence f = s.villages == null ? null : s.villages.influence;
        if (f != null) {
            Terrain t = s.terrain;
            for (int i = 0; i < 40; i++) for (int k = 0; k < 40; k++) {
                float x = t.minX + (t.maxX - t.minX) * (i + 0.5f) / 40, z = t.minZ + (t.maxZ - t.minZ) * (k + 0.5f) / 40;
                if (t.heightAt(x, z) <= Terrain.SEA) continue;
                float own = f.at("PLAYER_ONE", x, z);
                if (own > 0) mine++;
                for (String o : new String[] {"PLAYER_TWO", "PLAYER_THREE", "PLAYER_FOUR"}) if (f.at(o, x, z) > Math.max(0, own)) { theirs++; break; }
            }
        }
        all[AREA] = mine;
        all[SHARE] = mine + theirs == 0 ? 0 : (double) mine / (mine + theirs);
        org.openisle.creature.Creature c = s.creatures.isEmpty() ? null : s.creatures.get(0);
        if (!begun && s.villages != null) {
            begun = true;
            goodness = good;
            all[37] = all[40] = all[MEN]; all[38] = all[41] = all[WOMEN]; all[36] = all[39] = people;
            all[LEAST_BELIEF] = all[MOST_BELIEF] = belief;
        }
        if (c != null && tall == 0) { tall = c.height(); creature = c.goodness(); }
        for (int i = 0; i < 3; i++) { all[36 + i] = Math.max(all[36 + i], all[32 + i]); all[39 + i] = Math.min(all[39 + i], all[32 + i]); }
        all[MOST_BELIEF] = Math.max(all[MOST_BELIEF], belief);
        all[LEAST_BELIEF] = Math.min(all[LEAST_BELIEF], belief);
        all[GOODNESS] = good - goodness;
        if (c != null) { all[GROWTH] = 100 * (c.height() / tall - 1); all[CREATURE_GOODNESS] = c.goodness() - creature; }
    }

    public List<String> record() {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < SIZE; i++) if (all[i] != 0) l.add("tally\t" + i + "\t" + all[i]);
        l.add("tallied\t" + goodness + "\t" + creature + "\t" + tall + "\t" + begun + "\t" + step);
        for (int w : new int[] {SHARE, PEOPLE}) {
            StringBuilder b = new StringBuilder("past\t" + w);
            for (float[] f : past) b.append('\t').append(f[w]);
            l.add(b.toString());
        }
        return l;
    }

    public void recall(List<String[]> lines) {
        for (String[] f : lines) switch (f[0]) {
            case "tally": { int i = Integer.parseInt(f[1]); if (i >= 0 && i < SIZE) all[i] = Double.parseDouble(f[2]); break; }
            case "tallied": goodness = Double.parseDouble(f[1]); creature = Double.parseDouble(f[2]); tall = Double.parseDouble(f[3]); begun = Boolean.parseBoolean(f[4]); step = Math.max(4, Float.parseFloat(f[5])); break;
            case "past": {
                int w = Integer.parseInt(f[1]);
                while (past.size() < f.length - 2) past.add(copy());
                for (int i = 2; i < f.length && w >= 0 && w < SIZE; i++) past.get(i - 2)[w] = Float.parseFloat(f[i]);
                break;
            }
            default: break;
        }
    }
}
