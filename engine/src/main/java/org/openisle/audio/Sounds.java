package org.openisle.audio;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.openisle.audio.Mixer.Tune;
import org.openisle.audio.Mixer.Voice;
import org.openisle.audio.SoundBank.Sample;

/** Finds the game's own sounds by name and plays them where they belong. Nothing here ever fails: a missing sound is silence. */
public final class Sounds {
    public interface Finder { Path find(String name) throws IOException; }

    /** Something playing that can be moved, turned down or stopped. */
    public final class Playing {
        private final Voice voice;
        private Playing(Voice v) { voice = v; }
        public void volume(float v) { v *= effects; voice.volume(v, v); }
        public void stop() { voice.stop(); }
        public boolean done() { return voice.done; }
    }

    private static final String[] SPEECH = {"HelpSprites", "CI_HelpSprites", "villagers", "CI_Villagers", "Guidance", "SpellDialogue", "CI_SpellDialogue"};
    private static final int KEEP = 24_000_000;    // bytes of unpacked sound kept for next time
    private final Finder finder;
    private final Mixer mixer = new Mixer();
    private final Map<String, SoundBank> banks = new HashMap<>();
    private final LinkedHashMap<Sample, Wave> waves = new LinkedHashMap<>(64, 0.75f, true);
    private long kept;
    private final ExecutorService later = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "sound files"); t.setDaemon(true); return t; });

    private float x, y, z, rx = 1, rz;             // the listener, and which way is to their right
    private volatile float music = 0.7f, effects = 1, speech = 1;
    private volatile Voice speaking;
    private volatile Tune tune;
    private volatile String wanted = "";

    public Sounds(Finder finder) {
        this.finder = finder;
        mixer.start();
        later.execute(() -> { for (String s : SPEECH) bank("Dialogue/" + s); });
    }

    public void close() { mixer.close(); later.shutdownNow(); }

    /** From 0 for silence to 1. */
    public void volumes(float music, float effects, float speech) {
        this.music = music;
        this.effects = effects;
        this.speech = speech;
        Voice v = speaking;
        if (v != null) v.volume(speech, speech);
    }
    public float music() { return music; }
    public float effects() { return effects; }
    public float speech() { return speech; }

    /** A bank under Audio, such as SFX/Game/InGame. Null if it isn't installed. */
    public synchronized SoundBank bank(String name) {
        if (banks.containsKey(name)) return banks.get(name);
        SoundBank b = null;
        try {
            Path p = finder.find("Audio/" + name + ".sad");
            if (p != null) b = new SoundBank(p);
        } catch (IOException | RuntimeException e) { /* silence */ }
        banks.put(name, b);
        return b;
    }

    private Wave wave(Sample s) throws IOException {
        synchronized (waves) {
            Wave w = waves.get(s);
            if (w != null) return w;
        }
        Wave w = Wave.read(s.bank.read(s));
        synchronized (waves) {
            if (waves.put(s, w) == null) kept += w.data.length * 2L;
            for (java.util.Iterator<Wave> i = waves.values().iterator(); kept > KEEP && i.hasNext();) { kept -= i.next().data.length * 2L; i.remove(); }
        }
        return w;
    }

    // ---- where the listener is

    public void listen(float x, float y, float z, float rightX, float rightZ) { this.x = x; this.y = y; this.z = z; rx = rightX; rz = rightZ; }

    public float distance(float px, float py, float pz) { return (float) Math.sqrt((px - x) * (px - x) + (py - y) * (py - y) + (pz - z) * (pz - z)); }

    // ---- playing

    /** Plays a sound in the world; it is quieter further off, by the sample's own distances. */
    public void at(Sample s, float px, float py, float pz, float loud) {
        if (s == null || effects == 0) return;
        float d = distance(px, py, pz), near = s.near > 0 ? s.near : 20, far = s.far > 0 ? s.far : 200;
        if (d > far) return;
        float v = loud * s.loud * (d <= near ? 1 : near / d * (far - d) / (far - near)) * effects;
        if (v < 0.004f) return;
        float pan = d < 1 ? 0 : ((px - x) * rx + (pz - z) * rz) / d * Math.min(1, d / near) * 0.7f;
        double speed = 1 + (Math.random() * 2 - 1) * s.vary * 0.5;
        float l = v * Math.min(1, 1 - pan), r = v * Math.min(1, 1 + pan);
        later.execute(() -> {
            try { mixer.play(wave(s), speed, false, l, r); } catch (IOException e) { /* silence */ }
        });
    }

    /** Plays a sound that isn't anywhere in particular. */
    public void here(Sample s, float loud) {
        if (s == null || effects == 0) return;
        float v = loud * s.loud * effects;
        later.execute(() -> {
            try { mixer.play(wave(s), 1, false, v, v); } catch (IOException e) { /* silence */ }
        });
    }

    /** Plays a loose sound file, such as the one behind the splash. */
    public void file(String name) {
        later.execute(() -> {
            try {
                Path p = finder.find(name);
                if (p != null) speaking = mixer.play(Wave.read(java.nio.file.Files.readAllBytes(p)), 1, false, music, music);
            } catch (IOException e) { /* silence */ }
        });
    }

    /** Starts a steady background sound, silent until it is given a volume. Null if it can't be played. */
    public Playing hum(Sample s) {
        if (s == null) return null;
        try { return new Playing(mixer.play(wave(s), 1, true, 0, 0)); } catch (IOException e) { return null; }
    }

    // ---- speech

    /** Says the line with this name in the game's text, and returns how many seconds it lasts; 0 if it was never recorded. */
    public float say(String key) {
        hush();
        return call(key);
    }

    /** The same, without stopping whoever is talking already. */
    public float call(String key) {
        for (String b : SPEECH) {
            SoundBank k = bank("Dialogue/" + b);
            Sample s = k == null ? null : k.named("help_text_" + key);
            if (s == null || s.length == 0) continue;
            try {
                Wave w = wave(s);
                speaking = mixer.play(w, 1, false, speech, speech);
                return w.length() / (float) w.rate;
            } catch (IOException e) { /* try the next */ }
        }
        return 0;
    }

    public void hush() {
        Voice v = speaking;
        speaking = null;
        if (v != null) v.stop();
    }

    /** How open a mouth would be now, and how wide: {0 to 1, 0 to 1}. */
    public float[] mouth() {
        Voice v = speaking;
        if (v == null || v.done) return new float[2];
        return new float[] {Math.min(1, v.level * 9), Math.min(1, v.hiss * 5)};
    }

    // ---- music

    /** Changes the music to this file under Audio/Music, or to none for "". */
    public void music(String name, boolean loops) {
        if (name.equals(wanted)) return;
        wanted = name;
        later.execute(() -> {
            if (!name.equals(wanted)) return;      // it has changed its mind already
            Tune old = tune;
            tune = null;
            if (old != null) old.leave();
            SoundBank b = name.isEmpty() ? null : tunes(name);
            try {
                if (b != null) tune = mixer.tune(name, b.tune(), loops, 0);
            } catch (IOException | OutOfMemoryError e) { /* silence */ }
        });
    }

    /** Whether the music asked for last has finished. */
    public boolean finished() { Tune t = tune; return t != null && t.name.equals(wanted) && t.done; }

    /** Keeps the music under whoever is speaking. */
    public void step() {
        Tune t = tune;
        Voice v = speaking;
        if (t != null) t.volume(music * 0.87f * loud * (v == null || v.done ? 1 : asked ? 0.6f : 0.36f));
    }

    private float loud = 0.63f;
    private boolean asked;                         // by a script, so that it is part of the scene
    void loud(float v, boolean asked) { loud = v; this.asked = asked; }
    SoundBank tunes(String name) { return bank(name.startsWith("Dialogue/") ? name : "Music/" + name); }
}
