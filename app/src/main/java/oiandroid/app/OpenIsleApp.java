package oiandroid.app;

import android.app.Application;
import com.jme3.util.BufferAllocatorFactory;
import java.util.logging.Level;
import java.util.logging.Logger;
import oiandroid.awt.Platform;

public final class OpenIsleApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        System.setProperty("openisle.data", AppDirs.data(this).getPath());
        System.setProperty("user.name", "Player");
        // Outside of Java's own memory, of which Android gives an app little
        System.setProperty(BufferAllocatorFactory.PROPERTY_BUFFER_ALLOCATOR_IMPLEMENTATION, "com.jme3.util.AndroidNativeBufferAllocator");
        Logger.getLogger("com.jme3").setLevel(Level.WARNING);
        Platform.Current.set(new AndroidPlatform());
        Thread.UncaughtExceptionHandler system = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> {
            org.openisle.app.Window.note(e);
            // As on a PC, only what it was doing ends with it: a sound that can't be read is no reason to lose the game
            String name = thread.getName();
            if (!(e instanceof OutOfMemoryError) && (name.equals("sound files") || name.equals("temple rooms"))) return;
            if (system != null) system.uncaughtException(thread, e);
        });
    }
}
