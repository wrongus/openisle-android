package oiandroid.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.util.ArrayList;

/** The start screen: brings in the player's own copy of the game once, then starts it. */
public final class SetupActivity extends Activity {
    private static final int FOLDER = 1, ZIP = 2;
    private static final String[][] TOUCH = {
        {"Drag", "Pull the land along"}, {"Tap", "Use, pick up, put down, open a scroll or a door"}, {"Tap twice", "Go there"},
        {"Hold, then drag", "Use the hand: stroke, slap, pour, throw with a flick"}, {"Pinch", "Nearer or further"}, {"Two fingers, drag or twist", "Look round and turn"},
        {"Act", "One finger always uses the hand. Tap a thing twice with the leash to tie your creature to it"},
        {"Draw", "One finger draws: a spiral, then the miracle's shape"}, {"Hold to fire", "At the ballista: drag to aim, hold for power, let go to fire"}, {"Back", "The game's menu, or a step back"}, {"Skip", "Go on in a scene or a film"}};
    private static final String[][] PAD = {
        {"Left stick", "Move the land"}, {"Right stick", "Move the hand"}, {"A", "Use the hand"}, {"X", "Pull the land"}, {"LT, RT", "Further, nearer"}, {"LB, RB", "Turn"},
        {"D-pad", "Look up and down, leash, into the temple"}, {"Y", "Your creature"}, {"B, Start", "Menu, back"}, {"Select", "Skip"}};

    // These outlive the activity, which Android makes anew when the phone turns
    private static volatile boolean working, checking;
    private static volatile String message = "";
    private static volatile int percent = -1;
    private static volatile SetupActivity current;
    private static volatile Updates updates;
    private static volatile String checked = "";

    private SharedPreferences settings;
    private TextView status, version;
    private ProgressBar bar;
    private Button play, folder, zip, update, check;

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        current = this;
        settings = getSharedPreferences("app", MODE_PRIVATE);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.addView(new IsleView(this), new LinearLayout.LayoutParams(-1, Look.dp(this, 210)));
        LinearLayout col = new LinearLayout(this) {
            @Override protected void onMeasure(int w, int h) { // lines get too long to read on a wide screen
                super.onMeasure(MeasureSpec.makeMeasureSpec(Math.min(Look.dp(getContext(), 540), MeasureSpec.getSize(w)), MeasureSpec.EXACTLY), h);
            }
        };
        col.setOrientation(LinearLayout.VERTICAL);
        int side = Look.dp(this, 20);
        col.setPadding(side, 0, side, side * 2);
        page.addView(col);

        status = Look.text(this, "", 17, Look.SAND);
        status.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(status, below(12));
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setProgressTintList(ColorStateList.valueOf(Look.GOLD));
        bar.setIndeterminateTintList(ColorStateList.valueOf(Look.GOLD));
        col.addView(bar, below(8));
        play = Look.button(this, "Play", true);
        play.setOnClickListener(v -> startActivity(new Intent(this, GameActivity.class).putExtra(GameActivity.LINES, settings.getInt("lines", 600)).putExtra(GameActivity.SHARPNESS, settings.getInt("sharpness", 1080))));
        col.addView(play, below(14));
        update = Look.button(this, "", false);
        update.setOnClickListener(v -> download());
        col.addView(update, below(10));

        heading(col, "Game files");
        folder = Look.button(this, "Choose the game's folder", false);
        folder.setOnClickListener(v -> pick(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), FOLDER));
        col.addView(folder, below(8));
        zip = Look.button(this, "Choose a zip file", false);
        zip.setOnClickListener(v -> pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), ZIP));
        col.addView(zip, below(8));

        heading(col, "Size of text and buttons in the game");
        choice(col, "lines", 600, new String[] {"Large", "Medium", "Small"}, new int[] {500, 600, 720});
        heading(col, "Picture");
        choice(col, "sharpness", 1080, new String[] {"Fast", "Balanced", "Sharpest"}, new int[] {720, 1080, 0});

        heading(col, "Touch");
        list(col, TOUCH);
        heading(col, "Controller");
        list(col, PAD);

        heading(col, "About");
        version = Look.text(this, "", 15, Look.DIM);
        col.addView(version, below(4));
        check = Look.button(this, "Check for updates", false);
        check.setOnClickListener(v -> checkForUpdates());
        col.addView(check, below(8));
        Button share = Look.button(this, "Share error notes", false);
        share.setOnClickListener(v -> share());
        col.addView(share, below(8));

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Look.NIGHT);
        scroll.setFillViewport(true);
        scroll.addView(page);
        scroll.setOnApplyWindowInsetsListener((v, in) -> { page.setPadding(in.getSystemWindowInsetLeft(), 0, in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom()); return in; });
        setContentView(scroll);
        if (!working) message = "";
        refresh();
        if (checked.isEmpty()) checkForUpdates();
    }

    private LinearLayout.LayoutParams below(int space) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = Look.dp(this, space);
        return p;
    }

    private void heading(LinearLayout to, String s) {
        TextView t = Look.text(this, s, 19, Look.GOLD);
        t.setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD));
        t.setAccessibilityHeading(true);
        to.addView(t, below(28));
    }

    private void list(LinearLayout to, String[][] rows) {
        for (String[] r : rows) {
            LinearLayout line = new LinearLayout(this);
            line.addView(Look.text(this, r[0], 15, Look.SAND), new LinearLayout.LayoutParams(0, -2, 2));
            line.addView(Look.text(this, r[1], 15, Look.DIM), new LinearLayout.LayoutParams(0, -2, 3));
            to.addView(line, below(7));
        }
    }

    private void choice(LinearLayout to, String key, int usual, String[] names, int[] values) {
        RadioGroup g = new RadioGroup(this);
        g.setOrientation(LinearLayout.HORIZONTAL);
        int now = settings.getInt(key, usual);
        for (int i = 0; i < names.length; i++) {
            int v = values[i];
            RadioButton b = new RadioButton(this);
            b.setId(View.generateViewId());
            b.setText(names[i]);
            b.setTextSize(16);
            b.setTextColor(Look.SAND);
            b.setButtonTintList(ColorStateList.valueOf(Look.GOLD));
            b.setMinHeight(Look.dp(this, 48));
            g.addView(b, new RadioGroup.LayoutParams(0, -2, 1));
            if (v == now) g.check(b.getId());
            b.setOnClickListener(x -> settings.edit().putInt(key, v).apply());
        }
        to.addView(g, below(4));
    }

    private void pick(Intent i, int request) {
        try { startActivityForResult(i, request); } catch (ActivityNotFoundException e) { Toast.makeText(this, "This phone has no file picker", Toast.LENGTH_LONG).show(); }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null || working) return;
        Uri from = data.getData();
        working = true;
        message = "Starting";
        percent = -1;
        refresh();
        android.content.Context app = getApplicationContext();
        new Thread(() -> {
            GameFiles.Progress p = (s, n) -> {
                if (s.equals(message) && n == percent) return;
                message = s;
                percent = n;
                refreshCurrent();
            };
            try {
                if (request == ZIP) GameFiles.importZip(app.getContentResolver(), from, AppDirs.game(app), p); else GameFiles.importFolder(app.getContentResolver(), from, AppDirs.game(app), p);
                message = "";
            } catch (Throwable e) {
                org.openisle.app.Window.note(e);
                message = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            working = false;
            refreshCurrent();
        }, "import").start();
    }

    private static void refreshCurrent() { SetupActivity a = current; if (a != null) a.runOnUiThread(a::refresh); }

    private void refresh() {
        boolean ready = AppDirs.ready(this);
        if (working) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String trouble = ready && !working ? Report.trouble(this, settings.getLong("shared", 0)) : null;
        status.setText(trouble != null && message.isEmpty() ? "The game closed by itself last time: " + trouble + ". \u201cShare error notes\u201d below has the details." : working ? message + (percent >= 0 ? ", " + percent + "%" : "") + "\nThis takes a few minutes. Keep the app open."
                : !message.isEmpty() ? message : ready ? "Ready to play." : "Copy your Black & White folder from your PC to this phone, as it is or as a zip. Then choose it below. It is copied into the app once.");
        bar.setVisibility(working ? View.VISIBLE : View.GONE);
        bar.setIndeterminate(percent < 0);
        bar.setProgress(Math.max(0, percent));
        play.setEnabled(ready && !working);
        play.setVisibility(ready ? View.VISIBLE : View.GONE);
        folder.setEnabled(!working);
        zip.setEnabled(!working);
        Updates u = updates;
        boolean newer = u != null && u.download != null && u.build > build();
        update.setVisibility(newer ? View.VISIBLE : View.GONE);
        update.setText(newer ? "Get version " + u.name : "");
        check.setEnabled(!checking);
        version.setText("Version " + versionName() + ", with OpenIsle " + org.openisle.app.Window.version() + ". " + (checking ? "Checking for updates\u2026" : newer ? "" : checked)
                + "\nA free engine for the game Black & White, which it does not contain. Not made or endorsed by the game's owners.");
    }

    private String repository() {
        try { return getPackageManager().getApplicationInfo(getPackageName(), PackageManager.GET_META_DATA).metaData.getString("openisle.repository", ""); } catch (PackageManager.NameNotFoundException e) { return ""; }
    }
    @SuppressWarnings("deprecation")
    private int build() { try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode; } catch (PackageManager.NameNotFoundException e) { return 0; } }
    private String versionName() { try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (PackageManager.NameNotFoundException e) { return "?"; } }

    private void checkForUpdates() {
        if (checking) return;
        checking = true;
        refresh();
        String from = repository();
        new Thread(() -> {
            try { updates = Updates.check(from); checked = "It is the newest version."; } catch (Exception e) { checked = "Could not check for updates."; } // playing works without
            checking = false;
            refreshCurrent();
        }, "updates").start();
    }

    /** The browser downloads it, and Android asks whether to install it. */
    private void download() {
        Updates u = updates;
        if (u == null || u.download == null) return;
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u.download))); } catch (ActivityNotFoundException e) { Toast.makeText(this, "There is no browser to download it with", Toast.LENGTH_LONG).show(); }
    }

    private void share() {
        try { Report.make(this); } catch (java.io.IOException | RuntimeException e) { org.openisle.app.Window.note(e); }
        settings.edit().putLong("shared", System.currentTimeMillis()).apply();
        ArrayList<Uri> all = new ArrayList<>();
        for (String n : LogProvider.FILES) if (new File(AppDirs.data(this), n).exists()) all.add(LogProvider.uri(n));
        if (all.isEmpty()) { Toast.makeText(this, "Nothing has gone wrong yet", Toast.LENGTH_SHORT).show(); return; }
        Intent send = new Intent(Intent.ACTION_SEND_MULTIPLE).setType("text/plain").putParcelableArrayListExtra(Intent.EXTRA_STREAM, all).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ClipData clip = ClipData.newRawUri("notes", all.get(0));
        for (int i = 1; i < all.size(); i++) clip.addItem(new ClipData.Item(all.get(i)));
        send.setClipData(clip);
        startActivity(Intent.createChooser(send, "Share error notes"));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onDestroy() {
        if (current == this) current = null;
        super.onDestroy();
    }
}
