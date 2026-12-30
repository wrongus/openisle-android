package oiandroid.app;

import android.annotation.TargetApi;
import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;
import android.os.Debug;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Why the game has closed. Android itself keeps the reasons, also those that the game can't write down any more. */
final class Report {
    static final String FILE = "report.txt", LAST = "last.txt";

    private Report() { }

    private static String time(long t) { return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date(t)); }

    private static void write(File to, String s) throws IOException {
        File folder = to.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("No folder for notes");
        try (Writer w = new OutputStreamWriter(new FileOutputStream(to), StandardCharsets.UTF_8)) { w.write(s); }
    }

    /** What the game was doing, every few seconds: what is left if it ends without a word. */
    static void still(Context c, String doing) {
        Runtime r = Runtime.getRuntime();
        try {
            write(new File(AppDirs.data(c), LAST), time(System.currentTimeMillis()) + "\n" + doing + "\nJava memory " + (r.totalMemory() - r.freeMemory() >> 20) + " of " + (r.maxMemory() >> 20)
                    + " MB, native " + (Debug.getNativeHeapAllocatedSize() >> 20) + " MB, all " + (Debug.getPss() >> 10) + " MB\n");
        } catch (IOException e) { /* the game matters more */ }
    }

    /** One line for the start screen if the game ended badly after this time; otherwise null. */
    static String trouble(Context c, long after) {
        if (Build.VERSION.SDK_INT < 30) return null;
        return troubleSince(c, after);
    }

    @TargetApi(30)
    private static String troubleSince(Context c, long after) {
        for (ApplicationExitInfo i : exits(c)) {
            if (!i.getProcessName().endsWith(":game")) continue;
            if (i.getTimestamp() <= after) return null;
            switch (i.getReason()) {
                case ApplicationExitInfo.REASON_CRASH: return "an error in the app";
                case ApplicationExitInfo.REASON_CRASH_NATIVE: return "a crash in the graphics or sound system";
                case ApplicationExitInfo.REASON_ANR: return "it had stopped answering";
                case ApplicationExitInfo.REASON_LOW_MEMORY: return "the phone ran out of memory";
                default: return null;              // closed by the player, or by itself as it should
            }
        }
        return null;
    }

    @TargetApi(30)
    private static List<ApplicationExitInfo> exits(Context c) {
        return ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getHistoricalProcessExitReasons(c.getPackageName(), 0, 12);
    }

    static void make(Context c) throws IOException {
        StringBuilder s = new StringBuilder("OpenIsle for Android, " + Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE + " (" + Build.VERSION.SDK_INT + "), "
                + (Build.VERSION.SDK_INT >= 31 ? Build.SOC_MODEL : Build.HARDWARE) + "\n" + time(System.currentTimeMillis()) + "\n");
        if (Build.VERSION.SDK_INT >= 30) reasons(c, s); else s.append("This Android keeps no reasons.\n");
        write(new File(AppDirs.data(c), FILE), s.toString());
    }

    @TargetApi(30)
    private static void reasons(Context c, StringBuilder s) {
        for (ApplicationExitInfo i : exits(c)) {
            s.append("\n==== ").append(time(i.getTimestamp())).append(' ').append(i).append('\n');
            int r = i.getReason();
            if (r != ApplicationExitInfo.REASON_CRASH_NATIVE && r != ApplicationExitInfo.REASON_ANR && r != ApplicationExitInfo.REASON_CRASH) continue;
            try (InputStream in = i.getTraceInputStream()) {
                if (in == null) { s.append("(no trace)\n"); continue; }
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] b = new byte[16384];
                for (int n; out.size() < 3 << 20 && (n = in.read(b)) > 0; ) out.write(b, 0, n);
                s.append(words(out.toByteArray()));
            } catch (IOException e) { s.append("(").append(e).append(")\n"); }
        }
    }

    /** A native crash comes in a form for machines; the names in it are all that is needed. */
    static String words(byte[] b) {
        StringBuilder s = new StringBuilder();
        int from = 0;
        for (int i = 0; i <= b.length && s.length() < 200_000; i++) {
            boolean letter = i < b.length && (b[i] >= 32 && b[i] < 127 || b[i] == '\n' || b[i] == '\t');
            if (letter) continue;
            if (i - from >= 5) s.append(new String(b, from, i - from, StandardCharsets.US_ASCII)).append('\n');
            from = i + 1;
        }
        return s.toString();
    }
}
