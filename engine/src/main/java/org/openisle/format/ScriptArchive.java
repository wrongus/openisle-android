package org.openisle.format;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Reader for the game's compiled quest scripts (.chl). See docs/SCRIPT_FORMAT.md. */
public final class ScriptArchive {
    public static final class Script {
        public String name, source;
        /** Variables up to this number are shared by everyone; the script's own follow. */
        public int shared;
        public String[] own;
        public int start, parameters, id;
    }

    /** Five numbers per instruction: operation, mode, type, value, source line. */
    public int[] code;
    public String[] shared;
    /** What each shared variable begins as, by its number. */
    public float[] first;
    private byte[] words = {};
    /** Words written in the scripts themselves, by where they begin. */
    public String text(int at) {
        int to = at;
        while (to >= 0 && to < words.length && words[to] != 0) to++;
        return at < 0 || at >= words.length ? "" : new String(words, at, to - at, StandardCharsets.ISO_8859_1);
    }
    private final Map<Integer, Script> byId = new HashMap<>();
    private final Map<String, Script> byName = new HashMap<>();

    public Script script(int id) { return byId.get(id); }
    public Script script(String name) { return byName.get(name); }
    public int size() { return byId.size(); }

    /** The number of a shared variable, or -1. */
    public int variable(String name) {
        for (int i = 0; i < shared.length; i++) if (shared[i].equals(name)) return i + 1;
        return -1;
    }

    public static ScriptArchive read(Path file) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
        ScriptArchive a = new ScriptArchive();
        try {
            if (b.getInt() != 0x4D56484C) throw new IOException("not a script archive"); // LHVM
            b.getInt();                            // version: 7 originally, 8 since Creature Isle
            a.shared = names(b);
            int n = count(b, 20);
            a.code = new int[n * 5];
            for (int i = 0; i < a.code.length; i++) a.code[i] = b.getInt();
            for (int i = count(b, 4); i > 0; i--) b.getInt(); // scripts that start by themselves
            for (int i = count(b, 1); i > 0; i--) {
                Script s = new Script();
                s.name = name(b);
                s.source = name(b);
                b.getInt();                        // kind of script
                s.shared = b.getInt();
                s.own = names(b);
                s.start = b.getInt();
                s.parameters = b.getInt();
                s.id = b.getInt();
                if (s.start < 0 || s.start >= n || s.parameters < 0 || s.parameters > s.own.length) throw new IOException("script " + s.name + " makes no sense");
                a.byId.put(s.id, s);
                a.byName.putIfAbsent(s.name, s);
            }
            a.first = new float[a.shared.length + 1];
            begin(b, a);
        } catch (RuntimeException e) {
            throw new IOException(file.getFileName() + " is damaged: " + e, e);
        }
        return a;
    }

    /** After the words come 4 kB of nothing, then every variable with its first value, beginning with one that is never used. Not every edition has them. */
    private static void begin(ByteBuffer b, ScriptArchive a) throws IOException {
        if (b.remaining() < 4) return;
        int words = b.getInt();
        if (words < 0 || words + 4104L > b.remaining()) return;
        a.words = new byte[words];
        b.get(a.words);
        b.position(b.position() + 4100);
        if (b.getInt() != a.shared.length + 1) return;
        for (int i = 0; i <= a.shared.length; i++) {
            b.getInt();                            // what kind of value it is
            float v = b.getFloat();
            if (name(b).equals(i == 0 ? "Null variable" : a.shared[i - 1])) a.first[i] = v;
        }
    }

    private static int count(ByteBuffer b, int each) throws IOException {
        int n = b.getInt();
        if (n < 0 || (long) n * each > b.remaining()) throw new IOException("bad count");
        return n;
    }

    private static String[] names(ByteBuffer b) throws IOException {
        List<String> l = new ArrayList<>();
        for (int i = count(b, 1); i > 0; i--) l.add(name(b));
        return l.toArray(new String[0]);
    }

    private static String name(ByteBuffer b) {
        int from = b.position();
        while (b.get() != 0) { /* find the end */ }
        return new String(b.array(), from, b.position() - from - 1, StandardCharsets.ISO_8859_1);
    }
}
