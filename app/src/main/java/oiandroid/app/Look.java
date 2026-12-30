package oiandroid.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.widget.Button;
import android.widget.TextView;

/** The app's own colours and buttons. */
final class Look {
    static final int NIGHT = 0xFF0B1A24, DEEP = 0xFF12303B, SAND = 0xFFF1E7D0, DIM = 0xFFB4BDB9, GOLD = 0xFFE9BE66;

    private Look() { }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static GradientDrawable plate(Context c, int fill, int edge, float round) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, round));
        if (edge != 0) d.setStroke(Math.max(1, dp(c, 1)), edge);
        return d;
    }

    static TextView text(Context c, String s, float size, int colour) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(colour);
        return t;
    }

    static Button button(Context c, String s, boolean main) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(main ? 22 : 17);
        b.setTypeface(Typeface.create(main ? Typeface.SERIF : Typeface.SANS_SERIF, main ? Typeface.BOLD : Typeface.NORMAL));
        int ink = main ? 0xFF2A1D06 : SAND;
        b.setTextColor(new ColorStateList(new int[][] {{android.R.attr.state_enabled}, {}}, new int[] {ink, ink & 0xFFFFFF | 0x70000000}));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), plate(c, main ? GOLD : 0xFF1C4150, main ? 0 : 0xFF3A6473, 14), null));
        b.setStateListAnimator(null);
        b.setMinHeight(dp(c, main ? 64 : 52));
        return b;
    }
}
