package oiandroid.swing;

import oiandroid.awt.event.MouseEvent;

public class SwingUtilities {
    public static boolean isLeftMouseButton(MouseEvent e) { return e.getButton() == MouseEvent.BUTTON1; }
    public static boolean isRightMouseButton(MouseEvent e) { return e.getButton() == MouseEvent.BUTTON3; }
    public static void invokeLater(Runnable r) { throw new IllegalStateException("There is only the game's own thread"); }
}
