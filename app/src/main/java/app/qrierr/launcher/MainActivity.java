package app.qrierr.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.text.Editable;
import android.text.TextWatcher;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int ACCENT = Color.rgb(164, 116, 73);
    private LauncherPrefs prefs;
    private LinearLayout root;
    private LinearLayout simplePanel;
    private final List<ResolveInfo> apps = new ArrayList<>();
    private final List<ResolveInfo> visibleApps = new ArrayList<>();
    private BaseAdapter appAdapter;
    private EditText searchField;
    private int foreground;
    private int background;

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
        background = dark ? Color.rgb(23,21,19) : Color.rgb(247,244,240);
        foreground = dark ? Color.WHITE : Color.rgb(35,31,27);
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
        subtitle.setPadding(0, dp(4), 0, dp(12));
        root.addView(subtitle);
        root.setOnLongClickListener(v -> { showActions(); return true; });

        loadApps();
        searchField = new EditText(this);
        searchField.setSingleLine(true);
        searchField.setTextSize(14);
        searchField.setTextColor(foreground);
        searchField.setHintTextColor(dark ? Color.LTGRAY : Color.GRAY);
        searchField.setHint("Search applications");
        searchField.setPadding(dp(12), dp(8), dp(12), dp(8));
        searchField.setBackground(round(dark ? Color.rgb(42,38,34) : Color.WHITE, 14));
        root.addView(searchField, new LinearLayout.LayoutParams(-1, dp(46)));
        searchField.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) { filterApps(s.toString()); }
            public void afterTextChanged(Editable e) {}
        });

        if (LauncherPrefs.SIMPLE.equals(prefs.mode())) renderSimple(foreground, background);
        else renderFull(foreground, background);
    }

    private void filterApps(String query) {
        visibleApps.clear();
        String needle = query.trim().toLowerCase(Locale.ROOT);
        for (ResolveInfo app : apps) {
            String name = app.loadLabel(getPackageManager()).toString().toLowerCase(Locale.ROOT);
            if (needle.isEmpty() || name.contains(needle)) visibleApps.add(app);
        }
        if (appAdapter != null) appAdapter.notifyDataSetChanged();
        if (simplePanel != null) rebuildSimpleTiles();
    }

    private void renderSimple(int textColor, int pageColor) {
        simplePanel = new LinearLayout(this);
        boolean horizontal = "horizontal".equals(prefs.orientation());
        simplePanel.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        simplePanel.setPadding(dp(6), dp(6), dp(6), dp(6));
        simplePanel.setBackground(round(pageColor == Color.rgb(247,244,240) ? Color.rgb(235,229,221) : Color.rgb(36,33,30), 18));
        rebuildSimpleTiles();

        if (horizontal) {
            HorizontalScrollView scroll = new HorizontalScrollView(this);
            scroll.setFillViewport(false);
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.addView(simplePanel);
            root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        } else {
            ScrollView scroll = new ScrollView(this);
            scroll.setFillViewport(true);
            scroll.addView(simplePanel);
            root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        }
    }

    private void rebuildSimpleTiles() {
        if (simplePanel == null) return;
        simplePanel.removeAllViews();
        boolean horizontal = "horizontal".equals(prefs.orientation());
        for (ResolveInfo app : visibleApps) {
            LinearLayout tile = new LinearLayout(this);
            tile.setGravity(Gravity.CENTER);
            tile.setOrientation(horizontal ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            tile.setPadding(dp(12), dp(12), dp(12), dp(12));
            tile.setBackground(round(darkAccent(), prefs.tileShape() == 1 ? 100 : prefs.tileShape() == 2 ? 4 : 18));
            ImageView icon = appIcon(app, 32);
            tile.addView(icon);
            TextView name = label(app.loadLabel(getPackageManager()).toString(), 14, true, Color.WHITE);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(2);
            LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(horizontal ? dp(92) : 0, ViewGroup.LayoutParams.WRAP_CONTENT, horizontal ? 0f : 1f);
            if (horizontal) textParams.topMargin = dp(6); else textParams.leftMargin = dp(12);
            tile.addView(name, textParams);
            LinearLayout.LayoutParams tileParams = horizontal
                ? new LinearLayout.LayoutParams(dp(124), dp(112))
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tileParams.setMargins(dp(4), dp(4), dp(4), dp(4));
            simplePanel.addView(tile, tileParams);
            tile.setOnClickListener(v -> launch(app));
            tile.setOnLongClickListener(v -> { appOptions(app); return true; });
        }
        if (visibleApps.isEmpty()) {
            TextView empty = label("No applications found", 14, false, foreground);
            empty.setPadding(dp(12), dp(18), dp(12), dp(18));
            simplePanel.addView(empty);
        }
    }

    private int darkAccent() { return ACCENT; }

    private void renderFull(int textColor, int pageColor) {
        if (LauncherPrefs.EXTENDED.equals(prefs.mode())) {
            TextView hint = label("Extended workspace · custom visuals", 13, false, ACCENT);
            root.addView(hint);
        }
        TextView drawerTitle = label("Applications", 18, true, textColor);
        drawerTitle.setPadding(0, dp(12), 0, dp(8));
        root.addView(drawerTitle);
        if ("list".equals(prefs.presentation())) {
            ListView list = new ListView(this);
            appAdapter = new AppAdapter(false, textColor);
            list.setAdapter(appAdapter);
            root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        } else {
            GridView grid = new GridView(this);
            grid.setNumColumns(4);
            grid.setVerticalSpacing(dp(10));
            grid.setHorizontalSpacing(dp(6));
            appAdapter = new AppAdapter(true, textColor);
            grid.setAdapter(appAdapter);
            root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1f));
        }
    }

    private void loadApps() {
        apps.clear();
        visibleApps.clear();
        Intent query = new Intent(Intent.ACTION_MAIN, null);
        query.addCategory(Intent.CATEGORY_LAUNCHER);
        apps.addAll(getPackageManager().queryIntentActivities(query, 0));
        Collections.sort(apps, Comparator.comparing(a -> a.loadLabel(getPackageManager()).toString().toLowerCase(Locale.ROOT)));
        if ("reverse".equals(prefs.sorting())) Collections.reverse(apps);
        visibleApps.addAll(apps);
        appAdapter = null;
        simplePanel = null;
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
            else {
                Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i.setData(android.net.Uri.parse("package:" + app.activityInfo.packageName));
                startActivity(i);
            }
        }).show();
    }

    private void launch(ResolveInfo app) {
        Intent i = getPackageManager().getLaunchIntentForPackage(app.activityInfo.packageName);
        if (i != null) startActivity(i);
    }

    private ImageView appIcon(ResolveInfo app, int sizeDp) {
        ImageView image = new ImageView(this);
        image.setImageDrawable(app.loadIcon(getPackageManager()));
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return image;
    }

    private String modeName() {
        if (LauncherPrefs.SIMPLE.equals(prefs.mode())) return "Simple Mode";
        if (LauncherPrefs.EXTENDED.equals(prefs.mode())) return "Extended Mode";
        return "Complete Mode";
    }

    private TextView label(String text, int size, boolean bold, int color) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return v;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private int dp(int value) { return (int)(value * getResources().getDisplayMetrics().density + 0.5f); }

    private final class AppAdapter extends BaseAdapter {
        private final boolean grid;
        private final int color;
        AppAdapter(boolean grid, int color) { this.grid = grid; this.color = color; }
        public int getCount() { return visibleApps.size(); }
        public Object getItem(int p) { return visibleApps.get(p); }
        public long getItemId(int p) { return p; }
        public View getView(int p, View convert, ViewGroup parent) {
            ResolveInfo app = visibleApps.get(p);
            LinearLayout cell = new LinearLayout(MainActivity.this);
            cell.setGravity(Gravity.CENTER);
            cell.setOrientation(grid ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            cell.setPadding(dp(8), dp(8), dp(8), dp(8));
            ImageView icon = appIcon(app, grid ? 42 : 36);
            cell.addView(icon);
            TextView name = label(app.loadLabel(getPackageManager()).toString(), 12, false, color);
            name.setGravity(grid ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
            name.setMaxLines(2);
            LinearLayout.LayoutParams nameParams = grid
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (grid) nameParams.topMargin = dp(5); else nameParams.leftMargin = dp(12);
            cell.addView(name, nameParams);
            cell.setOnClickListener(v -> launch(app));
            cell.setOnLongClickListener(v -> { appOptions(app); return true; });
            return cell;
        }
    }
}
