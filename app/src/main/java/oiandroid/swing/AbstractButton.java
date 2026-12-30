package oiandroid.swing;

import java.util.ArrayList;
import java.util.List;
import oiandroid.awt.event.ActionEvent;
import oiandroid.awt.event.ActionListener;

public abstract class AbstractButton extends JComponent {
    private String text;
    private boolean selected;
    ButtonGroup group;
    private final List<ActionListener> listeners = new ArrayList<>();

    AbstractButton(String text, boolean selected) { this.text = text; this.selected = selected; }

    public String getText() { return text; }
    public void setText(String s) { text = s; }
    public boolean isSelected() { return selected; }
    public void setSelected(boolean on) {
        selected = on;
        if (on && group != null) group.chosen(this);
    }
    public void addActionListener(ActionListener l) { listeners.add(l); }
    public void setToolTipText(String s) { }
    void toggle() { }
    public void doClick() { doClick(0); }
    public void doClick(int time) {
        if (!isEnabled()) return;
        toggle();
        for (ActionListener l : new ArrayList<>(listeners)) l.actionPerformed(new ActionEvent(this));
    }
}
