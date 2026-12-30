package oiandroid.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.jme3.renderer.android.AndroidGL;
import com.jme3.renderer.opengl.GLRenderer;
import com.jme3.system.JmeSystem;
import com.jme3.system.android.JmeAndroidSystem;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;
import oiandroid.input.Fingers;
import oiandroid.input.Mouse;
import oiandroid.input.Pad;
import org.openisle.app.Window;
import org.openisle.audio.JmeSpeakers;

/**
 * Shows the game. It has a process of its own (see the manifest), as the engine keeps much in static fields and can't
 * start twice in one.
 */
public class GameActivity extends Activity implements GLSurfaceView.Renderer {
    /** How many of the game's own dots fit on the screen from top to bottom: fewer make everything larger. */
    static final String LINES = "lines";
    /** How many rows of dots are drawn; 0 for all the screen has. */
    static final String SHARPNESS = "sharpness";

    GLSurfaceView view;
    private ControlsView controls;
    private TextView loading;
    private int lines, sharpness;
    private float ratioX = 1, ratioY = 1;          // the game's dots for one of the screen's
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Dialog open;

    // The drawing thread's
    private GLRenderer gl;
    protected Window game;
    private Fingers fingers;
    private Pad pad;
    private long last;
    private int wrong;

    // For both
    private volatile boolean running, failed, padUsed, writing;
    private volatile int where;
    private volatile String asked, what = "starting";
    private int pictures;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(null);
        if (!allowed()) { finish(); return; }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        lines = Math.max(360, Math.min(1080, getIntent().getIntExtra(LINES, 600)));
        sharpness = getIntent().getIntExtra(SHARPNESS, 1080);
        JmeSystem.setSystemDelegate(new JmeAndroidSystem());

        view = new GLSurfaceView(this);
        view.setEGLContextClientVersion(3);
        view.setEGLConfigChooser(8, 8, 8, 0, 0, 0);
        view.setPreserveEGLContextOnPause(true);
        view.setRenderer(this);
        view.setOnTouchListener((v, e) -> touch(e));
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) v.post(this::size);
        });

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.addView(view);
        controls = new ControlsView(this);
        root.addView(controls);
        loading = Look.text(this, "Loading\u2026", 20, Look.SAND);
        loading.setGravity(Gravity.CENTER);
        loading.setBackgroundColor(Color.BLACK);
        root.addView(loading);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            DisplayCutout c = insets.getDisplayCutout();
            int edge = Look.dp(this, 6);           // the buttons keep away from the camera; the game goes on behind it
            controls.setPadding(edge + (c == null ? 0 : c.getSafeInsetLeft()), edge, edge + (c == null ? 0 : c.getSafeInsetRight()), edge);
            return insets.consumeSystemWindowInsets();
        });
        setContentView(root);
        hideBars();
        ui.post(watch);
    }

    /** For the build that tries itself out. */
    protected boolean allowed() { return AppDirs.ready(this); }
    protected java.io.File folder() { return AppDirs.game(this); }
    /** Before each picture, on the drawing thread. */
    protected void each() throws Exception { }

    private void size() {
        int w = view.getWidth(), h = view.getHeight();
        if (w <= 0 || h <= 0) return;
        float k = sharpness <= 0 ? 1 : Math.min(1, (float) sharpness / Math.min(w, h));
        view.getHolder().setFixedSize(Math.round(w * k), Math.round(h * k));
    }

    @SuppressWarnings("deprecation")
    private void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    /** The buttons follow the game a few times a second. */
    private final Runnable watch = new Runnable() {
        @Override public void run() {
            if (isFinishing()) return;
            if (running && loading.getVisibility() == View.VISIBLE) loading.setVisibility(View.GONE);
            controls.update(running ? where : 0, writing, padUsed);
            if (writing && asked == null) write();
            if (!writing) asked = null;
            if (running && ++looked % 40 == 0) {   // about every five seconds
                String doing = what;
                new Thread(() -> Report.still(GameActivity.this, doing), "notes").start();
            }
            ui.postDelayed(this, 120);
        }
        private int looked;
    };

    // ---- the drawing thread

    @Override
    public void onSurfaceCreated(GL10 unused, EGLConfig config) {
        if (gl == null || failed) return;
        try { game.lost(); } catch (RuntimeException e) { fail(e); }
    }

    @Override
    public void onSurfaceChanged(GL10 unused, int width, int height) {
        if (failed) return;
        float scale = (float) height / lines;
        int vw = view.getWidth(), vh = view.getHeight();
        ratioX = vw == 0 ? 1 : width / scale / vw;
        ratioY = vh == 0 ? 1 : height / scale / vh;
        if (gl != null) { game.size(width, height, scale); return; }
        try {
            AndroidGL g = new AndroidGL();
            gl = new GLRenderer(g, g, g);
            gl.initialize();
            game = new Window(folder().toPath(), this::finish);
            fingers = new Fingers(game, () -> runOnUiThread(() -> view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)));
            fingers.slop(ViewConfiguration.get(this).getScaledTouchSlop() * ratioX);
            pad = new Pad(game);
            game.begin(gl, width, height, scale);
            last = System.nanoTime();
            running = true;
        } catch (Throwable e) { fail(e); }
    }

    @Override
    public void onDrawFrame(GL10 unused) {
        if (!running || failed) return;
        try {
            long now = System.nanoTime();
            float dt = Math.min(0.1f, (now - last) / 1e9f);
            last = now;
            fingers.step(SystemClock.uptimeMillis());
            pad.step(dt);
            each();
            game.draw();
            where = game.where();
            writing = game.writing() != null;
            if (++pictures % 60 == 0) what = game.doing() + ", picture " + pictures;
            wrong = 0;
        } catch (Throwable e) {                    // one bad picture is no reason to stop
            Window.note(e);
            if (++wrong > 30 || e instanceof OutOfMemoryError) fail(e);
        }
    }

    private void fail(Throwable e) {
        failed = true;
        Window.note(e);
        String what = e instanceof OutOfMemoryError ? "The phone ran out of memory." : String.valueOf(e.getMessage() == null ? e : e.getMessage());
        runOnUiThread(() -> show(new AlertDialog.Builder(this).setTitle("The game has stopped").setMessage(what + "\n\nThe start screen can share the details.")
                .setCancelable(false).setPositiveButton("Close", (d, w) -> finish()).create()));
    }

    // ---- fingers, a mouse, keys and controllers

    private boolean touch(MotionEvent e) {
        if (!running) return true;
        padUsed = false;
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE) return mouse(e);
        int a = e.getActionMasked(), i = e.getActionIndex(), id = e.getPointerId(i);
        long t = e.getEventTime();
        float x = e.getX(i) * ratioX, y = e.getY(i) * ratioY;
        switch (a) {
            case MotionEvent.ACTION_DOWN: case MotionEvent.ACTION_POINTER_DOWN: game.later(() -> { pad.rest(); fingers.down(id, x, y, t); }); break;
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_POINTER_UP: game.later(() -> fingers.up(id, x, y, t)); break;
            case MotionEvent.ACTION_CANCEL: game.later(fingers::cancel); break;
            case MotionEvent.ACTION_MOVE:
                for (int k = 0; k < e.getPointerCount(); k++) {
                    int p = e.getPointerId(k);
                    float px = e.getX(k) * ratioX, py = e.getY(k) * ratioY;
                    game.later(() -> fingers.move(p, px, py, t));
                }
                break;
            default: break;
        }
        return true;
    }

    private int buttons;

    /** A real mouse is just that. */
    private boolean mouse(MotionEvent e) {
        float x = e.getX() * ratioX, y = e.getY() * ratioY, wheel = e.getActionMasked() == MotionEvent.ACTION_SCROLL ? -e.getAxisValue(MotionEvent.AXIS_VSCROLL) : 0;
        int now = e.getActionMasked() == MotionEvent.ACTION_CANCEL ? 0 : e.getButtonState(), was = buttons;
        buttons = now;
        game.later(() -> {
            game.move(x, y);
            int[] masks = {MotionEvent.BUTTON_PRIMARY, MotionEvent.BUTTON_TERTIARY, MotionEvent.BUTTON_SECONDARY};
            for (int b = 1; b <= 3; b++) {
                boolean on = (now & masks[b - 1]) != 0;
                if (on == ((was & masks[b - 1]) != 0)) continue;
                if (on) game.press(b, clicks(b, x, y)); else game.release(b);
            }
            if (wheel != 0) game.wheel(wheel);
        });
        return true;
    }

    private long clicked;
    private int clickedWith;
    private float clickedX, clickedY;

    private int clicks(int b, float x, float y) {
        long now = SystemClock.uptimeMillis();
        boolean twice = b == clickedWith && now - clicked < 400 && Math.hypot(x - clickedX, y - clickedY) < 6;
        clicked = twice ? 0 : now;
        clickedWith = b;
        clickedX = x;
        clickedY = y;
        return twice ? 2 : 1;
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if (running && e.isFromSource(InputDevice.SOURCE_MOUSE) && (e.getActionMasked() == MotionEvent.ACTION_HOVER_MOVE || e.getActionMasked() == MotionEvent.ACTION_SCROLL)) return mouse(e);
        if (!running || !e.isFromSource(InputDevice.SOURCE_JOYSTICK) || e.getActionMasked() != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(e);
        float lx = e.getAxisValue(MotionEvent.AXIS_X), ly = e.getAxisValue(MotionEvent.AXIS_Y), rx = e.getAxisValue(MotionEvent.AXIS_Z), ry = e.getAxisValue(MotionEvent.AXIS_RZ);
        float lt = Math.max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)), rt = Math.max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS));
        int hx = Math.round(e.getAxisValue(MotionEvent.AXIS_HAT_X)), hy = Math.round(e.getAxisValue(MotionEvent.AXIS_HAT_Y));
        if (Math.abs(lx) + Math.abs(ly) + Math.abs(rx) + Math.abs(ry) > 0.3f || lt + rt > 0.2f || hx != 0 || hy != 0) padUsed = true;
        game.later(() -> { pad.sticks(lx, ly, rx, ry, lt, rt); hat(hx, hy); });
        return true;
    }

    private int hatX, hatY;                        // the drawing thread's

    private void hat(int x, int y) {
        if (x != hatX) { if (hatX != 0) pad.button(hatX < 0 ? Pad.Button.LEFT : Pad.Button.RIGHT, false); if (x != 0) pad.button(x < 0 ? Pad.Button.LEFT : Pad.Button.RIGHT, true); }
        if (y != hatY) { if (hatY != 0) pad.button(hatY < 0 ? Pad.Button.UP : Pad.Button.DOWN, false); if (y != 0) pad.button(y < 0 ? Pad.Button.UP : Pad.Button.DOWN, true); }
        hatX = x;
        hatY = y;
    }

    private static Pad.Button padButton(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_BUTTON_A: return Pad.Button.A;
            case KeyEvent.KEYCODE_BUTTON_B: return Pad.Button.B;
            case KeyEvent.KEYCODE_BUTTON_X: return Pad.Button.X;
            case KeyEvent.KEYCODE_BUTTON_Y: return Pad.Button.Y;
            case KeyEvent.KEYCODE_BUTTON_L1: return Pad.Button.L1;
            case KeyEvent.KEYCODE_BUTTON_R1: return Pad.Button.R1;
            case KeyEvent.KEYCODE_BUTTON_START: return Pad.Button.START;
            case KeyEvent.KEYCODE_BUTTON_SELECT: return Pad.Button.SELECT;
            case KeyEvent.KEYCODE_BUTTON_THUMBL: return Pad.Button.L3;
            case KeyEvent.KEYCODE_BUTTON_THUMBR: return Pad.Button.R3;
            default: return null;
        }
    }

    /** The game counts keys as desktop Java does. */
    static int code(int k) {
        if (k >= KeyEvent.KEYCODE_A && k <= KeyEvent.KEYCODE_Z) return 'A' + k - KeyEvent.KEYCODE_A;
        if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) return '0' + k - KeyEvent.KEYCODE_0;
        if (k >= KeyEvent.KEYCODE_F1 && k <= KeyEvent.KEYCODE_F12) return oiandroid.awt.event.KeyEvent.VK_F1 + k - KeyEvent.KEYCODE_F1;
        switch (k) {
            case KeyEvent.KEYCODE_ESCAPE: return oiandroid.awt.event.KeyEvent.VK_ESCAPE;
            case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER: return oiandroid.awt.event.KeyEvent.VK_ENTER;
            case KeyEvent.KEYCODE_SPACE: return oiandroid.awt.event.KeyEvent.VK_SPACE;
            case KeyEvent.KEYCODE_DEL: return oiandroid.awt.event.KeyEvent.VK_BACK_SPACE;
            case KeyEvent.KEYCODE_FORWARD_DEL: return oiandroid.awt.event.KeyEvent.VK_DELETE;
            case KeyEvent.KEYCODE_TAB: return oiandroid.awt.event.KeyEvent.VK_TAB;
            case KeyEvent.KEYCODE_DPAD_UP: return oiandroid.awt.event.KeyEvent.VK_UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return oiandroid.awt.event.KeyEvent.VK_DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT: return oiandroid.awt.event.KeyEvent.VK_LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return oiandroid.awt.event.KeyEvent.VK_RIGHT;
            case KeyEvent.KEYCODE_SHIFT_LEFT: case KeyEvent.KEYCODE_SHIFT_RIGHT: return oiandroid.awt.event.KeyEvent.VK_SHIFT;
            case KeyEvent.KEYCODE_CTRL_LEFT: case KeyEvent.KEYCODE_CTRL_RIGHT: return oiandroid.awt.event.KeyEvent.VK_CONTROL;
            case KeyEvent.KEYCODE_PAGE_UP: return oiandroid.awt.event.KeyEvent.VK_PAGE_UP;
            case KeyEvent.KEYCODE_PAGE_DOWN: return oiandroid.awt.event.KeyEvent.VK_PAGE_DOWN;
            case KeyEvent.KEYCODE_MOVE_HOME: return oiandroid.awt.event.KeyEvent.VK_HOME;
            case KeyEvent.KEYCODE_MOVE_END: return oiandroid.awt.event.KeyEvent.VK_END;
            case KeyEvent.KEYCODE_EQUALS: return oiandroid.awt.event.KeyEvent.VK_EQUALS;
            case KeyEvent.KEYCODE_MINUS: return oiandroid.awt.event.KeyEvent.VK_MINUS;
            case KeyEvent.KEYCODE_NUMPAD_ADD: return oiandroid.awt.event.KeyEvent.VK_ADD;
            case KeyEvent.KEYCODE_NUMPAD_SUBTRACT: return oiandroid.awt.event.KeyEvent.VK_SUBTRACT;
            default: return -1;
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (!running || e.getAction() == KeyEvent.ACTION_MULTIPLE) return super.dispatchKeyEvent(e);
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        boolean gamepad = e.isFromSource(InputDevice.SOURCE_GAMEPAD);
        Pad.Button b = padButton(e.getKeyCode());
        if (b != null) {
            padUsed = true;
            if (e.getRepeatCount() == 0) game.later(() -> pad.button(b, down));
            return true;
        }
        if (gamepad && e.getKeyCode() == KeyEvent.KEYCODE_BACK) return true; // some send this along with B
        int code = code(e.getKeyCode()), letter = e.getUnicodeChar();
        if (code < 0 && letter == 0 || e.getKeyCode() == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e);
        game.later(() -> game.key(Math.max(0, code), (char) letter, down));
        return true;
    }

    /** One of the engine's keys, pressed for a moment. */
    void key(int code) { if (running) game.later(() -> game.tap(code)); }
    /** The left mouse button, for what is aimed with it. */
    void fire(boolean down) { if (running) game.later(() -> { if (down) game.press(Mouse.LEFT, 1); else game.release(Mouse.LEFT); }); }
    void mode(Fingers.Mode m) { if (running) game.later(() -> fingers.mode(m)); }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (running && !failed) key(oiandroid.awt.event.KeyEvent.VK_ESCAPE); else super.onBackPressed();
    }

    void show(Dialog d) {
        if (isFinishing()) return;
        if (running) game.later(fingers::cancel);  // the letting go would go to the other window
        open = d;
        d.setOnDismissListener(x -> { open = null; hideBars(); });
        d.show();
    }

    /** The game has no keyboard of its own for its text fields. */
    void write() {
        if (open != null) return;
        asked = "";
        game.later(() -> { String now = game.writing(); if (now != null) runOnUiThread(() -> ask(now)); });
    }

    private void ask(String text) {
        EditText field = new EditText(this);
        field.setText(text);
        field.setSelectAllOnFocus(true);
        field.setSingleLine();
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        Button ok = new Button(this);
        ok.setText("OK");
        LinearLayout row = new LinearLayout(this); // one row at the top, as a keyboard leaves little room sideways
        int space = Look.dp(this, 12);
        row.setPadding(space, space / 2, space, space / 2);
        row.addView(field, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        row.addView(ok);
        AlertDialog d = new AlertDialog.Builder(this).setView(row).create();
        ok.setOnClickListener(v -> { String s = field.getText().toString(); game.later(() -> game.write(s)); d.dismiss(); });
        field.setOnEditorActionListener((v, action, event) -> ok.performClick());
        d.getWindow().setGravity(Gravity.TOP);
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        show(d);
        field.requestFocus();
    }

    // ---- coming and going

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) hideBars();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (view == null) return;
        JmeSpeakers.quiet(false);
        view.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (view == null) return;
        if (running && !failed) {                  // Android may end the app at any time from here on
            CountDownLatch saved = new CountDownLatch(1);
            view.queueEvent(() -> {
                try { fingers.cancel(); pad.release(); game.leave(); } catch (Throwable e) { Window.note(e); } finally { saved.countDown(); }
            });
            try { saved.await(3, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        JmeSpeakers.quiet(true);
        view.onPause();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
        if (isFinishing() && view != null) Process.killProcess(Process.myPid());
    }
}
