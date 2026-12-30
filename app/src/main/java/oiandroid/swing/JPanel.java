package oiandroid.swing;

import oiandroid.awt.Graphics;

public class JPanel extends JComponent {
    protected void paintComponent(Graphics g) {
        g.setColor(getBackground());
        g.fillRect(0, 0, getWidth(), getHeight());
    }
}
