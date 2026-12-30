package org.openisle.audio;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/** Sends what the Mixer has added up to the phone's speakers. */
public final class JmeSpeakers {
    private static final Object LOCK = new Object();
    private static boolean quiet;

    private JmeSpeakers() { }

    /** While the app is out of sight nothing sounds, and nothing goes on. */
    public static void quiet(boolean on) {
        synchronized (LOCK) { quiet = on; LOCK.notifyAll(); }
    }

    private static boolean isQuiet() { synchronized (LOCK) { return quiet; } }

    /** Goes on until the game closes. Fails if there is no way to be heard. */
    static void play(Mixer from) throws Exception {
        int least = AudioTrack.getMinBufferSize(Mixer.RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
        if (least <= 0) throw new IllegalStateException("no sound");
        AudioTrack track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(Mixer.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(Math.max(least, Mixer.BLOCK * 4 * 4))
                .setTransferMode(AudioTrack.MODE_STREAM).build();
        try {
            short[] s = new short[Mixer.BLOCK * 2];
            track.play();
            while (!from.closed()) {
                if (isQuiet()) {
                    track.pause();
                    synchronized (LOCK) { while (quiet && !from.closed()) LOCK.wait(500); }
                    track.play();
                    continue;
                }
                from.mix(s);
                for (int at = 0; at < s.length && !from.closed(); ) {
                    int n = track.write(s, at, s.length - at);
                    if (n < 0) throw new IllegalStateException("the sound has stopped: " + n); // the Mixer tries again another way
                    at += n;
                    if (n == 0) Thread.sleep(5); // it was paused in between
                }
            }
        } finally { track.release(); }
    }
}
