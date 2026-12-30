package org.openisle.format;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * One of the game's effects, Data/Spells/ZSpellFiles: how long the text is, then the text squeezed with zlib. The text
 * is a list of properties, then one block for each rule and each kind of particle. After openblack's ParticleFile.
 */
public final class EffectFile {
    public static final class Thing {
        public String kind = "", name = "";
        private final Map<String, String[]> all = new HashMap<>();

        public boolean has(String k) { return all.containsKey(k); }
        public String s(String k) { String[] v = all.get(k); return v == null || v.length == 0 || v[0].equals("NULL_STRING") ? "" : v[0]; }
        public float f(String k, float or) {
            String[] v = all.get(k);
            try { return v == null || v.length == 0 ? or : Float.parseFloat(v[0]); } catch (NumberFormatException e) { return or; }
        }
        public int i(String k, int or) { return (int) f(k, or); }
        public boolean b(String k, boolean or) { return f(k, or ? 1 : 0) != 0; }
        /** A list of numbers. */
        public int[] list(String k) {
            String[] v = all.get(k);
            if (v == null || v.length < 2) return new int[0];
            int[] r = new int[v.length - 2];       // after SIZE and how many
            for (int i = 0; i < r.length; i++) r[i] = (int) Float.parseFloat(v[i + 2]);
            return r;
        }
        /** The name of a file without its folder and ending. */
        public String file(String k) {
            String v = s(k);
            v = v.substring(v.lastIndexOf('\\') + 1);
            return v.indexOf('.') < 0 ? v : v.substring(0, v.lastIndexOf('.'));
        }
    }

    public final Thing head = new Thing();
    public final List<Thing> things = new ArrayList<>();

    public Thing find(String name) {
        for (Thing t : things) if (t.name.equals(name)) return t;
        return null;
    }

    public static EffectFile read(byte[] squeezed) throws IOException {
        if (squeezed.length < 6) throw new IOException("too short for an effect");
        Inflater z = new Inflater();
        z.setInput(squeezed, 4, squeezed.length - 4);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        try {
            for (int n; !z.finished() && ((n = z.inflate(b)) > 0 || !z.needsInput()); ) o.write(b, 0, n);
        } catch (DataFormatException e) { throw new IOException("not an effect", e); } finally { z.end(); }
        EffectFile f = new EffectFile();
        Thing t = f.head;
        for (String line : new String(o.toByteArray(), StandardCharsets.ISO_8859_1).split("[\r\n]+")) {
            String[] w = line.trim().split("\\s+");
            if (w[0].equals("BEGINCLASS") && w.length > 2) { t = new Thing(); t.kind = w[1]; t.name = w[2]; f.things.add(t); }
            else if (w[0].equals("PROPERTY") && w.length > 3) t.all.put(w[1], java.util.Arrays.copyOfRange(w, 3, w.length));
        }
        if (f.things.isEmpty()) throw new IOException("an effect with nothing in it");
        return f;
    }
}
