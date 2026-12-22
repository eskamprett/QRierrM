package app.qrierr.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.ScrollView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class MainActivity extends Activity {
    private static final int ACCENT = Color.rgb(164, 116, 73);
    private LauncherPrefs prefs;
    private LinearLayout root;
    private final List<ResolveInfo> apps = new ArrayList<>();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = new LauncherPrefs(this);
        if (prefs.mode().isEmpty()) { showModePicker(true); return; }
        render();
    }

    private void showModePicker(boolean firstRun) {
        String[] modes = {"QRierrM: Simple Mode", "QRierrM: Complete Mode", "QRierrM: Extended Mode"};
        new AlertDialog.Builder(this).setTitle(firstRun ? "Welcome to QRierrM" : "Choose launcher mode")
            .setMessage("Pilih pengalaman launcher yang ingin digunakan.")
            .setItems(modes, (dialog, which) -> {
                prefs.setMode(which == 0 ? LauncherPrefs.SIMPLE : which == 1 ? LauncherPrefs.COMPLETE : LauncherPrefs.EXTENDED);
                render();
            }).setCancelable(!firstRun).show();
    }

    private void render() {
        boolean dark = prefs.isDark();
        int background = dark ? Color.rgb(23,21,19) : Color.rgb(247,244,240);
        int foreground = dark ? Color.WHITE : Color.rgb(35,31,27);
        getWindow().setStatusBarColor(background);
        getWindow().setNavigationBarColor(background);
        getWindow().getDecorView().setSystemUiVisibility(dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(24), dp(18), dp(12));
        root.setBackgroundColor(background);
        setContentView(root);

        TextView title = label("QRierrM", 27, true, foreground);
        root.addView(title);
        TextView subtitle = label(modeName() + "  ·  Long press for settings", 12, false, ACCENT);
        subtitle.setPadding(0, dp(4), 0, dp(18));
        root.addView(subtitle);
        root.setOnLongClickListener(v -> { showActions(); return true; });

        loadApps();
        if (LauncherPrefs.SIMPLE.equals(prefs.mode())) renderSimple(foreground, background);
        else renderFull(foreground, background);
    }

    private void renderSimple(int foreground, int background) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation("horizontal".equals(prefs.orientation()) ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        panel.setPadding(dp(8), dp(8), dp(8), dp(8));
        panel.setBackground(round(background == Color.WHITE ? Color.LTGRAY : Color.rgb(36,33,30), 18));
        for (ResolveInfo app : apps) {
            TextView tile = label(app.loadLabel(getPackageManager()).toString(), 14, true, foreground);
            tile.setGravity(Gravity.CENTER);
            tile.setPadding(dp(12), dp(14), dp(12), dp(14));
            tile.setBackground(round(ACCENT, prefs.tileShape() == 1 ? 100 : prefs.tileShape() == 2 ? 4 : 18));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            panel.addView(tile, lp);
            tile.setOnClickListener(v -> launch(app));
            tile.setOnLongClickListener(v -> { appOptions(app); return true; });
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(panel);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    private void renderFull(int foreground, int background) {
        if (LauncherPrefs.EXTENDED.equals(prefs.mode())) {
            TextView hint = label("Extended workspace · custom visuals", 13, false, ACCENT);
            root.addView(hint);
        }
        TextView drawerTitle = label("Applications", 18, true, foreground);
        drawerTitle.setPadding(0, dp(12), 0, dp(8));
        root.addView(drawerTitle);
        if ("list".equals(prefs.presentation())) {
            ListView list = new ListView(this);
            list.setAdapter(new AppAdapter(false, foreground));
            root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        } else {
            GridView grid = new GridView(this);
            grid.setNumColumns(4);
            grid.setVerticalSpacing(dp(10));
            grid.setHorizontalSpacing(dp(6));
            grid.setAdapter(new AppAdapter(true, foreground));
            root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1f));
        }
    }

    private void loadApps() {
        apps.clear();
        Intent query = new Intent(Intent.ACTION_MAIN, null);
        query.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> found = getPackageManager().queryIntentActivities(query, 0);
        apps.addAll(found);
        Collections.sort(apps, Comparator.comparing(a -> a.loadLabel(getPackageManager()).toString().toLowerCase()));
        if ("reverse".equals(prefs.sorting())) Collections.reverse(apps);
    }

    private void showActions() {
        String[] actions = {"Settings", "Change mode", "Launcher info"};
        new AlertDialog.Builder(this).setTitle("QRierrM").setItems(actions, (d, which) -> {
            if (which == 0) showSettings();
            else if (which == 1) showModePicker(false);
            else new AlertDialog.Builder(this).setMessage("QRierrM · Lightweight Android Launcher").setPositiveButton("OK", null).show();
        }).show();
    }

    private void showSettings() {
        String[] options = {"Change mode", "Dark / Light theme", "App layout: Grid / List", "App order: A–Z / Z–A", "Simple tiles: Vertical / Horizontal", "Tile shape: Rounded / Circle / Square"};
        new AlertDialog.Builder(this).setTitle("Launcher settings").setItems(options, (d, which) -> {
            if (which == 0) { showModePicker(false); return; }
            if (which == 1) prefs.setDark(!prefs.isDark());
            if (which == 2) prefs.setPresentation("grid".equals(prefs.presentation()) ? "list" : "grid");
            if (which == 3) prefs.setSorting("name".equals(prefs.sorting()) ? "reverse" : "name");
            if (which == 4) prefs.setOrientation("vertical".equals(prefs.orientation()) ? "horizontal" : "vertical");
            if (which == 5) prefs.setTileShape((prefs.tileShape() + 1) % 3);
            render();
        }).show();
    }

    private void appOptions(ResolveInfo app) {
        new AlertDialog.Builder(this).setTitle(app.loadLabel(getPackageManager())).setItems(new String[]{"Open", "App info"}, (d, which) -> {
            if (which == 0) launch(app);
            else { Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS); i.setData(android.net.Uri.parse("package:" + app.activityInfo.packageName)); startActivity(i); }
        }).show();
    }

    private void launch(ResolveInfo app) {
        Intent i = getPackageManager().getLaunchIntentForPackage(app.activityInfo.packageName);
        if (i != null) startActivity(i);
    }

    private String modeName() {
        if (LauncherPrefs.SIMPLE.equals(prefs.mode())) return "Simple Mode";
        if (LauncherPrefs.EXTENDED.equals(prefs.mode())) return "Extended Mode";
        return "Complete Mode";
    }

    private TextView label(String text, int size, boolean bold, int color) {
        TextView v = new TextView(this); v.setText(text); v.setTextSize(size); v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD); return v;
    }
    private GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private int dp(int value) { return (int)(value * getResources().getDisplayMetrics().density + 0.5f); }

    private final class AppAdapter extends BaseAdapter {
        private final boolean grid; private final int color;
        AppAdapter(boolean grid, int color) { this.grid = grid; this.color = color; }
        public int getCount() { return apps.size(); }
        public Object getItem(int p) { return apps.get(p); }
        public long getItemId(int p) { return p; }
        public View getView(int p, View convert, ViewGroup parent) {
            ResolveInfo app = apps.get(p);
            LinearLayout cell = new LinearLayout(MainActivity.this);
            cell.setGravity(Gravity.CENTER); cell.setOrientation(LinearLayout.VERTICAL); cell.setPadding(dp(5), dp(8), dp(5), dp(8));
            TextView icon = label("◇", 25, true, ACCENT); cell.addView(icon);
            TextView name = label(app.loadLabel(getPackageManager()).toString(), 12, false, color);
            name.setGravity(Gravity.CENTER); cell.addView(name);
            cell.setOnClickListener(v -> launch(app)); cell.setOnLongClickListener(v -> { appOptions(app); return true; });
            return cell;
        }
    }
}
