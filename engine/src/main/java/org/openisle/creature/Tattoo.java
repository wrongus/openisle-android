package org.openisle.creature;

import java.awt.image.BufferedImage;
import java.util.List;
import org.openisle.format.ModelArchive.Texture;

/** A symbol drawn on a creature's skin, kept as where it lies there: its middle, and which way its right and its bottom are, as parts of the skin's width. */
public final class Tattoo {
    public final Species species;                  // each has its skin cut out differently
    public final int part, symbol, colour;
    public final float u, v, ru, rv, du, dv;

    public Tattoo(Species species, int part, int symbol, int colour, float u, float v, float ru, float rv, float du, float dv) {
        this.species = species; this.part = part; this.symbol = symbol; this.colour = colour;
        this.u = u; this.v = v; this.ru = ru; this.rv = rv; this.du = du; this.dv = dv;
    }

    public String record() { return String.join(" ", species.name(), "" + part, "" + symbol, "" + colour, "" + u, "" + v, "" + ru, "" + rv, "" + du, "" + dv); }

    public static Tattoo recall(String s) {
        try {
            String[] f = s.split(" ");
            return new Tattoo(Species.valueOf(f[0]), Integer.parseInt(f[1]), Math.max(0, Math.min(15, Integer.parseInt(f[2]))), Integer.parseInt(f[3]), Float.parseFloat(f[4]), Float.parseFloat(f[5]), Float.parseFloat(f[6]), Float.parseFloat(f[7]), Float.parseFloat(f[8]), Float.parseFloat(f[9]));
        } catch (RuntimeException e) { return null; }
    }

    /** Where a place on the skin is in the symbol, each from -1 to 1 if it is on it; or null. */
    public float[] on(float x, float y) {
        float det = ru * dv - rv * du, a = x - u, b = y - v;
        if (Math.abs(det) < 1e-9f) return null;
        float p = (a * dv - b * du) / det, q = (b * ru - a * rv) / det;
        return Math.abs(p) < 1 && Math.abs(q) < 1 ? new float[] {p, q} : null;
    }

    /** The skin with those of the tattoos that belong on this part of it. */
    public static Texture ink(Texture skin, int part, Species species, List<Tattoo> all, BufferedImage signs) {
        int n = skin.size;
        int[] out = null;
        for (Tattoo t : all) {
            if (t.part != part || t.species != species || signs == null) continue;
            if (out == null) out = skin.mips[0].clone();
            float w = Math.abs(t.ru) + Math.abs(t.du), h = Math.abs(t.rv) + Math.abs(t.dv);
            for (int y = (int) Math.max(0, (t.v - h) * n); y < Math.min(n, (t.v + h) * n + 1); y++) for (int x = (int) Math.max(0, (t.u - w) * n); x < Math.min(n, (t.u + w) * n + 1); x++) {
                float[] p = t.on((x + 0.5f) / n, (y + 0.5f) / n);
                if (p == null) continue;
                int k = signs.getRGB(t.symbol % 4 * 64 + Math.min(63, (int) ((p[0] + 1) * 32)), t.symbol / 4 * 64 + Math.min(63, (int) ((p[1] + 1) * 32))) >>> 24, c = out[y * n + x], o = c & 0xFF000000;
                k = k * 9 / 10;                    // the skin still shows a little
                for (int s = 0; s < 24; s += 8) o |= ((c >>> s & 255) * (255 - k) + (t.colour >>> s & 255) * k) / 255 << s;
                out[y * n + x] = o;
            }
        }
        return out == null ? skin : new Texture(n, out);
    }
}
