package oiandroid.app;

import android.content.Context;
import java.io.File;

/** Where the app keeps things. All of it is its own; the player's copy of the game is only read. */
final class AppDirs {
    private AppDirs() { }

    /** The game's files. */
    static File game(Context c) { return new File(c.getFilesDir(), "game"); }
    /** Saved games, settings, players and lessons. */
    static File data(Context c) { return new File(c.getFilesDir(), "openisle"); }

    static boolean ready(Context c) { return GameFiles.isGame(game(c)); }
}
