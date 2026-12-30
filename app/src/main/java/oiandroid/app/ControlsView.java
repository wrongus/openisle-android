package oiandroid.app;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Context;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import oiandroid.awt.event.KeyEvent;
import oiandroid.input.Fingers;
import oiandroid.input.Mouse;
import org.openisle.start.Keys;

/** The buttons over the game. They change with what is on the screen, and make way for a controller. */
@SuppressLint("ViewConstructor")
final class ControlsView extends FrameLayout {
    private static final int GLASS = 0x990B1A24, EDGE = 0x66F1E7D0;
    private final GameActivity game;
    private final LinearLayout modes, places;
    private final TextView[] mode = new TextView[3];
    private final TextView skip, write, back, menu, fire;

    ControlsView(GameActivity game) {
        super(game);
        this.game = game;
        setMotionEventSplittingEnabled(true);

        modes = column();
        String[] names = {"Move", "Act", "Draw"}, about = {"One finger moves the land", "One finger uses the hand: hold, stroke, throw", "One finger draws a miracle's shape"};
        for (int i = 0; i < 3; i++) {
            Fingers.Mode m = Fingers.Mode.values()[i];
            mode[i] = button(names[i], about[i], () -> { game.mode(m); show(m); });
            modes.addView(mode[i], place(64, 46));
        }
        addView(modes, at(Gravity.END | Gravity.CENTER_VERTICAL));
        show(Fingers.Mode.MOVE);

        places = column();
        places.addView(button("Temple", "Go into the temple", () -> game.key(Keys.INSIDE.now())), place(82, 42));
        places.addView(button("Creature", "Go to your creature", () -> game.key(Keys.CREATURE.now())), place(82, 42));
        places.addView(button("Leash", "Take the leash, or put it away", () -> game.key(Keys.LEASH.now())), place(82, 42));
        places.addView(button("More", "More commands", this::more), place(82, 42));
        addView(places, at(Gravity.START | Gravity.CENTER_VERTICAL));

        LinearLayout top = new LinearLayout(game);
        write = button("Keyboard", "Write", game::write);
        back = button("Back", "Back", () -> game.key(KeyEvent.VK_ESCAPE));
        menu = button("Menu", "The game's menu", () -> game.key(KeyEvent.VK_ESCAPE));
        for (TextView v : new TextView[] {write, back, menu}) top.addView(v, place(82, 42));
        addView(top, at(Gravity.END | Gravity.TOP));

        skip = button("Skip", "Skip what is being said", () -> game.key(KeyEvent.VK_SPACE));
        addView(skip, at(Gravity.END | Gravity.BOTTOM));

        fire = button("Hold to fire", "Hold for power, let go to fire", () -> { });
        fire.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == android.view.MotionEvent.ACTION_DOWN) { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); game.fire(true); }
            if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) game.fire(false);
            return true;
        });
        fire.setMinWidth(Look.dp(game, 130));
        fire.setMinHeight(Look.dp(game, 72));
        addView(fire, at(Gravity.END | Gravity.BOTTOM));
        update(0, false, false);
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(getContext());
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private static LayoutParams at(int gravity) { return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, gravity); }

    private LinearLayout.LayoutParams place(int w, int h) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Look.dp(getContext(), w), Look.dp(getContext(), h));
        int m = Look.dp(getContext(), 5);
        p.setMargins(m, m, m, m);
        return p;
    }

    private TextView button(String name, String about, Runnable action) {
        Context c = getContext();
        TextView t = Look.text(c, name, 14, Look.SAND);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(Look.dp(c, 72));
        t.setMinHeight(Look.dp(c, 42));
        t.setBackground(Look.plate(c, GLASS, EDGE, 12));
        t.setContentDescription(about);
        t.setClickable(true);
        t.setFocusable(false);                     // a controller's buttons belong to the game
        t.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); action.run(); });
        return t;
    }

    private void show(Fingers.Mode m) {
        for (int i = 0; i < 3; i++) {
            boolean on = i == m.ordinal();
            mode[i].setSelected(on);
            mode[i].setTextColor(on ? 0xFF2A1D06 : Look.SAND);
            mode[i].setBackground(Look.plate(getContext(), on ? 0xDDE9BE66 : GLASS, on ? 0 : EDGE, 12));
        }
    }

    /** where: as in Mouse */
    void update(int where, boolean writing, boolean pad) {
        set(modes, where == Mouse.LAND && !pad);
        set(places, where == Mouse.LAND && !pad);
        set(menu, where == Mouse.LAND && !pad);
        set(back, (where == Mouse.TEMPLE || where == Mouse.MENU || where == Mouse.AIM) && !pad);
        set(write, where == Mouse.MENU && writing);
        set(skip, where == Mouse.WATCH && !pad);
        set(fire, where == Mouse.AIM && !pad);
    }

    private static void set(View v, boolean on) { if ((v.getVisibility() == VISIBLE) != on) v.setVisibility(on ? VISIBLE : GONE); }

    private void more() {
        String[] names = {"Next leash", "Previous leash", "Repeat the last miracle", "To the temple, outside", "See the whole land", "How the villagers are",
                "Quick save", "Quick load", "Pause, or go on", "Start menu: story and difficulty", "Help", "Maps and tools", "Show speed and inner workings"};
        int[] keys = {Keys.LEASH_ON.now(), Keys.LEASH_BACK.now(), KeyEvent.VK_R, Keys.TEMPLE.now(), Keys.REALM.now(), Keys.DETAILS.now(),
                Keys.SAVE.now(), Keys.LOAD.now(), KeyEvent.VK_P, KeyEvent.VK_ADD, Keys.HELP.now(), KeyEvent.VK_F10, KeyEvent.VK_F12};
        game.show(new AlertDialog.Builder(game).setItems(names, (d, i) -> game.key(keys[i])).create());
    }
}
