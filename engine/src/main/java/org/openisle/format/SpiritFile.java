package org.openisle.format;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.openisle.format.AnimationArchive.Clip;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ModelArchive.Part;

/**
 * Reader for Data/HelpSprite: a spirit's body and its movements. Each movement lists only the bones it moves, so several
 * can be laid over each other: hovering, speaking and pointing at once. See docs/SPIRIT_FORMAT.md.
 */
public final class SpiritFile {
    /** One movement, with angles and places only for the bones it is about. */
    public static final class Layer {
        public String name;
        public float seconds;
        private int[] slots;
        private float[][] frames;
    }

    private static final int NAMES = 56, SLOTS = 81;
    public Model model;
    private Part skin;
    private float[] stand;
    /** How tall it stands, in the model's own units. */
    public float height;
    /** By place in the file, which is the same for both spirits. */
    private final Map<Integer, Layer> layers = new HashMap<>();

    public Layer layer(int slot) { return layers.get(slot); }

    public static SpiritFile read(Path p) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(p)).order(ByteOrder.LITTLE_ENDIAN);
        SpiritFile f = new SpiritFile();
        try {
            byte[] tag = new byte[16];
            b.get(tag);
            if (!new String(tag, StandardCharsets.ISO_8859_1).equals("LiOnHeAdhelpdude")) throw new IOException(p.getFileName() + " is not a spirit");
            int o = NAMES + SLOTS * 128, size = b.getInt(o + 4);
            byte[] body = new byte[size];
            b.position(o + 8);
            b.get(body);
            f.model = ModelArchive.readSingle(ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN), p.getFileName().toString(), null);
            for (Part q : f.model.parts) if (q.parents != null) f.skin = q;
            if (f.skin == null) throw new IOException(p.getFileName() + " has no skeleton");
            o += 8 + size + 4;
            for (int slot = 1; slot < SLOTS; slot++) {
                if (b.get(NAMES + slot * 128) == 0) continue; // unused places take up no room
                int next = o + b.getInt(o);
                if (next < o + 48 || next > b.capacity()) break;
                f.layers.put(slot, f.layer(b, o + 4, slot));
                o = next;
            }
            Layer s = f.layers.get(1);
            if (s == null || s.slots.length != f.skin.parents.length * 2) throw new IOException(p.getFileName() + " has no standing pose");
            f.stand = new float[f.skin.parents.length * 6];
            for (int i = 0; i < s.slots.length; i++) System.arraycopy(s.frames[0], i * 3, f.stand, s.slots[i], 3);
            Pose pose = new Pose();
            pose.set(f.clip(f.stand));
            float[] w = pose.bones(f.skin.parents);
            for (int i = 0; i < f.skin.parents.length; i++) f.height = Math.max(f.height, w[i * 12 + 10]);
        } catch (RuntimeException e) {
            throw new IOException(p.getFileName() + " is damaged: " + e, e);
        }
        return f;
    }

    private Layer layer(ByteBuffer b, int o, int slot) throws IOException {
        int frames = b.getInt(o + 28), bones = b.getInt(o + 32), turn = b.getInt(o + 36), move = b.getInt(o + 40);
        if (bones != skin.parents.length || frames < 1 || frames > 5000 || turn > bones || move > bones) throw new IOException("odd movement " + slot);
        Layer l = new Layer();
        l.name = "spirit." + slot;
        l.seconds = Math.max(1, b.getInt(o)) / 1000f;
        l.slots = new int[turn + move];
        for (int i = 0; i < turn + move; i++) l.slots[i] = b.getInt(o + 44 + i * 4) * 6 + (i < turn ? 0 : 3);
        l.frames = new float[frames][(turn + move) * 3];
        int at = o + 44 + (turn + move) * 4;
        for (float[] f : l.frames) for (int i = 0; i < f.length; i++, at += 4) f[i] = b.getFloat(at);
        return l;
    }

    /** The standing pose, to lay movements over. */
    public float[] start() { return stand.clone(); }

    /** Lays a movement over a pose. through runs from 0 to 1; adding means only its difference from standing counts. */
    public void lay(float[] pose, Layer l, float through, float weight, boolean adding) {
        if (l == null || weight <= 0) return;
        float at = Math.max(0, Math.min(1, through)) * (l.frames.length - 1);
        int i = (int) at, j = Math.min(i + 1, l.frames.length - 1);
        float k = at - i;
        for (int s = 0; s < l.slots.length; s++) for (int a = 0; a < 3; a++) {
            float v = l.frames[i][s * 3 + a] + k * (l.frames[j][s * 3 + a] - l.frames[i][s * 3 + a]);
            int o = l.slots[s] + a;
            pose[o] += weight * (v - (adding ? stand[o] : pose[o]));
        }
    }

    /** A still clip of a pose, for a body to hold. */
    public Clip clip(float[] pose) {
        float[] f = new float[skin.parents.length * 12];
        for (int i = 0; i < skin.parents.length; i++) CreatureFiles.local(pose, i, skin, f);
        return new Clip("spirit", 1, 0, new float[][] {f});
    }
}
