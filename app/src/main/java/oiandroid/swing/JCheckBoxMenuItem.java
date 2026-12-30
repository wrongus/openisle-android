package oiandroid.swing;

public class JCheckBoxMenuItem extends JMenuItem {
    public JCheckBoxMenuItem(String text) { super(text); }
    public JCheckBoxMenuItem(String text, boolean selected) { super(text, selected); }
    @Override void toggle() { setSelected(!isSelected()); }
}
