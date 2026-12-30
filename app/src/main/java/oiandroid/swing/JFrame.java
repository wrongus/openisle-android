package oiandroid.swing;

import oiandroid.awt.Component;
import oiandroid.awt.Image;

/** The ordinary window is never opened here: the game always has jMonkeyEngine's. */
public class JFrame extends Component {
    public static final int EXIT_ON_CLOSE = 3;
    private JMenuBar bar;
    public JFrame(String title) { }
    public void setTitle(String s) { }
    public void setJMenuBar(JMenuBar b) { bar = b; }
    public JMenuBar getJMenuBar() { return bar; }
    public void setIconImage(Image im) { }
    public void setDefaultCloseOperation(int what) { }
    public void add(Component c) { }
    public void pack() { }
    public void setLocationRelativeTo(Component c) { }
    public void dispose() { }
}
