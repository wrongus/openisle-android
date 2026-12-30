package oiandroid.sound;

public interface SourceDataLine extends AutoCloseable {
    void open(AudioFormat f, int size) throws LineUnavailableException;
    void start();
    int write(byte[] b, int at, int n);
    boolean isOpen();
    @Override void close();
}
