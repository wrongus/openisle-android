package oiandroid.swing;

public class JRadioButtonMenuItem extends JMenuItem {
    public JRadioButtonMenuItem(String text) { super(text); }
    public JRadioButtonMenuItem(String text, boolean selected) { super(text, selected); }
    @Override void toggle() { setSelected(true); }
}
