package org.openisle.format;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

/** Someone at the game's maker showing how the hand works: where the mouse and the view were, moment by moment. See docs/HAND_FORMAT.md. */
public final class HandDemo {
    private static final int RECORD = 124;
    /** Things done with the buttons, by the number in the file. */
    public static final int MOVE = 1, MOVED = 2, ACT = 3, ACTED = 4;

    /** Seconds from the start; the mouse from 0 to 1 across and down; the view's place and what it looks at. */
    public final float[] time, x, y;
    public final float[][] view;
    public final int[] event;
    /** Where the person talking over it has something new to say. */
    public final boolean[] cue;

    private HandDemo(int n) { time = new float[n]; x = new float[n]; y = new float[n]; view = new float[n][6]; event = new int[n]; cue = new boolean[n]; }

    public static HandDemo read(Path p) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(p)).order(ByteOrder.LITTLE_ENDIAN);
        int n = b.capacity() / RECORD;
        if (n < 2 || b.capacity() % RECORD != 0) throw new IOException("not a recording of the hand");
        HandDemo d = new HandDemo(n);
        for (int i = 0; i < n; i++) {
            int o = i * RECORD;
            d.event[i] = b.getInt(o);
            d.x[i] = b.getFloat(o + 52);
            d.y[i] = b.getFloat(o + 56);
            for (int k = 0; k < 6; k++) d.view[i][k] = b.getFloat(o + 60 + k * 4);
            d.cue[i] = b.getInt(o + 92) != 0;
            d.time[i] = (b.getInt(o + 96) - b.getInt(96)) / 1000f;
        }
        return d;
    }
}
