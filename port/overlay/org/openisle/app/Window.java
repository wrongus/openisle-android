package org.openisle.app;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import oiandroid.awt.event.FocusEvent;
import oiandroid.awt.event.FocusListener;
import oiandroid.awt.event.InputEvent;
import oiandroid.awt.event.KeyEvent;
import oiandroid.awt.event.KeyListener;
import oiandroid.awt.event.MouseEvent;
import oiandroid.awt.event.MouseListener;
import oiandroid.awt.event.MouseMotionListener;
import oiandroid.awt.event.MouseWheelEvent;
import oiandroid.awt.event.MouseWheelListener;
import oiandroid.input.Mouse;
import org.openisle.render.JmeBrush;
import org.openisle.render.JmeRenderer;
import org.openisle.start.Keys;

/**
 * The game on an Android screen. Takes the place of the desktop's window. Everything but later() belongs to the
 * thread that draws.
 */
public final class Window implements Mouse {
    /** What the game asks of the app around it. */
    public interface Host {
        void close();
    }

    private final Library library;
    private final List<GameFolder.GameMap> maps;
    private final Host host;
    private final ConcurrentLinkedQueue<Runnable> waiting = new ConcurrentLinkedQueue<>();
    private com.jme3.renderer.Renderer gl;
    private JmeRenderer renderer;
    private JmeBrush brush;
    private Viewer viewer;
    private int width, height;
    private float scale = 1;

    /** @param game the folder with Data in it */
    public Window(Path game, Host host) throws IOException {
        maps = GameFolder.maps(game);
        if (maps.isEmpty()) throw new IOException("There are no maps in " + game);
        library = new Library(game);
        this.host = host;
    }

    /** Main asks for this on a desktop only. */
    static Window open(Library library, List<GameFolder.GameMap> maps) throws IOException { throw new IOException("not on Android"); }

    public static boolean valid(Path p) { return GameFolder.valid(p); }
    /** Writes down what went wrong, in errors.txt. */
    public static void note(Throwable t) { Main.note(t); }
    public static String version() { return Viewer.VERSION; }

    /** Starts the game. scale: how many of the screen's dots make one of the game's. */
    public void begin(com.jme3.renderer.Renderer gl, int width, int height, float scale) throws IOException {
        this.gl = gl;
        size(width, height, scale);
        renderer = JmeRenderer.on(gl);
        brush = renderer.brush();
        viewer = new Viewer(library, maps, this, renderer);
        size(width, height, scale);
        Viewer.note("Drawing with " + renderer.card + ", through jMonkeyEngine, on Android.");
        viewer.startUp();
    }

    public void size(int width, int height, float scale) {
        this.width = width;
        this.height = height;
        this.scale = scale;
        if (viewer != null) viewer.setSize(Math.round(width / scale), Math.round(height / scale));
    }

    /** Android has thrown away all that was on the graphics card, and there is a new, empty one. */
    public void lost() {
        gl.resetGLObjects();
        gl.initialize();
        brush.forget();
    }

    /** One picture, and the time since the last one. */
    public void draw() {
        renderer.fresh();
        for (Runnable r; (r = waiting.poll()) != null; ) r.run();
        viewer.tick();
        brush.begin(width, height, scale);
        viewer.paintComponent(brush.create());
        brush.end();
        if (!after.isEmpty()) { List<Runnable> now = new ArrayList<>(after); after.clear(); for (Runnable r : now) r.run(); }
    }

    private final List<Runnable> after = new ArrayList<>(); // once the next picture is done

    /** A key is pressed for a moment. code: one of Keys' numbers, which may have Ctrl or Shift with it. */
    public void tap(int code) {
        if ((code & Keys.MOUSE) != 0) return;      // the player has given it to a mouse button
        int with = (code & Keys.CTRL) != 0 ? KeyEvent.VK_CONTROL : (code & Keys.SHIFT) != 0 ? KeyEvent.VK_SHIFT : 0;
        if (with != 0) key(with, (char) 0, true);
        key(code & 0xFFF, (char) 0, true);
        after.add(() -> { key(code & 0xFFF, (char) 0, false); if (with != 0) key(with, (char) 0, false); });
    }

    /** Has it done in the game's own turn. */
    public void later(Runnable r) { waiting.add(r); }

    /** The app is out of sight: saves the game, as it may be the last chance. */
    public void leave() {
        held = 0;
        for (FocusListener l : viewer.getFocusListeners()) l.focusLost(new FocusEvent(viewer, FocusEvent.FOCUS_LOST));
        viewer.away();
    }

    /** For the notes, in case it ends here. */
    public String doing() { return viewer.doing() + ", " + renderer.card + ", " + width + " x " + height; }

    public String card() { return renderer.card; }
    void title(String s) { }
    void close() { host.close(); }
    float[] corner() { return new float[] {0, 0, scale}; }

    /** What is being written into the game, or null. */
    public String writing() { return viewer.writing(); }

    /** Takes the place of what has been written. */
    public void write(String text) {
        String was = writing();
        if (was == null) return;
        for (int i = 0; i < was.length(); i++) type(KeyEvent.VK_BACK_SPACE, '\b');
        for (char c : text.toCharArray()) type(KeyEvent.VK_UNDEFINED, c);
    }

    private void type(int code, char c) { key(code, c, true); key(code, c, false); }

    // ---- mouse and keyboard, as the game is used to hearing of them

    private int held, atX, atY;
    private static final int[] MASKS = {0, InputEvent.BUTTON1_DOWN_MASK, InputEvent.BUTTON2_DOWN_MASK, InputEvent.BUTTON3_DOWN_MASK};

    private int mods() { int m = 0; for (int i = 1; i < 4; i++) if ((held >> i & 1) != 0) m |= MASKS[i]; return m; }

    @Override public int where() { return viewer.where(); }
    @Override public int wide() { return viewer.getWidth(); }
    @Override public int high() { return viewer.getHeight(); }

    @Override public void land(float x, float y) {
        atX = Math.round(x);
        atY = Math.round(y);
        viewer.land(atX, atY);
    }

    @Override public void move(float x, float y) {
        int nx = Math.round(x), ny = Math.round(y);
        if (nx == atX && ny == atY) return;
        if (viewer.aiming()) viewer.aim(nx - atX, ny - atY);
        atX = nx;
        atY = ny;
        MouseEvent m = new MouseEvent(viewer, held != 0 ? MouseEvent.MOUSE_DRAGGED : MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), mods(), atX, atY, 0, false, MouseEvent.NOBUTTON);
        for (MouseMotionListener l : viewer.getMouseMotionListeners()) if (held != 0) l.mouseDragged(m); else l.mouseMoved(m);
    }

    @Override public void press(int button, int clicks) {
        held |= 1 << button;
        MouseEvent m = new MouseEvent(viewer, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), mods(), atX, atY, clicks, false, button);
        for (MouseListener l : viewer.getMouseListeners()) l.mousePressed(m);
    }

    @Override public void release(int button) {
        if ((held >> button & 1) == 0) return;
        held &= ~(1 << button);
        MouseEvent m = new MouseEvent(viewer, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(), mods(), atX, atY, 1, false, button);
        for (MouseListener l : viewer.getMouseListeners()) l.mouseReleased(m);
    }

    @Override public void wheel(float turned) {
        MouseWheelEvent m = new MouseWheelEvent(viewer, System.currentTimeMillis(), mods(), atX, atY, turned);
        for (MouseWheelListener l : viewer.getMouseWheelListeners()) l.mouseWheelMoved(m);
    }

    @Override public void key(int code, char c, boolean down) {
        KeyEvent m = new KeyEvent(viewer, down ? KeyEvent.KEY_PRESSED : KeyEvent.KEY_RELEASED, System.currentTimeMillis(), 0, code, c == 0 ? KeyEvent.CHAR_UNDEFINED : c);
        for (KeyListener l : viewer.getKeyListeners()) if (down) l.keyPressed(m); else l.keyReleased(m);
    }
}
