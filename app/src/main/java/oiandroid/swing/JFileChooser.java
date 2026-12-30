package oiandroid.swing;

import java.io.File;
import oiandroid.awt.Component;

/** The app's start screen finds the game's folder instead. */
public class JFileChooser {
    public static final int DIRECTORIES_ONLY = 1, APPROVE_OPTION = 0, CANCEL_OPTION = 1;
    public void setDialogTitle(String s) { }
    public void setFileSelectionMode(int m) { }
    public int showOpenDialog(Component c) { return CANCEL_OPTION; }
    public File getSelectedFile() { return null; }
}
