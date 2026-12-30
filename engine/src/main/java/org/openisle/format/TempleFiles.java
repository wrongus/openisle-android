package org.openisle.format;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.openisle.format.CreatureFiles.Finder;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ModelArchive.Part;

/** Reader for the temple in Data/Citadel: its rooms, lights, camera paths and outer shells. See docs/TEMPLE_FORMAT.md. */
public final class TempleFiles {
    /** A light, which also marks where something is: a picture frame, a door sign, a candle. */
    public static final class Light {
        public String name;
        public final float[] rgb = new float[3], at = new float[3], to = new float[3]; // to = what a spotlight points at
    }

    public static final class Room {
        public String name;
        /** Solid parts, then see-through ones, each to be drawn in that order. */
        public Model solid, glass;
        public final List<Light> lights = new ArrayList<>();
        /** The game's own flight into the room: camera x, y, z, then the point it looks at. */
        public float[][] path;
        public float seconds;
        public float[] low = {1e9f, 1e9f, 1e9f}, high = {-1e9f, -1e9f, -1e9f};

        /** Lights whose names start like this, in number order. */
        public List<Light> lights(String start) {
            List<Light> l = new ArrayList<>();
            for (Light i : lights) if (i.name.startsWith(start)) l.add(i);
            l.sort((a, b) -> a.name.compareTo(b.name));
            return l;
        }
    }

    private TempleFiles() {}

    private static Path need(Finder f, String name) throws IOException {
        Path p = f.find(name);
        if (p == null) throw new IOException(name + " not found");
        return p;
    }

    /** One of main, savegame, creature, challenge, options, credits and multi. All share one set of coordinates. */
    public static Room room(String name, Finder f) throws IOException {
        Room r = new Room();
        r.name = name;
        r.solid = new Model();
        r.glass = new Model();
        for (String part : new String[] {"", "water", "dome", "floor"}) {
            Path p = f.find("Data/Citadel/engine/" + name + part + "_l3d.zzz");
            if (p == null && part.isEmpty()) throw new IOException("Data/Citadel/engine/" + name + "_l3d.zzz not found");
            if (p == null) continue;
            for (Part q : ModelArchive.readSingle(p).parts) {
                Model m = q.blend ? r.glass : r.solid;
                m.parts.add(q);
                for (int v = 0; v < q.pos.length; v++) {
                    r.low[v % 3] = Math.min(r.low[v % 3], q.pos[v]);
                    r.high[v % 3] = Math.max(r.high[v % 3], q.pos[v]);
                }
                m.radius = 1e6f;                   // the camera is inside it: never skip it
            }
        }
        ByteBuffer b = bytes(need(f, "Data/Citadel/engine/" + name + ".cam"));
        int n = b.getInt(8);                       // size, milliseconds, frames
        if (n < 1 || n > 10000 || 12 + n * 24L > b.capacity()) throw new IOException(name + ".cam is damaged");
        r.seconds = b.getInt(4) / 1000f;
        r.path = new float[n][6];
        for (int i = 0; i < n * 6; i++) r.path[i / 6][i % 6] = b.getFloat(12 + i * 4);

        b = bytes(need(f, "Data/Citadel/engine/" + name + ".glw"));
        int size = b.getInt(0);
        if (size < 188) throw new IOException(name + ".glw is damaged");
        for (int o = 4; o + size <= b.capacity(); o += size) {
            Light l = new Light();
            for (int k = 0; k < 3; k++) {
                l.rgb[k] = b.getFloat(o + 4 + k * 4);
                l.at[k] = b.getFloat(o + 16 + k * 4);
                l.to[k] = b.getFloat(o + 28 + k * 4);
            }
            StringBuilder s = new StringBuilder();
            for (int k = o + 124; k < o + 188 && b.get(k) != 0; k++) s.append((char) (b.get(k) & 255));
            l.name = s.toString();
            r.lights.add(l);
        }
        return r;
    }

    /**
     * The outside. size 0 to 2 is how tall it has grown, shape 0 to 4 its character, look 0 to 2 good, neutral
     * or evil, style 0 to 3 the stonework.
     */
    public static Model shell(int size, int shape, int look, int style, Finder f) throws IOException {
        Path skin = need(f, "Data/Citadel/OutsideMeshes/" + new String[] {"good", "neutral", "evil"}[look] + style + ".16b");
        Model m = ModelArchive.readSingle(need(f, "Data/Citadel/OutsideMeshes/b_temple" + size + shape + "_l3d.zzz"), ModelArchive.readSkin(skin));
        m.base = 24;
        return m;
    }

    /** The wall of a worship site beside it, in the same stone. Its middle is the temple's. */
    public static Model wall(int look, int style, Finder f) throws IOException {
        Path skin = need(f, "Data/Citadel/OutsideMeshes/" + new String[] {"good", "neutral", "evil"}[look] + style + ".16b");
        return ModelArchive.readSingle(need(f, "Data/Citadel/OutsideMeshes/B_WORSHIP_l3d.zzz"), ModelArchive.readSkin(skin));
    }

    private static ByteBuffer bytes(Path p) throws IOException { return ByteBuffer.wrap(Files.readAllBytes(p)).order(ByteOrder.LITTLE_ENDIAN); }
}
