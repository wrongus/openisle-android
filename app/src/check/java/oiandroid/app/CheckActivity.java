package oiandroid.app;

import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import oiandroid.awt.Color;
import oiandroid.awt.Font;
import oiandroid.awt.Graphics2D;
import oiandroid.awt.image.BufferedImage;
import oiandroid.input.Mouse;

/** Only in the "check" build, which runs on an emulator without the game: plays on an island of our own with made-up touches. */
public final class CheckActivity extends GameActivity {
    private int frame;
    private long since;
    private boolean ended;

    private void say(String s) { Log.i("CHECK", s); }

    private void copy(String from, File to) throws IOException {
        String[] all = getAssets().list(from);
        if (all != null && all.length > 0) { to.mkdirs(); for (String n : all) copy(from + "/" + n, new File(to, n)); return; }
        try (InputStream in = getAssets().open(from); OutputStream out = new FileOutputStream(to)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
    }

    @Override protected File folder() { return new File(getFilesDir(), "island"); }
    @Override protected boolean allowed() {
        try { copy("island", folder()); return true; } catch (IOException e) { Log.e("CHECK", "no island", e); return false; }
    }

    private void letters() {
        BufferedImage im = new BufferedImage(200, 40, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = im.createGraphics();
        g.setFont(new Font(Font.SERIF, Font.BOLD, 24));
        g.setColor(Color.WHITE);
        g.drawString("OpenIsle", 4, 30);
        int ink = 0;
        for (int c : im.getRGB(0, 0, 200, 40, null, 0, 200)) if (c >>> 24 > 128) ink++;
        say(ink > 200 && ink < 3000 ? "ok: letters" : "FAILED: letters, " + ink + " dots");
    }

    private void touch(int action, float x, float y) {
        runOnUiThread(() -> {
            long now = SystemClock.uptimeMillis();
            if (action == MotionEvent.ACTION_DOWN) since = now;
            MotionEvent e = MotionEvent.obtain(since, now, action, x * view.getWidth(), y * view.getHeight(), 0);
            view.dispatchTouchEvent(e);
            e.recycle();
        });
    }

    @Override
    protected void each() {
        if (ended) return;
        int where = game.where(), f = ++frame;
        if (f == 1) { say("drawing with " + game.card()); letters(); }
        if (f < 1500 && where != Mouse.MENU && f < 60) { if (f == 59 && where == 0) frame = 1; return; }
        if (f == 60) say("ok: started, " + where);
        if (f == 90) touch(MotionEvent.ACTION_DOWN, 0.39f, 0.565f); // the ape
        if (f == 94) touch(MotionEvent.ACTION_UP, 0.39f, 0.565f);
        if (f == 130) say(where == Mouse.LAND ? "ok: a tap answers a question" : "FAILED: still " + where);
        if (f == 140) touch(MotionEvent.ACTION_DOWN, 0.5f, 0.6f);
        if (f > 140 && f < 160) touch(MotionEvent.ACTION_MOVE, 0.5f - (f - 140) * 0.01f, 0.6f);
        if (f == 160) touch(MotionEvent.ACTION_UP, 0.31f, 0.6f);
        if (f == 200) say("look: land");
        if (f == 400) key(27);
        if (f == 420) say(where == Mouse.MENU ? "ok: menu" : "FAILED: no menu but " + where);
        if (f == 430) say("look: menu");
        if (f == 700) { ended = true; try { Report.make(this); } catch (IOException e) { say("FAILED: " + e); } say("FINISHED"); }
    }
}
