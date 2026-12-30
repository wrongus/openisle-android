package org.openisle.start;

import java.awt.Color;
import java.awt.Graphics2D;
import javax.swing.AbstractButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JRadioButtonMenuItem;
import org.openisle.format.GameFont;

/** The engine's own switches, which aren't part of the game: other maps, ways of looking at the land, and so on. */
public final class Tools extends Panel {
    private final java.util.function.Supplier<JMenuBar> bar;
    private int open, page;
    /** Told once a map has been picked. */
    public Runnable close = () -> { };

    public Tools(GameFont font, java.util.function.Supplier<JMenuBar> bar) { super(font); this.bar = bar; }

    public void draw(Graphics2D to, int w, int h) {
        begin(to, w, h);
        fill(60, 0, 740, 560, new Color(20, 18, 16, 150));
        sheet(60, 0, 740, 560, new String[0], null, 0, null, null);
        words("OpenIsle tools (F10)", 60, 8, 740, 44, 30, PALE, 0);
        JMenuBar b = bar.get();
        open = Math.min(open, b.getMenuCount() - 1);
        for (int i = 0; i < b.getMenuCount(); i++) {
            int n = i;
            fill(76, 58 + i * 42, 292, 94 + i * 42, i == open ? new Color(160, 160, 158, 90) : new Color(0, 0, 0, 0));
            button(b.getMenu(i).getText(), 76, 58 + i * 42, 292, 94 + i * 42, 21, i == open ? null : () -> { open = n; page = 0; });
        }
        java.util.List<JMenuItem> l = new java.util.ArrayList<>();
        gather(b.getMenu(open), l);
        int room = 14;
        for (int i = page * room; i < Math.min(l.size(), page * room + room); i++) {
            JMenuItem m = l.get(i);
            float y = 62 + (i - page * room) * 32;
            Runnable r = m.isEnabled() ? () -> { m.doClick(0); if (m instanceof JRadioButtonMenuItem && open < maps(b)) close.run(); } : null;
            if (m instanceof JCheckBoxMenuItem || m instanceof JRadioButtonMenuItem) box(m.getText(), 316, y, ((AbstractButton) m).isSelected(), r);
            else button(m.getText(), 316, y, 716, y + 27, 19, r);
        }
        if (l.size() > room) button("More", 616, 516, 716, 546, 20, () -> page = (page + 1) * room < l.size() ? page + 1 : 0);
        end();
    }

    /** How many of the menus are lists of maps: they come first. */
    private static int maps(JMenuBar b) { int n = 0; while (n < b.getMenuCount() && !b.getMenu(n).getText().equals("View")) n++; return n; }

    private static void gather(JMenu m, java.util.List<JMenuItem> to) {
        for (int i = 0; i < m.getItemCount(); i++) {
            JMenuItem k = m.getItem(i);
            if (k instanceof JMenu) gather((JMenu) k, to); else if (k != null) to.add(k);
        }
    }
}
