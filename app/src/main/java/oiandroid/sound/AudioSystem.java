package oiandroid.sound;

/** The second way to be heard on a desktop. Android has only one, in JmeSpeakers. */
public final class AudioSystem {
    private AudioSystem() { }
    public static SourceDataLine getSourceDataLine(AudioFormat f) throws LineUnavailableException { throw new LineUnavailableException("not on Android"); }
}
