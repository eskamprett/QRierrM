package app.qrierr.launcher;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.PictureDrawable;
import com.caverock.androidsvg.SVG;
import android.graphics.drawable.Drawable;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.os.Build;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.text.InputType;
import android.widget.ArrayAdapter;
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
    private AppLock appLock;
    private static final int WIDGET_HOST_ID = 2048;
    private static final int PICK_WIDGET_REQUEST = 4101;
    private static final int CONFIGURE_WIDGET_REQUEST = 4102;
    private AppWidgetHost widgetHost;
    private FrameLayout widgetContainer;
    private int configuringWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private int pendingPickWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private LinearLayout root;
    private LinearLayout simplePanel;
    private final List<ResolveInfo> apps = new ArrayList<>();
    private final List<ResolveInfo> visibleApps = new ArrayList<>();
    private BaseAdapter appAdapter;
    private EditText searchField;
    private static final int PICK_CUSTOM_ICON_REQUEST = 4103;
    private String pendingCustomIconPackage;
    private int foreground;
    private int background;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = new LauncherPrefs(this);
        appLock = new AppLock(this);
        widgetHost = new AppWidgetHost(this, WIDGET_HOST_ID);
        if (prefs.mode().isEmpty()) { showModePicker(true); return; }
        render();
    }

    private void showModePicker(boolean firstRun) {
        boolean dark = prefs.isDark();
        int ink = dark ? Color.WHITE : Color.rgb(35,31,27);
        int surface = dark ? Color.rgb(38,34,30) : Color.WHITE;
        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.VERTICAL);
        choices.setPadding(dp(18), dp(12), dp(18), dp(8));
        TextView heading = label(isIndonesian() ? "QRierrM" : "QRierrM", 25, true, ink);
        heading.setGravity(Gravity.CENTER);
        choices.addView(heading);
        TextView intro = label(isIndonesian() ? "Pilih tampilan launcher" : "Choose your launcher experience", 13, false, ACCENT);
        intro.setGravity(Gravity.CENTER);
        intro.setPadding(0, dp(4), 0, dp(14));
        choices.addView(intro);
        String[] names = isIndonesian()
            ? new String[]{"Simple Mode", "Complete Mode", "Extended Mode"}
            : new String[]{"Simple Mode", "Complete Mode", "Extended Mode"};
        String[] descriptions = isIndonesian()
            ? new String[]{"Ringkas, satu menu, tanpa grid", "Layar utama dan daftar aplikasi", "Ruang kerja dengan kustomisasi visual"}
            : new String[]{"Compact, one menu, no app grid", "Home workspace and app drawer", "A customizable visual workspace"};
        for (int i = 0; i < 3; i++) {
            final int selected = i;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER);
            card.setPadding(dp(12), dp(10), dp(12), dp(12));
            card.setBackground(round(surface, 18));
            TextView brand = label("QRierrM", 13, true, ACCENT);
            brand.setGravity(Gravity.CENTER);
            card.addView(brand);
            ModePreview preview = new ModePreview(this, i, dark);
            card.addView(preview, new LinearLayout.LayoutParams(-1, dp(112)));
            TextView mode = label(names[i], 17, true, ink);
            mode.setGravity(Gravity.CENTER);
            mode.setPadding(0, dp(5), 0, dp(2));
            card.addView(mode);
            TextView detail = label(descriptions[i], 11, false, dark ? Color.LTGRAY : Color.DKGRAY);
            detail.setGravity(Gravity.CENTER);
            card.addView(detail);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = dp(12);
            choices.addView(card, params);
            card.setOnClickListener(v -> {
                prefs.setMode(selected == 0 ? LauncherPrefs.SIMPLE : selected == 1 ? LauncherPrefs.COMPLETE : LauncherPrefs.EXTENDED);
                render();
            });
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(choices);
        new AlertDialog.Builder(this)
            .setTitle(firstRun ? (isIndonesian() ? "Selamat datang" : "Welcome") : (isIndonesian() ? "Pilih mode" : "Choose mode"))
            .setView(scroll).setCancelable(!firstRun)
            .setNegativeButton(firstRun ? null : (isIndonesian() ? "Batal" : "Cancel"), firstRun ? null : (d, w) -> {})
            .show();
    }

    private static final class ModePreview extends View {
        private final int mode;
        private final boolean dark;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ModePreview(Activity activity, int mode, boolean dark) { super(activity); this.mode = mode; this.dark = dark; setLayerType(View.LAYER_TYPE_SOFTWARE, null); }
        private void box(Canvas c, float l, float t, float r, float b, int color, float radius) {
            paint.setColor(color); paint.setStyle(Paint.Style.FILL);
            c.drawRoundRect(new RectF(l,t,r,b), radius, radius, paint);
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w=getWidth(), h=getHeight();
            int panel=dark?Color.rgb(27,25,23):Color.rgb(244,240,235);
            int accent=Color.rgb(164,116,73);
            int muted=dark?Color.rgb(90,82,74):Color.rgb(210,199,186);
            box(canvas,w*.08f,h*.08f,w*.92f,h*.92f,panel,dp(12));
            if(mode==0) {
                for(int i=0;i<4;i++) {
                    float x=w*(.16f+i*.18f);
                    box(canvas,x,h*.31f,x+w*.13f,h*.70f,accent,dp(7));
                    box(canvas,x+w*.035f,h*.40f,x+w*.095f,h*.52f,Color.WHITE,dp(5));
                    box(canvas,x+w*.025f,h*.58f,x+w*.105f,h*.62f,Color.WHITE,dp(2));
                }
            } else if(mode==1) {
                box(canvas,w*.37f,h*.16f,w*.63f,h*.82f,muted,dp(9));
                box(canvas,w*.40f,h*.21f,w*.60f,h*.37f,accent,dp(5));
                for(int row=0;row<2;row++) for(int col=0;col<3;col++) {
                    float x=w*(.405f+col*.065f), y=h*(.44f+row*.16f);
                    box(canvas,x,y,x+w*.05f,y+h*.10f,accent,dp(3));
                }
            } else {
                box(canvas,w*.32f,h*.13f,w*.68f,h*.86f,muted,dp(10));
                box(canvas,w*.36f,h*.19f,w*.64f,h*.39f,accent,dp(5));
                box(canvas,w*.38f,h*.44f,w*.62f,h*.58f,Color.rgb(105,133,116),dp(4));
                box(canvas,w*.38f,h*.63f,w*.49f,h*.78f,accent,dp(4));
                box(canvas,w*.51f,h*.63f,w*.62f,h*.78f,Color.rgb(125,112,151),dp(4));
                paint.setColor(Color.WHITE); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp(1.5f));
                canvas.drawRoundRect(new RectF(w*.29f,h*.10f,w*.71f,h*.89f),dp(12),dp(12),paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }
        private int dp(float value) { return (int)(value*getResources().getDisplayMetrics().density+.5f); }
    }

    @Override protected void onStart() { super.onStart(); try { widgetHost.startListening(); } catch (Exception ignored) {} }
    @Override protected void onStop() { try { widgetHost.stopListening(); } catch (Exception ignored) {} super.onStop(); }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_CUSTOM_ICON_REQUEST) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null && pendingCustomIconPackage != null) {
                android.net.Uri uri = data.getData();
                try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) {}
                prefs.setCustomIconUri(pendingCustomIconPackage, uri.toString());
                pendingCustomIconPackage = null;
                render();
            }
            return;
        }
        if (requestCode == PICK_WIDGET_REQUEST) {
            if (resultCode != RESULT_OK || data == null) {
                if (pendingPickWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) widgetHost.deleteAppWidgetId(pendingPickWidgetId);
                pendingPickWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
                return;
            }
            int id = data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingPickWidgetId);
            pendingPickWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
            if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return;
            AppWidgetProviderInfo info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
            if (info != null && info.configure != null) {
                configuringWidgetId = id;
                Intent configure = new Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE);
                configure.setComponent(info.configure);
                configure.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
                try { startActivityForResult(configure, CONFIGURE_WIDGET_REQUEST); }
                catch (Exception e) { widgetHost.deleteAppWidgetId(id); configuringWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID; }
            } else addWidgetView(id);
        } else if (requestCode == CONFIGURE_WIDGET_REQUEST) {
            if (resultCode == RESULT_OK && configuringWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) addWidgetView(configuringWidgetId);
            else if (configuringWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) widgetHost.deleteAppWidgetId(configuringWidgetId);
            configuringWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
        }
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
        addBottomMenuButton();
    }

    private void filterApps(String query) {
        visibleApps.clear();
        String needle = query.trim().toLowerCase(Locale.ROOT);
        for (ResolveInfo app : apps) {
            String name = app.loadLabel(getPackageManager()).toString().toLowerCase(Locale.ROOT);
            if (!prefs.isHidden(app.activityInfo.packageName) && (needle.isEmpty() || name.contains(needle))) visibleApps.add(app);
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
            TextView dots = label("⋮", 22, true, Color.WHITE);
            dots.setGravity(Gravity.CENTER);
            dots.setPadding(dp(10), dp(2), dp(10), dp(2));
            dots.setOnClickListener(v -> appOptions(app));
            tile.addView(dots);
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
        TextView workspaceTitle = label("Home workspace", 16, true, textColor);
        workspaceTitle.setPadding(0, dp(12), 0, dp(6));
        root.addView(workspaceTitle);
        TextView addWidget = label("+ Add Android widget", 13, true, ACCENT);
        addWidget.setGravity(Gravity.CENTER);
        addWidget.setPadding(dp(10), dp(10), dp(10), dp(10));
        addWidget.setBackground(round(pageColor == Color.rgb(247,244,240) ? Color.rgb(235,229,221) : Color.rgb(42,38,34), 12));
        addWidget.setOnClickListener(v -> pickAndroidWidget());
        root.addView(addWidget, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));
        widgetContainer = new FrameLayout(this);
        LinearLayout.LayoutParams widgetParams = new LinearLayout.LayoutParams(-1, dp(170));
        widgetParams.topMargin = dp(8);
        root.addView(widgetContainer, widgetParams);
        restoreAndroidWidgets();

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
        for (ResolveInfo app : apps) if (!prefs.isHidden(app.activityInfo.packageName)) visibleApps.add(app);
        appAdapter = null;
        simplePanel = null;
    }

    private void pickAndroidWidget() {
        int id = widgetHost.allocateAppWidgetId();
        pendingPickWidgetId = id;
        Intent pick = new Intent(AppWidgetManager.ACTION_APPWIDGET_PICK);
        pick.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        try { startActivityForResult(pick, PICK_WIDGET_REQUEST); }
        catch (Exception e) { widgetHost.deleteAppWidgetId(id); pendingPickWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID; showMessage("Android widget picker is unavailable."); }
    }

    private void addWidgetView(int id) {
        AppWidgetProviderInfo info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
        if (info == null || widgetContainer == null) { widgetHost.deleteAppWidgetId(id); return; }
        AppWidgetHostView view = widgetHost.createView(this, id, info);
        view.setAppWidget(id, info);
        widgetContainer.addView(view, new FrameLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));
        java.util.Set<String> ids = new java.util.HashSet<>(getSharedPreferences("qrierr_widgets", MODE_PRIVATE).getStringSet("ids", new java.util.HashSet<>()));
        ids.add(String.valueOf(id));
        getSharedPreferences("qrierr_widgets", MODE_PRIVATE).edit().putStringSet("ids", ids).apply();
    }

    private void restoreAndroidWidgets() {
        if (widgetContainer == null) return;
        java.util.Set<String> ids = getSharedPreferences("qrierr_widgets", MODE_PRIVATE).getStringSet("ids", new java.util.HashSet<>());
        for (String value : new java.util.HashSet<>(ids)) {
            try {
                int id = Integer.parseInt(value);
                AppWidgetProviderInfo info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
                if (info != null) {
                    AppWidgetHostView view = widgetHost.createView(this, id, info);
                    view.setAppWidget(id, info);
                    widgetContainer.addView(view, new FrameLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
            } catch (Exception ignored) {}
        }
    }

    private void addBottomMenuButton() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        bar.setPadding(0, dp(8), 0, 0);
        TextView menu = label("⋮  Menu", 15, true, Color.WHITE);
        menu.setGravity(Gravity.CENTER);
        menu.setPadding(dp(18), dp(10), dp(18), dp(10));
        menu.setBackground(round(ACCENT, 24));
        menu.setOnClickListener(v -> showActions());
        bar.addView(menu, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        root.addView(bar, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void showActions() {
        String[] actions = isIndonesian() ? new String[]{"Pengaturan", "Manajer Aplikasi", "PIN Kunci Aplikasi", "Bekukan aplikasi", "Ganti mode", "Info launcher"} : new String[]{"Settings", "App Manager", "App Lock PIN", "Freeze app", "Change mode", "Launcher info"};
        new AlertDialog.Builder(this).setTitle("QRierrM").setItems(actions, (d, which) -> {
            if (which == 0) showSettings();
            else if (which == 1) showAppManager();
            else if (which == 2) setOrChangePin();
            else if (which == 3) showFreezerLimits();
            else if (which == 4) showModePicker(false);
            else new AlertDialog.Builder(this).setMessage("QRierrM · Lightweight Android Launcher").setPositiveButton("OK", null).show();
        }).show();
    }

    private void showSettings() {
        String[] options = isIndonesian() ? new String[]{"Ganti mode", "Bahasa: Bahasa Indonesia", "Tema Gelap / Terang", "Tampilan aplikasi: Grid / Daftar", "Urutan aplikasi: A–Z / Z–A", "Arah ubin: Vertikal / Horizontal", "Bentuk ubin: Bulat / Lingkaran / Kotak", "Atur / ubah PIN Kunci Aplikasi", "Buka Manajer Aplikasi", "Informasi fitur Bekukan", "Aktifkan / nonaktifkan bingkai ikon", "Atur warna HEX bingkai ikon", "Bentuk ikon: Bulat / Lingkaran / Kotak"} : new String[]{"Change mode", "Language: English", "Dark / Light theme", "App layout: Grid / List", "App order: A–Z / Z–A", "Simple tiles: Vertical / Horizontal", "Tile shape: Rounded / Circle / Square", "Set / change App Lock PIN", "Open App Manager", "Freezer information", "Toggle icon borders", "Set icon border HEX color", "Icon shape: Rounded / Circle / Square"};
        new AlertDialog.Builder(this).setTitle("Launcher settings").setItems(options, (d, which) -> {
            if (which == 0) { showModePicker(false); return; }
            if (which == 1) { chooseLanguage(); return; }
            if (which == 2) prefs.setDark(!prefs.isDark());
            if (which == 3) prefs.setPresentation("grid".equals(prefs.presentation()) ? "list" : "grid");
            if (which == 4) prefs.setSorting("name".equals(prefs.sorting()) ? "reverse" : "name");
            if (which == 5) prefs.setOrientation("vertical".equals(prefs.orientation()) ? "horizontal" : "vertical");
            if (which == 6) prefs.setTileShape((prefs.tileShape() + 1) % 3);
            if (which == 7) { setOrChangePin(); return; }
            if (which == 8) { showAppManager(); return; }
            if (which == 9) { showFreezerLimits(); return; }
            if (which == 10) prefs.setIconBorderEnabled(!prefs.iconBorderEnabled());
            if (which == 11) { chooseIconBorderColor(); return; }
            if (which == 12) prefs.setIconShape((prefs.iconShape() + 1) % 3);
            render();
        }).show();
    }

    private void chooseLanguage() {
        new AlertDialog.Builder(this).setTitle("Language").setSingleChoiceItems(new String[]{"English", "Bahasa Indonesia"}, isIndonesian() ? 1 : 0, (dialog, which) -> { prefs.setLanguage(which == 1 ? "id" : "en"); dialog.dismiss(); render(); }).setNegativeButton("Cancel", null).show();
    }

    private boolean isIndonesian() { return "id".equals(prefs.language()); }

    private void appOptions(ResolveInfo app) {
        String lockAction = prefs.isAppLocked(app.activityInfo.packageName) ? (isIndonesian() ? "Buka kunci di QRierrM" : "Unlock in QRierrM") : (isIndonesian() ? "Kunci di QRierrM" : "Lock in QRierrM");
        String hideAction = prefs.isHidden(app.activityInfo.packageName) ? (isIndonesian() ? "Tampilkan di QRierrM" : "Show in QRierrM") : (isIndonesian() ? "Sembunyikan dari QRierrM" : "Hide from QRierrM");
        String[] appActions = isIndonesian() ? new String[]{"Buka", hideAction, "Bekukan (kontrol sistem)", lockAction, "Uninstall", "Info aplikasi", "Pilih ikon khusus (PNG / JPG / JPEG / GIF / SVG)", "Reset ikon khusus"} : new String[]{"Open", hideAction, "Freeze (system controls)", lockAction, "Uninstall", "App info", "Choose custom icon (PNG / JPG / JPEG / GIF / SVG)", "Reset custom icon"};
        new AlertDialog.Builder(this).setTitle(app.loadLabel(getPackageManager())).setItems(appActions, (d, which) -> {
            if (which == 0) launch(app);
            else if (which == 1) { prefs.setHidden(app.activityInfo.packageName, !prefs.isHidden(app.activityInfo.packageName)); render(); }
            else if (which == 2) openFreezeControls(app);
            else if (which == 3) toggleAppLock(app);
            else if (which == 4) requestUninstall(app);
            else if (which == 5) openAppInfo(app);
            else if (which == 6) chooseCustomIcon(app);
            else if (which == 7) { prefs.setCustomIconUri(app.activityInfo.packageName, null); render(); }
            else {
                Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i.setData(android.net.Uri.parse("package:" + app.activityInfo.packageName));
                startActivity(i);
            }
        }).show();
    }

    private void launch(ResolveInfo app) {
        String packageName = app.activityInfo.packageName;
        if (prefs.isAppLocked(packageName)) {
            promptUnlock(app);
            return;
        }
        launchUnlocked(app);
    }

    private void launchUnlocked(ResolveInfo app) {
        Intent i = getPackageManager().getLaunchIntentForPackage(app.activityInfo.packageName);
        if (i != null) startActivity(i);
    }

    private void toggleAppLock(ResolveInfo app) {
        String packageName = app.activityInfo.packageName;
        if (prefs.isAppLocked(packageName)) {
            showPinEntry("Enter PIN to unlock this app", pin -> {
                boolean valid = appLock.verify(pin);
                java.util.Arrays.fill(pin, (char) 0);
                if (!valid) { showMessage("Incorrect PIN."); return; }
                prefs.setAppLocked(packageName, false);
                showMessage("App Lock disabled for " + app.loadLabel(getPackageManager()) + ".");
            });
            return;
        }
        if (!appLock.hasPin()) {
            new AlertDialog.Builder(this).setTitle("Create App Lock PIN")
                .setMessage("Buat PIN terlebih dahulu. App Lock hanya melindungi peluncuran melalui QRierrM.")
                .setPositiveButton("Set PIN", (d, w) -> setPinThenLock(app))
                .setNegativeButton("Cancel", null).show();
        } else {
            prefs.setAppLocked(packageName, true);
            appOptions(app);
        }
    }

    private void setPinThenLock(ResolveInfo app) {
        showPinEntry("Create a PIN (minimum 4 digits)", pin -> {
            if (pin.length < 4) {
                showMessage("PIN must contain at least 4 characters.");
                return;
            }
            try {
                appLock.setPin(pin);
                prefs.setAppLocked(app.activityInfo.packageName, true);
                showMessage("App Lock enabled for " + app.loadLabel(getPackageManager()) + ".");
            } catch (Exception e) {
                showMessage("Could not save PIN securely on this device.");
            } finally { java.util.Arrays.fill(pin, (char) 0); }
        });
    }

    private interface PinCallback { void onPin(char[] pin); }

    private void showPinEntry(String hint, PinCallback callback) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setHint(hint);
        new AlertDialog.Builder(this).setTitle("QRierrM App Lock").setView(input)
            .setPositiveButton("Continue", (d, w) -> callback.onPin(input.getText().toString().toCharArray()))
            .setNegativeButton("Cancel", null).show();
    }

    private void promptUnlock(ResolveInfo app) {
        showPinEntry("Enter PIN", pin -> {
            boolean valid = appLock.verify(pin);
            java.util.Arrays.fill(pin, (char) 0);
            if (valid) launchUnlocked(app);
            else showMessage("Incorrect PIN.");
        });
    }

    private void setOrChangePin() {
        if (!appLock.hasPin()) {
            showPinEntry("Create a PIN (minimum 4 digits)", pin -> {
                if (pin.length < 4) { showMessage("PIN must contain at least 4 characters."); return; }
                try { appLock.setPin(pin); showMessage("App Lock PIN saved."); }
                catch (Exception e) { showMessage("Could not save PIN securely."); }
                finally { java.util.Arrays.fill(pin, (char) 0); }
            });
        } else {
            showPinEntry("Enter current PIN", pin -> {
                boolean valid = appLock.verify(pin);
                java.util.Arrays.fill(pin, (char) 0);
                if (!valid) { showMessage("Incorrect PIN."); return; }
                showPinEntry("Enter new PIN (minimum 4 digits)", next -> {
                    if (next.length < 4) { showMessage("PIN must contain at least 4 characters."); return; }
                    try { appLock.setPin(next); showMessage("App Lock PIN changed."); }
                    catch (Exception e) { showMessage("Could not update PIN."); }
                    finally { java.util.Arrays.fill(next, (char) 0); }
                });
            });
        }
    }

    private void showAppManager() {
        loadApps();
        String[] names = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) names[i] = apps.get(i).loadLabel(getPackageManager()).toString();
        new AlertDialog.Builder(this).setTitle("App Manager")
            .setItems(names, (d, which) -> {
                ResolveInfo app = apps.get(which);
                String[] actions = {"Open", "App info / storage", "Uninstall", prefs.isHidden(app.activityInfo.packageName) ? "Show in QRierrM" : "Hide from QRierrM"};
                new AlertDialog.Builder(this).setTitle(app.loadLabel(getPackageManager()))
                    .setItems(actions, (dialog, action) -> {
                        if (action == 0) launch(app);
                        else if (action == 1) openAppInfo(app);
                        else if (action == 2) requestUninstall(app);
                        else { prefs.setHidden(app.activityInfo.packageName, !prefs.isHidden(app.activityInfo.packageName)); showMessage("Launcher visibility updated."); }
                    }).show();
            }).setNegativeButton("Close", null).show();
    }

    private void openFreezeControls(ResolveInfo app) {
        new AlertDialog.Builder(this).setTitle("Freeze app").setMessage("Android does not allow a regular launcher to suspend another app silently. Open system app settings to use any available battery, pause, or disable controls.").setPositiveButton("Open app settings", (d, w) -> openAppInfo(app)).setNegativeButton("Cancel", null).show();
    }

    private void openAppInfo(ResolveInfo app) {
        Intent intent = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(android.net.Uri.parse("package:" + app.activityInfo.packageName));
        startActivity(intent);
    }

    private void requestUninstall(ResolveInfo app) {
        if (getPackageName().equals(app.activityInfo.packageName)) {
            showMessage("QRierrM cannot uninstall itself from its own App Manager.");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_DELETE, android.net.Uri.parse("package:" + app.activityInfo.packageName));
        try { startActivity(intent); }
        catch (Exception e) { showMessage("Android did not provide an uninstall screen for this app."); }
    }

    private void chooseCustomIcon(ResolveInfo app) {
        pendingCustomIconPackage = app.activityInfo.packageName;
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("image/*");
        pick.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/png", "image/gif", "image/jpeg", "image/svg+xml"});
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { startActivityForResult(pick, PICK_CUSTOM_ICON_REQUEST); }
        catch (Exception e) { pendingCustomIconPackage = null; showMessage("No compatible image picker is available."); }
    }

    private void chooseIconBorderColor() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("#A47449");
        input.setText(prefs.iconBorderColor());
        new AlertDialog.Builder(this).setTitle("Icon border color (HEX)").setView(input)
            .setPositiveButton("Apply", (d, w) -> {
                String value = input.getText().toString().trim();
                try {
                    if (!value.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException();
                    Color.parseColor(value);
                    prefs.setIconBorderColor(value.toUpperCase(Locale.ROOT));
                    render();
                } catch (IllegalArgumentException e) { showMessage("Enter a valid HEX color, for example #A47449."); }
            }).setNegativeButton("Cancel", null).show();
    }

    private void showFreezerLimits() {
        new AlertDialog.Builder(this).setTitle("Freezer · Android limitation")
            .setMessage("A regular launcher cannot suspend or freeze other apps silently. QRierrM can open Android App Info so you can use system-provided controls where available. True managed freezing requires device-owner privileges, which are not enabled by this app.")
            .setPositiveButton("Open App Manager", (d, w) -> showAppManager())
            .setNegativeButton("Close", null).show();
    }

    private void showMessage(String message) {
        new AlertDialog.Builder(this).setMessage(message).setPositiveButton("OK", null).show();
    }

    private boolean isSvgUri(android.net.Uri uri) {\n        String type = getContentResolver().getType(uri);\n        String value = uri.toString().toLowerCase(Locale.ROOT);\n        return "image/svg+xml".equalsIgnoreCase(type) || value.endsWith(".svg");\n    }\n\n    private ImageView appIcon(ResolveInfo app, int sizeDp) {
        ImageView image = new ImageView(this);
        String customUri = prefs.customIconUri(app.activityInfo.packageName);
        if (customUri != null) {
            try {
                android.net.Uri uri = android.net.Uri.parse(customUri);
                if (isSvgUri(uri)) {
                    SVG svg = SVG.getFromInputStream(getContentResolver().openInputStream(uri));
                    PictureDrawable vector = new PictureDrawable(svg.renderToPicture());
                    image.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
                    image.setImageDrawable(vector);
                } else if (Build.VERSION.SDK_INT >= 28) {
                    Drawable drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(getContentResolver(), uri));
                    image.setImageDrawable(drawable);
                    if (drawable instanceof AnimatedImageDrawable) ((AnimatedImageDrawable) drawable).start();
                } else image.setImageURI(uri);
            } catch (Exception e) { image.setImageDrawable(app.loadIcon(getPackageManager())); }
        } else image.setImageDrawable(app.loadIcon(getPackageManager()));
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (prefs.iconBorderEnabled()) {
            GradientDrawable border = new GradientDrawable();
            border.setColor(Color.TRANSPARENT);
            int radius = prefs.iconShape() == 1 ? dp(sizeDp) : prefs.iconShape() == 2 ? dp(3) : dp(10);
            border.setCornerRadius(radius);
            int borderColor;
            try { borderColor = Color.parseColor(prefs.iconBorderColor()); }
            catch (IllegalArgumentException e) { borderColor = ACCENT; }
            border.setStroke(dp(2), borderColor);
            image.setBackground(border);
            image.setPadding(dp(4), dp(4), dp(4), dp(4));
        }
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
            TextView dots = label("⋮", 22, true, color);
            dots.setGravity(Gravity.CENTER);
            dots.setPadding(dp(8), dp(4), dp(8), dp(4));
            dots.setOnClickListener(v -> appOptions(app));
            cell.addView(dots, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            cell.setOnClickListener(v -> launch(app));
            cell.setOnLongClickListener(v -> { appOptions(app); return true; });
            return cell;
        }
    }
}
