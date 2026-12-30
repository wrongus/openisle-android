package oiandroid.swing;

import java.util.ArrayList;
import java.util.List;

public class JMenuBar extends JComponent {
    private final List<JMenu> menus = new ArrayList<>();
    public JMenu add(JMenu m) { menus.add(m); return m; }
    public int getMenuCount() { return menus.size(); }
    public JMenu getMenu(int i) { return menus.get(i); }
}
