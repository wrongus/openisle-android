package oiandroid.swing;

import java.util.ArrayList;
import java.util.List;

public class ButtonGroup {
    private final List<AbstractButton> all = new ArrayList<>();
    public void add(AbstractButton b) { all.add(b); b.group = this; }
    void chosen(AbstractButton b) { for (AbstractButton o : all) if (o != b) o.setSelected(false); }
}
