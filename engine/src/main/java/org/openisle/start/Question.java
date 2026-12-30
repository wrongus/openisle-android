package org.openisle.start;

import java.awt.Color;
import java.awt.Graphics2D;
import java.util.function.BiConsumer;
import org.openisle.format.GameFont;

/** Something to be read, chosen or typed before the game goes on, in the style of its own menus. */
public final class Question extends Panel {
    private final String text;
    private final String[] answers;
    private final BiConsumer<Integer, String> then;
    private String typed;                          // null when there is nothing to type

    /** then: told which answer it was, from 0, and what was typed. */
    public Question(GameFont font, String text, String typed, String[] answers, BiConsumer<Integer, String> then) {
        super(font);
        this.text = text;
        this.typed = typed;
        this.answers = answers;
        this.then = then;
    }

    /** A key goes to what is being typed; Enter is the first answer, Escape the last. */
    @Override public boolean key(int code, char c) {
        if (code == java.awt.event.KeyEvent.VK_ENTER) then.accept(0, typed);
        else if (code == java.awt.event.KeyEvent.VK_ESCAPE) then.accept(answers.length - 1, typed);
        else if (typed == null) return false;
        else if (code == java.awt.event.KeyEvent.VK_BACK_SPACE) typed = typed.isEmpty() ? "" : typed.substring(0, typed.length() - 1);
        else if (c >= ' ' && c != java.awt.event.KeyEvent.CHAR_UNDEFINED && c != 127 && typed.length() < 60) typed += c;
        return true;
    }

    public void draw(Graphics2D to, int w, int h) {
        begin(to, w, h);
        String[] s = split(text, 440, 25);
        float high = 40 + s.length * 28 + (typed == null ? 0 : 50) + 60, y = 300 - high / 2;
        fill(150, y, 650, y + high, new Color(20, 18, 16, 150));
        sheet(150, y, 650, y + high, new String[0], null, 0, null, null);
        for (int i = 0; i < s.length; i++) words(s[i], 170, y + 18 + i * 28, 630, y + 46 + i * 28, 25, PALE, 0);
        if (typed != null) {
            float a = y + 28 + s.length * 28;
            fill(180, a, 620, a + 32, new Color(18, 18, 18, 225));
            frame(180, a, 620, a + 32, LINE);
            words(typed + (System.nanoTime() / 400_000_000L % 2 == 0 ? "|" : " "), 188, a + 2, 612, a + 30, 21, PALE, -1);
        }
        float each = 440f / answers.length;
        for (int i = 0; i < answers.length; i++) { int n = i; button(answers[i], 185 + each * i, y + high - 52, 175 + each * (i + 1), y + high - 16, 24, () -> then.accept(n, typed)); }
        end();
    }
}
