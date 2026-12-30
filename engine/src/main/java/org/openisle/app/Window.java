package org.openisle.app;

import com.jme3.input.KeyInput;
import com.jme3.input.MouseInput;
import com.jme3.input.RawInputListener;
import com.jme3.input.event.JoyAxisEvent;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.input.event.TouchEvent;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.system.JmeSystem;
import com.jme3.system.SystemListener;
import com.jme3.system.lwjgl.LwjglWindow;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.event.MouseMotionListener;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVidMode;
import org.openisle.render.JmeBrush;
import org.openisle.render.JmeRenderer;

/** The game in a window of jMonkeyEngine's: its loop, its mouse and keyboard, its screen. */
final class Window implements SystemListener, RawInputListener {
    private final Library library;
    private final List<GameFolder.GameMap> maps;
    private final JmeContext context;
    private final CountDownLatch ready = new CountDownLatch(1);
    private volatile Throwable trouble;
    private JmeRenderer renderer;
    private JmeBrush brush;
    private Viewer viewer;
    private MouseInput mouse;
    private KeyInput keys;
    private long handle;
    private int width = 1280, height = 720;
    private float scale = 1;
    private final ConcurrentLinkedQueue<Runnable> waiting = new ConcurrentLinkedQueue<>();

    /** Opens it, or says why it can't be done here. */
    static Window open(Library library, List<GameFolder.GameMap> maps) throws IOException {
        Window w;
        try { w = new Window(library, maps); } catch (RuntimeException | LinkageError e) { throw new IOException(e.toString(), e); }
        try { if (!w.ready.await(60, TimeUnit.SECONDS)) throw new IOException("the graphics card did not answer"); } catch (InterruptedException e) { throw new IOException(e); }
        if (w.trouble != null) { try { w.context.destroy(false); } catch (RuntimeException e) { /* gone already */ } throw new IOException(w.trouble.toString(), w.trouble); }
        return w;
    }

    /** The one that is open, for tests. */
    static Window current;

    private Window(Library library, List<GameFolder.GameMap> maps) {
        current = this;
        this.library = library;
        this.maps = maps;
        java.util.logging.Logger.getLogger("com.jme3").setLevel(java.util.logging.Level.SEVERE);
        org.lwjgl.system.Configuration.MEMORY_ALLOCATOR.set("system"); // one library fewer to carry
        AppSettings s = new AppSettings(true);
        s.setRenderer(AppSettings.LWJGL_OPENGL32);
        s.setTitle("OpenIsle");
        s.setWindowSize(width, height);
        s.setResizable(true);
        s.setVSync(true);
        s.setFrameRate(200);                       // where the screen doesn't set the pace
        s.setGammaCorrection(false);
        s.setAudioRenderer(null);
        s.setDepthBits(0);
        try (java.io.InputStream in = Viewer.class.getResourceAsStream("icon.png")) {
            if (in != null) { BufferedImage i = javax.imageio.ImageIO.read(in), t = new BufferedImage(i.getWidth(), i.getHeight(), BufferedImage.TYPE_INT_ARGB); t.getGraphics().drawImage(i, 0, 0, null); s.setIcons(new Object[] {t}); }
        } catch (IOException e) { /* a plain one, then */ }
        context = JmeSystem.newContext(s, JmeContext.Type.Display);
        context.setSystemListener(this);
        context.create(false);
    }

    /** Has it done in the game's own turn. */
    void later(Runnable r) { waiting.add(r); }
    void title(String s) { context.setTitle(s); }
    void close() { context.destroy(false); System.exit(0); }
    String card() { return renderer.card; }
    Viewer viewer() { return viewer; }
    /** Where the window's picture begins on the screen, and how many of its dots make one of the game's. */
    float[] corner() { int[] x = new int[1], y = new int[1]; GLFW.glfwGetWindowPos(handle, x, y); return new float[] {x[0], y[0], scale}; }

    // ---- jMonkeyEngine's side

    @Override public void initialize() {
        try {
            handle = ((LwjglWindow) context).getWindowHandle();
            renderer = JmeRenderer.on(context.getRenderer());
            if (renderer.card.matches(".*(llvmpipe|softpipe|SwiftShader|GDI Generic|Basic Render).*") && System.getProperty("openisle.card") == null) throw new IOException("there is only a pretend one here (" + renderer.card + ")");
            brush = renderer.brush();
            float[] sx = {1}, sy = {1};
            GLFW.glfwGetWindowContentScale(handle, sx, sy);
            scale = Math.max(1, Math.min(4, sx[0]));
            if (scale > 1) GLFW.glfwSetWindowSize(handle, Math.round(1280 * scale), Math.round(720 * scale));
            mouse = context.getMouseInput();
            keys = context.getKeyInput();
            mouse.setInputListener(this);
            keys.setInputListener(this);
            mouse.initialize();
            keys.initialize();
            size();
            viewer = new Viewer(library, maps, this, renderer);
            viewer.setSize(Math.round(width / scale), Math.round(height / scale));
            if (viewer.handed()) GLFW.glfwSetInputMode(handle, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_HIDDEN);
            if (library.setting("fullscreen", 0) > 0) fullscreen();
            viewer.startUp();
        } catch (Throwable t) { trouble = t; }
        ready.countDown();
    }

    private void size() {
        int[] w = new int[1], h = new int[1];
        GLFW.glfwGetFramebufferSize(handle, w, h);
        width = w[0];
        height = h[0];
    }

    @Override public void update() {
        if (viewer == null || trouble != null) return;
        try {
            renderer.fresh();
            for (Runnable r; (r = waiting.poll()) != null; ) r.run();
            mouse.update();
            keys.update();
            size();
            if (width < 16 || height < 16) { Thread.sleep(50); return; } // put away
            int w = Math.round(width / scale), h = Math.round(height / scale);
            if (viewer.getWidth() != w || viewer.getHeight() != h) viewer.setSize(w, h);
            viewer.tick();
            if (viewer.aiming() != grabbed) {      // the pointer has no edge to run into while a view is being aimed
                grabbed = !grabbed;
                GLFW.glfwSetInputMode(handle, GLFW.GLFW_CURSOR, grabbed ? GLFW.GLFW_CURSOR_DISABLED : viewer.handed() ? GLFW.GLFW_CURSOR_HIDDEN : GLFW.GLFW_CURSOR_NORMAL);
            }
            brush.begin(width, height, scale);
            viewer.paintComponent(brush.create());
            brush.end();
        } catch (Throwable t) { Main.note(t); }
    }

    @Override public void reshape(int w, int h) { }
    @Override public void requestClose(boolean esc) { close(); }
    @Override public void gainFocus() { }
    @Override public void loseFocus() {
        held = 0;
        if (viewer != null) for (FocusListener l : viewer.getFocusListeners()) l.focusLost(new FocusEvent(viewer, FocusEvent.FOCUS_LOST));
    }
    @Override public void destroy() { }
    @Override public void handleError(String what, Throwable t) {
        if (ready.getCount() == 0) { Main.note(t == null ? new IOException(what) : t); return; }
        trouble = t == null ? new IOException(what) : t;
        ready.countDown();
    }

    // ---- the whole screen or a part of it

    private boolean full;
    private final int[] place = new int[4];

    private void fullscreen() {
        full = !full;
        long m = GLFW.glfwGetPrimaryMonitor();
        GLFWVidMode v = GLFW.glfwGetVideoMode(m);
        if (v == null) { full = false; return; }
        if (full) {
            int[] a = new int[1], b = new int[1];
            GLFW.glfwGetWindowPos(handle, a, b); place[0] = a[0]; place[1] = b[0];
            GLFW.glfwGetWindowSize(handle, a, b); place[2] = a[0]; place[3] = b[0];
            GLFW.glfwSetWindowMonitor(handle, m, 0, 0, v.width(), v.height(), v.refreshRate());
        } else GLFW.glfwSetWindowMonitor(handle, 0, place[0], place[1], place[2], place[3], GLFW.GLFW_DONT_CARE);
        GLFW.glfwSwapInterval(1);
        library.setting("fullscreen", full ? 1 : 0);
    }

    // ---- mouse and keyboard, as the game is used to hearing of them

    private int held, clicks, atX, atY;
    private long clicked;
    private static final int[] MASKS = {InputEvent.BUTTON1_DOWN_MASK, InputEvent.BUTTON3_DOWN_MASK, InputEvent.BUTTON2_DOWN_MASK};

    private void place(int x, int y) { atX = Math.round(x / scale); atY = Math.round((height - y) / scale); }
    private int mods() { int m = 0; for (int i = 0; i < 3; i++) if ((held >> i & 1) != 0) m |= MASKS[i]; return m; }

    @Override public void onMouseMotionEvent(MouseMotionEvent e) {
        place(e.getX(), e.getY());
        long now = System.currentTimeMillis();
        if (grabbed) viewer.aim(e.getDX(), -e.getDY());
        if (e.getDX() != 0 || e.getDY() != 0) {
            MouseEvent m = new MouseEvent(viewer, held != 0 ? MouseEvent.MOUSE_DRAGGED : MouseEvent.MOUSE_MOVED, now, mods(), atX, atY, 0, false);
            for (MouseMotionListener l : viewer.getMouseMotionListeners()) if (held != 0) l.mouseDragged(m); else l.mouseMoved(m);
        }
        if (e.getDeltaWheel() != 0) {
            double turns = -e.getDeltaWheel() / 120.0;
            MouseWheelEvent m = new MouseWheelEvent(viewer, MouseEvent.MOUSE_WHEEL, now, mods(), atX, atY, atX, atY, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, (int) Math.signum(turns), turns);
            for (MouseWheelListener l : viewer.getMouseWheelListeners()) l.mouseWheelMoved(m);
        }
    }

    @Override public void onMouseButtonEvent(MouseButtonEvent e) {
        int b = e.getButtonIndex();
        if (b < 0 || b > 2) return;
        int wasX = atX, wasY = atY;
        place(e.getX(), e.getY());
        long now = System.currentTimeMillis();
        if (e.isPressed()) {
            clicks = now - clicked < 400 && Math.hypot(atX - wasX, atY - wasY) < 5 && b == lastButton ? clicks + 1 : 1;
            clicked = now;
            lastButton = b;
            held |= 1 << b;
        } else if ((held >> b & 1) == 0) return; else held &= ~(1 << b);
        MouseEvent m = new MouseEvent(viewer, e.isPressed() ? MouseEvent.MOUSE_PRESSED : MouseEvent.MOUSE_RELEASED, now, mods(), atX, atY, clicks, false, b == 0 ? MouseEvent.BUTTON1 : b == 1 ? MouseEvent.BUTTON3 : MouseEvent.BUTTON2);
        for (MouseListener l : viewer.getMouseListeners()) if (e.isPressed()) l.mousePressed(m); else l.mouseReleased(m);
    }
    private int lastButton = -1;
    private boolean grabbed;

    private boolean alt;

    @Override public void onKeyEvent(KeyInputEvent e) {
        int c = e.getKeyCode();
        if (c == KeyInput.KEY_LMENU || c == KeyInput.KEY_RMENU) alt = e.isPressed();
        if (e.isPressed() && !e.isRepeating() && (c == KeyInput.KEY_F11 || alt && c == KeyInput.KEY_RETURN)) { fullscreen(); return; }
        int code = CODES.getOrDefault(c, KeyEvent.VK_UNDEFINED);
        char k = e.getKeyChar() == 0 ? KeyEvent.CHAR_UNDEFINED : e.getKeyChar();
        KeyEvent m = new KeyEvent(viewer, e.isPressed() ? KeyEvent.KEY_PRESSED : KeyEvent.KEY_RELEASED, System.currentTimeMillis(), 0, code, k);
        for (KeyListener l : viewer.getKeyListeners()) if (e.isPressed()) l.keyPressed(m); else l.keyReleased(m);
    }

    private static final Map<Integer, Integer> CODES = new HashMap<>();
    static {
        // Both number their keys by name, KEY_A and VK_A, but not alike.
        for (java.lang.reflect.Field f : KeyInput.class.getFields()) if (f.getName().matches("KEY_([A-Z0-9]|F\\d+|NUMPAD\\d)")) try {
            CODES.put(f.getInt(null), KeyEvent.class.getField("VK_" + f.getName().substring(4)).getInt(null));
        } catch (ReflectiveOperationException e) { /* there is no such key here */ }
        int[][] more = {{KeyInput.KEY_ESCAPE, KeyEvent.VK_ESCAPE}, {KeyInput.KEY_RETURN, KeyEvent.VK_ENTER}, {KeyInput.KEY_NUMPADENTER, KeyEvent.VK_ENTER}, {KeyInput.KEY_SPACE, KeyEvent.VK_SPACE}, {KeyInput.KEY_BACK, KeyEvent.VK_BACK_SPACE},
            {KeyInput.KEY_TAB, KeyEvent.VK_TAB}, {KeyInput.KEY_UP, KeyEvent.VK_UP}, {KeyInput.KEY_DOWN, KeyEvent.VK_DOWN}, {KeyInput.KEY_LEFT, KeyEvent.VK_LEFT}, {KeyInput.KEY_RIGHT, KeyEvent.VK_RIGHT},
            {KeyInput.KEY_PGUP, KeyEvent.VK_PAGE_UP}, {KeyInput.KEY_PGDN, KeyEvent.VK_PAGE_DOWN}, {KeyInput.KEY_HOME, KeyEvent.VK_HOME}, {KeyInput.KEY_END, KeyEvent.VK_END}, {KeyInput.KEY_DELETE, KeyEvent.VK_DELETE},
            {KeyInput.KEY_LSHIFT, KeyEvent.VK_SHIFT}, {KeyInput.KEY_RSHIFT, KeyEvent.VK_SHIFT}, {KeyInput.KEY_LCONTROL, KeyEvent.VK_CONTROL}, {KeyInput.KEY_RCONTROL, KeyEvent.VK_CONTROL},
            {KeyInput.KEY_ADD, KeyEvent.VK_ADD}, {KeyInput.KEY_SUBTRACT, KeyEvent.VK_SUBTRACT}, {KeyInput.KEY_EQUALS, KeyEvent.VK_EQUALS}, {KeyInput.KEY_MINUS, KeyEvent.VK_MINUS}};
        for (int[] m : more) CODES.put(m[0], m[1]);
    }

    @Override public void beginInput() { }
    @Override public void endInput() { }
    @Override public void onJoyAxisEvent(JoyAxisEvent e) { }
    @Override public void onJoyButtonEvent(JoyButtonEvent e) { }
    @Override public void onTouchEvent(TouchEvent e) { }
}
