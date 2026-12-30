package org.openisle.creature;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import org.openisle.format.ObjectInfo;

/**
 * What a creature feels. Each desire has a cause that builds up (an empty stomach, boredom); it is acted on
 * once it passes its trigger, and the strongest wins. Strengths, triggers and what stirs each one come from info.dat. How fast
 * causes build up is our own guess, to be tuned against Ultimate.
 */
public final class Mind {
    private static final Desire[] ALL = Desire.values();
    private final float[] cause = new float[ALL.length], strength = new float[ALL.length], trigger = new float[ALL.length];
    private final Map<String, Integer> seen = new HashMap<>();

    private final float[] born = new float[ALL.length]; // how readily its kind feels each

    Mind(ObjectInfo info, Random r, float[] traits) {
        java.util.Arrays.fill(born, 1);           // the traits are the game's; how they tell is ours
        Desire[][] of = {{Desire.KINDNESS}, {Desire.ANGER}, {Desire.REST, Desire.TIREDNESS}, {Desire.PLAY, Desire.ATTENTION, Desire.FRIENDS}, {Desire.SHOW}};
        for (int i = 0; i < of.length; i++) for (Desire d : of[i]) born[d.ordinal()] = 0.75f + 2.5f * Math.max(0, Math.min(0.4f, traits[i]));
        for (Desire d : ALL) {
            float[] v = info == null ? null : info.desire(d.dataName);
            strength[d.ordinal()] = v == null ? d.strength : v[0];
            trigger[d.ordinal()] = v == null ? d.trigger : v[1];
            cause[d.ordinal()] = d.ordinal() > 4 ? 0 : r.nextFloat() * trigger[d.ordinal()];
        }
    }

    java.util.List<String> record() {
        java.util.List<String> l = new java.util.ArrayList<>();
        for (Desire d : ALL) l.add("feels\t" + d.name() + "\t" + level(d));
        for (Desire d : ALL) if (taught(d) != 0) l.add("taught\t" + d.name() + "\t" + taught(d));
        seen.forEach((k, n) -> l.add("seen\t" + k + "\t" + n));
        return l;
    }

    void forget() { seen.clear(); java.util.Arrays.fill(taught, 0); java.util.Arrays.fill(told, 0); }

    void recall(String[] f) {
        if (f.length < 3) return;
        if (f[0].equals("seen")) seen.put(f[1], Integer.parseInt(f[2]));
        if (f[0].equals("taught")) for (Desire d : ALL) if (d.name().equals(f[1])) taught[d.ordinal()] = told[d.ordinal()] = Math.max(-1, Math.min(1, Float.parseFloat(f[2])));
        if (f[0].equals("feels")) for (Desire d : ALL) if (d.name().equals(f[1])) cause[d.ordinal()] = Math.max(0, Math.min(1, Float.parseFloat(f[2])));
    }

    /** What stirs it from outside, as the creature last saw things: each 0 to 1. */
    /** Whether there is a friend at hand; one it has lost sight of; and one it could teach something. */
    boolean company, parted, pupil;
    float need, strangers, dark, hurt, ignored, nature; // villagers in want; other gods' people near; night; its wounds; how long since the player touched it; -1 evil to 1 good

    void live(float dt, boolean moving, boolean asleep) {
        grow(Desire.HUNGER, dt / (asleep ? 1100 : 520));
        grow(Desire.THIRST, dt / (asleep ? 1000 : 480));
        grow(Desire.POO, dt / 900);
        add(Desire.TIREDNESS, asleep ? -dt / 45 : dt / (moving ? 700 : 1100));
        add(Desire.HEAL, hurt - level(Desire.HEAL));
        if (asleep) return;
        grow(Desire.CURIOSITY, dt / 130);
        float low = Math.max(level(Desire.HUNGER), level(Desire.TIREDNESS)), glad = 1 - low;
        grow(Desire.KINDNESS, dt * (Math.max(0, 0.4f + nature) / 420 + need / 260 + glad / 1500));
        grow(Desire.ANGER, dt * (Math.max(0, -nature) / 260 + (low > 0.85f ? 1 / 200f : 0) + hurt / 90) - (nature > 0 ? dt / 600 : 0));
        grow(Desire.PLAY, dt * glad / 300);
        grow(Desire.IMPRESS, strangers > 0 ? dt / 200 : -dt / 200);
        add(Desire.FEAR, dark > 0.5f && nature > -0.5f ? dt / 900 : -dt / 40);
        grow(Desire.ATTENTION, ignored > 180 ? dt / 240 : -dt / 60);
        grow(Desire.SHOW, low > 0.5f || hurt > 0.2f ? dt / 220 : dt / 900);
        grow(Desire.SCRATCH, dt / 520);
        grow(Desire.REST, moving ? -dt / 200 : dt / 300);
        grow(Desire.FRIENDS, company ? dt / 260 : -dt / 200); // how fast these three grow is our guess
        grow(Desire.TEACH, pupil && company ? dt / 420 : -dt / 200);
        grow(Desire.MISS, parted ? dt / 200 : -dt / 40);
        add(Desire.OBEY, -dt / 25);
        add(Desire.MIMIC, -dt / 40);
    }

    // ---- how much of each it has been taught to feel, from -1 to 1

    private final float[] taught = new float[ALL.length], told = new float[ALL.length];

    public float taught(Desire d) { return taught[d.ordinal()]; }
    private void grow(Desire d, float v) { add(d, v > 0 ? v * born[d.ordinal()] * (1 + 0.8f * taught[d.ordinal()]) : v); }

    /** A lesson about wanting this at all. Returns 1 or -1 when it has sunk in enough to be worth telling the player, or 0. */
    int teach(Desire d, float amount) {
        int i = d.ordinal();
        float room = amount > 0 ? 1 - taught[i] : 1 + taught[i];
        taught[i] = Math.max(-1, Math.min(1, taught[i] + amount * Math.min(1, room)));
        if (Math.abs(taught[i] - told[i]) < 0.25f) return 0;
        int way = taught[i] > told[i] ? 1 : -1;
        told[i] = taught[i];
        return way;
    }

    void add(Desire d, float v) { cause[d.ordinal()] = Math.max(0, Math.min(1, cause[d.ordinal()] + v)); }

    /** How strongly the cause is felt, 0 to 1. */
    public float level(Desire d) { return cause[d.ordinal()]; }
    public float trigger(Desire d) { return trigger[d.ordinal()]; }
    public float urgency(Desire d) { return level(d) < trigger(d) ? 0 : level(d) * strength[d.ordinal()] * (1 + 0.7f * taught[d.ordinal()]); }

    /** Strongest desire past its trigger, ignoring some; null if content. */
    Desire strongest(java.util.Set<Desire> except) {
        Desire best = null;
        for (Desire d : ALL) if (!except.contains(d) && urgency(d) > 0 && (best == null || urgency(d) > urgency(best))) best = d;
        return best;
    }

    /** Novelty: 1 for something new, falling each time that kind of thing is examined. */
    float interest(String kind) { return 1f / (1 + seen.getOrDefault(kind, 0)); }
    void examined(String kind) { seen.merge(kind, 1, Integer::sum); }
}
