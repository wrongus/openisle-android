package oiandroid.awt;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import oiandroid.awt.event.FocusListener;
import oiandroid.awt.event.KeyListener;
import oiandroid.awt.event.MouseListener;
import oiandroid.awt.event.MouseMotionListener;
import oiandroid.awt.event.MouseWheelListener;

/** Something with a size that listens to the mouse and the keyboard. Whoever shows it does the drawing. */
public class Component {
    private int width, height;
    private Font font = new Font(Font.DIALOG, Font.PLAIN, 12);
    private Color background = Color.BLACK;
    private boolean visible = true, enabled = true;
    private final List<MouseListener> mouse = new CopyOnWriteArrayList<>();
    private final List<MouseMotionListener> motion = new CopyOnWriteArrayList<>();
    private final List<MouseWheelListener> wheel = new CopyOnWriteArrayList<>();
    private final List<KeyListener> keys = new CopyOnWriteArrayList<>();
    private final List<FocusListener> focus = new CopyOnWriteArrayList<>();

    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public void setSize(int w, int h) { width = w; height = h; }
    public void setPreferredSize(Dimension d) { }
    public Font getFont() { return font; }
    public void setFont(Font f) { font = f; }
    public Color getBackground() { return background; }
    public void setBackground(Color c) { background = c; }
    public boolean isVisible() { return visible; }
    public void setVisible(boolean on) { visible = on; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean on) { enabled = on; }
    public void setFocusable(boolean on) { }
    public boolean requestFocusInWindow() { return true; }
    public void setCursor(Cursor c) { }
    public Toolkit getToolkit() { return new Toolkit(); }
    public GraphicsConfiguration getGraphicsConfiguration() { return null; }
    public void repaint() { }
    public void validate() { }

    public void addMouseListener(MouseListener l) { mouse.add(l); }
    public void addMouseMotionListener(MouseMotionListener l) { motion.add(l); }
    public void addMouseWheelListener(MouseWheelListener l) { wheel.add(l); }
    public void addKeyListener(KeyListener l) { keys.add(l); }
    public void addFocusListener(FocusListener l) { focus.add(l); }
    public MouseListener[] getMouseListeners() { return mouse.toArray(new MouseListener[0]); }
    public MouseMotionListener[] getMouseMotionListeners() { return motion.toArray(new MouseMotionListener[0]); }
    public MouseWheelListener[] getMouseWheelListeners() { return wheel.toArray(new MouseWheelListener[0]); }
    public KeyListener[] getKeyListeners() { return keys.toArray(new KeyListener[0]); }
    public FocusListener[] getFocusListeners() { return focus.toArray(new FocusListener[0]); }
}
