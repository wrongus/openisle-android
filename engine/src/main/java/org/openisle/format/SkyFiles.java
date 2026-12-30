package org.openisle.format;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.openisle.format.CreatureFiles.Finder;

/** The game's painted skies. Each is 256 by 256: half the way round in the top half, the rest in the bottom half. */
public final class SkyFiles {
    public static final int SIDE = 256;
    /** 0xRRGGBB, by day, at dusk and at night: over a good land, then one that is neither, then an evil one. The first and last may be the same as the middle. */
    public final int[][] skies = new int[9][];

    private SkyFiles() {}

    /** Null if any is missing. */
    public static SkyFiles read(Finder f) throws IOException {
        SkyFiles s = new SkyFiles();
        String[] names = {"Day", "Dusk", "Night"};
        for (int n = 0; n < 9; n++) {
            int k = n < 3 ? n + 3 : n < 6 ? n - 3 : n; // the middle ones first
            Path p = f.find("Data/WeatherSystem/" + (n < 3 ? "Sky_Ntrl_" + names[n] : (k < 3 ? "sky_good_" : "sky_evil_") + names[k % 3].toLowerCase()) + ".555");
            if (p == null && n < 3) return null;
            if (p == null) { s.skies[k] = s.skies[3 + k % 3]; continue; }
            byte[] b = Files.readAllBytes(p);
            int from = b.length - SIDE * SIDE * 2; // a short header, then two bytes a dot
            if (from < 0) return null;
            int[] c = s.skies[k] = new int[SIDE * SIDE];
            for (int i = 0; i < c.length; i++) {
                int v = b[from + i * 2] & 255 | (b[from + i * 2 + 1] & 255) << 8;
                c[i] = (v >> 10 & 31) * 255 / 31 << 16 | (v >> 5 & 31) * 255 / 31 << 8 | (v & 31) * 255 / 31;
            }
        }
        return s;
    }
}
