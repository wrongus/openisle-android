package org.openisle.audio;

import com.jme3.audio.lwjgl.LwjglAL;
import com.jme3.audio.lwjgl.LwjglALC;
import com.jme3.audio.openal.AL;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/** Sends what the Mixer has added up to the speakers through jMonkeyEngine's own sound system. */
final class JmeSpeakers {
    private static final int AHEAD = 5;            // blocks waiting to be heard, of 23 ms each

    /** Goes on until the game closes. Fails if there is no way to be heard. */
    static void play(Mixer from) throws Exception {
        org.lwjgl.system.Configuration.MEMORY_ALLOCATOR.set("system");
        LwjglALC device = new LwjglALC();
        device.createALC();
        if (!device.isCreated()) throw new IllegalStateException("no sound");
        try {
            AL al = new LwjglAL();
            IntBuffer one = BufferUtils.createIntBuffer(1), all = BufferUtils.createIntBuffer(AHEAD);
            int source = al.alGenSources();
            al.alGenBuffers(AHEAD, all);
            if (al.alGetError() != AL.AL_NO_ERROR) throw new IllegalStateException("no sound");
            short[] s = new short[Mixer.BLOCK * 2];
            ByteBuffer b = BufferUtils.createByteBuffer(s.length * 2);
            for (int i = 0; i < AHEAD; i++) add(al, from, source, all.get(i), s, b, one);
            al.alSourcePlay(source);
            while (!from.closed()) {
                int done = al.alGetSourcei(source, AL.AL_BUFFERS_PROCESSED);
                if (done == 0) { Thread.sleep(3); continue; }
                for (; done > 0; done--) {
                    one.clear();
                    al.alSourceUnqueueBuffers(source, 1, one);
                    add(al, from, source, one.get(0), s, b, one);
                }
                if (al.alGetError() != AL.AL_NO_ERROR) throw new IllegalStateException("the sound has stopped");
                if (al.alGetSourcei(source, AL.AL_SOURCE_STATE) != AL.AL_PLAYING) al.alSourcePlay(source); // it ran dry
            }
        } finally { device.destroyALC(); }
    }

    private static void add(AL al, Mixer from, int source, int buffer, short[] s, ByteBuffer b, IntBuffer one) {
        from.mix(s);
        b.clear();
        b.asShortBuffer().put(s);
        al.alBufferData(buffer, AL.AL_FORMAT_STEREO16, b, s.length * 2, Mixer.RATE);
        one.clear();
        one.put(0, buffer);
        al.alSourceQueueBuffers(source, 1, one);
    }
}
