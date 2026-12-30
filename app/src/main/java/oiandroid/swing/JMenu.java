package oiandroid.swing;

import java.util.ArrayList;
import java.util.List;

public class JMenu extends JMenuItem {
    private final List<JMenuItem> items = new ArrayList<>(); // null for a line between them
    public JMenu(String text) { super(text); }
    public JMenuItem add(JMenuItem i) { items.add(i); return i; }
    public void addSeparator() { items.add(null); }
    public int getItemCount() { return items.size(); }
    public JMenuItem getItem(int i) { return items.get(i); }
}
