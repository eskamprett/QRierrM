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
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.PictureDrawable;
import com.caverock.androidsvg.SVG;
import android.graphics.drawable.Drawable;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.os.Build;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.text.InputType;
import android.text.InputFilter;
import android.widget.ArrayAdapter;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.NumberPicker;
import android.widget.SeekBar;
import android.text.Editable;
import android.text.TextWatcher;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static int ACCENT = Color.rgb(164, 116, 73);
    private boolean workspaceModeStorageMigrated;

    private android.content.SharedPreferences workspacePreferences() {
        return workspacePreferencesForMode(prefs == null ? LauncherPrefs.SIMPLE : prefs.mode());
    }

    private android.content.SharedPreferences widgetPreferences() {
        return widgetPreferencesForMode(prefs == null ? LauncherPrefs.SIMPLE : prefs.mode());
    }

    private android.content.SharedPreferences workspacePreferencesForMode(String mode) {
        ensureModeWorkspaceStorage(mode);
        return getSharedPreferences("qrierr_workspace_" + modeStorageSuffix(mode), MODE_PRIVATE);
    }

    private android.content.SharedPreferences widgetPreferencesForMode(String mode) {
        ensureModeWorkspaceStorage(mode);
        return getSharedPreferences("qrierr_widgets_" + modeStorageSuffix(mode), MODE_PRIVATE);
    }

    private String modeStorageSuffix(String mode) {
        return LauncherPrefs.COMPLETE.equals(mode) ? "complete" : "simple";
    }

    private void ensureModeWorkspaceStorage(String requestedMode) {
        if (workspaceModeStorageMigrated) return;
        android.content.SharedPreferences migration = getSharedPreferences("qrierr_launcher", MODE_PRIVATE);
        if (migration.getBoolean("mode_workspace_storage_v1_migrated", false)) {
            workspaceModeStorageMigrated = true;
            return;
        }
        String legacyOwner = LauncherPrefs.COMPLETE.equals(requestedMode)
            ? LauncherPrefs.COMPLETE : LauncherPrefs.SIMPLE;
        boolean workspaceCopied = copyPreferenceFileIfEmpty(
            "qrierr_workspace", "qrierr_workspace_" + modeStorageSuffix(legacyOwner));
        boolean widgetsCopied = copyPreferenceFileIfEmpty(
            "qrierr_widgets", "qrierr_widgets_" + modeStorageSuffix(legacyOwner));
        boolean modeContentCopied = copyModeContentPreferences(legacyOwner);
        boolean iconsCopied = migrateLegacyThemeIcons(legacyOwner);
        if (workspaceCopied && widgetsCopied && modeContentCopied && iconsCopied
                && migration.edit().putBoolean("mode_workspace_storage_v1_migrated", true).commit())
            workspaceModeStorageMigrated = true;
    }

    private boolean migrateLegacyThemeIcons(String mode) {
        android.content.SharedPreferences legacy = getSharedPreferences("qrierr_theme_icons", MODE_PRIVATE);
        android.content.SharedPreferences target = themeIconPreferencesForMode(mode);
        if (legacy.getAll().isEmpty() || !target.getAll().isEmpty()) return true;
        File sourceDirectory = new File(getFilesDir(), "theme-icons");
        File targetDirectory = themeIconDirectoryForMode(mode);
        if (!targetDirectory.exists() && !targetDirectory.mkdirs()) return false;
        android.content.SharedPreferences.Editor edit = target.edit();
        java.util.List<File> copied = new java.util.ArrayList<>();
        try {
            for (java.util.Map.Entry<String, ?> entry : legacy.getAll().entrySet()) {
                if (!(entry.getValue() instanceof String)) continue;
                File source = new File(sourceDirectory, (String) entry.getValue()).getCanonicalFile();
                if (!source.getParentFile().equals(sourceDirectory.getCanonicalFile()) || !source.isFile()) continue;
                File destination = new File(targetDirectory, source.getName());
                copyFile(source, destination);
                copied.add(destination);
                edit.putString(entry.getKey(), destination.getName());
            }
            if (edit.commit()) return true;
        } catch (Exception error) {
            android.util.Log.w("QRierrM", "Could not migrate legacy custom icon assets.", error);
        }
        for (File file : copied) if (file.isFile()) file.delete();
        return false;
    }

    private boolean copyModeContentPreferences(String mode) {
        android.content.SharedPreferences legacy = getSharedPreferences("qrierr_launcher", MODE_PRIVATE);
        android.content.SharedPreferences target = getSharedPreferences(
            "qrierr_mode_" + modeStorageSuffix(mode), MODE_PRIVATE);
        android.content.SharedPreferences.Editor edit = target.edit();
        boolean changed = false;
        for (java.util.Map.Entry<String, ?> entry : legacy.getAll().entrySet()) {
            String key = entry.getKey();
            if (!("dock_apps".equals(key) || "dock_folders".equals(key)
                    || "dock_position".equals(key) || "dock_app_order".equals(key)
                    || "group_stack_style".equals(key) || key.startsWith("hidden_")
                    || key.startsWith("folder_app_"))) continue;
            if (target.contains(key)) continue;
            Object value = entry.getValue();
            if (value instanceof String) edit.putString(key, (String) value);
            else if (value instanceof Boolean) edit.putBoolean(key, (Boolean) value);
            else if (value instanceof Integer) edit.putInt(key, (Integer) value);
            else if (value instanceof Long) edit.putLong(key, (Long) value);
            else if (value instanceof java.util.Set) {
                @SuppressWarnings("unchecked")
                java.util.Set<String> values = new java.util.HashSet<>((java.util.Set<String>) value);
                edit.putStringSet(key, values);
            }
            changed = true;
        }
        return !changed || edit.commit();
    }

    private boolean copyPreferenceFileIfEmpty(String sourceName, String targetName) {
        android.content.SharedPreferences source = getSharedPreferences(sourceName, MODE_PRIVATE);
        android.content.SharedPreferences target = getSharedPreferences(targetName, MODE_PRIVATE);
        if (source.getAll().isEmpty() || !target.getAll().isEmpty()) return true;
        android.content.SharedPreferences.Editor editor = target.edit();
        for (java.util.Map.Entry<String, ?> entry : source.getAll().entrySet()) {
            Object value = entry.getValue();
            String key = entry.getKey();
            if (value instanceof String) editor.putString(key, (String) value);
            else if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
            else if (value instanceof Integer) editor.putInt(key, (Integer) value);
            else if (value instanceof Long) editor.putLong(key, (Long) value);
            else if (value instanceof Float) editor.putFloat(key, (Float) value);
            else if (value instanceof java.util.Set) {
                @SuppressWarnings("unchecked")
                java.util.Set<String> values = new java.util.HashSet<>((java.util.Set<String>) value);
                editor.putStringSet(key, values);
            }
        }
        boolean saved = editor.commit();
        if (!saved)
            android.util.Log.e("QRierrM", "Could not migrate legacy " + sourceName + " preferences.");
        return saved;
    }

    private void switchLauncherMode(String targetMode) {
        if (targetMode == null || (!LauncherPrefs.SIMPLE.equals(targetMode)
                && !LauncherPrefs.COMPLETE.equals(targetMode))) return;
        // On first launch after an upgrade, the old single workspace belongs to
        // the mode the user chooses now. Later mode switches keep both saved stores.
        String currentMode = prefs.mode();
        String migrationOwner = currentMode == null || currentMode.isEmpty()
            ? targetMode : currentMode;
        workspacePreferencesForMode(migrationOwner);
        widgetPreferencesForMode(migrationOwner);
        prefs.setMode(targetMode);
    }

    private LauncherPrefs prefs;
    private Typeface customLauncherTypeface;
    private AppLock appLock;
    private static final int NATIVE_CLOCK_WIDGET_ID = -2;
    private static final int WIDGET_HOST_ID = 2048;
    private static final int PICK_WIDGET_REQUEST = 4101;
    private static final int CONFIGURE_WIDGET_REQUEST = 4102;
    private AppWidgetHost widgetHost;
    private boolean widgetHostListening;
    private ViewGroup widgetContainer;
    private int configuringWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private int pendingPickWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private boolean pendingDefaultClockWidget;
    private LinearLayout root;
    private LinearLayout homeShell;
    private FrameLayout screenRoot;
    private FrameLayout drawerOverlay;
    private int workspaceSelectionOverlayDepth;
    private LinearLayout simplePanel;
    private final List<ResolveInfo> apps = new ArrayList<>();
    private boolean appsLoaded;
    private String lastAppliedSorting;
    private final List<ResolveInfo> visibleApps = new ArrayList<>();
    private final List<Object> simpleEntries = new ArrayList<>();
    private final java.util.Map<String, String> appLabelCache = new java.util.HashMap<>();
    private final android.util.LruCache<String, Drawable.ConstantState> appIconCache =
        new android.util.LruCache<>(128);
    private final java.util.Set<String> pendingAppIconLoads = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());
    private final android.util.LruCache<String, Drawable.ConstantState> customIconCache =
        new android.util.LruCache<>(48);
    private final java.util.Set<String> pendingCustomIconLoads =
        java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());
    private final java.util.concurrent.ExecutorService iconExecutor = java.util.concurrent.Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "QRierrM-AppIcons");
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });
    private BaseAdapter appAdapter;
    private EditText searchField;
    private static final int PICK_CUSTOM_ICON_REQUEST = 4103;
    private static final int PICK_WALLPAPER_REQUEST = 4104;
    private static final int IMPORT_THEME_REQUEST = 4105;
    private static final int EXPORT_THEME_REQUEST = 4106;
    private static final int PICK_DOCUMENTS_ROOT_REQUEST = 4107;
    private static final int PICK_BORDER_IMAGE_REQUEST = 4108;
    private static final int PICK_LAUNCHER_FONT_REQUEST = 4109;
    private static final String DOCUMENTS_TREE_PREFS = "qrierr_storage";
    private static final String DOCUMENTS_TREE_KEY = "documents_tree_uri";
    private static final String DOCUMENTS_TREE_STORAGE_KEY = "documents_tree_storage";
    private String pendingStorageVolumeId;
    private File pendingThemeExport;
    private boolean pendingSettingsBackup;
    private String pendingCustomIconPackage;
    private int foreground;
    private int background;
    private android.graphics.Bitmap cachedBorderBitmap;
    private String cachedBorderUri;
    private final java.util.Set<String> pendingBorderBitmapLoads =
        java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());
    private View homeWallpaperDimOverlay;
    private View landscapeWallpaperDimOverlay;
    private boolean showingSettings;
    private boolean themeManagerReturnProtected;
    private String settingsSubpage = "";
    private boolean showingAppManager;
    private boolean showingHiddenSimpleApps;
    private boolean hiddenRefreshInProgress;
    private boolean temporaryHideAll;
    private View appDockFrame;
    private View simpleBottomBar;
    private View completeBottomBar;
    private View workspacePagerView;
    private View workspaceGridOverlay;
    private View workspaceEditDoneButton;
    private boolean workspaceEditMode;
    private ScrollView settingsScrollView;
    private TextView customBorderStatusView;
    private static final int SHIZUKU_FREEZE_PERMISSION_REQUEST = 7412;
    private String pendingShizukuPackage;
    private boolean pendingShizukuSuspend;
    private boolean shizukuBinding;
    private boolean shizukuServiceBound;
    private android.os.IBinder shizukuFreezeBinder;
    // Keep Shizuku optional on Android 5/6: API classes are loaded reflectively only on API 24+.
    private Class<?> shizukuApiClass;
    private Object shizukuPermissionListener;
    private Object shizukuBinderListener;
    private Object shizukuUserServiceArgs;
    private final java.util.concurrent.ExecutorService shizukuExecutor =
        java.util.concurrent.Executors.newSingleThreadExecutor();
    private final android.content.ServiceConnection shizukuServiceConnection =
        new android.content.ServiceConnection() {
            @Override public void onServiceConnected(android.content.ComponentName name, android.os.IBinder service) {
                shizukuFreezeBinder = service;
                shizukuBinding = false;
                shizukuServiceBound = true;
                if (!isFinishing() && !isDestroyed()) executePendingShizukuFreeze();
            }
            @Override public void onServiceDisconnected(android.content.ComponentName name) {
                shizukuFreezeBinder = null;
                shizukuBinding = false;
                shizukuServiceBound = false;
            }
        };
    private long hiddenControlFirstTap;
    private int hiddenControlTapCount;
    private Runnable hiddenControlTapAction;
    private boolean pendingLockWallpaper;
    private boolean pendingLandscapeWallpaper;
    private boolean wallpaperPickerFromSettings;
    private boolean wallpaperManagerReturnProtected;
    private boolean wallpaperOperationFinished;
    private int pendingFirstRunPermissionMask;
    private boolean waitingForUsagePermissionReturn;
    private Runnable wallpaperManagerProtectionRelease;
    private AlertDialog appOptionsDialog;
    private View appOptionsOutsideLayer;
    private FrameLayout widgetResizeOverlay;
    private FrameLayout editingWidgetFrame;
    private FrameLayout selectedWidgetEditFrame;
    private LandscapeWallpaperDrawable activeLandscapeWallpaperDrawable;
    private int editingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private int editingWidgetOriginalWidth;
    private int editingWidgetOriginalHeight;
    private JSONObject pendingHomepackWidgetGeometry;
    private int pendingPageWallpaperPage = -1;
    private AlertDialog folderDialog;
    private final Runnable refreshPackagesRunnable = () -> {
        if (hasWindowFocus() && !showingSettings && !showingAppManager && !isFinishing()) render();
    };
    private final android.content.BroadcastReceiver packageChangeReceiver = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context context, Intent intent) {
            appsLoaded = false;
            appIconCache.evictAll();
            appLabelCache.clear();
            gestureHandler.removeCallbacks(refreshPackagesRunnable);
            gestureHandler.postDelayed(refreshPackagesRunnable, 450);
        }
    };
    private boolean packageReceiverRegistered;
    private final android.os.Handler gestureHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService wallpaperExecutor =
        java.util.concurrent.Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "QRierrM-Wallpaper");
            thread.setPriority(Thread.NORM_PRIORITY - 1);
            return thread;
        });
    private java.util.concurrent.Future<?> wallpaperLoadTask;
    private int wallpaperLoadGeneration;
    private volatile android.graphics.Bitmap cachedWallpaperBitmap;
    private volatile String cachedWallpaperBitmapUri;
    private android.graphics.Bitmap cachedLandscapeWallpaperBitmap;
    private String cachedLandscapeWallpaperUri;
    private int landscapeWallpaperGeneration;
    private android.animation.ValueAnimator simplePageTransitionAnimator;
    private ImageView wallpaperHomePreview;
    private ImageView wallpaperLockPreview;
    private ImageView wallpaperLandscapePreview;
    private ScrollView wallpaperManagerScrollView;
    private int wallpaperManagerScrollY;
    private int wallpaperManagerPendingRestoreScrollY;

    private boolean wallpaperPickerForLock;
    private static final int EXPORT_SETTINGS_REQUEST = 4112;
    private static final int IMPORT_SETTINGS_REQUEST = 4113;
    private boolean showAllFreezerApps;
    private String drawerSearchQuery = "";
    private String simpleSearchQuery = "";
    private boolean simpleStartOnAppsPage;
    private TextView drawerSortToggle;
    private int gearTapCount;
    private Runnable gearTapAction;
    private String pendingUninstallPackage;
    private String pendingLaunchPackage;
    private String pendingUnlockPackage;
    private boolean settingsAuthenticated;
    private boolean launchedExternalApp;
    private boolean exitSettingsOnResume;
    private boolean preserveSettingsOnNextResume;
    private int settingsScrollY;
    private File selectedThemeDirectory;
    private String selectedThemeName = "QRierrM Default";
    private boolean selectedThemeBuiltIn = true;
    private volatile boolean themeSyncInProgress;
    private final java.util.concurrent.ExecutorService themeExecutor =
        java.util.concurrent.Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "QRierrM-ThemeSync");
            thread.setPriority(Thread.NORM_PRIORITY - 1);
            return thread;
        });
    private FrameLayout workspaceGestureArea;
    private LinearLayout simpleActionControls;
    private FrameLayout simpleAppListHost;

    @Override public void onCreate(Bundle state) {
        android.content.SharedPreferences appearancePrefs = getSharedPreferences("qrierr_launcher", MODE_PRIVATE);
        int appearanceMode = appearancePrefs.getInt("appearance_mode",
            appearancePrefs.getBoolean("dark", true) ? LauncherPrefs.APPEARANCE_DARK : LauncherPrefs.APPEARANCE_LIGHT);
        boolean darkTheme = appearanceMode == LauncherPrefs.APPEARANCE_DARK;
        setTheme(darkTheme ? app.qrierr.launcher.R.style.AppThemeDark : app.qrierr.launcher.R.style.AppThemeLight);
        super.onCreate(state);
        // Keep the wallpaper surface at a stable screen size when Search opens the IME.
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        CrashLogger.install(this);
        initializeShizukuIntegration();
        prefs = new LauncherPrefs(this);
        attemptAutomaticSettingsRestore();
        loadCustomLauncherTypeface();
        appLock = new AppLock(this);
        android.content.IntentFilter packageFilter = new android.content.IntentFilter();
        packageFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
        packageFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        packageFilter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        packageFilter.addAction(Intent.ACTION_PACKAGE_REPLACED);
        packageFilter.addDataScheme("package");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(packageChangeReceiver, packageFilter, android.content.Context.RECEIVER_EXPORTED);
        else registerReceiver(packageChangeReceiver, packageFilter);
        packageReceiverRegistered = true;
        widgetHost = new AppWidgetHost(this, WIDGET_HOST_ID);
        boolean restoreWallpaperManager = state != null
            && state.getBoolean("wallpaper_manager_visible", false);
        boolean restoreWallpaperPickerGuard = state != null
            && state.getBoolean("wallpaper_picker_from_settings", false);
        boolean restoreWallpaperReturnGuard = state != null
            && state.getBoolean("wallpaper_manager_return_protected", false);
        boolean restoreWallpaperPreserve = state != null
            && state.getBoolean("preserve_settings_on_resume", false);
        if (state != null) {
            pendingPickWidgetId = state.getInt("pending_widget_pick_id", AppWidgetManager.INVALID_APPWIDGET_ID);
            pendingDefaultClockWidget = state.getBoolean("pending_default_clock_widget", false);
            configuringWidgetId = state.getInt("configuring_widget_id", AppWidgetManager.INVALID_APPWIDGET_ID);
            pendingPageWallpaperPage = state.getInt("pending_page_wallpaper_page", -1);
            String savedWidgetGeometry = state.getString("pending_homepack_widget_geometry", null);
            if (savedWidgetGeometry != null) {
                try { pendingHomepackWidgetGeometry = new JSONObject(savedWidgetGeometry); }
                catch (Exception ignored) { pendingHomepackWidgetGeometry = null; }
            }
            pendingLockWallpaper = state.getBoolean("pending_lock_wallpaper", false);
            pendingLandscapeWallpaper = state.getBoolean("pending_landscape_wallpaper", false);
            wallpaperOperationFinished = state.getBoolean("wallpaper_operation_finished", false);
            wallpaperManagerScrollY = Math.max(0, state.getInt("wallpaper_manager_scroll_y", 0));
            wallpaperManagerPendingRestoreScrollY = wallpaperManagerScrollY;
            if (restoreWallpaperManager) {
                settingsSubpage = "wallpaper";
                showingSettings = true;
                showingAppManager = false;
            }
        }
        if (LauncherPrefs.EXTENDED.equals(prefs.mode())) prefs.setMode(LauncherPrefs.COMPLETE);
        if (state == null && LauncherPrefs.COMPLETE.equals(prefs.mode())) {
            android.content.SharedPreferences workspace = workspacePreferences();
            int defaultPage = Math.max(0, Math.min(WorkspaceLayout.MAX_PAGES - 1,
                workspace.getInt("home_default_page", 0)));
            workspace.edit().putInt("home_current_page", defaultPage).apply();
        }
        if (!LauncherPrefs.SIMPLE.equals(prefs.mode()) && !LauncherPrefs.COMPLETE.equals(prefs.mode())) {
            showModePicker(true); return;
        }
        render();
        if (getIntent() != null && getIntent().getBooleanExtra("open_freezer", false)) {
            Intent launchIntent = getIntent();
            launchIntent.removeExtra("open_freezer");
            String freezePackage = launchIntent.getStringExtra("freeze_package");
            boolean shizukuHelp = launchIntent.getBooleanExtra("open_shizuku_help", false);
            launchIntent.removeExtra("freeze_package");
            launchIntent.removeExtra("open_shizuku_help");
            showFreezerLimits();
            if (shizukuHelp) gestureHandler.post(this::showShizukuSetupHelp);
            if (freezePackage != null && !freezePackage.isEmpty())
                gestureHandler.post(() -> {
                    ResolveInfo target = findApp(freezePackage);
                    if (target != null) openFreezeControls(target);
                    else showMessage(isIndonesian() ? "Aplikasi tidak ditemukan." : "Application was not found.");
                });
        } else if (restoreWallpaperManager) {
            // MainActivity can be killed while an external document picker is visible.
            // Recreate Wallpaper Manager before the picker result or HOME intent returns.
            showWallpaperSettings();
            wallpaperPickerFromSettings = restoreWallpaperPickerGuard;
            wallpaperManagerReturnProtected = restoreWallpaperReturnGuard;
            preserveSettingsOnNextResume = restoreWallpaperPreserve;
            pendingLockWallpaper = state.getBoolean("pending_lock_wallpaper", false);
            pendingLandscapeWallpaper = state.getBoolean("pending_landscape_wallpaper", false);
            wallpaperOperationFinished = state.getBoolean("wallpaper_operation_finished", false);
        } else if (state != null && state.getBoolean("restore_settings_after_theme_change", false)) {
            showSettings();
        }
        if (hasStorageIntegrationReady()) ensureSharedStorageFolders();
    }

    private File themeIconDirectory() {
        return themeIconDirectoryForMode(prefs.mode());
    }

    private File themeIconDirectoryForMode(String mode) {
        String suffix = LauncherPrefs.COMPLETE.equals(mode) ? "complete" : "simple";
        return new File(new File(getFilesDir(), "theme-icons"), suffix);
    }

    private android.content.SharedPreferences themeIconPreferences() {
        return themeIconPreferencesForMode(prefs.mode());
    }

    private android.content.SharedPreferences themeIconPreferencesForMode(String mode) {
        String suffix = LauncherPrefs.COMPLETE.equals(mode) ? "complete" : "simple";
        return getSharedPreferences("qrierr_theme_icons_" + suffix, MODE_PRIVATE);
    }

    private android.content.SharedPreferences modeContentPreferences() {
        return modeContentPreferencesForMode(prefs.mode());
    }

    private android.content.SharedPreferences modeContentPreferencesForMode(String mode) {
        String suffix = LauncherPrefs.COMPLETE.equals(mode) ? "complete" : "simple";
        return getSharedPreferences("qrierr_mode_" + suffix, MODE_PRIVATE);
    }

    private void setWorkspaceBehindDrawerVisible(boolean visible) {
        if (!LauncherPrefs.COMPLETE.equals(prefs.mode()) || workspaceGestureArea == null) return;
        workspaceGestureArea.setVisibility(visible && !temporaryHideAll
            && workspaceSelectionOverlayDepth == 0 ? View.VISIBLE : View.INVISIBLE);
    }

    private void beginWorkspaceSelectionOverlay() {
        if (!LauncherPrefs.COMPLETE.equals(prefs.mode())) return;
        workspaceSelectionOverlayDepth++;
        setWorkspaceBehindDrawerVisible(false);
    }

    private void endWorkspaceSelectionOverlay() {
        if (!LauncherPrefs.COMPLETE.equals(prefs.mode())) return;
        workspaceSelectionOverlayDepth = Math.max(0, workspaceSelectionOverlayDepth - 1);
        setWorkspaceBehindDrawerVisible(true);
    }

    private void closeDrawerAndReturnHomePage() {
        // Persist the currently visible workspace page before dismissing the drawer.
        if (workspacePagerView instanceof HorizontalScrollView) {
            int width = Math.max(1, launcherPageWidthPx());
            int page = Math.max(0, Math.round(
                ((HorizontalScrollView) workspacePagerView).getScrollX() / (float) width));
            workspacePreferences().edit()
                .putInt("home_current_page", page).apply();
        }
        if (drawerOverlay != null && screenRoot != null) {
            screenRoot.removeView(drawerOverlay);
            drawerOverlay = null;
        }
        drawerSortToggle = null;
        setWorkspaceBehindDrawerVisible(true);
    }

    private void clearSearchState(boolean closeDrawer) {
        EditText active = searchField;
        if (active != null) {
            try {
                ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(active.getWindowToken(), 0);
                active.setText("");
                active.clearFocus();
            } catch (Exception ignored) { }
        }
        simpleSearchQuery = "";
        drawerSearchQuery = "";
        searchField = null;
        if (closeDrawer && drawerOverlay != null && screenRoot != null)
            closeDrawerAndReturnHomePage();
    }

    @Override public void onBackPressed() {
        if (widgetResizeOverlay != null) {
            finishWidgetResize();
            return;
        }
        if (selectedWidgetEditFrame != null) {
            showWidgetEditControls(null);
            setWorkspaceEditMode(false);
            return;
        }
        if (searchField != null && (searchField.hasFocus()
                || searchField.length() > 0 || !simpleSearchQuery.isEmpty() || !drawerSearchQuery.isEmpty())) {
            clearSearchState(true);
            if (LauncherPrefs.SIMPLE.equals(prefs.mode()) && !showingSettings && !showingAppManager) {
                filterSimpleApps();
                if (appAdapter != null) appAdapter.notifyDataSetChanged();
            }
            return;
        }
        if (drawerOverlay != null && screenRoot != null) {
            clearSearchState(false);
            closeDrawerAndReturnHomePage();
            return;
        }
        if ((showingSettings || showingAppManager) && !settingsSubpage.isEmpty()) {
            if (isWallpaperManagerVisible()) {
                wallpaperManagerReturnProtected = false;
                wallpaperOperationFinished = false;
                preserveSettingsOnNextResume = false;
                wallpaperPickerFromSettings = false;
            }
            settingsSubpage = "";
            showSettings();
            return;
        }
        if (showingSettings || showingAppManager) {
            settingsSubpage = "";
            showingSettings = false;
            showingAppManager = false;
            settingsAuthenticated = false;
            render();
            return;
        }
        if (returnToFirstWorkspacePage()) return;
        // A launcher home surface must not finish and expose a different HOME app.
    }

    @Override public boolean onKeyDown(int keyCode, android.view.KeyEvent event) {
        if (keyCode == android.view.KeyEvent.KEYCODE_HOME) {
            returnToLauncherHome();
            return true;
        }
        if ((keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == android.view.KeyEvent.KEYCODE_ENTER)
                && (showingSettings || showingAppManager || drawerOverlay != null
                    || isWorkspacePastFirstPage())) {
            returnToLauncherHome();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private boolean isWorkspacePastFirstPage() {
        return workspacePagerView instanceof HorizontalScrollView
            && ((HorizontalScrollView) workspacePagerView).getScrollX() > dp(24);
    }

    private boolean returnToFirstWorkspacePage() {
        if (!(workspacePagerView instanceof HorizontalScrollView) || !isWorkspacePastFirstPage())
            return false;
        HorizontalScrollView pager = (HorizontalScrollView) workspacePagerView;
        pager.smoothScrollTo(0, 0);
        workspacePreferences().edit()
            .putInt("home_current_page", 0).apply();
        simpleStartOnAppsPage = false;
        return true;
    }

    private void returnToLauncherHome() {
        if (widgetResizeOverlay != null) finishWidgetResize();
        if (selectedWidgetEditFrame != null) {
            showWidgetEditControls(null);
            setWorkspaceEditMode(false);
        }
        clearSearchState(false);
        if (drawerOverlay != null && screenRoot != null) {
            screenRoot.removeView(drawerOverlay);
            drawerOverlay = null;
        }
        drawerSortToggle = null;
        setWorkspaceBehindDrawerVisible(true);
        boolean leavingSettings = showingSettings || showingAppManager;
        settingsAuthenticated = false;
        showingSettings = false;
        showingAppManager = false;
        settingsSubpage = "";
        if (leavingSettings) render();
        else returnToFirstWorkspacePage();
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        outState.putInt("pending_widget_pick_id", pendingPickWidgetId);
        outState.putBoolean("pending_default_clock_widget", pendingDefaultClockWidget);
        outState.putInt("configuring_widget_id", configuringWidgetId);
        outState.putInt("pending_page_wallpaper_page", pendingPageWallpaperPage);
        if (pendingHomepackWidgetGeometry != null)
            outState.putString("pending_homepack_widget_geometry", pendingHomepackWidgetGeometry.toString());
        outState.putBoolean("restore_settings_after_theme_change",
            showingSettings && settingsSubpage.isEmpty());
        outState.putBoolean("wallpaper_manager_visible", isWallpaperManagerVisible());
        outState.putBoolean("wallpaper_picker_from_settings", wallpaperPickerFromSettings);
        outState.putBoolean("wallpaper_manager_return_protected", wallpaperManagerReturnProtected);
        outState.putBoolean("preserve_settings_on_resume", preserveSettingsOnNextResume);
        outState.putBoolean("pending_lock_wallpaper", pendingLockWallpaper);
        outState.putBoolean("pending_landscape_wallpaper", pendingLandscapeWallpaper);
        outState.putBoolean("wallpaper_operation_finished", wallpaperOperationFinished);
        outState.putInt("wallpaper_manager_scroll_y", wallpaperManagerScrollView == null
            ? wallpaperManagerScrollY : Math.max(0, wallpaperManagerScrollView.getScrollY()));
        super.onSaveInstanceState(outState);
    }

    private AlertDialog modeDialog;

    private int pendingModeSelection = -1;

    private boolean hasStorageIntegrationReady() {
        if (Build.VERSION.SDK_INT == 29) return getDocumentsTreeUriForSelectedStorage() != null;
        return hasSharedStorageAccess();
    }

    private void showFirstRunPermissionSetup() {
        boolean storageReady = hasStorageIntegrationReady();
        boolean usageReady = hasUsageStatsAccess();
        boolean shizukuReady = false;
        try { shizukuReady = isShizukuReady(); } catch (Exception ignored) { }
        String status = (isIndonesian() ? "Status izin QRierrM" : "QRierrM permission status")
            + "\n\n"
            + (storageReady ? "✓ " : "○ ")
            + (isIndonesian() ? "Akses penyimpanan bersama" : "Shared storage access")
            + "\n"
            + (usageReady ? "✓ " : "○ ")
            + (isIndonesian() ? "Akses penggunaan aplikasi (izin utama untuk fitur sortir aktivitas)" : "App Usage Access (core permission for activity sorting)")
            + "\n"
            + (shizukuReady ? "✓ " : "○ ")
            + (isIndonesian() ? "Shizuku (opsional, untuk fitur Freeze)" : "Shizuku (optional, for Freeze)");
        String[] actions = new String[] {
            (storageReady ? "✓ " : "○ ") + (isIndonesian() ? "Atur akses penyimpanan" : "Set up storage access"),
            (usageReady ? "✓ " : "○ ") + (isIndonesian() ? "Atur Usage Access" : "Set up Usage Access"),
            (shizukuReady ? "✓ " : "○ ") + (isIndonesian() ? "Panduan Shizuku (opsional)" : "Shizuku setup guide (optional)")
        };
        new AnimatedAlertDialogBuilder()
            .setTitle(isIndonesian() ? "Integrasi Izin QRierrM" : "QRierrM Permission Setup")
            .setMessage(status + "\n\n" + (isIndonesian()
                ? "Aktifkan akses penyimpanan dan Usage Access. Shizuku tidak wajib dan dapat diatur nanti."
                : "Enable storage access and Usage Access. Shizuku is optional and can be configured later."))
            .setItems(actions, (dialog, which) -> {
                if (which == 0) {
                    if (Build.VERSION.SDK_INT == 29 && !hasStorageIntegrationReady()) requestDocumentsRoot();
                    else if (!hasStorageIntegrationReady()) requestSharedStorageAccess();
                    else showMessage(isIndonesian() ? "Integrasi penyimpanan sudah aktif." : "Storage integration is already enabled.");
                } else if (which == 1) {
                    if (!hasUsageStatsAccess()) requestUsageStatsAccess();
                    else showMessage(isIndonesian() ? "Usage Access sudah aktif." : "Usage Access is already enabled.");
                } else if (which == 2) {
                    showShizukuSetupHelp();
                }
            })
            .setPositiveButton(isIndonesian() ? "Selesai" : "Done", null)
            .show();
    }

    private void addStorageChoiceRow(LinearLayout parent, String title,
            boolean selected, boolean enabled, Runnable action, int ink) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(3), 0, dp(3));
        TextView name = label(title, 11, true, ink);
        row.addView(name, new LinearLayout.LayoutParams(0, dp(34), 1f));
        TextView button = label(selected
            ? (isIndonesian() ? "Dipilih" : "Selected")
            : (isIndonesian() ? "Pilih" : "Choose"), 11, true,
            selected ? ink : Color.WHITE);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(10), dp(6), dp(10), dp(6));
        button.setBackground(round(selected ? permissionSurfaceForModePicker() : ACCENT, 9));
        button.setEnabled(enabled && !selected);
        button.setAlpha(enabled ? 1f : 0.45f);
        row.addView(button, new LinearLayout.LayoutParams(dp(82), dp(34)));
        button.setOnClickListener(v -> action.run());
        parent.addView(row);
    }

    private void addFirstRunPermissionRow(LinearLayout parent, String title,
            boolean granted, Runnable action, int ink) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(4), 0, dp(2));
        TextView name = label(title, 11, true, ink);
        row.addView(name, new LinearLayout.LayoutParams(0, dp(34), 1f));
        TextView button = label(granted
            ? (isIndonesian() ? "Aktif" : "Ready")
            : (isIndonesian() ? "Atur" : "Set up"), 11, true,
            granted ? ink : Color.WHITE);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(12), dp(6), dp(12), dp(6));
        button.setBackground(round(granted ? permissionSurfaceForModePicker() : ACCENT, 9));
        button.setEnabled(!granted);
        row.addView(button, new LinearLayout.LayoutParams(dp(82), dp(34)));
        button.setOnClickListener(v -> action.run());
        parent.addView(row);
    }

    private void runFirstRunPermissionSetup() {
        if ((pendingFirstRunPermissionMask & 1) != 0) {
            pendingFirstRunPermissionMask &= ~1;
            if (!hasStorageIntegrationReady()) {
                if (Build.VERSION.SDK_INT == 29) requestDocumentsRoot();
                else requestSharedStorageAccess();
                return;
            }
        }
        if ((pendingFirstRunPermissionMask & 2) != 0) {
            pendingFirstRunPermissionMask &= ~2;
            if (!hasUsageStatsAccess()) {
                waitingForUsagePermissionReturn = true;
                requestUsageStatsAccess();
                return;
            }
        }
        boolean openedShizukuHelp = false;
        if ((pendingFirstRunPermissionMask & 4) != 0) {
            pendingFirstRunPermissionMask &= ~4;
            try {
                if (!isShizukuReady()) {
                    showShizukuSetupHelp();
                    openedShizukuHelp = true;
                }
            } catch (Exception ignored) {
                showShizukuSetupHelp();
                openedShizukuHelp = true;
            }
        }
        if (pendingFirstRunPermissionMask == 0 && !openedShizukuHelp) {
            showMessage(isIndonesian()
                ? "Pemeriksaan izin selesai. Izin yang ditolak dapat diaktifkan nanti melalui pengaturan Android."
                : "Permission setup finished. Denied permissions can be enabled later in Android Settings.");
        }
    }

    private void showModePicker(boolean firstRun) {
        try { ACCENT = Color.parseColor(prefs.uiColor()); }
        catch (Exception ignored) { ACCENT = Color.rgb(164, 116, 73); }
        boolean dark = prefs.isDark();
        boolean adaptiveBase = prefs.isAdaptive()
            && (prefs.wallpaperUri() == null || prefs.wallpaperUri().isEmpty())
            && (prefs.landscapeWallpaperUri() == null || prefs.landscapeWallpaperUri().isEmpty())
            && prefs.wallpaperSolidColor() == Color.TRANSPARENT;
        int ink = adaptiveBase ? Color.rgb(126, 78, 43)
            : dark ? Color.WHITE : Color.rgb(35,31,27);
        int surface = adaptiveBase ? Color.WHITE : dark ? Color.BLACK : Color.WHITE;
        int selectedSurface = adaptiveBase ? Color.WHITE
            : dark ? Color.rgb(43,31,22) : Color.rgb(250,243,235);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(8), dp(12), dp(12));
        TextView intro = label(isIndonesian() ? "Pilih satu mode untuk melanjutkan" : "Select one mode to continue", 13, false, ACCENT);
        intro.setGravity(Gravity.CENTER);
        intro.setPadding(0, dp(4), 0, dp(18));
        content.addView(intro);
        if (firstRun) {
            TextView languageChoice = label(
                (isIndonesian() ? "Bahasa: " : "Language: ") + languageDisplayName()
                    + (isIndonesian() ? "  •  Ubah" : "  •  Change"),
                12, true, ACCENT);
            languageChoice.setGravity(Gravity.CENTER);
            languageChoice.setPadding(dp(10), dp(8), dp(10), dp(8));
            languageChoice.setBackground(round(permissionSurfaceForModePicker(), 12));
            languageChoice.setOnClickListener(v -> {
                String[] languages = {"System default", "English", "Bahasa Indonesia"};
                int selectedLanguage = "id".equals(prefs.language()) ? 2
                    : "en".equals(prefs.language()) ? 1 : 0;
                new AnimatedAlertDialogBuilder().setTitle("Language")
                    .setSingleChoiceItems(languages, selectedLanguage, (dialog, which) -> {
                        prefs.setLanguage(which == 2 ? "id" : which == 1 ? "en" : "system");
                        dialog.dismiss();
                        if (modeDialog != null) modeDialog.dismiss();
                        showModePicker(true);
                    }).setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null).show();
            });
            LinearLayout.LayoutParams languageParams = new LinearLayout.LayoutParams(-1, dp(38));
            languageParams.bottomMargin = dp(12);
            content.addView(languageChoice, languageParams);
        }
        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        choices.setGravity(Gravity.CENTER);
        String[] names = new String[]{"Simple", "Complete"};
        String[] descriptions = isIndonesian() ? new String[]{"Ringkas", "Workspace"} : new String[]{"Minimal", "Workspace"};
        LinearLayout[] cards = new LinearLayout[2];
        TextView confirm = label(isIndonesian() ? "Konfirmasi pilihan" : "Confirm selection", 14, true, Color.WHITE);
        for (int i = 0; i < 2; i++) {
            final int selected = i;
            LinearLayout card = new LinearLayout(this);
            cards[i] = card;
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER);
            card.setPadding(dp(4), dp(8), dp(4), dp(8));
            card.setBackground(round(surface, 14));
            int previewBackground = prefs.uiBackgroundColor();
            int previewAccent = ACCENT;
            try { previewAccent = Color.parseColor(prefs.uiColor()); } catch (Exception ignored) { }
            ModePreview preview = new ModePreview(this, i, previewBackground, previewAccent);
            card.addView(preview, new LinearLayout.LayoutParams(-1, dp(64)));
            TextView mode = label(names[i], 12, true, ink);
            mode.setGravity(Gravity.CENTER);
            mode.setPadding(0, dp(8), 0, dp(2));
            card.addView(mode);
            TextView description = label(descriptions[i], 10, false,
                adaptiveBase ? ink : dark ? Color.LTGRAY : Color.DKGRAY);
            description.setGravity(Gravity.CENTER);
            card.addView(description);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) params.leftMargin = dp(6);
            choices.addView(card, params);
            card.setOnClickListener(v -> {
                pendingModeSelection = selected;
                for (int j = 0; j < cards.length; j++) {
                    cards[j].setBackground(round(j == selected ? selectedSurface : surface, 14));
                    cards[j].setElevation(j == selected ? dp(4) : 0);
                }
                confirm.setEnabled(true);
                confirm.setAlpha(1f);
            });
        }
        content.addView(choices, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (firstRun) {
            LinearLayout storagePanel = new LinearLayout(this);
            storagePanel.setOrientation(LinearLayout.VERTICAL);
            storagePanel.setPadding(dp(12), dp(9), dp(12), dp(9));
            GradientDrawable storageBackground = round(prefs.uiBackgroundColor(), 14);
            storageBackground.setStroke(uiOutlineStroke(), ACCENT);
            storagePanel.setBackground(storageBackground);
            LinearLayout.LayoutParams storageParams = new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT);
            storageParams.topMargin = dp(10);
            TextView storageTitle = label(isIndonesian() ? "Lokasi Penyimpanan QRierr Documents" : "QRierr Documents Storage Location",
                13, true, ACCENT);
            storagePanel.addView(storageTitle);
            boolean removableStorageAvailable = hasRemovableBackupStorage();
            String selectedStorage = getSharedPreferences("qrierr_launcher", MODE_PRIVATE)
                .getString("backup_storage", "internal");
            if ("sd".equals(selectedStorage) && !removableStorageAvailable) {
                selectedStorage = "internal";
                getSharedPreferences("qrierr_launcher", MODE_PRIVATE).edit()
                    .putString("backup_storage", "internal").apply();
            }
            addStorageChoiceRow(storagePanel, isIndonesian() ? "Penyimpanan internal" : "Internal storage",
                "internal".equals(selectedStorage), true, () -> {
                    getSharedPreferences("qrierr_launcher", MODE_PRIVATE).edit()
                        .putString("backup_storage", "internal").apply();
                    ensureSharedStorageFolders();
                    if (modeDialog != null) modeDialog.dismiss();
                    showModePicker(true);
                }, ink);
            addStorageChoiceRow(storagePanel, isIndonesian() ? "Kartu SD" : "SD card",
                "sd".equals(selectedStorage), removableStorageAvailable, () -> {
                    getSharedPreferences("qrierr_launcher", MODE_PRIVATE).edit()
                        .putString("backup_storage", "sd").apply();
                    ensureSharedStorageFolders();
                    if (modeDialog != null) modeDialog.dismiss();
                    showModePicker(true);
                }, ink);
            TextView storageHint = label(isIndonesian()
                ? "Folder tujuan: QRierr Documents/QRierrM/ (Backup Settings dan Themes)."
                : "Destination: QRierr Documents/QRierrM/ (Backup Settings and Themes).",
                10, false, dark ? Color.LTGRAY : Color.DKGRAY);
            storageHint.setPadding(0, dp(3), 0, 0);
            storagePanel.addView(storageHint);
            if (!removableStorageAvailable) {
                TextView unavailable = label(isIndonesian()
                    ? "Kartu SD tidak tersedia; penyimpanan internal digunakan."
                    : "No mounted SD card is available; internal storage will be used.",
                    10, false, dark ? Color.LTGRAY : Color.DKGRAY);
                unavailable.setPadding(0, dp(3), 0, 0);
                storagePanel.addView(unavailable);
            }
            content.addView(storagePanel, storageParams);
        }

        int permissionBase = prefs.uiBackgroundColor();
        int permissionSurface = Color.argb(uiBackgroundAlpha(), Color.red(permissionBase),
            Color.green(permissionBase), Color.blue(permissionBase));
        LinearLayout permissionPanel = new LinearLayout(this);
        permissionPanel.setOrientation(LinearLayout.VERTICAL);
        permissionPanel.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable permissionBackground = round(permissionSurface, 12);
        permissionBackground.setStroke(uiOutlineStroke(), ACCENT);
        permissionPanel.setBackground(permissionBackground);
        LinearLayout.LayoutParams permissionParams = new LinearLayout.LayoutParams(-1, -2);
        permissionParams.topMargin = dp(10);
        TextView permissionTitle = label(isIndonesian() ? "Izin utama" : "Required access", 12, true, ink);
        permissionPanel.addView(permissionTitle);
        addFirstRunPermissionRow(permissionPanel,
            isIndonesian() ? "Akses penyimpanan" : "Storage access",
            hasStorageIntegrationReady(),
            () -> {
                pendingFirstRunPermissionMask = 1;
                runFirstRunPermissionSetup();
            }, ink);
        addFirstRunPermissionRow(permissionPanel,
            isIndonesian() ? "Usage Access" : "Usage Access",
            hasUsageStatsAccess(),
            () -> {
                pendingFirstRunPermissionMask = 2;
                runFirstRunPermissionSetup();
            }, ink);
        TextView permissionHint = label(isIndonesian()
            ? "Shizuku opsional dan bisa diaktifkan nanti di Settings."
            : "Shizuku is optional and can be enabled later in Settings.", 10, false, ink);
        permissionHint.setPadding(dp(2), dp(4), dp(2), 0);
        permissionPanel.addView(permissionHint);
        content.addView(permissionPanel, permissionParams);
        if (firstRun) {
            LinearLayout defaultPanel = new LinearLayout(this);
            defaultPanel.setOrientation(LinearLayout.VERTICAL);
            defaultPanel.setPadding(dp(12), dp(9), dp(12), dp(9));
            GradientDrawable defaultBackground = round(prefs.uiBackgroundColor(), 14);
            defaultBackground.setStroke(uiOutlineStroke(), ACCENT);
            defaultPanel.setBackground(defaultBackground);
            LinearLayout.LayoutParams defaultParams = new LinearLayout.LayoutParams(-1, -2);
            defaultParams.topMargin = dp(10);
            TextView defaultTitle = label(isIndonesian() ? "Launcher Default" : "Default Launcher", 13, true, ACCENT);
            defaultPanel.addView(defaultTitle);
            TextView defaultStatus = label(isDefaultHomeLauncher()
                ? (isIndonesian() ? "QRierrM sudah menjadi launcher default" : "QRierrM is currently the default launcher")
                : (isIndonesian() ? "QRierrM belum menjadi launcher default" : "QRierrM is not the default launcher yet"), 11, false, ink);
            defaultStatus.setPadding(0, dp(3), 0, dp(7));
            defaultPanel.addView(defaultStatus);
            TextView defaultButton = label(isIndonesian() ? "Atur sebagai launcher default" : "Set as default launcher", 12, true, Color.WHITE);
            defaultButton.setGravity(Gravity.CENTER);
            defaultButton.setPadding(dp(10), dp(9), dp(10), dp(9));
            defaultButton.setBackground(round(ACCENT, 10));
            defaultPanel.addView(defaultButton, new LinearLayout.LayoutParams(-1, dp(40)));
            defaultButton.setOnClickListener(v -> {
                if (isDefaultHomeLauncher()) {
                    defaultStatus.setText(isIndonesian() ? "QRierrM sudah menjadi launcher default" : "QRierrM is currently the default launcher");
                } else {
                    requestDefaultLauncher();
                }
            });
            content.addView(defaultPanel, defaultParams);
        }
        confirm.setGravity(Gravity.CENTER);
        confirm.setBackground(round(ACCENT, 24));
        confirm.setPadding(dp(28), dp(13), dp(28), dp(13));
        confirm.setEnabled(false);
        confirm.setAlpha(0.45f);
        LinearLayout.LayoutParams confirmParams = new LinearLayout.LayoutParams(-1, dp(48));
        confirmParams.topMargin = dp(34);
        confirmParams.leftMargin = dp(12);
        confirmParams.rightMargin = dp(12);
        content.addView(confirm, confirmParams);
        modeDialog = new AnimatedAlertDialogBuilder()
            .setTitle(firstRun ? (isIndonesian() ? "Selamat datang di QRierrM" : "Welcome to QRierrM") : (isIndonesian() ? "Mode launcher" : "Launcher mode"))
            .setView(content).setCancelable(!firstRun)
            .setNegativeButton(firstRun ? null : (isIndonesian() ? "Batal" : "Cancel"), firstRun ? null : (d, w) -> {})
            .create();
        confirm.setOnClickListener(v -> {
            if (pendingModeSelection < 0) return;
            if (firstRun && (!hasStorageIntegrationReady() || !hasUsageStatsAccess())) {
                pendingFirstRunPermissionMask = 0;
                if (!hasStorageIntegrationReady()) pendingFirstRunPermissionMask |= 1;
                if (!hasUsageStatsAccess()) pendingFirstRunPermissionMask |= 2;
                showMessage(isIndonesian()
                    ? "Akses penyimpanan dan Usage Access harus diizinkan sebelum melanjutkan. Shizuku tetap opsional."
                    : "Storage access and Usage Access must be granted before continuing. Shizuku remains optional.");
                runFirstRunPermissionSetup();
                return;
            }
            switchLauncherMode(pendingModeSelection == 0 ? LauncherPrefs.SIMPLE : LauncherPrefs.COMPLETE);
            modeDialog.dismiss();
            pendingModeSelection = -1;
            render();
        });
        modeDialog.show();
        modeDialog.setCanceledOnTouchOutside(!firstRun);
        animateDialogEntrance(modeDialog);
        android.view.Window window = modeDialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(uiSurfaceDrawable(18));
            window.setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - dp(32), dp(520)), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private static final class ModePreview extends View {
        private final int mode;
        private final int backgroundColor;
        private final int accentColor;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ModePreview(Activity activity, int mode, int backgroundColor, int accentColor) {
            super(activity);
            this.mode = mode;
            this.backgroundColor = backgroundColor;
            this.accentColor = accentColor;
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        }
        private void box(Canvas c, float l, float t, float r, float b, int color, float radius) {
            paint.setColor(color); paint.setStyle(Paint.Style.FILL);
            c.drawRoundRect(new RectF(l,t,r,b), radius, radius, paint);
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w=getWidth(), h=getHeight();
            // Paint the complete preview bounds; otherwise the card's selected-state
            // background bleeds through around the inset preview and looks brown.
            canvas.drawColor(backgroundColor);
            int panel = backgroundColor;
            int accent = accentColor;
            int muted = Color.rgb(
                (Color.red(panel) * 3 + Color.red(accent)) / 4,
                (Color.green(panel) * 3 + Color.green(accent)) / 4,
                (Color.blue(panel) * 3 + Color.blue(accent)) / 4);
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

    @Override protected void onStart() {
        super.onStart();
        try {
            widgetHost.startListening();
            widgetHostListening = true;
            if (widgetContainer != null) {
                restoreAndroidWidgets();
                ensureDefaultClockWidget();
            }
        } catch (Exception error) {
            widgetHostListening = false;
            android.util.Log.w("QRierrM", "Widget host could not start listening.", error);
        }
    }
    @Override protected void onStop() {
        try { widgetHost.stopListening(); } catch (Exception ignored) { }
        widgetHostListening = false;
        super.onStop();
    }

    @Override protected void onUserLeaveHint() {
        if (appOptionsDialog != null && appOptionsDialog.isShowing()) appOptionsDialog.dismiss();
        if (folderDialog != null && folderDialog.isShowing()) folderDialog.dismiss();
        if (searchField != null || !simpleSearchQuery.isEmpty() || !drawerSearchQuery.isEmpty()) {
            clearSearchState(true);
        }
        if ((showingSettings || showingAppManager) && !launchedExternalApp
                && !preserveSettingsOnNextResume && !wallpaperPickerFromSettings
                && !wallpaperManagerReturnProtected) {
            exitSettingsOnResume = false;
            settingsAuthenticated = false;
            showingSettings = false;
            showingAppManager = false;
            settingsSubpage = "";
            render();
        }
        super.onUserLeaveHint();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra("open_freezer", false)) {
            intent.removeExtra("open_freezer");
            String freezePackage = intent.getStringExtra("freeze_package");
            boolean shizukuHelp = intent.getBooleanExtra("open_shizuku_help", false);
            intent.removeExtra("freeze_package");
            intent.removeExtra("open_shizuku_help");
            showFreezerLimits();
            if (shizukuHelp) gestureHandler.post(this::showShizukuSetupHelp);
            if (freezePackage != null && !freezePackage.isEmpty())
                gestureHandler.post(() -> {
                    ResolveInfo target = findApp(freezePackage);
                    if (target != null) openFreezeControls(target);
                    else showMessage(isIndonesian() ? "Aplikasi tidak ditemukan." : "Application was not found.");
                });
            return;
        }
        if ((wallpaperPickerFromSettings || wallpaperManagerReturnProtected)
                && isWallpaperManagerVisible() && intent != null
                && Intent.ACTION_MAIN.equals(intent.getAction())
                && intent.hasCategory(Intent.CATEGORY_HOME)) {
            // Consume the one delayed HOME handoff caused by the picker/system
            // wallpaper service. Clear the guard immediately so a later user Home
            // action is not swallowed.
            exitSettingsOnResume = false;
            wallpaperManagerReturnProtected = false;
            wallpaperOperationFinished = false;
            wallpaperPickerFromSettings = false;
            preserveSettingsOnNextResume = false;
            if (wallpaperManagerProtectionRelease != null)
                gestureHandler.removeCallbacks(wallpaperManagerProtectionRelease);
            wallpaperManagerProtectionRelease = null;
            return;
        }
        if (intent != null && Intent.ACTION_MAIN.equals(intent.getAction())
                && intent.hasCategory(Intent.CATEGORY_HOME)) {
            if (widgetResizeOverlay != null) finishWidgetResize();
            if (drawerOverlay != null && !showingSettings && !showingAppManager) {
                clearSearchState(false);
                closeDrawerAndReturnHomePage();
                return;
            }
            boolean leavingSettings = showingSettings || showingAppManager;
            clearSearchState(true);
            settingsAuthenticated = false;
            showingSettings = false;
            showingAppManager = false;
            settingsSubpage = "";
            if (leavingSettings) {
                render();
            } else if (drawerOverlay != null && screenRoot != null) {
                closeDrawerAndReturnHomePage();
                return;
            }
            returnToFirstWorkspacePage();
            // If QRierrM is already on the first Home page, leave its view hierarchy intact.
        }
    }

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN
                && selectedWidgetEditFrame != null) {
            android.graphics.Rect selectedBounds = new android.graphics.Rect();
            boolean visible = selectedWidgetEditFrame.isAttachedToWindow()
                && selectedWidgetEditFrame.getGlobalVisibleRect(selectedBounds);
            if (!visible || !selectedBounds.contains(Math.round(event.getRawX()),
                    Math.round(event.getRawY()))) {
                showWidgetEditControls(null);
                setWorkspaceEditMode(false);
            }
        }
        if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
            int touchX = Math.round(event.getRawX());
            int touchY = Math.round(event.getRawY());
            if (isTouchOutsideDialog(appOptionsDialog, touchX, touchY)
                    || isTouchOutsideDialog(folderDialog, touchX, touchY)) {
                if (appOptionsDialog != null && appOptionsDialog.isShowing()) appOptionsDialog.dismiss();
                if (folderDialog != null && folderDialog.isShowing()) folderDialog.dismiss();
                return true;
            }
        }
        // Do not release the Wallpaper Manager return guard on an arbitrary touch.
        // A delayed HOME intent from the picker/system wallpaper operation can arrive
        // after the first touch; releasing here would send the user back to Home again.
        return super.dispatchTouchEvent(event);
    }

    private boolean isTouchOutsideDialog(AlertDialog dialog, int x, int y) {
        if (dialog == null || !dialog.isShowing() || dialog.getWindow() == null) return false;
        android.graphics.Rect bounds = new android.graphics.Rect();
        // The decor can occupy the full display when FLAG_LAYOUT_IN_SCREEN is active.
        // Test the dialog content bounds instead, so taps below/around the actual panel dismiss it.
        View content = dialog.findViewById(android.R.id.content);
        if (content == null || !content.getGlobalVisibleRect(bounds)) {
            if (!dialog.getWindow().getDecorView().getGlobalVisibleRect(bounds)) return false;
        }
        return !bounds.contains(x, y);
    }

    @Override protected void onResume() {
        super.onResume();
        attemptAutomaticSettingsRestore();
        if (themeManagerReturnProtected && showingSettings && "themes".equals(settingsSubpage)) {
            themeManagerReturnProtected = false;
            return;
        }
        if (waitingForUsagePermissionReturn) {
            waitingForUsagePermissionReturn = false;
            runFirstRunPermissionSetup();
        }
        if (hasSharedStorageAccess()) ensureSharedStorageFolders();
        if ((wallpaperPickerFromSettings || wallpaperManagerReturnProtected)
                && isWallpaperManagerVisible()) {
            applyWallpaperManagerWindowInsets();
            // Keep the already-attached Wallpaper Manager hierarchy in place while the
            // system wallpaper service returns. Restore the exact scroll offset after
            // Android has reapplied window insets so clearing a wallpaper cannot jump
            // the manager back toward the top of the page.
            exitSettingsOnResume = false;
            launchedExternalApp = false;
            // Android may recalculate the decor insets while returning from the picker
            // or wallpaper service. Restore only the saved ScrollView offset after that
            // layout pass; never rebuild the manager or change its child hierarchy.
            ScrollView managerScroll = wallpaperManagerScrollView;
            if (managerScroll != null) managerScroll.post(this::restoreWallpaperManagerScrollPosition);
            return;
        }
        if (exitSettingsOnResume && isWallpaperManagerVisible()) {
            exitSettingsOnResume = false;
            return;
        }
        if (exitSettingsOnResume) {
            exitSettingsOnResume = false;
            showingSettings = false;
            showingAppManager = false;
            settingsSubpage = "";
            settingsAuthenticated = false;
            render();
            return;
        }
        if (launchedExternalApp) {
            launchedExternalApp = false;
            if (!wallpaperManagerReturnProtected && !wallpaperPickerFromSettings
                    && !isWallpaperManagerVisible() && (showingSettings || showingAppManager)) {
                showingSettings = false;
                showingAppManager = false;
                settingsSubpage = "";
                settingsAuthenticated = false;
                render();
            }
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 4121) {
            if (hasSharedStorageAccess()) {
                ensureSharedStorageFolders();
                if (pendingThemeExport != null) savePendingThemeToMediaStore();
                else if (pendingSettingsBackup) saveSettingsBackupToMediaStore();
            } else showMessage(isIndonesian()
                ? "Izinkan akses penyimpanan agar folder QRierr Documents dapat dibuat."
                : "Allow storage access so QRierr Documents folders can be created.");
            if (pendingFirstRunPermissionMask != 0) runFirstRunPermissionSetup();
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 4120) {
            if (hasSharedStorageAccess()) {
                ensureSharedStorageFolders();
                if (pendingThemeExport != null) savePendingThemeToMediaStore();
                else if (pendingSettingsBackup) saveSettingsBackupToMediaStore();
                else if (showingSettings) showSettings();
            } else showMessage(isIndonesian()
                ? "Izinkan akses semua file agar QRierrM dapat membuat folder bersama."
                : "Allow all-files access so QRierrM can create its shared folders.");
            if (pendingFirstRunPermissionMask != 0) runFirstRunPermissionSetup();
            return;
        }
        if (requestCode == 4110) {
            showSettings();
            return;
        }
        if (requestCode == 4114) { return; }
        if (requestCode == 4115) {
            String packageName = pendingUninstallPackage;
            pendingUninstallPackage = null;
            if (resultCode == RESULT_OK && packageName != null) launchSystemUninstall(packageName);
            else showMessage(isIndonesian() ? "Penghapusan dibatalkan atau verifikasi gagal." :
                "Uninstall cancelled or device verification failed.");
            return;
        }
        if (requestCode == 4116) {
            String packageName = pendingLaunchPackage;
            pendingLaunchPackage = null;
            ResolveInfo target = packageName == null ? null : findApp(packageName);
            if (resultCode == RESULT_OK && target != null) {
                launchUnlocked(target);
            } else if (resultCode != RESULT_OK) {
                showMessage(isIndonesian() ? "Verifikasi dibatalkan." : "Verification cancelled.");
            }
            return;
        }
        if (requestCode == 4117) {
            String packageName = pendingUnlockPackage;
            pendingUnlockPackage = null;
            if (resultCode == RESULT_OK && packageName != null && prefs.setAppLocked(packageName, false)) {
                showMessage(isIndonesian() ? "Kunci aplikasi dinonaktifkan." : "App Lock disabled.");
                showAppManager();
            } else if (resultCode != RESULT_OK) {
                showMessage(isIndonesian() ? "Verifikasi dibatalkan." : "Verification cancelled.");
            }
            return;
        }
        if (requestCode == 4118) {
            if (resultCode == RESULT_OK) {
                settingsAuthenticated = true;
                showSettings();
            } else {
                showMessage(isIndonesian() ? "Verifikasi dibatalkan." : "Verification cancelled.");
            }
            return;
        }
        if (requestCode == 4119) {
            if (resultCode == RESULT_OK) {
                prefs.setSettingsLockEnabled(false);
                settingsAuthenticated = true;
                showSettings();
            } else {
                showMessage(isIndonesian() ? "Verifikasi dibatalkan." : "Verification cancelled.");
            }
            return;
        }
        if (requestCode == PICK_DOCUMENTS_ROOT_REQUEST) {
            preserveSettingsOnNextResume = false;
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                android.net.Uri tree = data.getData();
                int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                try {
                    getContentResolver().takePersistableUriPermission(tree, flags);
                    String grantedVolume = pendingStorageVolumeId == null ? "primary" : pendingStorageVolumeId;
                    getSharedPreferences(DOCUMENTS_TREE_PREFS, MODE_PRIVATE).edit()
                        .putString(DOCUMENTS_TREE_KEY, tree.toString())
                        .putString(DOCUMENTS_TREE_STORAGE_KEY, grantedVolume).apply();
                    pendingStorageVolumeId = null;
                    CrashLogger.setDocumentsTreeUri(this, tree);
                    if (pendingThemeExport != null) savePendingThemeToDocuments();
                    else if (pendingSettingsBackup) saveSettingsBackupToDocuments();
                    else {
                        if (showingSettings) showSettings();
                        showMessage(isIndonesian() ? "Folder QRierr Documents berhasil dihubungkan." : "QRierr Documents folder connected.");
                    }
                } catch (Exception e) {
                    pendingStorageVolumeId = null;
                    showMessage("Could not access selected folder: " + e.getMessage());
                }
            } else {
                pendingStorageVolumeId = null;
                pendingThemeExport = null;
                pendingSettingsBackup = false;
                showMessage(isIndonesian() ? "Pemilihan folder dibatalkan." : "Folder selection cancelled.");
            }
            if (pendingFirstRunPermissionMask != 0) runFirstRunPermissionSetup();
            return;
        }
        if (requestCode == IMPORT_THEME_REQUEST) {
            preserveSettingsOnNextResume = false;
            if (resultCode == RESULT_OK && data != null && data.getData() != null) importThemeFromUri(data.getData());
            return;
        }
        if (requestCode == EXPORT_THEME_REQUEST) return;
        if (requestCode == PICK_BORDER_IMAGE_REQUEST) {
            preserveSettingsOnNextResume = false;
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                importCustomBorderImage(data.getData());
            }
            return;
        }
        if (requestCode == PICK_LAUNCHER_FONT_REQUEST) {
            preserveSettingsOnNextResume = false;
            if (resultCode == RESULT_OK && data != null && data.getData() != null)
                importLauncherFont(data.getData());
            else if (showingSettings) showSettings();
            return;
        }
        if (requestCode == EXPORT_SETTINGS_REQUEST) {
            preserveSettingsOnNextResume = false;
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                try { writeSettingsBackup(data.getData()); showMessage("QRierrM settings exported."); }
                catch (Exception e) { showMessage("Could not export settings: " + e.getMessage()); }
            }
            return;
        }
        if (requestCode == IMPORT_SETTINGS_REQUEST) {
            preserveSettingsOnNextResume = false;
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                try { readSettingsBackup(data.getData()); showSettings(); }
                catch (Exception e) { showMessage("Could not import settings: " + e.getMessage()); }
            }
            return;
        }
        if (requestCode == PICK_WALLPAPER_REQUEST) {
            preserveSettingsOnNextResume = false;
            if (pendingPageWallpaperPage >= 0) {
                int page = pendingPageWallpaperPage;
                pendingPageWallpaperPage = -1;
                if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                    savePageWallpaper(page, data.getData(),
                        data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION);
                }
                return;
            }
            if (resultCode != RESULT_OK || data == null || data.getData() == null) {
                pendingLockWallpaper = false;
                pendingLandscapeWallpaper = false;
                boolean returnToWallpaperSettings = wallpaperPickerFromSettings && showingSettings;
                wallpaperPickerFromSettings = false;
                wallpaperManagerReturnProtected = false;
                wallpaperOperationFinished = false;
                if (wallpaperManagerProtectionRelease != null)
                    gestureHandler.removeCallbacks(wallpaperManagerProtectionRelease);
                wallpaperManagerProtectionRelease = null;
                preserveSettingsOnNextResume = false;
                if (returnToWallpaperSettings) {
                    showingSettings = true;
                    showingAppManager = false;
                    settingsSubpage = "wallpaper";
                }
                return;
            }
            boolean landscape = pendingLandscapeWallpaper;
            boolean lock = pendingLockWallpaper;
            handleSelectedWallpaper(data.getData(),
                data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION, landscape, lock);
            pendingLockWallpaper = false;
            pendingLandscapeWallpaper = false;
            return;
        }
        if (requestCode == PICK_CUSTOM_ICON_REQUEST) {
            preserveSettingsOnNextResume = false;
            if (resultCode == RESULT_OK && data != null && data.getData() != null && pendingCustomIconPackage != null) {
                android.net.Uri uri = data.getData();
                try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) {}
                try {
                    String mime = getContentResolver().getType(uri);
                    String sourceName = uri.getLastPathSegment() == null ? "" : uri.getLastPathSegment().toLowerCase(Locale.ROOT);
                    String extension;
                    if ("image/png".equals(mime) || sourceName.endsWith(".png")) extension = ".png";
                    else if ("image/gif".equals(mime) || sourceName.endsWith(".gif")) extension = ".gif";
                    else if ("image/jpeg".equals(mime) || sourceName.endsWith(".jpg") || sourceName.endsWith(".jpeg")) extension = ".jpg";
                    else if ("image/svg+xml".equals(mime) || sourceName.endsWith(".svg")) extension = ".svg";
                    else throw new java.io.IOException("Only PNG, JPG, JPEG, GIF and SVG images are supported.");
                    File directory = themeIconDirectory();
                    if (!directory.exists() && !directory.mkdirs()) throw new java.io.IOException("Cannot create theme icon storage.");
                    String safePackage = pendingCustomIconPackage.replaceAll("[^A-Za-z0-9._-]", "_");
                    String filename = safePackage + "-" + Long.toHexString(System.nanoTime()) + extension;
                    File target = new File(directory, filename);
                    File temporary = new File(directory, filename + ".tmp");
                    try {
                        try (java.io.InputStream in = getContentResolver().openInputStream(uri);
                             java.io.OutputStream out = new java.io.FileOutputStream(temporary)) {
                            if (in == null) throw new java.io.IOException("Cannot read selected image.");
                            byte[] buffer = new byte[8192]; int count; long total = 0;
                            while ((count = in.read(buffer)) != -1) {
                                total += count;
                                if (total > 5L * 1024L * 1024L) throw new java.io.IOException("Icon image exceeds 5 MB.");
                                out.write(buffer, 0, count);
                            }
                        }
                        if (!temporary.renameTo(target)) throw new java.io.IOException("Cannot finalize the selected icon.");
                    } finally {
                        if (temporary.exists()) temporary.delete();
                    }
                    android.content.SharedPreferences iconPrefs = themeIconPreferences();
                    String previous = iconPrefs.getString(pendingCustomIconPackage, null);
                    if (!iconPrefs.edit().putString(pendingCustomIconPackage, filename).commit()) {
                        target.delete();
                        throw new java.io.IOException("Could not save the icon mapping.");
                    }
                    if (previous != null && !previous.equals(filename)) new File(directory, previous).delete();
                    pendingCustomIconPackage = null;
                    customIconCache.evictAll();
                    showCustomIconsScreen();
                } catch (Exception e) {
                    pendingCustomIconPackage = null;
                    showMessage("Could not save theme icon: " + e.getMessage());
                }
            }
            return;
        }
        if (requestCode == PICK_WIDGET_REQUEST) {
            if (resultCode != RESULT_OK || data == null) {
                if (pendingPickWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) widgetHost.deleteAppWidgetId(pendingPickWidgetId);
                pendingPickWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
                pendingHomepackWidgetGeometry = null;
                // A cancelled system bind must remain retryable. Do not persist a
                // completed-attempt marker until the clock view is attached successfully.
                pendingDefaultClockWidget = false;
                return;
            }
            int allocatedId = pendingPickWidgetId;
            int id = data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, allocatedId);
            pendingPickWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
            pendingDefaultClockWidget = false;
            if (id == AppWidgetManager.INVALID_APPWIDGET_ID) {
                if (allocatedId != AppWidgetManager.INVALID_APPWIDGET_ID) widgetHost.deleteAppWidgetId(allocatedId);
                return;
            }
            if (allocatedId != AppWidgetManager.INVALID_APPWIDGET_ID && id != allocatedId) {
                widgetHost.deleteAppWidgetId(allocatedId);
            }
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
            else if (configuringWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                widgetHost.deleteAppWidgetId(configuringWidgetId);
                pendingHomepackWidgetGeometry = null;
            }
            configuringWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
        }
    }

    private void render() {
        if (simplePageTransitionAnimator != null) {
            simplePageTransitionAnimator.cancel();
            simplePageTransitionAnimator = null;
        }
        // Keep the previous wallpaper drawable in place while the next frame is prepared.
        Drawable previousHomeBackground = homeShell == null ? null : homeShell.getBackground();
        simpleActionControls = null;
        simpleBottomBar = null;
        simpleAppListHost = null;
        try { ACCENT = Color.parseColor(prefs.uiColor()); } catch (Exception ignored) { ACCENT = Color.rgb(164, 116, 73); }
        showingSettings = false;
        showingAppManager = false;
        boolean dark = prefs.isDark();
        boolean adaptiveWarmStart = prefs.isAdaptive()
            && (prefs.wallpaperUri() == null || prefs.wallpaperUri().isEmpty())
            && (prefs.landscapeWallpaperUri() == null || prefs.landscapeWallpaperUri().isEmpty())
            && prefs.wallpaperSolidColor() == Color.TRANSPARENT;
        background = adaptiveWarmStart ? prefs.uiBackgroundColor()
            : dark ? Color.rgb(23,21,19) : Color.rgb(247,244,240);
        foreground = dark || adaptiveWarmStart ? Color.rgb(245,235,224) : Color.rgb(35,31,27);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            getWindow().setStatusBarContrastEnforced(false);
            getWindow().setNavigationBarContrastEnforced(false);
        }
        int homeSystemUi = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        homeSystemUi |= dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(homeSystemUi);
        String dockPosition = prefs.dockPosition();
        boolean sideDock = "left".equals(dockPosition) || "right".equals(dockPosition);
        homeShell = new LinearLayout(this);
        homeShell.setClipChildren(false);
        homeShell.setClipToPadding(false);
        homeShell.setOrientation(LinearLayout.VERTICAL);
        Drawable initialHomeBackground = previousHomeBackground;
        String configuredHomeWallpaper = prefs.wallpaperUri();
        String configuredLandscapeWallpaper = prefs.landscapeWallpaperUri();
        if (!showingSettings && !showingAppManager
                && (configuredHomeWallpaper == null || configuredHomeWallpaper.isEmpty())
                && (configuredLandscapeWallpaper == null || configuredLandscapeWallpaper.isEmpty())) {
            int solidWallpaper = prefs.wallpaperSolidColor();
            if (solidWallpaper != Color.TRANSPARENT) {
                ColorDrawable baseWallpaper = new ColorDrawable(solidWallpaper);
                ColorDrawable dimWallpaper = new ColorDrawable(Color.BLACK);
                dimWallpaper.setAlpha(prefs.wallpaperDimOpacity() * 255 / 100);
                initialHomeBackground = new LayerDrawable(new Drawable[]{baseWallpaper, dimWallpaper});
            } else {
                // On Clear, install the final background before the new Home hierarchy
                // is attached; otherwise one frame of the old wallpaper can flash.
                initialHomeBackground = new ColorDrawable(background);
            }
        }
        homeShell.setBackground(initialHomeBackground != null
            ? initialHomeBackground : new ColorDrawable(background));
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int leftRootInset = "left".equals(dockPosition) ? sideDockWidthDp() + 8 : 18;
        int rightRootInset = "right".equals(dockPosition) ? sideDockWidthDp() + 8 : 18;
        int navigationInsetPx = 0;
        if (Build.VERSION.SDK_INT >= 23) {
            android.view.WindowInsets rootInsets = getWindow().getDecorView().getRootWindowInsets();
            if (rootInsets != null) navigationInsetPx = rootInsets.getSystemWindowInsetBottom();
        }
        if (navigationInsetPx == 0) {
            int navigationResource = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
            if (navigationResource > 0)
                navigationInsetPx = getResources().getDimensionPixelSize(navigationResource);
        }
        int bottomRootInsetPx = dp(2) + navigationInsetPx;
        root.setPadding(dp(leftRootInset), dp(48), dp(rightRootInset), bottomRootInsetPx);
        root.setBackgroundColor(Color.TRANSPARENT);
        LinearLayout.LayoutParams mainParams = new LinearLayout.LayoutParams(-1, 0, 1f);
        homeShell.addView(root, mainParams);
        screenRoot = new FrameLayout(this);
        screenRoot.addView(homeShell, new FrameLayout.LayoutParams(-1, -1));
        // Build the complete replacement hierarchy while the previous screen remains
        // attached. Swapping only after all children and wallpaper surfaces are ready
        // prevents black/blank frames during settings changes and wallpaper clears.
        if (showingSettings || showingAppManager) addSettingsHomeButton();
        screenRoot.setBackgroundColor(background);
        screenRoot.setAlpha(1f);
        drawerOverlay = null;
        applyWallpaper();

        boolean simpleMode = LauncherPrefs.SIMPLE.equals(prefs.mode());
        // The pager owns empty-workspace long-press handling to prevent early duplicate menus.
        loadApps();
        if (simpleMode) renderSimple(foreground, background);
        else renderFull(foreground, background);
        renderAppDock();
        addBottomMenuButton();
        // Apply Adaptive's brown ink to every white-backed control in the
        // completed screen tree, not only the Settings panel.
        if (prefs.isAdaptive()) applyAdaptiveWhiteSurfaceInk(screenRoot);
        getWindow().setBackgroundDrawable(new ColorDrawable(background));
        setContentView(screenRoot);
    }

    private void sortApps() {
        Comparator<ResolveInfo> byName = Comparator.comparing(
            a -> appLabel(a).trim().toLowerCase(Locale.ROOT));
        String order = prefs.sorting();
        Comparator<ResolveInfo> comparator = byName;
        if ("recent".equals(order) || "least_recent".equals(order)) {
            java.util.Map<String, Long> usage = querySystemLastUsedTimes();
            java.util.Map<String, Long> openedAt = new java.util.HashMap<>();
            // Resolve each fallback timestamp once. Calling SharedPreferences from the
            // comparator caused O(n log n) lookups while the Apps Screen was opening.
            for (ResolveInfo app : apps) {
                String packageName = app.activityInfo.packageName;
                openedAt.put(packageName, usage.containsKey(packageName)
                    ? usage.get(packageName) : lastOpenedAt(app));
            }
            Comparator<ResolveInfo> byUsage = Comparator.comparingLong(
                (ResolveInfo app) -> openedAt.getOrDefault(app.activityInfo.packageName, 0L));
            comparator = "recent".equals(order)
                ? byUsage.reversed().thenComparing(byName)
                : byUsage.thenComparing(byName);
        } else if ("installed_newest".equals(order) || "installed_oldest".equals(order)) {
            java.util.Map<String, Long> installTimes = new java.util.HashMap<>();
            // PackageManager queries are expensive; never perform one per comparator call.
            for (ResolveInfo app : apps)
                installTimes.put(app.activityInfo.packageName, installedAt(app));
            Comparator<ResolveInfo> byInstallTime = Comparator.comparingLong(
                (ResolveInfo app) -> installTimes.getOrDefault(app.activityInfo.packageName, 0L));
            comparator = "installed_newest".equals(order)
                ? byInstallTime.reversed().thenComparing(byName)
                : byInstallTime.thenComparing(byName);
        } else if ("reverse".equals(order)) {
            comparator = byName.reversed();
        }
        Collections.sort(apps, comparator);
    }

    private long lastOpenedAt(ResolveInfo app) {
        return getSharedPreferences("qrierr_app_usage", MODE_PRIVATE)
            .getLong("last_opened_" + app.activityInfo.packageName, 0L);
    }

    private boolean hasUsageStatsAccess() {
        try {
            android.app.AppOpsManager ops = (android.app.AppOpsManager) getSystemService(APP_OPS_SERVICE);
            return ops != null && ops.checkOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(), getPackageName()) == android.app.AppOpsManager.MODE_ALLOWED;
        } catch (Exception ignored) { return false; }
    }

    private java.util.Map<String, Long> querySystemLastUsedTimes() {
        java.util.Map<String, Long> result = new java.util.HashMap<>();
        if (!hasUsageStatsAccess()) return result;
        try {
            android.app.usage.UsageStatsManager manager =
                (android.app.usage.UsageStatsManager) getSystemService(USAGE_STATS_SERVICE);
            if (manager == null) return result;
            long end = System.currentTimeMillis();
            long begin = end - 90L * 24L * 60L * 60L * 1000L;
            java.util.List<android.app.usage.UsageStats> stats =
                manager.queryUsageStats(android.app.usage.UsageStatsManager.INTERVAL_DAILY, begin, end);
            if (stats != null) for (android.app.usage.UsageStats item : stats) {
                String packageName = item.getPackageName();
                long used = item.getLastTimeUsed();
                long previous = packageName == null || !result.containsKey(packageName) ? 0L : result.get(packageName);
                if (packageName != null && used > previous) result.put(packageName, used);
            }
        } catch (Exception ignored) { }
        return result;
    }

    private void requestUsageStatsAccess() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS));
        } catch (Exception e) {
            showMessage(isIndonesian() ? "Pengaturan akses penggunaan tidak tersedia." :
                "Usage access settings are unavailable.");
        }
    }

    private long installedAt(ResolveInfo app) {
        try {
            android.content.pm.PackageInfo info = getPackageManager().getPackageInfo(app.activityInfo.packageName, 0);
            return info.firstInstallTime;
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private String sortDisplayLabel() {
        String order = prefs.sorting();
        if (isIndonesian()) {
            if ("reverse".equals(order)) return "Nama Z–A  ⇅";
            if ("recent".equals(order)) return "Terakhir Dibuka  ⇅";
            if ("least_recent".equals(order)) return "Jarang Dibuka  ⇅";
            if ("installed_newest".equals(order)) return "Baru Diinstal  ⇅";
            if ("installed_oldest".equals(order)) return "Lama Diinstal  ⇅";
            return "Nama A–Z  ⇅";
        }
        if ("reverse".equals(order)) return "Name Z–A  ⇅";
        if ("recent".equals(order)) return "Recently Opened  ⇅";
        if ("least_recent".equals(order)) return "Least Recently Opened  ⇅";
        if ("installed_newest".equals(order)) return "Newest Installed  ⇅";
        if ("installed_oldest".equals(order)) return "Oldest Installed  ⇅";
        return "Name A–Z  ⇅";
    }

    private void showSortDialog() { showSortDialog(null); }

    private void showSortDialog(View anchor) {
        final String[] keys = {"name", "reverse", "recent", "least_recent", "installed_newest", "installed_oldest"};
        final String[] labels = isIndonesian()
            ? new String[]{"Nama A–Z", "Nama Z–A", "Terakhir Dibuka", "Paling Lama Tidak Dibuka", "Terbaru Diinstal", "Paling Lama Diinstal"}
            : new String[]{"Name A–Z", "Name Z–A", "Recently Opened", "Least Recently Opened", "Recently Installed", "Oldest Installed"};
        int selected = 0;
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(prefs.sorting())) selected = i;
        showLauncherChoicePanel(isIndonesian() ? "Urutkan Aplikasi" : "Sort Applications",
            labels, selected, which -> {
                prefs.setSorting(keys[which]);
                sortApps();
                if (drawerOverlay != null) {
                    filterApps(drawerSearchQuery);
                    if (appAdapter != null) appAdapter.notifyDataSetChanged();
                    if (drawerSortToggle != null) drawerSortToggle.setText(sortDisplayLabel());
                } else if (LauncherPrefs.SIMPLE.equals(prefs.mode())) {
                    filterSimpleApps();
                    if (appAdapter != null) appAdapter.notifyDataSetChanged();
                } else render();
            });
    }

    private void filterApps(String query) {
        visibleApps.clear();
        if (temporaryHideAll) {
            if (appAdapter != null) appAdapter.notifyDataSetChanged();
            return;
        }
        String needle = query.trim().toLowerCase(Locale.ROOT);
        for (ResolveInfo app : apps) {
            String packageName = app.activityInfo.packageName;
            boolean hidden = prefs.isHidden(packageName);
            boolean inFolder = !prefs.folderFor(packageName).isEmpty();
            boolean eligible = showingHiddenSimpleApps
                ? hidden
                : (!hidden && !inFolder);
            String name = appLabel(app).toLowerCase(Locale.ROOT);
            if (eligible && (needle.isEmpty() || name.contains(needle))) visibleApps.add(app);
        }
        if (appAdapter != null) appAdapter.notifyDataSetChanged();
    }

    private void handleHiddenControlTap() {
        hiddenControlTapCount++;
        if (hiddenControlTapAction != null) gestureHandler.removeCallbacks(hiddenControlTapAction);
        hiddenControlTapAction = () -> {
            final int taps = hiddenControlTapCount;
            hiddenControlTapCount = 0;
            hiddenControlTapAction = null;
            if (isFinishing() || isDestroyed() || prefs == null || hiddenRefreshInProgress) return;
            hiddenRefreshInProgress = true;
            try {
                if (taps >= 3) {
                    temporaryHideAll = !temporaryHideAll;
                    showingHiddenSimpleApps = false;
                    if (drawerOverlay != null && screenRoot != null) {
                        screenRoot.removeView(drawerOverlay);
                        drawerOverlay = null;
                        drawerSortToggle = null;
                    }
                    // Update only the existing app collections. Recreating the Activity
                    // content/pager here caused a visible wallpaper and page flash.
                    // Keep the current page and scroll position unchanged.
                    refreshLauncherCollectionsInPlace(false);
                } else if (taps == 2) {
                    // Double tap is a preview toggle only; it must never rebuild the launcher hierarchy.
                    showingHiddenSimpleApps = !showingHiddenSimpleApps;
                    if (temporaryHideAll) {
                        showingHiddenSimpleApps = false;
                    } else if (drawerOverlay != null) {
                        filterApps(drawerSearchQuery);
                    } else if (LauncherPrefs.SIMPLE.equals(prefs.mode())) {
                        filterSimpleApps();
                    }
                }
            } catch (RuntimeException error) {
                showingHiddenSimpleApps = false;
                android.util.Log.e("QRierrM", "Hide visibility toggle failed safely.", error);
                try {
                    if (LauncherPrefs.SIMPLE.equals(prefs.mode())) filterSimpleApps();
                    else if (drawerOverlay != null) filterApps(drawerSearchQuery);
                } catch (RuntimeException recoveryError) {
                    android.util.Log.e("QRierrM", "Hide list recovery failed.", recoveryError);
                }
            } finally {
                hiddenRefreshInProgress = false;
            }
        };
        gestureHandler.postDelayed(hiddenControlTapAction, 450);
    }

    private java.util.List<String> visiblePackagesInFolder(String folder) {
        java.util.List<String> visible = new java.util.ArrayList<>();
        if (temporaryHideAll) return visible;
        for (String packageName : prefs.packagesInFolder(folder)) {
            if (!prefs.isHidden(packageName) && findApp(packageName) != null) visible.add(packageName);
        }
        return visible;
    }

    private View folderIconView(String folder, int sizeDp, int textColor) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        FrameLayout iconBox = createFolderIconPreview(folder, sizeDp);
        tile.addView(iconBox, new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        TextView title = label(folder, 10, false, textColor);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(1);
        tile.addView(title, new LinearLayout.LayoutParams(dp(sizeDp + 12), -2));
        tile.setOnClickListener(v -> openFolder(folder, tile));
        tile.setOnLongClickListener(v -> { showFolderActions(folder, tile); return true; });
        tile.setOnDragListener((v, event) -> {
            if (event.getAction() == android.view.DragEvent.ACTION_DROP && event.getClipData() != null
                    && event.getClipData().getItemCount() > 0) {
                CharSequence value = event.getClipData().getItemAt(0).getText();
                if (value != null && assignPackagesToFolder(folder, value.toString()))
                refreshVisibleAppsWithoutFlicker();
                return true;
            }
            return true;
        });
        return tile;
    }

    private View folderListRowView(String folder, int iconSize, int textColor) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(3), dp(4), dp(3));
        int rowIconSize = Math.max(24, iconSize);
        FrameLayout icon = createFolderIconPreview(folder, rowIconSize);
        row.addView(icon, new LinearLayout.LayoutParams(dp(rowIconSize), dp(rowIconSize)));
        TextView name = label(folder, 12, false, textColor);
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0, -2, 1f);
        nameParams.leftMargin = dp(12);
        row.addView(name, nameParams);
        row.setOnClickListener(v -> openFolder(folder, row));
        row.setOnLongClickListener(v -> { showFolderActions(folder, row); return true; });
        row.setOnDragListener((v, event) -> {
            if (event.getAction() == android.view.DragEvent.ACTION_DROP
                    && event.getClipData() != null && event.getClipData().getItemCount() > 0) {
                CharSequence value = event.getClipData().getItemAt(0).getText();
                if (value != null && assignPackagesToFolder(folder, value.toString()))
                    refreshVisibleAppsWithoutFlicker();
                return true;
            }
            return true;
        });
        return row;
    }

    private FrameLayout createFolderIconPreview(String folder, int sizeDp) {
        FrameLayout iconBox = new FrameLayout(this);
        GradientDrawable box = new GradientDrawable();
        box.setColor(prefs.isDark() ? Color.rgb(43, 38, 34) : Color.rgb(238, 232, 224));
        int shape = prefs.iconShape();
        if (shape == 1) box.setShape(GradientDrawable.OVAL);
        else box.setCornerRadius(dp(shape == 2 ? 0 : 15));
        if (prefs.iconBorderEnabled()) {
            int borderColor = ACCENT;
            try { borderColor = Color.parseColor(prefs.iconBorderColor()); } catch (Exception ignored) { }
            box.setStroke(dp(Math.max(1, prefs.iconBorderThicknessDp())), borderColor);
        }
        iconBox.setBackground(box);
        iconBox.setClipChildren(true);
        iconBox.setClipToPadding(true);
        java.util.List<String> members = visiblePackagesInFolder(folder);
        Collections.sort(members, String.CASE_INSENSITIVE_ORDER);
        boolean stackStyle = modeContentPreferences().getBoolean("group_stack_style", false);
        int miniSize = stackStyle
            ? Math.max(22, Math.min(sizeDp - 8, Math.round(sizeDp * 0.68f)))
            : Math.max(14, sizeDp / 2 - 8);
        int previewCount = stackStyle ? Math.min(3, members.size()) : Math.min(4, members.size());
        for (int i = 0; i < previewCount; i++) {
            ResolveInfo member = findApp(members.get(i));
            if (member == null) continue;
            ImageView mini = appIcon(member, miniSize);
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(miniSize), dp(miniSize));
            if (stackStyle) {
                p.leftMargin = dp(3 + i * Math.max(3, sizeDp / 16));
                p.topMargin = dp(3 + i * Math.max(3, sizeDp / 16));
            } else {
                p.leftMargin = dp(i % 2 == 0 ? 5 : sizeDp / 2 + 1);
                p.topMargin = dp(i < 2 ? 5 : sizeDp / 2 + 1);
            }
            iconBox.addView(mini, p);
        }
        if (members.size() > 4 && !stackStyle) {
            TextView more = label("…", Math.max(12, sizeDp / 4), true, ACCENT);
            more.setGravity(Gravity.CENTER);
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(miniSize), dp(miniSize));
            p.leftMargin = dp(sizeDp / 2 + 1);
            p.topMargin = dp(sizeDp / 2 + 1);
            iconBox.addView(more, p);
        }
        return iconBox;
    }

    private View folderDockIconView(String folder, int sizeDp) {
        FrameLayout icon = createFolderIconPreview(folder, sizeDp);
        icon.setOnClickListener(v -> openFolder(folder, icon));
        icon.setOnLongClickListener(v -> { showFolderActions(folder, icon); return true; });
        icon.setContentDescription(folder);
        return icon;
    }

    private void addFolderIconStrip(LinearLayout parent, int textColor) {
        java.util.List<String> names = new java.util.ArrayList<>(prefs.folderNames());
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        if (names.isEmpty()) return;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(3), 0, dp(3));
        for (String folder : names) {
            if (visiblePackagesInFolder(folder).isEmpty()) continue;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(prefs.iconSizeDp() + 18), -2);
            p.rightMargin = dp(8);
            row.addView(folderIconView(folder, prefs.iconSizeDp(), textColor), p);
        }
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(row);
        parent.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
    }

    private void navigateSimplePage(HorizontalScrollView pager, int target) {
        if (pager == null) return;
        if (simplePageTransitionAnimator != null) {
            simplePageTransitionAnimator.cancel();
            simplePageTransitionAnimator = null;
        }
        pager.animate().cancel();
        pager.setAlpha(1f);
        pager.setScaleX(1f);
        pager.setScaleY(1f);
        pager.setTranslationX(0f);
        pager.setTranslationY(0f);
        pager.setLayerType(View.LAYER_TYPE_NONE, null);
        int start = pager.getScrollX();
        if (start == target) {
            pager.scrollTo(target, 0);
            updateLandscapeWallpaperPan(target, Math.max(1, pager.getWidth()));
            return;
        }
        String transition = prefs == null ? "slide" : prefs.simplePageTransition();
        if ("none".equals(transition)) {
            pager.setAlpha(1f);
            pager.setScaleX(1f);
            pager.setScaleY(1f);
            pager.setTranslationX(0f);
            pager.setTranslationY(0f);
            pager.setLayerType(View.LAYER_TYPE_NONE, null);
            pager.scrollTo(target, 0);
            updateLandscapeWallpaperPan(target, Math.max(1, pager.getWidth()));
            return;
        }
        final int pageWidth = Math.max(1, pager.getWidth());
        final float pivot = target > start ? pageWidth : 0f;
        pager.setPivotX(pivot);
        pager.setPivotY(pager.getHeight() / 2f);
        android.animation.ValueAnimator animator = android.animation.ValueAnimator.ofFloat(0f, 1f);
        simplePageTransitionAnimator = animator;
        animator.setDuration(220L);
        animator.setInterpolator(new android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f));
        pager.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        animator.addUpdateListener(value -> {
            float fraction = (Float) value.getAnimatedValue();
            int x = start + Math.round((target - start) * fraction);
            pager.scrollTo(x, 0);
            updateLandscapeWallpaperPan(x, pageWidth);
            float pulse = (float) Math.sin(Math.PI * fraction);
            if ("zoom".equals(transition)) {
                float scale = 1f - 0.045f * pulse;
                pager.setScaleX(scale);
                pager.setScaleY(scale);
                pager.setAlpha(1f - 0.08f * pulse);
            } else if ("fade".equals(transition)) {
                pager.setAlpha(1f - 0.42f * pulse);
            } else {
                pager.setTranslationX((target > start ? 1f : -1f) * dp(8) * pulse);
            }
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (simplePageTransitionAnimator != animator) return;
                simplePageTransitionAnimator = null;
                pager.scrollTo(target, 0);
                pager.setAlpha(1f);
                pager.setScaleX(1f);
                pager.setScaleY(1f);
                pager.setTranslationX(0f);
                pager.setTranslationY(0f);
                pager.setLayerType(View.LAYER_TYPE_NONE, null);
                updateLandscapeWallpaperPan(target, pageWidth);
            }
        });
        animator.start();
    }

    private int sideDockWidthDp() {
        if (prefs == null) return 76;
        if (temporaryHideAll) return 0;
        boolean hasApps = false;
        for (String packageName : prefs.dockApps()) {
            if (!prefs.isHidden(packageName) && prefs.folderFor(packageName).isEmpty()
                    && findApp(packageName) != null) {
                hasApps = true;
                break;
            }
        }
        boolean hasFolders = false;
        for (String folder : prefs.dockFolders()) {
            if (prefs.folderNames().contains(folder) && !visiblePackagesInFolder(folder).isEmpty()) {
                hasFolders = true;
                break;
            }
        }
        // Hidden/uninstalled entries do not reserve blank space beside the app grid.
        if (!hasApps && !hasFolders) return 0;
        int dockIcon = Math.min(prefs.iconSizeDp(), 56);
        int dockExtra = hasFolders ? 32 : 20;
        return dockIcon + dockExtra;
    }

    private int sideDockWidthPx() { return dp(sideDockWidthDp()); }

    private int launcherPageWidthPx() {
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        if ("left".equals(prefs.dockPosition()) || "right".equals(prefs.dockPosition()))
            return Math.max(dp(160), screenWidth - sideDockWidthPx() - dp(26));
        return Math.max(dp(160), screenWidth - dp(36));
    }

    private void updateLandscapeWallpaperPan(int scrollX, int pageWidth) {
        if (homeShell == null || pageWidth <= 0) return;
        // Base the progress on the pager's measured scroll range rather than assuming
        // its viewport is exactly one nominal page wide. Side docks, insets and
        // resized windows can otherwise compress the fraction to almost zero.
        int maxScroll;
        if (workspacePagerView instanceof HorizontalScrollView) {
            HorizontalScrollView pager = (HorizontalScrollView) workspacePagerView;
            // Use the actual laid-out child width. The nominal grid width can differ from
            // the viewport because of side docks, system insets and display scaling.
            int contentWidth = pager.getChildCount() > 0
                ? pager.getChildAt(0).getWidth()
                : Math.max(1, workspacePageCountIncludingWidgets()) * pageWidth;
            maxScroll = Math.max(0, contentWidth - pager.getWidth());
        } else {
            int homePages = Math.max(1, workspacePageCountIncludingWidgets());
            int viewportWidth = Math.max(1, pageWidth);
            maxScroll = Math.max(0, homePages * pageWidth - viewportWidth);
        }
        float fraction = maxScroll == 0 ? 0f
            : Math.max(0f, Math.min(1f, scrollX / (float) maxScroll));
        LandscapeWallpaperDrawable drawable = activeLandscapeWallpaperDrawable;
        if (drawable == null) {
            Drawable background = homeShell.getBackground();
            if (background instanceof LayerDrawable) {
                Drawable image = ((LayerDrawable) background).getDrawable(0);
                if (image instanceof LandscapeWallpaperDrawable)
                    drawable = (LandscapeWallpaperDrawable) image;
            }
        }
        if (drawable != null) drawable.setPanFraction(fraction);
    }

    private final class SnapPageScrollView extends HorizontalScrollView {
        private final int pageWidth;
        private float downX;
        private float downY;
        private float lastX;
        private int startScrollX;
        private boolean horizontalGesture;
        private final int touchSlop;
        private long lastMotionTime;
        private float lastMotionX;
        private float horizontalVelocity;

        @Override public void requestDisallowInterceptTouchEvent(boolean disallowIntercept) {
            // AbsListView requests this as soon as a finger touches an app cell. Ignore
            // that blanket lock: directional interception below still leaves vertical
            // scrolling to the list while allowing the parent to take horizontal swipes.
        }

        SnapPageScrollView(android.content.Context context, int pageWidth) {
            super(context);
            this.pageWidth = pageWidth;
            touchSlop = android.view.ViewConfiguration.get(context).getScaledTouchSlop();
            setFillViewport(true);
            setSmoothScrollingEnabled(true);
            setHorizontalScrollBarEnabled(false);
            setOverScrollMode(View.OVER_SCROLL_NEVER);
        }

        @Override protected void onScrollChanged(int l, int t, int oldl, int oldt) {
            super.onScrollChanged(l, t, oldl, oldt);
            updateLandscapeWallpaperPan(l, pageWidth);
        }

        @Override public boolean onInterceptTouchEvent(android.view.MotionEvent event) {
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                downX = lastX = event.getX();
                downY = event.getY();
                startScrollX = getScrollX();
                horizontalGesture = false;
                lastMotionTime = event.getEventTime();
                lastMotionX = event.getX();
                horizontalVelocity = 0f;
                return false;
            }
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_MOVE) {
                long now = event.getEventTime();
                long elapsed = Math.max(1L, now - lastMotionTime);
                horizontalVelocity = (event.getX() - lastMotionX) * 1000f / elapsed;
                lastMotionTime = now;
                lastMotionX = event.getX();
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                float threshold = Math.max(dp(3), touchSlop * 0.38f);
                if (Math.abs(dx) > threshold && Math.abs(dx) > Math.abs(dy) * 0.72f) {
                    horizontalGesture = true;
                    return true;
                }
            }
            return false;
        }

        @Override public boolean onTouchEvent(android.view.MotionEvent event) {
            final int action = event.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_MOVE) {
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (!horizontalGesture && Math.abs(dx) > Math.max(dp(3), touchSlop * 0.38f)
                        && Math.abs(dx) > Math.abs(dy) * 0.72f) horizontalGesture = true;
                if (horizontalGesture) {
                    boolean beganOnApps = startScrollX >= pageWidth / 2 || simpleStartOnAppsPage;
                    int max = Math.max(pageWidth, getChildCount() == 0
                        ? pageWidth : getChildAt(0).getWidth() - getWidth());
                    // Mirror the intended one-way Apps Screen gesture: a leftward
                    // finger movement visibly drags the Apps page back toward Home.
                    // On Home, the same leftward movement advances to Apps Screen.
                    int target = beganOnApps
                        ? startScrollX + Math.round(dx)
                        : startScrollX - Math.round(dx);
                    if (beganOnApps && dx > 0) target = pageWidth;
                    scrollTo(Math.max(0, Math.min(max, target)), 0);
                    lastX = event.getX();
                }
                return true;
            }
            if (action == android.view.MotionEvent.ACTION_UP
                    || action == android.view.MotionEvent.ACTION_CANCEL) {
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                boolean beganOnApps = startScrollX >= pageWidth / 2 || simpleStartOnAppsPage;
                boolean horizontal = horizontalGesture
                    && (Math.abs(dx) > Math.max(dp(8), pageWidth * 0.025f)
                        || Math.abs(horizontalVelocity) > dp(420))
                    && Math.abs(dx) > Math.abs(dy) * 0.72f;
                float flingThreshold = dp(520);
                boolean fastLeft = horizontalVelocity < -flingThreshold;
                int target;
                if (action == android.view.MotionEvent.ACTION_CANCEL || !horizontal) {
                    target = beganOnApps ? pageWidth : 0;
                } else if (beganOnApps) {
                    // The Apps Screen is deliberately one-way: only a leftward
                    // finger swipe returns to Home; rightward motion is a no-op.
                    target = dx < 0 || fastLeft ? 0 : pageWidth;
                } else {
                    target = dx < 0 || fastLeft ? pageWidth : 0;
                }
                simpleStartOnAppsPage = target >= pageWidth / 2;
                smoothScrollTo(target, 0);
                updateLandscapeWallpaperPan(target, pageWidth);
                horizontalGesture = false;
                return true;
            }
            return true;
        }
    }

    private View createSimpleAppListView(int pageWidth, int textColor) {
        if ("list".equals(prefs.presentation())) {
            ListView list = new ListView(this);
            list.setDivider(new ColorDrawable(Color.TRANSPARENT));
            list.setDividerHeight(dp(1));
            list.setCacheColorHint(Color.TRANSPARENT);
            list.setScrollingCacheEnabled(false);
            list.setSmoothScrollbarEnabled(true);
            list.setFriction(android.view.ViewConfiguration.getScrollFriction() * 0.58f);
            list.setVerticalScrollBarEnabled(true);
            list.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
            appAdapter = new SimpleModeAdapter(false, textColor, prefs.iconSizeDp(), 0);
            list.setAdapter(appAdapter);
            installAppsVerticalScrollFocus(list);
            return list;
        }
        int density = Math.max(1, Math.round(getResources().getDisplayMetrics().density));
        int availableWidthDp = Math.max(160, (pageWidth - dp(24)) / density);
        // Grid columns must respond to the configured icon size. Larger icons
        // consume more cell width and therefore reduce the number of columns.
        int configuredIconDp = prefs.iconSizeDp();
        int targetCellWidthDp = configuredIconDp + 28;
        int columns = Math.max(1, Math.min(availableWidthDp / 72,
            availableWidthDp / Math.max(72, targetCellWidthDp)));
        int cellWidthDp = Math.max(72, availableWidthDp / columns);
        int fittedIconDp = Math.max(20, Math.min(configuredIconDp, cellWidthDp - 12));
        int cellHeightDp = Math.max(88, fittedIconDp + 42);
        GridView grid = new GridView(this);
        grid.setClipChildren(true);
        grid.setClipToPadding(true);
        grid.setPadding(dp(3), dp(3), dp(3), dp(3));
        grid.setNumColumns(columns);
        grid.setVerticalSpacing(dp(2));
        grid.setHorizontalSpacing(dp(2));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setSelector(android.R.color.transparent);
        grid.setVerticalScrollBarEnabled(false);
        grid.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        grid.setVerticalScrollBarEnabled(true);
        grid.setScrollingCacheEnabled(false);
        grid.setSmoothScrollbarEnabled(true);
        grid.setFriction(android.view.ViewConfiguration.getScrollFriction() * 0.62f);
        appAdapter = new SimpleModeAdapter(true, textColor, fittedIconDp, cellHeightDp);
        grid.setAdapter(appAdapter);
        if (Build.VERSION.SDK_INT >= 21) grid.setClipToOutline(true);
        installAppsVerticalScrollFocus(grid);
        return grid;
    }

    private void installAppsVerticalScrollFocus(View list) {
        // Keep vertical gestures owned by ListView/GridView. The horizontal parent
        // intercepts only when the user's movement is clearly sideways; this avoids
        // child listeners repeatedly toggling requestDisallowIntercept during a swipe.
        list.setOnTouchListener(null);
    }

    private void refreshSimplePresentation() {
        if (simpleAppListHost == null || isFinishing() || isDestroyed()) return;
        try {
            appAdapter = null;
            filterSimpleApps();
            View updated = createSimpleAppListView(launcherPageWidthPx(), foreground);
            simpleAppListHost.removeAllViews();
            simpleAppListHost.addView(updated, new FrameLayout.LayoutParams(-1, -1));
        } catch (RuntimeException error) {
            android.util.Log.e("QRierrM", "Could not switch Simple Mode app presentation.", error);
        }
    }

    private void renderSimple(int textColor, int pageColor) {
        simplePanel = null;
        filterSimpleApps();
        final int pageWidth = launcherPageWidthPx();

        LinearLayout appsPage = new LinearLayout(this);
        appsPage.setOrientation(LinearLayout.VERTICAL);
        // The parent root already excludes the side Dock. Do not reserve the Dock a
        // second time here; doing so shrank the app-selection panel and clipped its border.
        appsPage.setPadding(dp(12), dp(14), dp(12), dp(4));
        appsPage.setClipChildren(true);
        appsPage.setClipToPadding(true);
        GradientDrawable appPageBackground = (GradientDrawable) uiSurfaceDrawable(22);
        appPageBackground.setStroke(uiOutlineStroke(), ACCENT);
        appsPage.setBackground(new android.graphics.drawable.InsetDrawable(appPageBackground, dp(1)));
        LinearLayout.LayoutParams pageParams = new LinearLayout.LayoutParams(pageWidth, -1);

        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(dp(10), dp(2), dp(10), dp(2));
        int searchColor = prefs.uiBackgroundColor();
        GradientDrawable searchBackground = round(Color.argb(uiBackgroundAlpha(),
            Color.red(searchColor), Color.green(searchColor), Color.blue(searchColor)), 14);
        searchBackground.setStroke(uiOutlineStroke(), ACCENT);
        searchRow.setBackground(searchBackground);
        TextView searchGlyph = label("⌕", 22, true, ACCENT);
        searchGlyph.setGravity(Gravity.CENTER);
        searchRow.addView(searchGlyph, new LinearLayout.LayoutParams(dp(30), dp(42)));
        EditText simpleSearch = new SearchEditText(this);
        searchField = simpleSearch;
        simpleSearch.setSingleLine(true);
        simpleSearch.setTextSize(14);
        simpleSearch.setTextColor(textColor);
        simpleSearch.setHint(isIndonesian() ? "Cari aplikasi..." : "Search apps...");
        simpleSearch.setHintTextColor(prefs.isDark() ? Color.LTGRAY : Color.GRAY);
        simpleSearch.setBackgroundColor(Color.TRANSPARENT);
        simpleSearch.setText(simpleSearchQuery);
        simpleSearch.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        simpleSearch.setOnEditorActionListener((view, actionId, event) -> {
            boolean enter = event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER;
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                    || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE || enter) {
                android.view.inputmethod.InputMethodManager keyboard =
                    (android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
                if (keyboard != null) keyboard.hideSoftInputFromWindow(view.getWindowToken(), 0);
                view.clearFocus();
                return true;
            }
            return false;
        });
        searchRow.addView(simpleSearch, new LinearLayout.LayoutParams(0, dp(42), 1f));
        if ("top".equals(prefs.searchPosition()))
            appsPage.addView(searchRow, new LinearLayout.LayoutParams(-1, dp(44)));
        simpleSearch.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            public void onTextChanged(CharSequence value, int start, int before, int count) {
                simpleSearchQuery = value.toString();
                filterSimpleApps();
            }
            public void afterTextChanged(Editable value) {}
        });

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(dp(4), dp(4), dp(4), dp(8));
        TextView sort = label(isIndonesian() ? "⇅  Urutkan" : "⇅  Sort", 13, true, textColor);
        sort.setGravity(Gravity.CENTER);
        sort.setPadding(dp(10), dp(6), dp(10), dp(6));
        sort.setMinHeight(dp(44));
        GradientDrawable sortBackground = (GradientDrawable) uiSurfaceDrawable(10);
        sortBackground.setStroke(uiOutlineStroke(), ACCENT);
        sort.setBackground(sortBackground);
        TextView change = label(isIndonesian() ? "▦  Tampilan" : "▦  View", 13, true, textColor);
        change.setGravity(Gravity.CENTER);
        change.setPadding(dp(10), dp(6), dp(10), dp(6));
        change.setMinHeight(dp(44));
        GradientDrawable viewBackground = (GradientDrawable) uiSurfaceDrawable(10);
        viewBackground.setStroke(uiOutlineStroke(), ACCENT);
        change.setBackground(viewBackground);
        TextView hidden = label("◉", 19, true, Color.WHITE);
        hidden.setGravity(Gravity.CENTER);
        hidden.setMinWidth(dp(44));
        hidden.setMinHeight(dp(44));
        hidden.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable hideBackground = (GradientDrawable) uiSurfaceDrawable(10);
        hideBackground.setStroke(uiOutlineStroke(), ACCENT);
        hidden.setBackground(hideBackground);
        LinearLayout.LayoutParams controlParams = new LinearLayout.LayoutParams(-2, -2);
        controlParams.leftMargin = dp(6);
        controls.addView(sort);
        controls.addView(change, controlParams);
        controls.addView(hidden, controlParams);
        simpleActionControls = controls;

        sort.setOnClickListener(v -> showSortDialog(sort));
        change.setOnClickListener(v -> {
            prefs.setPresentation("grid".equals(prefs.presentation()) ? "list" : "grid");
            refreshSimplePresentation();
        });
        hidden.setContentDescription(isIndonesian()
            ? "Sembunyikan aplikasi: ketuk dua kali untuk melihat aplikasi tersembunyi, tiga kali untuk menyembunyikan semua"
            : "Hide apps: double tap to reveal hidden apps, triple tap to hide all");
        hidden.setOnClickListener(v -> handleHiddenControlTap());

        simpleAppListHost = new FrameLayout(this);
        simpleAppListHost.addView(createSimpleAppListView(pageWidth, textColor),
            new FrameLayout.LayoutParams(-1, -1));
        appsPage.addView(simpleAppListHost, new LinearLayout.LayoutParams(-1, 0, 1f));
        if ("bottom".equals(prefs.searchPosition()))
            appsPage.addView(searchRow, new LinearLayout.LayoutParams(-1, dp(44)));


        // Simple and Complete share the exact same Home workspace renderer.
        // Simple keeps its own lightweight Apps Screen as the trailing pager page.
        FrameLayout simpleHomeHost = new FrameLayout(this);
        root.addView(simpleHomeHost, new LinearLayout.LayoutParams(-1, 0, 1f));
        renderWorkspacePages(simpleHomeHost, textColor, appsPage);
        if (widgetHostListening) {
            restoreAndroidWidgets();
            ensureDefaultClockWidget();
        }
        if (simpleStartOnAppsPage) {
            simpleHomeHost.post(() -> {
                View activePager = workspacePagerView;
                if (activePager instanceof HorizontalScrollView) {
                    int homePages = workspacePageCountIncludingWidgets();
                    ((HorizontalScrollView) activePager).scrollTo(homePages * pageWidth, 0);
                }
            });
        }
    }

    private void filterSimpleApps() {
        visibleApps.clear();
        simpleEntries.clear();
        String needle = simpleSearchQuery == null ? "" : simpleSearchQuery.trim().toLowerCase(Locale.ROOT);
        if (!temporaryHideAll) {
            java.util.Set<String> addedFolders = new java.util.HashSet<>();
            for (ResolveInfo app : apps) {
                String packageName = app.activityInfo.packageName;
                boolean hidden = prefs.isHidden(packageName);
                String folder = prefs.folderFor(packageName);
                if (hidden) {
                    if (showingHiddenSimpleApps
                            && (needle.isEmpty() || appLabel(app).toLowerCase(Locale.ROOT).contains(needle))) {
                        visibleApps.add(app);
                        simpleEntries.add(app);
                    }
                    continue;
                }
                if (folder.isEmpty()) {
                    if (needle.isEmpty() || appLabel(app).toLowerCase(Locale.ROOT).contains(needle)) {
                        visibleApps.add(app);
                        simpleEntries.add(app);
                    }
                } else if (!addedFolders.contains(folder)) {
                    boolean matches = needle.isEmpty() || folder.toLowerCase(Locale.ROOT).contains(needle);
                    if (!matches) {
                        for (String memberPackage : prefs.packagesInFolder(folder)) {
                            ResolveInfo member = findApp(memberPackage);
                            if (member != null && !prefs.isHidden(memberPackage)
                                    && appLabel(member).toLowerCase(Locale.ROOT).contains(needle)) {
                                matches = true;
                                break;
                            }
                        }
                    }
                    if (matches && !visiblePackagesInFolder(folder).isEmpty()) simpleEntries.add(folder);
                    addedFolders.add(folder);
                }
            }
        }
        if (appAdapter != null) appAdapter.notifyDataSetChanged();
    }

    private void installSimpleAppGesture(View target, ResolveInfo app) {
        final float[] down = new float[2];
        final boolean[] dragging = {false};
        final boolean[] longPressed = {false};
        final Runnable[] longPress = new Runnable[1];
        target.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    down[0] = event.getRawX();
                    down[1] = event.getRawY();
                    dragging[0] = false;
                    longPressed[0] = false;
                    longPress[0] = () -> {
                        if (!dragging[0] && view.isAttachedToWindow()) {
                            longPressed[0] = true;
                            appOptions(app, view);
                        }
                    };
                    gestureHandler.postDelayed(longPress[0],
                        android.view.ViewConfiguration.getLongPressTimeout());
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    float dx = event.getRawX() - down[0];
                    float dy = event.getRawY() - down[1];
                    int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
                    if (!dragging[0] && !longPressed[0] && Math.hypot(dx, dy) > slop) {
                        dragging[0] = true;
                        if (longPress[0] != null) gestureHandler.removeCallbacks(longPress[0]);
                        startAppDrag(view, app);
                    }
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                    if (longPress[0] != null) gestureHandler.removeCallbacks(longPress[0]);
                    if (!dragging[0] && !longPressed[0]) launch(app);
                    return true;
                case android.view.MotionEvent.ACTION_CANCEL:
                    if (longPress[0] != null) gestureHandler.removeCallbacks(longPress[0]);
                    return true;
            }
            return true;
        });
    }

    private final class SearchEditText extends EditText {
        private boolean consumedBack;
        SearchEditText(android.content.Context context) { super(context); }
        @Override public boolean onKeyPreIme(int keyCode, android.view.KeyEvent event) {
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK && consumedBack) {
                if (event.getAction() == android.view.KeyEvent.ACTION_UP) consumedBack = false;
                return true;
            }
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK && searchField == this
                    && event.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                consumedBack = true;
                clearSearchState(true);
                if (LauncherPrefs.SIMPLE.equals(prefs.mode()) && !showingSettings && !showingAppManager) {
                    filterSimpleApps();
                    if (appAdapter != null) appAdapter.notifyDataSetChanged();
                }
                return true;
            }
            return super.onKeyPreIme(keyCode, event);
        }
    }

    private final class SimpleModeAdapter extends BaseAdapter {
        private final boolean grid;
        private final int textColor;
        private final int iconSize;
        private final int cellHeight;
        SimpleModeAdapter(boolean grid, int textColor, int iconSize, int cellHeight) {
            this.grid = grid;
            this.textColor = textColor;
            this.iconSize = iconSize;
            this.cellHeight = cellHeight;
        }
        public int getCount() { return simpleEntries.size(); }
        public Object getItem(int position) { return simpleEntries.get(position); }
        public long getItemId(int position) {
            Object item = simpleEntries.get(position);
            return item instanceof ResolveInfo
                ? ((ResolveInfo)item).activityInfo.packageName.hashCode() & 0xffffffffL
                : ("group:" + item).hashCode() & 0xffffffffL;
        }
        public boolean hasStableIds() { return true; }
        public View getView(int position, View recycled, ViewGroup parent) {
            Object item = simpleEntries.get(position);
            if (item instanceof String) {
                String folder = (String)item;
                View group = grid
                    ? folderIconView(folder, iconSize, textColor)
                    : folderListRowView(folder, iconSize, textColor);
                if (grid) group.setLayoutParams(new GridView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(cellHeight > 0 ? cellHeight : iconSize + 30)));
                else group.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, dp(Math.max(64, iconSize + 18))));
                return group;
            }
            ResolveInfo app = (ResolveInfo)item;
            LinearLayout cell;
            ImageView icon;
            TextView name;
            if (recycled instanceof LinearLayout && recycled.getTag() instanceof AppRowHolder) {
                cell = (LinearLayout)recycled;
                AppRowHolder holder = (AppRowHolder)cell.getTag();
                icon = holder.icon;
                name = holder.name;
            } else {
                cell = new LinearLayout(MainActivity.this);
                cell.setGravity(Gravity.CENTER);
                cell.setOrientation(grid ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
                cell.setPadding(dp(4), dp(3), dp(4), dp(3));
                icon = new ImageView(MainActivity.this);
                cell.addView(icon, new LinearLayout.LayoutParams(dp(iconSize), dp(iconSize)));
                name = label("", 12, false, textColor);
                name.setGravity(grid ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
                name.setMaxLines(2);
                LinearLayout.LayoutParams nameParams = grid
                    ? new LinearLayout.LayoutParams(-1, -2)
                    : new LinearLayout.LayoutParams(0, -2, 1f);
                if (grid) nameParams.topMargin = dp(4); else nameParams.leftMargin = dp(12);
                cell.addView(name, nameParams);
                cell.setTag(new AppRowHolder(icon, name));
            }
            cell.setOrientation(grid ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            icon.setLayoutParams(new LinearLayout.LayoutParams(dp(iconSize), dp(iconSize)));
            bindAppIcon(icon, app, iconSize);
            name.setText(appLabel(app));
            if (grid && cellHeight > 0) cell.setLayoutParams(new GridView.LayoutParams(-1, dp(cellHeight)));
            boolean hiddenPreview = showingHiddenSimpleApps && prefs.isHidden(app.activityInfo.packageName);
            icon.setAlpha(hiddenPreview ? 0.48f : 1f);
            name.setAlpha(hiddenPreview ? 0.58f : 1f);
            cell.setOnClickListener(v -> launch(app));
            cell.setOnLongClickListener(v -> {
                appOptions(app, cell);
                return true;
            });

            return cell;
        }
    }


    private int darkAccent() { return ACCENT; }

    private java.util.Set<String> homePackages() {
        return new java.util.HashSet<>(workspacePreferences()
            .getStringSet("home_apps", new java.util.HashSet<>()));
    }

    private java.util.List<String> orderedHomePackages() {
        java.util.Set<String> pinned = homePackages();
        java.util.Set<String> eligible = new java.util.HashSet<>();
        for (String packageName : pinned) {
            if (!prefs.isHidden(packageName) && prefs.folderFor(packageName).isEmpty() && findApp(packageName) != null)
                eligible.add(packageName);
        }
        java.util.List<String> ordered = new java.util.ArrayList<>();
        String saved = workspacePreferences().getString("home_app_order", "");
        if (!saved.isEmpty()) for (String packageName : saved.split("\n"))
            if (eligible.contains(packageName) && !ordered.contains(packageName)) ordered.add(packageName);
        java.util.List<String> missing = new java.util.ArrayList<>(eligible);
        missing.removeAll(ordered);
        java.util.Collections.sort(missing, (a, b) -> {
            ResolveInfo left = findApp(a), right = findApp(b);
            String leftName = left == null ? a : appLabel(left);
            String rightName = right == null ? b : appLabel(right);
            return leftName.compareToIgnoreCase(rightName);
        });
        ordered.addAll(missing);
        return ordered;
    }

    private int workspaceGridColumns() {
        return Math.max(1, Math.min(20, workspacePreferences()
            .getInt("grid_columns", 6)));
    }

    private int defaultWorkspaceGridRows() {
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        float shortSide = Math.max(1f, Math.min(metrics.widthPixels, metrics.heightPixels));
        float longSide = Math.max(1f, Math.max(metrics.widthPixels, metrics.heightPixels));
        return WorkspaceLayout.defaultRowsForPortraitAspect(longSide / shortSide);
    }

    private int workspaceGridRows() {
        return Math.max(1, Math.min(20, workspacePreferences()
            .getInt("grid_rows", defaultWorkspaceGridRows())));
    }

    private int workspaceGridCapacity() { return workspaceGridColumns() * workspaceGridRows(); }
    private int workspaceGridColumns(int page) {
        return Math.max(1, Math.min(20, workspacePreferences()
            .getInt("grid_columns_" + Math.max(0, page), workspaceGridColumns())));
    }

    private int workspaceGridRows(int page) {
        return Math.max(1, Math.min(20, workspacePreferences()
            .getInt("grid_rows_" + Math.max(0, page), workspaceGridRows())));
    }

    private int workspaceGridCapacity(int page) {
        return workspaceGridColumns(page) * workspaceGridRows(page);
    }
    private int workspaceGridSpacing() {
        return Math.max(0, Math.min(16, workspacePreferences()
            .getInt("grid_spacing", 3)));
    }

    private int workspaceGridSpacing(int page) {
        return Math.max(0, Math.min(16, workspacePreferences()
            .getInt("grid_spacing_" + Math.max(0, page), workspaceGridSpacing())));
    }



    private boolean hasWorkspaceCapacity(java.util.Collection<String> packages, String excluded, int page) {
        java.util.List<String> visible = new java.util.ArrayList<>();
        if (packages != null) for (String packageName : packages) {
            if (packageName != null && prefs.folderFor(packageName).isEmpty() && !prefs.isHidden(packageName))
                visible.add(packageName);
        }
        return WorkspaceLayout.countOnPage(visible, excluded, page, this::homePageFor)
            < workspaceGridCapacity(page);
    }

    private int findAvailableWorkspacePage(java.util.Set<String> packages, String excluded, int requestedPage) {
        int start = Math.max(0, Math.min(WorkspaceLayout.MAX_PAGES - 1, requestedPage));
        for (int offset = 0; offset < WorkspaceLayout.MAX_PAGES; offset++) {
            int candidate = (start + offset) % WorkspaceLayout.MAX_PAGES;
            if (hasWorkspaceCapacity(packages, excluded, candidate)) return candidate;
        }
        return -1;
    }

    private int homePageFor(String packageName) {
        return Math.max(0, Math.min(WorkspaceLayout.MAX_PAGES - 1,
            workspacePreferences()
                .getInt("home_page_" + packageName, 0)));
    }

    private java.util.Set<String> allWorkspacePackages() {
        java.util.Set<String> packages = homePackages();
        for (String folder : prefs.folderNames()) packages.addAll(prefs.packagesInFolder(folder));
        return packages;
    }

    private int workspaceFolderPage(String folder) {
        int page = 0;
        boolean found = false;
        java.util.List<String> members = new java.util.ArrayList<>(prefs.packagesInFolder(folder));
        java.util.Collections.sort(members);
        for (String packageName : members) {
            int memberPage = homePageFor(packageName);
            if (!found || memberPage < page) page = memberPage;
            found = true;
        }
        return page;
    }

    private int homePageCount() {
        return Math.max(1, Math.min(WorkspaceLayout.MAX_PAGES,
            workspacePreferences()
                .getInt("home_page_count", 1)));
    }

    private void addPackageToHomeAtPage(String packageName, int page) {
        if (isWorkspaceLocked() || findApp(packageName) == null) return;
        java.util.Set<String> pinned = homePackages();
        java.util.List<String> order = orderedHomePackages();
        int requestedPage = Math.max(0, Math.min(WorkspaceLayout.MAX_PAGES - 1, page));
        pinned.add(packageName);
        order.remove(packageName);

        // New shortcuts start at the bottom-left and never claim a cell occupied by a widget.
        int safePage = -1;
        int safeSlot = -1;
        for (int offset = 0; offset < WorkspaceLayout.MAX_PAGES; offset++) {
            int candidatePage = (requestedPage + offset) % WorkspaceLayout.MAX_PAGES;
            int candidateSlot = findAvailableWorkspaceSlotFromBottomLeft(candidatePage, packageName);
            if (candidateSlot >= 0) {
                safePage = candidatePage;
                safeSlot = candidateSlot;
                break;
            }
        }
        if (safePage < 0 || safeSlot < 0) {
            showMessage("All workspace pages are full. Move or remove a shortcut or widget first.");
            return;
        }

        int insert = WorkspaceLayout.insertionIndex(order, safePage, this::homePageFor);
        order.add(insert, packageName);
        boolean saved = workspacePreferences().edit()
            .putStringSet("home_apps", new java.util.HashSet<>(pinned))
            .putString("home_app_order", android.text.TextUtils.join("\n", order))
            .putInt("home_page_" + packageName, safePage)
            .putInt("home_slot_" + packageName, safeSlot)
            .putInt("home_page_count", Math.max(homePageCount(), safePage + 1))
            .putInt("home_current_page", safePage).commit();
        if (!saved) {
            showMessage("Could not save the workspace shortcut.");
            return;
        }
        render();
    }

    private void moveHomePackageToPage(String packageName, int page) {
        if (!homePackages().contains(packageName)) {
            addPackageToHomeAtPage(packageName, page);
            return;
        }
        int safePage = Math.max(0, Math.min(WorkspaceLayout.MAX_PAGES - 1, page));
        if (!hasWorkspaceCapacity(homePackages(), packageName, safePage)) {
            showMessage("That workspace page is full. Move or remove a shortcut first.");
            return;
        }
        boolean saved = workspacePreferences().edit()
            .putInt("home_page_" + packageName, safePage)
            .putInt("home_page_count", Math.max(homePageCount(), safePage + 1))
            .putInt("home_current_page", safePage).commit();
        if (saved) render(); else showMessage("Could not save the workspace page.");
    }

    private boolean saveHomePackageOrder(java.util.List<String> order) {
        return workspacePreferences().edit()
            .putString("home_app_order", android.text.TextUtils.join("\n", order)).commit();
    }

    private void moveHomePackage(String packageName, int delta) {
        java.util.List<String> order = orderedHomePackages();
        int from = order.indexOf(packageName);
        int to = from + delta;
        if (from < 0 || to < 0 || to >= order.size()) return;
        java.util.Collections.swap(order, from, to);
        if (!saveHomePackageOrder(order)) {
            showMessage("Could not save the new app order.");
            return;
        }
        render();
    }
    private void reorderHomePackage(String sourcePackage, String targetPackage) {
        if (sourcePackage == null || targetPackage == null || sourcePackage.equals(targetPackage)) return;
        java.util.List<String> order = orderedHomePackages();
        int source = order.indexOf(sourcePackage);
        int target = order.indexOf(targetPackage);
        if (source < 0 || target < 0) return;
        order.remove(source);
        target = order.indexOf(targetPackage);
        order.add(target, sourcePackage);
        if (!saveHomePackageOrder(order)) {
            showMessage("Could not save the new app order.");
            return;
        }
        render();
    }

    private boolean saveWorkspaceState(java.util.Set<String> pinned, java.util.List<String> order) {
        return workspacePreferences().edit()
            .putStringSet("home_apps", new java.util.HashSet<>(pinned))
            .putString("home_app_order", android.text.TextUtils.join("\n", order))
            .commit();
    }

    private void addPackageToHome(String packageName) {
        addPackageToHomeAtPage(packageName, Math.max(0, homePageCount() - 1));
    }

    private void removePackageFromHome(String packageName) {
        if (isWorkspaceLocked()) return;
        java.util.Set<String> pinned = homePackages();
        java.util.List<String> order = orderedHomePackages();
        boolean changed = pinned.remove(packageName) | order.remove(packageName);
        if (!changed) return;
        if (!saveWorkspaceState(pinned, order)) {
            showMessage("Could not remove the workspace shortcut.");
            return;
        }
        render();
    }

    private void moveHomePackageToSlot(String packageName, int page, int slot) {
        if (isWorkspaceLocked() || findApp(packageName) == null) return;
        int safePage = Math.max(0, Math.min(WorkspaceLayout.MAX_PAGES - 1, page));
        int safeSlot = Math.max(0, Math.min(workspaceGridCapacity(safePage) - 1, slot));
        if (isWorkspaceSlotBlockedByWidget(safePage, safeSlot)) {
            showMessage("That grid cell is occupied by a widget. Choose an empty cell.");
            return;
        }
        android.content.SharedPreferences store = workspacePreferences();
        java.util.Set<String> pinned = homePackages();
        java.util.List<String> order = orderedHomePackages();
        boolean isNew = pinned.add(packageName);
        if (!hasWorkspaceCapacity(pinned, packageName, safePage)) {
            showMessage("That workspace page is full. Move or remove a shortcut first.");
            return;
        }
        if (isNew) order.add(packageName);
        android.content.SharedPreferences.Editor edit = store.edit()
            .putStringSet("home_apps", new java.util.HashSet<>(pinned))
            .putString("home_app_order", android.text.TextUtils.join("\n", order))
            .putInt("home_page_" + packageName, safePage)
            .putInt("home_slot_" + packageName, safeSlot)
            .putInt("home_page_count", Math.max(homePageCount(), safePage + 1))
            .putInt("home_current_page", safePage);
        for (String other : pinned) {
            if (!other.equals(packageName) && homePageFor(other) == safePage
                    && store.getInt("home_slot_" + other, -1) == safeSlot) {
                edit.putInt("home_slot_" + other, -1);
            }
        }
        if (!edit.commit()) {
            showMessage("Could not save the workspace position.");
            return;
        }
        render();
    }

    private void renderWorkspacePages(FrameLayout host, int textColor) {
        renderWorkspacePages(host, textColor, null);
    }

    private void renderWorkspacePages(FrameLayout host, int textColor, View trailingPage) {
        // Reserve the built-in clock's top-center footprint before Home shortcut
        // views are created, so the first render cannot paint apps underneath it.
        android.content.SharedPreferences clockGeometry = widgetPreferences();
        if (!clockGeometry.contains("x_" + NATIVE_CLOCK_WIDGET_ID)) {
            int clockPageWidth = Math.max(dp(160), launcherPageWidthPx());
            int clockColumns = Math.max(4, workspaceGridColumns(0));
            int clockRows = Math.max(2, workspaceGridRows(0));
            int clockCellWidth = Math.max(dp(1), clockPageWidth / clockColumns);
            int clockCellHeight = Math.max(dp(1), workspaceGridCellHeightPx(clockRows));
            int clockWidth = Math.min(clockPageWidth, clockCellWidth * 4);
            int clockHeight = Math.min(Math.max(clockCellHeight,
                workspaceGridBottomPx() - workspaceGridTopPx()), Math.max(dp(1), clockCellHeight * 3));
            int clockLeft = Math.max(0, (clockPageWidth - clockWidth) / 2);
            int clockTop = workspaceGridTopPx();
            if (reserveBuiltInClockFootprint(0, clockLeft, clockTop, clockWidth, clockHeight)) {
                clockGeometry.edit().putInt("page_" + NATIVE_CLOCK_WIDGET_ID, 0)
                    .putInt("x_" + NATIVE_CLOCK_WIDGET_ID, clockLeft)
                    .putInt("y_" + NATIVE_CLOCK_WIDGET_ID, clockTop)
                    .putInt("width_" + NATIVE_CLOCK_WIDGET_ID, 75)
                    .putInt("height_" + NATIVE_CLOCK_WIDGET_ID, 0).commit();
            }
        }
        java.util.List<ResolveInfo> pinned = new ArrayList<>();
        for (String packageName : (temporaryHideAll ? java.util.Collections.<String>emptyList() : orderedHomePackages())) {
            ResolveInfo app = findApp(packageName);
            if (app != null) pinned.add(app);
        }
        final int pageWidth = launcherPageWidthPx();
        final int[] lastPersistedPage = {-1};
        final int[] workspacePageLimit = {Integer.MAX_VALUE};
        final java.util.List<TextView> pageDots = new java.util.ArrayList<>();
        final TextView[] removeFromHomeTargetRef = new TextView[1];
        HorizontalScrollView pager = new HorizontalScrollView(this) {
            private final android.view.GestureDetector pageLongPressDetector =
                new android.view.GestureDetector(MainActivity.this,
                    new android.view.GestureDetector.SimpleOnGestureListener() {
                        @Override public boolean onDown(android.view.MotionEvent event) { return true; }
                        @Override public void onLongPress(android.view.MotionEvent event) {
                             long heldFor = android.os.SystemClock.uptimeMillis() - gestureDownAt;
                             if (gestureStillDown && heldFor >= android.view.ViewConfiguration.getLongPressTimeout()
                                     && !gestureDownOnShortcut && !gestureDownOnWidget
                                     && !gestureDownOnTrailingAppsPage
                                     && !workspaceEditMode && !isWorkspaceLocked()) {
                                 // Simple Mode does not expose the legacy global actions popup.
                                 // Empty-area long presses must not open a dialog over Apps Screen.
                                 if (LauncherPrefs.COMPLETE.equals(prefs.mode())) showWorkspaceOptions();
                             }
                        }
                    });
            private long gestureDownAt;
            private boolean gestureStillDown;
            private float gestureDownX;
            private float gestureDownY;
            private boolean drawerGestureConsumed;
            private boolean gestureDownOnShortcut;
            private boolean gestureDownOnWidget;
            private boolean gestureDownOnTrailingAppsPage;
            private boolean ignoreRightSwipeFromApps;
            private boolean returnHomeFromAppsSwipe;

            @Override public boolean onInterceptTouchEvent(android.view.MotionEvent event) {
                // Observe the complete touch stream here: a child page can consume taps,
                // so waiting for onTouchEvent prevented long-press on empty Simple Home.
                pageLongPressDetector.onTouchEvent(event);
                if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                    gestureDownAt = android.os.SystemClock.uptimeMillis();
                    gestureStillDown = true;
                    gestureDownX = event.getX();
                    gestureDownY = event.getY();
                    drawerGestureConsumed = false;
                    gestureDownOnShortcut = false;
                    gestureDownOnWidget = false;
                    gestureDownOnTrailingAppsPage = false;
                    ignoreRightSwipeFromApps = false;
                    returnHomeFromAppsSwipe = false;
                    // Use screen-space bounds: widgetContainer may sit inside a scrolled
                    // page strip, so mixing its local hit rect with pager coordinates can
                    // misclassify a long press on a widget as an empty-workspace press.
                    gestureDownOnWidget = isTouchOnWidgetScreen(event.getRawX(), event.getRawY());
                    int availablePages = workspacePageCountIncludingWidgets();
                    int pageIndex = Math.max(0,
                        Math.round(getScrollX() / (float) Math.max(1, pageWidth)));
                    gestureDownOnTrailingAppsPage = trailingPage != null
                        && pageIndex >= workspacePageLimit[0];
                    if (pageIndex < availablePages) {
                        int columns = workspaceGridColumns(pageIndex);
                        int rows = workspaceGridRows(pageIndex);
                        int cellWidth = Math.max(1, pageWidth / columns);
                        int cellHeight = Math.max(1,
                            (getHeight() - dp(8 + 64)) / Math.max(1, rows));
                        int column = Math.max(0, Math.min(columns - 1, (int)(event.getX() / cellWidth)));
                        int row = (int)((event.getY() - dp(8)) / cellHeight);
                        if (row >= 0 && row < rows) {
                            int slot = row * columns + column;
                            for (ResolveInfo candidate : pinned) {
                                if (homePageFor(candidate.activityInfo.packageName) == pageIndex
                                        && workspaceSlotForPackage(candidate.activityInfo.packageName, pageIndex) == slot) {
                                    gestureDownOnShortcut = true;
                                    break;
                                }
                            }
                        }
                    }
                } else if (event.getActionMasked() == android.view.MotionEvent.ACTION_MOVE
                        && !drawerGestureConsumed && !gestureDownOnShortcut
                        && !gestureDownOnWidget && !workspaceEditMode
                        && !gestureDownOnTrailingAppsPage) {
                    float dx = event.getX() - gestureDownX;
                    float dy = event.getY() - gestureDownY;
                    float threshold = Math.max(dp(4),
                        android.view.ViewConfiguration.get(MainActivity.this).getScaledTouchSlop() * 0.52f);
                    if (Math.abs(dy) >= threshold && Math.abs(dy) > Math.abs(dx) * 1.08f) {
                        if (LauncherPrefs.SIMPLE.equals(prefs.mode())) {
                            // Consume vertical swipes that begin on Simple Home. They must
                            // never fall through to a drawer action or pager transition.
                            drawerGestureConsumed = true;
                            return true;
                        }
                        String key = dy < 0 ? "gesture_swipe_up" : "gesture_swipe_down";
                        String fallback = "gesture_swipe_up".equals(key) ? "drawer" : "none";
                        String action = workspaceGestureAction(key, fallback);
                        if (!"none".equals(action)) {
                            drawerGestureConsumed = true;
                            if (trailingPage != null && "drawer".equals(action)) {
                                simpleStartOnAppsPage = true;
                                post(() -> smoothScrollTo(workspacePageLimit[0] * pageWidth, 0));
                            } else {
                                runWorkspaceGestureAction(action, textColor);
                            }
                            return true;
                        }
                    }
                }
                if (event.getActionMasked() == android.view.MotionEvent.ACTION_MOVE) {
                    // Never let the pager steal a gesture that began on a widget or while
                    // widget edit controls are active. Resize handles and provider views
                    // retain the complete pointer stream.
                    if (gestureDownOnWidget || workspaceEditMode) return false;
                    if (gestureDownOnTrailingAppsPage) {
                        float dx = event.getX() - gestureDownX;
                        float dy = event.getY() - gestureDownY;
                        float deliberateSwipe = Math.max(dp(3), pageWidth * 0.008f);
                        if (Math.abs(dx) < deliberateSwipe || Math.abs(dx) < Math.abs(dy) * 0.92f)
                            return false;
                        // Apps Screen is intentionally one-way: only a leftward finger
                        // swipe returns to Home. A rightward swipe is consumed in place.
                        if (dx > 0) ignoreRightSwipeFromApps = true;
                        else returnHomeFromAppsSwipe = true;
                        return true;
                    }
                    float homeDx = event.getX() - gestureDownX;
                    float homeDy = event.getY() - gestureDownY;
                    float horizontalThreshold = Math.max(dp(3),
                        android.view.ViewConfiguration.get(MainActivity.this).getScaledTouchSlop() * 0.38f);
                    if (Math.abs(homeDx) > horizontalThreshold
                            && Math.abs(homeDx) > Math.abs(homeDy) * 0.72f) return true;
                } else if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP) {
                    gestureStillDown = false;
                     float distance = (float)Math.hypot(event.getX() - gestureDownX,
                        event.getY() - gestureDownY);
                    int slop = android.view.ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
                    if (workspaceEditMode && !gestureDownOnWidget && !gestureDownOnShortcut
                            && distance <= slop * 1.5f) {
                        showWidgetEditControls(null);
                        setWorkspaceEditMode(false);
                    }
                    gestureDownOnWidget = false;
                    gestureDownOnShortcut = false;
                    gestureDownOnTrailingAppsPage = false;
                } else if (event.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL) {
                    gestureStillDown = false;
                    gestureDownOnWidget = false;
                    gestureDownOnShortcut = false;
                    gestureDownOnTrailingAppsPage = false;
                }
                return super.onInterceptTouchEvent(event);
            }

            private boolean pageFlingStarted;

            private void snapToNearestWorkspacePage() {
                if (getChildCount() == 0 || pageWidth <= 0) return;
                int maxScroll = Math.max(0, getChildAt(0).getWidth() - getWidth());
                int target = Math.round(getScrollX() / (float) pageWidth) * pageWidth;
                target = Math.max(0, Math.min(maxScroll, target));
                smoothScrollTo(target, 0);
            }

            @Override public void fling(int velocityX) {
                int currentPageForDirection = Math.max(0,
                    Math.round(getScrollX() / (float)Math.max(1, pageWidth)));
                if (LauncherPrefs.SIMPLE.equals(prefs.mode()) && trailingPage != null
                        && currentPageForDirection >= workspacePageLimit[0] && velocityX > 0) {
                    return;
                }
                if (getChildCount() == 0 || pageWidth <= 0) {
                    super.fling(velocityX);
                    return;
                }
                pageFlingStarted = true;
                int maxScroll = Math.max(0, getChildAt(0).getWidth() - getWidth());
                int currentPage = Math.round(getScrollX() / (float) pageWidth);
                int minimum = Math.max(dp(42),
                    Math.round(android.view.ViewConfiguration.get(MainActivity.this).getScaledMinimumFlingVelocity() * 0.32f));
                int targetPage = currentPage;
                if (Math.abs(velocityX) >= minimum)
                    targetPage += velocityX < 0 ? 1 : -1;
                int target = Math.max(0, Math.min(maxScroll, targetPage * pageWidth));
                smoothScrollTo(target, 0);
            }

            @Override public boolean onTouchEvent(android.view.MotionEvent event) {
                if (returnHomeFromAppsSwipe) {
                    if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP) {
                        int homePage = Math.max(0, workspacePageLimit[0] - 1);
                        simpleStartOnAppsPage = false;
                        smoothScrollTo(homePage * pageWidth, 0);
                        returnHomeFromAppsSwipe = false;
                    } else if (event.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL) {
                        returnHomeFromAppsSwipe = false;
                    }
                    return true;
                }
                if (ignoreRightSwipeFromApps) {
                    if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP
                            || event.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL)
                        ignoreRightSwipeFromApps = false;
                    return true;
                }
                if (drawerGestureConsumed) {
                    if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP
                            || event.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL)
                        drawerGestureConsumed = false;
                    return true;
                }
                int action = event.getActionMasked();
                boolean handled = super.onTouchEvent(event);
                if (action == android.view.MotionEvent.ACTION_DOWN) {
                    pageFlingStarted = false;
                } else if (action == android.view.MotionEvent.ACTION_UP
                        || action == android.view.MotionEvent.ACTION_CANCEL) {
                    if (!pageFlingStarted) snapToNearestWorkspacePage();
                    pageFlingStarted = false;
                }
                return handled;
            }

            @Override protected void onScrollChanged(int l, int t, int oldl, int oldt) {
                super.onScrollChanged(l, t, oldl, oldt);
                updateLandscapeWallpaperPan(l, pageWidth);
                ViewGroup pageContainer = getChildCount() > 0 && getChildAt(0) instanceof ViewGroup
                    ? (ViewGroup) getChildAt(0) : null;
                ViewGroup pageStrip = pageContainer != null && pageContainer.getChildCount() > 0
                    && pageContainer.getChildAt(0) instanceof ViewGroup
                    ? (ViewGroup) pageContainer.getChildAt(0) : null;
                int totalPages = pageStrip == null ? 1 : Math.max(1, pageStrip.getChildCount());
                int activePage = Math.max(0, Math.min(totalPages - 1,
                    Math.round(l / (float) Math.max(1, pageWidth))));
                String transition = workspacePreferences()
                    .getString("page_transition", "none");
                if (pageStrip != null) for (int i = 0; i < pageStrip.getChildCount(); i++) {
                    View child = pageStrip.getChildAt(i);
                    float distance = Math.min(1f, Math.abs(child.getLeft() - l) / (float)Math.max(1, pageWidth));
                    if ("fade".equals(transition)) {
                        child.setAlpha(Math.max(0.25f, 1f - distance * 0.75f));
                        child.setScaleX(1f); child.setScaleY(1f);
                    } else if ("zoom".equals(transition)) {
                        float scale = 1f - distance * 0.08f;
                        child.setScaleX(scale); child.setScaleY(scale); child.setAlpha(1f);
                    } else {
                        child.setAlpha(1f); child.setScaleX(1f); child.setScaleY(1f);
                    }
                }
                for (int i = 0; i < pageDots.size(); i++)
                    pageDots.get(i).setText(i == activePage ? "●" : "○");
                View indicator = host.findViewWithTag("qrierr_workspace_page_indicator");
                if (indicator != null)
                    indicator.setVisibility(activePage < workspacePageLimit[0] ? View.VISIBLE : View.GONE);
                if (workspaceGridOverlay != null) workspaceGridOverlay.invalidate();
                if (activePage < workspacePageLimit[0] && activePage != lastPersistedPage[0]) {
                    lastPersistedPage[0] = activePage;
                    workspacePreferences().edit()
                        .putInt("home_current_page", activePage).apply();
                }
            }
        };
        pager.setHorizontalScrollBarEnabled(false);
        pager.setFillViewport(false);
        LinearLayout pages = new LinearLayout(this);
        pages.setOrientation(LinearLayout.HORIZONTAL);
        // Start with one empty workspace page and grow it as apps are dropped.
        int pageCount = homePageCount();
        for (String packageName : allWorkspacePackages())
            pageCount = Math.max(pageCount, homePageFor(packageName) + 1);
        android.content.SharedPreferences widgetPrefs = widgetPreferences();
        java.util.Set<String> savedWidgetIds = widgetPrefs.getStringSet("ids", new java.util.HashSet<>());
        if (savedWidgetIds != null) for (String widgetId : savedWidgetIds) {
            try { pageCount = Math.max(pageCount, widgetPrefs.getInt("page_" + Integer.parseInt(widgetId), 0) + 1); }
            catch (RuntimeException ignored) { }
        }
        pageCount = Math.max(pageCount, widgetPrefs.getInt("page_" + NATIVE_CLOCK_WIDGET_ID, 0) + 1);
        pageCount = Math.min(WorkspaceLayout.MAX_PAGES, pageCount);
        final int workspacePageCount = pageCount;
        workspacePageLimit[0] = workspacePageCount;
        final int pagerPageCount = workspacePageCount + (trailingPage == null ? 0 : 1);
        for (int pageIndex = 0; pageIndex < pageCount; pageIndex++) {
            final int targetPage = pageIndex;
            LinearLayout page = new LinearLayout(this);
            page.setOrientation(LinearLayout.VERTICAL);
            // The page is already measured to the remaining width beside a side Dock.
            page.setPadding(dp(4), dp(8), dp(4), dp(20));
            requestPageWallpaper(pageIndex, page);
            int gridColumns = workspaceGridColumns(pageIndex);
            int gridRows = workspaceGridRows(pageIndex);
            int slotCount = gridColumns * gridRows;
            int cellHeightDp = workspaceCellHeightDp(gridRows);
            ResolveInfo[] slotApps = new ResolveInfo[slotCount];
            java.util.List<ResolveInfo> pageApps = new java.util.ArrayList<>();
            for (ResolveInfo candidate : pinned)
                if (homePageFor(candidate.activityInfo.packageName) == pageIndex) pageApps.add(candidate);
            java.util.Collections.sort(pageApps, (left, right) -> {
                int leftSlot = workspacePreferences()
                    .getInt("home_slot_" + left.activityInfo.packageName, -1);
                int rightSlot = workspacePreferences()
                    .getInt("home_slot_" + right.activityInfo.packageName, -1);
                if (leftSlot >= 0 && rightSlot >= 0 && leftSlot != rightSlot) return Integer.compare(leftSlot, rightSlot);
                if (leftSlot >= 0) return -1;
                if (rightSlot >= 0) return 1;
                return orderedHomePackages().indexOf(left.activityInfo.packageName)
                    - orderedHomePackages().indexOf(right.activityInfo.packageName);
            });
            for (int index = 0; index < pageApps.size(); index++) {
                ResolveInfo candidate = pageApps.get(index);
                int requestedSlot = workspacePreferences()
                    .getInt("home_slot_" + candidate.activityInfo.packageName, -1);
                boolean[] occupied = new boolean[slotCount];
                for (int slot = 0; slot < slotCount; slot++) occupied[slot] = slotApps[slot] != null;
                int slot = WorkspaceLayout.findAvailableSlot(occupied, requestedSlot);
                if (slot >= 0) slotApps[slot] = candidate;
            }
            for (int slot = 0; slot < slotCount; slot++) {
                final int targetSlot = slot;
                ResolveInfo app = slotApps[slot];
                LinearLayout cell = new LinearLayout(this);
                cell.setGravity(Gravity.CENTER);
                cell.setOrientation(LinearLayout.VERTICAL);
                int cellGap = workspaceGridSpacing(pageIndex);
                int iconSizeDp = prefs.iconSizeDp();
                int titleHeightDp = gridRows >= 10 ? 12 : 24;
                int verticalPaddingDp = Math.min(cellGap * 2,
                    Math.max(0, (cellHeightDp - iconSizeDp - titleHeightDp) / 2));
                cell.setPadding(dp(cellGap), dp(verticalPaddingDp), dp(cellGap), dp(verticalPaddingDp));
                if (app == null) {
                    cell.setClickable(false);
                    cell.setLongClickable(false);
                }
                if (app != null) {
                    ImageView shortcutIcon = appIcon(app, iconSizeDp);
                    // Keep the icon and its outline constrained to the actual icon size;
                    // the surrounding workspace cell is intentionally larger for the label/grid.
                    shortcutIcon.setLayoutParams(new LinearLayout.LayoutParams(
                        dp(iconSizeDp), dp(iconSizeDp)));
                    attachAppDragGesture(shortcutIcon, app);
                    cell.addView(shortcutIcon);
                    TextView title = label(appLabel(app), gridRows >= 10 ? 9 : 11, false, textColor);
                    title.setGravity(Gravity.CENTER);
                    title.setMaxLines(gridRows >= 10 ? 1 : 2);
                    attachAppDragGesture(title, app);
                    cell.addView(title, new LinearLayout.LayoutParams(-1, -2));
                    attachAppDragGesture(cell, app);
                    cell.setOnClickListener(v -> {
                launch(app);
            });
                    cell.setOnLongClickListener(v -> {
                        new AnimatedAlertDialogBuilder().setTitle(app.loadLabel(getPackageManager()))
                            .setItems(new String[]{isIndonesian() ? "Buka" : "Open",
                                isIndonesian() ? "Pindah ke kiri/atas" : "Move earlier",
                                isIndonesian() ? "Pindah ke kanan/bawah" : "Move later",
                                isIndonesian() ? "Hapus dari Home" : "Remove from Home",
                                isIndonesian() ? "Opsi aplikasi" : "App options"}, (dialog, which) -> {
                                if (which == 0) launch(app);
                                else if (which == 1) moveHomePackage(app.activityInfo.packageName, -1);
                                else if (which == 2) moveHomePackage(app.activityInfo.packageName, 1);
                                else if (which == 3) removePackageFromHome(app.activityInfo.packageName);
                                else appOptions(app, cell);
                            }).show();
                        return true;
                    });
                }
                cell.setOnDragListener((target, event) -> {
                    if (event.getAction() == android.view.DragEvent.ACTION_DROP
                            && event.getClipData() != null && event.getClipData().getItemCount() > 0) {
                        CharSequence value = event.getClipData().getItemAt(0).getText();
                        if (value != null) moveHomePackageToSlot(value.toString(), targetPage, targetSlot);
                        return true;
                    }
                    return true;
                });
                if (slot % gridColumns == 0) {
                    LinearLayout row = new LinearLayout(this);
                    row.setGravity(Gravity.TOP);
                    page.addView(row, new LinearLayout.LayoutParams(-1, 0, 1f));
                }
                ((LinearLayout) page.getChildAt(page.getChildCount() - 1)).addView(cell,
                    new LinearLayout.LayoutParams(0, -1, 1f));
            }
            java.util.List<String> pageFolders = new java.util.ArrayList<>();
            for (String folder : new java.util.TreeSet<>(prefs.folderNames())) {
                if (workspaceFolderPage(folder) == pageIndex && !visiblePackagesInFolder(folder).isEmpty())
                    pageFolders.add(folder);
            }
            if (!pageFolders.isEmpty()) {
                LinearLayout folderRow = new LinearLayout(this);
                folderRow.setGravity(Gravity.CENTER_VERTICAL);
                for (String folder : pageFolders) {
                    LinearLayout.LayoutParams folderLp = new LinearLayout.LayoutParams(dp(76), dp(92));
                    folderLp.rightMargin = dp(6);
                    folderRow.addView(folderIconView(folder, 52, textColor), folderLp);
                }
                page.addView(folderRow, new LinearLayout.LayoutParams(-1, dp(96)));
            }
            page.setOnDragListener((target, event) -> {
                if (event.getAction() == android.view.DragEvent.ACTION_DROP && event.getClipData() != null
                        && event.getClipData().getItemCount() > 0) {
                    CharSequence value = event.getClipData().getItemAt(0).getText();
                    if (value != null) {
                        int columns = workspaceGridColumns(targetPage);
                        int rows = workspaceGridRows(targetPage);
                        int cellWidth = Math.max(1, (pageWidth - dp(8)) / columns);
                        int dropCellHeightDp = workspaceCellHeightDp(rows);
                        int column = Math.max(0, Math.min(columns - 1,
                            (int)((event.getX() - dp(4)) / cellWidth)));
                        int row = Math.max(0, Math.min(rows - 1,
                            (int)((event.getY() - dp(8)) / dp(dropCellHeightDp))));
                        moveHomePackageToSlot(value.toString(), targetPage, row * columns + column);
                    }
                    return true;
                }
                return true;
            });
            pages.addView(page, new LinearLayout.LayoutParams(pageWidth, -1));
        }
        requestLandscapeWallpaper(pages);
        if (trailingPage != null) {
            pages.addView(trailingPage, new LinearLayout.LayoutParams(pageWidth, -1));
        }
        FrameLayout workspaceCanvas = new FrameLayout(this);
        workspaceCanvas.setClipChildren(false);
        workspaceCanvas.setClipToPadding(false);
        workspaceCanvas.addView(pages, new FrameLayout.LayoutParams(pageWidth * pagerPageCount, -1));
        FrameLayout widgetLayer = new FrameLayout(this);
        widgetLayer.setClipChildren(false);
        widgetLayer.setClipToPadding(false);
        widgetContainer = widgetLayer;
        widgetLayer.setOnDragListener((target, event) -> handleWidgetCanvasDrag(target, event, pageWidth));
        workspaceCanvas.addView(widgetLayer, new FrameLayout.LayoutParams(pageWidth * pageCount, -1));
        ensureNativeClockView();
        pager.addView(workspaceCanvas, new HorizontalScrollView.LayoutParams(pageWidth * pagerPageCount, -1));
        workspacePagerView = pager;
        pager.post(() -> updateLandscapeWallpaperPan(pager.getScrollX(), pageWidth));
        final long[] lastEdgePageSwitch = {0L};
        pager.setOnDragListener((view, event) -> {
            boolean packageDrag = event.getClipDescription() != null
                && "qrierr-package".contentEquals(event.getClipDescription().getLabel());
            boolean widgetDrag = event.getClipDescription() != null
                && "qrierr-widget".contentEquals(event.getClipDescription().getLabel());
            if (!packageDrag && !widgetDrag) return false;
            if (event.getAction() == android.view.DragEvent.ACTION_DRAG_STARTED) {
                if (packageDrag && removeFromHomeTargetRef[0] != null) removeFromHomeTargetRef[0].setAlpha(1f);
                return true;
            }
            if (event.getAction() == android.view.DragEvent.ACTION_DRAG_LOCATION) {
                long now = android.os.SystemClock.uptimeMillis();
                int active = Math.max(0, Math.round(pager.getScrollX() / (float) Math.max(1, pageWidth)));
                if (now - lastEdgePageSwitch[0] >= 550L && event.getX() <= dp(28) && active > 0) {
                    lastEdgePageSwitch[0] = now;
                    pager.smoothScrollTo((active - 1) * pageWidth, 0);
                } else if (now - lastEdgePageSwitch[0] >= 550L
                        && event.getX() >= pager.getWidth() - dp(28)
                        && active < workspacePageCount - 1) {
                    lastEdgePageSwitch[0] = now;
                    pager.smoothScrollTo((active + 1) * pageWidth, 0);
                }
            }
            if (event.getAction() == android.view.DragEvent.ACTION_DROP && packageDrag
                    && event.getClipData() != null && event.getClipData().getItemCount() > 0) {
                int targetPage = Math.max(0, Math.min(workspacePageCount - 1,
                    Math.round(pager.getScrollX() / (float) Math.max(1, pageWidth))));
                String packageName = event.getClipData().getItemAt(0).getText().toString();
                int columns = workspaceGridColumns(targetPage);
                int rows = workspaceGridRows(targetPage);
                int cellWidth = Math.max(1, pageWidth / columns);
                int cellHeight = Math.max(1, dp(workspaceCellHeightDp(rows)));
                int column = Math.max(0, Math.min(columns - 1, (int) (event.getX() / cellWidth)));
                int row = Math.max(0, Math.min(rows - 1, (int) ((event.getY() - dp(8)) / cellHeight)));
                moveHomePackageToSlot(packageName, targetPage, row * columns + column);
                return true;
            }
            if (event.getAction() == android.view.DragEvent.ACTION_DRAG_ENDED) {
                lastEdgePageSwitch[0] = 0L;
                if (removeFromHomeTargetRef[0] != null) removeFromHomeTargetRef[0].setAlpha(0f);
                return false;
            }
            // Widget drops are committed by the full-size widget layer below the page strip.
            return !widgetDrag;
        });
        // Simple Mode keeps the trailing Apps Screen reachable so its Hide
        // control can restore all apps; only the page contents are filtered.
        pager.setVisibility(trailingPage != null ? View.VISIBLE
            : (temporaryHideAll ? View.GONE : View.VISIBLE));
        int currentPage = Math.max(0, Math.min(pageCount - 1,
            workspacePreferences().getInt("home_current_page", 0)));
        pager.post(() -> pager.scrollTo(currentPage * pageWidth, 0));
        final float[] swipeStart = new float[1];
        final boolean[] drawerOpened = {false};
        final float[] swipeStartX = new float[1];
        final int[] swipeStartPage = new int[1];
        android.view.GestureDetector pagerGestures = new android.view.GestureDetector(this,
            new android.view.GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(android.view.MotionEvent event) { return true; }
                @Override public boolean onDoubleTap(android.view.MotionEvent event) {
                    String action = workspaceGestureAction("gesture_double_tap", "none");
                    if ("none".equals(action)) return false;
                    runWorkspaceGestureAction(action, textColor);
                    return true;
                }
                @Override public void onLongPress(android.view.MotionEvent event) {
                    if (!drawerOpened[0] && widgetResizeOverlay == null
                            && !isTouchOnWidgetScreen(event.getRawX(), event.getRawY())) {
                        String action = workspaceGestureAction("gesture_long_press", "options");
                        if (!"none".equals(action)) {
                            drawerOpened[0] = true;
                            runWorkspaceGestureAction(action, textColor);
                        }
                    }
                }
            });
        pager.setOnTouchListener((view, event) -> {
            pagerGestures.onTouchEvent(event);
            if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                swipeStart[0] = event.getY();
                swipeStartX[0] = event.getX();
                swipeStartPage[0] = Math.max(0, Math.min(pagerPageCount - 1,
                    Math.round(pager.getScrollX() / (float)Math.max(1, pageWidth))));
                drawerOpened[0] = false;
            } else if (event.getAction() == android.view.MotionEvent.ACTION_UP && !drawerOpened[0]) {
                float dx = swipeStartX[0] - event.getX();
                float dy = swipeStart[0] - event.getY();
                if (Math.abs(dx) > Math.max(dp(16), pageWidth * 0.045f)
                        && Math.abs(dx) > Math.abs(dy) * 1.06f) {
                    int current = swipeStartPage[0];
                    int next;
                    // Apps Screen is the trailing/rightmost page: swiping right
                    // returns to the preceding Home page; swiping left from the last
                    // Home page advances to Apps Screen.
                    if (trailingPage != null && current >= workspacePageCount && dx > 0) {
                        next = workspacePageCount - 1;
                    } else if (trailingPage != null && current >= workspacePageCount && dx < 0) {
                        return true;
                    } else if (trailingPage != null && dx > 0 && current >= workspacePageCount - 1) {
                        next = workspacePageCount;
                    } else {
                        boolean infinite = workspacePreferences()
                            .getBoolean("infinite_scroll", false);
                        next = WorkspaceLayout.nextPage(current, dx > 0 ? 1 : -1,
                            workspacePageCount, infinite);
                    }
                    int target = next * pageWidth;
                    if (trailingPage != null) simpleStartOnAppsPage = next >= workspacePageCount;
                    if (next < workspacePageCount) {
                        workspacePreferences().edit()
                            .putInt("home_current_page", next).apply();
                    }
                    navigateSimplePage(pager, target);
                    return true;
                }
            }
            return false;
        });
        FrameLayout.LayoutParams pagerParams = new FrameLayout.LayoutParams(-1, -1);
        pagerParams.bottomMargin = dp(34);
        host.setVisibility(View.VISIBLE);
        host.addView(pager, pagerParams);

        View gridOverlay = new View(this) {
            private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                if (!workspaceEditMode) return;
                int activePage = Math.max(0,
                    Math.round(pager.getScrollX() / (float) Math.max(1, pageWidth)));
                if (activePage >= workspacePageCount) return;
                int visiblePage = Math.max(0, Math.min(workspacePageCount - 1, activePage));
                int columns = workspaceGridColumns(visiblePage);
                int rows = workspaceGridRows(visiblePage);
                float left = dp(4);
                float right = Math.max(left, getWidth() - dp(4));
                float top = dp(8);
                float bottom = Math.max(top, getHeight() - dp(34 + 20));
                float cellWidth = (right - left) / Math.max(1, columns);
                float cellHeight = Math.max(1f, (bottom - top) / Math.max(1, rows));
                gridPaint.setColor(Color.argb(135, Color.red(ACCENT), Color.green(ACCENT), Color.blue(ACCENT)));
                gridPaint.setStrokeWidth(Math.max(1f, dp(1)));
                gridPaint.setStyle(Paint.Style.STROKE);
                gridPaint.setPathEffect(new android.graphics.DashPathEffect(new float[]{dp(4), dp(4)}, 0));
                for (int column = 0; column <= columns; column++) {
                    float x = left + column * cellWidth;
                    canvas.drawLine(x, top, x, bottom, gridPaint);
                }
                for (int row = 0; row <= rows; row++) {
                    float y = top + row * cellHeight;
                    canvas.drawLine(left, y, right, y, gridPaint);
                }
                gridPaint.setPathEffect(null);
            }
        };
        gridOverlay.setClickable(false);
        gridOverlay.setFocusable(false);
        workspaceGridOverlay = gridOverlay;
        gridOverlay.setVisibility(workspaceEditMode ? View.VISIBLE : View.GONE);
        host.addView(gridOverlay, new FrameLayout.LayoutParams(-1, -1));

        TextView removeFromHomeTarget = label(
            isIndonesian() ? "▣  Hapus dari Home" : "▣  Remove from Home", 13, true, Color.WHITE);
        removeFromHomeTargetRef[0] = removeFromHomeTarget;
        removeFromHomeTarget.setGravity(Gravity.CENTER);
        removeFromHomeTarget.setPadding(dp(20), dp(10), dp(20), dp(10));
        removeFromHomeTarget.setBackground(round(ACCENT, 24));
        removeFromHomeTarget.setElevation(dp(16));
        removeFromHomeTarget.setAlpha(0f);
        removeFromHomeTarget.setClickable(false);
        FrameLayout.LayoutParams removeTargetParams = new FrameLayout.LayoutParams(
            -2, dp(48), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        removeTargetParams.bottomMargin = dp(10);
        host.addView(removeFromHomeTarget, removeTargetParams);
        removeFromHomeTarget.setOnDragListener((target, event) -> {
            boolean packageDrag = event.getClipDescription() != null
                && "qrierr-package".contentEquals(event.getClipDescription().getLabel());
            if (!packageDrag) return false;
            if (event.getAction() == android.view.DragEvent.ACTION_DRAG_STARTED) return true;
            if (event.getAction() == android.view.DragEvent.ACTION_DROP
                    && event.getClipData() != null && event.getClipData().getItemCount() > 0) {
                CharSequence value = event.getClipData().getItemAt(0).getText();
                if (value != null) removePackageFromHome(value.toString());
                removeFromHomeTarget.setAlpha(0f);
                return true;
            }
            if (event.getAction() == android.view.DragEvent.ACTION_DRAG_ENDED)
                removeFromHomeTarget.setAlpha(0f);
            return true;
        });

        // Widget editing is controlled directly by the widget handles; no Done
        // button is displayed over the workspace.
        workspaceEditDoneButton = null;

        if (workspacePageCount > 1 && workspacePreferences()
                .getBoolean("show_page_indicator", true)) {
            LinearLayout indicator = new LinearLayout(this);
            indicator.setGravity(Gravity.CENTER);
            indicator.setOrientation(LinearLayout.HORIZONTAL);
            indicator.setPadding(dp(10), dp(2), dp(10), dp(2));
            indicator.setBackground(round(Color.argb(110, 20, 20, 20), 16));
            indicator.setTag("qrierr_workspace_page_indicator");
            for (int page = 0; page < workspacePageCount; page++) {
                final int target = page;
                TextView dot = label(page == currentPage ? "●" : "○", 10, true, Color.WHITE);
                dot.setGravity(Gravity.CENTER);
                dot.setPadding(dp(5), 0, dp(5), 0);
                dot.setOnClickListener(v -> {
                    if (trailingPage != null) simpleStartOnAppsPage = false;
                    navigateSimplePage(pager, target * pageWidth);
                });
                pageDots.add(dot);
                indicator.addView(dot, new LinearLayout.LayoutParams(-2, dp(18)));
            }
            FrameLayout.LayoutParams indicatorParams = new FrameLayout.LayoutParams(-2, dp(22),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            indicatorParams.bottomMargin = dp(32);
            host.addView(indicator, indicatorParams);
        }
    }

    private void setWorkspaceEditMode(boolean enabled) {
        workspaceEditMode = enabled && !isWorkspaceLocked();
        if (workspaceGridOverlay != null) {
            workspaceGridOverlay.setVisibility(workspaceEditMode ? View.VISIBLE : View.GONE);
            workspaceGridOverlay.invalidate();
        }
        if (workspaceEditDoneButton != null)
            workspaceEditDoneButton.setVisibility(workspaceEditMode ? View.VISIBLE : View.GONE);
    }

    private int currentWorkspacePage() {
        return Math.max(0, Math.min(WorkspaceLayout.MAX_PAGES - 1,
            workspacePreferences().getInt("home_current_page", 0)));
    }

    private int workspacePageCountIncludingWidgets() {
        int count = homePageCount();
        for (String packageName : allWorkspacePackages()) count = Math.max(count, homePageFor(packageName) + 1);
        android.content.SharedPreferences widgets = widgetPreferences();
        java.util.Set<String> ids = widgets.getStringSet("ids", new java.util.HashSet<>());
        if (ids != null) for (String value : ids) {
            try { count = Math.max(count, widgets.getInt("page_" + Integer.parseInt(value), 0) + 1); }
            catch (Exception ignored) { }
        }
        count = Math.max(count, widgets.getInt("page_" + NATIVE_CLOCK_WIDGET_ID, 0) + 1);
        return Math.max(1, Math.min(WorkspaceLayout.MAX_PAGES, count));
    }

    private void showUiStyledPageDialog(AlertDialog dialog) {
        dialog.show();
        if (dialog.getWindow() != null)
            dialog.getWindow().setBackgroundDrawable(uiSurfaceDrawable(18));
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(38, 33, 29);
        for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE,
                AlertDialog.BUTTON_NEUTRAL}) {
            android.widget.Button button = dialog.getButton(which);
            if (button != null) button.setTextColor(ACCENT);
        }
        android.widget.ListView items = dialog.getListView();
        if (items != null) items.post(() -> {
            for (int i = 0; i < items.getChildCount(); i++) {
                View child = items.getChildAt(i);
                if (child instanceof TextView) ((TextView) child).setTextColor(ink);
            }
        });
    }

    private void showWorkspacePageManager() {
        if (isWorkspaceLocked()) {
            showMessage(isIndonesian() ? "Buka kunci Home Screen sebelum mengubah halaman." :
                "Unlock the Home Screen before editing pages.");
            return;
        }
        int count = workspacePageCountIncludingWidgets();
        String[] pages = new String[count];
        int selected = currentWorkspacePage();
        for (int i = 0; i < count; i++) {
            String marker = i == selected ? "  ✓" : "";
            pages[i] = (isIndonesian() ? "Halaman " : "Page ") + (i + 1)
                + "  •  " + workspaceGridColumns(i) + " × " + workspaceGridRows(i) + marker;
        }
        AlertDialog dialog = new AnimatedAlertDialogBuilder()
            .setTitle(isIndonesian() ? "Kelola Halaman Home" : "Manage Home Pages")
            .setItems(pages, (d, which) -> showWorkspacePageActions(which))
            .setPositiveButton(isIndonesian() ? "Tambah Halaman" : "Add Page", (d, which) -> addWorkspacePage())
            .setNegativeButton(isIndonesian() ? "Tutup" : "Close", null).create();
        showUiStyledPageDialog(dialog);
    }

    private void showWorkspacePageActions(int page) {
        if (isWorkspaceLocked()) {
            showMessage(isIndonesian() ? "Buka kunci Home Screen sebelum mengubah halaman." :
                "Unlock the Home Screen before editing pages.");
            return;
        }
        int count = workspacePageCountIncludingWidgets();
        String[] actions = new String[] {
            isIndonesian() ? "Jadikan halaman awal" : "Set as default page",
            isIndonesian() ? "Atur grid halaman ini" : "Configure this page's grid",
            isIndonesian() ? "Atur wallpaper halaman" : "Set page wallpaper",
            isIndonesian() ? "Hapus wallpaper halaman" : "Clear page wallpaper",
            isIndonesian() ? "Pindah ke kiri" : "Move left",
            isIndonesian() ? "Pindah ke kanan" : "Move right",
            isIndonesian() ? "Hapus halaman" : "Delete page"
        };
        AlertDialog dialog = new AnimatedAlertDialogBuilder()
            .setTitle((isIndonesian() ? "Halaman " : "Page ") + (page + 1))
            .setItems(actions, (d, which) -> {
                if (which == 0) {
                    workspacePreferences().edit()
                        .putInt("home_default_page", page).putInt("home_current_page", page).commit();
                    render();
                } else if (which == 1) showWorkspaceGridSettings(page);
                else if (which == 2) choosePageWallpaper(page);
                else if (which == 3) clearPageWallpaper(page);
                else if (which == 4) reorderWorkspacePage(page, page - 1);
                else if (which == 5) reorderWorkspacePage(page, page + 1);
                else if (which == 6) confirmDeleteWorkspacePage(page);
            })
            .setPositiveButton(isIndonesian() ? "Tambah Halaman" : "Add Page", (d, which) -> addWorkspacePage())
            .setNegativeButton(isIndonesian() ? "Kembali" : "Back", (d, which) -> showWorkspacePageManager())
            .create();
        showUiStyledPageDialog(dialog);
    }

    private void addWorkspacePage() {
        if (isWorkspaceLocked()) return;
        int count = workspacePageCountIncludingWidgets();
        if (count >= WorkspaceLayout.MAX_PAGES) {
            showMessage(isIndonesian() ? "Maksimal 25 halaman." : "The workspace supports up to 25 pages.");
            return;
        }
        boolean saved = workspacePreferences().edit()
            .putInt("home_page_count", count + 1).putInt("home_current_page", count).commit();
        if (saved) render(); else showMessage(isIndonesian() ? "Halaman gagal ditambahkan." : "Could not add page.");
    }

    private void reorderWorkspacePage(int from, int to) {
        if (isWorkspaceLocked()) return;
        int count = workspacePageCountIncludingWidgets();
        if (from < 0 || to < 0 || from >= count || to >= count || from == to) return;
        android.content.SharedPreferences workspace = workspacePreferences();
        android.content.SharedPreferences.Editor edit = workspace.edit();
        for (String packageName : allWorkspacePackages()) {
            int page = homePageFor(packageName);
            int next = page;
            if (page == from) next = to;
            else if (from < to && page > from && page <= to) next = page - 1;
            else if (from > to && page >= to && page < from) next = page + 1;
            if (next != page) edit.putInt("home_page_" + packageName, next);
        }
        android.content.SharedPreferences widgetStore = widgetPreferences();
        java.util.Map<String, ?> widgetSnapshot = new java.util.HashMap<>(widgetStore.getAll());
        android.content.SharedPreferences.Editor widgetEdit = widgetStore.edit();
        java.util.Set<String> ids = widgetStore.getStringSet("ids", new java.util.HashSet<>());
        if (ids != null) for (String value : ids) {
            try {
                int id = Integer.parseInt(value);
                int page = widgetStore.getInt("page_" + id, 0);
                int next = page;
                if (page == from) next = to;
                else if (from < to && page > from && page <= to) next = page - 1;
                else if (from > to && page >= to && page < from) next = page + 1;
                if (next != page) {
                    int pageWidth = Math.max(1, launcherPageWidthPx());
                    int oldX = widgetStore.getInt("x_" + id, page * pageWidth);
                    int localX = Math.max(0, oldX - page * pageWidth);
                    widgetEdit.putInt("page_" + id, next).putInt("x_" + id, next * pageWidth + localX);
                }
            } catch (Exception ignored) { }
        }
        if (!widgetEdit.commit()) {
            showMessage(isIndonesian() ? "Posisi widget gagal diperbarui." : "Could not update widget pages.");
            return;
        }
        java.util.Map<Integer, int[]> grids = new java.util.HashMap<>();
        java.util.Map<Integer, String> pageWallpapers = new java.util.HashMap<>();
        for (int i = 0; i < count; i++) {
            if (workspace.contains("grid_columns_" + i) || workspace.contains("grid_rows_" + i)
                    || workspace.contains("grid_spacing_" + i)) {
                grids.put(i, new int[]{workspace.getInt("grid_columns_" + i, workspaceGridColumns()),
                    workspace.getInt("grid_rows_" + i, workspaceGridRows()),
                    workspace.getInt("grid_spacing_" + i, workspaceGridSpacing())});
            }
            if (workspace.contains("wallpaper_page_" + i))
                pageWallpapers.put(i, workspace.getString("wallpaper_page_" + i, ""));
            edit.remove("grid_columns_" + i).remove("grid_rows_" + i).remove("grid_spacing_" + i)
                .remove("wallpaper_page_" + i);
        }
        for (java.util.Map.Entry<Integer, int[]> item : grids.entrySet()) {
            int page = item.getKey();
            int next = page;
            if (page == from) next = to;
            else if (from < to && page > from && page <= to) next = page - 1;
            else if (from > to && page >= to && page < from) next = page + 1;
            edit.putInt("grid_columns_" + next, item.getValue()[0]).putInt("grid_rows_" + next, item.getValue()[1])
                .putInt("grid_spacing_" + next, item.getValue()[2]);
        }
        for (java.util.Map.Entry<Integer, String> item : pageWallpapers.entrySet()) {
            int page = item.getKey();
            int next = page;
            if (page == from) next = to;
            else if (from < to && page > from && page <= to) next = page - 1;
            else if (from > to && page >= to && page < from) next = page + 1;
            edit.putString("wallpaper_page_" + next, item.getValue());
        }
        int current = currentWorkspacePage();
        if (current == from) current = to;
        else if (from < to && current > from && current <= to) current--;
        else if (from > to && current >= to && current < from) current++;
        int defaultPage = workspace.getInt("home_default_page", 0);
        if (defaultPage == from) defaultPage = to;
        else if (from < to && defaultPage > from && defaultPage <= to) defaultPage--;
        else if (from > to && defaultPage >= to && defaultPage < from) defaultPage++;
        edit.putInt("home_current_page", current).putInt("home_default_page", defaultPage);
        if (edit.commit()) render();
        else {
            restorePreferenceSnapshot(widgetStore, widgetSnapshot);
            showMessage(isIndonesian() ? "Urutan halaman gagal disimpan." : "Could not reorder pages.");
        }
    }

    private void confirmDeleteWorkspacePage(int page) {
        int count = workspacePageCountIncludingWidgets();
        if (count <= 1 || page < 0 || page >= count) return;
        new AnimatedAlertDialogBuilder()
            .setTitle(isIndonesian() ? "Hapus halaman?" : "Delete page?")
            .setMessage(isIndonesian()
                ? "Aplikasi dan widget pada halaman ini akan dipindahkan ke halaman terdekat. Halaman setelahnya akan bergeser."
                : "Apps and widgets on this page will be moved to the nearest remaining page. Later pages will shift left.")
            .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
            .setPositiveButton(isIndonesian() ? "Hapus" : "Delete", (dialog, which) -> deleteWorkspacePage(page))
            .show();
    }

    private void deleteWorkspacePage(int page) {
        if (isWorkspaceLocked()) return;
        int count = workspacePageCountIncludingWidgets();
        if (count <= 1 || page < 0 || page >= count) return;
        android.content.SharedPreferences workspace = workspacePreferences();
        android.content.SharedPreferences widgetStore = widgetPreferences();
        java.util.Map<String, ?> workspaceSnapshot = new java.util.HashMap<>(workspace.getAll());
        java.util.Map<String, ?> widgetSnapshot = new java.util.HashMap<>(widgetStore.getAll());
        int destination = Math.max(0, page - 1);
        android.content.SharedPreferences.Editor workspaceEdit = workspace.edit();
        for (String packageName : allWorkspacePackages()) {
            int oldPage = homePageFor(packageName);
            if (oldPage == page) {
                workspaceEdit.putInt("home_page_" + packageName, destination)
                    .putInt("home_slot_" + packageName, -1);
            } else if (oldPage > page) {
                workspaceEdit.putInt("home_page_" + packageName, oldPage - 1)
                    .putInt("home_slot_" + packageName, -1);
            }
        }
        android.content.SharedPreferences.Editor widgetEdit = widgetStore.edit();
        java.util.Set<String> ids = widgetStore.getStringSet("ids", new java.util.HashSet<>());
        if (ids != null) for (String value : ids) {
            try {
                int id = Integer.parseInt(value);
                int oldPage = widgetStore.getInt("page_" + id, 0);
                if (oldPage >= page) {
                    int newPage = oldPage == page ? destination : oldPage - 1;
                    int pageWidth = Math.max(1, launcherPageWidthPx());
                    int oldX = widgetStore.getInt("x_" + id, oldPage * pageWidth);
                    int localX = Math.max(0, oldX - oldPage * pageWidth);
                    int newX = newPage * pageWidth + localX;
                    widgetEdit.putInt("page_" + id, newPage).putInt("x_" + id, newX);
                }
            } catch (Exception ignored) { }
        }
        for (int i = page; i < count; i++) {
            workspaceEdit.remove("grid_columns_" + i).remove("grid_rows_" + i)
                .remove("grid_spacing_" + i).remove("wallpaper_page_" + i);
            if (i + 1 < count) {
                if (workspace.contains("grid_columns_" + (i + 1)))
                    workspaceEdit.putInt("grid_columns_" + i, workspace.getInt("grid_columns_" + (i + 1), workspaceGridColumns()));
                if (workspace.contains("grid_rows_" + (i + 1)))
                    workspaceEdit.putInt("grid_rows_" + i, workspace.getInt("grid_rows_" + (i + 1), workspaceGridRows()));
                if (workspace.contains("grid_spacing_" + (i + 1)))
                    workspaceEdit.putInt("grid_spacing_" + i, workspace.getInt("grid_spacing_" + (i + 1), workspaceGridSpacing()));
                if (workspace.contains("wallpaper_page_" + (i + 1)))
                    workspaceEdit.putString("wallpaper_page_" + i, workspace.getString("wallpaper_page_" + (i + 1), ""));
            }
        }
        int current = currentWorkspacePage();
        if (current > page) current--;
        else if (current == page) current = destination;
        int defaultPage = workspace.getInt("home_default_page", 0);
        if (defaultPage > page) defaultPage--;
        else if (defaultPage == page) defaultPage = destination;
        workspaceEdit.putInt("home_page_count", count - 1).putInt("home_current_page", current)
            .putInt("home_default_page", defaultPage);
        if (!widgetEdit.commit()) {
            showMessage(isIndonesian() ? "Posisi widget gagal diperbarui." : "Could not update widget pages.");
            return;
        }
        if (!workspaceEdit.commit()) {
            restorePreferenceSnapshot(widgetStore, widgetSnapshot);
            restorePreferenceSnapshot(workspace, workspaceSnapshot);
            showMessage(isIndonesian() ? "Halaman gagal dihapus." : "Could not delete page.");
            return;
        }
        render();
    }

    private void showWorkspaceGridSettings(int page) {
        if (isWorkspaceLocked()) {
            showMessage(isIndonesian() ? "Buka kunci Home Screen sebelum mengubah grid." :
                "Unlock the Home Screen before changing its grid.");
            return;
        }
        int columnsValue = workspaceGridColumns(page);
        int rowsValue = workspaceGridRows(page);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(16), dp(18), dp(14));
        panel.setBackground(uiSurfaceDrawable(18));
        panel.addView(label((isIndonesian() ? "Grid Halaman " : "Page ") + (page + 1), 18, true, ACCENT));
        panel.addView(label(isIndonesian()
            ? "Grid ini hanya memengaruhi halaman yang dipilih."
            : "This grid applies only to the selected page.", 12, false,
            prefs.isDark() ? Color.WHITE : Color.DKGRAY));
        LinearLayout pickers = new LinearLayout(this);
        pickers.setGravity(Gravity.CENTER);
        NumberPicker columns = new NumberPicker(this);
        columns.setMinValue(2); columns.setMaxValue(20); columns.setValue(columnsValue);
        NumberPicker rows = new NumberPicker(this);
        rows.setMinValue(2); rows.setMaxValue(20); rows.setValue(rowsValue);
        pickers.addView(columns, new LinearLayout.LayoutParams(dp(92), dp(132)));
        pickers.addView(label("×", 22, true, ACCENT), new LinearLayout.LayoutParams(dp(34), dp(132)));
        pickers.addView(rows, new LinearLayout.LayoutParams(dp(92), dp(132)));
        panel.addView(pickers);
        TextView spacingLabel = label(isIndonesian() ? "Jarak ikon" : "Icon spacing", 12, true,
            prefs.isDark() ? Color.WHITE : Color.DKGRAY);
        panel.addView(spacingLabel);
        NumberPicker spacing = new NumberPicker(this);
        spacing.setMinValue(0); spacing.setMaxValue(16); spacing.setValue(workspaceGridSpacing(page));
        panel.addView(spacing, new LinearLayout.LayoutParams(dp(92), dp(112)));
        new AnimatedAlertDialogBuilder().setTitle(isIndonesian() ? "Ukuran Grid" : "Grid Size")
            .setView(panel)
            .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
            .setPositiveButton(isIndonesian() ? "Terapkan" : "Apply", (dialog, which) -> {
                int cols = columns.getValue();
                int rowCount = rows.getValue();
                int countOnPage = WorkspaceLayout.countOnPage(orderedHomePackages(), null, page, this::homePageFor);
                if (countOnPage > cols * rowCount) {
                    showMessage(isIndonesian()
                        ? "Jumlah aplikasi melebihi kapasitas grid baru. Pindahkan beberapa aplikasi terlebih dahulu."
                        : "This page has more apps than the new grid can hold. Move some apps first.");
                    return;
                }
                boolean saved = workspacePreferences().edit()
                    .putInt("grid_columns_" + page, cols).putInt("grid_rows_" + page, rowCount)
                    .putInt("grid_spacing_" + page, spacing.getValue()).commit();
                if (saved) render();
                else showMessage(isIndonesian() ? "Grid halaman gagal disimpan." : "Could not save page grid.");
            }).show();
    }

    private void choosePageWallpaper(int page) {
        if (isWorkspaceLocked()) return;
        pendingPageWallpaperPage = Math.max(0, Math.min(WorkspaceLayout.MAX_PAGES - 1, page));
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("image/*");
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { startActivityForResult(pick, PICK_WALLPAPER_REQUEST); }
        catch (Exception error) {
            pendingPageWallpaperPage = -1;
            showMessage(isIndonesian() ? "Pemilih gambar tidak tersedia." : "Image picker is unavailable.");
        }
    }

    private void clearPageWallpaper(int page) {
        if (isWorkspaceLocked()) return;
        boolean cleared = workspacePreferences().edit()
            .remove("wallpaper_page_" + page).commit();
        if (!cleared) {
            showMessage(isIndonesian() ? "Wallpaper halaman gagal dihapus." : "Could not clear page wallpaper.");
            return;
        }
        render();
    }

    private void requestPageWallpaper(int page, View target) {
        String saved = workspacePreferences()
            .getString("wallpaper_page_" + page, null);
        if (saved == null || saved.trim().isEmpty()) return;
        String tag = "qrierr-page-wallpaper:" + page + ":" + saved;
        target.setTag(tag);
        final int opacity = Math.max(0, Math.min(100, prefs.wallpaperDimOpacity()));
        wallpaperExecutor.execute(() -> {
            Drawable drawable = null;
            try { drawable = decodeWallpaperPreview(android.net.Uri.parse(saved)); }
            catch (Exception error) { android.util.Log.w("QRierrM", "Could not load page wallpaper.", error); }
            final Drawable result = drawable;
            gestureHandler.post(() -> {
                if (isFinishing() || !tag.equals(target.getTag()) || result == null) return;
                result.setAlpha(Math.max(0, Math.min(255, 255 * (100 - opacity) / 100)));
                target.setBackground(result);
            });
        });
    }

    private void savePageWallpaper(int page, android.net.Uri uri, int grantedFlags) {
        if (isWorkspaceLocked()) return;
        wallpaperExecutor.execute(() -> {
            android.net.Uri persistent = null;
            Exception failure = null;
            try { persistent = ensurePersistentWallpaperUri(uri, grantedFlags); }
            catch (Exception error) { failure = error; }
            final android.net.Uri ready = persistent;
            final Exception error = failure;
            gestureHandler.post(() -> {
                if (isFinishing()) return;
                if (error != null || ready == null) {
                    showMessage(isIndonesian() ? "Wallpaper halaman gagal disimpan." : "Could not save page wallpaper.");
                    return;
                }
                boolean saved = workspacePreferences().edit()
                    .putString("wallpaper_page_" + page, ready.toString()).commit();
                if (!saved) {
                    showMessage(isIndonesian() ? "Wallpaper halaman gagal disimpan." : "Could not save page wallpaper.");
                    return;
                }
                render();
                showMessage(isIndonesian() ? "Wallpaper halaman diterapkan." : "Page wallpaper applied.");
            });
        });
    }

    private boolean isWorkspaceLocked() {
        return workspacePreferences().getBoolean("workspace_locked", false);
    }

    private void toggleWorkspaceLock() {
        boolean locked = !isWorkspaceLocked();
        boolean saved = workspacePreferences().edit()
            .putBoolean("workspace_locked", locked).commit();
        if (!saved) {
            showMessage(isIndonesian() ? "Status kunci Home gagal disimpan." : "Could not save Home screen lock.");
            return;
        }
        showSettings();
        showMessage(locked
            ? (isIndonesian() ? "Home Screen dikunci." : "Home Screen locked.")
            : (isIndonesian() ? "Home Screen dibuka." : "Home Screen unlocked."));
    }

    private String workspaceGestureAction(String key, String fallback) {
        // Swipe-up navigation is unavailable in Simple Mode regardless of saved gestures.
        if ("gesture_swipe_up".equals(key))
            return LauncherPrefs.COMPLETE.equals(prefs.mode()) ? "drawer" : "none";
        if ("gesture_long_press".equals(key)) return "options";
        return fallback;
    }

    private void runWorkspaceGestureAction(String action, int textColor) {
        if ("drawer".equals(action)) showAppDrawer(textColor);
        else if ("settings".equals(action)) showSettings();
        else if ("options".equals(action)) showWorkspaceOptions();
    }

    private void showWorkspacePageTransitionPicker() {
        String[] values = new String[]{"none", "fade", "zoom"};
        String[] labels = isIndonesian()
            ? new String[]{"Tanpa efek", "Fade", "Zoom"}
            : new String[]{"No effect", "Fade", "Zoom"};
        android.content.SharedPreferences store = workspacePreferences();
        String current = store.getString("page_transition", "none");
        int selected = 0;
        for (int i = 0; i < values.length; i++) if (values[i].equals(current)) selected = i;
        new AnimatedAlertDialogBuilder().setTitle(isIndonesian() ? "Transisi Halaman Home" : "Home Page Transition")
            .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                store.edit().putString("page_transition", values[which]).apply();
                dialog.dismiss();
                render();
            }).setNegativeButton(isIndonesian() ? "Tutup" : "Close", null).show();
    }

    private void showWorkspaceGestureSettings() {
        String[] gestures = isIndonesian()
            ? new String[]{"Geser ke atas", "Geser ke bawah", "Ketuk dua kali", "Tekan lama"}
            : new String[]{"Swipe up", "Swipe down", "Double tap", "Long press"};
        String[] keys = new String[]{"gesture_swipe_up", "gesture_swipe_down", "gesture_double_tap", "gesture_long_press"};
        showWorkspaceGestureRow(gestures, keys, 0);
    }

    private void showWorkspaceGestureRow(String[] gestures, String[] keys, int index) {
        if (index >= gestures.length) return;
        android.content.SharedPreferences store = workspacePreferences();
        String[] values = new String[]{"none", "drawer", "settings", "options"};
        String[] labels = isIndonesian()
            ? new String[]{"Tidak ada", "Buka App Drawer", "Buka Pengaturan", "Opsi Home Screen"}
            : new String[]{"None", "Open App Drawer", "Open Settings", "Home Screen Options"};
        String fallback = index == 0 ? "drawer" : index == 3 ? "options" : "none";
        String current = store.getString(keys[index], fallback);
        int selected = 0;
        for (int i = 0; i < values.length; i++) if (values[i].equals(current)) selected = i;
        new AnimatedAlertDialogBuilder().setTitle(gestures[index])
            .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                store.edit().putString(keys[index], values[which]).commit();
                dialog.dismiss();
                showWorkspaceGestureRow(gestures, keys, index + 1);
            })
            .setNegativeButton(isIndonesian() ? "Selesai" : "Done", null)
            .show();
    }

    private void showWorkspaceOptions() {
        if (isWorkspaceLocked()) {
            showMessage(isIndonesian() ? "Home Screen terkunci. Buka kunci melalui Pengaturan." :
                "Home Screen is locked. Unlock it from Settings.");
            return;
        }
        int baseSurface = prefs.uiBackgroundColor();
        int surface = Color.argb(uiBackgroundAlpha(), Color.red(baseSurface),
            Color.green(baseSurface), Color.blue(baseSurface));
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(40, 34, 29);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawable outline = round(surface, 22);
        outline.setStroke(uiOutlineStroke(), ACCENT);
        outline.setStroke(uiOutlineStroke(), uiColorInt());
        panel.setBackground(outline);
        TextView title = label(isIndonesian() ? "Opsi Home Screen" : "Home Screen Options", 18, true, uiColorInt());
        title.setPadding(0, 0, 0, dp(10));
        panel.addView(title);
        final AlertDialog[] dialogHolder = new AlertDialog[1];
        addWorkspaceAction(panel, isIndonesian() ? "＋  Tambah Widget" : "＋  Add Widget", ink, ACCENT, () -> {
            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
            pickAndroidWidget();
        });
        addWorkspaceAction(panel, isIndonesian() ? "▦  Tambah Aplikasi" : "▦  Add Apps", ink, ACCENT, () -> {
            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
            showAddAppPicker();
        });
        if (LauncherPrefs.COMPLETE.equals(prefs.mode())) {
            addWorkspaceAction(panel, isIndonesian() ? "▤  Pengelola Halaman" : "▤  Page Manager", ink, ACCENT, () -> {
                if (dialogHolder[0] != null) dialogHolder[0].dismiss();
                showWorkspacePageManager();
            });
        }
        AlertDialog dialog = new AnimatedAlertDialogBuilder().setView(panel).create();
        dialogHolder[0] = dialog;
        dialog.setOnShowListener(d -> {
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - dp(32), dp(420)), ViewGroup.LayoutParams.WRAP_CONTENT);
                dialog.getWindow().setGravity(Gravity.BOTTOM);
            }
        });
        dialog.show();
        enableOutsideTapDismiss(dialog);
    }

    private void openClockApp() {
        Intent showAlarms = new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS);
        showAlarms.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            if (showAlarms.resolveActivity(getPackageManager()) != null) {
                startActivity(showAlarms);
                return;
            }
        } catch (Exception ignored) { }
        Intent setAlarm = new Intent(android.provider.AlarmClock.ACTION_SET_ALARM);
        try {
            if (setAlarm.resolveActivity(getPackageManager()) != null) {
                startActivity(setAlarm);
                return;
            }
        } catch (Exception ignored) { }
        showMessage(isIndonesian() ? "Aplikasi Jam tidak ditemukan." : "No Clock app is available.");
    }

    private void showAddAppPicker() {
        loadApps();
        final java.util.List<Object> entries = new java.util.ArrayList<>();
        java.util.List<String> groups = new java.util.ArrayList<>(prefs.folderNames());
        java.util.Collections.sort(groups, String.CASE_INSENSITIVE_ORDER);
        entries.addAll(groups);
        for (ResolveInfo app : visibleApps) if (app != null && app.activityInfo != null) entries.add(app);
        if (entries.isEmpty()) {
            showMessage(isIndonesian() ? "Tidak ada aplikasi atau grup yang tersedia." : "No apps or groups are available.");
            return;
        }
        int surface = prefs.uiBackgroundColor();
        int resolvedInk = prefs.isDark() ? Color.WHITE : Color.rgb(40, 34, 29);
        try { resolvedInk = Color.parseColor(prefs.uiColor()); } catch (Exception ignored) { }
        final int ink = resolvedInk;
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable panelBg = round(surface, 18);
        panelBg.setStroke(uiOutlineStroke(), uiColorInt());
        panel.setBackground(panelBg);
        panel.addView(label(isIndonesian() ? "Tambah Apps ke Home" : "Add Apps to Home", 18, true, ink));
        LinearLayout colors = new LinearLayout(this);
        colors.setGravity(Gravity.CENTER_VERTICAL);
        TextView uiColor = label("UI Color", 12, true, Color.WHITE);
        uiColor.setGravity(Gravity.CENTER); uiColor.setPadding(dp(12), dp(8), dp(12), dp(8)); uiColor.setBackground(round(uiColorInt(), 10));
        TextView bgColor = label("UI BG Color", 12, true, ink);
        bgColor.setGravity(Gravity.CENTER); bgColor.setPadding(dp(12), dp(8), dp(12), dp(8)); bgColor.setBackground(round(surface, 10));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f); cp.topMargin=dp(8); cp.rightMargin=dp(5); colors.addView(uiColor,cp);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, -2, 1f); bp.topMargin=dp(8); bp.leftMargin=dp(5); colors.addView(bgColor,bp);
        panel.addView(colors);
        GridView grid = new GridView(this);
        grid.setNumColumns(4); grid.setHorizontalSpacing(dp(7)); grid.setVerticalSpacing(dp(7));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH); grid.setSelector(android.R.color.transparent);
        grid.setPadding(0,dp(10),0,0);
        grid.setAdapter(new BaseAdapter() {
            @Override public int getCount(){return entries.size();}
            @Override public Object getItem(int p){return entries.get(p);}
            @Override public long getItemId(int p){return p;}
            @Override public View getView(int p,View recycled,ViewGroup parent){
                Object item=entries.get(p);
                LinearLayout tile=new LinearLayout(MainActivity.this); tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER); tile.setPadding(dp(4),dp(8),dp(4),dp(8));
                GradientDrawable tileBackground = round(Color.argb(uiBackgroundAlpha(),
                    Color.red(surface), Color.green(surface), Color.blue(surface)), 12);
                tileBackground.setStroke(uiOutlineStroke(), uiColorInt());
                tile.setBackground(tileBackground);
                if(item instanceof String){
                    tile.setGravity(Gravity.CENTER_VERTICAL);
                    tile.setOrientation(LinearLayout.HORIZONTAL);
                    TextView icon = label("▦", 30, true, ACCENT);
                    icon.setGravity(Gravity.CENTER);
                    tile.addView(icon,new LinearLayout.LayoutParams(dp(42),dp(42)));
                    TextView name=label((String)item,10,true,ink); name.setGravity(Gravity.CENTER_VERTICAL);
                    name.setMaxLines(2);
                    LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0,-2,1f);
                    nameLp.leftMargin = dp(6);
                    tile.addView(name,nameLp);
                }else{
                    ResolveInfo app=(ResolveInfo)item;
                    tile.addView(appIcon(app,42),new LinearLayout.LayoutParams(dp(48),dp(48)));
                    TextView name=label(appLabel(app),10,false,ink); name.setGravity(Gravity.CENTER); name.setMaxLines(2);
                    tile.addView(name,new LinearLayout.LayoutParams(-1,-2));
                }
                return tile;
            }
        });
        panel.addView(grid,new LinearLayout.LayoutParams(-1,dp(390)));
        AlertDialog dialog=new AnimatedAlertDialogBuilder().setView(panel).create();
        dialog.setOnDismissListener(d -> endWorkspaceSelectionOverlay());
        beginWorkspaceSelectionOverlay();
        uiColor.setOnClickListener(v->chooseUiColorFromSettings());
        bgColor.setOnClickListener(v->chooseUiBackgroundColorFromSettings());
        grid.setOnItemClickListener((parent,view,position,id)->{
            Object item=entries.get(position);
            if(item instanceof String) {
                String groupName = (String)item;
                // The group picker replaces the app picker; do not leave the parent
                // selection dialog visible behind it.
                dialog.dismiss();
                showAddGroupContents(groupName);
            } else {
                String packageName = ((ResolveInfo)item).activityInfo.packageName;
                // Close the picker before rendering the updated Home hierarchy.
                dialog.dismiss();
                addPackageToHome(packageName);
            }
        });
        dialog.show();
        if(dialog.getWindow()!=null){
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            android.view.WindowManager.LayoutParams selectionWindow = dialog.getWindow().getAttributes();
            selectionWindow.dimAmount = 0.78f;
            dialog.getWindow().setAttributes(selectionWindow);
            dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels-dp(28),dp(460)),
                Math.min(getResources().getDisplayMetrics().heightPixels-dp(80),dp(560)));
        }
        enableOutsideTapDismiss(dialog);
    }

    private void showAddGroupContents(String folder) {
        java.util.Set<String> members = prefs.packagesInFolder(folder);
        java.util.List<ResolveInfo> choices = new java.util.ArrayList<>();
        for (ResolveInfo app : apps) if (app != null && app.activityInfo != null
                && members.contains(app.activityInfo.packageName)
                && !prefs.isHidden(app.activityInfo.packageName)) choices.add(app);
        java.util.Collections.sort(choices, (a, b) -> appLabel(a).compareToIgnoreCase(appLabel(b)));
        if (choices.isEmpty()) {
            showMessage(isIndonesian() ? "Grup ini tidak memiliki aplikasi yang tersedia." :
                "This group has no available apps.");
            return;
        }
        GridView grid = new GridView(this);
        grid.setNumColumns(4);
        grid.setHorizontalSpacing(dp(7));
        grid.setVerticalSpacing(dp(7));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setSelector(android.R.color.transparent);
        grid.setPadding(dp(10), dp(10), dp(10), dp(10));
        grid.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return choices.size(); }
            @Override public Object getItem(int position) { return choices.get(position); }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                ResolveInfo app = choices.get(position);
                LinearLayout tile = new LinearLayout(MainActivity.this);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER);
                tile.setPadding(dp(4), dp(7), dp(4), dp(7));
                tile.setBackground(round(prefs.uiBackgroundColor(), 12));
                tile.addView(appIcon(app, 42), new LinearLayout.LayoutParams(dp(48), dp(48)));
                TextView name = label(appLabel(app), 10, false, foreground);
                name.setGravity(Gravity.CENTER);
                name.setMaxLines(2);
                tile.addView(name, new LinearLayout.LayoutParams(-1, -2));
                return tile;
            }
        });
        AlertDialog dialog = new AnimatedAlertDialogBuilder().setTitle(folder).setView(grid).create();
        dialog.setOnDismissListener(d -> endWorkspaceSelectionOverlay());
        beginWorkspaceSelectionOverlay();
        grid.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < choices.size()) {
                String packageName = choices.get(position).activityInfo.packageName;
                dialog.dismiss();
                addPackageToHome(packageName);
            }
        });
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            android.view.WindowManager.LayoutParams widgetPickerWindow = dialog.getWindow().getAttributes();
            widgetPickerWindow.dimAmount = 0.78f;
            dialog.getWindow().setAttributes(widgetPickerWindow);
            dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - dp(28), dp(460)),
                Math.min(getResources().getDisplayMetrics().heightPixels - dp(100), dp(520)));
        }
        enableOutsideTapDismiss(dialog);
    }

    private void addWorkspaceAction(LinearLayout parent, String title, int ink, int muted, Runnable action) {
        TextView item = label(title, 15, true, ink);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(14), dp(13), dp(14), dp(13));
        int base = prefs.uiBackgroundColor();
        GradientDrawable border = round(Color.argb(uiBackgroundAlpha(),
            Color.red(base), Color.green(base), Color.blue(base)), 14);
        border.setStroke(uiOutlineStroke(), uiColorInt());
        item.setBackground(border);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(6);
        parent.addView(item, lp);
        item.setOnClickListener(v -> {
            action.run();
        });
    }

    private void handleSelectedWallpaper(android.net.Uri selectedUri, int grantedFlags,
            boolean landscape, boolean lockScreen) {
        // Keep the Wallpaper Manager untouched while the selected source is made persistent.
        // A modal loading dialog followed immediately by a second editor dialog caused
        // repeated window transitions and visible flashes over the manager.
        wallpaperExecutor.execute(() -> {
            android.net.Uri preparedUri = selectedUri;
            Exception failure = null;
            try {
                if (lockScreen && Build.VERSION.SDK_INT < 24)
                    throw new UnsupportedOperationException("Lock-screen wallpaper requires Android 7.0 or newer.");
                // ACTION_PICK gallery providers commonly grant temporary read access rather
                // than a persistable flag. Copy the selected image when persistence is denied.
                preparedUri = ensurePersistentWallpaperUri(selectedUri, grantedFlags);
            } catch (Exception error) {
                failure = error;
            }
            final android.net.Uri readyUri = preparedUri;
            final Exception result = failure;
            gestureHandler.post(() -> {
                if (isFinishing()) return;
                if (result != null) {
                    android.util.Log.w("QRierrM", "Could not prepare selected wallpaper.", result);
                    boolean returnToSettings = wallpaperPickerFromSettings;
                    wallpaperPickerFromSettings = false;
                    preserveSettingsOnNextResume = false;
                    if (returnToSettings) {
                        showingSettings = true;
                        showingAppManager = false;
                        settingsSubpage = "wallpaper";
                    }
                    showMessage("Could not apply wallpaper: " + result.getMessage());
                    return;
                }
                if (landscape) {
                    showWallpaperPositionPicker(readyUri, true, false);
                } else if (lockScreen) {
                    showWallpaperPositionPicker(readyUri, false, true);
                } else {
                    showWallpaperPositionPicker(readyUri, false, false);
                }
            });
        });
    }

    private android.net.Uri ensurePersistentWallpaperUri(android.net.Uri uri, int grantedFlags) throws java.io.IOException {
        try {
            getContentResolver().takePersistableUriPermission(uri, grantedFlags);
            return uri;
        } catch (SecurityException | IllegalArgumentException ignored) {
            // Older Gallery providers grant temporary access only; copy the image into app-private storage.
        }
        File directory = new File(getFilesDir(), "wallpapers");
        if (!directory.exists() && !directory.mkdirs()) throw new java.io.IOException("Could not create wallpaper storage.");
        String extension = ".img";
        String mime = getContentResolver().getType(uri);
        if ("image/png".equals(mime)) extension = ".png";
        else if ("image/jpeg".equals(mime)) extension = ".jpg";
        else if ("image/webp".equals(mime)) extension = ".webp";
        else if ("image/svg+xml".equals(mime)) extension = ".svg";
        File destination = new File(directory, "wallpaper-" + System.currentTimeMillis() + extension);
        try (java.io.InputStream input = getContentResolver().openInputStream(uri);
             java.io.OutputStream output = new java.io.FileOutputStream(destination)) {
            if (input == null) throw new java.io.IOException("Could not read the selected wallpaper.");
            byte[] buffer = new byte[32 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        } catch (Exception error) {
            destination.delete();
            if (error instanceof java.io.IOException) throw (java.io.IOException) error;
            throw new java.io.IOException("Could not save the selected wallpaper.", error);
        }
        return android.net.Uri.fromFile(destination);
    }

    private Intent wallpaperGalleryIntent() {
        // Match the icon-border image selection flow: show Android's image-source
        // chooser rather than launching a vendor Gallery app directly.
        Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
        pick.setType("image/*");
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return Intent.createChooser(pick,
            isIndonesian() ? "Pilih wallpaper dari Galeri" : "Choose wallpaper from Gallery");
    }

    private boolean isWallpaperManagerVisible() {
        return showingSettings && "wallpaper".equals(settingsSubpage);
    }

    private void captureWallpaperManagerScrollPosition() {
        if (wallpaperManagerScrollView == null) return;
        int currentY = Math.max(0, wallpaperManagerScrollView.getScrollY());
        wallpaperManagerScrollY = currentY;
        wallpaperManagerPendingRestoreScrollY = currentY;
    }

    private void restoreWallpaperManagerScrollPosition() {
        final ScrollView target = wallpaperManagerScrollView;
        if (target == null) return;
        final int requestedY = Math.max(0, wallpaperManagerPendingRestoreScrollY);
        target.post(() -> {
            if (target != wallpaperManagerScrollView || !target.isAttachedToWindow()
                    || target.getChildCount() == 0) return;
            int maxY = Math.max(0, target.getChildAt(0).getHeight() - target.getHeight());
            int safeY = Math.min(requestedY, maxY);
            if (target.getScrollY() != safeY) target.scrollTo(0, safeY);
            wallpaperManagerScrollY = safeY;
            wallpaperManagerPendingRestoreScrollY = safeY;
        });
    }

    private void protectWallpaperManagerReturn() {
        captureWallpaperManagerScrollPosition();
        wallpaperManagerReturnProtected = true;
        wallpaperOperationFinished = false;
        preserveSettingsOnNextResume = true;
        wallpaperPickerFromSettings = true;
        if (wallpaperManagerProtectionRelease != null)
            gestureHandler.removeCallbacks(wallpaperManagerProtectionRelease);
        wallpaperManagerProtectionRelease = null;
    }

    private void releaseWallpaperManagerReturnProtectionAfterApply() {
        if (!isWallpaperManagerVisible()) {
            wallpaperManagerReturnProtected = false;
            wallpaperOperationFinished = false;
            preserveSettingsOnNextResume = false;
            wallpaperPickerFromSettings = false;
            wallpaperManagerProtectionRelease = null;
            return;
        }
        // Ignore the delayed HOME handoff from the system wallpaper service, but
        // release the guard after a generous window so an intentional Home action works.
        wallpaperOperationFinished = true;
        wallpaperPickerFromSettings = false;
        preserveSettingsOnNextResume = false;
        if (wallpaperManagerProtectionRelease != null)
            gestureHandler.removeCallbacks(wallpaperManagerProtectionRelease);
        wallpaperManagerProtectionRelease = () -> {
            wallpaperManagerReturnProtected = false;
            wallpaperOperationFinished = false;
            preserveSettingsOnNextResume = false;
            wallpaperPickerFromSettings = false;
            wallpaperManagerProtectionRelease = null;
        };
        gestureHandler.postDelayed(wallpaperManagerProtectionRelease, 8000L);
    }

    private void chooseWorkspaceWallpaper(boolean lockScreen) {
        if (isWallpaperManagerVisible()) captureWallpaperManagerScrollPosition();
        preserveSettingsOnNextResume = true;
        pendingLockWallpaper = lockScreen;
        pendingLandscapeWallpaper = false;
        wallpaperPickerFromSettings = showingSettings;
        Intent pick = wallpaperGalleryIntent();
        try { startActivityForResult(pick, PICK_WALLPAPER_REQUEST); }
        catch (Exception e) {
            preserveSettingsOnNextResume = false;
            pendingLockWallpaper = false;
            wallpaperPickerFromSettings = false;
            wallpaperManagerReturnProtected = false;
            wallpaperOperationFinished = false;
            showMessage("No image picker is available.");
        }
    }

    private void chooseLandscapeWallpaper() {
        if (isWallpaperManagerVisible()) captureWallpaperManagerScrollPosition();
        preserveSettingsOnNextResume = true;
        pendingLockWallpaper = false;
        pendingLandscapeWallpaper = true;
        wallpaperPickerFromSettings = true;
        Intent pick = wallpaperGalleryIntent();
        try { startActivityForResult(pick, PICK_WALLPAPER_REQUEST); }
        catch (Exception e) {
            preserveSettingsOnNextResume = false;
            pendingLandscapeWallpaper = false;
            wallpaperPickerFromSettings = false;
            wallpaperManagerReturnProtected = false;
            wallpaperOperationFinished = false;
            showMessage("No image picker is available.");
        }
    }

    private void renderFull(int textColor, int pageColor) {
        // Complete and Extended modes keep the home surface separate from the app drawer.
        // The drawer is opened by an upward gesture on the available workspace surface.
        workspaceGestureArea = new FrameLayout(this);
        if (workspaceSelectionOverlayDepth > 0) workspaceGestureArea.setVisibility(View.INVISIBLE);
        LinearLayout.LayoutParams gestureParams = new LinearLayout.LayoutParams(-1, 0, 1f);
        gestureParams.topMargin = dp(8);
        root.addView(workspaceGestureArea, gestureParams);
        renderWorkspacePages(workspaceGestureArea, textColor);
        if (widgetHostListening) {
            restoreAndroidWidgets();
            ensureDefaultClockWidget();
        }
        workspaceGestureArea.setOnDragListener((view, event) -> {
            if (event.getAction() == android.view.DragEvent.ACTION_DROP && event.getClipData() != null) {
                String packageName = event.getClipData().getItemAt(0).getText().toString();
                int page = event.getX() >= view.getWidth() * 0.78f ? homePageCount()
                    : event.getX() <= view.getWidth() * 0.22f ? 0 : Math.max(0, homePageCount() - 1);
                addPackageToHomeAtPage(packageName, page);
                return true;
            }
            return true;
        });
        final float[] touchStartY = new float[1];
        final float[] touchStartX = new float[1];
        final boolean[] drawerOpened = {false};
        final android.view.GestureDetector workspaceGestures =
            new android.view.GestureDetector(this, new android.view.GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(android.view.MotionEvent event) { return true; }
                @Override public boolean onDoubleTap(android.view.MotionEvent event) {
                    String action = workspaceGestureAction("gesture_double_tap", "none");
                    if ("none".equals(action)) return false;
                    runWorkspaceGestureAction(action, textColor);
                    return true;
                }
                @Override public void onLongPress(android.view.MotionEvent event) {
                    if (drawerOpened[0] || widgetResizeOverlay != null
                            || isTouchOnWidgetScreen(event.getRawX(), event.getRawY())) return;
                    runWorkspaceGestureAction(workspaceGestureAction("gesture_long_press", "options"), textColor);
                }
            });
        workspaceGestureArea.setOnTouchListener((view, event) -> {
            workspaceGestures.onTouchEvent(event);
            if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                touchStartY[0] = event.getY();
                touchStartX[0] = event.getX();
                drawerOpened[0] = false;
                return true;
            }
            if (workspaceEditMode) return true;
            if ((event.getAction() == android.view.MotionEvent.ACTION_MOVE
                    || event.getAction() == android.view.MotionEvent.ACTION_UP) && !drawerOpened[0]
                    && Math.abs(touchStartY[0] - event.getY()) > dp(28)
                    && Math.abs(touchStartY[0] - event.getY())
                        > Math.abs(touchStartX[0] - event.getX()) * 1.30f) {
                String key = touchStartY[0] - event.getY() > 0 ? "gesture_swipe_up" : "gesture_swipe_down";
                String fallback = "gesture_swipe_up".equals(key) ? "drawer" : "none";
                String action = workspaceGestureAction(key, fallback);
                if (!"none".equals(action)) {
                    drawerOpened[0] = true;
                    runWorkspaceGestureAction(action, textColor);
                    return true;
                }
            }
            return true;
        });
    }

    private void dialogSafeRefreshDrawer(String query, int textColor, LinearLayout drawer) {
        // Rebuild the list host in-place while retaining the current query.
        View oldHost = null;
        for (int i = 0; i < drawer.getChildCount(); i++) {
            View child = drawer.getChildAt(i);
            if (child instanceof FrameLayout) { oldHost = child; break; }
        }
        if (!(oldHost instanceof FrameLayout)) return;
        FrameLayout host = (FrameLayout) oldHost;
        host.removeAllViews();
        View list;
        if ("list".equals(prefs.presentation())) {
            ListView view = new ListView(this);
            view.setDivider(new ColorDrawable(Color.TRANSPARENT));
            view.setDividerHeight(dp(1));
            appAdapter = new AppAdapter(false, textColor);
            view.setScrollingCacheEnabled(true);
            view.setSmoothScrollbarEnabled(true);
            view.setVerticalScrollBarEnabled(true);
            view.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
            view.setFriction(android.view.ViewConfiguration.getScrollFriction() * 0.62f);
            view.setAdapter(appAdapter);
            list = view;
        } else {
            GridView view = new GridView(this);
            view.setNumColumns(4);
            view.setVerticalSpacing(dp(10));
            view.setHorizontalSpacing(dp(6));
            view.setSelector(android.R.color.transparent);
            appAdapter = new AppAdapter(true, textColor);
            view.setScrollingCacheEnabled(true);
            view.setSmoothScrollbarEnabled(true);
            view.setFriction(android.view.ViewConfiguration.getScrollFriction() * 0.9f);
            view.setVerticalScrollBarEnabled(true);
            view.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
            view.setAdapter(appAdapter);
            list = view;
        }
        host.addView(list, new FrameLayout.LayoutParams(-1, -1));
        filterApps(query);
        for (int i = 0; i < drawer.getChildCount(); i++) {
            View child = drawer.getChildAt(i);
            if (child instanceof LinearLayout && ((LinearLayout) child).getChildCount() >= 2) {
                View first = ((LinearLayout) child).getChildAt(0);
                if (first instanceof TextView) ((TextView) first).setText("list".equals(prefs.presentation()) ? "☷  List" : "▦  Grid");
            }
        }
    }

    private int workspaceCellHeightDp() {
        return workspaceCellHeightDp(workspaceGridRows());
    }

    private int workspaceCellHeightDp(int rows) {
        float density = Math.max(0.5f, getResources().getDisplayMetrics().density);
        int viewportHeight = workspaceGestureArea != null && workspaceGestureArea.getHeight() > 0
            ? workspaceGestureArea.getHeight()
            : workspacePagerView != null && workspacePagerView.getHeight() > 0
                ? workspacePagerView.getHeight() + dp(34)
                : getResources().getDisplayMetrics().heightPixels;
        int availablePx = viewportHeight - dp(34 + 8 + 20);
        if (availablePx <= 0) {
            int screenHeightDp = Math.round(getResources().getDisplayMetrics().heightPixels / density);
            return Math.max(36, (screenHeightDp - 220) / Math.max(1, rows));
        }
        return Math.max(36, Math.round((availablePx / density) / Math.max(1, rows)));
    }

    private int workspaceGridCellWidthPx(int page) {
        return Math.max(dp(1), launcherPageWidthPx() / Math.max(1, workspaceGridColumns(page)));
    }

    private int workspaceGridCellHeightPx(int rows) {
        int top = dp(8);
        int bottomInset = dp(20);
        int height = widgetContainer != null && widgetContainer.getHeight() > 0
            ? widgetContainer.getHeight()
            : workspacePagerView != null && workspacePagerView.getHeight() > 0
                ? workspacePagerView.getHeight() : getResources().getDisplayMetrics().heightPixels;
        int usable = Math.max(dp(1), height - top - bottomInset);
        return Math.max(dp(1), usable / Math.max(1, rows));
    }

    private int workspaceGridTopPx() { return dp(8); }

    private int workspaceGridBottomPx() {
        int height = widgetContainer != null && widgetContainer.getHeight() > 0
            ? widgetContainer.getHeight()
            : workspacePagerView != null && workspacePagerView.getHeight() > 0
                ? workspacePagerView.getHeight() : getResources().getDisplayMetrics().heightPixels;
        return Math.max(workspaceGridTopPx(), height - dp(20));
    }

    private int snapWidgetWidthPx(int width, int page) {
        int cell = workspaceGridCellWidthPx(page);
        int pageWidth = launcherPageWidthPx();
        int minimum = Math.min(pageWidth, Math.max(dp(140), cell));
        int snapped = Math.round(Math.max(minimum, width) / (float) cell) * cell;
        return Math.max(minimum, Math.min(pageWidth, snapped));
    }

    private int snapWidgetHeightPx(int height, int rows) {
        int cell = workspaceGridCellHeightPx(rows);
        int available = Math.max(cell, workspaceGridBottomPx() - workspaceGridTopPx());
        int minimum = Math.min(available, Math.max(dp(100), cell));
        int snapped = Math.round(Math.max(minimum, height) / (float) cell) * cell;
        return Math.max(minimum, Math.min(available, snapped));
    }

    private int snapWidgetLeftPx(int left, int page, int width) {
        int pageWidth = launcherPageWidthPx();
        int pageLeft = Math.max(0, page) * pageWidth;
        int cell = workspaceGridCellWidthPx(page);
        int maxLocal = Math.max(0, pageWidth - width);
        int local = Math.max(0, Math.min(maxLocal, left - pageLeft));
        int snapped = Math.round(local / (float) cell) * cell;
        return pageLeft + Math.max(0, Math.min(maxLocal, snapped));
    }

    private int snapWidgetTopPx(int top, int rows, int height) {
        int gridTop = workspaceGridTopPx();
        int maxTop = Math.max(gridTop, workspaceGridBottomPx() - height);
        int cell = workspaceGridCellHeightPx(rows);
        int local = Math.max(0, top - gridTop);
        int snapped = gridTop + Math.round(local / (float) cell) * cell;
        return Math.max(gridTop, Math.min(maxTop, snapped));
    }

    private int homeDropSlot(float x, float y, View overlay) {
        int page = currentWorkspacePage();
        int columns = workspaceGridColumns(page);
        int rows = workspaceGridRows(page);
        int[] overlayLocation = new int[2];
        int[] workspaceLocation = new int[2];
        overlay.getLocationOnScreen(overlayLocation);
        int workspaceLeft = 0;
        int workspaceTop = dp(32);
        int workspaceWidth = launcherPageWidthPx();
        if (workspaceGestureArea != null && workspaceGestureArea.getWidth() > 0) {
            workspaceGestureArea.getLocationOnScreen(workspaceLocation);
            workspaceLeft = workspaceLocation[0] - overlayLocation[0];
            workspaceTop = workspaceLocation[1] - overlayLocation[1];
            workspaceWidth = Math.max(1, Math.min(workspaceWidth, workspaceGestureArea.getWidth()));
        }
        float localX = x - workspaceLeft;
        float localY = y - workspaceTop;
        int cellWidth = Math.max(1, workspaceWidth / columns);
        int cellHeightDp = workspaceCellHeightDp(rows);
        int column = Math.max(0, Math.min(columns - 1, (int)(localX / cellWidth)));
        int row = Math.max(0, Math.min(rows - 1, (int)(localY / dp(cellHeightDp))));
        return row * columns + column;
    }

    private boolean isDockDropTarget(float x, float y, View overlay) {
        String position = prefs.dockPosition();
        if ("left".equals(position))
            return x <= dp(sideDockWidthDp() + 12);
        if ("right".equals(position))
            return x >= overlay.getWidth() - dp(sideDockWidthDp() + 12);
        return y >= overlay.getHeight() - dp(116);
    }

    private void showAppDrawer(int textColor) {
        filterApps("");
        LinearLayout drawer = new LinearLayout(this);
        drawer.setOrientation(LinearLayout.VERTICAL);
        int statusInset = 0;
        int navigationInset = 0;
        if (Build.VERSION.SDK_INT >= 23) {
            android.view.WindowInsets insets = getWindow().getDecorView().getRootWindowInsets();
            if (insets != null) {
                statusInset = insets.getSystemWindowInsetTop();
                navigationInset = insets.getSystemWindowInsetBottom();
            }
        }
        int drawerLeftInset = "left".equals(prefs.dockPosition()) ? sideDockWidthDp() + 18 : 16;
        int drawerRightInset = "right".equals(prefs.dockPosition()) ? sideDockWidthDp() + 18 : 16;
        drawer.setPadding(dp(drawerLeftInset), Math.max(dp(8), statusInset),
            dp(drawerRightInset), dp(8) + navigationInset);
        int drawerSurface = prefs.uiBackgroundColor();
        drawer.setBackgroundColor(Color.rgb(Color.red(drawerSurface),
            Color.green(drawerSurface), Color.blue(drawerSurface)));
        TextView heading = label(isIndonesian() ? "Aplikasi" : "Applications", 20, true, textColor);
        drawer.addView(heading);
        LinearLayout searchPanel = new LinearLayout(this);
        searchPanel.setOrientation(LinearLayout.VERTICAL);
        searchPanel.setPadding(dp(8), dp(5), dp(8), dp(5));
        int searchColor = prefs.uiBackgroundColor();
        GradientDrawable searchOutline = round(Color.argb(uiBackgroundAlpha(),
            Color.red(searchColor), Color.green(searchColor), Color.blue(searchColor)), 14);
        searchOutline.setStroke(uiOutlineStroke(), ACCENT);
        searchPanel.setBackground(searchOutline);
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView searchIcon = label("🔍", 17, true, ACCENT);
        searchIcon.setGravity(Gravity.CENTER);
        searchRow.addView(searchIcon, new LinearLayout.LayoutParams(dp(34), dp(38)));
        EditText search = new SearchEditText(this);
        searchField = search;
        search.setSingleLine(true);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((view, actionId, event) -> {
            boolean enter = event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER;
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                    || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE || enter) {
                android.view.inputmethod.InputMethodManager keyboard =
                    (android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
                if (keyboard != null) keyboard.hideSoftInputFromWindow(view.getWindowToken(), 0);
                view.clearFocus();
                return true;
            }
            return false;
        });
        search.setTextSize(14);
        search.setTextColor(textColor);
        search.setHint(isIndonesian() ? "Cari aplikasi" : "Search applications");
        search.setBackgroundColor(Color.TRANSPARENT);
        searchRow.addView(search, new LinearLayout.LayoutParams(0, dp(40), 1f));
        searchPanel.addView(searchRow);
        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        TextView layoutToggle = label("list".equals(prefs.presentation()) ? "☷  List" : "▦  Grid", 12, true, textColor);
        TextView sortToggle = label(sortDisplayLabel(), 12, true, textColor);
        TextView hiddenToggle = label("◉", 16, true, Color.WHITE);
        hiddenToggle.setMinWidth(dp(44));
        hiddenToggle.setMinHeight(dp(44));
        drawerSortToggle = sortToggle;
        layoutToggle.setPadding(dp(10), dp(7), dp(10), dp(7));
        sortToggle.setPadding(dp(10), dp(7), dp(10), dp(7));
        hiddenToggle.setPadding(dp(10), dp(7), dp(10), dp(7));
        hiddenToggle.setContentDescription(isIndonesian()
            ? "Sembunyikan aplikasi: dua ketukan untuk melihat, tiga ketukan untuk menyembunyikan semua"
            : "Hide apps: double tap to reveal, triple tap to hide all");
        for (TextView control : new TextView[]{layoutToggle, sortToggle, hiddenToggle}) {
            GradientDrawable controlBackground = (GradientDrawable) uiSurfaceDrawable(14);
            controlBackground.setStroke(uiOutlineStroke(), ACCENT);
            control.setBackground(controlBackground);
        }
        controls.addView(layoutToggle);
        controls.addView(sortToggle);
        controls.addView(hiddenToggle);
        for (TextView control : new TextView[]{layoutToggle, sortToggle, hiddenToggle}) {
            control.setMinHeight(dp(44));
            control.setGravity(Gravity.CENTER);
        }
        LinearLayout.LayoutParams controlsParams = new LinearLayout.LayoutParams(-1, -2);
        if ("top".equals(prefs.appControlsPosition())) drawer.addView(controls, controlsParams);
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1, -2);
        searchParams.topMargin = dp(8);
        if ("top".equals(prefs.searchPosition())) drawer.addView(searchPanel, searchParams);
        layoutToggle.setOnClickListener(v -> {
            prefs.setPresentation("grid".equals(prefs.presentation()) ? "list" : "grid");
            layoutToggle.setText("list".equals(prefs.presentation()) ? "☷  List" : "▦  Grid");
            dialogSafeRefreshDrawer(search.getText().toString(), textColor, drawer);
        });
        sortToggle.setOnClickListener(v -> showSortDialog(sortToggle));
        hiddenToggle.setOnClickListener(v -> handleHiddenControlTap());
        FrameLayout listHost = new FrameLayout(this);
        listHost.setFocusable(false);
        listHost.setClipToPadding(false);
        listHost.setClipChildren(false);
        LinearLayout.LayoutParams hostParams = new LinearLayout.LayoutParams(-1, 0, 1f);
        hostParams.height = 0;
        hostParams.topMargin = dp(8);
        drawer.addView(listHost, hostParams);
        View appList;
        if ("list".equals(prefs.presentation())) {
            ListView list = new ListView(this);
            list.setDivider(new ColorDrawable(Color.TRANSPARENT));
            list.setDividerHeight(dp(1));
            list.setCacheColorHint(Color.TRANSPARENT);
            list.setScrollingCacheEnabled(true);
            list.setSmoothScrollbarEnabled(true);
            list.setFriction(android.view.ViewConfiguration.getScrollFriction() * 0.9f);
            list.setVerticalScrollBarEnabled(true);
            list.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
            appAdapter = new AppAdapter(false, textColor);
            list.setAdapter(appAdapter);
            appList = list;
        } else {
            GridView grid = new GridView(this);
            grid.setNumColumns(4);
            grid.setVerticalSpacing(dp(10));
            grid.setHorizontalSpacing(dp(6));
            grid.setSelector(android.R.color.transparent);
            grid.setCacheColorHint(Color.TRANSPARENT);
            grid.setScrollingCacheEnabled(true);
            grid.setSmoothScrollbarEnabled(true);
            grid.setFriction(android.view.ViewConfiguration.getScrollFriction() * 0.62f);
            grid.setVerticalScrollBarEnabled(false);
            grid.setOverScrollMode(View.OVER_SCROLL_NEVER);
            appAdapter = new AppAdapter(true, textColor);
            grid.setAdapter(appAdapter);
            appList = grid;
        }
        appList.setFocusable(true);
        appList.setFocusableInTouchMode(false);
        appList.setVerticalScrollBarEnabled(true);
        appList.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        final float[] drawerTouchDown = new float[2];
        final boolean[] drawerDismissSwipe = {false};
        appList.setOnTouchListener((view, event) -> {
            int action = event.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                drawerTouchDown[0] = event.getRawX();
                drawerTouchDown[1] = event.getRawY();
                drawerDismissSwipe[0] = false;
            }
            float dx = event.getRawX() - drawerTouchDown[0];
            float dy = event.getRawY() - drawerTouchDown[1];
            boolean verticalScroll = action == android.view.MotionEvent.ACTION_DOWN
                || (action == android.view.MotionEvent.ACTION_MOVE
                    && Math.abs(dy) >= Math.abs(dx) * 0.85f);
            boolean horizontalExitGesture = action == android.view.MotionEvent.ACTION_MOVE
                    && dx < -dp(8) && Math.abs(dx) > Math.abs(dy) * 1.08f;
            if (horizontalExitGesture) {
                drawerDismissSwipe[0] = true;
                verticalScroll = false;
            }
            android.view.ViewParent parent = view.getParent();
            boolean ownGesture = verticalScroll || drawerDismissSwipe[0];
            while (parent != null) {
                parent.requestDisallowInterceptTouchEvent(ownGesture);
                parent = parent.getParent();
            }
            if (action == android.view.MotionEvent.ACTION_UP && drawerDismissSwipe[0]
                    && dx <= -dp(30) && Math.abs(dx) > Math.abs(dy) * 1.08f) {
                clearSearchState(false);
                closeDrawerAndReturnHomePage();
                return true;
            }
            if (action == android.view.MotionEvent.ACTION_UP
                    || action == android.view.MotionEvent.ACTION_CANCEL) {
                android.view.ViewParent release = view.getParent();
                while (release != null) {
                    release.requestDisallowInterceptTouchEvent(false);
                    release = release.getParent();
                }
                drawerDismissSwipe[0] = false;
            }
            // Once a horizontal exit starts, own the complete gesture. Letting the
            // child GridView/ListView keep dispatching it makes the parent pager feel sticky.
            return drawerDismissSwipe[0];
        });
        listHost.addView(appList, new FrameLayout.LayoutParams(-1, -1));
        if ("bottom".equals(prefs.searchPosition())) drawer.addView(searchPanel, searchParams);
        if ("bottom".equals(prefs.appControlsPosition())) {
            if (!LauncherPrefs.SIMPLE.equals(prefs.mode())) {
                View spacer = new View(this);
                controls.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
                controls.addView(createSettingsGearButton(),
                    new LinearLayout.LayoutParams(dp(44), dp(44)));
            }
            drawer.addView(controls, new LinearLayout.LayoutParams(-1, -2));
        }
        drawerSearchQuery = "";
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                drawerSearchQuery = s.toString();
                filterApps(drawerSearchQuery);
            }
            public void afterTextChanged(Editable e) {}
        });
        // Keep the app drawer inside the launcher activity rather than presenting
        // it as a modal AlertDialog. This preserves the workspace as the real home surface.
        TextView close = label(isIndonesian() ? "Tutup  ×" : "Close  ×", 13, true, ACCENT);
        close.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        close.setPadding(dp(8), dp(8), dp(4), dp(8));
        drawer.addView(close, 0);
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(Color.argb(82, 0, 0, 0));
        if (Build.VERSION.SDK_INT >= 21) overlay.setElevation(dp(1000));
        overlay.setClickable(true);
        overlay.setFocusable(true);
        overlay.setFocusableInTouchMode(true);
        overlay.setOnDragListener((view, event) -> {
            if (event.getAction() == android.view.DragEvent.ACTION_DRAG_STARTED) {
                drawer.setVisibility(View.INVISIBLE);
                overlay.setBackgroundColor(Color.TRANSPARENT);
                return event.getClipDescription() != null;
            }
            if (event.getAction() == android.view.DragEvent.ACTION_DRAG_ENDED && !event.getResult()) {
                drawer.setVisibility(View.VISIBLE);
                overlay.setBackgroundColor(Color.argb(150, 0, 0, 0));
                return true;
            }
            if (event.getAction() == android.view.DragEvent.ACTION_DROP && event.getClipData() != null
                    && event.getClipData().getItemCount() > 0) {
                CharSequence dropped = event.getClipData().getItemAt(0).getText();
                if (dropped != null) {
                    if (isDockDropTarget(event.getX(), event.getY(), overlay)) {
                        addToDock(dropped.toString());
                    } else {
                        int current = Math.max(0, workspacePreferences()
                            .getInt("home_current_page", 0));
                        int page = event.getX() >= overlay.getWidth() * 0.82f
                            ? Math.min(24, current + 1)
                            : event.getX() <= overlay.getWidth() * 0.18f
                                ? Math.max(0, current - 1) : current;
                        int slot = homeDropSlot(event.getX(), event.getY(), overlay);
                        moveHomePackageToSlot(dropped.toString(), page, slot);
                    }
                }
                if (screenRoot != null && drawerOverlay == overlay) {
                    screenRoot.removeView(overlay);
                    drawerOverlay = null;
                    setWorkspaceBehindDrawerVisible(true);
                }
                return true;
            }
            return true;
        });
        overlay.setOnClickListener(v -> {
            if (screenRoot != null && drawerOverlay == overlay) {
                screenRoot.removeView(overlay);
                drawerOverlay = null;
                setWorkspaceBehindDrawerVisible(true);
            }
        });
        drawer.setOnClickListener(v -> { });
        drawer.setOnDragListener((view, event) -> {
            if (event.getAction() == android.view.DragEvent.ACTION_DROP && event.getClipData() != null
                    && event.getClipData().getItemCount() > 0) {
                CharSequence dropped = event.getClipData().getItemAt(0).getText();
                if (dropped != null) {
                    if (event.getY() >= drawer.getHeight() - dp(116)) addToDock(dropped.toString());
                    else {
                        int page = event.getX() >= drawer.getWidth() * 0.78f ? homePageCount()
                            : event.getX() <= drawer.getWidth() * 0.22f ? 0 : Math.max(0, homePageCount() - 1);
                        addPackageToHomeAtPage(dropped.toString(), page);
                    }
                }
                return true;
            }
            return true;
        });
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.BOTTOM);
        overlay.addView(drawer, panelParams);
        close.setOnClickListener(v -> {
            if (screenRoot != null && drawerOverlay == overlay) {
                screenRoot.removeView(overlay);
                drawerOverlay = null;
                setWorkspaceBehindDrawerVisible(true);
            }
        });
        if (drawerOverlay != null) screenRoot.removeView(drawerOverlay);
        drawerOverlay = overlay;
        setWorkspaceBehindDrawerVisible(false);
        screenRoot.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        screenRoot.bringChildToFront(overlay);
    }

    private void loadApps() {
        if (appsLoaded) {
            if (!prefs.sorting().equals(lastAppliedSorting)) {
                sortApps();
                lastAppliedSorting = prefs.sorting();
            }
            rebuildVisibleApps();
            appAdapter = null;
            simplePanel = null;
            return;
        }

        apps.clear();
        visibleApps.clear();
        Intent query = new Intent(Intent.ACTION_MAIN, null);
        query.addCategory(Intent.CATEGORY_LAUNCHER);
        boolean querySucceeded = false;
        try {
            apps.addAll(getPackageManager().queryIntentActivities(query, 0));
            querySucceeded = true;
        } catch (Exception error) {
            android.util.Log.e("QRierrM", "Could not query launchable applications.", error);
            showMessage(isIndonesian() ? "Daftar aplikasi tidak dapat dimuat." : "Could not load the application list.");
        }
        if (querySucceeded) {
            for (int index = apps.size() - 1; index >= 0; index--) {
                ResolveInfo item = apps.get(index);
                if (item == null || item.activityInfo == null || item.activityInfo.packageName == null
                        || item.activityInfo.packageName.trim().isEmpty()) apps.remove(index);
            }
            java.util.Set<String> installedPackages = new java.util.HashSet<>();
            for (ResolveInfo app : apps) installedPackages.add(app.activityInfo.packageName);
            appLabelCache.keySet().retainAll(installedPackages);
            if (!prefs.pruneMissingFolderPackages(installedPackages)) {
                android.util.Log.w("QRierrM", "Could not persist cleanup of stale folder assignments.");
            }
            java.util.Set<String> pinned = homePackages();
            java.util.List<String> order = orderedHomePackages();
            boolean workspaceChanged = pinned.retainAll(installedPackages);
            workspaceChanged |= order.retainAll(installedPackages);
            if (workspaceChanged && !saveWorkspaceState(pinned, order)) {
                android.util.Log.w("QRierrM", "Could not persist cleanup of stale workspace shortcuts.");
            }
            java.util.List<String> dockOrder = orderedDockApps();
            boolean dockChanged = dockOrder.retainAll(installedPackages);
            if (dockChanged && !saveDockApps(dockOrder)) {
                android.util.Log.w("QRierrM", "Could not persist cleanup of stale Dock shortcuts.");
            }
            appsLoaded = true;
        }
        sortApps();
        lastAppliedSorting = prefs.sorting();
        rebuildVisibleApps();
        appAdapter = null;
        simplePanel = null;
    }

    private void rebuildVisibleApps() {
        visibleApps.clear();
        for (ResolveInfo app : apps) {
            if (app == null || app.activityInfo == null) continue;
            String packageName = app.activityInfo.packageName;
            if (!prefs.isHidden(packageName) && prefs.folderFor(packageName).isEmpty()) visibleApps.add(app);
        }
    }

    private void pickAndroidWidget() {
        if (isWorkspaceLocked()) {
            showMessage(isIndonesian() ? "Buka kunci Home Screen untuk menambah widget."
                : "Unlock the Home Screen to add widgets.");
            return;
        }
        pendingHomepackWidgetGeometry = null;
        java.util.List<AppWidgetProviderInfo> installedProviders =
            AppWidgetManager.getInstance(this).getInstalledProviders();
        java.util.List<AppWidgetProviderInfo> providers = installedProviders == null
            ? new java.util.ArrayList<>() : new java.util.ArrayList<>(installedProviders);
        for (java.util.Iterator<AppWidgetProviderInfo> iterator = providers.iterator(); iterator.hasNext();) {
            AppWidgetProviderInfo info = iterator.next();
            if (info == null || info.provider == null) iterator.remove();
        }
        android.content.ComponentName builtInClock = new android.content.ComponentName(
            this, QRierrClockWidgetProvider.class);
        boolean clockListed = false;
        for (AppWidgetProviderInfo info : providers)
            if (builtInClock.equals(info.provider)) { clockListed = true; break; }
        if (!clockListed) {
            AppWidgetProviderInfo clock = new AppWidgetProviderInfo();
            clock.provider = builtInClock;
            clock.label = "QRierrM Clock";
            clock.initialLayout = R.layout.widget_qrierr_clock;
            clock.previewImage = R.drawable.ic_qrierr_clock_preview;
            clock.minWidth = 150;
            clock.minHeight = 84;
            clock.minResizeWidth = 110;
            clock.minResizeHeight = 64;
            providers.add(clock);
        }
        java.util.Collections.sort(providers, (left, right) ->
            String.valueOf(left.loadLabel(getPackageManager())).compareToIgnoreCase(
                String.valueOf(right.loadLabel(getPackageManager()))));
        if (providers.isEmpty()) {
            showMessage(isIndonesian() ? "Tidak ada widget yang tersedia."
                : "No installed widget providers are available.");
            return;
        }

        final java.util.List<AppWidgetProviderInfo> visibleProviders = new java.util.ArrayList<>(providers);
        final java.util.List<String> packageTabs = new java.util.ArrayList<>();
        final java.util.List<String> tabLabels = new java.util.ArrayList<>();
        packageTabs.add("");
        tabLabels.add(isIndonesian() ? "Semua" : "All");
        java.util.Set<String> seenPackages = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (AppWidgetProviderInfo provider : providers) {
            String packageName = provider.provider.getPackageName();
            if (!seenPackages.add(packageName)) continue;
            packageTabs.add(packageName);
            String appName;
            try {
                appName = String.valueOf(getPackageManager().getApplicationLabel(
                    getPackageManager().getApplicationInfo(packageName, 0)));
            } catch (Exception error) {
                appName = packageName;
            }
            tabLabels.add(appName);
        }

        int surface = prefs.uiBackgroundColor();
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(40, 34, 29);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable bg = round(Color.argb(uiBackgroundAlpha(),
            Color.red(surface), Color.green(surface), Color.blue(surface)), 18);
        bg.setStroke(uiOutlineStroke(), uiColorInt());
        panel.setBackground(bg);

        TextView heading = label(isIndonesian() ? "Pilih Widget" : "Choose a Widget", 18, true, uiColorInt());
        heading.setGravity(Gravity.CENTER);
        panel.addView(heading, new LinearLayout.LayoutParams(-1, dp(34)));

        HorizontalScrollView tabsScroll = new HorizontalScrollView(this);
        tabsScroll.setHorizontalScrollBarEnabled(false);
        tabsScroll.setFillViewport(true);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setGravity(Gravity.CENTER);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setMinimumWidth(Math.max(dp(220), getResources().getDisplayMetrics().widthPixels - dp(28)));
        tabsScroll.addView(tabs, new HorizontalScrollView.LayoutParams(-2, dp(44)));
        LinearLayout.LayoutParams tabsParams = new LinearLayout.LayoutParams(-1, dp(48));
        tabsParams.topMargin = dp(5);
        panel.addView(tabsScroll, tabsParams);

        GridView grid = new GridView(this);
        grid.setNumColumns(3);
        grid.setHorizontalSpacing(dp(8));
        grid.setVerticalSpacing(dp(8));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setSelector(android.R.color.transparent);
        grid.setPadding(0, dp(8), 0, dp(4));
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return visibleProviders.size(); }
            @Override public Object getItem(int position) { return visibleProviders.get(position); }
            @Override public long getItemId(int position) {
                return visibleProviders.get(position).provider.flattenToString().hashCode();
            }
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                AppWidgetProviderInfo info = visibleProviders.get(position);
                LinearLayout tile = new LinearLayout(MainActivity.this);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER);
                tile.setPadding(dp(5), dp(9), dp(5), dp(9));
                GradientDrawable tileBg = round(Color.argb(uiBackgroundAlpha(),
                    Color.red(surface), Color.green(surface), Color.blue(surface)), 12);
                tileBg.setStroke(uiOutlineStroke(), uiColorInt());
                tile.setBackground(tileBg);
                FrameLayout preview = new FrameLayout(MainActivity.this);
                preview.setBackground(uiSurfaceDrawable(10));
                Drawable widgetPreview = null;
                try { widgetPreview = info.loadPreviewImage(MainActivity.this,
                    getResources().getDisplayMetrics().densityDpi); }
                catch (Exception ignored) { }
                if (widgetPreview != null) {
                    ImageView previewImage = new ImageView(MainActivity.this);
                    previewImage.setImageDrawable(widgetPreview);
                    previewImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    preview.addView(previewImage, new FrameLayout.LayoutParams(-1, -1));
                } else {
                    TextView placeholder = label("▦", 30, true, uiColorInt());
                    placeholder.setGravity(Gravity.CENTER);
                    preview.addView(placeholder, new FrameLayout.LayoutParams(-1, -1));
                }
                ImageView icon = new ImageView(MainActivity.this);
                Drawable drawable = null;
                try { drawable = getPackageManager().getApplicationIcon(info.provider.getPackageName()); }
                catch (Exception ignored) { }
                if (drawable == null) try { drawable = info.loadIcon(MainActivity.this, 0); }
                catch (Exception ignored) { }
                if (drawable != null) icon.setImageDrawable(drawable);
                else icon.setImageResource(android.R.drawable.ic_menu_view);
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                GradientDrawable iconBadge = round(Color.argb(uiBackgroundAlpha(),
                    Color.red(surface), Color.green(surface), Color.blue(surface)), 8);
                iconBadge.setStroke(uiOutlineStroke(), uiColorInt());
                icon.setBackground(iconBadge);
                FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.RIGHT | Gravity.BOTTOM);
                iconParams.rightMargin = dp(3);
                iconParams.bottomMargin = dp(3);
                preview.addView(icon, iconParams);
                tile.addView(preview, new LinearLayout.LayoutParams(-1, dp(82)));
                TextView name = label(String.valueOf(info.loadLabel(getPackageManager())), 11, true, ink);
                name.setGravity(Gravity.CENTER);
                name.setMaxLines(2);
                tile.addView(name, new LinearLayout.LayoutParams(-1, -2));
                return tile;
            }
        };
        grid.setAdapter(adapter);
        panel.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1f));

        final java.util.List<TextView> tabViews = new java.util.ArrayList<>();
        final int[] selectedTab = {0};
        Runnable refreshTabs = () -> {
            for (int i = 0; i < tabViews.size(); i++) {
                TextView tab = tabViews.get(i);
                boolean selected = i == selectedTab[0];
                GradientDrawable tabBg = round(selected ? uiColorInt()
                    : Color.argb(uiBackgroundAlpha(), Color.red(surface), Color.green(surface), Color.blue(surface)), 18);
                if (!selected) tabBg.setStroke(uiOutlineStroke(), uiColorInt());
                tab.setBackground(tabBg);
                tab.setTextColor(selected ? Color.WHITE : ink);
            }
        };
        for (int i = 0; i < packageTabs.size(); i++) {
            final int tabIndex = i;
            TextView tab = label(tabLabels.get(i), 12, true, ink);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(13), dp(7), dp(13), dp(7));
            LinearLayout.LayoutParams tabParams = new LinearLayout.LayoutParams(-2, dp(36));
            tabParams.leftMargin = dp(3);
            tabParams.rightMargin = dp(3);
            tabs.addView(tab, tabParams);
            tabViews.add(tab);
            tab.setOnClickListener(v -> {
                selectedTab[0] = tabIndex;
                String selectedPackage = packageTabs.get(tabIndex);
                visibleProviders.clear();
                for (AppWidgetProviderInfo provider : providers) {
                    if (selectedPackage.isEmpty()
                            || selectedPackage.equals(provider.provider.getPackageName()))
                        visibleProviders.add(provider);
                }
                adapter.notifyDataSetChanged();
                refreshTabs.run();
                tabsScroll.smoothScrollTo(Math.max(0, tab.getLeft()
                    - (tabsScroll.getWidth() - tab.getWidth()) / 2), 0);
            });
        }
        refreshTabs.run();

        AlertDialog dialog = new AnimatedAlertDialogBuilder().setView(panel).create();
        dialog.setOnDismissListener(d -> endWorkspaceSelectionOverlay());
        beginWorkspaceSelectionOverlay();
        grid.setOnItemClickListener((parent, view, position, itemId) -> {
            AppWidgetProviderInfo provider = visibleProviders.get(position);
            int widgetId = widgetHost.allocateAppWidgetId();
            pendingPickWidgetId = widgetId;
            dialog.dismiss();
            try {
                boolean bound = Build.VERSION.SDK_INT >= 26
                    && AppWidgetManager.getInstance(this).bindAppWidgetIdIfAllowed(widgetId, provider.provider);
                if (bound) {
                    pendingPickWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
                    if (provider.configure != null) {
                        configuringWidgetId = widgetId;
                        Intent configure = new Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE);
                        configure.setComponent(provider.configure);
                        configure.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
                        startActivityForResult(configure, CONFIGURE_WIDGET_REQUEST);
                    } else addWidgetView(widgetId);
                } else {
                    Intent bind = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
                    bind.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
                    bind.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider);
                    startActivityForResult(bind, PICK_WIDGET_REQUEST);
                }
            } catch (Exception error) {
                pendingPickWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
                configuringWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
                try { widgetHost.deleteAppWidgetId(widgetId); } catch (Exception ignored) { }
                showMessage(isIndonesian() ? "Widget tidak dapat ditambahkan." : "Could not add this widget.");
                android.util.Log.w("QRierrM", "Widget provider binding failed.", error);
            }
        });
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            android.view.WindowManager.LayoutParams selectionWindow = dialog.getWindow().getAttributes();
            selectionWindow.dimAmount = 0.78f;
            dialog.getWindow().setAttributes(selectionWindow);
            dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - dp(28), dp(460)),
                Math.min(getResources().getDisplayMetrics().heightPixels - dp(80), dp(600)));
        }
        enableOutsideTapDismiss(dialog);
    }

    private java.util.List<String> orderedWidgetIds(java.util.Set<String> ids) {
        android.content.SharedPreferences widgetPrefs = widgetPreferences();
        java.util.List<String> result = new java.util.ArrayList<>();
        String saved = widgetPrefs.getString("order", "");
        if (saved != null && !saved.isEmpty()) {
            for (String value : saved.split("\n")) {
                if (ids.contains(value) && !result.contains(value)) result.add(value);
            }
        }
        java.util.List<String> missing = new java.util.ArrayList<>(ids);
        missing.removeAll(result);
        java.util.Collections.sort(missing, (left, right) -> {
            try { return Integer.compare(Integer.parseInt(left), Integer.parseInt(right)); }
            catch (NumberFormatException ignored) { return left.compareTo(right); }
        });
        result.addAll(missing);
        return result;
    }

    private boolean saveWidgetIds(java.util.Set<String> ids, java.util.List<String> order) {
        return widgetPreferences().edit()
            .putStringSet("ids", new java.util.HashSet<>(ids))
            .putString("order", android.text.TextUtils.join("\n", order))
            .commit();
    }

    private void promptRestoreHomepackWidgets() {
        String raw = widgetPreferences().getString("homepack_pending_restore", "");
        if (raw.isEmpty()) return;
        try {
            JSONArray pending = new JSONArray(raw);
            if (pending.length() == 0) {
                widgetPreferences().edit().remove("homepack_pending_restore").apply();
                return;
            }
            java.util.List<AppWidgetProviderInfo> installed = AppWidgetManager.getInstance(this).getInstalledProviders();
            java.util.List<JSONObject> available = new java.util.ArrayList<>();
            java.util.List<String> labels = new java.util.ArrayList<>();
            int missing = 0;
            for (int i = 0; i < pending.length(); i++) {
                JSONObject descriptor = pending.optJSONObject(i);
                if (descriptor == null) continue;
                String component = descriptor.optString("provider", "");
                AppWidgetProviderInfo match = null;
                if (installed != null) for (AppWidgetProviderInfo candidate : installed) {
                    if (candidate.provider != null && candidate.provider.flattenToString().equals(component)) {
                        match = candidate;
                        break;
                    }
                }
                if (match == null) { missing++; continue; }
                available.add(descriptor);
                String label = descriptor.optString("label", "");
                if (label.isEmpty()) label = String.valueOf(match.loadLabel(getPackageManager()));
                labels.add(label);
            }
            if (available.isEmpty()) {
                new AnimatedAlertDialogBuilder()
                    .setTitle(isIndonesian() ? "Widget belum tersedia" : "Widgets unavailable")
                    .setMessage(isIndonesian()
                        ? "Konfigurasi widget tersimpan, tetapi provider-nya belum terpasang atau tidak tersedia. Kamu dapat memasang aplikasinya lalu mencoba lagi."
                        : "Widget layouts are preserved, but their provider apps are not installed or available. Install those apps and try again.")
                    .setPositiveButton(isIndonesian() ? "Tutup" : "Close", null)
                    .setNeutralButton(isIndonesian() ? "Hapus antrean" : "Clear queue", (dialog, which) ->
                        widgetPreferences().edit().remove("homepack_pending_restore").apply())
                    .show();
                return;
            }
            String message = isIndonesian()
                ? "Pilih widget untuk dibuat ulang. Android akan meminta persetujuan untuk setiap provider. Widget yang tidak tersedia: " + missing
                : "Choose widgets to recreate. Android will request approval for each provider. Unavailable widgets: " + missing;
            new AnimatedAlertDialogBuilder().setTitle(isIndonesian() ? "Pulihkan Widget Homepack" : "Restore Homepack Widgets")
                .setMessage(message)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    JSONObject descriptor = available.get(which);
                    String componentName = descriptor.optString("provider", "");
                    AppWidgetProviderInfo provider = null;
                    java.util.List<AppWidgetProviderInfo> providers = AppWidgetManager.getInstance(this).getInstalledProviders();
                    if (providers != null) for (AppWidgetProviderInfo candidate : providers) {
                        if (candidate.provider != null && candidate.provider.flattenToString().equals(componentName)) {
                            provider = candidate;
                            break;
                        }
                    }
                    if (provider == null) {
                        showMessage(isIndonesian() ? "Provider widget tidak ditemukan." : "Widget provider was not found.");
                        return;
                    }
                    pendingHomepackWidgetGeometry = descriptor;
                    int widgetId = widgetHost.allocateAppWidgetId();
                    pendingPickWidgetId = widgetId;
                    try {
                        boolean bound = Build.VERSION.SDK_INT >= 26
                            && AppWidgetManager.getInstance(this).bindAppWidgetIdIfAllowed(widgetId, provider.provider);
                        if (bound) {
                            pendingPickWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
                            if (provider.configure != null) {
                                configuringWidgetId = widgetId;
                                Intent configure = new Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE);
                                configure.setComponent(provider.configure);
                                configure.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
                                startActivityForResult(configure, CONFIGURE_WIDGET_REQUEST);
                            } else addWidgetView(widgetId);
                        } else {
                            Intent bind = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
                            bind.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
                            bind.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider);
                            startActivityForResult(bind, PICK_WIDGET_REQUEST);
                        }
                    } catch (Exception error) {
                        pendingPickWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
                        pendingHomepackWidgetGeometry = null;
                        try { widgetHost.deleteAppWidgetId(widgetId); } catch (Exception ignored) { }
                        showMessage(isIndonesian() ? "Widget gagal dipulihkan." : "Could not restore this widget.");
                    }
                })
                .setNegativeButton(isIndonesian() ? "Nanti" : "Later", null)
                .setNeutralButton(isIndonesian() ? "Lewati semua" : "Skip all", (dialog, which) ->
                    widgetPreferences().edit().remove("homepack_pending_restore").apply())
                .show();
        } catch (Exception error) {
            widgetPreferences().edit().remove("homepack_pending_restore").apply();
            showMessage(isIndonesian() ? "Data widget Homepack tidak valid." : "Homepack widget data is invalid.");
        }
    }

    private void consumePendingHomepackWidget(JSONObject restored) {
        try {
            String raw = widgetPreferences().getString("homepack_pending_restore", "");
            JSONArray source = raw.isEmpty() ? new JSONArray() : new JSONArray(raw);
            JSONArray remaining = new JSONArray();
            boolean removed = false;
            String target = restored == null ? "" : restored.optString("provider", "");
            int targetOrder = restored == null ? -1 : restored.optInt("order", -1);
            for (int i = 0; i < source.length(); i++) {
                JSONObject item = source.optJSONObject(i);
                boolean sameDescriptor = item != null && target.equals(item.optString("provider", ""))
                    && (targetOrder < 0 || targetOrder == item.optInt("order", -1));
                if (!removed && sameDescriptor) {
                    removed = true;
                    continue;
                }
                if (item != null) remaining.put(item);
            }
            android.content.SharedPreferences.Editor edit = widgetPreferences().edit();
            if (remaining.length() == 0) edit.remove("homepack_pending_restore");
            else edit.putString("homepack_pending_restore", remaining.toString());
            edit.commit();
            if (remaining.length() > 0) gestureHandler.postDelayed(this::promptRestoreHomepackWidgets, 350);
        } catch (Exception ignored) { }
    }

    private void addWidgetView(int id) {
        try {
            AppWidgetProviderInfo info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
            if (info == null || widgetContainer == null) {
                widgetHost.deleteAppWidgetId(id);
                return;
            }
            AppWidgetHostView view = widgetHost.createView(this, id, info);
            if (view == null) throw new IllegalStateException("Widget host returned no view.");
            view.setAppWidget(id, info);
            android.content.SharedPreferences widgetStore = widgetPreferences();
            JSONObject homepackGeometry = pendingHomepackWidgetGeometry;
            if (homepackGeometry != null) {
                int page = Math.max(0, Math.min(WorkspaceLayout.MAX_PAGES - 1, homepackGeometry.optInt("page", 0)));
                int pageWidth = Math.max(dp(160), launcherPageWidthPx());
                int availableHeight = Math.max(dp(160), widgetContainer == null ? dp(600) : widgetContainer.getHeight());
                int localX = Math.round((float)Math.max(0d, Math.min(1d, homepackGeometry.optDouble("xFraction", 0d))) * pageWidth);
                int top = Math.round((float)Math.max(0d, Math.min(1d, homepackGeometry.optDouble("yFraction", 0d))) * availableHeight);
                boolean geometrySaved = widgetStore.edit().putInt("page_" + id, page)
                    .putInt("column_" + id, Math.max(0, homepackGeometry.optInt("column", 0)))
                    .putInt("row_" + id, Math.max(0, homepackGeometry.optInt("row", 0)))
                    .putInt("x_" + id, page * pageWidth + Math.min(pageWidth - dp(140), localX)).putInt("y_" + id, top)
                    .putInt("width_" + id, Math.max(0, Math.min(100, homepackGeometry.optInt("width", 75))))
                    .putInt("height_" + id, Math.max(0, Math.min(100, homepackGeometry.optInt("height", 60)))).commit();
                if (!geometrySaved) throw new java.io.IOException("Could not save restored widget geometry.");
            }
            applyStoredWidgetSize(view, id);
            java.util.Set<String> stored = widgetStore
                .getStringSet("ids", new java.util.HashSet<>());
            java.util.Set<String> ids = stored == null ? new java.util.HashSet<>() : new java.util.HashSet<>(stored);
            java.util.List<String> order = orderedWidgetIds(ids);
            String newId = String.valueOf(id);
            ids.add(newId);
            if (!order.contains(newId)) {
                int desiredOrder = homepackGeometry == null ? order.size()
                    : Math.max(0, Math.min(order.size(), homepackGeometry.optInt("order", order.size())));
                order.add(desiredOrder, newId);
            }
            if (!saveWidgetIds(ids, order)) {
                pendingHomepackWidgetGeometry = null;
                widgetHost.deleteAppWidgetId(id);
                showMessage("Could not save widget placement. The widget was not added.");
                return;
            }
            FrameLayout frame = createWidgetFrame(view, id);
            addWidgetFrameToContainer(frame, id);
            boolean attached = widgetContainer.findViewWithTag("qrierr_widget_" + id) == frame;
            if (isBuiltInClockWidget(id) && attached) {
                // Do not mark the automatic clock as completed until its host frame
                // is actually attached. A failed placement must remain recoverable.
                widgetPreferences().edit()
                    .putBoolean("default_clock_attempted", true)
                    .putBoolean("default_clock_centered_attempted", true)
                        .putBoolean("default_clock_v2_attempted", true)
                    .apply();
                refreshBuiltInClockWidget(id);
            }
            frame.setVisibility(View.VISIBLE);
            frame.requestLayout();
            view.requestLayout();
            frame.invalidate();
            if (widgetContainer != null) widgetContainer.requestLayout();
            if (homepackGeometry != null) {
                pendingHomepackWidgetGeometry = null;
                consumePendingHomepackWidget(homepackGeometry);
            }
        } catch (Exception error) {
            pendingHomepackWidgetGeometry = null;
            try { widgetHost.deleteAppWidgetId(id); } catch (Exception ignored) {}
            android.util.Log.e("QRierrM", "Could not add Android widget " + id, error);
            showMessage("Could not add this Android widget.");
        }
    }

    private boolean isTouchOnWidgetScreen(float rawX, float rawY) {
        if (widgetContainer == null || widgetContainer.getVisibility() != View.VISIBLE) return false;
        for (int index = 0; index < widgetContainer.getChildCount(); index++) {
            View widget = widgetContainer.getChildAt(index);
            if (widget.getVisibility() != View.VISIBLE || widget.getWidth() <= 0 || widget.getHeight() <= 0)
                continue;
            int[] location = new int[2];
            widget.getLocationOnScreen(location);
            if (rawX >= location[0] && rawX < location[0] + widget.getWidth()
                    && rawY >= location[1] && rawY < location[1] + widget.getHeight())
                return true;
        }
        return false;
    }

    private FrameLayout createWidgetFrame(View widget, int id) {
        FrameLayout frame = new FrameLayout(this) {
            private float downX, downY, downLocalX, downLocalY;
            private long downTime;
            private boolean dragArmed;
            private boolean dragStarted;
            private boolean touchOnControl;
            private boolean touchCapturedForEdit;
            private Runnable armDrag;

            @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
                int action = event.getActionMasked();
                if (action == android.view.MotionEvent.ACTION_DOWN) {
                    downX = event.getRawX();
                    downY = event.getRawY();
                    downLocalX = event.getX();
                    downLocalY = event.getY();
                    downTime = event.getDownTime();
                    dragArmed = false;
                    dragStarted = false;
                    touchCapturedForEdit = false;
                    touchOnControl = false;
                    if (armDrag != null) removeCallbacks(armDrag);
                    for (int childIndex = 1; childIndex < getChildCount(); childIndex++) {
                        View control = getChildAt(childIndex);
                        if (!"qrierr_widget_control".equals(control.getTag())
                                || control.getVisibility() != View.VISIBLE) continue;
                        android.graphics.Rect hit = new android.graphics.Rect();
                        control.getHitRect(hit);
                        if (hit.contains((int)event.getX(), (int)event.getY())) {
                            touchOnControl = true;
                            break;
                        }
                    }
                    if (touchOnControl) return super.dispatchTouchEvent(event);
                    if (workspaceEditMode) {
                        touchCapturedForEdit = true;
                        dragArmed = true;
                        return true;
                    }
                    if (!isWorkspaceLocked()) {
                        armDrag = () -> {
                            if (!isAttachedToWindow() || isWorkspaceLocked()) return;
                            dragArmed = true;
                            touchCapturedForEdit = true;
                            setWorkspaceEditMode(true);
                            showWidgetEditControls(this);
                            // Cancel the provider's original DOWN stream before the
                            // long-press enters edit mode. Otherwise a tap/click is
                            // delivered to the widget when the finger is released.
                            long now = android.os.SystemClock.uptimeMillis();
                            android.view.MotionEvent cancel = android.view.MotionEvent.obtain(
                                downTime, now, android.view.MotionEvent.ACTION_CANCEL,
                                downLocalX, downLocalY, 0);
                            super.dispatchTouchEvent(cancel);
                            cancel.recycle();
                            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                        };
                        postDelayed(armDrag, android.view.ViewConfiguration.getLongPressTimeout());
                    }
                } else if (touchOnControl) {
                    boolean handled = super.dispatchTouchEvent(event);
                    if (action == android.view.MotionEvent.ACTION_UP
                            || action == android.view.MotionEvent.ACTION_CANCEL) touchOnControl = false;
                    return handled;
                } else if (action == android.view.MotionEvent.ACTION_MOVE && dragArmed && !dragStarted) {
                    float distance = (float)Math.hypot(event.getRawX() - downX, event.getRawY() - downY);
                    int slop = android.view.ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
                    if (distance > slop * 1.5f) {
                        if (armDrag != null) removeCallbacks(armDrag);
                        dragStarted = startWidgetDrag(this, id);
                        if (dragStarted) return true;
                    }
                } else if (action == android.view.MotionEvent.ACTION_UP
                        || action == android.view.MotionEvent.ACTION_CANCEL) {
                    if (armDrag != null) removeCallbacks(armDrag);
                    armDrag = null;
                    dragArmed = false;
                    dragStarted = false;
                    boolean captured = touchCapturedForEdit;
                    touchCapturedForEdit = false;
                    if (captured || workspaceEditMode) return true;
                }
                if (touchCapturedForEdit || dragArmed || dragStarted || workspaceEditMode) return true;
                // Normal widget taps and provider interactions remain available outside edit mode.
                return super.dispatchTouchEvent(event);
            }
        };
        frame.setTag("qrierr_widget_" + id);
        ViewGroup.LayoutParams widgetParams = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        frame.addView(widget, widgetParams);
        frame.setBackground(round(Color.TRANSPARENT, 12));
        frame.setClipChildren(false);
        frame.setClipToPadding(false);
        if (!isBuiltInClockWidget(id)) {
            addWidgetResizeHandle(frame, id, Gravity.LEFT | Gravity.TOP);
            addWidgetResizeHandle(frame, id, Gravity.RIGHT | Gravity.TOP);
            addWidgetResizeHandle(frame, id, Gravity.LEFT | Gravity.BOTTOM);
            addWidgetResizeHandle(frame, id, Gravity.RIGHT | Gravity.BOTTOM);
        }
        TextView removeHandle = label("×", 20, true, Color.WHITE);
        removeHandle.setGravity(Gravity.CENTER);
        removeHandle.setBackground(round(ACCENT, 8));
        removeHandle.setTag("qrierr_widget_control");
        removeHandle.setVisibility(View.GONE);
        FrameLayout.LayoutParams removeParams = new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        removeParams.topMargin = dp(3);
        frame.addView(removeHandle, removeParams);
        removeHandle.setContentDescription(isIndonesian() ? "Hapus widget" : "Remove widget");
        removeHandle.setOnClickListener(v -> removeWidget(id));
        return frame;
    }

    private void showWidgetEditControls(FrameLayout selected) {
        if (isWorkspaceLocked() || widgetContainer == null) return;
        selectedWidgetEditFrame = selected;
        for (int i = 0; widgetContainer != null && i < widgetContainer.getChildCount(); i++) {
            View child = widgetContainer.getChildAt(i);
            if (!(child instanceof FrameLayout) || child.getTag() == null
                    || !String.valueOf(child.getTag()).startsWith("qrierr_widget_")) continue;
            FrameLayout widgetFrame = (FrameLayout) child;
            boolean visible = widgetFrame == selected;
            for (int j = 1; j < widgetFrame.getChildCount(); j++) {
                View control = widgetFrame.getChildAt(j);
                if ("qrierr_widget_control".equals(control.getTag()))
                    control.setVisibility(visible ? View.VISIBLE : View.GONE);
            }
        }
    }

    private void addWidgetResizeHandle(FrameLayout frame, int id, int gravity) {
        View handle = new View(this);
        GradientDrawable marker = new GradientDrawable();
        marker.setShape(GradientDrawable.OVAL);
        marker.setColor(prefs.uiBackgroundColor());
        marker.setStroke(Math.max(dp(1), uiOutlineStroke()), ACCENT);
        handle.setBackground(marker);
        handle.setClickable(true);
        handle.setFocusable(true);
        handle.setTag("qrierr_widget_control");
        handle.setVisibility(View.GONE);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(dp(36), dp(36), gravity);
        hp.setMargins(0, 0, 0, 0);
        frame.addView(handle, hp);
        handle.setContentDescription(isIndonesian() ? "Ubah ukuran widget" : "Resize widget");
        handle.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int page, rows, cellWidth, cellHeight;
            int startLeft, startTop, startWidth, startHeight;
            int startRight, startBottom;
            public boolean onTouch(View view, android.view.MotionEvent event) {
                int action = event.getActionMasked();
                if (action == android.view.MotionEvent.ACTION_DOWN) {
                    if (isWorkspaceLocked() || widgetContainer == null) return false;
                    downX = event.getRawX();
                    downY = event.getRawY();
                    android.view.ViewParent touchParent = frame.getParent();
                    if (touchParent != null) touchParent.requestDisallowInterceptTouchEvent(true);
                    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) frame.getLayoutParams();
                    int pageWidth = Math.max(dp(160), launcherPageWidthPx());
                    page = Math.max(0, Math.min(WorkspaceLayout.MAX_PAGES - 1, lp.leftMargin / pageWidth));
                    rows = workspaceGridRows(page);
                    cellWidth = workspaceGridCellWidthPx(page);
                    cellHeight = workspaceGridCellHeightPx(rows);
                    startWidth = snapWidgetWidthPx(frame.getWidth(), page);
                    startHeight = snapWidgetHeightPx(frame.getHeight(), rows);
                    startLeft = snapWidgetLeftPx(lp.leftMargin, page, startWidth);
                    startTop = snapWidgetTopPx(lp.topMargin, rows, startHeight);
                    startRight = startLeft + startWidth;
                    startBottom = startTop + startHeight;
                    lp.width = startWidth;
                    lp.height = startHeight;
                    lp.leftMargin = startLeft;
                    lp.topMargin = startTop;
                    frame.setLayoutParams(lp);
                    android.view.ViewParent parent = frame.getParent();
                    if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
                    setWorkspaceEditMode(true);
                    return true;
                }
                if (action == android.view.MotionEvent.ACTION_MOVE) {
                    float dx = event.getRawX() - downX;
                    float dy = event.getRawY() - downY;
                    boolean leftHandle = (gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.LEFT;
                    boolean topHandle = (gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.TOP;
                    int pageWidth = Math.max(dp(160), launcherPageWidthPx());
                    int pageLeft = page * pageWidth;
                    int gridTop = workspaceGridTopPx();
                    int gridBottom = workspaceGridBottomPx();
                    int minimumWidth = Math.min(pageWidth, Math.max(dp(140), cellWidth));
                    int minimumHeight = Math.min(Math.max(cellHeight, gridBottom - gridTop),
                        Math.max(dp(100), cellHeight));
                    int width;
                    int height;
                    int newLeft;
                    int newTop;
                    if (leftHandle) {
                        int desiredLeft = startLeft + Math.round(dx);
                        int snappedLeft = pageLeft
                            + Math.round((desiredLeft - pageLeft) / (float) cellWidth) * cellWidth;
                        snappedLeft = Math.max(pageLeft, Math.min(startRight - minimumWidth, snappedLeft));
                        width = snapWidgetWidthPx(startRight - snappedLeft, page);
                        newLeft = startRight - width;
                    } else {
                        width = snapWidgetWidthPx(startWidth + Math.round(dx), page);
                        newLeft = startLeft;
                    }
                    if (topHandle) {
                        int desiredTop = startTop + Math.round(dy);
                        int snappedTop = gridTop
                            + Math.round((desiredTop - gridTop) / (float) cellHeight) * cellHeight;
                        snappedTop = Math.max(gridTop, Math.min(startBottom - minimumHeight, snappedTop));
                        height = snapWidgetHeightPx(startBottom - snappedTop, rows);
                        newTop = startBottom - height;
                    } else {
                        height = snapWidgetHeightPx(startHeight + Math.round(dy), rows);
                        newTop = startTop;
                    }
                    width = Math.min(width, pageWidth);
                    height = Math.min(height, Math.max(1, gridBottom - gridTop));
                    newLeft = Math.max(pageLeft, Math.min(pageLeft + pageWidth - width, newLeft));
                    newTop = Math.max(gridTop, Math.min(gridBottom - height, newTop));
                    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) frame.getLayoutParams();
                    lp.width = width;
                    lp.height = height;
                    lp.leftMargin = newLeft;
                    lp.topMargin = newTop;
                    frame.setLayoutParams(lp);
                    return true;
                }
                if (action == android.view.MotionEvent.ACTION_UP
                        || action == android.view.MotionEvent.ACTION_CANCEL) {
                    persistWidgetGeometry(frame, id);
                    android.view.ViewParent parent = frame.getParent();
                    if (parent != null) parent.requestDisallowInterceptTouchEvent(false);
                    return true;
                }
                return true;
            }
        });
    }

    private void persistWidgetGeometry(FrameLayout frame, int id) {
        if (isWorkspaceLocked() || frame == null || !(frame.getLayoutParams() instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) frame.getLayoutParams();
        int pageWidth = Math.max(dp(160), launcherPageWidthPx());
        int page = Math.max(0, lp.leftMargin / pageWidth);
        int localX = lp.leftMargin - page * pageWidth;
        int columns = workspaceGridColumns(page);
        int rows = workspaceGridRows(page);
        int column = Math.max(0, Math.min(columns - 1, localX * columns / pageWidth));
        int row = Math.max(0, Math.min(rows - 1,
            (lp.topMargin - workspaceGridTopPx()) / Math.max(1, workspaceGridCellHeightPx(rows))));
        int available = Math.max(dp(160), getResources().getDisplayMetrics().widthPixels - dp(32));
        int widthPercent = Math.max(0, Math.min(100, (frame.getWidth() * 100 / available - 35) * 100 / 65));
        int heightPercent = Math.max(0, Math.min(100,
            ((int)(frame.getHeight() / getResources().getDisplayMetrics().density) - 100) / 3));
        boolean saved = widgetPreferences().edit()
            .putInt("page_" + id, page).putInt("column_" + id, column).putInt("row_" + id, row)
            .putInt("x_" + id, lp.leftMargin).putInt("y_" + id, lp.topMargin)
            .putInt("width_" + id, widthPercent).putInt("height_" + id, heightPercent).commit();
        if (!saved) {
            showMessage(isIndonesian() ? "Ukuran widget gagal disimpan." : "Widget size could not be saved.");
            return;
        }
        if (frame.getChildAt(0) instanceof AppWidgetHostView && Build.VERSION.SDK_INT >= 16) {
            float density = getResources().getDisplayMetrics().density;
            int widthDp = Math.max(1, Math.round(frame.getWidth() / density));
            int heightDp = Math.max(1, Math.round(frame.getHeight() / density));
            Bundle options = new Bundle();
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp);
            ((AppWidgetHostView) frame.getChildAt(0)).updateAppWidgetSize(options,
                widthDp, heightDp, widthDp, heightDp);
        }
    }

    private void removeWidget(int id) {
        if (isWorkspaceLocked()) return;
        if (id == NATIVE_CLOCK_WIDGET_ID) {
            widgetPreferences().edit().remove("x_" + id).remove("y_" + id)
                .remove("page_" + id).remove("column_" + id).remove("row_" + id)
                .remove("width_" + id).remove("height_" + id).commit();
            render();
            return;
        }
        android.content.SharedPreferences widgetPrefs = widgetPreferences();
        java.util.Set<String> stored = widgetPrefs.getStringSet("ids", new java.util.HashSet<>());
        java.util.Set<String> ids = stored == null ? new java.util.HashSet<>() : new java.util.HashSet<>(stored);
        ids.remove(String.valueOf(id));
        java.util.List<String> order = orderedWidgetIds(ids);
        if (!widgetPrefs.edit().putStringSet("ids", ids)
                .putString("order", android.text.TextUtils.join("\n", order))
                .remove("width_" + id).remove("height_" + id).commit()) {
            showMessage(isIndonesian() ? "Widget tetap dipertahankan karena perubahan gagal disimpan." : "Widget was kept because removal could not be saved.");
            return;
        }
        try { widgetHost.deleteAppWidgetId(id); } catch (Exception error) {
            android.util.Log.w("QRierrM", "Could not release widget ID " + id, error);
        }
        render();
    }

    private void attachWidgetActions(AppWidgetHostView view, int id) {
        view.setOnLongClickListener(v -> {
            new AnimatedAlertDialogBuilder()
                .setTitle(isIndonesian() ? "Kelola widget" : "Manage widget")
                .setItems(isIndonesian()
                    ? new String[]{"Ubah ukuran", "Pindah ke atas", "Pindah ke bawah", "Hapus widget"}
                    : new String[]{"Resize widget", "Move earlier", "Move later", "Remove widget"}, (dialog, which) -> {
                    if (which == 0) resizeWidget(view, id);
                    else if (which == 1) moveWidget(id, -1);
                    else if (which == 2) moveWidget(id, 1);
                    else {
                        android.content.SharedPreferences widgetPrefs = widgetPreferences();
                        java.util.Set<String> stored = widgetPrefs.getStringSet("ids", new java.util.HashSet<>());
                        java.util.Set<String> ids = stored == null ? new java.util.HashSet<>() : new java.util.HashSet<>(stored);
                        ids.remove(String.valueOf(id));
                        java.util.List<String> order = orderedWidgetIds(ids);
                        if (!widgetPrefs.edit().putStringSet("ids", ids)
                                .putString("order", android.text.TextUtils.join("\n", order))
                                .remove("width_" + id).remove("height_" + id).commit()) {
                            showMessage("Could not save widget removal. The widget was kept.");
                            return;
                        }
                        try { widgetHost.deleteAppWidgetId(id); }
                        catch (Exception error) { android.util.Log.w("QRierrM", "Could not release removed widget ID " + id, error); }
                        render();
                    }
                }).show();
            return true;
        });
    }

    private void moveWidget(int id, int delta) {
        android.content.SharedPreferences widgetPrefs = widgetPreferences();
        java.util.Set<String> stored = widgetPrefs.getStringSet("ids", new java.util.HashSet<>());
        java.util.Set<String> ids = stored == null ? new java.util.HashSet<>() : new java.util.HashSet<>(stored);
        java.util.List<String> order = orderedWidgetIds(ids);
        int from = order.indexOf(String.valueOf(id));
        int to = from + delta;
        if (from < 0 || to < 0 || to >= order.size()) return;
        java.util.Collections.swap(order, from, to);
        if (!saveWidgetIds(ids, order)) {
            showMessage("Could not save the new widget order.");
            return;
        }
        render();
    }

    private void resizeWidget(AppWidgetHostView view, int id) {
        if (view != null && view.getParent() instanceof FrameLayout)
            beginWidgetResize((FrameLayout) view.getParent(), id);
    }

    private void beginWidgetResize(FrameLayout frame, int id) {
        if (frame == null || screenRoot == null) return;
        finishWidgetResize();
        editingWidgetFrame = frame;
        editingWidgetId = id;
        editingWidgetOriginalWidth = frame.getWidth();
        editingWidgetOriginalHeight = frame.getHeight();
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(Color.TRANSPARENT);
        overlay.setClickable(true);
        overlay.setOnClickListener(v -> finishWidgetResize());
        overlay.setClipChildren(false);
        overlay.setClipToPadding(false);
        widgetResizeOverlay = overlay;
        screenRoot.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        final Runnable[] placeHandles = new Runnable[1];
        placeHandles[0] = () -> {
            if (widgetResizeOverlay != overlay || editingWidgetFrame != frame) return;
            overlay.removeAllViews();
            int[] rootLocation = new int[2];
            int[] frameLocation = new int[2];
            screenRoot.getLocationOnScreen(rootLocation);
            frame.getLocationOnScreen(frameLocation);
            int left = frameLocation[0] - rootLocation[0];
            int top = frameLocation[1] - rootLocation[1];
            int size = dp(20);
            for (int corner = 0; corner < 4; corner++) {
                final boolean leftCorner = corner == 0 || corner == 2;
                final boolean topCorner = corner == 0 || corner == 1;
                View handle = new View(this);
                GradientDrawable marker = new GradientDrawable();
                marker.setShape(GradientDrawable.RECTANGLE);
                marker.setColor(Color.WHITE);
                marker.setStroke(Math.max(dp(1), uiOutlineStroke()), ACCENT);
                marker.setCornerRadius(dp(5));
                handle.setBackground(marker);
                FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(size, size);
                hp.leftMargin = left + (leftCorner ? -size / 2 : frame.getWidth() - size / 2);
                hp.topMargin = top + (topCorner ? -size / 2 : frame.getHeight() - size / 2);
                overlay.addView(handle, hp);
                handle.setOnTouchListener(new View.OnTouchListener() {
                    float startX, startY;
                    int startWidth, startHeight;
                    public boolean onTouch(View v, android.view.MotionEvent event) {
                        if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                            startX = event.getRawX();
                            startY = event.getRawY();
                            startWidth = frame.getWidth();
                            startHeight = frame.getHeight();
                            return true;
                        }
                        if (event.getActionMasked() == android.view.MotionEvent.ACTION_MOVE) {
                            float dx = event.getRawX() - startX;
                            float dy = event.getRawY() - startY;
                            int maxWidth = Math.max(dp(160), getResources().getDisplayMetrics().widthPixels - dp(24));
                            int width = Math.max(dp(140), Math.min(maxWidth,
                                startWidth + (int)(leftCorner ? -dx : dx)));
                            int height = Math.max(dp(100), Math.min(dp(900),
                                startHeight + (int)(topCorner ? -dy : dy)));
                            ViewGroup.LayoutParams lp = frame.getLayoutParams();
                            lp.width = width;
                            lp.height = height;
                            frame.setLayoutParams(lp);
                            return true;
                        }
                        if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP
                                || event.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL) {
                            overlay.post(placeHandles[0]);
                            return true;
                        }
                        return true;
                    }
                });
            }
        };
        frame.post(placeHandles[0]);
    }

    private void finishWidgetResize() {
        FrameLayout frame = editingWidgetFrame;
        int id = editingWidgetId;
        if (frame != null && id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            int available = Math.max(dp(160), getResources().getDisplayMetrics().widthPixels - dp(32));
            int widthPercent = Math.max(0, Math.min(100,
                (frame.getWidth() * 100 / available - 35) * 100 / 65));
            int heightPercent = Math.max(0, Math.min(100,
                ((int)(frame.getHeight() / getResources().getDisplayMetrics().density) - 100) / 3));
            boolean saved = widgetPreferences().edit()
                .putInt("width_" + id, widthPercent)
                .putInt("height_" + id, heightPercent).commit();
            if (saved && frame.getChildAt(0) instanceof AppWidgetHostView && Build.VERSION.SDK_INT >= 16) {
                int minWidth = dp(120 + widthPercent * 2);
                int minHeight = dp(100 + heightPercent * 3);
                Bundle options = new Bundle();
                options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, minWidth);
                options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minWidth);
                options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, minHeight);
                options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minHeight);
                ((AppWidgetHostView) frame.getChildAt(0)).updateAppWidgetSize(
                    options, minWidth, minHeight, minWidth, minHeight);
            }
            if (!saved) {
                ViewGroup.LayoutParams lp = frame.getLayoutParams();
                lp.width = editingWidgetOriginalWidth;
                lp.height = editingWidgetOriginalHeight;
                frame.setLayoutParams(lp);
                showMessage(isIndonesian() ? "Ukuran widget gagal disimpan." : "Widget size could not be saved.");
            }
        }
        if (widgetResizeOverlay != null && widgetResizeOverlay.getParent() instanceof ViewGroup)
            ((ViewGroup) widgetResizeOverlay.getParent()).removeView(widgetResizeOverlay);
        widgetResizeOverlay = null;
        editingWidgetFrame = null;
        editingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    }

    private boolean isBuiltInClockWidget(int id) {
        try {
            AppWidgetProviderInfo info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
            return info != null && info.provider != null
                && info.provider.getClassName().equals(QRierrClockWidgetProvider.class.getName());
        } catch (Exception ignored) { return false; }
    }

    private void refreshAllBuiltInClockWidgets() {
        try {
            int[] ids = AppWidgetManager.getInstance(this).getAppWidgetIds(
                new android.content.ComponentName(this, QRierrClockWidgetProvider.class));
            if (ids.length > 0) new QRierrClockWidgetProvider().onUpdate(
                this, AppWidgetManager.getInstance(this), ids);
        } catch (Exception error) {
            android.util.Log.w("QRierrM", "Could not refresh themed clock widgets.", error);
        }
    }

    private void refreshBuiltInClockWidget(int id) {
        if (!isBuiltInClockWidget(id)) return;
        try {
            // A newly bound AppWidgetHostView can be created before the provider's
            // first APPWIDGET_UPDATE reaches it. Push the initial RemoteViews now so
            // the built-in clock never remains an empty placeholder on first install
            // or after a restored widget is reattached.
            AppWidgetManager manager = AppWidgetManager.getInstance(this);
            new QRierrClockWidgetProvider().onUpdate(this, manager, new int[] { id });
        } catch (Exception error) {
            android.util.Log.w("QRierrM", "Could not initialize the built-in clock RemoteViews.", error);
        }
    }

    private void applyStoredWidgetSize(AppWidgetHostView view, int id) {
        android.content.SharedPreferences widgetPrefs = widgetPreferences();
        int widthProgress = Math.max(0, Math.min(100, widgetPrefs.getInt("width_" + id, 75)));
        int heightProgress = Math.max(0, Math.min(100, widgetPrefs.getInt("height_" + id, 60)));
        if (isBuiltInClockWidget(id)) {
            int page = Math.max(0, Math.min(WorkspaceLayout.MAX_PAGES - 1,
                widgetPrefs.getInt("page_" + id, currentWorkspacePage())));
            int width = Math.max(dp(1), launcherPageWidthPx() * 4 / workspaceGridColumns(page));
            int height = Math.max(dp(1), workspaceGridCellHeightPx(workspaceGridRows(page)) * 3);
            int widthDp = Math.max(1, Math.round(width / getResources().getDisplayMetrics().density));
            int heightDp = Math.max(1, Math.round(height / getResources().getDisplayMetrics().density));
            Bundle options = new Bundle();
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp);
            if (Build.VERSION.SDK_INT >= 16) view.updateAppWidgetSize(options, widthDp, heightDp, widthDp, heightDp);
            return;
        }
        int minWidth = dp(120 + widthProgress * 2);
        int minHeight = dp(100 + heightProgress * 3);
        if (Build.VERSION.SDK_INT >= 16) {
            Bundle options = new Bundle();
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, minWidth);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minWidth);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, minHeight);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minHeight);
            view.updateAppWidgetSize(options, minWidth, minHeight, minWidth, minHeight);
        }
        applyWidgetFrameSize(view, widthProgress, heightProgress);
    }

    private java.util.Set<String> widgetPrefsIds() {
        java.util.Set<String> ids = widgetPreferences()
            .getStringSet("ids", new java.util.HashSet<>());
        return ids == null ? new java.util.HashSet<>() : new java.util.HashSet<>(ids);
    }

    private boolean reserveBuiltInClockFootprint(int page, int left, int top, int width, int height) {
        if (width <= 0 || height <= 0) return false;
        android.graphics.Rect clockArea = new android.graphics.Rect(left, top, left + width, top + height);
        java.util.Set<String> pinned = homePackages();
        java.util.Set<String> reservedDestinations = new java.util.HashSet<>();
        android.content.SharedPreferences store = workspacePreferences();
        android.content.SharedPreferences.Editor edits = store.edit();
        boolean changed = false;
        for (String packageName : orderedHomePackages()) {
            int appPage = homePageFor(packageName);
            if (appPage != page) continue;
            int columns = workspaceGridColumns(appPage);
            int rows = workspaceGridRows(appPage);
            int slot = workspaceSlotForPackage(packageName, appPage);
            if (slot < 0) continue;
            int cellWidth = Math.max(dp(1), launcherPageWidthPx() / columns);
            int cellHeight = workspaceGridCellHeightPx(rows);
            int appLeft = appPage * launcherPageWidthPx() + (slot % columns) * cellWidth;
            int appTop = workspaceGridTopPx() + (slot / columns) * cellHeight;
            android.graphics.Rect appArea = new android.graphics.Rect(appLeft, appTop,
                appLeft + cellWidth, appTop + cellHeight);
            if (!android.graphics.Rect.intersects(clockArea, appArea)) continue;

            boolean relocated = false;
            for (int candidatePage = 0; candidatePage < WorkspaceLayout.MAX_PAGES && !relocated; candidatePage++) {
                int candidateColumns = workspaceGridColumns(candidatePage);
                int candidateRows = workspaceGridRows(candidatePage);
                int candidateCellWidth = Math.max(dp(1), launcherPageWidthPx() / candidateColumns);
                int candidateCellHeight = workspaceGridCellHeightPx(candidateRows);
                for (int candidateRow = candidateRows - 1; candidateRow >= 0 && !relocated; candidateRow--) {
                    for (int candidateColumn = 0; candidateColumn < candidateColumns; candidateColumn++) {
                        int candidateSlot = candidateRow * candidateColumns + candidateColumn;
                        String destinationKey = candidatePage + ":" + candidateSlot;
                        if (reservedDestinations.contains(destinationKey)) continue;
                        int candidateLeft = candidatePage * launcherPageWidthPx() + candidateColumn * candidateCellWidth;
                        int candidateTop = workspaceGridTopPx() + candidateRow * candidateCellHeight;
                        android.graphics.Rect candidateArea = new android.graphics.Rect(candidateLeft, candidateTop,
                            candidateLeft + candidateCellWidth, candidateTop + candidateCellHeight);
                        if (candidatePage == page && android.graphics.Rect.intersects(clockArea, candidateArea))
                            continue;
                        boolean occupied = false;
                        for (String other : pinned) {
                            if (other.equals(packageName) || homePageFor(other) != candidatePage) continue;
                            if (workspaceSlotForPackage(other, candidatePage) == candidateSlot) {
                                occupied = true;
                                break;
                            }
                        }
                        if (occupied || !isWidgetPlacementFree(candidateLeft, candidateTop,
                                candidateCellWidth, candidateCellHeight, -1)) continue;
                        edits.putInt("home_page_" + packageName, candidatePage)
                            .putInt("home_slot_" + packageName, candidateSlot);
                        reservedDestinations.add(destinationKey);
                        relocated = true;
                        changed = true;
                        break;
                    }
                }
            }
            if (!relocated) return false;
        }
        return !changed || edits.commit();
    }

    private void addWidgetFrameToContainer(FrameLayout frame, int id) {
        if (widgetContainer == null || frame == null) return;
        int wp = widgetPreferences().getInt("width_" + id, 75);
        int hp = widgetPreferences().getInt("height_" + id, 60);
        int available = Math.max(dp(160), getResources().getDisplayMetrics().widthPixels - dp(32));
        int width = Math.max(dp(140), Math.min(available, available * (35 + wp * 65 / 100) / 100));
        int height = dp(100 + hp * 3);
        if (widgetContainer instanceof FrameLayout) {
            int pageWidth = launcherPageWidthPx();
            android.content.SharedPreferences store = widgetPreferences();
            java.util.List<String> order = orderedWidgetIds(widgetPrefsIds());
            int defaultIndex = Math.max(0, order.indexOf(String.valueOf(id)));
            int page = isBuiltInClockWidget(id) ? 0 : Math.max(0,
                Math.min(WorkspaceLayout.MAX_PAGES - 1,
                    store.getInt("page_" + id, currentWorkspacePage())));
            int columns = workspaceGridColumns(page);
            int rows = workspaceGridRows(page);
            int capacity = columns * rows;
            int column = Math.max(0, Math.min(columns - 1, store.getInt("column_" + id, defaultIndex % columns)));
            int row = Math.max(0, Math.min(rows - 1, store.getInt("row_" + id, (defaultIndex % Math.max(1, capacity)) / columns)));
            int cellWidth = Math.max(dp(1), pageWidth / columns);
            int cellHeight = workspaceGridCellHeightPx(rows);
            if (isBuiltInClockWidget(id)) {
                width = Math.min(pageWidth, cellWidth * 4);
                height = Math.min(Math.max(cellHeight, workspaceGridBottomPx() - workspaceGridTopPx()), cellHeight * 3);
                // Keep the built-in clock horizontally centered at the top of Home.
                // Its three-column footprint leaves the outer app slots on both sides free.
                column = Math.max(0, (columns - 3) / 2);
                row = 0;
            } else {
                width = snapWidgetWidthPx(width, page);
                height = snapWidgetHeightPx(height, rows);
            }
            int defaultLeft = page * pageWidth + column * cellWidth;
            int defaultTop = dp(8) + row * cellHeight;
            int left = store.contains("x_" + id) ? store.getInt("x_" + id, defaultLeft) : defaultLeft;
            int top = store.contains("y_" + id) ? store.getInt("y_" + id, defaultTop) : defaultTop;
            if (!store.contains("x_" + id) && widgetContainer.getWidth() > 0
                    && widgetContainer.getHeight() > 0) {
                boolean foundFreeSpot = false;
                int pageCount = Math.max(1, widgetContainer.getWidth() / Math.max(1, pageWidth));
                for (int candidatePage = 0; candidatePage < pageCount && !foundFreeSpot; candidatePage++) {
                    for (int candidateRow = 0; candidateRow < rows && !foundFreeSpot; candidateRow++) {
                        for (int candidateColumn = 0; candidateColumn < columns; candidateColumn++) {
                            int candidateLeft = candidatePage * pageWidth + candidateColumn * cellWidth;
                            int candidateTop = dp(8) + candidateRow * cellHeight;
                            if (candidateLeft + width <= (candidatePage + 1) * pageWidth
                                    && candidateTop + height <= widgetContainer.getHeight()
                                    && isWidgetPlacementFree(candidateLeft, candidateTop, width, height, id)) {
                                left = candidateLeft;
                                top = candidateTop;
                                page = candidatePage;
                                column = candidateColumn;
                                row = candidateRow;
                                foundFreeSpot = true;
                                break;
                            }
                        }
                    }
                }
                if (foundFreeSpot) {
                    store.edit().putInt("page_" + id, page).putInt("column_" + id, column)
                        .putInt("row_" + id, row).putInt("x_" + id, left).putInt("y_" + id, top).apply();
                }
            }
            if (isBuiltInClockWidget(id)) {
                width = Math.min(pageWidth, Math.max(dp(1), pageWidth * 3 / columns));
                height = Math.min(Math.max(cellHeight, workspaceGridBottomPx() - workspaceGridTopPx()), Math.max(dp(1), cellHeight * 2));
                left = page * pageWidth + Math.max(0, (columns - 3) / 2) * cellWidth;
                top = workspaceGridTopPx();
                if (!reserveBuiltInClockFootprint(page, left, top, width, height)) {
                    android.util.Log.w("QRierrM", "Could not reserve the top-centered 3x2 clock area; preserving existing Home shortcuts.");
                }
            } else {
                width = snapWidgetWidthPx(width, page);
                height = snapWidgetHeightPx(height, rows);
                left = snapWidgetLeftPx(left, page, width);
                top = snapWidgetTopPx(top, rows, height);
            }

            // Older saved widget coordinates may predate app/widget collision checks.
            // Revalidate every restored position before adding the frame to Home.
            if (!isWidgetPlacementFree(left, top, width, height, id)) {
                boolean restoredToFreeCell = false;
                int availableWorkspaceWidth = widgetContainer.getWidth() > 0
                    ? widgetContainer.getWidth()
                    : pageWidth * Math.max(1, workspacePageCountIncludingWidgets());
                int pageCount = Math.max(1, Math.min(WorkspaceLayout.MAX_PAGES,
                    (availableWorkspaceWidth + pageWidth - 1) / Math.max(1, pageWidth)));
                for (int candidatePage = 0; candidatePage < pageCount && !restoredToFreeCell; candidatePage++) {
                    int candidateColumns = workspaceGridColumns(candidatePage);
                    int candidateRows = workspaceGridRows(candidatePage);
                    int candidateCellWidth = Math.max(dp(1), pageWidth / candidateColumns);
                    int candidateCellHeight = workspaceGridCellHeightPx(candidateRows);
                    int candidateWidth = isBuiltInClockWidget(id)
                        ? Math.min(pageWidth, pageWidth * 3 / candidateColumns)
                        : snapWidgetWidthPx(width, candidatePage);
                    int candidateHeight = isBuiltInClockWidget(id)
                        ? Math.min(Math.max(dp(1), workspaceGridCellHeightPx(candidateRows) * 2), Math.max(dp(1), workspaceGridBottomPx() - workspaceGridTopPx()))
                        : snapWidgetHeightPx(height, candidateRows);
                    for (int candidateRow = candidateRows - 1; candidateRow >= 0 && !restoredToFreeCell; candidateRow--) {
                        for (int candidateColumn = 0; candidateColumn < candidateColumns; candidateColumn++) {
                            int candidateLeft = candidatePage * pageWidth + candidateColumn * candidateCellWidth;
                            int candidateTop = workspaceGridTopPx() + candidateRow * candidateCellHeight;
                            if (candidateLeft + candidateWidth <= (candidatePage + 1) * pageWidth
                                    && candidateTop + candidateHeight <= workspaceGridBottomPx()
                                    && isWidgetPlacementFree(candidateLeft, candidateTop,
                                        candidateWidth, candidateHeight, id)) {
                                page = candidatePage;
                                columns = candidateColumns;
                                rows = candidateRows;
                                cellWidth = candidateCellWidth;
                                cellHeight = candidateCellHeight;
                                width = candidateWidth;
                                height = candidateHeight;
                                left = candidateLeft;
                                top = candidateTop;
                                restoredToFreeCell = true;
                                break;
                            }
                        }
                    }
                }
                if (!restoredToFreeCell) {
                    android.util.Log.w("QRierrM", "Widget " + id
                        + " was not restored because no collision-free Home area is available.");
                    return;
                }
            }

            int snappedColumn = Math.max(0, Math.min(columns - 1,
                (left - page * pageWidth) / Math.max(1, cellWidth)));
            int snappedRow = Math.max(0, Math.min(rows - 1,
                (top - workspaceGridTopPx()) / Math.max(1, cellHeight)));
            store.edit().putInt("page_" + id, page).putInt("column_" + id, snappedColumn)
                .putInt("row_" + id, snappedRow).putInt("x_" + id, left).putInt("y_" + id, top).apply();
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height);
            params.leftMargin = left;
            params.topMargin = top;
            widgetContainer.addView(frame, params);
            frame.setVisibility(View.VISIBLE);
            frame.requestLayout();
            widgetContainer.requestLayout();
        } else if (widgetContainer instanceof LinearLayout) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, height);
            params.gravity = Gravity.CENTER_HORIZONTAL;
            params.bottomMargin = dp(8);
            widgetContainer.addView(frame, params);
        }
    }

    private int workspaceSlotForPackage(String packageName, int page) {
        int columns = workspaceGridColumns(page);
        int capacity = workspaceGridCapacity(page);
        android.content.SharedPreferences store = workspacePreferences();
        java.util.List<String> pagePackages = new java.util.ArrayList<>();
        for (String candidate : orderedHomePackages())
            if (homePageFor(candidate) == page) pagePackages.add(candidate);
        java.util.List<String> order = orderedHomePackages();
        java.util.Collections.sort(pagePackages, (left, right) -> {
            int leftSlot = store.getInt("home_slot_" + left, -1);
            int rightSlot = store.getInt("home_slot_" + right, -1);
            if (leftSlot >= 0 && rightSlot >= 0 && leftSlot != rightSlot)
                return Integer.compare(leftSlot, rightSlot);
            if (leftSlot >= 0) return -1;
            if (rightSlot >= 0) return 1;
            return Integer.compare(order.indexOf(left), order.indexOf(right));
        });
        String[] slots = new String[capacity];
        for (int index = 0; index < pagePackages.size(); index++) {
            String candidate = pagePackages.get(index);
            int requested = store.getInt("home_slot_" + candidate, -1);
            int slot = requested >= 0 && requested < capacity && slots[requested] == null
                ? requested : index;
            while (slot < capacity && slots[slot] != null) slot++;
            if (slot < capacity) slots[slot] = candidate;
        }
        for (int slot = 0; slot < slots.length; slot++)
            if (packageName.equals(slots[slot])) return slot;
        return -1;
    }

    private boolean isWorkspaceSlotBlockedByWidget(int page, int slot) {
        if (widgetContainer == null || slot < 0) return false;
        int columns = workspaceGridColumns(page);
        int rows = workspaceGridRows(page);
        if (slot >= columns * rows) return false;
        int pageWidth = launcherPageWidthPx();
        int cellWidth = Math.max(1, pageWidth / columns);
        int cellHeight = workspaceGridCellHeightPx(rows);
        int left = page * pageWidth + (slot % columns) * cellWidth;
        int top = workspaceGridTopPx() + (slot / columns) * cellHeight;
        android.graphics.Rect cell = new android.graphics.Rect(left, top,
            left + cellWidth, top + cellHeight);
        for (int i = 0; i < widgetContainer.getChildCount(); i++) {
            View child = widgetContainer.getChildAt(i);
            if (!(child instanceof FrameLayout) || child.getTag() == null
                    || !String.valueOf(child.getTag()).startsWith("qrierr_widget_")) continue;
            ViewGroup.LayoutParams raw = child.getLayoutParams();
            if (!(raw instanceof FrameLayout.LayoutParams)) continue;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) raw;
            int width = child.getWidth() > 0 ? child.getWidth() : lp.width;
            int height = child.getHeight() > 0 ? child.getHeight() : lp.height;
            if (width <= 0 || height <= 0) continue;
            android.graphics.Rect occupied = new android.graphics.Rect(lp.leftMargin, lp.topMargin,
                lp.leftMargin + width, lp.topMargin + height);
            if (android.graphics.Rect.intersects(cell, occupied)) return true;
        }
        return false;
    }

    private int findAvailableWorkspaceSlotFromBottomLeft(int page, String excludedPackage) {
        int columns = workspaceGridColumns(page);
        int rows = workspaceGridRows(page);
        boolean[] occupied = new boolean[columns * rows];
        for (String packageName : orderedHomePackages()) {
            if (packageName == null || packageName.equals(excludedPackage) || homePageFor(packageName) != page)
                continue;
            int existingSlot = workspaceSlotForPackage(packageName, page);
            if (existingSlot >= 0 && existingSlot < occupied.length) occupied[existingSlot] = true;
        }
        for (int slot = 0; slot < occupied.length; slot++)
            if (isWorkspaceSlotBlockedByWidget(page, slot)) occupied[slot] = true;
        return WorkspaceLayout.findAvailableSlotFromBottomLeft(occupied, columns, rows);
    }

    private boolean isWidgetPlacementFree(int left, int top, int width, int height, int excludedWidgetId) {
        if (width <= 0 || height <= 0) return false;
        int pageWidth = launcherPageWidthPx();
        int availableWorkspaceWidth = widgetContainer != null && widgetContainer.getWidth() > 0
            ? widgetContainer.getWidth()
            : pageWidth * Math.max(1, workspacePageCountIncludingWidgets());
        if (left < 0 || top < workspaceGridTopPx() || left + width > availableWorkspaceWidth
                || top + height > workspaceGridBottomPx()) return false;
        android.graphics.Rect candidate = new android.graphics.Rect(left, top, left + width, top + height);
        for (int i = 0; widgetContainer != null && i < widgetContainer.getChildCount(); i++) {
            View child = widgetContainer.getChildAt(i);
            if (!(child instanceof FrameLayout) || child.getTag() == null) continue;
            String tag = String.valueOf(child.getTag());
            if (!tag.startsWith("qrierr_widget_") || tag.equals("qrierr_widget_" + excludedWidgetId)) continue;
            ViewGroup.LayoutParams raw = child.getLayoutParams();
            if (!(raw instanceof FrameLayout.LayoutParams)) continue;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) raw;
            int occupiedWidth = child.getWidth() > 0 ? child.getWidth() : lp.width;
            int occupiedHeight = child.getHeight() > 0 ? child.getHeight() : lp.height;
            android.graphics.Rect occupied = new android.graphics.Rect(lp.leftMargin, lp.topMargin,
                lp.leftMargin + occupiedWidth, lp.topMargin + occupiedHeight);
            if (android.graphics.Rect.intersects(candidate, occupied)) return false;
        }
        for (String packageName : orderedHomePackages()) {
            int appPage = homePageFor(packageName);
            int columns = workspaceGridColumns(appPage);
            int rows = workspaceGridRows(appPage);
            int slot = workspaceSlotForPackage(packageName, appPage);
            if (slot < 0) continue;
            int cellWidth = Math.max(1, pageWidth / columns);
            int cellHeight = workspaceGridCellHeightPx(rows);
            int appColumn = slot % columns;
            int appRow = slot / columns;
            int appLeft = appPage * pageWidth + appColumn * cellWidth;
            int appTop = dp(8) + appRow * cellHeight;
            android.graphics.Rect occupied = new android.graphics.Rect(appLeft, appTop,
                appLeft + cellWidth, appTop + cellHeight);
            if (android.graphics.Rect.intersects(candidate, occupied)) return false;
        }
        return true;
    }

    private boolean startWidgetDrag(FrameLayout frame, int id) {
        if (isWorkspaceLocked()) return false;
        setWorkspaceEditMode(true);
        android.content.ClipData data = android.content.ClipData.newPlainText("qrierr-widget", String.valueOf(id));
        View.DragShadowBuilder shadow = new View.DragShadowBuilder(frame);
        if (Build.VERSION.SDK_INT >= 24) return frame.startDragAndDrop(data, shadow, null, 0);
        return frame.startDrag(data, shadow, null, 0);
    }

    private boolean handleWidgetCanvasDrag(View target, android.view.DragEvent event, int pageWidth) {
        if (isWorkspaceLocked()) return false;
        boolean widgetDrag = event.getClipDescription() != null
            && "qrierr-widget".contentEquals(event.getClipDescription().getLabel());
        if (event.getAction() == android.view.DragEvent.ACTION_DRAG_STARTED) return widgetDrag;
        if (!widgetDrag) return false;
        if (event.getAction() == android.view.DragEvent.ACTION_DROP
                && event.getClipData() != null && event.getClipData().getItemCount() > 0) {
            int id;
            try { id = Integer.parseInt(event.getClipData().getItemAt(0).getText().toString()); }
            catch (Exception error) { return false; }
            View frameView = widgetContainer == null ? null : widgetContainer.findViewWithTag("qrierr_widget_" + id);
            if (!(frameView instanceof FrameLayout)) return false;
            FrameLayout frame = (FrameLayout) frameView;
            int proposedLeft = Math.round(event.getX() - frame.getWidth() / 2f);
            int page = Math.max(0, Math.min(WorkspaceLayout.MAX_PAGES - 1,
                Math.max(0, proposedLeft + frame.getWidth() / 2) / Math.max(1, pageWidth)));
            int columns = workspaceGridColumns(page);
            int rows = workspaceGridRows(page);
            int cellWidth = workspaceGridCellWidthPx(page);
            int cellHeight = workspaceGridCellHeightPx(rows);
            int width = snapWidgetWidthPx(frame.getWidth(), page);
            int height = snapWidgetHeightPx(frame.getHeight(), rows);
            int left = snapWidgetLeftPx(proposedLeft, page, width);
            int top = snapWidgetTopPx(Math.round(event.getY() - height / 2f), rows, height);
            int localX = left - page * pageWidth;
            if (localX + width > pageWidth
                    || !isWidgetPlacementFree(left, top, width, height, id)) {
                showMessage(isIndonesian()
                    ? "Area tersebut sudah ditempati atau tidak cukup untuk widget."
                    : "That area is occupied or too small for this widget.");
                return false;
            }
            int column = Math.max(0, Math.min(columns - 1, localX / cellWidth));
            int row = Math.max(0, Math.min(rows - 1, (top - workspaceGridTopPx()) / Math.max(1, cellHeight)));
            android.content.SharedPreferences store = widgetPreferences();
            if (!store.edit().putInt("page_" + id, page).putInt("column_" + id, column)
                    .putInt("row_" + id, row).putInt("x_" + id, left).putInt("y_" + id, top).commit()) {
                showMessage(isIndonesian() ? "Posisi widget gagal disimpan." : "Widget position could not be saved.");
                return false;
            }
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) frame.getLayoutParams();
            params.width = width;
            params.height = height;
            params.leftMargin = left;
            params.topMargin = top;
            frame.setLayoutParams(params);
            frame.requestLayout();
            widgetContainer.requestLayout();
            showWidgetEditControls(frame);
            return true;
        }
        return widgetDrag;
    }

    private void applyWidgetFrameSize(AppWidgetHostView view, int widthProgress, int heightProgress) {
        int available = Math.max(dp(160), getResources().getDisplayMetrics().widthPixels - dp(32));
        int width = Math.max(dp(140), Math.min(available, available * (35 + widthProgress * 65 / 100) / 100));
        int height = dp(100 + heightProgress * 3);
        view.setMinimumHeight(height);
        ViewGroup.LayoutParams current = view.getLayoutParams();
        if (current == null || current.width != width || current.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.gravity = Gravity.CENTER;
            view.setLayoutParams(params);
        }
        view.requestLayout();
        try {
            float density = getResources().getDisplayMetrics().density;
            int widthDp = Math.max(1, Math.round(width / density));
            int heightDp = Math.max(1, Math.round(height / density));
            android.os.Bundle options = new android.os.Bundle();
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp);
            AppWidgetManager.getInstance(this).updateAppWidgetOptions(view.getAppWidgetId(), options);
        } catch (Exception error) {
            android.util.Log.w("QRierrM", "Widget provider could not receive its resized bounds.", error);
        }
    }

    /**
     * The built-in Home clock is rendered natively by the launcher rather than
     * relying on Android's external AppWidget bind/host permission flow. This
     * guarantees that the clock is present on first launch and after every render.
     */
    private void ensureNativeClockView() {
        if (widgetContainer == null) return;
        final int id = NATIVE_CLOCK_WIDGET_ID;
        if (widgetContainer.findViewWithTag("qrierr_widget_" + id) != null) return;

        int pageWidth = Math.max(dp(160), launcherPageWidthPx());
        int columns = Math.max(4, workspaceGridColumns(0));
        int rows = Math.max(2, workspaceGridRows(0));
        int cellWidth = Math.max(dp(1), pageWidth / columns);
        int cellHeight = Math.max(dp(1), workspaceGridCellHeightPx(rows));
        int width = Math.min(pageWidth, cellWidth * 4);
        int height = Math.min(Math.max(cellHeight, workspaceGridBottomPx() - workspaceGridTopPx()),
            Math.max(dp(1), cellHeight * 3));
        int defaultLeft = Math.max(0, (pageWidth - width) / 2);
        int defaultTop = workspaceGridTopPx();
        android.content.SharedPreferences geometry = widgetPreferences();
        int page = Math.max(0, Math.min(WorkspaceLayout.MAX_PAGES - 1,
            geometry.getInt("page_" + id, 0)));
        int left = geometry.getInt("x_" + id, page * pageWidth + defaultLeft);
        int top = geometry.getInt("y_" + id, defaultTop);
        left = Math.max(page * pageWidth, Math.min((page + 1) * pageWidth - width, left));
        top = Math.max(workspaceGridTopPx(), Math.min(workspaceGridBottomPx() - height, top));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setPadding(dp(8), dp(4), dp(8), dp(4));
        int clockInk;
        try { clockInk = Color.parseColor(prefs.uiColor()); }
        catch (Exception ignored) { clockInk = ACCENT; }
        int clockBackground = prefs.uiBackgroundColor();
        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setGravity(Gravity.CENTER);
        android.widget.TextClock time = new android.widget.TextClock(this);
        time.setFormat12Hour("h:mm");
        time.setFormat24Hour("HH:mm");
        time.setTextColor(clockInk);
        time.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 42);
        time.setGravity(Gravity.CENTER);
        time.setIncludeFontPadding(false);
        timeRow.addView(time, new LinearLayout.LayoutParams(-2, -2));
        android.widget.TextClock amPm = new android.widget.TextClock(this);
        amPm.setFormat12Hour("a");
        amPm.setFormat24Hour("");
        amPm.setTextColor(clockInk);
        amPm.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11);
        amPm.setGravity(Gravity.CENTER);
        amPm.setIncludeFontPadding(false);
        LinearLayout.LayoutParams amPmParams = new LinearLayout.LayoutParams(-2, -2);
        amPmParams.leftMargin = dp(5);
        amPmParams.topMargin = dp(12);
        timeRow.addView(amPm, amPmParams);
        if (android.text.format.DateFormat.is24HourFormat(this)) amPm.setVisibility(View.GONE);
        TextView divider = new TextView(this);
        divider.setBackgroundColor(clockInk);
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, dp(1));
        dividerParams.topMargin = dp(8);
        dividerParams.bottomMargin = dp(7);
        android.widget.TextClock date = new android.widget.TextClock(this);
        date.setFormat12Hour("yyyy, MMMM d");
        date.setFormat24Hour("yyyy, MMMM d");
        date.setTextColor(clockInk);
        date.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13);
        date.setGravity(Gravity.CENTER);
        date.setIncludeFontPadding(false);
        content.addView(timeRow, new LinearLayout.LayoutParams(-1, 0, 1f));
        content.addView(divider, dividerParams);
        content.addView(date, new LinearLayout.LayoutParams(-1, -2));
        int clockSurface = prefs.uiBackgroundColor();
        int clockAlpha = prefs.uiBackgroundOpacity() * 255 / 100;
        content.setBackgroundColor(Color.argb(clockAlpha,
            Color.red(clockSurface), Color.green(clockSurface), Color.blue(clockSurface)));

        // Use the same widget frame, long-press drag, resize handles, and delete
        // control as Android widgets. The clock is a native View, not a fake
        // AppWidgetHostView, but it participates in the exact same workspace layer.
        FrameLayout frame = createWidgetFrame(content, id);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height);
        params.leftMargin = left;
        params.topMargin = top;
        if (!geometry.contains("x_" + id)) {
            reserveBuiltInClockFootprint(page, left, top, width, height);
            geometry.edit().putInt("page_" + id, page).putInt("x_" + id, left)
                .putInt("y_" + id, top).putInt("width_" + id, 75)
                .putInt("height_" + id, 0).commit();
        }
        widgetContainer.addView(frame, params);
        frame.setVisibility(View.VISIBLE);
        frame.requestLayout();
        widgetContainer.requestLayout();
    }

    private void ensureDefaultClockWidget() {
        // The built-in clock is a native launcher view and needs no AppWidget
        // allocation, bind permission, provider callback, or host lifecycle.
        ensureNativeClockView();
    }

    private void restoreAndroidWidgets() {
        if (widgetContainer == null) return;
        android.content.SharedPreferences widgetPrefs = widgetPreferences();
        java.util.Set<String> stored = widgetPrefs.getStringSet("ids", new java.util.HashSet<>());
        java.util.Set<String> ids = stored == null ? new java.util.HashSet<>() : new java.util.HashSet<>(stored);
        java.util.Set<String> remaining = new java.util.HashSet<>(ids);
        java.util.List<String> orderedIds = orderedWidgetIds(ids);
        android.content.SharedPreferences.Editor cleanup = widgetPrefs.edit();
        boolean changed = false;
        for (String value : orderedIds) {
            final int id;
            try {
                id = Integer.parseInt(value);
                if (id <= 0) throw new NumberFormatException("Widget ID must be positive.");
            } catch (RuntimeException malformed) {
                android.util.Log.w("QRierrM", "Discarding malformed saved widget ID: " + value, malformed);
                remaining.remove(value);
                cleanup.remove("width_" + value).remove("height_" + value);
                changed = true;
                continue;
            }
            try {
                if (widgetContainer.findViewWithTag("qrierr_widget_" + id) != null) continue;
                AppWidgetProviderInfo info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
                if (info == null) {
                    remaining.remove(value);
                    cleanup.remove("width_" + id).remove("height_" + id);
                    try { widgetHost.deleteAppWidgetId(id); }
                    catch (Exception deleteError) { android.util.Log.w("QRierrM", "Could not release stale widget ID " + id, deleteError); }
                    changed = true;
                    continue;
                }
                // The built-in clock is now rendered by ensureNativeClockView().
                // Do not restore legacy AppWidget instances over that native view.
                if (info.provider != null
                        && info.provider.getClassName().equals(QRierrClockWidgetProvider.class.getName()))
                    continue;
                AppWidgetHostView view = widgetHost.createView(this, id, info);
                if (view == null) throw new IllegalStateException("Widget host returned no view.");
                view.setAppWidget(id, info);
                applyStoredWidgetSize(view, id);
                FrameLayout frame = createWidgetFrame(view, id);
                addWidgetFrameToContainer(frame, id);
                if (widgetContainer.findViewWithTag("qrierr_widget_" + id) == frame)
                    refreshBuiltInClockWidget(id);
            } catch (Exception error) {
                // Retain valid IDs when host creation fails so a later activity start can retry.
                android.util.Log.w("QRierrM", "Unable to restore widget " + value + "; it will be retried.", error);
            }
        }
        if (changed) {
            java.util.List<String> remainingOrder = new java.util.ArrayList<>(orderedIds);
            remainingOrder.retainAll(remaining);
            cleanup.putStringSet("ids", remaining)
                .putString("order", android.text.TextUtils.join("\n", remainingOrder));
            if (!cleanup.commit()) android.util.Log.e("QRierrM", "Could not persist stale widget cleanup.");
        }
    }


    private void renderFolderDockRows() {
        java.util.Set<String> folders = prefs.folderNames();
        if (folders.isEmpty()) return;
        TextView heading = label(isIndonesian() ? "Folder" : "Folders", 14, true, foreground);
        heading.setPadding(0, dp(8), 0, dp(4));
        root.addView(heading);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        java.util.List<String> names = new ArrayList<>(folders);
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        for (String folder : names) {
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            FrameLayout preview = new FrameLayout(this);
            preview.setBackground(round(prefs.isDark() ? Color.rgb(48,42,36) : Color.rgb(235,229,221), 15));
            java.util.List<ResolveInfo> members = new ArrayList<>();
            java.util.Set<String> packageNames = prefs.packagesInFolder(folder);
            for (ResolveInfo candidate : apps) if (packageNames.contains(candidate.activityInfo.packageName)) members.add(candidate);
            Collections.sort(members, Comparator.comparing(a -> appLabel(a).toLowerCase(Locale.ROOT)));
            for (int i = 0; i < Math.min(4, members.size()); i++) {
                int cellSize = dp(26);
                boolean stackStyle = modeContentPreferences().getBoolean("group_stack_style", false);
                int left = stackStyle ? dp(10 + i * 4) : (i % 2) * dp(29) + dp(5);
                int top = stackStyle ? dp(9 + i * 3) : (i / 2) * dp(29) + dp(5);
                if (i == 3 && members.size() > 4) {
                    TextView more = label("…", 20, true, ACCENT);
                    more.setGravity(Gravity.CENTER);
                    FrameLayout.LayoutParams moreLp = new FrameLayout.LayoutParams(cellSize, cellSize);
                    moreLp.leftMargin = left; moreLp.topMargin = top;
                    preview.addView(more, moreLp);
                } else {
                    ImageView mini = appIcon(members.get(i), 25);
                    FrameLayout.LayoutParams miniLp = new FrameLayout.LayoutParams(cellSize, cellSize);
                    miniLp.leftMargin = left; miniLp.topMargin = top;
                    preview.addView(mini, miniLp);
                }
            }
            item.addView(preview, new LinearLayout.LayoutParams(dp(68), dp(68)));
            TextView name = label(folder, 11, true, foreground);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(1);
            item.addView(name, new LinearLayout.LayoutParams(dp(76), dp(22)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(80), dp(96));
            lp.rightMargin = dp(6);
            row.addView(item, lp);
            item.setOnClickListener(v -> openFolder(folder));
            item.setOnLongClickListener(v -> { showFolderActions(folder); return true; });
            item.setOnDragListener((v, event) -> {
                if (event.getAction() == android.view.DragEvent.ACTION_DROP && event.getClipData() != null) {
                    String packageName = event.getClipData().getItemAt(0).getText().toString();
                    if (!assignPackagesToFolder(folder, packageName)) return false;
                    refreshVisibleAppsWithoutFlicker();
                    return true;
                }
                return true;
            });
        }
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(row);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, dp(52)));
        java.util.Set<String> dock = prefs.dockFolders();
        if (!dock.isEmpty()) {
            TextView dockTitle = label("Dock", 13, true, ACCENT);
            dockTitle.setPadding(0, dp(5), 0, dp(3));
            root.addView(dockTitle);
            LinearLayout dockRow = new LinearLayout(this);
            java.util.List<String> dockNames = new java.util.ArrayList<>(dock);
            Collections.sort(dockNames, String.CASE_INSENSITIVE_ORDER);
            for (String folder : dockNames) {
                if (!folders.contains(folder)) continue;
                TextView item = label("▣", 22, true, ACCENT);
                item.setGravity(Gravity.CENTER);
                item.setBackground(round(prefs.isDark() ? Color.rgb(49,43,37) : Color.rgb(235,229,221), 12));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(76), dp(54));
                lp.rightMargin = dp(7);
                dockRow.addView(item, lp);
                item.setOnClickListener(v -> openFolder(folder));
                item.setOnLongClickListener(v -> { showFolderActions(folder); return true; });
            }
            HorizontalScrollView dockScroll = new HorizontalScrollView(this);
            dockScroll.setHorizontalScrollBarEnabled(false);
            dockScroll.addView(dockRow);
            root.addView(dockScroll, new LinearLayout.LayoutParams(-1, dp(60)));
        }
    }

    private boolean assignPackagesToFolder(String folder, String... packageNames) {
        if (isWorkspaceLocked() || folder == null || folder.trim().isEmpty()
                || packageNames == null || packageNames.length == 0) return false;
        java.util.Set<String> pinned = homePackages();
        java.util.List<String> order = orderedHomePackages();
        java.util.Map<String, String> previousFolders = new java.util.HashMap<>();
        java.util.Map<String, String> newFolders = new java.util.HashMap<>();
        for (String packageName : packageNames) {
            if (packageName == null || findApp(packageName) == null) {
                showMessage("That application is no longer available.");
                return false;
            }
            if (newFolders.containsKey(packageName)) continue;
            previousFolders.put(packageName, prefs.folderFor(packageName));
            newFolders.put(packageName, folder.trim());
            pinned.remove(packageName);
            order.remove(packageName);
        }
        if (!prefs.setFolderAssignments(newFolders)) {
            showMessage("Could not save folder membership. The workspace was not changed.");
            return false;
        }
        boolean saved = workspacePreferences().edit()
            .putStringSet("home_apps", pinned)
            .putString("home_app_order", android.text.TextUtils.join("\n", order))
            .commit();
        if (!saved) {
            if (!prefs.setFolderAssignments(previousFolders)) {
                showMessage("Workspace update failed. Folder recovery also failed; review folder assignments.");
            } else {
                showMessage("Could not update the workspace. Previous folder assignments were restored.");
            }
            return false;
        }
        return true;
    }

    private interface ChoiceAction { void onChoice(int index); }

    private void showLauncherChoicePanel(String title, String[] choices, int selected, ChoiceAction action) {
        showLauncherChoicePanel(title, choices, selected, action, null);
    }

    private void showLauncherChoicePanel(String title, String[] choices, int selected,
            ChoiceAction action, View anchor) {
        int color = prefs.uiBackgroundColor();
        int alpha = uiBackgroundAlpha();
        int surface = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(36,32,28);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable background = round(surface, 22);
        background.setStroke(uiOutlineStroke(), ACCENT);
        panel.setBackground(background);
        TextView heading = label(title, 17, true, ACCENT);
        heading.setPadding(dp(4), 0, dp(4), dp(10));
        panel.addView(heading);
        AlertDialog dialog = new AnimatedAlertDialogBuilder().setView(panel).create();
        for (int i = 0; i < choices.length; i++) {
            final int index = i;
            TextView row = label(choices[i], 14, true, selected == i ? Color.WHITE : ink);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(11), dp(14), dp(11));
            int rowColor = selected == i ? ACCENT : Color.argb(
                uiBackgroundAlpha(),
                Color.red(color), Color.green(color), Color.blue(color));
            GradientDrawable rowBackground = round(rowColor, 13);
            rowBackground.setStroke(uiOutlineStroke(), ACCENT);
            row.setBackground(rowBackground);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            rowParams.topMargin = dp(5);
            panel.addView(row, rowParams);
            row.setOnClickListener(v -> {
                dialog.dismiss();
                action.onChoice(index);
            });
        }
        dialog.setOnShowListener(d -> {
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                dialog.getWindow().setGravity(Gravity.CENTER);
                dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - dp(32), dp(440)),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            }
        });
        dialog.show();
        enableOutsideTapDismiss(dialog);
        animateDialogEntrance(dialog);
        if (anchor != null) positionDialogNearAnchor(dialog, anchor);
    }

    private void enableOutsideTapDismiss(AlertDialog dialog) {
        if (dialog == null) return;
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        if (dialog.getWindow() == null) return;
        dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
            | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
        dialog.getWindow().getDecorView().setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_OUTSIDE) {
                dialog.dismiss();
                return true;
            }
            return false;
        });
    }

    private final class AnimatedAlertDialogBuilder extends AlertDialog.Builder {
        AnimatedAlertDialogBuilder() { super(MainActivity.this); }

        @Override public AlertDialog show() {
            AlertDialog dialog = super.show();
            animateDialogEntrance(dialog);
            return dialog;
        }

        @Override public AlertDialog create() {
            AlertDialog dialog = super.create();
            dialog.setOnShowListener(ignored -> animateDialogEntrance(dialog));
            return dialog;
        }
    }

    private void animateDialogEntrance(AlertDialog dialog) {
        if (dialog == null || dialog.getWindow() == null) return;
        // Every launcher dialog uses the same live UI palette, including Theme
        // Manager actions, Load Settings, and the color-wheel confirmation UI.
        try {
            GradientDrawable dialogSurface = (GradientDrawable) uiSurfaceDrawable(16);
            dialogSurface.setStroke(Math.max(dp(1), uiOutlineStroke()), uiColorInt());
            dialog.getWindow().setBackgroundDrawable(dialogSurface);
            int buttonInk = colorInt(prefs.uiFontColor(), foreground);
            for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE,
                    AlertDialog.BUTTON_NEUTRAL}) {
                android.widget.Button button = dialog.getButton(which);
                if (button != null) button.setTextColor(uiColorInt());
            }
            if (prefs.isAdaptive()) applyAdaptiveWhiteSurfaceInk(
                (View) dialog.getWindow().getDecorView());
        } catch (Exception ignored) { }
        String animation = prefs == null ? "zoom" : prefs.popupAnimation();
        View decor = dialog.getWindow().getDecorView();
        decor.animate().cancel();
        if ("none".equals(animation)) {
            decor.setAlpha(1f);
            decor.setScaleX(1f);
            decor.setScaleY(1f);
            decor.setTranslationY(0f);
            return;
        }
        decor.setAlpha(0f);
        if ("fade".equals(animation)) {
            decor.setScaleX(1f);
            decor.setScaleY(1f);
            decor.setTranslationY(0f);
            decor.animate().alpha(1f).setDuration(180).start();
        } else if ("slide".equals(animation)) {
            decor.setScaleX(1f);
            decor.setScaleY(1f);
            decor.setTranslationY(dp(22));
            decor.animate().alpha(1f).translationY(0f).setDuration(200).start();
        } else {
            decor.setTranslationY(0f);
            decor.setScaleX(0.94f);
            decor.setScaleY(0.94f);
            decor.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start();
        }
    }

    private void positionDialogNearAnchor(AlertDialog dialog, View anchor) {
        if (dialog == null || anchor == null) return;
        anchor.post(() -> {
            if (!dialog.isShowing() || dialog.getWindow() == null) return;
            int[] location = new int[2];
            anchor.getLocationOnScreen(location);
            android.view.Window window = dialog.getWindow();
            int panelWidth = window.getDecorView().getWidth();
            int panelHeight = window.getDecorView().getHeight();
            if (panelWidth <= 0 || panelHeight <= 0) return;
            int screenWidth = getResources().getDisplayMetrics().widthPixels;
            int screenHeight = getResources().getDisplayMetrics().heightPixels;
            int x = location[0] + anchor.getWidth() / 2 - panelWidth / 2;
            x = Math.max(dp(8), Math.min(screenWidth - panelWidth - dp(8), x));
            int y = location[1] + anchor.getHeight() + dp(6);
            if (y + panelHeight > screenHeight - dp(16)) y = location[1] - panelHeight - dp(6);
            y = Math.max(dp(24), Math.min(screenHeight - panelHeight - dp(24), y));
            window.setGravity(Gravity.TOP | Gravity.LEFT);
            android.view.WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.x = x;
            attributes.y = y;
            window.setAttributes(attributes);
        });
    }

    private void addToFolder(ResolveInfo app) { addToFolder(app, null); }

    private void addToFolder(ResolveInfo app, View anchor) {
        java.util.List<String> names = new ArrayList<>(prefs.folderNames());
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        String[] choices = new String[names.size() + 1];
        choices[0] = isIndonesian() ? "＋ Buat Group baru" : "＋ Create new Group";
        for (int i = 0; i < names.size(); i++) choices[i + 1] = names.get(i);
        showAddToFolderPanel(app, names, anchor);
    }

    private void showAddToFolderPanel(ResolveInfo app, java.util.List<String> names, View anchor) {
        int background = prefs.uiBackgroundColor();
        int alpha = uiBackgroundAlpha();
        int surface = Color.argb(alpha, Color.red(background), Color.green(background), Color.blue(background));
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(36, 32, 28);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable panelBackground = round(surface, 18);
        panelBackground.setStroke(uiOutlineStroke(), ACCENT);
        panel.setBackground(panelBackground);
        TextView title = label(isIndonesian() ? "Tambahkan ke Group" : "Add to Group", 17, true, ACCENT);
        title.setPadding(dp(4), 0, dp(4), dp(10));
        panel.addView(title);
        AlertDialog dialog = new AnimatedAlertDialogBuilder().setView(panel).create();
        LinearLayout create = new LinearLayout(this);
        create.setGravity(Gravity.CENTER_VERTICAL);
        create.setPadding(dp(10), dp(8), dp(10), dp(8));
        create.setBackground(round(Color.argb(alpha, Color.red(background), Color.green(background), Color.blue(background)), 12));
        TextView plus = label("＋", 25, true, ACCENT);
        plus.setGravity(Gravity.CENTER);
        create.addView(plus, new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView createName = label(isIndonesian() ? "Buat Group Baru" : "Create New Group", 14, true, ink);
        LinearLayout.LayoutParams createNameParams = new LinearLayout.LayoutParams(0, -2, 1f);
        createNameParams.leftMargin = dp(10);
        create.addView(createName, createNameParams);
        panel.addView(create);
        create.setOnClickListener(v -> { dialog.dismiss(); createFolderFor(app); });
        for (String folder : names) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(7), dp(10), dp(7));
            row.setBackground(round(Color.argb(alpha, Color.red(background), Color.green(background), Color.blue(background)), 12));
            FrameLayout icon = createFolderIconPreview(folder, 38);
            row.addView(icon, new LinearLayout.LayoutParams(dp(38), dp(38)));
            TextView name = label(folder, 14, true, ink);
            LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0, -2, 1f);
            nameParams.leftMargin = dp(12);
            row.addView(name, nameParams);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            rowParams.topMargin = dp(6);
            panel.addView(row, rowParams);
            row.setOnClickListener(v -> {
                dialog.dismiss();
                if (assignPackagesToFolder(folder, app.activityInfo.packageName))
                    refreshVisibleAppsWithoutFlicker();
            });
        }
        dialog.setOnShowListener(d -> {
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - dp(32), dp(380)),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
                dialog.getWindow().setGravity(Gravity.CENTER);
            }
        });
        dialog.show();
        enableOutsideTapDismiss(dialog);
        animateDialogEntrance(dialog);
        if (anchor != null) positionDialogBesideAnchor(dialog, anchor);
    }

    private void createFolderFor(ResolveInfo app) {
        int background = prefs.uiBackgroundColor();
        int alpha = uiBackgroundAlpha();
        int surface = Color.argb(alpha, Color.red(background), Color.green(background), Color.blue(background));
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(36, 32, 28);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(16), dp(18), dp(14));
        GradientDrawable panelBackground = round(surface, 18);
        panelBackground.setStroke(uiOutlineStroke(), ACCENT);
        panel.setBackground(panelBackground);
        TextView heading = label(isIndonesian() ? "Group Baru" : "New Group", 18, true, ACCENT);
        heading.setPadding(0, 0, 0, dp(10));
        panel.addView(heading);
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextColor(ink);
        input.setHintTextColor(prefs.isDark() ? Color.LTGRAY : Color.GRAY);
        input.setHint(isIndonesian() ? "Nama Group" : "Group Name");
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        input.setBackground(round(prefs.isDark() ? Color.rgb(48, 42, 36) : Color.WHITE, 12));
        panel.addView(input, new LinearLayout.LayoutParams(-1, dp(48)));
        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        TextView cancel = label(isIndonesian() ? "Batal" : "Cancel", 13, true, ink);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(16), dp(10), dp(16), dp(10));
        TextView create = label(isIndonesian() ? "Buat" : "Create", 13, true, Color.WHITE);
        create.setGravity(Gravity.CENTER);
        create.setPadding(dp(18), dp(10), dp(18), dp(10));
        create.setBackground(round(ACCENT, 10));
        LinearLayout.LayoutParams createParams = new LinearLayout.LayoutParams(-2, -2);
        createParams.leftMargin = dp(8);
        buttons.addView(cancel);
        buttons.addView(create, createParams);
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(-1, -2);
        buttonParams.topMargin = dp(12);
        panel.addView(buttons, buttonParams);
        AlertDialog dialog = new AnimatedAlertDialogBuilder().setView(panel).create();
        cancel.setOnClickListener(v -> dialog.dismiss());
        create.setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) { showMessage(isIndonesian() ? "Nama Group tidak boleh kosong." : "Group name cannot be empty."); return; }
            if (name.length() > 32 || name.contains("/") || name.contains("\\")) {
                showMessage(isIndonesian() ? "Nama Group harus 1–32 karakter dan tidak boleh memakai garis miring." : "Group names must be 1–32 characters and cannot contain slashes.");
                return;
            }
            for (String existing : prefs.folderNames()) {
                if (existing.equalsIgnoreCase(name)) {
                    showMessage(isIndonesian() ? "Nama Group tersebut sudah digunakan." : "A Group with that name already exists.");
                    return;
                }
            }
            dialog.dismiss();
            if (!assignPackagesToFolder(name, app.activityInfo.packageName)) return;
            refreshVisibleAppsWithoutFlicker();
        });
        dialog.setOnShowListener(d -> {
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - dp(32), dp(380)),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            }
        });
        dialog.show();
        enableOutsideTapDismiss(dialog);
        animateDialogEntrance(dialog);
    }

    private void openFolder(String folder) { openFolder(folder, null); }

    private void openFolder(String folder, View anchor) {
        java.util.List<ResolveInfo> members = new ArrayList<>();
        for (String packageName : visiblePackagesInFolder(folder)) {
            ResolveInfo app = findApp(packageName);
            if (app != null) members.add(app);
        }
        Collections.sort(members, Comparator.comparing(a -> appLabel(a).toLowerCase(Locale.ROOT)));
        int count = members.size();
        int columns = count <= 1 ? 1 : count <= 4 ? 2 : (int)Math.ceil(Math.sqrt(count));
        int iconSize = Math.max(40, Math.min(76, prefs.iconSizeDp()));
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable groupPanelBackground = (GradientDrawable) uiSurfaceDrawable(22);
        groupPanelBackground.setStroke(uiOutlineStroke(), ACCENT);
        content.setBackground(groupPanelBackground);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int groupInk = prefs.isDark() ? Color.WHITE : Color.rgb(36,32,28);
        TextView title = label(folder, 18, true, ACCENT);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(42), 1f));
        TextView options = label("⋮", 24, true, ACCENT);
        options.setGravity(Gravity.CENTER);
        options.setContentDescription(isIndonesian() ? "Opsi Group" : "Group options");
        header.addView(options, new LinearLayout.LayoutParams(dp(42), dp(42)));
        content.addView(header);
        GridView grid = new GridView(this);
        grid.setNumColumns(columns);
        grid.setHorizontalSpacing(dp(8));
        grid.setVerticalSpacing(dp(8));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setSelector(android.R.color.transparent);
        grid.setVerticalScrollBarEnabled(false);
        grid.setAdapter(new BaseAdapter() {
            public int getCount() { return members.size(); }
            public Object getItem(int position) { return members.get(position); }
            public long getItemId(int position) { return members.get(position).activityInfo.packageName.hashCode() & 0xffffffffL; }
            public View getView(int position, View recycled, ViewGroup parent) {
                ResolveInfo app = members.get(position);
                LinearLayout cell;
                ImageView icon;
                TextView name;
                if (recycled instanceof LinearLayout && recycled.getTag() instanceof AppRowHolder) {
                    cell = (LinearLayout)recycled;
                    AppRowHolder holder = (AppRowHolder)cell.getTag();
                    icon = holder.icon;
                    name = holder.name;
                } else {
                    cell = new LinearLayout(MainActivity.this);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.setGravity(Gravity.CENTER);
                    cell.setPadding(dp(4), dp(7), dp(4), dp(7));
                    icon = new ImageView(MainActivity.this);
                    cell.addView(icon, new LinearLayout.LayoutParams(dp(iconSize), dp(iconSize)));
                    name = label("", 12, false, groupInk);
                    name.setGravity(Gravity.CENTER);
                    name.setMaxLines(2);
                    LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(-1, -2);
                    nameLp.topMargin = dp(5);
                    cell.addView(name, nameLp);
                    cell.setTag(new AppRowHolder(icon, name));
                }
                bindAppIcon(icon, app, iconSize);
                name.setText(appLabel(app));
                cell.setBackgroundColor(Color.TRANSPARENT);
                cell.setOnClickListener(v -> {
                    if (folderDialog != null) folderDialog.dismiss();
                    launch(app);
                });
                cell.setOnLongClickListener(v -> { if (folderDialog != null) folderDialog.dismiss(); appOptions(app, cell); return true; });
                return cell;
            }
        });
        int gridRows = Math.max(1, (count + columns - 1) / columns);
        int screenWidthDp = (int)(getResources().getDisplayMetrics().widthPixels
            / getResources().getDisplayMetrics().density);
        int groupCellWidth = iconSize + 24;
        int groupWidth = Math.min(screenWidthDp - 28,
            Math.max(210, columns * groupCellWidth + 36));
        grid.setColumnWidth(dp(groupCellWidth));
        content.addView(grid, new LinearLayout.LayoutParams(-1,
            dp(Math.max(72, gridRows * (iconSize + 36) + 12))));
        folderDialog = new AnimatedAlertDialogBuilder().setView(content).create();
        options.setOnClickListener(v -> {
            if (folderDialog != null) folderDialog.dismiss();
            showFolderActions(folder);
        });
        folderDialog.setCanceledOnTouchOutside(true);
        folderDialog.show();
        enableOutsideTapDismiss(folderDialog);
        if (folderDialog.getWindow() != null) {
            folderDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            folderDialog.getWindow().setLayout(dp(groupWidth), ViewGroup.LayoutParams.WRAP_CONTENT);
            folderDialog.getWindow().setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        }
        if (anchor != null) positionDialogBesideAnchor(folderDialog, anchor);
    }


    private void showFolderActions(String folder) { showFolderActions(folder, null); }

    private void showFolderActions(String folder, View anchor) {
        if (isWorkspaceLocked()) {
            showMessage(isIndonesian() ? "Home Screen terkunci." : "Home Screen is locked.");
            return;
        }
        boolean docked = prefs.dockFolders().contains(folder);
        String[] actions = new String[]{
            docked ? (isIndonesian() ? "Hapus dari Dock" : "Remove from Dock") : (isIndonesian() ? "Tambahkan ke Dock" : "Add to Dock"),
            isIndonesian() ? "Ganti nama Group" : "Rename Group",
            isIndonesian() ? "Hapus Group dan keluarkan aplikasi" : "Delete Group and remove its apps"
        };
        showLauncherChoicePanel(folder, actions, -1, which -> {
            if (which == 0) {
                if (!prefs.setFolderInDock(folder, !docked)) {
                    showMessage("Could not update Dock membership.");
                    return;
                }
                refreshLauncherCollectionsInPlace(true);
            }
            else if (which == 1) {
                EditText input = new EditText(this); input.setText(folder);
                new AnimatedAlertDialogBuilder().setTitle(isIndonesian() ? "Ganti nama Group" : "Rename Group").setView(input)
                    .setPositiveButton("Save", (dialog, w) -> {
                        String next = input.getText().toString().trim();
                        if (next.isEmpty()) return;
                        if (next.length() > 32 || next.contains("/") || next.contains("\\")) {
                            showMessage("Folder names must be 1–32 characters and cannot contain slashes.");
                            return;
                        }
                        for (String existing : prefs.folderNames()) {
                            if (!existing.equals(folder) && existing.equalsIgnoreCase(next)) {
                                showMessage("A folder with that name already exists.");
                                return;
                            }
                        }
                        if (!prefs.renameFolder(folder, next)) {
                            showMessage("Could not save the folder rename. Existing folder data was preserved.");
                            return;
                        }
                        refreshLauncherCollectionsInPlace(true);
                    }).setNegativeButton("Cancel", null).show();
            } else {
                if (!prefs.deleteFolder(folder)) {
                    showMessage("Could not delete the folder. Existing folder data was preserved.");
                    return;
                }
                refreshLauncherCollectionsInPlace(true);
            }
        }, anchor);
    }

    private String uniqueFolderName(String base) {
        String candidate = base == null ? "Group" : base.trim();
        if (candidate.isEmpty()) candidate = "Group";
        if (candidate.length() > 26) candidate = candidate.substring(0, 26).trim();
        java.util.Set<String> existing = prefs.folderNames();
        String value = candidate;
        int suffix = 2;
        while (containsIgnoreCase(existing, value)) {
            String ending = " " + suffix++;
            int max = Math.max(1, 32 - ending.length());
            value = candidate.substring(0, Math.min(candidate.length(), max)).trim() + ending;
        }
        return value;
    }

    private boolean containsIgnoreCase(java.util.Set<String> values, String target) {
        for (String value : values) if (value.equalsIgnoreCase(target)) return true;
        return false;
    }

    private void installLauncherGesture(View target, ResolveInfo app) {
        final float[] down = new float[2];
        final long[] downAt = new long[1];
        final boolean[] dragging = {false};
        final boolean[] longPressed = {false};
        final Runnable[] pending = new Runnable[1];
        target.setOnClickListener(v -> {
            if (!longPressed[0] && !dragging[0]) launch(app);
            longPressed[0] = false;
            dragging[0] = false;
        });
        target.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    down[0] = event.getRawX();
                    down[1] = event.getRawY();
                    downAt[0] = android.os.SystemClock.uptimeMillis();
                    dragging[0] = false;
                    longPressed[0] = false;
                    pending[0] = () -> {
                        if (!dragging[0]) {
                            longPressed[0] = true;
                            appOptions(app, view);
                        }
                    };
                    gestureHandler.postDelayed(pending[0], android.view.ViewConfiguration.getLongPressTimeout());
                    return false;
                case android.view.MotionEvent.ACTION_MOVE:
                    float dx = event.getRawX() - down[0], dy = event.getRawY() - down[1];
                    int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
                    long held = android.os.SystemClock.uptimeMillis() - downAt[0];
                    if (!dragging[0] && held >= 300 && Math.hypot(dx, dy) > slop) {
                        dragging[0] = true;
                        if (pending[0] != null) gestureHandler.removeCallbacks(pending[0]);
                        android.content.ClipData data = android.content.ClipData.newPlainText("qrierr-package", app.activityInfo.packageName);
                        if (Build.VERSION.SDK_INT >= 24) view.startDragAndDrop(data, new View.DragShadowBuilder(view), null, 0);
                        else view.startDrag(data, new View.DragShadowBuilder(view), null, 0);
                        return true;
                    }
                    return false;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    if (pending[0] != null) gestureHandler.removeCallbacks(pending[0]);
                    return false;
            }
            return false;
        });
    }

    private boolean startAppDrag(View source, ResolveInfo app) {
        android.content.ClipData data = android.content.ClipData.newPlainText(
            "qrierr-package", app.activityInfo.packageName);
        View.DragShadowBuilder shadow = new View.DragShadowBuilder(source);
        if (Build.VERSION.SDK_INT >= 24) return source.startDragAndDrop(data, shadow, null, 0);
        return source.startDrag(data, shadow, null, 0);
    }

    private void attachAppDragGesture(View target, ResolveInfo app) {
        final float[] down = new float[2];
        final long[] downTime = new long[1];
        final boolean[] dragging = new boolean[1];
        final Runnable[] longPress = new Runnable[1];
        target.setOnTouchListener((view, event) -> {
            int action = event.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                down[0] = event.getRawX();
                down[1] = event.getRawY();
                downTime[0] = event.getEventTime();
                dragging[0] = false;
                if (!isWorkspaceLocked()) {
                    longPress[0] = () -> {
                        if (!dragging[0] && view.isAttachedToWindow() && !isWorkspaceLocked()) {
                            setWorkspaceEditMode(true);
                            android.view.ViewParent parent = view.getParent();
                            if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                        }
                    };
                    gestureHandler.postDelayed(longPress[0],
                        android.view.ViewConfiguration.getLongPressTimeout());
                }
                return true;
            }

            if (action == android.view.MotionEvent.ACTION_MOVE && !dragging[0]) {
                float dx = event.getRawX() - down[0];
                float dy = event.getRawY() - down[1];
                float distance = (float) Math.hypot(dx, dy);
                int touchSlop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
                long held = event.getEventTime() - downTime[0];
                long longPressTimeout = android.view.ViewConfiguration.getLongPressTimeout();
                if (!isWorkspaceLocked() && held >= longPressTimeout
                        && distance > touchSlop * 2.5f) {
                    if (longPress[0] != null) gestureHandler.removeCallbacks(longPress[0]);
                    dragging[0] = true;
                    setWorkspaceEditMode(true);
                    android.view.ViewParent parent = view.getParent();
                    if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
                    android.content.ClipData data = android.content.ClipData.newPlainText(
                        "qrierr-package", app.activityInfo.packageName);
                    if (Build.VERSION.SDK_INT >= 24)
                        view.startDragAndDrop(data, new View.DragShadowBuilder(view), null, 0);
                    else
                        view.startDrag(data, new View.DragShadowBuilder(view), null, 0);
                    return true;
                }
                // Let the Apps Screen and workspace pager take ordinary scroll gestures.
                // Only a stationary long-press followed by movement becomes a drag.
                if (distance > touchSlop && held < longPressTimeout) {
                    if (longPress[0] != null) gestureHandler.removeCallbacks(longPress[0]);
                    android.view.ViewParent parent = view.getParent();
                    if (parent != null) parent.requestDisallowInterceptTouchEvent(false);
                    return false;
                }
                return true;
            }

            if (action == android.view.MotionEvent.ACTION_UP
                    || action == android.view.MotionEvent.ACTION_CANCEL) {
                if (longPress[0] != null) {
                    gestureHandler.removeCallbacks(longPress[0]);
                    longPress[0] = null;
                }
                boolean wasDragging = dragging[0];
                long held = event.getEventTime() - downTime[0];
                dragging[0] = false;
                if (action == android.view.MotionEvent.ACTION_UP && !wasDragging) {
                    if (isWorkspaceLocked()) {
                        if (held < android.view.ViewConfiguration.getLongPressTimeout()) launch(app);
                    } else if (held >= android.view.ViewConfiguration.getLongPressTimeout()) {
                        appOptions(app, view);
                    } else {
                        launch(app);
                    }
                }
                return true;
            }
            return true;
        });
    }

    private ResolveInfo findApp(String packageName) {
        for (ResolveInfo item : apps) if (item.activityInfo.packageName.equals(packageName)) return item;
        return null;
    }

    private void startAppDrag(ResolveInfo app, View source) {
        android.content.ClipData data = android.content.ClipData.newPlainText("qrierr-package", app.activityInfo.packageName);
        if (Build.VERSION.SDK_INT >= 24) source.startDragAndDrop(data, new View.DragShadowBuilder(source), null, 0);
        else source.startDrag(data, new View.DragShadowBuilder(source), null, 0);
    }

    private void clearCustomIcon(String packageName) {
        android.content.SharedPreferences iconPrefs = themeIconPreferences();
        String filename = iconPrefs.getString(packageName, null);
        if (!iconPrefs.edit().remove(packageName).commit()) {
            showMessage(isIndonesian() ? "Ikon kustom tidak dapat dihapus." : "Could not clear the custom icon.");
            return;
        }
        customIconCache.evictAll();
        if (filename != null) {
            File directory = themeIconDirectory();
            try {
                File asset = new File(directory, filename);
                if (asset.getCanonicalFile().getParentFile().equals(directory.getCanonicalFile())) asset.delete();
            } catch (Exception error) {
                android.util.Log.w("QRierrM", "Could not remove unused custom icon.", error);
            }
        }
        // Refresh only Icon Manager. Rebuilding Home here flashes the whole window
        // for one frame even though the user is already inside Settings.
        showCustomIconsScreen();
    }

    private void attachSettingsPage(int pageColor) {
        FrameLayout settingsHost = screenRoot;
        if (settingsHost == null || settingsHost.getParent() == null)
            settingsHost = new FrameLayout(this);
        ArrayList<View> previousChildren = new ArrayList<>();
        for (int i = 0; i < settingsHost.getChildCount(); i++)
            previousChildren.add(settingsHost.getChildAt(i));
        screenRoot = settingsHost;
        final FrameLayout targetHost = settingsHost;
        final LinearLayout nextRoot = root;
        // Callers populate the new page immediately after this method returns.
        // Attach it on the next UI-loop turn so the old opaque page remains visible
        // until the replacement has its complete header, controls, and content.
        nextRoot.setAlpha(1f);
        if (targetHost.getParent() == null) setContentView(targetHost);
        targetHost.setBackgroundColor(pageColor);
        targetHost.post(() -> {
            if (isFinishing() || isDestroyed() || root != nextRoot
                    || screenRoot != targetHost) return;
            if (nextRoot.getParent() != targetHost)
                targetHost.addView(nextRoot, new FrameLayout.LayoutParams(-1, -1));
            if (prefs != null && prefs.isAdaptive())
                applyAdaptiveWhiteSurfaceInk(nextRoot);
            if (showingSettings || showingAppManager) addSettingsHomeButton();
            for (View previous : previousChildren) {
                if (previous != nextRoot && previous.getParent() == targetHost)
                    targetHost.removeView(previous);
            }
        });
    }

    private void showCustomIconsScreen() {
        loadApps();
        showingSettings = true;
        showingAppManager = false;
        settingsSubpage = "customicons";
        int page = prefs.uiBackgroundColor();
        int surface = prefs.uiBackgroundColor();
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(38,33,29);
        int muted = prefs.isDark() ? Color.rgb(190,177,164) : Color.rgb(105,91,78);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(16), dp(10));
        root.setBackgroundColor(page);
        attachSettingsPage(page);
        TextView header = label("‹      Icon Manager", 22, true, ink);
        header.setPadding(0, 0, 0, dp(10));
        header.setOnClickListener(v -> showSettings());
        root.addView(header);
        TextView explanation = label(isIndonesian()
            ? "Ubah ikon setiap aplikasi secara terpisah. Ikon kustom berlaku di Simple Mode dan Complete Mode."
            : "Replace each app icon individually. Custom icons work in Simple Mode and Complete Mode.",
            12, false, muted);
        explanation.setPadding(dp(4), 0, dp(4), dp(10));
        root.addView(explanation);
        ListView list = new ListView(this);
        list.setClipToPadding(false);
        list.setPadding(dp(2), 0, dp(2), 0);
        list.setDivider(new ColorDrawable(Color.TRANSPARENT));
        list.setDividerHeight(dp(5));
        list.setCacheColorHint(Color.TRANSPARENT);
        list.setScrollingCacheEnabled(false);
        list.setSmoothScrollbarEnabled(true);
        BaseAdapter adapter = new BaseAdapter() {
            public int getCount() { return apps.size(); }
            public Object getItem(int position) { return apps.get(position); }
            public long getItemId(int position) {
                return apps.get(position).activityInfo.packageName.hashCode() & 0xffffffffL;
            }
            public boolean hasStableIds() { return true; }
            public View getView(int position, View recycled, ViewGroup parent) {
                ResolveInfo app = apps.get(position);
                String packageName = app.activityInfo.packageName;
                LinearLayout row;
                Object[] holder;
                if (recycled instanceof LinearLayout && ((LinearLayout)recycled).getTag() instanceof Object[]) {
                    row = (LinearLayout)recycled;
                    holder = (Object[])row.getTag();
                } else {
                    row = new LinearLayout(MainActivity.this);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(9), dp(8), dp(8), dp(8));
                    GradientDrawable appSelectionBorder = round(surface, 13);
                    appSelectionBorder.setStroke(uiOutlineStroke(), ACCENT);
                    row.setBackground(appSelectionBorder);
                    ImageView icon = new ImageView(MainActivity.this);
                    row.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));
                    TextView name = label("", 13, true, ink);
                    name.setMaxLines(2);
                    LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0, -2, 1f);
                    nameParams.leftMargin = dp(9);
                    row.addView(name, nameParams);
                    LinearLayout actions = new LinearLayout(MainActivity.this);
                    actions.setOrientation(LinearLayout.HORIZONTAL);
                    TextView change = label(isIndonesian() ? "Ganti" : "Change", 11, true, Color.WHITE);
                    change.setGravity(Gravity.CENTER);
                    change.setPadding(dp(8), dp(5), dp(8), dp(5));
                    change.setBackground(round(ACCENT, 8));
                    TextView clear = label(isIndonesian() ? "Hapus" : "Clear", 11, true, muted);
                    clear.setGravity(Gravity.CENTER);
                    clear.setPadding(dp(8), dp(5), dp(8), dp(5));
                    LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(0, dp(34), 1f);
                    actions.addView(change, actionParams);
                    LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(0, dp(34), 1f);
                    clearParams.leftMargin = dp(5);
                    actions.addView(clear, clearParams);
                    row.addView(actions, new LinearLayout.LayoutParams(dp(128), -2));
                    holder = new Object[]{icon, name, change, clear};
                    row.setTag(holder);
                }
                ImageView icon = (ImageView)holder[0];
                TextView name = (TextView)holder[1];
                TextView change = (TextView)holder[2];
                TextView clear = (TextView)holder[3];
                bindAppIcon(icon, app, 42);
                name.setText(appLabel(app));
                boolean customized = themeIconPreferences()
                    .contains(packageName);
                clear.setEnabled(customized);
                clear.setAlpha(customized ? 1f : 0.38f);
                change.setOnClickListener(v -> chooseCustomIcon(app));
                clear.setOnClickListener(v -> { if (customized) clearCustomIcon(packageName); });
                return row;
            }
        };
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    private void populateGroupStylePreview(FrameLayout frame, boolean stack) {
        frame.removeAllViews();
        int previewCount = Math.min(4, apps.size());
        for (int i = 0; i < previewCount; i++) {
            ImageView mini = appIcon(apps.get(i), 25);
            FrameLayout.LayoutParams params;
            if (stack) {
                params = new FrameLayout.LayoutParams(dp(43), dp(43), Gravity.CENTER);
                params.leftMargin = dp(i * 5 - 5);
                params.topMargin = dp(i * 5 - 5);
            } else {
                int gravity = (i % 2 == 0 ? Gravity.LEFT : Gravity.RIGHT)
                    | (i < 2 ? Gravity.TOP : Gravity.BOTTOM);
                params = new FrameLayout.LayoutParams(dp(27), dp(27), gravity);
                params.leftMargin = params.rightMargin = dp(8);
                params.topMargin = params.bottomMargin = dp(8);
            }
            frame.addView(mini, params);
        }
    }

    private void showIconSettings() {
        settingsSubpage = "icons";
        showingSettings = true;
        showingAppManager = false;
        int page = prefs.uiBackgroundColor();
        int surface = prefs.uiBackgroundColor();
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(38,33,29);
        int muted = prefs.isDark() ? Color.rgb(190,177,164) : Color.rgb(105,91,78);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(16), dp(18), dp(12));
        root.setBackgroundColor(page);
        attachSettingsPage(page);
        TextView header = label("‹      " + (isIndonesian() ? "Ikon" : "Icons"), 22, true, ink);
        header.setPadding(0, 0, 0, dp(12));
        header.setOnClickListener(v -> showSettings());
        root.addView(header);

        ScrollView iconScroll = new ScrollView(this);
        iconScroll.setFillViewport(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, dp(12));
        iconScroll.addView(content, new ViewGroup.LayoutParams(-1, -2));
        final boolean[] stackGroupsState = { modeContentPreferences().getBoolean("group_stack_style", false) };

        addSettingsSection(content, isIndonesian() ? "PRATINJAU" : "PREVIEW", surface, ink, muted);
        LinearLayout previews = new LinearLayout(this);
        previews.setOrientation(LinearLayout.HORIZONTAL);
        previews.setGravity(Gravity.CENTER_VERTICAL);
        ResolveInfo sample = apps.isEmpty() ? null : apps.get(0);
        LinearLayout iconColumn = new LinearLayout(this);
        iconColumn.setOrientation(LinearLayout.VERTICAL);
        iconColumn.setGravity(Gravity.CENTER);
        iconColumn.setPadding(dp(5), dp(7), dp(5), dp(7));
        iconColumn.setBackground(round(surface, 14));
        FrameLayout iconFrame = new FrameLayout(this);
        ImageView iconPreview = new ImageView(this);
        final int[] actualIconSize = {Math.min(72, prefs.iconSizeDp())};
        if (sample != null) configureAppIcon(iconPreview, sample, actualIconSize[0]);
        FrameLayout.LayoutParams iconFrameParams = new FrameLayout.LayoutParams(
            dp(actualIconSize[0]), dp(actualIconSize[0]), Gravity.CENTER);
        iconFrame.addView(iconPreview, iconFrameParams);
        iconColumn.addView(iconFrame, new LinearLayout.LayoutParams(dp(76), dp(76)));
        TextView iconCaption = label(isIndonesian() ? "Ukuran Ikon" : "Icon Size", 11, true, ink);
        iconCaption.setGravity(Gravity.CENTER);
        iconColumn.addView(iconCaption);
        previews.addView(iconColumn, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout borderColumn = new LinearLayout(this);
        borderColumn.setOrientation(LinearLayout.VERTICAL);
        borderColumn.setGravity(Gravity.CENTER);
        borderColumn.setPadding(dp(5), dp(7), dp(5), dp(7));
        borderColumn.setBackground(round(surface, 14));
        FrameLayout borderFrame = new FrameLayout(this);
        ImageView borderIcon = new ImageView(this);
        final int[] borderPreviewSize = {Math.min(56, prefs.iconSizeDp())};
        if (sample != null) configureAppIcon(borderIcon, sample, borderPreviewSize[0]);
        borderFrame.addView(borderIcon, new FrameLayout.LayoutParams(
            dp(borderPreviewSize[0]), dp(borderPreviewSize[0]), Gravity.CENTER));
        borderColumn.addView(borderFrame, new LinearLayout.LayoutParams(dp(76), dp(76)));
        TextView borderCaption = label(isIndonesian() ? "Border Ikon" : "Icon Border", 11, true, ink);
        borderCaption.setGravity(Gravity.CENTER);
        borderColumn.addView(borderCaption);
        LinearLayout.LayoutParams borderColumnParams = new LinearLayout.LayoutParams(0, -2, 1f);
        borderColumnParams.leftMargin = dp(4);
        previews.addView(borderColumn, borderColumnParams);

        LinearLayout groupColumn = new LinearLayout(this);
        groupColumn.setOrientation(LinearLayout.VERTICAL);
        groupColumn.setGravity(Gravity.CENTER);
        groupColumn.setPadding(dp(5), dp(7), dp(5), dp(7));
        groupColumn.setBackground(round(surface, 14));
        FrameLayout groupFrame = new FrameLayout(this);
        GradientDrawable groupPreviewSurface = round(prefs.uiBackgroundColor(), 12);
        groupPreviewSurface.setStroke(uiOutlineStroke(), ACCENT);
        groupFrame.setBackground(groupPreviewSurface);
        populateGroupStylePreview(groupFrame, stackGroupsState[0]);
        groupColumn.addView(groupFrame, new LinearLayout.LayoutParams(dp(76), dp(76)));
        TextView groupCaption = label(isIndonesian() ? "Group Stack" : "Group Stack", 11, true, ink);
        groupCaption.setGravity(Gravity.CENTER);
        groupColumn.addView(groupCaption);
        LinearLayout.LayoutParams groupColumnParams = new LinearLayout.LayoutParams(0, -2, 1f);
        groupColumnParams.leftMargin = dp(4);
        previews.addView(groupColumn, groupColumnParams);
        content.addView(previews);

        addSettingsSection(content, isIndonesian() ? "UKURAN & GAYA IKON" : "ICON SIZE & STYLE", surface, ink, muted);
        TextView sizeLabel = label((isIndonesian() ? "Ukuran ikon: " : "Icon Size: ") + prefs.iconSizeDp() + " dp", 15, true, ink);
        content.addView(sizeLabel);
        SeekBar size = new SeekBar(this);
        tintSeekBar(size);
        size.setMax(72);
        size.setProgress(prefs.iconSizeDp() - 24);
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                sizeLabel.setText((isIndonesian() ? "Ukuran ikon: " : "Icon Size: ") + (value + 24) + " dp");
                actualIconSize[0] = Math.min(72, value + 24);
                borderPreviewSize[0] = Math.min(56, value + 24);
                if (sample != null) {
                    configureAppIcon(iconPreview, sample, actualIconSize[0]);
                    configureAppIcon(borderIcon, sample, borderPreviewSize[0]);
                }
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {
                prefs.setIconSizeDp(bar.getProgress() + 24);
                refreshIconSizesInAttachedWorkspace();
            }
        });
        content.addView(size);
        addSettingsRow(content, "◇", isIndonesian() ? "Bentuk ikon" : "Icon Shape",
            new String[]{"Rounded", "Circle", "Square"}[prefs.iconShape()], surface, ink, muted, () -> {
                prefs.setIconShape((prefs.iconShape() + 1) % 3);
                if (sample != null) {
                    configureAppIcon(iconPreview, sample, actualIconSize[0]);
                    configureAppIcon(borderIcon, sample, borderPreviewSize[0]);
                }
                refreshIconDecorationInAttachedWorkspace();
            });
        addSettingsSwitchRow(content, "◌", "Icon Border",
            prefs.iconBorderEnabled(), surface, ink, muted, enabled -> {
                prefs.setIconBorderEnabled(enabled);
                if (sample != null) {
                    configureAppIcon(iconPreview, sample, actualIconSize[0]);
                    configureAppIcon(borderIcon, sample, borderPreviewSize[0]);
                }
                refreshIconDecorationInAttachedWorkspace();
            });

        LinearLayout groupStyleRow = new LinearLayout(this);
        groupStyleRow.setGravity(Gravity.CENTER_VERTICAL);
        groupStyleRow.setPadding(dp(14), dp(11), dp(12), dp(11));
        groupStyleRow.setBackground(round(surface, 15));
        TextView groupGlyph = label("▣", 20, true, ACCENT);
        groupGlyph.setGravity(Gravity.CENTER);
        groupStyleRow.addView(groupGlyph, new LinearLayout.LayoutParams(dp(34), dp(40)));
        LinearLayout groupText = new LinearLayout(this);
        groupText.setOrientation(LinearLayout.VERTICAL);
        TextView groupTitle = label(isIndonesian() ? "Gaya ikon group" : "Group icon style", 14, true, ink);
        groupText.addView(groupTitle);
        TextView groupValue = label(stackGroupsState[0] ? "Stack" : "Grid", 11, false, muted);
        groupText.addView(groupValue);
        LinearLayout.LayoutParams groupTextLp = new LinearLayout.LayoutParams(0, -2, 1f);
        groupTextLp.leftMargin = dp(10);
        groupStyleRow.addView(groupText, groupTextLp);
        groupStyleRow.addView(label("›", 24, false, muted));
        LinearLayout.LayoutParams groupStyleLp = new LinearLayout.LayoutParams(-1, -2);
        groupStyleLp.bottomMargin = dp(7);
        content.addView(groupStyleRow, groupStyleLp);
        groupStyleRow.setOnClickListener(v -> {
            stackGroupsState[0] = !stackGroupsState[0];
            modeContentPreferences().edit().putBoolean("group_stack_style", stackGroupsState[0]).apply();
            groupValue.setText(stackGroupsState[0] ? "Stack" : "Grid");
            populateGroupStylePreview(groupFrame, stackGroupsState[0]);
        });
        root.addView(iconScroll, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    private int[] groupStylePreviewColors() {
        int base;
        try { base = Color.parseColor(prefs.uiColor()); }
        catch (Exception ignored) { base = ACCENT; }
        float[] hsv = new float[3];
        Color.colorToHSV(base, hsv);
        float[] brightness = {1f, 0.80f, 0.62f, 0.46f};
        float[] saturation = {1f, 0.96f, 0.90f, 0.84f};
        int[] colors = new int[brightness.length];
        for (int i = 0; i < colors.length; i++) {
            float[] shade = hsv.clone();
            shade[1] = Math.max(0.18f, Math.min(1f, shade[1] * saturation[i]));
            shade[2] = Math.max(0.12f, Math.min(1f, shade[2] * brightness[i]));
            colors[i] = Color.HSVToColor(shade);
        }
        return colors;
    }

    private void populateGroupStylePreview(FrameLayout preview, boolean stack, int ink) {
        preview.removeAllViews();
        String[] marks = {"1", "2", "3", "4"};
        int[] groupColors = groupStylePreviewColors();
        for (int i = 0; i < marks.length; i++) {
            TextView mini = label(marks[i], 11, true, Color.WHITE);
            mini.setGravity(Gravity.CENTER);
            mini.setBackground(round(groupColors[i], 7));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(32), dp(32));
            if (stack) {
                lp.leftMargin = dp(5 + i * 6);
                lp.topMargin = dp(5 + i * 5);
            } else {
                lp.leftMargin = dp(i % 2 == 0 ? 4 : 40);
                lp.topMargin = dp(i < 2 ? 4 : 40);
            }
            preview.addView(mini, lp);
        }
    }

    private void showBorderSettings() {
        settingsSubpage = "border";
        showingSettings = true;
        showingAppManager = false;
        int page = prefs.uiBackgroundColor();
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(38,33,29);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(20), dp(18), dp(12));
        root.setBackgroundColor(page);
        attachSettingsPage(page);
        TextView header = label("‹      " + (isIndonesian() ? "Border ikon" : "Icon border"), 22, true, ink);
        header.setPadding(0, 0, 0, dp(18));
        header.setOnClickListener(v -> showSettings());
        root.addView(header);
        addSettingsRow(root, "▧", isIndonesian() ? "Impor PNG" : "Import PNG",
            prefs.iconBorderImageUri() == null ? (isIndonesian() ? "Tidak ada" : "None") : (isIndonesian() ? "Terpasang untuk semua ikon" : "Applied to all icons"),
            page, ink, ink, () -> openBorderImagePicker());
        addSettingsRow(root, "×", isIndonesian() ? "Hapus PNG" : "Remove PNG",
            "", page, ink, ink, () -> {
                prefs.setIconBorderImageUri(null);
                cachedBorderUri = null;
                cachedBorderBitmap = null;
            });
        addSettingsRow(root, "◌", isIndonesian() ? "Border warna" : "Color border",
            prefs.iconBorderEnabled() ? (isIndonesian() ? "Aktif" : "On") : (isIndonesian() ? "Nonaktif" : "Off"),
            page, ink, ink, () -> prefs.setIconBorderEnabled(!prefs.iconBorderEnabled()));
        addSettingsRow(root, "◇", isIndonesian() ? "Bentuk ikon" : "Icon shape",
            new String[]{"Rounded", "Circle", "Square"}[prefs.iconShape()], page, ink, ink,
            () -> prefs.setIconShape((prefs.iconShape() + 1) % 3));
        TextView thicknessLabel = label((isIndonesian() ? "Ketebalan outline: " : "Outline thickness: ")
            + String.format(Locale.ROOT, "%.1f", prefs.iconBorderThicknessDp()) + " dp", 14, true, ink);
        thicknessLabel.setPadding(dp(4), dp(12), dp(4), 0);
        root.addView(thicknessLabel);
        SeekBar thickness = new SeekBar(this);
        tintSeekBar(thickness);
        thickness.setMax(7);
        thickness.setProgress(Math.max(0, Math.min(6, Math.round(prefs.iconBorderThicknessDp()) - 1)));
        thickness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                thicknessLabel.setText((isIndonesian() ? "Ketebalan outline: " : "Outline thickness: ")
                    + (value + 1) + ".0 dp");
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {
                prefs.setIconBorderThicknessDp(bar.getProgress() + 1);
            }
        });
        root.addView(thickness);
        addSettingsRow(root, "✎", "UI Color",
            prefs.uiColor(), page, ink, ink, () -> chooseUiColorFromSettings());
    }

    private void applyWallpaperManagerWindowInsets() {
        int color = prefs.uiBackgroundColor();
        getWindow().setStatusBarColor(color);
        getWindow().setNavigationBarColor(color);
        if (Build.VERSION.SDK_INT >= 29) {
            getWindow().setStatusBarContrastEnforced(false);
            getWindow().setNavigationBarContrastEnforced(false);
        }
        int flags = prefs.isDark() ? 0
            : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    private void showWallpaperSettings() {
        wallpaperManagerReturnProtected = false;
        wallpaperOperationFinished = false;
        if (wallpaperManagerProtectionRelease != null)
            gestureHandler.removeCallbacks(wallpaperManagerProtectionRelease);
        wallpaperManagerProtectionRelease = null;
        wallpaperPickerFromSettings = false;
        preserveSettingsOnNextResume = false;
        settingsSubpage = "wallpaper";
        showingSettings = true;
        showingAppManager = false;
        // External pickers may leave fullscreen flags behind. Keep the same stable
        // system-bar insets before constructing the manager's fixed header and scroll area.
        applyWallpaperManagerWindowInsets();
        int page = prefs.uiBackgroundColor();
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(38,33,29);
        int muted = prefs.isDark() ? Color.rgb(190,177,164) : Color.rgb(105,91,78);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(12));
        root.setBackgroundColor(page);
        attachSettingsPage(page);
        TextView header = label(isIndonesian() ? "‹      Pengelola Wallpaper" : "‹      Wallpaper Manager", 22, true, ink);
        header.setPadding(0, 0, 0, dp(12));
        header.setOnClickListener(v -> {
            wallpaperManagerReturnProtected = false;
            wallpaperOperationFinished = false;
            preserveSettingsOnNextResume = false;
            wallpaperPickerFromSettings = false;
            showSettings();
        });
        root.addView(header);
        ScrollView wallpaperScroll = new ScrollView(this) {
            @Override protected void onScrollChanged(int x, int y, int oldX, int oldY) {
                super.onScrollChanged(x, y, oldX, oldY);
                if (!wallpaperManagerReturnProtected) wallpaperManagerScrollY = y;
            }
        };
        wallpaperManagerScrollView = wallpaperScroll;
        wallpaperScroll.setFillViewport(true);
        wallpaperScroll.setVerticalScrollBarEnabled(false);
        wallpaperScroll.setSaveEnabled(true);
        wallpaperScroll.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            if (wallpaperManagerScrollView != wallpaperScroll || !wallpaperManagerReturnProtected)
                return;
            if (wallpaperScroll.getChildCount() == 0 || wallpaperScroll.getHeight() <= 0) return;
            int contentHeight = wallpaperScroll.getChildAt(0).getHeight();
            int maxY = Math.max(0, contentHeight - wallpaperScroll.getHeight());
            int targetY = Math.min(Math.max(0, wallpaperManagerPendingRestoreScrollY), maxY);
            if (wallpaperScroll.getScrollY() != targetY) wallpaperScroll.scrollTo(0, targetY);
            wallpaperManagerScrollY = targetY;
        });
        final int restoreWallpaperScrollY = Math.max(0, wallpaperManagerScrollY);
        LinearLayout wallpaperContent = new LinearLayout(this);
        wallpaperContent.setOrientation(LinearLayout.VERTICAL);
        wallpaperContent.setPadding(0, 0, 0, dp(14));
        wallpaperScroll.addView(wallpaperContent, new ViewGroup.LayoutParams(-1, -2));

        LinearLayout previews = new LinearLayout(this);
        previews.setOrientation(LinearLayout.HORIZONTAL);
        ImageView homePreview = new ImageView(this);
        homePreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        wallpaperHomePreview = homePreview;
        ImageView lockPreview = new ImageView(this);
        lockPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        wallpaperLockPreview = lockPreview;
        bindWallpaperPreview(homePreview, false);
        bindWallpaperPreview(lockPreview, true);
        homePreview.setOnClickListener(v -> showWallpaperPreviewDialog(false));
        lockPreview.setOnClickListener(v -> showWallpaperPreviewDialog(true));
        LinearLayout homeColumn = wallpaperPreviewColumn("Home", homePreview, ink);
        LinearLayout lockColumn = wallpaperPreviewColumn(isIndonesian() ? "Layar kunci" : "Lock screen", lockPreview, ink);
        LinearLayout.LayoutParams col = new LinearLayout.LayoutParams(0, -2, 1f);
        col.rightMargin = dp(6);
        previews.addView(homeColumn, col);
        LinearLayout.LayoutParams col2 = new LinearLayout.LayoutParams(0, -2, 1f);
        col2.leftMargin = dp(6);
        previews.addView(lockColumn, col2);
        wallpaperContent.addView(previews);

        TextView chooseHome = wallpaperAction(isIndonesian() ? "Pilih gambar" : "Choose image", ink);
        TextView clearHome = wallpaperAction(isIndonesian() ? "Hapus wallpaper" : "Clear wallpaper", ink);
        TextView chooseLock = wallpaperAction(isIndonesian() ? "Pilih gambar" : "Choose image", ink);
        TextView clearLock = wallpaperAction(isIndonesian() ? "Hapus wallpaper" : "Clear wallpaper", ink);
        chooseHome.setOnClickListener(v -> chooseWorkspaceWallpaper(false));
        clearHome.setOnClickListener(v -> clearDeviceWallpaper(false));
        chooseLock.setOnClickListener(v -> chooseWorkspaceWallpaper(true));
        clearLock.setOnClickListener(v -> clearDeviceWallpaper(true));
        homeColumn.addView(chooseHome, new LinearLayout.LayoutParams(-1, dp(42)));
        LinearLayout.LayoutParams homeClearLp = new LinearLayout.LayoutParams(-1, dp(38));
        homeClearLp.topMargin = dp(5);
        homeColumn.addView(clearHome, homeClearLp);
        lockColumn.addView(chooseLock, new LinearLayout.LayoutParams(-1, dp(42)));
        LinearLayout.LayoutParams lockClearLp = new LinearLayout.LayoutParams(-1, dp(38));
        lockClearLp.topMargin = dp(5);
        lockColumn.addView(clearLock, lockClearLp);

        {
            if (LauncherPrefs.COMPLETE.equals(prefs.mode()) || LauncherPrefs.SIMPLE.equals(prefs.mode())) {
            addSettingsSection(wallpaperContent, isIndonesian() ? "WALLPAPER LANSKAP" : "LANDSCAPE WALLPAPER", page, ink, muted);
            ImageView landscapePreview = new ImageView(this);
            wallpaperLandscapePreview = landscapePreview;
            landscapePreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
            landscapePreview.setBackgroundColor(prefs.uiBackgroundColor());
            bindLandscapeWallpaperPreview(landscapePreview);
            LinearLayout landscapeColumn = wallpaperPreviewColumn(
                isIndonesian() ? "Lanskap" : "Landscape", landscapePreview, ink);
            wallpaperContent.addView(landscapeColumn, new LinearLayout.LayoutParams(-1, -2));
            TextView chooseLandscape = wallpaperAction(isIndonesian() ? "Pilih wallpaper lanskap" : "Choose landscape wallpaper", ink);
            LinearLayout.LayoutParams chooseLandscapeParams = new LinearLayout.LayoutParams(-1, dp(42));
            chooseLandscapeParams.topMargin = dp(5);
            wallpaperContent.addView(chooseLandscape, chooseLandscapeParams);
            chooseLandscape.setOnClickListener(v -> chooseLandscapeWallpaper());
            TextView clearLandscape = wallpaperAction(isIndonesian() ? "Hapus wallpaper lanskap" : "Clear landscape wallpaper", ink);
            LinearLayout.LayoutParams clearLandscapeParams = new LinearLayout.LayoutParams(-1, dp(38));
            clearLandscapeParams.topMargin = dp(5);
            wallpaperContent.addView(clearLandscape, clearLandscapeParams);
            clearLandscape.setOnClickListener(v -> {
                protectWallpaperManagerReturn();
                prefs.setLandscapeWallpaperUri(null);
                refreshAllBuiltInClockWidgets();
                getSharedPreferences("qrierr_launcher", MODE_PRIVATE).edit()
                    .remove("landscape_wallpaper_position_x")
                    .remove("landscape_wallpaper_position_y")
                    .remove("landscape_wallpaper_zoom")
                    .apply();
                landscapeWallpaperGeneration++;
                activeLandscapeWallpaperDrawable = null;
                cachedLandscapeWallpaperUri = null;
                cachedLandscapeWallpaperBitmap = null;
                if (wallpaperLandscapePreview != null) bindLandscapeWallpaperPreview(wallpaperLandscapePreview);
                // Restore the ordinary Home preview now that Landscape no longer owns it.
                if (wallpaperHomePreview != null) bindWallpaperPreview(wallpaperHomePreview, false);
                // Landscape is launcher-only from this version onward. Do not mutate the
                // system wallpaper when clearing it; Home and Lock remain independent.
                showingSettings = true;
                showingAppManager = false;
                settingsSubpage = "wallpaper";
                wallpaperPickerFromSettings = true;
                // Clearing launcher-only Landscape performs no system wallpaper call.
                gestureHandler.post(this::releaseWallpaperManagerReturnProtectionAfterApply);
            });

            }
        }

        TextView dimLabel = label(titleCaseMenuLabel("Dim Wallpaper: ") + prefs.wallpaperDimOpacity() + "%", 14, true, ink);
        dimLabel.setPadding(dp(4), dp(12), dp(4), 0);
        wallpaperContent.addView(dimLabel);
        SeekBar dim = new SeekBar(this);
        tintSeekBar(dim);
        dim.setMax(100);
        dim.setProgress(prefs.wallpaperDimOpacity());
        dim.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                dimLabel.setText(titleCaseMenuLabel("Dim Wallpaper: ") + value + "%");
                int solid = prefs.wallpaperSolidColor();
                try {
                    if (solid != Color.TRANSPARENT) {
                        homePreview.setImageDrawable(null);
                        homePreview.setBackgroundColor(solid);
                    }
                    if (homeWallpaperDimOverlay != null)
                        homeWallpaperDimOverlay.setAlpha(value / 100f);
                    if (landscapeWallpaperDimOverlay != null)
                        landscapeWallpaperDimOverlay.setAlpha(value / 100f);
                    homePreview.invalidate();
                    if (wallpaperLandscapePreview != null) wallpaperLandscapePreview.invalidate();
                } catch (RuntimeException previewError) {
                    android.util.Log.w("QRierrM", "Wallpaper dim preview update failed.", previewError);
                }
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {
                prefs.setWallpaperDimOpacity(bar.getProgress());
            }
        });
        addSeekBarStepperControls(wallpaperContent, dim, 2, value ->
            prefs.setWallpaperDimOpacity(value));

        LinearLayout solidRow = new LinearLayout(this);
        solidRow.setGravity(Gravity.CENTER_VERTICAL);
        solidRow.setPadding(dp(14), dp(8), dp(12), dp(8));
        GradientDrawable solidBackground = round(prefs.uiBackgroundColor(), 13);
        solidBackground.setStroke(uiOutlineStroke(), ACCENT);
        solidRow.setBackground(solidBackground);
        TextView solid = label(isIndonesian() ? "Warna Solid" : "Solid Color", 13, true, ink);
        solidRow.addView(solid, new LinearLayout.LayoutParams(0, dp(28), 1f));
        View solidSwatch = new View(this);
        solidSwatch.setBackground(round(prefs.wallpaperSolidColor() == Color.TRANSPARENT
            ? ACCENT : prefs.wallpaperSolidColor(), 5));
        solidRow.addView(solidSwatch, new LinearLayout.LayoutParams(dp(28), dp(28)));
        LinearLayout.LayoutParams solidParams = new LinearLayout.LayoutParams(-1, dp(44));
        solidParams.topMargin = dp(12);
        wallpaperContent.addView(solidRow, solidParams);
        solidRow.setOnClickListener(v -> showSolidWallpaperPicker());
        wallpaperContent.addView(new View(this), new LinearLayout.LayoutParams(1, dp(12)));
        root.addView(wallpaperScroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        wallpaperScroll.post(() -> {
            if (wallpaperManagerScrollView == wallpaperScroll)
                wallpaperScroll.scrollTo(0, restoreWallpaperScrollY);
        });
    }

    private void showWallpaperPreviewDialog(boolean lockScreen) {
        int previewBackground = prefs.uiBackgroundColor();
        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackgroundColor(previewBackground);
        image.setAdjustViewBounds(true);
        bindWallpaperPreview(image, lockScreen);
        FrameLayout previewFrame = new FrameLayout(this);
        previewFrame.setBackgroundColor(previewBackground);
        previewFrame.addView(image, new FrameLayout.LayoutParams(-1, -1));
        if (!lockScreen) {
            View shade = new View(this);
            shade.setBackgroundColor(Color.BLACK);
            shade.setAlpha(prefs.wallpaperDimOpacity() / 100f);
            previewFrame.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        }
        AlertDialog dialog = new AnimatedAlertDialogBuilder()
            .setTitle(titleCaseMenuLabel(lockScreen
                ? (isIndonesian() ? "Preview layar kunci" : "Lock screen preview")
                : (isIndonesian() ? "Preview wallpaper Home" : "Home wallpaper preview")))
            .setView(previewFrame)
            .setPositiveButton(isIndonesian() ? "Tutup" : "Close", null)
            .create();
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        animateDialogEntrance(dialog);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(previewBackground));
            dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - dp(32), dp(440)),
                (int)(getResources().getDisplayMetrics().heightPixels * 0.72f));
        }
    }

    private LinearLayout wallpaperPreviewColumn(String title, ImageView preview, int ink) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        TextView label = label(titleCaseMenuLabel(title), 13, true, ink);
        label.setGravity(Gravity.CENTER);
        column.addView(label);
        FrameLayout frame = new FrameLayout(this);
        GradientDrawable border = round(prefs.uiBackgroundColor(), 14);
        border.setStroke(uiOutlineStroke(), ACCENT);
        frame.setBackground(border);
        frame.setPadding(dp(3), dp(3), dp(3), dp(3));
        int screenHeightDp = (int) (getResources().getDisplayMetrics().heightPixels
            / getResources().getDisplayMetrics().density);
        int previewHeightDp = Math.max(160, screenHeightDp / 2);
        frame.addView(preview, new FrameLayout.LayoutParams(-1, dp(previewHeightDp)));
        if ("Home".equals(title) || "Landscape".equals(title) || "Lanskap".equals(title)) {
            View shade = new View(this);
            shade.setBackgroundColor(Color.BLACK);
            shade.setAlpha(prefs.wallpaperDimOpacity() / 100f);
            shade.setClickable(false);
            frame.addView(shade, new FrameLayout.LayoutParams(-1, dp(previewHeightDp)));
            if ("Home".equals(title)) homeWallpaperDimOverlay = shade;
            else landscapeWallpaperDimOverlay = shade;
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(previewHeightDp + 8));
        lp.topMargin = dp(5);
        column.addView(frame, lp);
        return column;
    }

    private TextView wallpaperAction(String text, int ink) {
        TextView action = label(titleCaseMenuLabel(text), 13, true, ink);
        action.setGravity(Gravity.CENTER);
        action.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable bg = round(prefs.uiBackgroundColor(), 13);
        bg.setStroke(uiOutlineStroke(), ACCENT);
        action.setBackground(bg);
        return action;
    }

    private void bindLandscapeWallpaperPreview(ImageView view) {
        final String saved = prefs.landscapeWallpaperUri();
        if (saved == null) {
            view.setTag(null);
            view.setImageDrawable(null);
            view.setBackgroundColor(prefs.uiBackgroundColor());
            return;
        }
        view.setTag(saved);
        if (view.getDrawable() == null && view.getBackground() == null)
            view.setBackgroundColor(prefs.uiBackgroundColor());
        wallpaperExecutor.execute(() -> {
            android.graphics.Bitmap bitmap = loadLandscapeWallpaperBitmap(saved);
            gestureHandler.post(() -> {
                if (!isFinishing() && saved.equals(view.getTag())) {
                    if (bitmap != null) view.setImageBitmap(bitmap);
                    else view.setBackgroundColor(prefs.isDark() ? Color.rgb(48,43,39) : Color.rgb(225,219,211));
                }
            });
        });
    }

    private Drawable landscapeWallpaperBackground(android.graphics.Bitmap bitmap) {
        ColorDrawable shade = new ColorDrawable(Color.BLACK);
        shade.setAlpha(prefs.wallpaperDimOpacity() * 255 / 100);
        android.content.SharedPreferences values = getSharedPreferences("qrierr_launcher", MODE_PRIVATE);
        float offsetX = values.getFloat("landscape_wallpaper_position_x", 0f);
        float offsetY = values.getFloat("landscape_wallpaper_position_y", 0f);
        float zoom = values.getFloat("landscape_wallpaper_zoom", 1f);
        int panoramaPages = Math.max(1, workspacePageCountIncludingWidgets());
        activeLandscapeWallpaperDrawable =
            new LandscapeWallpaperDrawable(bitmap, offsetX, offsetY, zoom, panoramaPages);
        int pageWidth = Math.max(1, launcherPageWidthPx());
        int scrollX = workspacePagerView instanceof HorizontalScrollView
            ? ((HorizontalScrollView) workspacePagerView).getScrollX() : 0;
        int homePages = workspacePageCountIncludingWidgets();
        int maxScroll = Math.max(0, (homePages - 1) * pageWidth);
        activeLandscapeWallpaperDrawable.setPanFraction(maxScroll == 0 ? 0f
            : Math.max(0f, Math.min(1f, scrollX / (float) maxScroll)));
        return new LayerDrawable(new Drawable[]{activeLandscapeWallpaperDrawable, shade});
    }

    private void requestLandscapeWallpaper(LinearLayout pages) {
        final String saved = prefs.landscapeWallpaperUri();
        if (saved == null) return;
        final int generation = ++landscapeWallpaperGeneration;
        if (saved.equals(cachedLandscapeWallpaperUri) && cachedLandscapeWallpaperBitmap != null) {
            if (homeShell != null) {
                homeShell.setBackground(landscapeWallpaperBackground(cachedLandscapeWallpaperBitmap));
                if (workspacePagerView instanceof HorizontalScrollView) {
                    HorizontalScrollView pager = (HorizontalScrollView) workspacePagerView;
                    pager.post(() -> updateLandscapeWallpaperPan(pager.getScrollX(),
                        Math.max(1, launcherPageWidthPx())));
                }
            }
            return;
        }
        wallpaperExecutor.execute(() -> {
            final android.graphics.Bitmap decoded = loadLandscapeWallpaperBitmap(saved);
            gestureHandler.post(() -> {
                if (isFinishing() || generation != landscapeWallpaperGeneration
                        || !saved.equals(prefs.landscapeWallpaperUri())) {
                    if (decoded != null && decoded != cachedLandscapeWallpaperBitmap
                            && !decoded.isRecycled()) decoded.recycle();
                    return;
                }
                if (decoded == null) {
                    activeLandscapeWallpaperDrawable = null;
                    android.util.Log.e("QRierrM", "Landscape wallpaper decode returned no bitmap; falling back to Home wallpaper.");
                    applyWallpaper(true);
                    showMessage(isIndonesian()
                        ? "Wallpaper lanskap tidak dapat dibaca. Wallpaper Home digunakan sementara."
                        : "Landscape wallpaper could not be decoded. The Home wallpaper is shown instead.");
                    return;
                }
                android.graphics.Bitmap previous = cachedLandscapeWallpaperBitmap;
                cachedLandscapeWallpaperBitmap = decoded;
                cachedLandscapeWallpaperUri = saved;
                if (homeShell != null) {
                    homeShell.setBackground(landscapeWallpaperBackground(decoded));
                    if (workspacePagerView instanceof HorizontalScrollView) {
                        HorizontalScrollView pager = (HorizontalScrollView) workspacePagerView;
                        pager.post(() -> updateLandscapeWallpaperPan(pager.getScrollX(),
                            Math.max(1, launcherPageWidthPx())));
                    }
                }
                if (previous != null && previous != decoded && !previous.isRecycled()) previous.recycle();
            });
        });
    }

    private android.graphics.Bitmap loadLandscapeWallpaperBitmap(String saved) {
        if (saved == null) return null;
        try {
            android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (java.io.InputStream input = getContentResolver().openInputStream(android.net.Uri.parse(saved))) {
                if (input == null) return null;
                android.graphics.BitmapFactory.decodeStream(input, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int targetWidth = Math.max(1, getResources().getDisplayMetrics().widthPixels * 2);
            int targetHeight = Math.max(1, getResources().getDisplayMetrics().heightPixels);
            int sample = 1;
            // Bound decoded memory by the virtual two-page viewport. The old AND
            // condition left portrait panoramas at tens of megapixels and could OOM.
            while ((bounds.outWidth / (sample * 2) > targetWidth
                    || bounds.outHeight / (sample * 2) > targetHeight)
                    && sample <= (1 << 20)) sample *= 2;
            android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888;
            android.graphics.Bitmap decoded;
            try (java.io.InputStream input = getContentResolver().openInputStream(android.net.Uri.parse(saved))) {
                decoded = input == null ? null : android.graphics.BitmapFactory.decodeStream(input, null, options);
            }
            if (decoded != null) return decoded;
            // Some document providers expose formats that fail the first sampled decode.
            // Retry with a fresh bounds pass and a conservative software bitmap config.
            android.graphics.BitmapFactory.Options retryBounds = new android.graphics.BitmapFactory.Options();
            retryBounds.inJustDecodeBounds = true;
            try (java.io.InputStream input = getContentResolver().openInputStream(android.net.Uri.parse(saved))) {
                if (input == null) return null;
                android.graphics.BitmapFactory.decodeStream(input, null, retryBounds);
            }
            if (retryBounds.outWidth <= 0 || retryBounds.outHeight <= 0) return null;
            int retrySample = 1;
            while ((retryBounds.outWidth / (retrySample * 2) > targetWidth
                    || retryBounds.outHeight / (retrySample * 2) > targetHeight)
                    && retrySample <= (1 << 20)) retrySample *= 2;
            android.graphics.BitmapFactory.Options retry = new android.graphics.BitmapFactory.Options();
            retry.inSampleSize = Math.max(1, retrySample / 2);
            retry.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565;
            try (java.io.InputStream input = getContentResolver().openInputStream(android.net.Uri.parse(saved))) {
                return input == null ? null : android.graphics.BitmapFactory.decodeStream(input, null, retry);
            }
        } catch (OutOfMemoryError memoryError) {
            android.util.Log.e("QRierrM", "Landscape wallpaper decode exceeded available memory.", memoryError);
            return null;
        } catch (Throwable ignored) { return null; }
    }

    private int dimWallpaperColor(int color, int opacity) {
        float factor = 1f - Math.max(0, Math.min(100, opacity)) / 100f;
        return Color.rgb(Math.round(Color.red(color) * factor),
            Math.round(Color.green(color) * factor), Math.round(Color.blue(color) * factor));
    }

    private void bindWallpaperPreview(ImageView view, boolean lock) {
        // Home preview always shows the configured Home wallpaper, even when a
        // separate Landscape wallpaper is active. Do not replace it with a blank tile.
        final String saved = lock
            ? getSharedPreferences("qrierr_launcher", MODE_PRIVATE).getString("lock_wallpaper_preview_uri", null)
            : prefs.wallpaperUri();
        if (!lock && saved == null) {
            int solid = prefs.wallpaperSolidColor();
            if (solid != Color.TRANSPARENT) {
                setWallpaperPreviewDrawable(view, new ColorDrawable(solid));
                view.setBackgroundColor(solid);
                return;
            }
        }
        final String key = (lock ? "lock:" : "home:") + (saved == null ? "system" : saved);
        view.setTag(key);
        // Give both previews a deterministic UI-colored fallback immediately; a newly
        // opened ImageView otherwise inherits a theme white/brown canvas while decoding.
        view.setBackgroundColor(prefs.uiBackgroundColor());
        wallpaperExecutor.execute(() -> {
            Drawable decoded = null;
            try {
                if (saved != null) {
                    try {
                        decoded = decodeWallpaperPreview(android.net.Uri.parse(saved), lock);
                    } catch (Exception savedImageError) {
                        android.util.Log.w("QRierrM", "Saved wallpaper preview could not be decoded; trying the system surface.", savedImageError);
                    }
                }
                // Read the actual Home/Lock wallpaper file first. getDrawable() alone
                // can return null or the wrong surface on vendor Android builds.
                if (decoded == null) decoded = decodeSystemWallpaperPreview(lock);
                if (decoded == null) {
                    android.app.WallpaperManager manager =
                        android.app.WallpaperManager.getInstance(MainActivity.this);
                    decoded = manager.getDrawable();
                    if (decoded == null && Build.VERSION.SDK_INT >= 24) {
                        android.os.ParcelFileDescriptor systemFile =
                            manager.getWallpaperFile(android.app.WallpaperManager.FLAG_SYSTEM);
                        if (systemFile != null) {
                            try (android.os.ParcelFileDescriptor pfd = systemFile) {
                                android.graphics.BitmapFactory.Options options =
                                    new android.graphics.BitmapFactory.Options();
                                options.inSampleSize = 2;
                                android.graphics.Bitmap bitmap =
                                    android.graphics.BitmapFactory.decodeFileDescriptor(
                                        pfd.getFileDescriptor(), null, options);
                                if (bitmap != null)
                                    decoded = new android.graphics.drawable.BitmapDrawable(
                                        getResources(), bitmap);
                            }
                        }
                    }
                }
            } catch (Exception error) {
                android.util.Log.w("QRierrM", "Could not load wallpaper preview.", error);
            }
            final Drawable result = decoded;
            gestureHandler.post(() -> {
                if (!isFinishing() && key.equals(view.getTag())) {
                    if (result != null) {
                        setWallpaperPreviewDrawable(view, result);
                        if (!lock) view.clearColorFilter();
                    } else {
                        // Preserve a useful fallback when Android denies access to a
                        // wallpaper file or the persisted content URI has been revoked.
                        view.setImageDrawable(null);
                        view.setBackgroundColor(prefs.uiBackgroundColor());
                        android.util.Log.w("QRierrM", "Wallpaper preview unavailable for " + key);
                    }
                }
            });
        });
    }

    private Drawable decodeWallpaperPreview(android.net.Uri uri) throws Exception {
        return decodeWallpaperPreview(uri, false);
    }

    private Drawable decodeWallpaperPreview(android.net.Uri uri, boolean lockScreen) throws Exception {
        if (isSvgUri(uri)) {
            try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) return null;
                SVG svg = SVG.getFromInputStream(input);
                return svg == null ? null : new PictureDrawable(svg.renderToPicture());
            }
        }
        android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) return null;
            android.graphics.BitmapFactory.decodeStream(input, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        android.content.SharedPreferences wp = getSharedPreferences("qrierr_launcher", MODE_PRIVATE);
        int targetWidth = Math.max(1, getResources().getDisplayMetrics().widthPixels);
        int targetHeight = Math.max(1, getResources().getDisplayMetrics().heightPixels);
        float offsetX = wp.getFloat(lockScreen ? "lock_wallpaper_position_x" : "wallpaper_position_x", 0f);
        float offsetY = wp.getFloat(lockScreen ? "lock_wallpaper_position_y" : "wallpaper_position_y", 0f);
        float zoom = wp.getFloat(lockScreen ? "lock_wallpaper_zoom" : "wallpaper_zoom", 1f);
        android.graphics.Bitmap bitmap;
        try {
            bitmap = decodeWallpaperCrop(uri, targetWidth, targetHeight, offsetX, offsetY, zoom);
        } catch (Exception regionDecodeFailure) {
            // Some document providers expose streams that BitmapRegionDecoder cannot
            // seek. Decode a sampled bitmap instead so Home/Lock previews still render.
            android.util.Log.w("QRierrM", "Region preview decode failed; using sampled fallback.",
                regionDecodeFailure);
            bitmap = decodeWallpaperCropFallback(uri, targetWidth, targetHeight,
                offsetX, offsetY, zoom);
        }
        return bitmap == null ? null : new android.graphics.drawable.BitmapDrawable(getResources(), bitmap);
    }

    private Drawable decodeSystemWallpaperPreview(boolean lockScreen) throws Exception {
        android.app.WallpaperManager manager = android.app.WallpaperManager.getInstance(this);
        if (Build.VERSION.SDK_INT < 24) return manager.getDrawable();
        int which = lockScreen
            ? android.app.WallpaperManager.FLAG_LOCK
            : android.app.WallpaperManager.FLAG_SYSTEM;
        android.os.ParcelFileDescriptor first = manager.getWallpaperFile(which);
        if (first == null) return null;
        android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (android.os.ParcelFileDescriptor pfd = first) {
            android.graphics.BitmapFactory.decodeFileDescriptor(pfd.getFileDescriptor(), null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int sample = 1;
        while (bounds.outWidth / (sample * 2) >= 900
                && bounds.outHeight / (sample * 2) >= 900) sample *= 2;
        android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
        options.inSampleSize = sample;
        options.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888;
        android.os.ParcelFileDescriptor second = manager.getWallpaperFile(which);
        if (second == null) return null;
        try (android.os.ParcelFileDescriptor pfd = second) {
            android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeFileDescriptor(
                pfd.getFileDescriptor(), null, options);
            return bitmap == null ? null
                : new android.graphics.drawable.BitmapDrawable(getResources(), bitmap);
        }
    }

    private Drawable decodeLockWallpaperPreview() throws Exception {
        android.app.WallpaperManager manager = android.app.WallpaperManager.getInstance(this);
        android.os.ParcelFileDescriptor first = manager.getWallpaperFile(android.app.WallpaperManager.FLAG_LOCK);
        if (first == null) return manager.getDrawable();
        android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (android.os.ParcelFileDescriptor pfd = first) {
            android.graphics.BitmapFactory.decodeFileDescriptor(pfd.getFileDescriptor(), null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return manager.getDrawable();
        int sample = 1;
        while (bounds.outWidth / sample > 1200 || bounds.outHeight / sample > 1200) sample *= 2;
        android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
        options.inSampleSize = sample;
        android.os.ParcelFileDescriptor second = manager.getWallpaperFile(android.app.WallpaperManager.FLAG_LOCK);
        if (second == null) return manager.getDrawable();
        try (android.os.ParcelFileDescriptor pfd = second) {
            android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeFileDescriptor(pfd.getFileDescriptor(), null, options);
            return bitmap == null ? manager.getDrawable() : new android.graphics.drawable.BitmapDrawable(getResources(), bitmap);
        }
    }

    private void showSolidWallpaperPicker() {
        // Reuse the same wheel, HEX input, brightness control and recent-color palette
        // used by UI Color and UI Background Color.
        showCustomWallpaperColorWheel(null);
    }

    private void showCustomWallpaperColorWheel(AlertDialog paletteDialog) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(14), dp(18), dp(10));
        panel.setBackground(uiSurfaceDrawable(14));
        int initial = prefs.wallpaperSolidColor() == Color.TRANSPARENT ? ACCENT : prefs.wallpaperSolidColor();
        TextView preview = label("●", 34, true, initial);
        preview.setTextSize(56f);
        preview.setGravity(Gravity.CENTER);
        ColorWheelView wheel = new ColorWheelView(this);
        wheel.setColor(initial);
        EditText hex = new EditText(this);
        hex.setSingleLine(true);
        hex.setTextColor(ACCENT);
        hex.setHintTextColor(prefs.isDark() ? Color.LTGRAY : Color.GRAY);
        hex.setHint("#A47449");
        hex.setText(String.format(Locale.ROOT, "#%06X", 0xFFFFFF & initial));
        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView selectedChip = label(" ", 10, true, Color.WHITE);
        selectedChip.setBackground(round(initial, 8));
        selectedChip.setGravity(Gravity.CENTER);
        wheel.setOnColorChanged(color -> {
            preview.setTextColor(color);
            hex.setText(String.format(Locale.ROOT, "#%06X", 0xFFFFFF & color));
            selectedChip.setBackground(round(color, 8));
        });
        SeekBar brightness = new SeekBar(this);
        tintSeekBar(brightness);
        brightness.setMax(100);
        float[] initialHsv = new float[3];
        Color.colorToHSV(initial, initialHsv);
        brightness.setProgress(Math.round(initialHsv[2] * 100));
        brightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) { wheel.setBrightness(value / 100f); }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        wheel.setOnColorChanged(color -> {
            preview.setTextColor(color);
            hex.setText(String.format(Locale.ROOT, "#%06X", 0xFFFFFF & color));
            selectedChip.setBackground(round(color, 8));
            brightness.setProgress(Math.round(wheel.selectedBrightness() * 100));
        });
        panel.addView(preview, new LinearLayout.LayoutParams(-1, dp(64)));
        colorRow.addView(wheel, new LinearLayout.LayoutParams(0, dp(230), 1f));
        colorRow.addView(buildColorPaletteColumn(wheel, preview, hex, selectedChip, initial),
            new LinearLayout.LayoutParams(dp(116), dp(230)));
        panel.addView(colorRow);
        panel.addView(label(isIndonesian() ? "Terang / Gelap" : "Brightness", 12, true, ACCENT));
        panel.addView(brightness);
        panel.addView(hex);
        bindHexToWheel(hex, wheel, preview, selectedChip);
        AlertDialog picker = new AnimatedAlertDialogBuilder()
            .setTitle(paletteDialog == null
                ? (isIndonesian() ? "Warna Wallpaper Solid" : "Solid Wallpaper Color")
                : (isIndonesian() ? "Pilih warna" : "Color wheel"))
            .setView(panel)
            .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
            .setPositiveButton(isIndonesian() ? "Gunakan" : "Apply", null).create();
        picker.setOnShowListener(d -> picker.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int color = wheel.selectedColor();
            rememberRecentColor(color);
            if (showingSettings && "wallpaper".equals(settingsSubpage))
                protectWallpaperManagerReturn();
            applySolidWallpaperColor(color);
            picker.dismiss();
            if (paletteDialog != null) paletteDialog.dismiss();
            // The Wallpaper Manager remains attached beneath the color picker.
            if (showingSettings && "wallpaper".equals(settingsSubpage)) {
                showingAppManager = false;
                wallpaperPickerFromSettings = true;
            }
        }));
        picker.show();
        enableOutsideTapDismiss(picker);
        animateDialogEntrance(picker);
        if (picker.getWindow() != null) {
            picker.getWindow().setBackgroundDrawable(round(prefs.uiBackgroundColor(), 14));
            picker.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - dp(40), dp(360)), -2);
        }
        int titleId = getResources().getIdentifier("alertTitle", "id", "android");
        TextView pickerTitle = titleId == 0 ? null : picker.findViewById(titleId);
        if (pickerTitle != null) pickerTitle.setTextColor(ACCENT);
        picker.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(ACCENT);
        picker.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(ACCENT);
    }

    private void bindHexToWheel(EditText hex, ColorWheelView wheel, TextView preview, TextView selectedChip) {
        hex.addTextChangedListener(new TextWatcher() {
            private boolean updating;
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable value) {
                if (updating) return;
                String text = value.toString().trim();
                if (!text.matches("#[0-9a-fA-F]{6}")) return;
                try {
                    int color = Color.parseColor(text);
                    updating = true;
                    // The wheel listener updates every bound preview and chip, including
                    // brightness-adjusted UI Background Color previews.
                    wheel.setColor(color);
                } catch (IllegalArgumentException ignored) {
                } finally {
                    updating = false;
                }
            }
        });
    }

    private LinearLayout buildColorPaletteColumn(ColorWheelView wheel, TextView preview,
            EditText hex, TextView selectedChip, int selectedColor) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(3), 0, 0, 0);
        TextView selected = label(isIndonesian() ? "Selected" : "Selected", 10, true, ACCENT);
        selected.setGravity(Gravity.CENTER);
        column.addView(selected, new LinearLayout.LayoutParams(-1, dp(18)));
        column.addView(selectedChip, new LinearLayout.LayoutParams(-1, dp(22)));
        int[] colors = {
            0xFF111111, 0xFF343434, 0xFF5A3828,
            ACCENT, 0xFFD18A42, 0xFFE4B85C,
            0xFF315B3D, 0xFF27835A, 0xFF267C82,
            0xFF285A86, 0xFF394A9A, 0xFF72519A,
            0xFF8C456F, 0xFFC23A3A, 0xFFE8E0D4
        };
        android.widget.GridLayout grid = new android.widget.GridLayout(this);
        grid.setColumnCount(3);
        for (int color : colors) {
            TextView swatch = label(" ", 8, true, Color.WHITE);
            swatch.setGravity(Gravity.CENTER);
            swatch.setBackground(round(color, 5));
            android.widget.GridLayout.LayoutParams lp = new android.widget.GridLayout.LayoutParams();
            lp.width = dp(32);
            lp.height = dp(25);
            lp.setMargins(dp(1), dp(1), dp(1), dp(1));
            grid.addView(swatch, lp);
            swatch.setOnClickListener(v -> wheel.setColor(color));
        }
        column.addView(grid, new LinearLayout.LayoutParams(-1, -2));
        String history = getSharedPreferences("qrierr_launcher", MODE_PRIVATE)
            .getString("recent_color_history", "");
        if (!history.isEmpty()) {
            TextView recentTitle = label(isIndonesian() ? "Recent" : "Recent", 10, true, ACCENT);
            recentTitle.setGravity(Gravity.CENTER);
            column.addView(recentTitle);
            LinearLayout recent = new LinearLayout(this);
            String[] entries = history.split(",");
            for (String entry : entries) {
                try {
                    int color = Color.parseColor(entry);
                    TextView swatch = label(" ", 8, true, Color.WHITE);
                    swatch.setBackground(round(color, 5));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(18), dp(18));
                    lp.rightMargin = dp(2);
                    recent.addView(swatch, lp);
                    swatch.setOnClickListener(v -> wheel.setColor(color));
                } catch (IllegalArgumentException ignored) { }
            }
            column.addView(recent);
        }
        return column;
    }

    private void rememberRecentColor(int color) {
        String value = String.format(Locale.ROOT, "#%06X", 0xFFFFFF & color);
        android.content.SharedPreferences store = getSharedPreferences("qrierr_launcher", MODE_PRIVATE);
        String history = store.getString("recent_color_history", "");
        java.util.LinkedHashSet<String> colors = new java.util.LinkedHashSet<>();
        colors.add(value);
        if (history != null && !history.isEmpty()) {
            for (String old : history.split(",")) if (!old.equalsIgnoreCase(value) && colors.size() < 8) colors.add(old);
        }
        store.edit().putString("recent_color_history", android.text.TextUtils.join(",", colors)).apply();
    }

    private interface ColorChangeListener { void onColorChanged(int color); }

    private final class ColorWheelView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float hue = 32f;
        private float saturation = 0.32f;
        private float value = 0.9f;
        private float centerX, centerY, radius;
        private int color = Color.HSVToColor(new float[]{hue, saturation, value});
        private ColorChangeListener listener;

        ColorWheelView(android.content.Context context) { super(context); setLayerType(View.LAYER_TYPE_SOFTWARE, null); }
        void setOnColorChanged(ColorChangeListener callback) { listener = callback; }
        int selectedColor() { return color; }
        float selectedBrightness() { return value; }
        void setColor(int selected) {
            float[] hsv = new float[3];
            Color.colorToHSV(selected, hsv);
            hue = hsv[0]; saturation = hsv[1]; value = hsv[2];
            color = selected;
            invalidate();
            if (listener != null) listener.onColorChanged(color);
        }
        void setBrightness(float brightness) {
            value = Math.max(0f, Math.min(1f, brightness));
            color = Color.HSVToColor(new float[]{hue, saturation, value});
            invalidate();
            if (listener != null) listener.onColorChanged(color);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            centerX = getWidth() / 2f;
            centerY = getHeight() / 2f;
            radius = Math.min(centerX, centerY) - dp(12);
            if (radius <= 0) return;
            paint.setShader(new android.graphics.SweepGradient(centerX, centerY,
                new int[]{Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED}, null));
            canvas.drawCircle(centerX, centerY, radius, paint);
            paint.setShader(new android.graphics.RadialGradient(centerX, centerY, radius,
                new int[]{Color.WHITE, Color.TRANSPARENT}, null, android.graphics.Shader.TileMode.CLAMP));
            canvas.drawCircle(centerX, centerY, radius, paint);
            paint.setShader(null);
            float angle = (float)Math.toRadians(hue);
            float markerRadius = radius * saturation;
            float x = centerX + (float)Math.cos(angle) * markerRadius;
            float y = centerY + (float)Math.sin(angle) * markerRadius;
            paint.setColor(Color.WHITE);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(3));
            canvas.drawCircle(x, y, dp(9), paint);
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(x, y, dp(6), paint);
        }

        @Override public boolean onTouchEvent(android.view.MotionEvent event) {
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN
                    || event.getActionMasked() == android.view.MotionEvent.ACTION_MOVE) {
                float dx = event.getX() - centerX;
                float dy = event.getY() - centerY;
                hue = (float)((Math.toDegrees(Math.atan2(dy, dx)) + 360) % 360);
                saturation = Math.max(0f, Math.min(1f, (float)Math.hypot(dx, dy) / Math.max(1f, radius)));
                color = Color.HSVToColor(new float[]{hue, saturation, value});
                invalidate();
                if (listener != null) listener.onColorChanged(color);
                return true;
            }
            return event.getActionMasked() == android.view.MotionEvent.ACTION_UP;
        }
    }

    private static final class BorderMaskData {
        final android.graphics.Bitmap mask;
        final android.graphics.Rect aperture;
        BorderMaskData(android.graphics.Bitmap mask, android.graphics.Rect aperture) {
            this.mask = mask;
            this.aperture = aperture;
        }
    }

    private static final java.util.WeakHashMap<android.graphics.Bitmap, BorderMaskData> BORDER_MASK_CACHE =
        new java.util.WeakHashMap<>();

    private static synchronized BorderMaskData borderMaskFor(android.graphics.Bitmap border) {
        if (border == null || border.isRecycled()) return null;
        BorderMaskData cached = BORDER_MASK_CACHE.get(border);
        if (cached != null && !cached.mask.isRecycled()) return cached;
        int width = border.getWidth(), height = border.getHeight();
        if (width < 3 || height < 3 || width * (long)height > 4_500_000L) return null;
        int count = width * height;
        int[] pixels = new int[count];
        border.getPixels(pixels, 0, width, 0, 0, width, height);
        boolean[] outside = new boolean[count];
        int[] queue = new int[count];
        int head = 0, tail = 0;
        for (int x = 0; x < width; x++) {
            int top = x, bottom = (height - 1) * width + x;
            if (Color.alpha(pixels[top]) < 250 && !outside[top]) { outside[top] = true; queue[tail++] = top; }
            if (Color.alpha(pixels[bottom]) < 250 && !outside[bottom]) { outside[bottom] = true; queue[tail++] = bottom; }
        }
        for (int y = 0; y < height; y++) {
            int left = y * width, right = left + width - 1;
            if (Color.alpha(pixels[left]) < 250 && !outside[left]) { outside[left] = true; queue[tail++] = left; }
            if (Color.alpha(pixels[right]) < 250 && !outside[right]) { outside[right] = true; queue[tail++] = right; }
        }
        while (head < tail) {
            int at = queue[head++], x = at % width, y = at / width;
            if (x > 0) { int n = at - 1; if (!outside[n] && Color.alpha(pixels[n]) < 250) { outside[n] = true; queue[tail++] = n; } }
            if (x + 1 < width) { int n = at + 1; if (!outside[n] && Color.alpha(pixels[n]) < 250) { outside[n] = true; queue[tail++] = n; } }
            if (y > 0) { int n = at - width; if (!outside[n] && Color.alpha(pixels[n]) < 250) { outside[n] = true; queue[tail++] = n; } }
            if (y + 1 < height) { int n = at + width; if (!outside[n] && Color.alpha(pixels[n]) < 250) { outside[n] = true; queue[tail++] = n; } }
        }
        int[] maskPixels = new int[count];
        int minX = width, minY = height, maxX = -1, maxY = -1;
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int at = y * width + x;
            int alpha = outside[at] ? 0 : 255 - Color.alpha(pixels[at]);
            if (alpha > 8) {
                maskPixels[at] = (alpha << 24) | 0x00FFFFFF;
                minX = Math.min(minX, x); minY = Math.min(minY, y);
                maxX = Math.max(maxX, x); maxY = Math.max(maxY, y);
            }
        }
        if (maxX < minX || maxY < minY) {
            minX = width / 5; minY = height / 5;
            maxX = width - minX - 1; maxY = height - minY - 1;
            for (int y = minY; y <= maxY; y++) for (int x = minX; x <= maxX; x++)
                maskPixels[y * width + x] = 0xFFFFFFFF;
        }
        android.graphics.Bitmap mask = android.graphics.Bitmap.createBitmap(
            width, height, android.graphics.Bitmap.Config.ARGB_8888);
        mask.setPixels(maskPixels, 0, width, 0, 0, width, height);
        BorderMaskData result = new BorderMaskData(mask,
            new android.graphics.Rect(minX, minY, maxX + 1, maxY + 1));
        BORDER_MASK_CACHE.put(border, result);
        return result;
    }

    private static final class ShapeBorderDrawable extends Drawable implements Drawable.Callback {
        private final Drawable icon;
        private final android.graphics.Bitmap border;
        private final int shape;
        private final float radius;
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint borderMaskPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        { borderMaskPaint.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)); }

        ShapeBorderDrawable(Drawable icon, android.graphics.Bitmap border, int shape, float radius) {
            this.icon = icon;
            this.border = border;
            this.shape = shape;
            this.radius = radius;
            this.icon.setCallback(this);
        }

        @Override public void draw(Canvas canvas) {
            android.graphics.Rect bounds = getBounds();
            if (bounds.isEmpty()) return;
            RectF frame = new RectF(bounds);
            Path clip = new Path();
            if (shape == 1) clip.addOval(frame, Path.Direction.CW);
            else clip.addRoundRect(frame, radius, radius, Path.Direction.CW);
            int save = canvas.save();
            // A custom PNG border owns its silhouette. Only apply the standard icon
            // shape mask when no custom border is active; otherwise abstract/circle/
            // square PNG frames would be clipped back into the default icon shape.
            if (border == null || border.isRecycled()) canvas.clipPath(clip);
            RectF insetFrame = new RectF(frame);
            insetFrame.inset(1f, 1f);
            int intrinsicWidth = icon.getIntrinsicWidth();
            int intrinsicHeight = icon.getIntrinsicHeight();
            android.graphics.Rect iconBounds = new android.graphics.Rect(bounds);
            BorderMaskData mask = border == null || border.isRecycled() ? null : borderMaskFor(border);
            if (mask != null) {
                android.graphics.Rect aperture = mask.aperture;
                float left = insetFrame.left + aperture.left / (float)border.getWidth() * insetFrame.width();
                float top = insetFrame.top + aperture.top / (float)border.getHeight() * insetFrame.height();
                float right = insetFrame.left + aperture.right / (float)border.getWidth() * insetFrame.width();
                float bottom = insetFrame.top + aperture.bottom / (float)border.getHeight() * insetFrame.height();
                float apertureWidth = Math.max(1f, right - left);
                float apertureHeight = Math.max(1f, bottom - top);
                if (intrinsicWidth > 0 && intrinsicHeight > 0) {
                    float fit = Math.min(apertureWidth / intrinsicWidth, apertureHeight / intrinsicHeight);
                    int fittedWidth = Math.max(1, Math.round(intrinsicWidth * fit));
                    int fittedHeight = Math.max(1, Math.round(intrinsicHeight * fit));
                    int fittedLeft = Math.round((left + right - fittedWidth) / 2f);
                    int fittedTop = Math.round((top + bottom - fittedHeight) / 2f);
                    iconBounds.set(fittedLeft, fittedTop, fittedLeft + fittedWidth, fittedTop + fittedHeight);
                } else {
                    iconBounds.set(Math.round(left), Math.round(top), Math.round(right), Math.round(bottom));
                }
            } else if (intrinsicWidth > 0 && intrinsicHeight > 0) {
                float fit = Math.min(bounds.width() / (float)intrinsicWidth,
                    bounds.height() / (float)intrinsicHeight);
                int fittedWidth = Math.max(1, Math.round(intrinsicWidth * fit));
                int fittedHeight = Math.max(1, Math.round(intrinsicHeight * fit));
                int fittedLeft = bounds.centerX() - fittedWidth / 2;
                int fittedTop = bounds.centerY() - fittedHeight / 2;
                iconBounds.set(fittedLeft, fittedTop, fittedLeft + fittedWidth, fittedTop + fittedHeight);
            }
            icon.setBounds(iconBounds);
            if (mask != null && border != null && !border.isRecycled()) {
                int layer = canvas.saveLayer(frame, null);
                icon.draw(canvas);
                canvas.drawBitmap(mask.mask, null, insetFrame, borderMaskPaint);
                canvas.restoreToCount(layer);
                canvas.drawBitmap(border, null, insetFrame, borderPaint);
            } else {
                icon.draw(canvas);
                if (border != null && !border.isRecycled())
                    canvas.drawBitmap(border, null, insetFrame, borderPaint);
            }
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) {
            icon.setAlpha(alpha);
            borderPaint.setAlpha(alpha);
            invalidateSelf();
        }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) {
            icon.setColorFilter(filter);
            borderPaint.setColorFilter(filter);
            invalidateSelf();
        }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        @Override public int getIntrinsicWidth() { return icon.getIntrinsicWidth(); }
        @Override public int getIntrinsicHeight() { return icon.getIntrinsicHeight(); }
        @Override public void invalidateDrawable(Drawable who) { invalidateSelf(); }
        @Override public void scheduleDrawable(Drawable who, Runnable what, long when) { scheduleSelf(what, when); }
        @Override public void unscheduleDrawable(Drawable who, Runnable what) { unscheduleSelf(what); }
    }

    private static final class LandscapeWallpaperDrawable extends Drawable {
        private final android.graphics.Bitmap bitmap;
        private final float offsetX;
        private final float offsetY;
        private final float zoom;
        private final int panoramaPages;
        private float panFraction;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        LandscapeWallpaperDrawable(android.graphics.Bitmap bitmap, float offsetX, float offsetY,
                float zoom, int panoramaPages) {
            this.bitmap = bitmap;
            this.offsetX = Math.max(-1f, Math.min(1f, offsetX));
            this.offsetY = Math.max(-1f, Math.min(1f, offsetY));
            this.zoom = Math.max(1f, Math.min(4f, zoom));
            this.panoramaPages = Math.max(1, panoramaPages);
        }
        void setPanFraction(float value) {
            float progress = Math.max(0f, Math.min(1f, value));
            float start = (offsetX + 1f) * 0.5f;
            // Begin at the selected editor offset, then travel smoothly toward the
            // right edge as Home pages advance. A left-edge selection reaches the
            // full panorama's right edge on the last Home page.
            panFraction = start + progress * (1f - start);
            invalidateSelf();
        }
        @Override public void draw(Canvas canvas) {
            if (bitmap == null || bitmap.isRecycled()) return;
            android.graphics.Rect bounds = getBounds();
            if (bounds.isEmpty()) return;
            // Treat Landscape as one continuous panorama spanning all Home pages.
            // Preserve the source aspect ratio and cover both the viewport height and
            // the complete multi-page width so even a 16:9 source has real pan travel.
            float heightScale = bounds.height() / (float) bitmap.getHeight();
            float panoramaWidth = bounds.width() * panoramaPages;
            float widthScale = panoramaWidth / (float) bitmap.getWidth();
            float scale = Math.max(heightScale, widthScale) * zoom;
            float width = bitmap.getWidth() * scale;
            float height = bitmap.getHeight() * scale;
            float overflowX = Math.max(0f, width - bounds.width());
            float overflowY = Math.max(0f, height - bounds.height());
            float left = width > bounds.width()
                ? bounds.left - overflowX * panFraction
                : bounds.left + (bounds.width() - width) / 2f;
            float top = bounds.top + (bounds.height() - height) / 2f
                - overflowY * offsetY * 0.5f;
            canvas.save();
            canvas.clipRect(bounds);
            canvas.drawBitmap(bitmap, null, new RectF(left, top, left + width, top + height), paint);
            canvas.restore();
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private static final class CenterCropDrawable extends Drawable {
        private final android.graphics.Bitmap bitmap;
        private final float horizontalOffset;
        private final float verticalOffset;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        CenterCropDrawable(android.graphics.Bitmap bitmap, float horizontalOffset, float verticalOffset) {
            this.bitmap = bitmap;
            this.horizontalOffset = Math.max(-1f, Math.min(1f, horizontalOffset));
            this.verticalOffset = Math.max(-1f, Math.min(1f, verticalOffset));
        }
        @Override public void draw(Canvas canvas) {
            if (bitmap == null || bitmap.isRecycled()) return;
            android.graphics.Rect bounds = getBounds();
            if (bounds.isEmpty()) return;
            float scale = Math.max(bounds.width() / (float) bitmap.getWidth(),
                bounds.height() / (float) bitmap.getHeight());
            float width = bitmap.getWidth() * scale;
            float height = bitmap.getHeight() * scale;
            float left = bounds.left + (bounds.width() - width) / 2f;
            float top = bounds.top + (bounds.height() - height) / 2f;
            if (width > bounds.width()) left -= ((width - bounds.width()) / 2f) * horizontalOffset;
            if (height > bounds.height()) top -= ((height - bounds.height()) / 2f) * verticalOffset;
            canvas.drawBitmap(bitmap, null, new RectF(left, top, left + width, top + height), paint);
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private void adjustWallpaperDim() {
        SeekBar slider = new SeekBar(this);
        tintSeekBar(slider);
        slider.setMax(100);
        slider.setProgress(prefs.wallpaperDimOpacity());
        TextView value = label("Overlay: " + slider.getProgress() + "%", 14, true, foreground);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) { value.setText("Overlay: " + progress + "%"); }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(12), dp(18), dp(4));
        panel.addView(value);
        panel.addView(slider);
        new AnimatedAlertDialogBuilder().setTitle(isIndonesian() ? "Gelapkan wallpaper" : "Dim wallpaper")
            .setView(panel).setPositiveButton(isIndonesian() ? "Terapkan" : "Apply", (d, w) -> {
                prefs.setWallpaperDimOpacity(slider.getProgress());
                render();
            }).setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null).show();
    }

    private String wallpaperExtension(String mime, String path) {
        if ("image/png".equalsIgnoreCase(mime)) return ".png";
        if ("image/jpeg".equalsIgnoreCase(mime) || "image/jpg".equalsIgnoreCase(mime)) return ".jpg";
        if ("image/gif".equalsIgnoreCase(mime)) return ".gif";
        if ("image/webp".equalsIgnoreCase(mime)) return ".webp";
        if ("image/svg+xml".equalsIgnoreCase(mime)) return ".svg";
        if (path == null) return null;
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) return ".png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return ".jpg";
        if (lower.endsWith(".gif")) return ".gif";
        if (lower.endsWith(".webp")) return ".webp";
        if (lower.endsWith(".svg")) return ".svg";
        return null;
    }

    private TextView wallpaperPadButton(String symbol) {
        TextView button = label(symbol, 17, true, ACCENT);
        button.setGravity(Gravity.CENTER);
        GradientDrawable background = (GradientDrawable) uiSurfaceDrawable(7);
        background.setStroke(Math.max(dp(1), uiOutlineStroke()), ACCENT);
        button.setBackground(background);
        button.setClickable(true);
        return button;
    }

    private void showWallpaperPositionPicker(android.net.Uri uri) {
        showWallpaperPositionPicker(uri, false, false);
    }

    private void showWallpaperPositionPicker(android.net.Uri uri, boolean landscape) {
        showWallpaperPositionPicker(uri, landscape, false);
    }

    private void showWallpaperPositionPicker(android.net.Uri uri, boolean landscape, boolean lockScreen) {
        // Decode off-screen without replacing the manager with an intermediate modal.
        wallpaperExecutor.execute(() -> {
            android.graphics.Bitmap previewBitmap = null;
            Throwable failure = null;
            try {
                android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
                    if (input == null) throw new java.io.IOException("Cannot open selected wallpaper.");
                    android.graphics.BitmapFactory.decodeStream(input, null, bounds);
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0)
                    throw new java.io.IOException("Selected wallpaper is not a supported image.");
                int sample = 1;
                while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) sample *= 2;
                android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
                options.inSampleSize = sample;
                try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
                    if (input == null) throw new java.io.IOException("Cannot open selected wallpaper.");
                    previewBitmap = android.graphics.BitmapFactory.decodeStream(input, null, options);
                }
                if (previewBitmap == null) throw new java.io.IOException("Could not decode selected wallpaper.");
            } catch (Throwable error) {
                failure = error;
                android.util.Log.e("QRierrM", "Selected wallpaper preview could not be decoded.", error);
            }
            final android.graphics.Bitmap decoded = previewBitmap;
            final Throwable decodeFailure = failure;
            gestureHandler.post(() -> {
                if (isFinishing()) {
                    if (decoded != null && !decoded.isRecycled()) decoded.recycle();
                    return;
                }
                if (decodeFailure != null || decoded == null) {
                    android.util.Log.w("QRierrM", "Could not prepare wallpaper position preview.", decodeFailure);
                    boolean returnToSettings = wallpaperPickerFromSettings;
                    wallpaperPickerFromSettings = false;
                    preserveSettingsOnNextResume = false;
                    if (returnToSettings) {
                        showingSettings = true;
                        showingAppManager = false;
                        settingsSubpage = "wallpaper";
                    }
                    showMessage(isIndonesian() ? "Wallpaper tidak dapat dipratinjau." : "Could not preview this wallpaper.");
                    return;
                }
                showWallpaperPositionDialog(uri, decoded, landscape, lockScreen);
            });
        });
    }

    private void showWallpaperPositionDialog(android.net.Uri uri, android.graphics.Bitmap image) {
        showWallpaperPositionDialog(uri, image, false, false);
    }

    private void showWallpaperPositionDialog(android.net.Uri uri, android.graphics.Bitmap image, boolean landscape) {
        showWallpaperPositionDialog(uri, image, landscape, false);
    }

    private void showWallpaperPositionDialog(android.net.Uri uri, android.graphics.Bitmap image,
            boolean landscape, boolean lockScreen) {
        android.content.SharedPreferences wallpaperPrefs = getSharedPreferences("qrierr_launcher", MODE_PRIVATE);
        String offsetXKey = landscape ? "landscape_wallpaper_position_x"
            : lockScreen ? "lock_wallpaper_position_x" : "wallpaper_position_x";
        String offsetYKey = landscape ? "landscape_wallpaper_position_y"
            : lockScreen ? "lock_wallpaper_position_y" : "wallpaper_position_y";
        float savedOffsetX = wallpaperPrefs.getFloat(offsetXKey, 0f);
        float savedOffsetY = wallpaperPrefs.getFloat(offsetYKey, 0f);
        // Home, Lock Screen and Landscape all use the same one-device-screen editing frame.
        // Landscape movement across the second Home page is handled by the wallpaper drawable.
        float savedZoom = wallpaperPrefs.getFloat(landscape ? "landscape_wallpaper_zoom"
            : lockScreen ? "lock_wallpaper_zoom" : "wallpaper_zoom", 1f);
        WallpaperPositionPreview preview = new WallpaperPositionPreview(
            this, image, savedOffsetX, savedOffsetY, 1f, landscape);
        preview.setZoomFactor(savedZoom);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(12), dp(16), dp(8));
        GradientDrawable editorSurface = (GradientDrawable) uiSurfaceDrawable(18);
        editorSurface.setStroke(uiOutlineStroke(), ACCENT);
        panel.setBackground(editorSurface);
        TextView hint = label(isIndonesian()
            ? (landscape ? "Geser gambar di dalam bingkai seukuran layar. Wallpaper akan bergerak saat berpindah halaman Home."
                : "Geser gambar di dalam bingkai seukuran layar untuk mengatur posisinya.")
            : (landscape ? "Drag the image inside the device-sized frame. It will pan as you move between Home pages."
                : "Drag the image inside the device-sized frame to position your wallpaper."), 12, false,
            prefs.isDark() ? Color.WHITE : Color.DKGRAY);
        hint.setPadding(0, 0, 0, dp(10));
        panel.addView(hint);
        preview.setBackground(uiSurfaceDrawable(12));
        if (preview.getBackground() instanceof GradientDrawable)
            ((GradientDrawable) preview.getBackground()).setStroke(uiOutlineStroke(), ACCENT);
        int screenHeightDp = (int) (getResources().getDisplayMetrics().heightPixels
            / getResources().getDisplayMetrics().density);
        int screenWidthDp = (int) (getResources().getDisplayMetrics().widthPixels
            / getResources().getDisplayMetrics().density);
        float deviceRatio = getResources().getDisplayMetrics().widthPixels
            / (float)Math.max(1, getResources().getDisplayMetrics().heightPixels);
        int previewHeight = Math.max(260, Math.min(460, Math.round(screenHeightDp * 0.58f)));
        int previewWidth = Math.max(120, Math.round(previewHeight * deviceRatio));
        int maxPreviewWidth = Math.max(120, screenWidthDp - 200);
        if (previewWidth > maxPreviewWidth) {
            previewWidth = maxPreviewWidth;
            previewHeight = Math.max(220, Math.round(previewWidth / Math.max(0.2f, deviceRatio)));
        }
        LinearLayout editorRow = new LinearLayout(this);
        editorRow.setOrientation(LinearLayout.HORIZONTAL);
        editorRow.setGravity(Gravity.CENTER);
        LinearLayout panPad = new LinearLayout(this);
        panPad.setOrientation(LinearLayout.VERTICAL);
        panPad.setGravity(Gravity.CENTER);
        panPad.setPadding(0, 0, dp(3), 0);
        panPad.setGravity(Gravity.CENTER_VERTICAL);
        TextView panUp = wallpaperPadButton("↑");
        TextView panLeft = wallpaperPadButton("←");
        TextView panDown = wallpaperPadButton("↓");
        TextView panRight = wallpaperPadButton("→");
        LinearLayout padMiddle = new LinearLayout(this);
        padMiddle.setOrientation(LinearLayout.HORIZONTAL);
        padMiddle.setGravity(Gravity.CENTER);
        panPad.addView(panUp, new LinearLayout.LayoutParams(dp(44), dp(52)));
        panPad.addView(panDown, new LinearLayout.LayoutParams(dp(44), dp(52)));
        panPad.addView(panLeft, new LinearLayout.LayoutParams(dp(44), dp(52)));
        panPad.addView(panRight, new LinearLayout.LayoutParams(dp(44), dp(52)));
        panUp.setOnClickListener(v -> preview.panBy(0f, -0.18f));
        panDown.setOnClickListener(v -> preview.panBy(0f, 0.18f));
        panLeft.setOnClickListener(v -> preview.panBy(-0.18f, 0f));
        panRight.setOnClickListener(v -> preview.panBy(0.18f, 0f));
        editorRow.addView(panPad, new LinearLayout.LayoutParams(dp(92), dp(previewHeight)));
        editorRow.addView(preview, new LinearLayout.LayoutParams(dp(previewWidth), dp(previewHeight)));
        LinearLayout zoomControls = new LinearLayout(this);
        zoomControls.setOrientation(LinearLayout.VERTICAL);
        zoomControls.setGravity(Gravity.CENTER);
        zoomControls.setPadding(dp(4), 0, 0, 0);
        TextView zoomIn = label("+", 25, true, ACCENT);
        zoomIn.setGravity(Gravity.CENTER);
        GradientDrawable zoomInSurface = (GradientDrawable) uiSurfaceDrawable(12);
        zoomInSurface.setStroke(uiOutlineStroke(), ACCENT);
        zoomIn.setBackground(zoomInSurface);
        zoomControls.addView(zoomIn, new LinearLayout.LayoutParams(dp(44), dp(52)));
        View zoomSpacer = new View(this);
        zoomControls.addView(zoomSpacer, new LinearLayout.LayoutParams(1, dp(12)));
        TextView zoomOut = label("−", 25, true, ACCENT);
        zoomOut.setGravity(Gravity.CENTER);
        GradientDrawable zoomOutSurface = (GradientDrawable) uiSurfaceDrawable(12);
        zoomOutSurface.setStroke(uiOutlineStroke(), ACCENT);
        zoomOut.setBackground(zoomOutSurface);
        zoomControls.addView(zoomOut, new LinearLayout.LayoutParams(dp(44), dp(52)));
        zoomIn.setOnClickListener(v -> preview.zoomBy(1.2f));
        zoomOut.setOnClickListener(v -> preview.zoomBy(1f / 1.2f));
        editorRow.addView(zoomControls, new LinearLayout.LayoutParams(dp(48), dp(previewHeight)));
        panel.addView(editorRow);
        AlertDialog dialog = new AnimatedAlertDialogBuilder()
            .setTitle(isIndonesian() ? "Atur posisi wallpaper" : "Position wallpaper")
            .setView(panel)
            .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
            .setPositiveButton(isIndonesian() ? "Konfirmasi" : "Confirm", null).create();
        final boolean[] wallpaperConfirmed = {false};
        dialog.setOnShowListener(d -> {
            int alertTitleId = getResources().getIdentifier("alertTitle", "id", "android");
            View alertTitleView = alertTitleId == 0 ? null : dialog.findViewById(alertTitleId);
            if (alertTitleView instanceof TextView)
                ((TextView) alertTitleView).setTextColor(ACCENT);
            if (dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null)
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(ACCENT);
            if (dialog.getButton(AlertDialog.BUTTON_NEGATIVE) != null)
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(ACCENT);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final float offsetX = preview.positionOffsetX();
            final float offsetY = preview.positionOffsetY();
            final float zoom = preview.zoomFactor();
            android.widget.Button confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            confirm.setEnabled(false);
            confirm.setText(isIndonesian() ? "Menerapkan..." : "Applying...");
            wallpaperConfirmed[0] = true;
            if (landscape) {
                landscapeWallpaperGeneration++;
                prefs.setLandscapeWallpaperUri(uri.toString());
                wallpaperPrefs.edit()
                    .putFloat("landscape_wallpaper_position_x", offsetX)
                    .putFloat("landscape_wallpaper_position_y", offsetY)
                    .putFloat("landscape_wallpaper_zoom", zoom)
                    .apply();
                cachedLandscapeWallpaperUri = null;
                cachedLandscapeWallpaperBitmap = null;
                // Landscape is a launcher-only panorama. Do not write it to Android's
                // shared system Home wallpaper surface: that would overwrite the normal
                // Home wallpaper and make Home clear/apply operations affect Landscape.
            } else if (lockScreen) {
                wallpaperPrefs.edit()
                    .putString("lock_wallpaper_preview_uri", uri.toString())
                    .putFloat("lock_wallpaper_position_x", offsetX)
                    .putFloat("lock_wallpaper_position_y", offsetY)
                    .putFloat("lock_wallpaper_zoom", zoom)
                    .apply();
                applySystemLockWallpaper(uri, offsetX, offsetY, zoom);
            } else {
                prefs.setWallpaperSolidColor(Color.TRANSPARENT);
                prefs.setWallpaperUri(uri.toString());
                wallpaperPrefs.edit()
                    .putFloat("wallpaper_position_x", offsetX)
                    .putFloat("wallpaper_position_y", offsetY)
                    .putFloat("wallpaper_zoom", zoom)
                    .remove("solid_wallpaper_color")
                    .apply();
                cachedWallpaperBitmapUri = null;
                cachedWallpaperBitmap = null;
                applySystemHomeWallpaper(uri, offsetX, offsetY, zoom);
            }
            // Recompute the built-in clock's adaptive foreground and translucent surface
            // as soon as the selected wallpaper has been persisted.
            refreshAllBuiltInClockWidgets();
            boolean returnToWallpaperManager = wallpaperPickerFromSettings
                || (showingSettings && "wallpaper".equals(settingsSubpage));
            if (returnToWallpaperManager) protectWallpaperManagerReturn();
            dialog.dismiss();
            if (returnToWallpaperManager) {
                // Wallpaper Manager is already underneath this editor dialog. Update
                // its previews in place; rebuilding the page used to cause a flash and
                // could let Android's HOME intent replace it with the launcher screen.
                showingSettings = true;
                showingAppManager = false;
                settingsSubpage = "wallpaper";
                if (landscape) {
                    if (wallpaperLandscapePreview != null)
                        bindLandscapeWallpaperPreview(wallpaperLandscapePreview);
                } else if (lockScreen) {
                    if (wallpaperLockPreview != null)
                        bindWallpaperPreview(wallpaperLockPreview, true);
                } else if (wallpaperHomePreview != null) {
                    bindWallpaperPreview(wallpaperHomePreview, false);
                }
                // Landscape is launcher-only, so no WallpaperManager worker will release
                // the return guard. Release it after the in-place preview update.
                if (landscape) gestureHandler.post(this::releaseWallpaperManagerReturnProtectionAfterApply);
            } else {
                wallpaperPickerFromSettings = false;
                preserveSettingsOnNextResume = false;
                // The launcher is already laid out. Update only the changed background
                // in place; rebuilding the Home hierarchy caused a visible frame flash.
                if (landscape) requestLandscapeWallpaper(null);
                else applyWallpaper();
            }
            });
        });
        dialog.setOnDismissListener(d -> {
            if (!image.isRecycled()) image.recycle();
            if (!wallpaperConfirmed[0]) {
                boolean returnToSettings = wallpaperPickerFromSettings && showingSettings;
                wallpaperPickerFromSettings = false;
                preserveSettingsOnNextResume = false;
                if (returnToSettings) {
                    // The Wallpaper Manager remained attached behind the editor.
                    // Dismissing the editor is sufficient; do not rebuild or navigate.
                    showingSettings = true;
                    settingsSubpage = "wallpaper";
                }
            }
        });
        dialog.show();
        dialog.setCanceledOnTouchOutside(true);
        animateDialogEntrance(dialog);
        if (dialog.getWindow() != null) {
            if (dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null)
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(ACCENT);
            if (dialog.getButton(AlertDialog.BUTTON_NEGATIVE) != null)
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(ACCENT);
            // Keep the editor as a compact floating panel; the preview itself carries
            // the exact device-screen aspect ratio and never paints a black full-screen layer.
            int width = Math.min(getResources().getDisplayMetrics().widthPixels - dp(32), dp(440));
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(Math.max(dp(280), width), ViewGroup.LayoutParams.WRAP_CONTENT);
            dialog.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
    }

    private android.graphics.Bitmap createPositionedSystemWallpaper(android.graphics.Bitmap source, float offsetX, float offsetY) {
        float screenRatio = getResources().getDisplayMetrics().widthPixels
            / (float) Math.max(1, getResources().getDisplayMetrics().heightPixels);
        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();
        int cropWidth = sourceWidth;
        int cropHeight = sourceHeight;
        if (sourceWidth / (float) sourceHeight > screenRatio) {
            cropWidth = Math.max(1, Math.round(sourceHeight * screenRatio));
        } else {
            cropHeight = Math.max(1, Math.round(sourceWidth / screenRatio));
        }
        int extraX = sourceWidth - cropWidth;
        int extraY = sourceHeight - cropHeight;
        int left = Math.max(0, Math.min(extraX,
            Math.round(extraX * (0.5f + 0.5f * Math.max(-1f, Math.min(1f, offsetX))))));
        int top = Math.max(0, Math.min(extraY,
            Math.round(extraY * (0.5f + 0.5f * Math.max(-1f, Math.min(1f, offsetY))))));
        android.graphics.Bitmap output = android.graphics.Bitmap.createBitmap(
            cropWidth, cropHeight, android.graphics.Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        paint.setFilterBitmap(true);
        canvas.drawBitmap(source, null, new RectF(-left, -top, sourceWidth - left, sourceHeight - top), paint);
        return output;
    }

    private final class WallpaperPositionPreview extends View {
        private final android.graphics.Bitmap bitmap;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint framePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint scrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float offsetX;
        private float offsetY;
        private float downX;
        private float downY;
        private float downOffsetX;
        private float downOffsetY;
        private float zoom = 1f;
        private boolean scaling;
        private RectF viewport = new RectF();
        private final float viewportRatio;
        private final boolean preserveSourceRatio;
        private final Paint landscapeFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final android.view.ScaleGestureDetector scaleDetector;
        WallpaperPositionPreview(android.content.Context context, android.graphics.Bitmap bitmap,
                float initialOffsetX, float initialOffsetY) {
            this(context, bitmap, initialOffsetX, initialOffsetY, 1f);
        }
        WallpaperPositionPreview(android.content.Context context, android.graphics.Bitmap bitmap,
                float initialOffsetX, float initialOffsetY, float ratioMultiplier) {
            this(context, bitmap, initialOffsetX, initialOffsetY, ratioMultiplier, false);
        }
        WallpaperPositionPreview(android.content.Context context, android.graphics.Bitmap bitmap,
                float initialOffsetX, float initialOffsetY, float ratioMultiplier, boolean preserveSourceRatio) {
            super(context);
            this.bitmap = bitmap;
            this.preserveSourceRatio = preserveSourceRatio;
            viewportRatio = getResources().getDisplayMetrics().widthPixels
                / (float) Math.max(1, getResources().getDisplayMetrics().heightPixels)
                * Math.max(1f, ratioMultiplier);
            landscapeFillPaint.setAlpha(105);
            offsetX = Math.max(-1f, Math.min(1f, initialOffsetX));
            offsetY = Math.max(-1f, Math.min(1f, initialOffsetY));
            setBackgroundColor(prefs.isDark() ? Color.rgb(22,20,18) : Color.rgb(246,243,239));
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            framePaint.setStyle(Paint.Style.STROKE);
            framePaint.setStrokeWidth(Math.max(2f, getResources().getDisplayMetrics().density * 1.5f));
            framePaint.setColor(ACCENT);
            framePaint.setShadowLayer(2f, 0f, 0f, Color.TRANSPARENT);
            scrimPaint.setColor(Color.TRANSPARENT);
            scaleDetector = new android.view.ScaleGestureDetector(context,
                new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override public boolean onScaleBegin(android.view.ScaleGestureDetector detector) {
                        scaling = true;
                        return true;
                    }
                    @Override public boolean onScale(android.view.ScaleGestureDetector detector) {
                        zoom = Math.max(1f, Math.min(4f, zoom * detector.getScaleFactor()));
                        invalidate();
                        return true;
                    }
                    @Override public void onScaleEnd(android.view.ScaleGestureDetector detector) {
                        scaling = false;
                    }
                });
        }
        void panBy(float dx, float dy) {
            offsetX = Math.max(-1f, Math.min(1f, offsetX + dx));
            offsetY = Math.max(-1f, Math.min(1f, offsetY + dy));
            invalidate();
        }
        void zoomBy(float factor) {
            setZoomFactor(zoom * factor);
        }
        void setZoomFactor(float value) {
            zoom = Math.max(1f, Math.min(4f, value));
            invalidate();
        }
        float positionOffsetX() { return offsetX; }
        float positionOffsetY() { return offsetY; }
        float zoomFactor() { return zoom; }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (bitmap == null || bitmap.isRecycled() || getWidth() <= 0 || getHeight() <= 0) return;
            float ratio = viewportRatio;
            float frameW = getWidth() - dp(20);
            float frameH = frameW / Math.max(0.2f, ratio);
            if (frameH > getHeight() - dp(20)) {
                frameH = getHeight() - dp(20);
                frameW = frameH * ratio;
            }
            float frameL = (getWidth() - frameW) / 2f;
            float frameT = (getHeight() - frameH) / 2f;
            viewport.set(frameL, frameT, frameL + frameW, frameT + frameH);
            canvas.save();
            canvas.clipRect(viewport);
            // Always preserve the original image ratio. Landscape editing uses a
            // cover crop so horizontal dragging changes the visible source region.
            float scale = Math.max(frameW / bitmap.getWidth(), frameH / bitmap.getHeight()) * zoom;
            float drawW = bitmap.getWidth() * scale;
            float drawH = bitmap.getHeight() * scale;
            float travelX = Math.abs(drawW - frameW) / 2f;
            float travelY = Math.abs(drawH - frameH) / 2f;
            float left = frameL + (frameW - drawW) / 2f - travelX * offsetX;
            float top = frameT + (frameH - drawH) / 2f - travelY * offsetY;
            canvas.drawBitmap(bitmap, null, new RectF(left, top, left + drawW, top + drawH), paint);
            canvas.restore();
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setColor(0x18000000);
            canvas.drawRoundRect(viewport, dp(4), dp(4), fill);
            canvas.drawRoundRect(viewport, dp(4), dp(4), framePaint);
        }
        @Override public boolean onTouchEvent(android.view.MotionEvent event) {
            if (bitmap == null || bitmap.isRecycled()) return false;
            android.view.ViewParent touchParent = getParent();
            int touchAction = event.getActionMasked();
            if (touchParent != null && (touchAction == android.view.MotionEvent.ACTION_DOWN
                    || touchAction == android.view.MotionEvent.ACTION_MOVE
                    || touchAction == android.view.MotionEvent.ACTION_POINTER_DOWN))
                touchParent.requestDisallowInterceptTouchEvent(true);
            if (touchParent != null && (touchAction == android.view.MotionEvent.ACTION_UP
                    || touchAction == android.view.MotionEvent.ACTION_CANCEL))
                touchParent.requestDisallowInterceptTouchEvent(false);
            scaleDetector.onTouchEvent(event);
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_POINTER_UP) {
                downX = event.getX(0);
                downY = event.getY(0);
                downOffsetX = offsetX;
                downOffsetY = offsetY;
                return true;
            }
            if (event.getPointerCount() > 1 || scaling
                    || event.getActionMasked() == android.view.MotionEvent.ACTION_POINTER_DOWN) return true;
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                downX = event.getX();
                downY = event.getY();
                downOffsetX = offsetX;
                downOffsetY = offsetY;
                return true;
            }
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_MOVE) {
                float ratio = viewportRatio;
                float frameW = getWidth() - dp(20);
                float frameH = Math.min(getHeight() - dp(20), frameW / Math.max(0.2f, ratio));
                frameW = frameH * ratio;
                float scale = Math.max(frameW / bitmap.getWidth(), frameH / bitmap.getHeight()) * zoom;
                float overflowX = Math.max(1f, Math.abs(bitmap.getWidth() * scale - frameW) / 2f);
                float overflowY = Math.max(1f, Math.abs(bitmap.getHeight() * scale - frameH) / 2f);
                offsetX = Math.max(-1f, Math.min(1f, downOffsetX - (event.getX() - downX) / overflowX));
                offsetY = Math.max(-1f, Math.min(1f, downOffsetY - (event.getY() - downY) / overflowY));
                invalidate();
                return true;
            }
            return event.getActionMasked() == android.view.MotionEvent.ACTION_UP
                || event.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL;
        }
    }

    // Home, Lock Screen and Landscape use one identical device-screen crop pipeline.
    // Landscape's two-page panorama remains a separate launcher drawable; Android's
    // system wallpaper surface always receives this correctly cropped one-screen bitmap.
    private void applySystemWallpaperSurface(android.net.Uri uri, float offsetX, float offsetY,
            float zoom, int which, String surfaceName, boolean silent) {
        if (uri == null) return;
        if (which == android.app.WallpaperManager.FLAG_LOCK && Build.VERSION.SDK_INT < 24) return;
        wallpaperExecutor.execute(() -> {
            android.graphics.Bitmap bitmap = null;
            boolean retainHomeBitmap = false;
            try {
                int targetWidth = Math.max(1, getResources().getDisplayMetrics().widthPixels);
                int targetHeight = Math.max(1, getResources().getDisplayMetrics().heightPixels);
                bitmap = decodeWallpaperCrop(uri, targetWidth, targetHeight, offsetX, offsetY, zoom);
                if (bitmap == null) throw new java.io.IOException(surfaceName + " wallpaper crop failed.");
                if (which == android.app.WallpaperManager.FLAG_SYSTEM) {
                    // Publish the ready crop before the potentially slow system wallpaper
                    // transaction. Home can draw this exact bitmap without decoding again.
                    cachedWallpaperBitmapUri = uri.toString() + "|" + targetWidth + "x" + targetHeight
                        + "|" + offsetX + "|" + offsetY + "|" + zoom;
                    cachedWallpaperBitmap = bitmap;
                    retainHomeBitmap = true;
                }
                android.app.WallpaperManager manager = android.app.WallpaperManager.getInstance(this);
                if (Build.VERSION.SDK_INT >= 24)
                    manager.setBitmap(bitmap, null, true, which);
                else
                    manager.setBitmap(bitmap);
                gestureHandler.post(() -> {
                    if (isFinishing()) return;
                    // The preview already represents the selected source and crop. Rebinding
                    // it here restarted image loading and caused the last small visible blink.
                    // The system surface update does not require rebuilding either preview.
                });
            } catch (Throwable error) {
                android.util.Log.e("QRierrM", surfaceName + " system wallpaper could not be updated.", error);
                if (!silent) gestureHandler.post(() -> showMessage(isIndonesian()
                    ? "Wallpaper " + surfaceName + " tersimpan, tetapi penerapan sistem gagal."
                    : surfaceName + " wallpaper was saved, but the system update failed."));
            } finally {
                if (!retainHomeBitmap && bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
                gestureHandler.post(this::releaseWallpaperManagerReturnProtectionAfterApply);
            }
        });
    }

    private void applySystemHomeWallpaper(android.net.Uri uri, float offsetX, float offsetY) {
        applySystemHomeWallpaper(uri, offsetX, offsetY, 1f, false);
    }

    private void applySystemHomeWallpaper(android.net.Uri uri, float offsetX, float offsetY, float zoom) {
        applySystemHomeWallpaper(uri, offsetX, offsetY, zoom, false);
    }

    private void applySystemHomeWallpaper(android.net.Uri uri, float offsetX, float offsetY, boolean silent) {
        applySystemHomeWallpaper(uri, offsetX, offsetY, 1f, silent);
    }

    private void applySystemHomeWallpaper(android.net.Uri uri, float offsetX, float offsetY,
            float zoom, boolean silent) {
        applySystemWallpaperSurface(uri, offsetX, offsetY, zoom,
            android.app.WallpaperManager.FLAG_SYSTEM, "Home", silent);
    }

    private void applySystemLockWallpaper(android.net.Uri uri, float offsetX, float offsetY) {
        applySystemLockWallpaper(uri, offsetX, offsetY, 1f);
    }

    private void applySystemLockWallpaper(android.net.Uri uri, float offsetX, float offsetY, float zoom) {
        applySystemWallpaperSurface(uri, offsetX, offsetY, zoom,
            android.app.WallpaperManager.FLAG_LOCK, "Lock Screen", false);
    }

    private void clearSystemWallpaperSilently(int which) {
        wallpaperExecutor.execute(() -> {
            try {
                android.app.WallpaperManager manager = android.app.WallpaperManager.getInstance(this);
                if (Build.VERSION.SDK_INT >= 24) manager.clear(which);
                else manager.clear();
                gestureHandler.post(() -> {
                    if (isFinishing()) return;
                    // Preview is already placed in its final cleared state by the caller.
                    // Avoid rebinding/redecoding after WallpaperManager returns.
                    if ((which & android.app.WallpaperManager.FLAG_SYSTEM) != 0) refreshAllBuiltInClockWidgets();
                });
            } catch (Throwable error) {
                android.util.Log.e("QRierrM", "System wallpaper clear failed.", error);
            } finally {
                gestureHandler.post(this::releaseWallpaperManagerReturnProtectionAfterApply);
            }
        });
    }

    private void applySystemHomeWallpaper(android.net.Uri uri) {
        android.content.SharedPreferences wallpaperPrefs =
            getSharedPreferences("qrierr_launcher", MODE_PRIVATE);
        applySystemHomeWallpaper(uri,
            wallpaperPrefs.getFloat("wallpaper_position_x", 0f),
            wallpaperPrefs.getFloat("wallpaper_position_y", 0f),
            wallpaperPrefs.getFloat("wallpaper_zoom", 1f), false);
    }

    private void applySystemSolidWallpaper(int color) {
        applySystemSolidWallpaper(color, true, false);
    }

    private void applySystemSolidWallpaper(int color, boolean includeLockScreen) {
        applySystemSolidWallpaper(color, includeLockScreen, false);
    }

    private void applySystemSolidWallpaper(int color, boolean includeLockScreen, boolean silent) {
        wallpaperExecutor.execute(() -> {
            android.app.WallpaperManager manager = android.app.WallpaperManager.getInstance(this);
            // A small uniform bitmap is scaled by WallpaperManager across the complete
            // system wallpaper surface without allocating a large full-screen bitmap.
            android.graphics.Bitmap pixel = android.graphics.Bitmap.createBitmap(
                64, 64, android.graphics.Bitmap.Config.ARGB_8888);
            pixel.eraseColor(color);
            try {
                if (Build.VERSION.SDK_INT >= 24) {
                    int which = android.app.WallpaperManager.FLAG_SYSTEM;
                    if (includeLockScreen) which |= android.app.WallpaperManager.FLAG_LOCK;
                    manager.setBitmap(pixel, null, true, which);
                } else {
                    manager.setBitmap(pixel);
                }
                gestureHandler.post(() -> {
                    if (isFinishing()) return;
                    if (wallpaperHomePreview != null) bindWallpaperPreview(wallpaperHomePreview, false);
                    if (wallpaperLockPreview != null) bindWallpaperPreview(wallpaperLockPreview, true);
                });
            } catch (Exception error) {
                android.util.Log.e("QRierrM", "Solid system wallpaper could not be updated.", error);
                if (!silent) gestureHandler.post(() -> showMessage(isIndonesian()
                    ? "Warna tersimpan, tetapi wallpaper sistem gagal diperbarui."
                    : "Color saved, but the system wallpaper could not be updated."));
            } finally {
                pixel.recycle();
                gestureHandler.post(this::releaseWallpaperManagerReturnProtectionAfterApply);
            }
        });
    }

    private void applySolidWallpaperColor(int color) {
        // Keep the launcher preview and both Android system wallpaper surfaces in sync.
        applySystemSolidWallpaper(color);
        prefs.setWallpaperUri(null);
        prefs.setWallpaperSolidColor(color);
        getSharedPreferences("qrierr_launcher", MODE_PRIVATE).edit()
            .remove("solid_wallpaper_color")
            .remove("wallpaper_position_x")
            .remove("wallpaper_position_y")
            .remove("wallpaper_zoom")
            .apply();
        cachedWallpaperBitmapUri = null;
        cachedWallpaperBitmap = null;
        if (wallpaperHomePreview != null) bindWallpaperPreview(wallpaperHomePreview, false);
        if (wallpaperLockPreview != null) bindWallpaperPreview(wallpaperLockPreview, true);
    }

    private void clearDeviceWallpaper(boolean lock) {
        protectWallpaperManagerReturn();
        // Clear/apply system wallpaper off the UI thread. Keep Wallpaper Manager visible
        // and do not show a transient confirmation dialog or navigate away from this page.
        if (lock) {
            getSharedPreferences("qrierr_launcher", MODE_PRIVATE).edit()
                .remove("lock_wallpaper_preview_uri")
                .remove("lock_wallpaper_position_x")
                .remove("lock_wallpaper_position_y")
                .remove("lock_wallpaper_zoom")
                .apply();
            clearSystemWallpaperSilently(android.app.WallpaperManager.FLAG_LOCK);
            if (showingSettings && "wallpaper".equals(settingsSubpage)) {
                showingAppManager = false;
                wallpaperPickerFromSettings = true;
            }
            return;
        }
        // Invalidate any in-flight decode before changing the URI. Otherwise an
        // older background task can finish after Clear and repaint the removed image,
        // causing a flash and unnecessary frame work.
        wallpaperLoadGeneration++;
        if (wallpaperLoadTask != null) wallpaperLoadTask.cancel(true);
        wallpaperLoadTask = null;
        // Home and Landscape are independent surfaces. Clearing Home must never
        // re-apply the Landscape image to Android's system wallpaper.
        prefs.setWallpaperUri(null);
        prefs.setWallpaperSolidColor(Color.TRANSPARENT);
        if (wallpaperHomePreview != null) {
            wallpaperHomePreview.setImageDrawable(null);
            wallpaperHomePreview.setBackgroundColor(prefs.uiBackgroundColor());
        }
        clearSystemWallpaperSilently(android.app.WallpaperManager.FLAG_SYSTEM);
        prefs.setWallpaperDimOpacity(0);
        getSharedPreferences("qrierr_launcher", MODE_PRIVATE).edit()
            .remove("solid_wallpaper_color")
            .remove("wallpaper_position_x")
            .remove("wallpaper_position_y")
            .remove("wallpaper_zoom")
            .apply();
        // Keep the last decoded bitmap cached after Clear. It is no longer drawn, but
        // retaining it avoids a second full-resolution decode if the same wallpaper is
        // immediately selected again and prevents recycling a bitmap still referenced
        // by the previous frame during the Home hierarchy transition.
        // clearSystemWallpaperSilently refreshes the preview once the system operation
        // finishes; rebinding it here as well caused a blank-frame flicker.
        if (showingSettings && "wallpaper".equals(settingsSubpage)) {
            showingAppManager = false;
            wallpaperPickerFromSettings = true;
        }
    }

    private android.graphics.Bitmap decodeWallpaperCrop(android.net.Uri uri, int targetWidth,
            int targetHeight, float offsetX, float offsetY) throws java.io.IOException {
        return decodeWallpaperCrop(uri, targetWidth, targetHeight, offsetX, offsetY, 1f);
    }

    private android.graphics.Bitmap decodeWallpaperCrop(android.net.Uri uri, int targetWidth,
            int targetHeight, float offsetX, float offsetY, float zoom) throws java.io.IOException {
        android.graphics.BitmapRegionDecoder decoder = null;
        try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) throw new java.io.IOException("Wallpaper stream is unavailable.");
            decoder = android.graphics.BitmapRegionDecoder.newInstance(input, false);
            if (decoder == null) throw new java.io.IOException("Unsupported wallpaper image.");
            int sourceWidth = decoder.getWidth();
            int sourceHeight = decoder.getHeight();
            if (sourceWidth <= 0 || sourceHeight <= 0) throw new java.io.IOException("Invalid wallpaper dimensions.");
            // Zoom must crop the same screen aspect ratio at a smaller source rectangle.
            // Dividing only one crop dimension changes the aspect ratio and makes Android
            // re-fit/crop the result a second time, which discarded the editor's zoom.
            float targetAspect = targetWidth / (float)targetHeight;
            float zoomFactor = Math.max(1f, Math.min(4f, zoom));
            float sourceAspect = sourceWidth / (float)sourceHeight;
            int cropWidth;
            int cropHeight;
            if (sourceAspect > targetAspect) {
                cropHeight = Math.max(1, Math.round(sourceHeight / zoomFactor));
                cropWidth = Math.max(1, Math.min(sourceWidth, Math.round(cropHeight * targetAspect)));
            } else {
                cropWidth = Math.max(1, Math.round(sourceWidth / zoomFactor));
                cropHeight = Math.max(1, Math.min(sourceHeight, Math.round(cropWidth / targetAspect)));
            }
            int overflowX = Math.max(0, sourceWidth - cropWidth);
            int overflowY = Math.max(0, sourceHeight - cropHeight);
            int left = Math.max(0, Math.min(overflowX,
                Math.round(overflowX * (0.5f + 0.5f * Math.max(-1f, Math.min(1f, offsetX))))));
            int top = Math.max(0, Math.min(overflowY,
                Math.round(overflowY * (0.5f + 0.5f * Math.max(-1f, Math.min(1f, offsetY))))));
            android.graphics.Rect crop = new android.graphics.Rect(left, top,
                left + cropWidth, top + cropHeight);
            int sample = 1;
            while (crop.width() / (sample * 2) >= targetWidth
                    && crop.height() / (sample * 2) >= targetHeight
                    && sample <= (1 << 20)) sample *= 2;
            android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888;
            options.inDither = true;
            android.graphics.Bitmap decoded = decoder.decodeRegion(crop, options);
            if (decoded == null) throw new java.io.IOException("Region decoder returned no wallpaper bitmap.");
            // Deliver a bitmap with the exact requested system-wallpaper aspect ratio.
            // This prevents WallpaperManager from applying a second center crop.
            if (decoded.getWidth() == targetWidth && decoded.getHeight() == targetHeight) return decoded;
            android.graphics.Bitmap fitted = android.graphics.Bitmap.createBitmap(
                targetWidth, targetHeight, android.graphics.Bitmap.Config.ARGB_8888);
            Canvas fittedCanvas = new Canvas(fitted);
            Paint fittedPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            fittedCanvas.drawBitmap(decoded, null,
                new RectF(0f, 0f, targetWidth, targetHeight), fittedPaint);
            decoded.recycle();
            return fitted;
        } catch (Exception unsupportedRegion) {
            try {
                return decodeWallpaperCropFallback(uri, targetWidth, targetHeight,
                    offsetX, offsetY, zoom);
            } catch (Exception fallbackError) {
                throw new java.io.IOException("Wallpaper image could not be decoded by either crop decoder.",
                    fallbackError);
            }
        } finally {
            if (decoder != null) decoder.recycle();
        }
    }

    private android.graphics.Bitmap decodeWallpaperCropFallback(android.net.Uri uri,
            int targetWidth, int targetHeight, float offsetX, float offsetY, float zoom)
            throws java.io.IOException {
        android.graphics.Bitmap source = null;
        try {
            android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) throw new java.io.IOException("Wallpaper stream is unavailable.");
                android.graphics.BitmapFactory.decodeStream(input, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0)
                throw new java.io.IOException("Invalid wallpaper dimensions.");
            int sample = 1;
            while ((bounds.outWidth / (sample * 2) >= targetWidth
                    && bounds.outHeight / (sample * 2) >= targetHeight)
                    && sample <= (1 << 20)) sample *= 2;
            android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888;
            try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) throw new java.io.IOException("Wallpaper stream is unavailable.");
                source = android.graphics.BitmapFactory.decodeStream(input, null, options);
            }
            if (source == null) throw new java.io.IOException("Unsupported wallpaper format.");
            float aspect = targetWidth / (float) targetHeight;
            float factor = Math.max(1f, Math.min(4f, zoom));
            int cropWidth, cropHeight;
            if (source.getWidth() / (float) source.getHeight() > aspect) {
                cropHeight = Math.max(1, Math.round(source.getHeight() / factor));
                cropWidth = Math.max(1, Math.min(source.getWidth(), Math.round(cropHeight * aspect)));
            } else {
                cropWidth = Math.max(1, Math.round(source.getWidth() / factor));
                cropHeight = Math.max(1, Math.min(source.getHeight(), Math.round(cropWidth / aspect)));
            }
            int maxX = Math.max(0, source.getWidth() - cropWidth);
            int maxY = Math.max(0, source.getHeight() - cropHeight);
            int left = Math.max(0, Math.min(maxX, Math.round(maxX
                * (0.5f + 0.5f * Math.max(-1f, Math.min(1f, offsetX))))));
            int top = Math.max(0, Math.min(maxY, Math.round(maxY
                * (0.5f + 0.5f * Math.max(-1f, Math.min(1f, offsetY))))));
            android.graphics.Bitmap output = android.graphics.Bitmap.createBitmap(
                targetWidth, targetHeight, android.graphics.Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(output);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            android.graphics.Rect sourceRect = new android.graphics.Rect(left, top, left + cropWidth, top + cropHeight);
            canvas.drawBitmap(source, sourceRect, new RectF(0, 0, targetWidth, targetHeight), paint);
            source.recycle();
            source = null;
            return output;
        } catch (OutOfMemoryError memory) {
            throw new java.io.IOException("Not enough memory to decode this wallpaper.", memory);
        } finally {
            if (source != null && !source.isRecycled()) source.recycle();
        }
    }

    private void setWallpaperBackgroundSmooth(View target, Drawable next) {
        if (target == null || next == null) return;
        Drawable previous = target.getBackground();
        if (previous instanceof ColorDrawable && next instanceof ColorDrawable
                && ((ColorDrawable) previous).getColor() == ((ColorDrawable) next).getColor()) return;
        // Swap only after the replacement is fully decoded. TransitionDrawable can
        // briefly detach custom Drawable callbacks and expose a black frame on Home.
        target.setBackground(next);
        target.invalidate();
    }

    private void setWallpaperPreviewDrawable(ImageView target, Drawable next) {
        if (target == null || next == null) return;
        // Keep the previous preview until the new drawable is ready, then atomically swap.
        target.setImageDrawable(next);
        target.invalidate();
    }

    private void applyWallpaper() {
        applyWallpaper(false);
    }

    private void applyWallpaper(boolean forceHomeWallpaper) {
        if (root == null || showingSettings || showingAppManager) return;
        final LinearLayout targetRoot = homeShell != null ? homeShell : root;
        final int generation = ++wallpaperLoadGeneration;
        final String saved = prefs.wallpaperUri();
        final String landscapeSaved = prefs.landscapeWallpaperUri();
        final int dimOpacity = prefs.wallpaperDimOpacity();
        final int solid = prefs.wallpaperSolidColor();

        if (wallpaperLoadTask != null) wallpaperLoadTask.cancel(true);
        // A configured Landscape image owns the entire shell background; never paint Home wallpaper over it.
        if (!forceHomeWallpaper && landscapeSaved != null && !landscapeSaved.isEmpty()) return;
        if (saved == null) {
            Drawable next;
            if (solid != Color.TRANSPARENT) {
                ColorDrawable base = new ColorDrawable(solid);
                ColorDrawable shade = new ColorDrawable(Color.BLACK);
                shade.setAlpha(dimOpacity * 255 / 100);
                next = new LayerDrawable(new Drawable[]{base, shade});
            } else {
                next = new ColorDrawable(background);
            }
            targetRoot.setLayerType(View.LAYER_TYPE_NONE, null);
            // Clearing wallpaper is a real background transition too. Never replace
            // the last rendered frame with a blank color while the shell is rebuilt.
            setWallpaperBackgroundSmooth(targetRoot, next);
            return;
        }

        // Keep the current wallpaper visible while the replacement is decoded off the UI thread.
        wallpaperLoadTask = wallpaperExecutor.submit(() -> {
            Drawable image = null;
            boolean svgImage = false;
            Exception failure = null;
            try {
                android.net.Uri uri = android.net.Uri.parse(saved);
                svgImage = isSvgUri(uri);
                if (svgImage) {
                    try (java.io.InputStream stream = getContentResolver().openInputStream(uri)) {
                        if (stream == null) throw new java.io.IOException("Wallpaper stream is unavailable.");
                        SVG svg = SVG.getFromInputStream(stream);
                        if (svg == null) throw new java.io.IOException("Invalid SVG wallpaper.");
                        image = new PictureDrawable(svg.renderToPicture());
                    }
                } else {
                    android.content.SharedPreferences wallpaperPrefs = getSharedPreferences("qrierr_launcher", MODE_PRIVATE);
                    float horizontalOffset = wallpaperPrefs.getFloat("wallpaper_position_x", 0f);
                    float verticalOffset = wallpaperPrefs.getFloat("wallpaper_position_y", 0f);
                    float zoom = wallpaperPrefs.getFloat("wallpaper_zoom", 1f);
                    int targetWidth = Math.max(1, getResources().getDisplayMetrics().widthPixels);
                    int targetHeight = Math.max(1, getResources().getDisplayMetrics().heightPixels);
                    String cacheKey = saved + "|" + targetWidth + "x" + targetHeight
                        + "|" + horizontalOffset + "|" + verticalOffset + "|" + zoom;
                    android.graphics.Bitmap bitmap = cacheKey.equals(cachedWallpaperBitmapUri)
                        && cachedWallpaperBitmap != null && !cachedWallpaperBitmap.isRecycled()
                        ? cachedWallpaperBitmap : decodeWallpaperCrop(uri, targetWidth, targetHeight,
                            horizontalOffset, verticalOffset, zoom);
                    if (bitmap == null) throw new java.io.IOException("Wallpaper decode failed.");
                    cachedWallpaperBitmap = bitmap;
                    cachedWallpaperBitmapUri = cacheKey;
                    image = new CenterCropDrawable(bitmap, 0f, 0f);
                }
            } catch (Exception error) {
                failure = error;
                // If the source provider cannot decode the selected URI but Android has
                // already accepted it as the system wallpaper, reuse that rendered surface.
                try {
                    Drawable systemWallpaper = android.app.WallpaperManager.getInstance(
                        MainActivity.this).getDrawable();
                    if (systemWallpaper != null) {
                        image = systemWallpaper;
                        failure = null;
                    }
                } catch (Exception fallbackError) {
                    error.addSuppressed(fallbackError);
                }
            }
            final Drawable decoded = image;
            final boolean useSoftwareLayer = svgImage;
            final Exception decodeFailure = failure;
            gestureHandler.post(() -> {
                if (isFinishing() || generation != wallpaperLoadGeneration
                        || homeShell != targetRoot || showingSettings || showingAppManager) return;
                if (decodeFailure != null) {
                    android.util.Log.w("QRierrM", "Wallpaper could not be decoded.", decodeFailure);
                    targetRoot.setLayerType(View.LAYER_TYPE_NONE, null);
                    if (targetRoot.getBackground() == null)
                        targetRoot.setBackgroundColor(background);
                    showMessage(isIndonesian()
                        ? "Gambar wallpaper tidak dapat dibaca. Tampilan Home dipertahankan."
                        : "Wallpaper image could not be decoded. The current Home display was preserved.");
                    return;
                }
                if (decoded != null) {
                    targetRoot.setLayerType(useSoftwareLayer ? View.LAYER_TYPE_SOFTWARE : View.LAYER_TYPE_NONE, null);
                    String landscapeUri = prefs.landscapeWallpaperUri();
                    boolean landscapeAlreadyReady = landscapeUri != null
                        && landscapeUri.equals(cachedLandscapeWallpaperUri)
                        && cachedLandscapeWallpaperBitmap != null
                        && !cachedLandscapeWallpaperBitmap.isRecycled();
                    if (!landscapeAlreadyReady) {
                        ColorDrawable shade = new ColorDrawable(Color.BLACK);
                        shade.setAlpha(dimOpacity * 255 / 100);
                        setWallpaperBackgroundSmooth(targetRoot,
                            new LayerDrawable(new Drawable[]{decoded, shade}));
                    }
                }
            });
        });
    }

    @Override protected void onDestroy() {
        wallpaperLoadGeneration++;
        if (wallpaperLoadTask != null) wallpaperLoadTask.cancel(true);
        gestureHandler.removeCallbacks(refreshPackagesRunnable);
        wallpaperExecutor.shutdownNow();
        iconExecutor.shutdownNow();
        themeExecutor.shutdownNow();
        shizukuExecutor.shutdownNow();
        try {
            if (shizukuApiClass != null) {
                Class<?> permissionType = Class.forName("rikka.shizuku.Shizuku$OnRequestPermissionResultListener");
                Class<?> binderType = Class.forName("rikka.shizuku.Shizuku$OnBinderReceivedListener");
                if (shizukuPermissionListener != null)
                    shizukuApiClass.getMethod("removeRequestPermissionResultListener", permissionType)
                        .invoke(null, shizukuPermissionListener);
                if (shizukuBinderListener != null)
                    shizukuApiClass.getMethod("removeBinderReceivedListener", binderType)
                        .invoke(null, shizukuBinderListener);
                if (shizukuUserServiceArgs != null && (shizukuBinding || shizukuServiceBound)) {
                    Class<?> argsType = Class.forName("rikka.shizuku.Shizuku$UserServiceArgs");
                    shizukuApiClass.getMethod("unbindUserService", argsType,
                        android.content.ServiceConnection.class, boolean.class)
                        .invoke(null, shizukuUserServiceArgs, shizukuServiceConnection, true);
                }
            }
        } catch (Exception ignored) { }
        shizukuFreezeBinder = null;
        shizukuServiceBound = false;
        pendingAppIconLoads.clear();
        if (packageReceiverRegistered) {
            try { unregisterReceiver(packageChangeReceiver); } catch (Exception ignored) {}
            packageReceiverRegistered = false;
        }
        super.onDestroy();
    }

    private void renderAppDock() {
        String position = prefs.dockPosition();
        boolean vertical = "left".equals(position) || "right".equals(position);
        int iconSize = Math.min(prefs.iconSizeDp(), 56);
        LinearLayout dock = new LinearLayout(this);
        dock.setGravity(Gravity.CENTER);
        dock.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        dock.setPadding(dp(8), dp(8), dp(8), dp(8));
        dock.setBackgroundColor(Color.TRANSPARENT);
        dock.setOnDragListener((target, event) -> {
            if (event.getAction() == android.view.DragEvent.ACTION_DROP
                    && event.getClipData() != null && event.getClipData().getItemCount() > 0) {
                CharSequence value = event.getClipData().getItemAt(0).getText();
                if (value != null) addToDock(value.toString());
            }
            return true;
        });
        java.util.List<String> names = temporaryHideAll ? new java.util.ArrayList<>() : orderedDockApps();
        for (String packageName : names) {
            if (prefs.isHidden(packageName) || !prefs.folderFor(packageName).isEmpty()) continue;
            ResolveInfo app = findApp(packageName);
            if (app == null) continue;
            ImageView icon = appIcon(app, iconSize);
            if (!LauncherPrefs.SIMPLE.equals(prefs.mode())) attachAppDragGesture(icon, app);
            icon.setOnClickListener(v -> launch(app));
            icon.setOnLongClickListener(v -> {
                new AnimatedAlertDialogBuilder().setTitle(appLabel(app))
                    .setItems(new String[]{isIndonesian() ? "Hapus dari Dock" : "Remove from Dock",
                        isIndonesian() ? "Opsi aplikasi" : "App options"}, (dialog, which) -> {
                        if (which == 0) removeFromDock(packageName); else appOptions(app, icon);
                    }).show();
                return true;
            });
            icon.setOnDragListener((v, event) -> {
                if (event.getAction() == android.view.DragEvent.ACTION_DROP
                        && event.getClipData() != null && event.getClipData().getItemCount() > 0) {
                    CharSequence value = event.getClipData().getItemAt(0).getText();
                    if (value != null) reorderDockApp(value.toString(), packageName);
                }
                return true;
            });
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(iconSize), dp(iconSize));
            if (vertical) iconParams.topMargin = iconParams.bottomMargin = dp(3);
            else iconParams.leftMargin = iconParams.rightMargin = dp(3);
            dock.addView(icon, iconParams);
        }
        java.util.List<String> dockedFolders = temporaryHideAll ? new java.util.ArrayList<>()
            : new java.util.ArrayList<>(prefs.dockFolders());
        Collections.sort(dockedFolders, String.CASE_INSENSITIVE_ORDER);
        for (String folder : dockedFolders) {
            if (!prefs.folderNames().contains(folder) || visiblePackagesInFolder(folder).isEmpty()) continue;
            View group = folderDockIconView(folder, iconSize);
            LinearLayout.LayoutParams groupParams = new LinearLayout.LayoutParams(dp(iconSize), dp(iconSize));
            if (vertical) groupParams.topMargin = groupParams.bottomMargin = dp(3);
            else groupParams.leftMargin = groupParams.rightMargin = dp(3);
            dock.addView(group, groupParams);
        }

        View scroll;
        if (vertical) {
            ScrollView scrollView = new ScrollView(this);
            scrollView.setFillViewport(false);
            scrollView.setVerticalScrollBarEnabled(false);
            scrollView.addView(dock, new FrameLayout.LayoutParams(-2, -2));
            scroll = scrollView;
        } else {
            HorizontalScrollView scrollView = new HorizontalScrollView(this);
            scrollView.setHorizontalScrollBarEnabled(false);
            scrollView.setFillViewport(false);
            scrollView.addView(dock, new FrameLayout.LayoutParams(-2, -2));
            scroll = scrollView;
        }
        int dockAlpha = uiBackgroundAlpha();
        int dockColor = prefs.uiBackgroundColor();
        GradientDrawable dockBackground = round(Color.argb(dockAlpha, Color.red(dockColor),
            Color.green(dockColor), Color.blue(dockColor)), 22);
        dockBackground.setStroke(uiOutlineStroke(), ACCENT);
        scroll.setBackground(new android.graphics.drawable.InsetDrawable(dockBackground, dp(1)));
        if (scroll instanceof ViewGroup) {
            ((ViewGroup) scroll).setClipToPadding(false);
            ((ViewGroup) scroll).setClipChildren(false);
        }
        scroll.setPadding(dp(2), dp(2), dp(2), dp(2));
        scroll.setOnDragListener((target, event) -> {
            if (event.getAction() == android.view.DragEvent.ACTION_DROP
                    && event.getClipData() != null && event.getClipData().getItemCount() > 0) {
                CharSequence value = event.getClipData().getItemAt(0).getText();
                if (value != null) addToDock(value.toString());
            }
            return true;
        });
        FrameLayout dockFrame = new FrameLayout(this);
        dockFrame.setClipChildren(false);
        dockFrame.setClipToPadding(false);
        appDockFrame = dockFrame;
        dockFrame.setVisibility(temporaryHideAll || dock.getChildCount() == 0
            ? View.GONE : View.VISIBLE);
        dockFrame.addView(scroll, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        LinearLayout.LayoutParams params;
        if (vertical) {
            FrameLayout.LayoutParams sideParams = new FrameLayout.LayoutParams(-2, -1,
                "left".equals(position) ? Gravity.LEFT | Gravity.CENTER_VERTICAL
                    : Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            sideParams.leftMargin = dp(2);
            sideParams.rightMargin = dp(2);
            screenRoot.addView(dockFrame, sideParams);
        } else {
            params = new LinearLayout.LayoutParams(-1, -2);
            params.leftMargin = dp(18);
            params.rightMargin = dp(18);
            params.topMargin = dp(2);
            params.bottomMargin = dp(6);
            View controls = LauncherPrefs.SIMPLE.equals(prefs.mode())
                ? simpleBottomBar : completeBottomBar;
            boolean controlsAtTop = "top".equals(prefs.appControlsPosition());
            // A top-positioned control bar must never pull a bottom Dock upward.
            // When controls are at the bottom, place Dock immediately before them.
            int index = root.getChildCount();
            if (!controlsAtTop && controls != null && controls.getParent() == root)
                index = root.indexOfChild(controls);
            root.addView(dockFrame, Math.max(0, Math.min(index, root.getChildCount())), params);
        }
        // Draw the Dock above the full-width app panel without changing its
        // LinearLayout position (left must remain left, not be reordered to the end).
        if (Build.VERSION.SDK_INT >= 21) dockFrame.setElevation(dp(8));
        if (LauncherPrefs.SIMPLE.equals(prefs.mode())) {
            if (simpleBottomBar != null && simpleBottomBar.getParent() instanceof ViewGroup) {
                ((ViewGroup) simpleBottomBar.getParent()).removeView(simpleBottomBar);
            }
            LinearLayout bottomBar = new LinearLayout(this);
            bottomBar.setGravity(Gravity.CENTER_VERTICAL);
            boolean controlsAtTop = "top".equals(prefs.appControlsPosition());
            bottomBar.setPadding(dp(4), dp(controlsAtTop ? 2 : 5), dp(4),
                dp(controlsAtTop ? 4 : 28));
            if (simpleActionControls != null) {
                if (simpleActionControls.getParent() instanceof ViewGroup)
                    ((ViewGroup) simpleActionControls.getParent()).removeView(simpleActionControls);
                bottomBar.addView(simpleActionControls, new LinearLayout.LayoutParams(0, -2, 1f));
            }
            LinearLayout.LayoutParams commandParams = new LinearLayout.LayoutParams(dp(44), dp(44));
            commandParams.rightMargin = dp(8);
            bottomBar.addView(createCommandTerminalButton(), commandParams);
            bottomBar.addView(createSettingsGearButton(), new LinearLayout.LayoutParams(dp(44), dp(44)));
            LinearLayout.LayoutParams bottomBarParams = new LinearLayout.LayoutParams(-1, -2);
            LinearLayout barParent = root;
            if ("top".equals(prefs.appControlsPosition())) barParent.addView(bottomBar, 0, bottomBarParams);
            else barParent.addView(bottomBar, bottomBarParams);
            simpleBottomBar = bottomBar;
        }
    }


    private void toggleAppHiddenState(String packageName) {
        if (packageName == null || packageName.trim().isEmpty() || prefs == null) return;
        try {
            boolean hide = !prefs.isHidden(packageName);
            if (!prefs.setHidden(packageName, hide))
                throw new IllegalStateException("Could not persist app visibility.");
            if (showingAppManager) {
                showAppManager();
                return;
            }
            // Rebuild the launcher once from the committed visibility state. Do not mutate
            // a live ListView adapter and detach/recreate its Dock in the same frame.
            refreshVisibleAppsWithoutFlicker();
        } catch (RuntimeException error) {
            android.util.Log.e("QRierrM", "Could not change hidden state for " + packageName, error);
            try {
                if (!isFinishing() && !isDestroyed() && !showingSettings && !showingAppManager) render();
            } catch (RuntimeException recoveryError) {
                android.util.Log.e("QRierrM", "Launcher could not recover after changing hidden state.", recoveryError);
            }
        }
    }

    private void refreshVisibleAppsWithoutFlicker() {
        refreshLauncherCollectionsInPlace(true);
    }

    /**
     * Update only app collections affected by Hide, Dock and Group operations.
     * The Activity content view, Home shell, wallpaper drawable and page scroll state
     * remain attached; this avoids the one-frame blank/recreated window caused by render().
     */
    private void refreshLauncherCollectionsInPlace(boolean refreshWorkspace) {
        if (showingSettings || showingAppManager || homeShell == null || isFinishing() || isDestroyed()) return;
        try {
            if (drawerOverlay != null) {
                filterApps(drawerSearchQuery);
            } else if (LauncherPrefs.SIMPLE.equals(prefs.mode())) {
                filterSimpleApps();
            }
            if (refreshWorkspace && workspaceGestureArea != null) {
                workspaceGestureArea.removeAllViews();
                renderWorkspacePages(workspaceGestureArea, foreground);
                restoreAndroidWidgets();
            }
            if (appDockFrame != null && appDockFrame.getParent() instanceof ViewGroup)
                ((ViewGroup) appDockFrame.getParent()).removeView(appDockFrame);
            appDockFrame = null;
            renderAppDock();
        } catch (RuntimeException error) {
            android.util.Log.e("QRierrM", "In-place launcher collection refresh failed.", error);
            // Do not replace the Activity content view as a recovery shortcut: that was
            // the source of the visible flash. Keep the current screen intact instead.
        }
    }

    private java.util.List<String> orderedDockApps() {
        java.util.Set<String> installed = prefs.dockApps();
        java.util.List<String> result = new java.util.ArrayList<>();
        String saved = modeContentPreferences().getString("dock_app_order", "");
        if (!saved.isEmpty()) for (String name : saved.split("\n"))
            if (installed.contains(name) && !result.contains(name)) result.add(name);
        java.util.List<String> missing = new java.util.ArrayList<>(installed);
        missing.removeAll(result);
        java.util.Collections.sort(missing);
        result.addAll(missing);
        return result;
    }

    private boolean saveDockApps(java.util.List<String> order) {
        if (order == null || order.size() > 8 || new java.util.HashSet<>(order).size() != order.size()) return false;
        java.util.Set<String> previous = prefs.dockApps();
        java.util.Set<String> values = new java.util.LinkedHashSet<>(order);
        if (!prefs.setDockApps(values)) return false;
        boolean savedOrder = modeContentPreferences().edit()
            .putString("dock_app_order", android.text.TextUtils.join("\n", order)).commit();
        if (!savedOrder) prefs.setDockApps(previous);
        return savedOrder;
    }

    private void addToDock(String packageName) {
        if (isWorkspaceLocked()) return;
        if (findApp(packageName) == null || prefs.isHidden(packageName)
                || !prefs.folderFor(packageName).isEmpty()) return;
        java.util.List<String> order = orderedDockApps();
        if (order.contains(packageName)) return;
        if (order.size() >= 8) { showMessage("Dock is full."); return; }
        order.add(packageName);
        if (!saveDockApps(order)) { showMessage("Could not save Dock."); return; }
        refreshLauncherCollectionsInPlace(false);
    }

    private void removeFromDock(String packageName) {
        if (isWorkspaceLocked()) return;
        java.util.List<String> order = orderedDockApps();
        if (!order.remove(packageName)) return;
        if (!saveDockApps(order)) { showMessage("Could not save Dock."); return; }
        refreshLauncherCollectionsInPlace(false);
    }

    private void reorderDockApp(String source, String target) {
        if (isWorkspaceLocked()) return;
        java.util.List<String> order = orderedDockApps();
        if (!order.contains(source) || !order.contains(target) || source.equals(target)) return;
        order.remove(source);
        order.add(Math.max(0, order.indexOf(target)), source);
        if (!saveDockApps(order)) showMessage("Could not save Dock order.");
        else refreshLauncherCollectionsInPlace(false);
    }



    private void loadCustomLauncherTypeface() {
        String path = prefs == null ? null : prefs.customFontPath();
        if (path == null || path.trim().isEmpty()) return;
        try {
            File font = new File(path);
            if (font.isFile() && font.length() > 0L && font.length() <= 20L * 1024L * 1024L)
                customLauncherTypeface = Typeface.createFromFile(font.getAbsolutePath());
        } catch (Exception error) {
            android.util.Log.w("QRierrM", "Could not load custom launcher font.", error);
            customLauncherTypeface = null;
        }
    }

    private void openLauncherFontPicker() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.setType("*/*");
        pick.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
            "font/ttf", "font/otf", "application/x-font-ttf",
            "application/x-font-opentype", "application/octet-stream"
        });
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { startActivityForResult(pick, PICK_LAUNCHER_FONT_REQUEST); }
        catch (Exception error) {
            showMessage(isIndonesian() ? "Tidak dapat membuka pemilih font." : "Could not open the font picker.");
        }
    }

    private void importLauncherFont(android.net.Uri uri) {
        try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch (Exception ignored) { }
        try {
            iconExecutor.execute(() -> {
                File temporary = null;
                File target = null;
                Typeface loaded = null;
                String failure = null;
                try {
                    String name = uri.getLastPathSegment() == null ? "" : uri.getLastPathSegment().toLowerCase(Locale.ROOT);
                    String extension = name.endsWith(".otf") ? ".otf" : name.endsWith(".ttf") ? ".ttf" : "";
                    if (extension.isEmpty()) {
                        String mime = getContentResolver().getType(uri);
                        if ("font/otf".equalsIgnoreCase(mime) || "application/x-font-opentype".equalsIgnoreCase(mime))
                            extension = ".otf";
                        else if ("font/ttf".equalsIgnoreCase(mime) || "application/x-font-ttf".equalsIgnoreCase(mime))
                            extension = ".ttf";
                    }
                    if (extension.isEmpty()) throw new java.io.IOException("Choose a .ttf or .otf font file.");
                    File directory = new File(android.os.Environment.getExternalStorageDirectory(),
                        "QRierr Documents/QRierrM/Fonts");
                    if ((!directory.exists() && !directory.mkdirs()) || !directory.isDirectory())
                        directory = new File(getFilesDir(), "Fonts");
                    if (!directory.exists() && !directory.mkdirs())
                        throw new java.io.IOException("Cannot create QRierrM/Fonts directory.");
                    target = new File(directory, "launcher-font" + extension);
                    temporary = new File(directory, "launcher-font" + extension + ".tmp");
                    try (java.io.InputStream input = getContentResolver().openInputStream(uri);
                         java.io.OutputStream output = new java.io.FileOutputStream(temporary)) {
                        if (input == null) throw new java.io.IOException("Cannot read selected font.");
                        byte[] buffer = new byte[8192];
                        int count; long total = 0;
                        while ((count = input.read(buffer)) != -1) {
                            total += count;
                            if (total > 20L * 1024L * 1024L)
                                throw new java.io.IOException("Font file exceeds 20 MB.");
                            output.write(buffer, 0, count);
                        }
                    }
                    Typeface.createFromFile(temporary.getAbsolutePath());
                    if (target.exists() && !target.delete())
                        throw new java.io.IOException("Cannot replace the previous font.");
                    if (!temporary.renameTo(target))
                        throw new java.io.IOException("Cannot save the selected font.");
                    loaded = Typeface.createFromFile(target.getAbsolutePath());
                    if (!prefs.setCustomFontPath(target.getAbsolutePath()))
                        throw new java.io.IOException("Could not save font settings.");
                } catch (Exception error) {
                    failure = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
                    if (temporary != null && temporary.exists()) temporary.delete();
                    android.util.Log.e("QRierrM", "Custom launcher font import failed.", error);
                }
                final Typeface ready = loaded;
                final String errorText = failure;
                gestureHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (errorText != null || ready == null) {
                        showMessage((isIndonesian() ? "Font gagal diterapkan: " : "Could not apply font: ")
                            + (errorText == null ? "Unknown error" : errorText));
                        if (showingSettings) showSettings();
                        return;
                    }
                    customLauncherTypeface = ready;
                    refreshAllBuiltInClockWidgets();
                    showingSettings = true;
                    showingAppManager = false;
                    showSettings();
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException error) {
            showMessage(isIndonesian() ? "Layanan font sedang sibuk." : "Font service is busy.");
        }
    }

    private void openBorderImagePicker() {
        preserveSettingsOnNextResume = showingSettings || showingAppManager;
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/png");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(Intent.createChooser(intent,
                isIndonesian() ? "Pilih border PNG dari Galeri" : "Choose PNG border from Gallery"), PICK_BORDER_IMAGE_REQUEST);
        } catch (Exception error) {
            preserveSettingsOnNextResume = false;
            showMessage(isIndonesian() ? "Galeri tidak tersedia." : "No image picker is available.");
        }
    }

    private void importCustomBorderImage(android.net.Uri uri) {
        try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch (Exception ignored) { }
        try {
            iconExecutor.execute(() -> {
                File temporary = null;
                File target = null;
                String failure = null;
                try {
                    String mime = getContentResolver().getType(uri);
                    if (mime != null && !"image/png".equalsIgnoreCase(mime))
                        throw new java.io.IOException("Only PNG border images are supported.");
                    android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
                        if (input == null) throw new java.io.IOException("Cannot read selected border.");
                        android.graphics.BitmapFactory.decodeStream(input, null, bounds);
                    }
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0
                            || bounds.outWidth > 4096 || bounds.outHeight > 4096)
                        throw new java.io.IOException("Invalid PNG border dimensions (maximum 4096 × 4096).");
                    File directory = new File(getFilesDir(), "theme-borders");
                    if (!directory.exists() && !directory.mkdirs())
                        throw new java.io.IOException("Cannot create custom border storage.");
                    target = new File(directory, "border-" + Long.toHexString(System.nanoTime()) + ".png");
                    temporary = new File(directory, target.getName() + ".tmp");
                    try (java.io.InputStream input = getContentResolver().openInputStream(uri);
                         java.io.OutputStream output = new java.io.FileOutputStream(temporary)) {
                        if (input == null) throw new java.io.IOException("Cannot read selected border.");
                        byte[] buffer = new byte[8192];
                        int count;
                        long total = 0;
                        while ((count = input.read(buffer)) != -1) {
                            total += count;
                            if (total > 5L * 1024L * 1024L)
                                throw new java.io.IOException("Custom border exceeds 5 MB.");
                            output.write(buffer, 0, count);
                        }
                    }
                    if (!temporary.renameTo(target))
                        throw new java.io.IOException("Cannot save custom border.");
                    if (!prefs.setIconBorderImageUri(android.net.Uri.fromFile(target).toString()))
                        throw new java.io.IOException("Could not save border preference.");
                } catch (Exception error) {
                    failure = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
                    if (temporary != null && temporary.exists()) temporary.delete();
                    if (target != null && target.exists()) target.delete();
                    android.util.Log.e("QRierrM", "Custom border import failed.", error);
                }
                final String errorText = failure;
                gestureHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (errorText != null) {
                        showMessage((isIndonesian() ? "Gagal mengimpor border PNG: " : "Could not import PNG border: ") + errorText);
                        return;
                    }
                    cachedBorderUri = null;
                    if (cachedBorderBitmap != null && !cachedBorderBitmap.isRecycled()) cachedBorderBitmap.recycle();
                    cachedBorderBitmap = null;
                    pendingBorderBitmapLoads.clear();
                    showingSettings = true;
                    showingAppManager = false;
                    showSettings();
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException error) {
            showMessage(isIndonesian() ? "Layanan impor border sedang sibuk." : "Border import is busy.");
        }
    }

    private TextView createSettingsGearButton() {
        int gearColor = prefs.isDark() ? Color.WHITE : ACCENT;
        TextView menu = label("⚙", 22, true, gearColor);
        menu.setGravity(Gravity.CENTER);
        menu.setTextColor(gearColor);
        menu.setMinWidth(dp(44));
        menu.setMinHeight(dp(44));
        menu.setPadding(dp(12), dp(10), dp(12), dp(10));
        int uiBg = prefs.uiBackgroundColor();
        GradientDrawable menuBg = round(Color.argb(uiBackgroundAlpha(),
            Color.red(uiBg), Color.green(uiBg), Color.blue(uiBg)), 18);
        menuBg.setStroke(uiOutlineStroke(), ACCENT);
        menu.setBackground(menuBg);
        menu.setContentDescription(isIndonesian()
            ? "Pengaturan. Ketuk tiga kali untuk menonaktifkan semua kunci."
            : "Settings. Triple tap to disable all locks.");
        menu.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                view.setScaleX(0.96f); view.setScaleY(0.96f);
            } else if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP
                    || event.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL) {
                view.setScaleX(1f); view.setScaleY(1f);
            }
            return false;
        });
        menu.setOnClickListener(v -> {
            gearTapCount++;
            if (gearTapAction != null) gestureHandler.removeCallbacks(gearTapAction);
            if (gearTapCount >= 3) {
                gearTapCount = 0;
                gearTapAction = null;
                appLock.clearCredentials();
                prefs.clearAllAppLocks();
                prefs.setSettingsLockEnabled(false);
                settingsAuthenticated = false;
                showSettings();
            } else {
                gearTapAction = () -> {
                    gearTapCount = 0;
                    gearTapAction = null;
                    showSettings();
                };
                gestureHandler.postDelayed(gearTapAction, 300);
            }
        });
        return menu;
    }

    private TextView createCommandTerminalButton() {
        TextView command = label("🤖", 20, true, ACCENT);
        command.setGravity(Gravity.CENTER);
        command.setMinWidth(dp(44));
        command.setMinHeight(dp(44));
        command.setPadding(dp(8), dp(6), dp(8), dp(6));
        int uiBg = prefs.uiBackgroundColor();
        GradientDrawable commandBg = round(Color.argb(uiBackgroundAlpha(),
            Color.red(uiBg), Color.green(uiBg), Color.blue(uiBg)), 18);
        commandBg.setStroke(uiOutlineStroke(), ACCENT);
        command.setBackground(commandBg);
        command.setContentDescription(isIndonesian() ? "Command Center / Terminal" : "Command Center / Terminal");
        command.setOnClickListener(v -> {
            try { startActivity(new Intent(this, CommandTerminalActivity.class)); }
            catch (Exception error) {
                showMessage(isIndonesian() ? "Terminal tidak dapat dibuka." : "Terminal could not be opened.");
            }
        });
        return command;
    }

    private void addBottomMenuButton() {
        if (LauncherPrefs.SIMPLE.equals(prefs.mode())) return;
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        boolean controlsAtTop = "top".equals(prefs.appControlsPosition());
        bar.setPadding(0, dp(controlsAtTop ? 2 : 8), 0, dp(controlsAtTop ? 4 : 0));
        LinearLayout.LayoutParams commandParams = new LinearLayout.LayoutParams(dp(44), dp(44));
        commandParams.rightMargin = dp(8);
        bar.addView(createCommandTerminalButton(), commandParams);
        bar.addView(createSettingsGearButton(), new LinearLayout.LayoutParams(dp(44), dp(44)));
        boolean sideDock = "left".equals(prefs.dockPosition()) || "right".equals(prefs.dockPosition());
        LinearLayout barParent = root;
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT);
        if ("top".equals(prefs.appControlsPosition())) barParent.addView(bar, 0, barParams);
        else barParent.addView(bar, barParams);
        completeBottomBar = bar;
    }

    private void showActions() {
        String[] actions = isIndonesian() ? new String[]{"Pengaturan", "Manajer Aplikasi", "PIN Kunci Aplikasi", "Bekukan aplikasi", "Ganti mode", "Info launcher"} : new String[]{"Settings", "App Manager", "App Lock PIN", "Freeze app", "Change mode", "Launcher info"};
        new AnimatedAlertDialogBuilder().setTitle("QRierrM").setItems(actions, (d, which) -> {
            if (which == 0) showSettings();
            else if (which == 1) showAppManager();
            else if (which == 2) setOrChangePin();
            else if (which == 3) showFreezerLimits();
            else if (which == 4) showModePicker(false);
            else new AnimatedAlertDialogBuilder().setMessage("QRierrM · Lightweight Android Launcher").setPositiveButton("OK", null).show();
        }).show();
    }

    private void confirmDefaultThemeReset() {
        new AnimatedAlertDialogBuilder()
            .setTitle(isIndonesian() ? "Tema bawaan" : "Default theme")
            .setMessage(isIndonesian() ? "Pulihkan tampilan QRierrM dan hapus pemetaan ikon tema aktif?" :
                "Restore QRierrM's default appearance and clear active theme icon mappings?")
            .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
            .setPositiveButton(isIndonesian() ? "Pulihkan" : "Reset", (dialog, which) -> {
                prefs.setDark(true);
                prefs.setIconShape(0);
                prefs.setIconBorderEnabled(false);
                prefs.setIconBorderColor("#A47449");
                prefs.setPresentation("grid");
                prefs.setSorting("name");
                prefs.setOrientation("vertical");
                prefs.setWallpaperUri(null);
                prefs.setWallpaperDimOpacity(0);
                if (!themeIconPreferences().edit().clear().commit()) {
                    showMessage("Could not clear active theme icon mappings.");
                    return;
                }
                File iconDirectory = themeIconDirectory();
                if (iconDirectory.exists() && !deleteThemeFiles(iconDirectory)) {
                    showMessage("Default appearance restored, but some unused icon files could not be removed.");
                }
                render();
            }).show();
    }

    private void showSavedThemes() {
        File directory = new File(getFilesDir(), "themes");
        File[] folders = directory.listFiles(File::isDirectory);
        if (folders == null || folders.length == 0) {
            showMessage("No imported themes have been saved yet.");
            return;
        }
        java.util.List<File> valid = new ArrayList<>();
        java.util.List<String> labels = new ArrayList<>();
        for (File folder : folders) {
            try {
                org.json.JSONObject manifest = ThemeArchive.readManifest(folder);
                valid.add(folder);
                labels.add(manifest.optString("name", folder.getName()));
            } catch (Exception ignored) {}
        }
        if (valid.isEmpty()) {
            showMessage("No valid saved themes were found.");
            return;
        }
        new AnimatedAlertDialogBuilder().setTitle("Saved themes")
            .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                File selected = valid.get(which);
                String[] actions = isIndonesian()
                    ? new String[]{"Terapkan", "Ganti nama", "Hapus"}
                    : new String[]{"Apply", "Rename", "Delete"};
                new AnimatedAlertDialogBuilder().setTitle(labels.get(which)).setItems(actions, (actionDialog, action) -> {
                    if (action == 0) {
                        try {
                            applyThemeDirectory(selected);
                            showMessage("Theme applied: " + labels.get(which));
                            render();
                        } catch (Exception e) { showMessage("Could not apply theme: " + e.getMessage()); }
                    } else if (action == 1) renameSavedTheme(selected);
                    else confirmDeleteSavedTheme(selected, labels.get(which));
                }).setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null).show();
            }).setNegativeButton("Close", null).show();
    }

    private boolean isSavedThemeNameInUse(String candidate, File excludedDirectory) {
        File rootThemes = new File(getFilesDir(), "themes");
        File[] saved = rootThemes.listFiles();
        if (saved == null) return false;
        for (File item : saved) {
            if (!item.isDirectory() || item.equals(excludedDirectory)) continue;
            try {
                String existing = ThemeArchive.readManifest(item).optString("name", "").trim();
                if (existing.equalsIgnoreCase(candidate.trim())) return true;
            } catch (Exception ignored) { }
        }
        return false;
    }
    private void renameSavedTheme(File directory) {
        EditText input = new EditText(this);
        try { input.setText(ThemeArchive.readManifest(directory).optString("name", directory.getName())); }
        catch (Exception e) { showMessage("Could not read saved theme: " + e.getMessage()); return; }
        new AnimatedAlertDialogBuilder().setTitle(isIndonesian() ? "Ganti nama tema" : "Rename theme")
            .setView(input)
            .setPositiveButton(isIndonesian() ? "Simpan" : "Save", (dialog, which) -> {
                String name = input.getText().toString().trim();
                if (name.isEmpty() || name.length() > 48) {
                    showMessage("Theme name must contain 1–48 characters.");
                    return;
                }
                if (isSavedThemeNameInUse(name, directory)) {
                    showMessage("Another saved theme already uses this name.");
                    return;
                }
                File rootThemes = new File(getFilesDir(), "themes");
                try {
                    if (!directory.getCanonicalPath().startsWith(rootThemes.getCanonicalPath() + File.separator))
                        throw new java.io.IOException("Invalid saved theme location.");
                    org.json.JSONObject manifest = ThemeArchive.readManifest(directory);
                    manifest.put("name", name);
                    File current = new File(directory, "manifest.json");
                    File temporary = new File(directory, "manifest.json.tmp");
                    File backup = new File(directory, "manifest.json.bak");
                    try (java.io.FileOutputStream out = new java.io.FileOutputStream(temporary)) {
                        out.write(manifest.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        out.flush();
                        out.getFD().sync();
                    }
                    if (backup.exists() && !backup.delete()) throw new java.io.IOException("Cannot clear old manifest backup.");
                    if (!current.renameTo(backup)) throw new java.io.IOException("Cannot stage current manifest.");
                    if (!temporary.renameTo(current)) {
                        backup.renameTo(current);
                        throw new java.io.IOException("Cannot save renamed theme.");
                    }
                    backup.delete();
                    showMessage("Theme renamed to: " + name);
                } catch (Exception e) {
                    showMessage("Could not rename theme: " + e.getMessage());
                }
            }).setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null).show();
    }

    private void confirmDeleteSavedTheme(File directory, String name) {
        new AnimatedAlertDialogBuilder().setTitle(isIndonesian() ? "Hapus tema?" : "Delete theme?")
            .setMessage(name)
            .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
            .setPositiveButton(isIndonesian() ? "Hapus" : "Delete", (dialog, which) -> {
                try {
                    File rootThemes = new File(getFilesDir(), "themes");
                    if (!directory.getCanonicalPath().startsWith(rootThemes.getCanonicalPath() + File.separator))
                        throw new java.io.IOException("Invalid saved theme location.");
                    if (!deleteThemeFiles(directory)) throw new java.io.IOException("Some theme files could not be deleted.");
                    showMessage("Theme deleted: " + name);
                } catch (Exception e) { showMessage("Could not delete theme: " + e.getMessage()); }
            }).show();
    }

    private boolean deleteThemeFiles(File file) {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) return false;
            for (File child : children) if (!deleteThemeFiles(child)) return false;
        }
        return !file.exists() || file.delete();
    }

    private void applyThemeDirectory(File directory) throws java.io.IOException {
        applyThemeDirectory(directory, prefs.mode());
    }

    private void applyThemeDirectory(File directory, String targetMode) throws java.io.IOException {
        org.json.JSONObject manifest = ThemeArchive.readManifest(directory);
        org.json.JSONObject settings = manifest.optJSONObject("settings");
        org.json.JSONObject mappings = manifest.optJSONObject("iconMappings");
        if (settings == null || mappings == null) throw new java.io.IOException("Theme manifest is incomplete.");

        boolean dark = settings.optBoolean("dark", prefs.isDark());
        int iconShape = Math.max(0, Math.min(2, settings.optInt("iconShape", prefs.iconShape())));
        boolean borderEnabled = settings.optBoolean("iconBorderEnabled", prefs.iconBorderEnabled());
        String borderColor = settings.optString("iconBorderColor", prefs.iconBorderColor());
        String uiColor = settings.optString("uiColor", prefs.uiColor());
        String uiFontColor = settings.optString("uiFontColor", prefs.uiFontColor());
        int uiBackgroundColor = settings.optInt("uiBackgroundColor", prefs.uiBackgroundColor());
        int uiBackgroundOpacity = Math.max(0, Math.min(100,
            settings.optInt("uiBackgroundOpacity", prefs.uiBackgroundOpacity())));
        try { Color.parseColor(uiColor); } catch (Exception ignored) { uiColor = prefs.uiColor(); }
        try { Color.parseColor(uiFontColor); } catch (Exception ignored) { uiFontColor = prefs.uiFontColor(); }
        try { Color.parseColor(borderColor); }
        catch (IllegalArgumentException invalidColor) { borderColor = prefs.iconBorderColor(); }
        int appearanceMode = Math.max(LauncherPrefs.APPEARANCE_DARK,
            Math.min(LauncherPrefs.APPEARANCE_ADAPTIVE, settings.optInt("appearanceMode", dark
                ? LauncherPrefs.APPEARANCE_DARK : LauncherPrefs.APPEARANCE_LIGHT)));
        int uiBackgroundBrightness = Math.max(0, Math.min(200,
            settings.optInt("uiBackgroundBrightness", prefs.uiBackgroundBrightness())));
        boolean uiOutlineEnabled = settings.optBoolean("uiOutlineEnabled", prefs.uiOutlineEnabled());
        float uiOutlineThickness = Math.max(1f, Math.min(7f,
            (float)settings.optDouble("uiOutlineThicknessDp", prefs.uiOutlineThicknessDp())));
        int uiCornerShape = Math.max(0, Math.min(1, settings.optInt("uiCornerShape", prefs.uiCornerShape())));
        String popupAnimation = settings.optString("popupAnimation", prefs.popupAnimation());
        if (!"none".equals(popupAnimation) && !"zoom".equals(popupAnimation)
                && !"fade".equals(popupAnimation) && !"slide".equals(popupAnimation)) popupAnimation = "zoom";
        String presentation = settings.optString("presentation", prefs.presentation());
        if (!"grid".equals(presentation) && !"list".equals(presentation)) presentation = prefs.presentation();
        String sorting = settings.optString("sorting", prefs.sorting());
        if (!"name".equals(sorting) && !"reverse".equals(sorting)) sorting = prefs.sorting();
        String orientation = settings.optString("orientation", prefs.orientation());
        if (!"vertical".equals(orientation) && !"horizontal".equals(orientation)) orientation = prefs.orientation();
        int dimOpacity = Math.max(0, Math.min(100, settings.optInt("wallpaperDimOpacity", prefs.wallpaperDimOpacity())));
        int solidWallpaperColor = settings.optInt("wallpaperSolidColor", Color.TRANSPARENT);
        int iconSizeDp = Math.max(24, Math.min(96, settings.optInt("iconSizeDp", prefs.iconSizeDp())));
        String dockPosition = settings.optString("dockPosition", prefs.dockPosition());
        if (!"bottom".equals(dockPosition)
                && !"left".equals(dockPosition) && !"right".equals(dockPosition)) dockPosition = "bottom";
        boolean groupStackStyle = settings.optBoolean("groupStackStyle", false);
        int dockSurfaceColor = settings.optInt("dockSurfaceColor", prefs.dockSurfaceColor());
        int dockSurfaceOpacity = Math.max(0, Math.min(100, settings.optInt("dockSurfaceOpacity", prefs.dockSurfaceOpacity())));
        int searchSurfaceColor = settings.optInt("searchSurfaceColor", prefs.searchSurfaceColor());
        int searchSurfaceOpacity = Math.max(0, Math.min(100, settings.optInt("searchSurfaceOpacity", prefs.searchSurfaceOpacity())));
        float wallpaperPositionX = Math.max(-1f, Math.min(1f, (float)settings.optDouble("wallpaperPositionX", 0f)));
        float wallpaperPositionY = Math.max(-1f, Math.min(1f, (float)settings.optDouble("wallpaperPositionY", 0f)));
        String borderAssetPath = settings.optString("iconBorderAsset", "");
        String landscapeAssetPath = settings.optString("landscapeWallpaperAsset", "");

        File themeRoot = directory.getCanonicalFile();
        File staging = new File(getFilesDir(), "theme-apply-" + System.currentTimeMillis());
        File stagedIcons = new File(staging, "icons");
        File stagedWallpaper = new File(staging, "wallpaper");
        File iconDirectory = themeIconDirectoryForMode(targetMode);
        File wallpaperDirectory = new File(getFilesDir(), "theme-wallpapers");
        File borderDirectory = new File(getFilesDir(), "theme-borders");
        java.util.Map<String, String> iconFiles = new java.util.HashMap<>();
        java.util.Map<String, File> stagedFiles = new java.util.HashMap<>();
        java.util.List<File> installedAssets = new java.util.ArrayList<>();
        boolean settingsCommitted = false;
        String wallpaperUri = null;
        try {
            if (!stagedIcons.mkdirs() && !stagedIcons.isDirectory()) throw new java.io.IOException("Cannot stage theme icons.");
            if (!stagedWallpaper.mkdirs() && !stagedWallpaper.isDirectory()) throw new java.io.IOException("Cannot stage theme wallpaper.");
            File stagedBorder = null;
            String installedBorderUri = null;
            if (!borderAssetPath.isEmpty()) {
                File source = new File(directory, borderAssetPath).getCanonicalFile();
                if (!source.getPath().startsWith(themeRoot.getPath() + File.separator) || !source.isFile())
                    throw new java.io.IOException("Theme custom border asset is missing or unsafe.");
                stagedBorder = new File(staging, "custom-border.png");
                copyFile(source, stagedBorder);
            }

            String wallpaperAsset = settings.optString("wallpaperAsset", "");
            String landscapeWallpaperUri = null;
            if (!landscapeAssetPath.isEmpty()) {
                File source = new File(directory, landscapeAssetPath).getCanonicalFile();
                if (!source.getPath().startsWith(themeRoot.getPath() + File.separator) || !source.isFile())
                    throw new java.io.IOException("Theme landscape wallpaper asset is missing or unsafe.");
                String filename = "landscape-" + System.currentTimeMillis() + "-" + source.getName();
                File staged = new File(stagedWallpaper, filename);
                copyFile(source, staged);
                stagedFiles.put("landscape:" + filename, staged);
                landscapeWallpaperUri = android.net.Uri.fromFile(new File(wallpaperDirectory, filename)).toString();
            }
            if (!wallpaperAsset.isEmpty()) {
                File source = new File(directory, wallpaperAsset).getCanonicalFile();
                if (!source.getPath().startsWith(themeRoot.getPath() + File.separator) || !source.isFile())
                    throw new java.io.IOException("Theme wallpaper asset is missing or unsafe.");
                String filename = "wallpaper-" + System.currentTimeMillis() + "-" + source.getName();
                File staged = new File(stagedWallpaper, filename);
                copyFile(source, staged);
                stagedFiles.put(filename, staged);
                wallpaperUri = android.net.Uri.fromFile(new File(wallpaperDirectory, filename)).toString();
            }

            for (java.util.Iterator<String> keys = mappings.keys(); keys.hasNext();) {
                String packageName = keys.next();
                if (!packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))
                    throw new java.io.IOException("Theme contains an invalid application package name.");
                String relative = mappings.optString(packageName, "");
                File source = new File(directory, relative).getCanonicalFile();
                if (!source.getPath().startsWith(themeRoot.getPath() + File.separator) || !source.isFile())
                    throw new java.io.IOException("Theme icon asset is missing or unsafe.");
                String safePackage = packageName.replaceAll("[^A-Za-z0-9._-]", "_");
                String filename = safePackage + "-" + System.currentTimeMillis() + "-" + source.getName();
                File staged = new File(stagedIcons, filename);
                copyFile(source, staged);
                stagedFiles.put("icon:" + filename, staged);
                iconFiles.put(packageName, filename);
            }

            if (!iconDirectory.exists() && !iconDirectory.mkdirs()) throw new java.io.IOException("Cannot create icon storage.");
            if (!wallpaperDirectory.exists() && !wallpaperDirectory.mkdirs()) throw new java.io.IOException("Cannot create wallpaper storage.");
            if (stagedBorder != null) {
                if (!borderDirectory.exists() && !borderDirectory.mkdirs())
                    throw new java.io.IOException("Cannot create custom border storage.");
                File installedBorder = new File(borderDirectory, "border-" + System.currentTimeMillis() + ".png");
                copyFile(stagedBorder, installedBorder);
                installedAssets.add(installedBorder);
                installedBorderUri = android.net.Uri.fromFile(installedBorder).toString();
            }
            for (java.util.Map.Entry<String, File> item : stagedFiles.entrySet()) {
                boolean iconAsset = item.getKey().startsWith("icon:");
                boolean landscapeAsset = item.getKey().startsWith("landscape:");
                String filename = iconAsset ? item.getKey().substring(5)
                    : landscapeAsset ? item.getKey().substring(10) : item.getKey();
                File destination = iconAsset
                    ? new File(iconDirectory, filename) : new File(wallpaperDirectory, filename);
                copyFile(item.getValue(), destination);
                installedAssets.add(destination);
            }

            android.content.SharedPreferences iconStore = themeIconPreferencesForMode(targetMode);
            java.util.Map<String, ?> oldIcons = iconStore.getAll();
            android.content.SharedPreferences.Editor iconEditor = iconStore.edit().clear();
            for (java.util.Map.Entry<String, String> item : iconFiles.entrySet())
                iconEditor.putString(item.getKey(), item.getValue());
            if (!iconEditor.commit()) throw new java.io.IOException("Could not save theme icon mappings.");

            android.content.SharedPreferences launcherStore = getSharedPreferences("qrierr_launcher", MODE_PRIVATE);
            android.content.SharedPreferences.Editor launcherEditor = launcherStore.edit()
                .putBoolean("dark", dark)
                .putInt("appearance_mode", appearanceMode)
                .putInt("ui_background_brightness", uiBackgroundBrightness)
                .putBoolean("ui_outline_enabled", uiOutlineEnabled)
                .putFloat("ui_outline_thickness_dp_v2", uiOutlineThickness)
                .putInt("ui_corner_shape", uiCornerShape)
                .putString("popup_animation", popupAnimation)
                .putInt("icon_shape", iconShape)
                .putBoolean("icon_border_enabled", borderEnabled)
                .putString("icon_border_color", borderColor)
                .putString("ui_color", uiColor)
                .putString("ui_font_color", uiFontColor)
                .putInt("ui_background_color", uiBackgroundColor)
                .putInt("ui_background_opacity", uiBackgroundOpacity)
                .putString("presentation", presentation)
                .putString("sorting", sorting)
                .putString("orientation", orientation)
.putInt("wallpaper_dim_opacity", dimOpacity)
                .putInt("wallpaper_solid_color", wallpaperUri == null ? solidWallpaperColor : Color.TRANSPARENT)
                .putInt("icon_size_dp", iconSizeDp)
                                .putInt("dock_surface_color", dockSurfaceColor)
                .putInt("dock_surface_opacity", dockSurfaceOpacity)
                .putInt("search_surface_color", searchSurfaceColor)
                .putInt("search_surface_opacity", searchSurfaceOpacity)
                                .putFloat("wallpaper_position_x", wallpaperPositionX)
                .putFloat("wallpaper_position_y", wallpaperPositionY);
            if (installedBorderUri == null) launcherEditor.remove("icon_border_image_uri");
            else launcherEditor.putString("icon_border_image_uri", installedBorderUri);
            if (landscapeWallpaperUri == null) launcherEditor.remove("landscape_wallpaper_uri");
            else launcherEditor.putString("landscape_wallpaper_uri", landscapeWallpaperUri);
            if (wallpaperUri == null) launcherEditor.remove("wallpaper_uri");
            else launcherEditor.putString("wallpaper_uri", wallpaperUri);
            if (!launcherEditor.commit()) {
                android.content.SharedPreferences.Editor rollback = iconStore.edit().clear();
                for (java.util.Map.Entry<String, ?> item : oldIcons.entrySet())
                    if (item.getValue() instanceof String) rollback.putString(item.getKey(), (String) item.getValue());
                rollback.commit();
                throw new java.io.IOException("Could not save theme settings; previous icon mappings were restored.");
            }
            settingsCommitted = true;
            modeContentPreferencesForMode(targetMode).edit().putBoolean("group_stack_style", groupStackStyle).apply();
            modeContentPreferencesForMode(targetMode).edit().putString("dock_position", dockPosition).apply();
            if (wallpaperUri != null) applySystemHomeWallpaper(android.net.Uri.parse(wallpaperUri));
            else if (solidWallpaperColor != Color.TRANSPARENT) applySystemSolidWallpaper(solidWallpaperColor);
            else wallpaperExecutor.execute(() -> {
                try {
                    android.app.WallpaperManager manager = android.app.WallpaperManager.getInstance(this);
                    if (Build.VERSION.SDK_INT >= 24) manager.clear(android.app.WallpaperManager.FLAG_SYSTEM);
                    else manager.clear();
                } catch (Exception error) {
                    android.util.Log.w("QRierrM", "Could not clear system wallpaper while applying theme.", error);
                }
            });
        } finally {
            if (!settingsCommitted) {
                for (File installed : installedAssets) if (installed.exists()) installed.delete();
            }
            deleteThemeFiles(staging);
        }
    }

    private void startThemeImportPicker() {
        preserveSettingsOnNextResume = showingSettings || showingAppManager;
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("*/*");
        pick.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/octet-stream", "application/zip"});
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivityForResult(pick, IMPORT_THEME_REQUEST); }
        catch (Exception error) { showMessage("No theme file picker is available."); }
    }

    private void resetBuiltInTheme() {
        android.content.SharedPreferences.Editor launcher = getSharedPreferences("qrierr_launcher", MODE_PRIVATE).edit();
        launcher.putBoolean("dark", true)
            .putInt("icon_shape", 0)
            .putInt("icon_size_dp", 48)
                        .putInt("dock_surface_color", 0xFF070707)
            .putInt("dock_surface_opacity", 79)
            .putInt("search_surface_color", 0xFF070707)
            .putInt("search_surface_opacity", 79)
            .putString("ui_color", "#A47449")
            .putInt("ui_background_color", 0xFF070707)
            .putInt("ui_background_opacity", 50)
            .putBoolean("group_stack_style", false)
            .putBoolean("icon_border_enabled", false)
            .putString("icon_border_color", "#A47449")
            .putString("presentation", "grid")
            .putString("sorting", "name")
            .putInt("wallpaper_dim_opacity", 0)
            .remove("wallpaper_uri")
            .remove("landscape_wallpaper_uri")
            .remove("icon_border_image_uri")
            .putFloat("wallpaper_position_x", 0f)
            .putFloat("wallpaper_position_y", 0f)
            .putInt("wallpaper_solid_color", Color.TRANSPARENT)
            .apply();
        prefs.setDockPosition("bottom");
        modeContentPreferences().edit().putBoolean("group_stack_style", false).apply();
        themeIconPreferences().edit().clear().apply();
        File icons = themeIconDirectory();
        if (icons.isDirectory()) {
            File[] files = icons.listFiles();
            if (files != null) for (File file : files) if (file.isFile()) file.delete();
        }
        cachedWallpaperBitmapUri = null;
        cachedWallpaperBitmap = null;
        wallpaperExecutor.execute(() -> {
            try {
                android.app.WallpaperManager manager = android.app.WallpaperManager.getInstance(this);
                if (Build.VERSION.SDK_INT >= 24) manager.clear(android.app.WallpaperManager.FLAG_SYSTEM);
                else manager.clear();
            } catch (Throwable error) {
                android.util.Log.w("QRierrM", "Could not reset system wallpaper for the built-in theme.", error);
            }
        });
        ACCENT = Color.rgb(164, 116, 73);
        showThemeOrganizer();
        themeManagerReturnProtected = true;
    }

    private void syncSharedThemesAsync() {
        if (!hasSharedStorageAccess() || themeSyncInProgress) return;
        final File sharedThemes = getSelectedThemesDirectory();
        themeSyncInProgress = true;
        try {
            themeExecutor.execute(() -> {
                boolean importedAny = false;
                try {
                    if (!sharedThemes.isDirectory()) return;
                    File library = new File(getFilesDir(), "themes");
                    if (!library.exists() && !library.mkdirs())
                        throw new java.io.IOException("Cannot create local theme library.");
                    android.content.SharedPreferences synced = getSharedPreferences("qrierr_theme_sync", MODE_PRIVATE);
                    File[] archives = sharedThemes.listFiles((dir, name) ->
                        ThemeArchive.isSupportedArchiveName(name));
                    if (archives != null) for (File archive : archives) {
                        if (!archive.isFile() || archive.length() > 20L * 1024L * 1024L) continue;
                        String key = "file_" + Integer.toHexString(archive.getAbsolutePath().hashCode());
                        String fingerprint = archive.length() + ":" + archive.lastModified();
                        if (fingerprint.equals(synced.getString(key, ""))) continue;
                        File destination = new File(library, "Shared-" + Integer.toHexString(archive.getAbsolutePath().hashCode()));
                        try {
                            ThemeArchive.importTheme(archive, destination);
                            synced.edit().putString(key, fingerprint).apply();
                            importedAny = true;
                        } catch (Exception error) {
                            android.util.Log.w("QRierrM", "Could not synchronize shared theme " + archive.getName(), error);
                        }
                    }
                } catch (Exception error) {
                    android.util.Log.w("QRierrM", "Shared theme synchronization failed.", error);
                } finally {
                    themeSyncInProgress = false;
                }
                if (importedAny) gestureHandler.post(() -> {
                    if (!isFinishing() && showingSettings && "themes".equals(settingsSubpage))
                        showThemeOrganizer();
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            themeSyncInProgress = false;
        }
    }

    private void syncMediaStoreThemesAsync() {
        if (Build.VERSION.SDK_INT < 29 || themeSyncInProgress) return;
        final String selectedVolume = selectedMediaStoreVolumeName();
        if (selectedVolume == null) return;
        themeSyncInProgress = true;
        try {
            themeExecutor.execute(() -> {
                boolean importedAny = false;
                try {
                    File library = new File(getFilesDir(), "themes");
                    if (!library.exists() && !library.mkdirs())
                        throw new java.io.IOException("Cannot create local theme library.");
                    android.content.SharedPreferences synced =
                        getSharedPreferences("qrierr_theme_sync", MODE_PRIVATE);
                    android.net.Uri collection = android.provider.MediaStore.Files.getContentUri(selectedVolume);
                    String selection = android.provider.MediaStore.MediaColumns.RELATIVE_PATH + "=? AND ("
                        + android.provider.MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ? OR "
                        + android.provider.MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ? OR "
                        + android.provider.MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?)";
                    try (android.database.Cursor cursor = getContentResolver().query(collection,
                            new String[]{android.provider.MediaStore.MediaColumns._ID,
                                android.provider.MediaStore.MediaColumns.DISPLAY_NAME},
                            selection, new String[]{"QRierr Documents/QRierrM/Themes/", "%.qrierrm.themes", "%.qrierrm.themec", "%.qrierrm.theme"},
                            android.provider.MediaStore.MediaColumns.DISPLAY_NAME + " COLLATE NOCASE ASC")) {
                        if (cursor != null) while (cursor.moveToNext()) {
                            long id = cursor.getLong(0);
                            String name = cursor.getString(1);
                            android.net.Uri uri = android.content.ContentUris.withAppendedId(collection, id);
                            String key = "uri_" + Integer.toHexString(uri.toString().hashCode());
                            if (synced.getBoolean(key, false)) continue;
                            File temporary = new File(getCacheDir(), "theme-media-sync-" + System.nanoTime());
                            try {
                                long total = 0;
                                try (java.io.InputStream input = getContentResolver().openInputStream(uri);
                                     java.io.OutputStream output = new java.io.FileOutputStream(temporary)) {
                                    if (input == null) throw new java.io.IOException("Cannot read theme archive.");
                                    byte[] buffer = new byte[8192]; int count;
                                    while ((count = input.read(buffer)) != -1) {
                                        total += count;
                                        if (total > 20L * 1024L * 1024L)
                                            throw new java.io.IOException("Theme archive exceeds 20 MB.");
                                        output.write(buffer, 0, count);
                                    }
                                }
                                String localId = "MediaStore-" + Integer.toHexString(uri.toString().hashCode());
                                File destination = new File(library, localId);
                                if (!destination.isDirectory()) ThemeArchive.importTheme(temporary, destination);
                                synced.edit().putBoolean(key, true).apply();
                                importedAny = true;
                            } catch (Exception error) {
                                android.util.Log.w("QRierrM", "Could not synchronize theme " + name, error);
                            } finally {
                                if (temporary.exists()) temporary.delete();
                            }
                        }
                    }
                } catch (Exception error) {
                    android.util.Log.w("QRierrM", "MediaStore theme synchronization failed.", error);
                } finally {
                    themeSyncInProgress = false;
                }
                if (importedAny) gestureHandler.post(() -> {
                    if (!isFinishing() && showingSettings && "themes".equals(settingsSubpage))
                        showThemeOrganizer();
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            themeSyncInProgress = false;
        }
    }

    private void syncExternalThemesAsync() {
        if (themeSyncInProgress) return;
        android.net.Uri tree = getDocumentsTreeUriForSelectedStorage();
        if (tree == null) return;
        themeSyncInProgress = true;
        try {
            themeExecutor.execute(() -> {
                boolean importedAny = false;
                try {
                    androidx.documentfile.provider.DocumentFile rootFolder =
                        androidx.documentfile.provider.DocumentFile.fromTreeUri(this, tree);
                    androidx.documentfile.provider.DocumentFile qrierrDocuments =
                        rootFolder == null ? null : ("QRierr Documents".equalsIgnoreCase(rootFolder.getName())
                            ? rootFolder : rootFolder.findFile("QRierr Documents"));
                    androidx.documentfile.provider.DocumentFile appFolder =
                        qrierrDocuments == null ? null : qrierrDocuments.findFile("QRierrM");
                    androidx.documentfile.provider.DocumentFile themes =
                        appFolder == null ? null : appFolder.findFile("Themes");
                    if (themes != null && themes.isDirectory()) {
                        android.content.SharedPreferences synced =
                            getSharedPreferences("qrierr_theme_sync", MODE_PRIVATE);
                        File library = new File(getFilesDir(), "themes");
                        if (!library.exists()) library.mkdirs();
                        for (androidx.documentfile.provider.DocumentFile file : themes.listFiles()) {
                            if (!file.isFile() || file.getName() == null
                                    || !ThemeArchive.isSupportedArchiveName(file.getName())) continue;
                            String key = "uri_" + Integer.toHexString(file.getUri().toString().hashCode());
                            if (synced.getBoolean(key, false)) continue;
                            File temporary = new File(getCacheDir(), "theme-sync-" + System.nanoTime());
                            try {
                                long total = 0;
                                try (java.io.InputStream in = getContentResolver().openInputStream(file.getUri());
                                     java.io.OutputStream out = new java.io.FileOutputStream(temporary)) {
                                    if (in == null) throw new java.io.IOException("Cannot read theme from QRierr Documents.");
                                    byte[] buffer = new byte[8192]; int count;
                                    while ((count = in.read(buffer)) != -1) {
                                        total += count;
                                        if (total > 20L * 1024L * 1024L)
                                            throw new java.io.IOException("Theme archive exceeds 20 MB.");
                                        out.write(buffer, 0, count);
                                    }
                                }
                                String id = "External-" + Integer.toHexString(file.getUri().toString().hashCode());
                                File destination = new File(library, id);
                                if (!destination.isDirectory()) ThemeArchive.importTheme(temporary, destination);
                                synced.edit().putBoolean(key, true).apply();
                                importedAny = true;
                            } catch (Exception error) {
                                android.util.Log.w("QRierrM", "Could not synchronize theme " + file.getName(), error);
                            } finally {
                                if (temporary.exists()) temporary.delete();
                            }
                        }
                    }
                } catch (Exception error) {
                    android.util.Log.w("QRierrM", "Theme library synchronization failed.", error);
                } finally {
                    themeSyncInProgress = false;
                }
                syncMediaStoreThemesAsync();
                if (importedAny) gestureHandler.post(() -> {
                    if (!isFinishing() && showingSettings && "themes".equals(settingsSubpage))
                        showThemeOrganizer();
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            themeSyncInProgress = false;
        }
    }

    private void showThemeOrganizer() {
        showingSettings = true;
        showingAppManager = false;
        settingsSubpage = "themes";
        int page = prefs.uiBackgroundColor();
        int surface = prefs.uiBackgroundColor();
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(38,33,29);
        int muted = prefs.isDark() ? Color.rgb(190,177,164) : Color.rgb(105,91,78);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(16), dp(10));
        root.setBackgroundColor(page);
        attachSettingsPage(page);
        TextView header = label("‹      Theme Manager", 22, true, ink);
        header.setPadding(0, 0, 0, dp(10));
        header.setOnClickListener(v -> showSettings());
        root.addView(header);
        TextView hint = label(isIndonesian()
            ? "Tema Simple Mode memakai .qrierrm.themes. Homepack Complete Mode memakai .qrierrm.themec dan menyimpan halaman, grid, wallpaper, folder, dock, shortcut, gesture, serta tata letak widget."
            : "Simple Mode themes use .qrierrm.themes. Complete Mode Homepacks use .qrierrm.themec and save pages, grids, wallpapers, folders, dock, shortcuts, gestures, and widget layouts.",
            12, false, muted);
        hint.setPadding(dp(3), 0, dp(3), dp(10));
        root.addView(hint);
        String pendingWidgetJson = widgetPreferences()
            .getString("homepack_pending_restore", "");
        if (!pendingWidgetJson.isEmpty()) {
            try {
                int pendingCount = new JSONArray(pendingWidgetJson).length();
                if (pendingCount > 0) {
                    LinearLayout pendingRow = new LinearLayout(this);
                    pendingRow.setGravity(Gravity.CENTER_VERTICAL);
                    pendingRow.setPadding(dp(10), dp(8), dp(10), dp(8));
                    pendingRow.setBackground(round(prefs.isDark() ? Color.rgb(44, 39, 34) : Color.rgb(241, 235, 228), 12));
                    TextView pendingLabel = label((isIndonesian()
                        ? pendingCount + " konfigurasi widget menunggu dipulihkan"
                        : pendingCount + " widget layouts pending restoration"), 11, true, ink);
                    pendingRow.addView(pendingLabel, new LinearLayout.LayoutParams(0, -2, 1f));
                    TextView retryWidgets = label(isIndonesian() ? "Pulihkan" : "Restore", 11, true, Color.WHITE);
                    retryWidgets.setGravity(Gravity.CENTER);
                    retryWidgets.setPadding(dp(12), dp(8), dp(12), dp(8));
                    retryWidgets.setBackground(round(ACCENT, 9));
                    pendingRow.addView(retryWidgets);
                    retryWidgets.setOnClickListener(v -> promptRestoreHomepackWidgets());
                    LinearLayout.LayoutParams pendingParams = new LinearLayout.LayoutParams(-1, -2);
                    pendingParams.bottomMargin = dp(10);
                    root.addView(pendingRow, pendingParams);
                }
            } catch (Exception ignored) { }
        }

        ScrollView scroll = new ScrollView(this);
        android.widget.GridLayout grid = new android.widget.GridLayout(this);
        // Four portrait device-shaped previews per row; the next rows grow naturally
        // with the number of saved themes.
        int previewColumns = getResources().getDisplayMetrics().widthPixels
            / Math.max(1, dp(1)) >= 420 ? 4 : 3;
        grid.setColumnCount(previewColumns);
        grid.setUseDefaultMargins(false);
        grid.setPadding(dp(2), dp(2), dp(2), dp(12));
        scroll.addView(grid, new ScrollView.LayoutParams(-1, -2));
        addThemeCard(grid, "QRierrM Default", null, true, surface, ink, muted);
        File library = new File(getFilesDir(), "themes");
        File[] entries = library.listFiles();
        if (entries != null) {
            java.util.Arrays.sort(entries, (left, right) -> left.getName().compareToIgnoreCase(right.getName()));
            for (File entry : entries) {
                if (!entry.isDirectory() || entry.getName().endsWith(".importing")
                        || entry.getName().startsWith("theme-apply-")) continue;
                try {
                    org.json.JSONObject manifest = ThemeArchive.readManifest(entry);
                    addThemeCard(grid, manifest.optString("name", entry.getName()), entry, false,
                        surface, ink, muted);
                } catch (Exception ignored) { }
            }
        }
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER);
        actions.setPadding(0, dp(8), 0, dp(2));
        boolean completeMode = LauncherPrefs.COMPLETE.equals(prefs.mode());
        TextView save = label("Save", 12, true, Color.WHITE);
        TextView importTheme = label(isIndonesian() ? "Muat" : "Load", 12, true, Color.WHITE);
        for (TextView button : new TextView[]{save, importTheme}) {
            button.setGravity(Gravity.CENTER);
            button.setBackground(round(ACCENT, 12));
            LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(0, dp(44), 1f);
            actionParams.leftMargin = dp(3);
            actionParams.rightMargin = dp(3);
            actions.addView(button, actionParams);
        }
        save.setOnClickListener(v -> {
            if (completeMode) promptHomepackExportName();
            else promptThemeExportName();
        });
        importTheme.setOnClickListener(v -> startThemeImportPicker());
        root.addView(actions);
        if (Build.VERSION.SDK_INT >= 30 && hasSharedStorageAccess()) syncSharedThemesAsync();
        else if (getDocumentsTreeUriForSelectedStorage() != null) syncExternalThemesAsync();
        else syncMediaStoreThemesAsync();
    }

    private void addThemeCard(android.widget.GridLayout grid, String name, File directory,
            boolean builtIn, int surface, int ink, int muted) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(7), dp(7), dp(7), dp(8));
        card.setBackground(round(surface, 14));
        FrameLayout preview = new FrameLayout(this);
        int previewColor = builtIn ? Color.rgb(30,27,25) : surface;
        int accent = ACCENT;
        String previewWallpaper = null;
        JSONArray previewShortcuts = null;
        JSONArray previewWidgets = null;
        if (!builtIn) {
            try {
                org.json.JSONObject manifest = ThemeArchive.readManifest(directory);
                org.json.JSONObject settings = manifest.optJSONObject("settings");
                if (settings != null) {
                    accent = Color.parseColor(settings.optString("uiColor", "#A47449"));
                    int solidColor = settings.optInt("wallpaperSolidColor", Color.TRANSPARENT);
                    if (solidColor != Color.TRANSPARENT) previewColor = solidColor;
                    String asset = settings.optString("wallpaperAsset", "");
                    if (!asset.isEmpty()) previewWallpaper = new File(directory, asset).getAbsolutePath();
                    JSONObject homepackPreview = settings.optJSONObject("homepack");
                    if (homepackPreview != null) {
                        previewShortcuts = homepackPreview.optJSONArray("shortcuts");
                        previewWidgets = homepackPreview.optJSONArray("widgets");
                    }
                }
            } catch (Exception ignored) { }
        }
        preview.setBackground(round(previewColor, 10));
        if (previewWallpaper != null) {
            final String imagePath = previewWallpaper;
            ImageView wallpaperImage = new ImageView(this);
            wallpaperImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            preview.addView(wallpaperImage, new FrameLayout.LayoutParams(-1, -1));
            try {
                themeExecutor.execute(() -> {
                    android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    android.graphics.BitmapFactory.decodeFile(imagePath, bounds);
                    int sample = 1;
                    while (bounds.outWidth / sample > 512 || bounds.outHeight / sample > 512) sample *= 2;
                    android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
                    options.inSampleSize = sample;
                    android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeFile(imagePath, options);
                    if (bitmap != null) gestureHandler.post(() -> {
                        if (!isFinishing() && wallpaperImage.isAttachedToWindow()) wallpaperImage.setImageBitmap(bitmap);
                        else bitmap.recycle();
                    });
                });
            } catch (java.util.concurrent.RejectedExecutionException ignored) { }
        }
        LinearLayout mini = new LinearLayout(this);
        mini.setOrientation(LinearLayout.VERTICAL);
        mini.setGravity(Gravity.BOTTOM);
        mini.setPadding(dp(10), dp(10), dp(10), dp(10));
        TextView brand = label("QRierrM", 9, true, Color.WHITE);
        brand.setGravity(Gravity.CENTER);
        brand.setBackground(round(Color.argb(150, Color.red(accent), Color.green(accent), Color.blue(accent)), 6));
        brand.setPadding(dp(7), dp(4), dp(7), dp(4));
        LinearLayout.LayoutParams brandParams = new LinearLayout.LayoutParams(-2, -2);
        brandParams.gravity = Gravity.CENTER_HORIZONTAL;
        mini.addView(brand, brandParams);
        android.widget.GridLayout appPreview = new android.widget.GridLayout(this);
        appPreview.setColumnCount(4);
        appPreview.setAlignmentMode(android.widget.GridLayout.ALIGN_BOUNDS);
        appPreview.setUseDefaultMargins(false);
        LinearLayout.LayoutParams appPreviewParams = new LinearLayout.LayoutParams(-1, -2);
        appPreviewParams.topMargin = dp(12);
        mini.addView(appPreview, appPreviewParams);
        int addedPreviewApps = 0;
        if (previewShortcuts != null) {
            for (int i = 0; i < previewShortcuts.length() && addedPreviewApps < 12; i++) {
                JSONObject shortcut = previewShortcuts.optJSONObject(i);
                String packageName = shortcut == null ? "" : shortcut.optString("package", "");
                ResolveInfo app = findApp(packageName);
                if (app == null || (shortcut != null && shortcut.optBoolean("hidden", false))) continue;
                LinearLayout appCell = new LinearLayout(this);
                appCell.setOrientation(LinearLayout.VERTICAL);
                appCell.setGravity(Gravity.CENTER);
                ImageView appImage = new ImageView(this);
                appImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
                configureAppIcon(appImage, app, 27);
                appCell.addView(appImage, new LinearLayout.LayoutParams(dp(27), dp(27)));
                TextView appName = label(appLabel(app), 7, false, Color.WHITE);
                appName.setGravity(Gravity.CENTER);
                appName.setMaxLines(1);
                appCell.addView(appName, new LinearLayout.LayoutParams(-1, -2));
                android.widget.GridLayout.LayoutParams cellParams = new android.widget.GridLayout.LayoutParams();
                cellParams.width = 0;
                cellParams.columnSpec = android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f);
                cellParams.setMargins(dp(2), dp(3), dp(2), dp(3));
                appPreview.addView(appCell, cellParams);
                addedPreviewApps++;
            }
        }
        if (addedPreviewApps == 0) {
            for (int i = 0; i < Math.min(4, apps.size()); i++) {
                ResolveInfo app = apps.get(i);
                LinearLayout appCell = new LinearLayout(this);
                appCell.setOrientation(LinearLayout.VERTICAL);
                appCell.setGravity(Gravity.CENTER);
                ImageView appImage = new ImageView(this);
                configureAppIcon(appImage, app, 27);
                appCell.addView(appImage, new LinearLayout.LayoutParams(dp(27), dp(27)));
                TextView appName = label(appLabel(app), 7, false, Color.WHITE);
                appName.setGravity(Gravity.CENTER);
                appName.setMaxLines(1);
                appCell.addView(appName);
                android.widget.GridLayout.LayoutParams cellParams = new android.widget.GridLayout.LayoutParams();
                cellParams.width = 0;
                cellParams.columnSpec = android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f);
                appPreview.addView(appCell, cellParams);
            }
        }
        if (previewWidgets != null && previewWidgets.length() > 0) {
            TextView widgetBadge = label("▦  " + previewWidgets.length() + " widget", 8, true, Color.WHITE);
            widgetBadge.setGravity(Gravity.CENTER);
            widgetBadge.setBackground(round(Color.argb(175, 20, 20, 20), 6));
            LinearLayout.LayoutParams widgetParams = new LinearLayout.LayoutParams(-2, dp(24));
            widgetParams.gravity = Gravity.CENTER_HORIZONTAL;
            widgetParams.topMargin = dp(5);
            mini.addView(widgetBadge, widgetParams);
        }
        preview.addView(mini, new FrameLayout.LayoutParams(-1, -1));
        if (!builtIn) {
            TextView delete = label("×", 20, true, Color.WHITE);
            delete.setGravity(Gravity.CENTER);
            delete.setBackground(round(Color.argb(210, 15,15,15), 18));
            FrameLayout.LayoutParams deleteLp = new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.RIGHT | Gravity.TOP);
            preview.addView(delete, deleteLp);
            delete.setOnClickListener(v -> new AnimatedAlertDialogBuilder()
                .setTitle(isIndonesian() ? "Hapus tema?" : "Delete theme?")
                .setMessage(name)
                .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
                .setPositiveButton(isIndonesian() ? "Hapus" : "Delete", (d, w) -> {
                    if (directory != null) deleteThemeFiles(directory);
                    if (directory != null && directory.equals(selectedThemeDirectory)) {
                        selectedThemeDirectory = null;
                        selectedThemeName = "QRierrM Default";
                        selectedThemeBuiltIn = true;
                    }
                    showThemeOrganizer();
                }).show());
        }
        GradientDrawable cardBackground = round(surface, 14);
        boolean selected = builtIn ? selectedThemeBuiltIn
            : (!selectedThemeBuiltIn && directory != null && directory.equals(selectedThemeDirectory));
        if (selected) cardBackground.setStroke(uiOutlineStroke(), ACCENT);
        card.setBackground(cardBackground);
        int deviceWidth = Math.max(1, getResources().getDisplayMetrics().widthPixels);
        int deviceHeight = Math.max(1, getResources().getDisplayMetrics().heightPixels);
        int previewColumns = deviceWidth / Math.max(1, dp(1)) >= 420 ? 4 : 3;
        int previewWidth = Math.max(dp(58),
            (deviceWidth - dp(36)) / previewColumns - dp(22));
        int previewHeight = Math.max(dp(112), Math.round(previewWidth * (deviceHeight / (float)deviceWidth)));
        card.addView(preview, new LinearLayout.LayoutParams(-1, previewHeight));
        if (!builtIn && directory != null) {
            TextView rename = label("✎", 17, true, Color.WHITE);
            rename.setGravity(Gravity.CENTER);
            rename.setBackground(round(Color.argb(215, 15, 15, 15), 18));
            FrameLayout.LayoutParams renameLp = new FrameLayout.LayoutParams(dp(32), dp(32),
                Gravity.RIGHT | Gravity.BOTTOM);
            renameLp.rightMargin = dp(6);
            renameLp.bottomMargin = dp(6);
            preview.addView(rename, renameLp);
            rename.setOnClickListener(v -> promptRenameTheme(directory, name));
        }
        if (selected) {
            TextView inUse = label("In Use", 10, true, Color.WHITE);
            inUse.setGravity(Gravity.CENTER);
            inUse.setPadding(dp(8), dp(4), dp(8), dp(4));
            inUse.setBackground(round(ACCENT, 8));
            FrameLayout.LayoutParams inUseParams = new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT | Gravity.TOP);
            inUseParams.leftMargin = dp(5);
            inUseParams.topMargin = dp(5);
            preview.addView(inUse, inUseParams);
        }
        String cardTitle = name;
        boolean detectedHomepack = false;
        if (!builtIn && directory != null) {
            try {
                JSONObject cardSettings = ThemeArchive.readManifest(directory).optJSONObject("settings");
                detectedHomepack = cardSettings != null && cardSettings.optJSONObject("homepack") != null;
                if (detectedHomepack) cardTitle = "Homepack · " + name;
            } catch (Exception ignored) { }
        }
        final boolean homepackCard = detectedHomepack;
        TextView title = label(cardTitle, 12, true, ink);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(2);
        title.setPadding(dp(3), dp(7), dp(3), 0);
        card.addView(title);
        android.widget.GridLayout.LayoutParams lp = new android.widget.GridLayout.LayoutParams();
        lp.width = 0;
        lp.columnSpec = android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        grid.addView(card, lp);
        card.setOnClickListener(v -> {
            selectedThemeDirectory = directory;
            selectedThemeName = name;
            selectedThemeBuiltIn = builtIn;
            try {
                if (builtIn) resetBuiltInTheme();
                else {
                    if (homepackCard) confirmApplyHomepack(directory, name);
                    else {
                        themeManagerReturnProtected = true;
                        applyThemeDirectory(directory);
                        showThemeOrganizer();
                        themeManagerReturnProtected = true;
                        showMessage(isIndonesian() ? "Tema diterapkan: " + name : "Theme applied: " + name);
                    }
                }
            } catch (Exception error) {
                showMessage("Could not apply theme: " + error.getMessage());
            }
        });
    }

    private void promptRenameTheme(File directory, String currentName) {
        if (directory == null || !directory.isDirectory()) return;
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(currentName);
        input.setSelection(input.length());
        new AnimatedAlertDialogBuilder()
            .setTitle(isIndonesian() ? "Ubah nama tema" : "Rename theme")
            .setView(input)
            .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
            .setPositiveButton(isIndonesian() ? "Simpan" : "Save", (dialog, which) -> {
                String updatedName = input.getText().toString().trim();
                if (updatedName.isEmpty() || updatedName.length() > 48) {
                    showMessage(isIndonesian() ? "Nama tema harus 1–48 karakter." : "Theme name must be 1–48 characters.");
                    return;
                }
                try {
                    JSONObject manifest = ThemeArchive.readManifest(directory);
                    manifest.put("name", updatedName);
                    File manifestFile = new File(directory, "theme.qrrier");
                    if (!manifestFile.isFile()) manifestFile = new File(directory, "manifest.json");
                    File temporary = new File(manifestFile.getParentFile(), manifestFile.getName() + ".tmp");
                    try (java.io.FileOutputStream output = new java.io.FileOutputStream(temporary)) {
                        output.write(manifest.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        output.flush();
                        output.getFD().sync();
                    }
                    if (manifestFile.exists() && !manifestFile.delete()) throw new java.io.IOException("Cannot replace theme manifest.");
                    if (!temporary.renameTo(manifestFile)) throw new java.io.IOException("Cannot save renamed theme.");
                    if (directory.equals(selectedThemeDirectory)) selectedThemeName = updatedName;
                    showThemeOrganizer();
                } catch (Exception error) {
                    showMessage((isIndonesian() ? "Nama tema gagal diubah: " : "Could not rename theme: ") + error.getMessage());
                }
            }).show();
    }

    private void exportSelectedTheme() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(selectedThemeName == null ? "QRierrM Theme" : selectedThemeName);
        input.setHint(isIndonesian() ? "Nama file tema" : "Theme file name");
        new AnimatedAlertDialogBuilder()
            .setTitle(isIndonesian() ? "Ekspor tema terpilih" : "Export selected theme")
            .setView(input)
            .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
            .setPositiveButton(isIndonesian() ? "Ekspor" : "Export", (d, w) -> {
                String name = input.getText().toString().trim();
                if (name.isEmpty() || name.length() > 48) {
                    showMessage("Theme name must contain 1–48 characters.");
                    return;
                }
                if (selectedThemeBuiltIn || selectedThemeDirectory == null) {
                    exportCurrentTheme(name);
                    return;
                }
                try {
                    org.json.JSONObject manifest = ThemeArchive.readManifest(selectedThemeDirectory);
                    org.json.JSONObject settings = manifest.getJSONObject("settings");
                    org.json.JSONObject mappings = manifest.getJSONObject("iconMappings");
                    org.json.JSONArray assets = manifest.getJSONArray("assets");
                    java.util.Map<String, File> media = new java.util.HashMap<>();
                    for (int i = 0; i < assets.length(); i++) {
                        String relative = assets.getString(i);
                        File asset = new File(selectedThemeDirectory, relative).getCanonicalFile();
                        if (!asset.getPath().startsWith(selectedThemeDirectory.getCanonicalPath() + File.separator)
                                || !asset.isFile()) throw new java.io.IOException("Theme asset is missing or unsafe.");
                        media.put(relative, asset);
                    }
                    File outputDir = new File(getCacheDir(), "theme-export");
                    if (!outputDir.exists() && !outputDir.mkdirs()) throw new java.io.IOException("Cannot create export directory.");
                    pendingThemeExport = new File(outputDir, name.replaceAll("[^A-Za-z0-9._-]", "_") + ThemeArchive.EXTENSION);
                    ThemeArchive.exportTheme(pendingThemeExport, name, settings, mappings, media);
                    savePendingThemeToMediaStore();
                } catch (Exception error) {
                    pendingThemeExport = null;
                    showMessage("Could not export selected theme: " + error.getMessage());
                }
            }).show();
    }

    private void showThemeIconEditor() {
        loadApps();
        String[] names = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) names[i] = apps.get(i).loadLabel(getPackageManager()).toString();
        new AnimatedAlertDialogBuilder().setTitle("Choose app to customize")
            .setItems(names, (dialog, which) -> showThemeIconActions(apps.get(which)))
            .setNegativeButton("Cancel", null).show();
    }

    private void showThemeIconActions(ResolveInfo app) {
        String packageName = app.activityInfo.packageName;
        String existing = themeIconPreferences().getString(packageName, null);
        String[] actions = existing == null
            ? new String[]{"Choose replacement image"}
            : new String[]{"Choose replacement image", "Restore original app icon"};
        new AnimatedAlertDialogBuilder().setTitle(app.loadLabel(getPackageManager()))
            .setItems(actions, (dialog, which) -> {
                if (which == 0) chooseCustomIcon(app);
                else {
                    android.content.SharedPreferences iconPrefs = themeIconPreferences();
                    if (!iconPrefs.edit().remove(packageName).commit()) {
                        showMessage("Could not restore the original app icon.");
                        return;
                    }
                    if (existing != null) {
                        File directory = themeIconDirectory();
                        try {
                            File asset = new File(directory, existing);
                            if (asset.getCanonicalFile().getParentFile().equals(directory.getCanonicalFile())) asset.delete();
                        } catch (Exception cleanupError) {
                            android.util.Log.w("QRierrM", "Could not remove unused theme icon asset.", cleanupError);
                        }
                    }
                    render();
                }
            }).setNegativeButton("Cancel", null).show();
    }

    private void copyFile(File source, File destination) throws java.io.IOException {
        try (java.io.InputStream in = new java.io.FileInputStream(source);
             java.io.OutputStream out = new java.io.FileOutputStream(destination)) {
            byte[] buffer = new byte[8192]; int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
        }
    }

    private void promptHomepackExportName() {
        if (!LauncherPrefs.COMPLETE.equals(prefs.mode())) {
            showMessage(isIndonesian() ? "Homepack hanya dapat disimpan dari Complete Mode." :
                "Homepacks can only be saved from Complete Mode.");
            return;
        }
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint(isIndonesian() ? "Nama Homepack" : "Homepack name");
        new AnimatedAlertDialogBuilder().setTitle(isIndonesian() ? "Simpan Homepack" : "Save Homepack")
            .setView(input)
            .setPositiveButton(isIndonesian() ? "Simpan" : "Save", (dialog, which) -> {
                String name = input.getText().toString().trim();
                if (name.isEmpty() || name.length() > 48) {
                    showMessage(isIndonesian() ? "Nama harus berisi 1–48 karakter." : "Name must contain 1–48 characters.");
                    return;
                }
                exportCurrentHomepack(name);
            }).setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null).show();
    }

    private void exportCurrentHomepack(String homepackName) {
        File directory = new File(getCacheDir(), "homepack-export");
        try {
            if (!directory.exists() && !directory.mkdirs()) throw new java.io.IOException("Cannot create Homepack staging directory.");
            String filename = homepackName.replaceAll("[^A-Za-z0-9._-]", "_");
            pendingThemeExport = new File(directory, filename + ThemeArchive.COMPLETE_EXTENSION);
            JSONObject iconMappings = new JSONObject();
            java.util.Map<String, File> media = new java.util.HashMap<>();
            JSONObject settings = new JSONObject();
            settings.put("dark", prefs.isDark());
            settings.put("iconShape", prefs.iconShape());
            settings.put("iconBorderEnabled", prefs.iconBorderEnabled());
            settings.put("iconBorderColor", prefs.iconBorderColor());
            settings.put("uiColor", prefs.uiColor());
            settings.put("uiFontColor", prefs.uiFontColor());
            settings.put("uiBackgroundColor", prefs.uiBackgroundColor());
            settings.put("uiBackgroundOpacity", prefs.uiBackgroundOpacity());
            settings.put("appearanceMode", prefs.appearanceMode());
            settings.put("uiBackgroundBrightness", prefs.uiBackgroundBrightness());
            settings.put("uiOutlineEnabled", prefs.uiOutlineEnabled());
            settings.put("uiOutlineThicknessDp", prefs.uiOutlineThicknessDp());
            settings.put("uiCornerShape", prefs.uiCornerShape());
            settings.put("popupAnimation", prefs.popupAnimation());
            settings.put("presentation", prefs.presentation());
            settings.put("sorting", prefs.sorting());
            settings.put("orientation", prefs.orientation());
            settings.put("wallpaperDimOpacity", prefs.wallpaperDimOpacity());
            settings.put("wallpaperSolidColor", prefs.wallpaperSolidColor());
            settings.put("iconSizeDp", prefs.iconSizeDp());
            settings.put("dockPosition", prefs.dockPosition());
            settings.put("dockSurfaceColor", prefs.dockSurfaceColor());
            settings.put("dockSurfaceOpacity", prefs.dockSurfaceOpacity());
            settings.put("searchSurfaceColor", prefs.searchSurfaceColor());
            settings.put("searchSurfaceOpacity", prefs.searchSurfaceOpacity());
            settings.put("groupStackStyle", modeContentPreferences().getBoolean("group_stack_style", false));

            JSONObject homepack = new JSONObject();
            homepack.put("format", "qrierrm-homepack");
            homepack.put("version", 1);
            homepack.put("mode", LauncherPrefs.COMPLETE);
            android.content.SharedPreferences workspace = workspacePreferences();
            homepack.put("gridColumns", workspaceGridColumns());
            homepack.put("gridRows", workspaceGridRows());
            homepack.put("gridSpacing", workspaceGridSpacing());
            homepack.put("pageCount", homePageCount());
            homepack.put("currentPage", workspace.getInt("home_current_page", 0));
            JSONArray shortcuts = new JSONArray();
            java.util.Set<String> pinned = homePackages();
            java.util.List<String> ordered = orderedHomePackages();
            java.util.Set<String> allWorkspaceApps = new java.util.HashSet<>(pinned);
            for (String folder : prefs.folderNames())
                allWorkspaceApps.addAll(prefs.packagesInFolder(folder));
            java.util.List<String> allPinned = new java.util.ArrayList<>(allWorkspaceApps);
            java.util.Collections.sort(allPinned);
            int nextMissingOrder = ordered.size();
            for (String packageName : allPinned) {
                JSONObject item = new JSONObject();
                item.put("package", packageName);
                item.put("page", workspace.getInt("home_page_" + packageName, 0));
                String folder = prefs.folderFor(packageName);
                boolean hidden = prefs.isHidden(packageName);
                item.put("slot", folder.isEmpty() && !hidden
                    ? workspace.getInt("home_slot_" + packageName, -1) : -1);
                item.put("folder", folder);
                int appOrder = folder.isEmpty() && !hidden ? ordered.indexOf(packageName) : -1;
                if (folder.isEmpty() && !hidden && appOrder < 0) appOrder = nextMissingOrder++;
                item.put("order", appOrder);
                item.put("hidden", hidden);
                shortcuts.put(item);
            }
            homepack.put("shortcuts", shortcuts);
            JSONArray hiddenApps = new JSONArray();
            java.util.Map<String, ?> launcherValues = getSharedPreferences("qrierr_mode_complete", MODE_PRIVATE).getAll();
            java.util.List<String> hiddenPackages = new java.util.ArrayList<>();
            for (java.util.Map.Entry<String, ?> entry : launcherValues.entrySet()) {
                if (entry.getKey().startsWith("hidden_") && Boolean.TRUE.equals(entry.getValue()))
                    hiddenPackages.add(entry.getKey().substring("hidden_".length()));
            }
            java.util.Collections.sort(hiddenPackages);
            for (String packageName : hiddenPackages) hiddenApps.put(packageName);
            homepack.put("hiddenApps", hiddenApps);

            JSONObject folders = new JSONObject();
            for (String folder : new java.util.TreeSet<>(prefs.folderNames())) {
                JSONArray members = new JSONArray();
                java.util.List<String> names = new java.util.ArrayList<>(prefs.packagesInFolder(folder));
                java.util.Collections.sort(names);
                for (String packageName : names) members.put(packageName);
                folders.put(folder, members);
            }
            homepack.put("folders", folders);
            JSONObject dock = new JSONObject();
            JSONArray dockApps = new JSONArray();
            for (String packageName : new java.util.TreeSet<>(prefs.dockApps())) dockApps.put(packageName);
            JSONArray dockFolders = new JSONArray();
            for (String folder : new java.util.TreeSet<>(prefs.dockFolders()))
                if (prefs.folderNames().contains(folder)) dockFolders.put(folder);
            dock.put("apps", dockApps);
            dock.put("folders", dockFolders);
            dock.put("position", prefs.dockPosition());
            homepack.put("dock", dock);
            JSONObject gestures = new JSONObject();
            gestures.put("swipeUp", workspaceGestureAction("gesture_swipe_up", "drawer"));
            gestures.put("swipeDown", workspaceGestureAction("gesture_swipe_down", "none"));
            gestures.put("doubleTap", workspaceGestureAction("gesture_double_tap", "none"));
            gestures.put("longPress", workspaceGestureAction("gesture_long_press", "options"));
            homepack.put("gestures", gestures);
            homepack.put("pageTransition", workspaceGestureAction("page_transition", "none"));
            homepack.put("infiniteScroll", workspace.getBoolean("infinite_scroll", false));
            homepack.put("showPageIndicator", workspace.getBoolean("show_page_indicator", true));
            homepack.put("workspaceLocked", isWorkspaceLocked());

            JSONArray widgets = new JSONArray();
            android.content.SharedPreferences widgetStore = widgetPreferences();
            java.util.Set<String> widgetIds = widgetStore.getStringSet("ids", new java.util.HashSet<>());
            java.util.List<String> orderedWidgetIds = widgetIds == null
                ? new java.util.ArrayList<>() : orderedWidgetIds(widgetIds);
            for (int widgetOrder = 0; widgetOrder < orderedWidgetIds.size(); widgetOrder++) {
                String value = orderedWidgetIds.get(widgetOrder);
                try {
                    int id = Integer.parseInt(value);
                    AppWidgetProviderInfo info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
                    if (info == null || info.provider == null) continue;
                    JSONObject widget = new JSONObject();
                    widget.put("provider", info.provider.flattenToString());
                    widget.put("label", info.label == null ? "" : info.label.toString());
                    widget.put("order", widgetOrder);
                    int widgetPage = Math.max(0, Math.min(WorkspaceLayout.MAX_PAGES - 1, widgetStore.getInt("page_" + id, 0)));
                    int widgetColumns = workspaceGridColumns(widgetPage);
                    int widgetRows = workspaceGridRows(widgetPage);
                    widget.put("page", widgetPage);
                    widget.put("column", Math.max(0, Math.min(widgetColumns - 1, widgetStore.getInt("column_" + id, 0))));
                    widget.put("row", Math.max(0, Math.min(widgetRows - 1, widgetStore.getInt("row_" + id, 0))));
                    int pageWidth = Math.max(dp(160), launcherPageWidthPx());
                    int availableHeight = Math.max(dp(160), getResources().getDisplayMetrics().heightPixels - dp(260));
                    widget.put("xFraction", Math.max(0d, Math.min(1d,
                        (widgetStore.getInt("x_" + id, 0) % pageWidth) / (double) pageWidth)));
                    widget.put("yFraction", Math.max(0d, Math.min(1d,
                        widgetStore.getInt("y_" + id, 0) / (double) availableHeight)));
                    widget.put("width", widgetStore.getInt("width_" + id, 75));
                    widget.put("height", widgetStore.getInt("height_" + id, 60));
                    widgets.put(widget);
                } catch (Exception ignored) { }
            }
            homepack.put("widgets", widgets);
            int exportedPageCount = homePageCount();
            for (int i = 0; i < shortcuts.length(); i++)
                exportedPageCount = Math.max(exportedPageCount, shortcuts.optJSONObject(i) == null
                    ? 1 : shortcuts.optJSONObject(i).optInt("page", 0) + 1);
            for (int i = 0; i < widgets.length(); i++)
                exportedPageCount = Math.max(exportedPageCount, widgets.optJSONObject(i) == null
                    ? 1 : widgets.optJSONObject(i).optInt("page", 0) + 1);
            exportedPageCount = Math.max(1, Math.min(WorkspaceLayout.MAX_PAGES, exportedPageCount));
            homepack.put("pageCount", exportedPageCount);
            homepack.put("currentPage", Math.max(0, Math.min(exportedPageCount - 1,
                workspace.getInt("home_current_page", 0))));
            homepack.put("defaultPage", Math.max(0, Math.min(exportedPageCount - 1,
                workspace.getInt("home_default_page", 0))));
            JSONObject pageGrids = new JSONObject();
            for (int page = 0; page < exportedPageCount; page++) {
                if (workspace.contains("grid_columns_" + page) || workspace.contains("grid_rows_" + page)
                        || workspace.contains("grid_spacing_" + page)) {
                    pageGrids.put(String.valueOf(page), new JSONObject()
                        .put("columns", workspaceGridColumns(page)).put("rows", workspaceGridRows(page))
                        .put("spacing", workspaceGridSpacing(page)));
                }
            }
            homepack.put("pageGrids", pageGrids);
            JSONObject pageWallpaperAssets = new JSONObject();
            for (int page = 0; page < exportedPageCount; page++) {
                String pageWallpaper = workspace.getString("wallpaper_page_" + page, null);
                if (pageWallpaper != null && !pageWallpaper.isEmpty()) {
                    String assetPath = copyHomepackAsset(pageWallpaper, "page-wallpaper-" + page, directory, media);
                    pageWallpaperAssets.put(String.valueOf(page), assetPath);
                }
            }
            homepack.put("pageWallpaperAssets", pageWallpaperAssets);
            homepack.put("widgetRestorePolicy", "provider-and-geometry; Android requires a fresh widget ID and user approval on restore");
            settings.put("homepack", homepack);

            File iconDirectory = themeIconDirectory();
            java.util.Map<String, ?> savedIcons = themeIconPreferences().getAll();
            for (java.util.Map.Entry<String, ?> entry : savedIcons.entrySet()) {
                if (!(entry.getValue() instanceof String)) continue;
                File asset = new File(iconDirectory, (String) entry.getValue());
                if (asset.isFile() && asset.length() <= 5L * 1024L * 1024L) {
                    String path = "media/icons/" + asset.getName();
                    media.put(path, asset);
                    iconMappings.put(entry.getKey(), path);
                }
            }
            copyHomepackWallpaper(prefs.wallpaperUri(), "wallpaper", settings, "wallpaperAsset", directory, media);
            copyHomepackWallpaper(prefs.landscapeWallpaperUri(), "landscape-wallpaper", settings,
                "landscapeWallpaperAsset", directory, media);
            if (prefs.iconBorderImageUri() != null) {
                copyHomepackWallpaper(prefs.iconBorderImageUri(), "custom-border", settings,
                    "iconBorderAsset", directory, media);
            }
            ThemeArchive.exportTheme(pendingThemeExport, homepackName, settings, iconMappings, media);
            File library = new File(getFilesDir(), "themes");
            if (!library.exists() && !library.mkdirs()) throw new java.io.IOException("Cannot create Homepack library.");
            File local = new File(library, filename + "-homepack-" + Long.toHexString(System.nanoTime()));
            ThemeArchive.importTheme(pendingThemeExport, local);
            selectedThemeDirectory = local;
            selectedThemeName = homepackName;
            selectedThemeBuiltIn = false;
            String storageChoice = getSharedPreferences("qrierr_launcher", MODE_PRIVATE).getString("backup_storage", "internal");
            if ("sd".equals(storageChoice) && Build.VERSION.SDK_INT < 29) {
                if (getDocumentsTreeUriForSelectedStorage() != null) savePendingThemeToDocuments();
                else requestDocumentsRootForStorage(selectedRemovableStorageUuid());
            } else savePendingThemeToMediaStore();
        } catch (Exception error) {
            if (pendingThemeExport != null) pendingThemeExport.delete();
            pendingThemeExport = null;
            showMessage((isIndonesian() ? "Homepack gagal disiapkan: " : "Could not prepare Homepack: ") + error.getMessage());
        }
    }

    private void copyHomepackWallpaper(String uriValue, String baseName, JSONObject settings, String settingKey,
            File directory, java.util.Map<String, File> media) throws Exception {
        if (uriValue == null || uriValue.trim().isEmpty()) return;
        android.net.Uri uri = android.net.Uri.parse(uriValue);
        String extension = wallpaperExtension(getContentResolver().getType(uri), uri.getLastPathSegment());
        if (extension == null) throw new java.io.IOException("Unsupported Homepack image asset.");
        File asset = new File(directory, baseName + extension);
        try (java.io.InputStream in = getContentResolver().openInputStream(uri);
             java.io.OutputStream out = new java.io.FileOutputStream(asset)) {
            if (in == null) throw new java.io.IOException("Cannot read Homepack image asset.");
            byte[] buffer = new byte[8192]; int count; long total = 0;
            while ((count = in.read(buffer)) != -1) {
                total += count;
                if (total > 5L * 1024L * 1024L) throw new java.io.IOException("Homepack image asset exceeds 5 MB.");
                out.write(buffer, 0, count);
            }
        }
        String path = "media/" + baseName + extension;
        media.put(path, asset);
        settings.put(settingKey, path);
    }

    private String copyHomepackAsset(String uriValue, String baseName, File directory,
            java.util.Map<String, File> media) throws Exception {
        android.net.Uri uri = android.net.Uri.parse(uriValue);
        String extension = wallpaperExtension(getContentResolver().getType(uri), uri.getLastPathSegment());
        if (extension == null) throw new java.io.IOException("Unsupported Homepack image asset.");
        File asset = new File(directory, baseName + extension);
        try (java.io.InputStream in = getContentResolver().openInputStream(uri);
             java.io.OutputStream out = new java.io.FileOutputStream(asset)) {
            if (in == null) throw new java.io.IOException("Cannot read Homepack image asset.");
            byte[] buffer = new byte[8192]; int count; long total = 0;
            while ((count = in.read(buffer)) != -1) {
                total += count;
                if (total > 5L * 1024L * 1024L) throw new java.io.IOException("Homepack image asset exceeds 5 MB.");
                out.write(buffer, 0, count);
            }
        }
        String path = "media/" + baseName + extension;
        media.put(path, asset);
        return path;
    }

    private void confirmApplyHomepack(File directory, String name) {
        try {
            JSONObject manifest = ThemeArchive.readManifest(directory);
            JSONObject settings = manifest.optJSONObject("settings");
            JSONObject homepack = settings == null ? null : settings.optJSONObject("homepack");
            if (homepack == null) {
                themeManagerReturnProtected = true;
                applyThemeDirectory(directory);
                selectedThemeDirectory = directory;
                selectedThemeName = name;
                selectedThemeBuiltIn = false;
                showThemeOrganizer();
                themeManagerReturnProtected = true;
                return;
            }
            JSONArray shortcuts = homepack.optJSONArray("shortcuts");
            JSONArray widgets = homepack.optJSONArray("widgets");
            int shortcutCount = shortcuts == null ? 0 : shortcuts.length();
            int widgetCount = widgets == null ? 0 : widgets.length();
            int pages = homepack.optInt("pageCount", 1);
            new AnimatedAlertDialogBuilder()
                .setTitle(isIndonesian() ? "Terapkan Homepack?" : "Apply Homepack?")
                .setMessage(isIndonesian()
                    ? "Homepack ini berisi " + pages + " halaman, " + shortcutCount
                        + " shortcut/folder, dan " + widgetCount + " widget. Susunan Home Screen dan widget yang sekarang akan diganti. Android akan meminta persetujuan saat widget dipulihkan."
                    : "This Homepack contains " + pages + " pages, " + shortcutCount
                        + " shortcuts/folder entries, and " + widgetCount + " widgets. Your current Home Screen layout and widgets will be replaced. Android will ask permission when widgets are restored.")
                .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", (dialog, which) -> {
                    showThemeOrganizer();
                })
                .setPositiveButton(isIndonesian() ? "Terapkan" : "Apply", (dialog, which) -> {
                    try {
                        themeManagerReturnProtected = true;
                        applyThemeDirectory(directory, LauncherPrefs.COMPLETE);
                        applyHomepackDirectory(directory);
                        selectedThemeDirectory = directory;
                        selectedThemeName = name;
                        selectedThemeBuiltIn = false;
                        showThemeOrganizer();
                        themeManagerReturnProtected = true;
                        showMessage(isIndonesian() ? "Homepack diterapkan: " + name : "Homepack applied: " + name);
                        gestureHandler.postDelayed(this::promptRestoreHomepackWidgets, 350);
                    } catch (Exception error) {
                        showMessage((isIndonesian() ? "Homepack gagal diterapkan: " : "Could not apply Homepack: ")
                            + error.getMessage());
                    }
                }).show();
        } catch (Exception error) {
            showMessage((isIndonesian() ? "Homepack tidak valid: " : "Invalid Homepack: ") + error.getMessage());
        }
    }

    private boolean restorePreferenceSnapshot(android.content.SharedPreferences store, java.util.Map<String, ?> snapshot) {
        android.content.SharedPreferences.Editor edit = store.edit().clear();
        for (java.util.Map.Entry<String, ?> item : snapshot.entrySet()) {
            Object value = item.getValue();
            String key = item.getKey();
            if (value instanceof String) edit.putString(key, (String) value);
            else if (value instanceof Boolean) edit.putBoolean(key, (Boolean) value);
            else if (value instanceof Integer) edit.putInt(key, (Integer) value);
            else if (value instanceof Long) edit.putLong(key, (Long) value);
            else if (value instanceof Float) edit.putFloat(key, (Float) value);
            else if (value instanceof java.util.Set)
                edit.putStringSet(key, new java.util.HashSet<>((java.util.Set<String>) value));
        }
        return edit.commit();
    }

    private void applyHomepackDirectory(File directory) throws Exception {
        JSONObject manifest = ThemeArchive.readManifest(directory);
        JSONObject settings = manifest.optJSONObject("settings");
        JSONObject homepack = settings == null ? null : settings.optJSONObject("homepack");
        if (homepack == null) return;
        if (!"qrierrm-homepack".equals(homepack.optString("format"))
                || homepack.optInt("version", -1) != 1) throw new java.io.IOException("Unsupported QRierrM Homepack version.");
        int columns = Math.max(2, Math.min(20, homepack.optInt("gridColumns", 4)));
        int rows = Math.max(2, Math.min(20, homepack.optInt("gridRows", 5)));
        int pages = Math.max(1, Math.min(WorkspaceLayout.MAX_PAGES, homepack.optInt("pageCount", 1)));
        JSONObject pageGrids = homepack.optJSONObject("pageGrids");
        JSONArray shortcuts = homepack.optJSONArray("shortcuts");
        if (shortcuts == null || shortcuts.length() > 500) throw new java.io.IOException("Homepack shortcut list is invalid.");
        android.content.SharedPreferences workspace = workspacePreferencesForMode(LauncherPrefs.COMPLETE);
        java.util.Map<String, ?> workspaceSnapshot = new java.util.HashMap<>(workspace.getAll());
        android.content.SharedPreferences.Editor workspaceEdit = workspace.edit();
        for (String key : workspace.getAll().keySet()) {
            if ("home_apps".equals(key) || "home_app_order".equals(key) || key.startsWith("home_page_")
                    || key.startsWith("home_slot_") || key.startsWith("grid_columns_")
                    || key.startsWith("grid_rows_") || key.startsWith("grid_spacing_")
                    || key.startsWith("wallpaper_page_")) workspaceEdit.remove(key);
        }
        java.util.Set<String> homeApps = new java.util.HashSet<>();
        java.util.List<String> homeOrder = new java.util.ArrayList<>();
        for (int i = 0; i < shortcuts.length(); i++) {
            JSONObject item = shortcuts.optJSONObject(i);
            if (item == null) continue;
            String packageName = item.optString("package", "");
            if (!packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) continue;
            homeApps.add(packageName);
            int page = Math.max(0, Math.min(pages - 1, item.optInt("page", 0)));
            JSONObject pageGrid = pageGrids == null ? null : pageGrids.optJSONObject(String.valueOf(page));
            int pageColumns = pageGrid == null ? columns : Math.max(2, Math.min(20, pageGrid.optInt("columns", columns)));
            int pageRows = pageGrid == null ? rows : Math.max(2, Math.min(20, pageGrid.optInt("rows", rows)));
            int pageCapacity = pageColumns * pageRows;
            int requestedSlot = item.optInt("slot", -1);
            int slot = requestedSlot < 0 ? -1 : Math.max(0, Math.min(pageCapacity - 1, requestedSlot));
            workspaceEdit.putInt("home_page_" + packageName, page).putInt("home_slot_" + packageName, slot);
            int order = item.optInt("order", i);
            while (homeOrder.size() <= order && homeOrder.size() < 500) homeOrder.add("");
            if (order >= 0 && order < 500) homeOrder.set(order, packageName);
        }
        homeOrder.removeAll(java.util.Collections.singleton(""));
        workspaceEdit.putStringSet("home_apps", homeApps)
            .putString("home_app_order", android.text.TextUtils.join("\n", homeOrder))
            .putInt("grid_columns", columns).putInt("grid_rows", rows)
            .putInt("grid_spacing", Math.max(0, Math.min(16, homepack.optInt("gridSpacing", 3))))
            .putInt("home_page_count", pages)
            .putInt("home_current_page", Math.max(0, Math.min(pages - 1, homepack.optInt("currentPage", 0))))
            .putInt("home_default_page", Math.max(0, Math.min(pages - 1, homepack.optInt("defaultPage", 0))));
        JSONObject pageWallpaperAssets = homepack.optJSONObject("pageWallpaperAssets");
        if (pageWallpaperAssets != null && pageWallpaperAssets.length() > 0) {
            File wallpaperDirectory = new File(getFilesDir(), "wallpapers");
            if (!wallpaperDirectory.exists() && !wallpaperDirectory.mkdirs())
                throw new java.io.IOException("Cannot create page wallpaper storage.");
            File themeRoot = directory.getCanonicalFile();
            for (java.util.Iterator<String> keys = pageWallpaperAssets.keys(); keys.hasNext();) {
                String key = keys.next();
                try {
                    int page = Integer.parseInt(key);
                    String relative = pageWallpaperAssets.optString(key, "");
                    File source = new File(directory, relative).getCanonicalFile();
                    if (page < 0 || page >= pages || !source.getPath().startsWith(themeRoot.getPath() + File.separator)
                            || !source.isFile()) throw new java.io.IOException("Homepack page wallpaper asset is invalid.");
                    String filename = "homepack-page-" + page + "-" + System.currentTimeMillis() + "-" + source.getName();
                    File installed = new File(wallpaperDirectory, filename);
                    copyFile(source, installed);
                    workspaceEdit.putString("wallpaper_page_" + page, android.net.Uri.fromFile(installed).toString());
                } catch (NumberFormatException invalid) {
                    throw new java.io.IOException("Homepack page wallpaper index is invalid.");
                }
            }
        }
        if (pageGrids != null) {
            for (java.util.Iterator<String> keys = pageGrids.keys(); keys.hasNext();) {
                String key = keys.next();
                try {
                    int page = Integer.parseInt(key);
                    JSONObject grid = pageGrids.optJSONObject(key);
                    if (page >= 0 && page < pages && grid != null) {
                        workspaceEdit.putInt("grid_columns_" + page,
                            Math.max(2, Math.min(20, grid.optInt("columns", columns))));
                        workspaceEdit.putInt("grid_rows_" + page,
                            Math.max(2, Math.min(20, grid.optInt("rows", rows))))
                            .putInt("grid_spacing_" + page,
                                Math.max(0, Math.min(16, grid.optInt("spacing", homepack.optInt("gridSpacing", 3)))));
                    }
                } catch (NumberFormatException ignored) { }
            }
        }
        JSONObject gestures = homepack.optJSONObject("gestures");
        String[] gestureKeys = new String[]{"swipeUp", "swipeDown", "doubleTap", "longPress"};
        String[] gestureDefaults = new String[]{"drawer", "none", "none", "options"};
        for (int i = 0; i < gestureKeys.length; i++) {
            String key = gestureKeys[i];
            String action = gestures == null ? gestureDefaults[i] : gestures.optString(key, gestureDefaults[i]);
            if (!("none".equals(action) || "drawer".equals(action)
                    || "settings".equals(action) || "options".equals(action))) action = gestureDefaults[i];
            String preferenceKey = "gesture_" + (Character.toLowerCase(key.charAt(0)) + key.substring(1));
            workspaceEdit.putString(preferenceKey, action);
        }
        String pageTransition = homepack.optString("pageTransition", "none");
        if (!("none".equals(pageTransition) || "fade".equals(pageTransition) || "zoom".equals(pageTransition)))
            pageTransition = "none";
        workspaceEdit.putString("page_transition", pageTransition)
            .putBoolean("infinite_scroll", homepack.optBoolean("infiniteScroll", false))
            .putBoolean("show_page_indicator", homepack.optBoolean("showPageIndicator", true))
            .putBoolean("workspace_locked", homepack.optBoolean("workspaceLocked", false));
        if (!workspaceEdit.commit()) {
            restorePreferenceSnapshot(workspace, workspaceSnapshot);
            throw new java.io.IOException("Could not restore Homepack workspace shortcuts and gestures.");
        }

        JSONObject folders = homepack.optJSONObject("folders");
        java.util.Map<String, String> assignments = new java.util.HashMap<>();
        if (folders != null) {
            for (java.util.Iterator<String> keys = folders.keys(); keys.hasNext();) {
                String folder = keys.next();
                JSONArray members = folders.optJSONArray(folder);
                if (members == null || folder.trim().isEmpty() || folder.length() > 32) continue;
                for (int i = 0; i < members.length(); i++) {
                    String packageName = members.optString(i, "");
                    if (packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))
                        assignments.put(packageName, folder);
                }
            }
        }
        android.content.SharedPreferences launcherStore = getSharedPreferences("qrierr_mode_complete", MODE_PRIVATE);
        java.util.Map<String, ?> launcherSnapshot = new java.util.HashMap<>(launcherStore.getAll());
        android.content.SharedPreferences.Editor launcherEdit = launcherStore.edit();
        for (String key : launcherStore.getAll().keySet()) {
            if (key.startsWith("folder_app_") || key.startsWith("hidden_")) launcherEdit.remove(key);
        }
        for (java.util.Map.Entry<String, String> assignment : assignments.entrySet())
            launcherEdit.putString("folder_app_" + assignment.getKey(), assignment.getValue());
        java.util.Set<String> restoredHiddenApps = new java.util.HashSet<>();
        JSONArray hiddenApps = homepack.optJSONArray("hiddenApps");
        if (hiddenApps != null) for (int i = 0; i < Math.min(500, hiddenApps.length()); i++) {
            String packageName = hiddenApps.optString(i, "");
            if (packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))
                restoredHiddenApps.add(packageName);
        }
        for (int i = 0; i < shortcuts.length(); i++) {
            JSONObject item = shortcuts.optJSONObject(i);
            if (item != null && item.optBoolean("hidden", false)) {
                String packageName = item.optString("package", "");
                if (packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))
                    restoredHiddenApps.add(packageName);
            }
        }
        for (String packageName : restoredHiddenApps)
            launcherEdit.putBoolean("hidden_" + packageName, true);
        JSONObject dock = homepack.optJSONObject("dock");
        java.util.Set<String> dockApps = new java.util.HashSet<>();
        java.util.Set<String> dockFolders = new java.util.HashSet<>();
        if (dock != null) {
            JSONArray appArray = dock.optJSONArray("apps");
            if (appArray != null) for (int i = 0; i < Math.min(8, appArray.length()); i++) {
                String packageName = appArray.optString(i, "");
                if (packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) dockApps.add(packageName);
            }
            JSONArray folderArray = dock.optJSONArray("folders");
            if (folderArray != null) for (int i = 0; i < folderArray.length(); i++) {
                String folder = folderArray.optString(i, "");
                if (!folder.isEmpty() && folder.length() <= 32) dockFolders.add(folder);
            }
            String dockPosition = dock.optString("position", "bottom");
            if (!"left".equals(dockPosition) && !"right".equals(dockPosition)) dockPosition = "bottom";
            launcherEdit.putString("dock_position", dockPosition);
        }
        launcherEdit.putStringSet("dock_apps", dockApps).putStringSet("dock_folders", dockFolders);
        if (!launcherEdit.commit()) {
            restorePreferenceSnapshot(workspace, workspaceSnapshot);
            restorePreferenceSnapshot(launcherStore, launcherSnapshot);
            throw new java.io.IOException("Could not restore Homepack folders and dock.");
        }
        JSONArray widgetArray = homepack.optJSONArray("widgets");
        android.content.SharedPreferences widgetStore = widgetPreferencesForMode(LauncherPrefs.COMPLETE);
        java.util.Map<String, ?> widgetSnapshot = new java.util.HashMap<>(widgetStore.getAll());
        java.util.Set<String> oldWidgetIds = widgetStore.getStringSet("ids", new java.util.HashSet<>());
        android.content.SharedPreferences.Editor widgetEdit = widgetStore.edit().clear();
        if (widgetArray != null && widgetArray.length() > 0)
            widgetEdit.putString("homepack_pending_restore", widgetArray.toString());
        if (!widgetEdit.commit()) {
            restorePreferenceSnapshot(workspace, workspaceSnapshot);
            restorePreferenceSnapshot(launcherStore, launcherSnapshot);
            restorePreferenceSnapshot(widgetStore, widgetSnapshot);
            throw new java.io.IOException("Could not save Homepack widget restore queue.");
        }
        if (oldWidgetIds != null) for (String oldId : oldWidgetIds) {
            try { widgetHost.deleteAppWidgetId(Integer.parseInt(oldId)); }
            catch (Exception error) { android.util.Log.w("QRierrM", "Could not release replaced widget " + oldId, error); }
        }
        switchLauncherMode(LauncherPrefs.COMPLETE);
    }

    private void promptThemeExportName() {
        if (!LauncherPrefs.SIMPLE.equals(prefs.mode())) {
            showMessage(isIndonesian() ? "Tema visual Simple Mode disimpan dari Simple Mode." :
                "Simple Mode themes must be saved from Simple Mode.");
            return;
        }
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText("QRierrM Theme");
        input.setHint(isIndonesian() ? "Nama tema" : "Theme name");
        new AnimatedAlertDialogBuilder().setTitle(isIndonesian() ? "Simpan tema" : "Save theme")
            .setView(input)
            .setPositiveButton(isIndonesian() ? "Simpan" : "Save", (dialog, which) -> {
                String name = input.getText().toString().trim();
                if (name.isEmpty() || name.length() > 48) {
                    showMessage("Theme name must contain 1–48 characters.");
                    return;
                }
                exportCurrentTheme(name);
            }).setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null).show();
    }

    private void exportCurrentTheme(String themeName) {
        try {
            org.json.JSONObject settings = new org.json.JSONObject();
            settings.put("dark", prefs.isDark());
            settings.put("iconShape", prefs.iconShape());
            settings.put("iconBorderEnabled", prefs.iconBorderEnabled());
            settings.put("iconBorderColor", prefs.iconBorderColor());
            settings.put("uiColor", prefs.uiColor());
            settings.put("uiFontColor", prefs.uiFontColor());
            settings.put("uiBackgroundColor", prefs.uiBackgroundColor());
            settings.put("uiBackgroundOpacity", prefs.uiBackgroundOpacity());
            settings.put("appearanceMode", prefs.appearanceMode());
            settings.put("uiBackgroundBrightness", prefs.uiBackgroundBrightness());
            settings.put("uiOutlineEnabled", prefs.uiOutlineEnabled());
            settings.put("uiOutlineThicknessDp", prefs.uiOutlineThicknessDp());
            settings.put("uiCornerShape", prefs.uiCornerShape());
            settings.put("popupAnimation", prefs.popupAnimation());
            settings.put("presentation", prefs.presentation());
            settings.put("sorting", prefs.sorting());
            settings.put("orientation", prefs.orientation());
            settings.put("wallpaperDimOpacity", prefs.wallpaperDimOpacity());
            settings.put("wallpaperSolidColor", prefs.wallpaperSolidColor());
            settings.put("iconSizeDp", prefs.iconSizeDp());
            settings.put("dockPosition", prefs.dockPosition());
            settings.put("dockSurfaceColor", prefs.dockSurfaceColor());
            settings.put("dockSurfaceOpacity", prefs.dockSurfaceOpacity());
            settings.put("searchSurfaceColor", prefs.searchSurfaceColor());
            settings.put("searchSurfaceOpacity", prefs.searchSurfaceOpacity());
            settings.put("groupStackStyle", modeContentPreferences().getBoolean("group_stack_style", false));
            android.content.SharedPreferences wallpaperPositionPrefs = getSharedPreferences("qrierr_launcher", MODE_PRIVATE);
            settings.put("wallpaperPositionX", wallpaperPositionPrefs.getFloat("wallpaper_position_x", 0f));
            settings.put("wallpaperPositionY", wallpaperPositionPrefs.getFloat("wallpaper_position_y", 0f));
            File directory = new File(getCacheDir(), "theme-export");
            if (!directory.exists() && !directory.mkdirs()) throw new java.io.IOException("Cannot create export directory.");
            String filename = themeName.replaceAll("[^A-Za-z0-9._-]", "_");
            pendingThemeExport = new File(directory, filename + ThemeArchive.SIMPLE_EXTENSION);
            org.json.JSONObject iconMappings = new org.json.JSONObject();
            java.util.Map<String, File> media = new java.util.HashMap<>();
            java.io.File iconDirectory = themeIconDirectory();
            java.util.Map<String, ?> savedIcons = themeIconPreferences().getAll();
            for (java.util.Map.Entry<String, ?> entry : savedIcons.entrySet()) {
                if (!(entry.getValue() instanceof String)) continue;
                File asset = new File(iconDirectory, (String) entry.getValue());
                if (asset.isFile()) {
                    String archivePath = "media/" + asset.getName();
                    media.put(archivePath, asset);
                    iconMappings.put(entry.getKey(), archivePath);
                }
            }
            if (prefs.iconBorderImageUri() != null) {
                android.net.Uri borderUri = android.net.Uri.parse(prefs.iconBorderImageUri());
                File borderAsset = new File(directory, "custom-border.png");
                try (java.io.InputStream in = getContentResolver().openInputStream(borderUri);
                     java.io.OutputStream out = new java.io.FileOutputStream(borderAsset)) {
                    if (in == null) throw new java.io.IOException("Cannot read custom icon border.");
                    byte[] buffer = new byte[8192]; int count; long total = 0;
                    while ((count = in.read(buffer)) != -1) {
                        total += count;
                        if (total > 5L * 1024L * 1024L) throw new java.io.IOException("Custom border exceeds 5 MB.");
                        out.write(buffer, 0, count);
                    }
                }
                String borderPath = "media/" + borderAsset.getName();
                media.put(borderPath, borderAsset);
                settings.put("iconBorderAsset", borderPath);
            }
            if (prefs.landscapeWallpaperUri() != null) {
                android.net.Uri landscape = android.net.Uri.parse(prefs.landscapeWallpaperUri());
                String mime = getContentResolver().getType(landscape);
                String extension = wallpaperExtension(mime, landscape.getLastPathSegment());
                if (extension == null) throw new java.io.IOException("Unsupported landscape wallpaper format.");
                File landscapeAsset = new File(directory, "landscape-wallpaper" + extension);
                try (java.io.InputStream in = getContentResolver().openInputStream(landscape);
                     java.io.OutputStream out = new java.io.FileOutputStream(landscapeAsset)) {
                    if (in == null) throw new java.io.IOException("Cannot read landscape wallpaper.");
                    byte[] buffer = new byte[8192]; int count; long total = 0;
                    while ((count = in.read(buffer)) != -1) {
                        total += count;
                        if (total > 5L * 1024L * 1024L) throw new java.io.IOException("Landscape wallpaper exceeds 5 MB.");
                        out.write(buffer, 0, count);
                    }
                }
                String landscapePath = "media/" + landscapeAsset.getName();
                media.put(landscapePath, landscapeAsset);
                settings.put("landscapeWallpaperAsset", landscapePath);
            }
            if (prefs.wallpaperUri() != null) {
                android.net.Uri wallpaper = android.net.Uri.parse(prefs.wallpaperUri());
                String mime = getContentResolver().getType(wallpaper);
                String extension = wallpaperExtension(mime, wallpaper.getLastPathSegment());
                if (extension == null)
                    throw new java.io.IOException("Unsupported wallpaper format. Use PNG, JPG, JPEG, GIF, or SVG.");
                File wallpaperAsset = new File(directory, "wallpaper" + extension);
                try (java.io.InputStream in = getContentResolver().openInputStream(wallpaper);
                     java.io.OutputStream out = new java.io.FileOutputStream(wallpaperAsset)) {
                    if (in == null) throw new java.io.IOException("Cannot read current wallpaper.");
                    byte[] buffer = new byte[8192]; int count; long total = 0;
                    while ((count = in.read(buffer)) != -1) {
                        total += count;
                        if (total > 5L * 1024L * 1024L) throw new java.io.IOException("Wallpaper exceeds 5 MB.");
                        out.write(buffer, 0, count);
                    }
                }
                String wallpaperPath = "media/" + wallpaperAsset.getName();
                media.put(wallpaperPath, wallpaperAsset);
                settings.put("wallpaperAsset", wallpaperPath);
            }
            ThemeArchive.exportTheme(pendingThemeExport, themeName, settings, iconMappings, media);
            File library = new File(getFilesDir(), "themes");
            if (!library.exists() && !library.mkdirs()) throw new java.io.IOException("Cannot create theme library.");
            String localId = filename + "-" + Long.toHexString(System.nanoTime());
            File localTheme = new File(library, localId);
            ThemeArchive.importTheme(pendingThemeExport, localTheme);
            selectedThemeDirectory = localTheme;
            selectedThemeName = themeName;
            selectedThemeBuiltIn = false;
            String storageChoice = getSharedPreferences("qrierr_launcher", MODE_PRIVATE)
                .getString("backup_storage", "internal");
            if ("sd".equals(storageChoice) && Build.VERSION.SDK_INT < 29) {
                if (getDocumentsTreeUriForSelectedStorage() != null) savePendingThemeToDocuments();
                else requestDocumentsRootForStorage(selectedRemovableStorageUuid());
            } else savePendingThemeToMediaStore();
        } catch (Exception e) {
            pendingThemeExport = null;
            showMessage("Could not prepare theme export: " + e.getMessage());
        }
    }

    private android.net.Uri getDocumentsTreeUri() {
        String value = getSharedPreferences(DOCUMENTS_TREE_PREFS, MODE_PRIVATE).getString(DOCUMENTS_TREE_KEY, null);
        return value == null ? null : android.net.Uri.parse(value);
    }

    private android.net.Uri getDocumentsTreeUriForSelectedStorage() {
        android.content.SharedPreferences treePrefs =
            getSharedPreferences(DOCUMENTS_TREE_PREFS, MODE_PRIVATE);
        String selected = getSharedPreferences("qrierr_launcher", MODE_PRIVATE)
            .getString("backup_storage", "internal");
        String expectedVolume = "sd".equals(selected) ? selectedRemovableStorageUuid() : "primary";
        String grantedVolume = treePrefs.getString(DOCUMENTS_TREE_STORAGE_KEY, null);
        if (expectedVolume == null || grantedVolume == null
                || !expectedVolume.equalsIgnoreCase(grantedVolume)) return null;
        return getDocumentsTreeUri();
    }

    private boolean hasRemovableBackupStorage() {
        if (Build.VERSION.SDK_INT < 24) return false;
        android.os.storage.StorageManager storage =
            (android.os.storage.StorageManager)getSystemService(STORAGE_SERVICE);
        if (storage == null) return false;
        for (android.os.storage.StorageVolume volume : storage.getStorageVolumes()) {
            if (volume != null && volume.isRemovable() && volume.getUuid() != null
                    && android.os.Environment.MEDIA_MOUNTED.equals(volume.getState())) return true;
        }
        return false;
    }

    private String backupLocationSummary() {
        String storage = getSharedPreferences("qrierr_launcher", MODE_PRIVATE)
            .getString("backup_storage", "internal");
        String volume = "sd".equals(storage) ? "SD Card" : "Internal Storage";
        return volume + " • QRierr Documents/QRierrM/{Backup Settings, Themes}";
    }

    private void showBackupStoragePicker() {
        android.content.SharedPreferences backupPrefs = getSharedPreferences("qrierr_launcher", MODE_PRIVATE);
        if (!hasRemovableBackupStorage()) {
            backupPrefs.edit().putString("backup_storage", "internal").apply();
            ensureSharedStorageFolders();
            if (showingSettings) showSettings();
            return;
        }
        String current = backupPrefs.getString("backup_storage", "internal");
        showLauncherChoicePanel(isIndonesian() ? "Lokasi Penyimpanan" : "Storage Location",
            new String[]{isIndonesian() ? "Penyimpanan Internal" : "Internal Storage",
                isIndonesian() ? "Kartu SD" : "SD Card"},
            "sd".equals(current) ? 1 : 0, which -> {
                backupPrefs.edit().putString("backup_storage", which == 1 ? "sd" : "internal").apply();
                ensureSharedStorageFolders();
                if (showingSettings) showSettings();
            });
    }

    private void requestDocumentsRootForStorage(String volumeId) {
        pendingStorageVolumeId = volumeId == null ? "primary" : volumeId;
        preserveSettingsOnNextResume = showingSettings || showingAppManager;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                String documentId = volumeId == null ? "primary:" : volumeId + ":";
                android.net.Uri initial = android.provider.DocumentsContract.buildTreeDocumentUri(
                    "com.android.externalstorage.documents", documentId);
                intent.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, initial);
            } catch (Exception ignored) { }
        }
        try { startActivityForResult(intent, PICK_DOCUMENTS_ROOT_REQUEST); }
        catch (Exception error) {
            pendingStorageVolumeId = null;
            pendingThemeExport = null;
            pendingSettingsBackup = false;
            showMessage(isIndonesian() ? "Pemilih lokasi penyimpanan tidak tersedia." :
                "Storage location picker is unavailable.");
        }
    }

    private void requestDocumentsRoot() {
        String selected = getSharedPreferences("qrierr_launcher", MODE_PRIVATE)
            .getString("backup_storage", "internal");
        requestDocumentsRootForStorage("sd".equals(selected) ? selectedRemovableStorageUuid() : null);
    }

    private void savePendingThemeToMediaStore() {
        if (pendingThemeExport == null || !pendingThemeExport.isFile()) return;
        if (Build.VERSION.SDK_INT == 29) {
            if (getDocumentsTreeUriForSelectedStorage() != null) savePendingThemeToDocuments();
            else requestDocumentsRootForStorage("sd".equals(getSharedPreferences("qrierr_launcher", MODE_PRIVATE)
                .getString("backup_storage", "internal")) ? selectedRemovableStorageUuid() : null);
            return;
        }
        if (!hasSharedStorageAccess()) {
            requestSharedStorageAccess();
            return;
        }
        try {
            File themes = getSelectedThemesDirectory();
            if (!themes.exists() && !themes.mkdirs()) throw new java.io.IOException("Cannot create QRierr Documents/QRierrM/Themes.");
            File destination = new File(themes, pendingThemeExport.getName());
            File temporary = new File(themes, pendingThemeExport.getName() + ".tmp");
            if (temporary.exists() && !temporary.delete()) throw new java.io.IOException("Cannot clear incomplete theme file.");
            copyFile(pendingThemeExport, temporary);
            if (destination.exists() && !destination.delete()) throw new java.io.IOException("Cannot replace existing theme archive.");
            if (!temporary.renameTo(destination)) throw new java.io.IOException("Cannot finalize theme archive.");
            android.media.MediaScannerConnection.scanFile(this, new String[]{destination.getAbsolutePath()}, null, null);
            String syncKey = "file_" + Integer.toHexString(destination.getAbsolutePath().hashCode());
            getSharedPreferences("qrierr_theme_sync", MODE_PRIVATE).edit()
                .putString(syncKey, destination.length() + ":" + destination.lastModified()).apply();
            pendingThemeExport.delete();
            pendingThemeExport = null;
            showMessage(isIndonesian() ? "Tema tersimpan di QRierr Documents/QRierrM/Themes." :
                "Theme saved to QRierr Documents/QRierrM/Themes.");
            if ("themes".equals(settingsSubpage)) showThemeOrganizer();
        } catch (Exception error) {
            android.util.Log.e("QRierrM", "Theme export failed.", error);
            showMessage("Theme save failed: " + error.getMessage());
        }
    }

    private void savePendingThemeToDocuments() {
        if (pendingThemeExport == null || !pendingThemeExport.isFile()) return;
        try {
            android.net.Uri tree = getDocumentsTreeUriForSelectedStorage();
            if (tree == null) throw new java.io.IOException("Choose the QRierr Documents folder first.");
            androidx.documentfile.provider.DocumentFile selectedRoot =
                androidx.documentfile.provider.DocumentFile.fromTreeUri(this, tree);
            if (selectedRoot == null || !selectedRoot.canWrite()) throw new java.io.IOException("Selected folder is not writable.");
            androidx.documentfile.provider.DocumentFile rootFolder = ensureQrierrDocumentsFolder(selectedRoot);
            androidx.documentfile.provider.DocumentFile appFolder = rootFolder.findFile("QRierrM");
            if (appFolder == null) appFolder = rootFolder.createDirectory("QRierrM");
            if (appFolder == null) throw new java.io.IOException("Cannot create QRierrM folder.");
            androidx.documentfile.provider.DocumentFile themes = appFolder.findFile("Themes");
            if (themes == null) themes = appFolder.createDirectory("Themes");
            if (themes == null) throw new java.io.IOException("Cannot create Themes folder.");
            String archiveName = pendingThemeExport.getName();
            String temporaryName = archiveName + ".tmp";
            String backupName = archiveName + ".previous";
            androidx.documentfile.provider.DocumentFile staleTemporary = themes.findFile(temporaryName);
            if (staleTemporary != null && !staleTemporary.delete()) {
                throw new java.io.IOException("Cannot clear an incomplete temporary theme archive.");
            }
            androidx.documentfile.provider.DocumentFile staleBackup = themes.findFile(backupName);
            if (staleBackup != null) {
                throw new java.io.IOException("A previous theme archive backup remains. Preserve it and resolve the backup before exporting again.");
            }
            androidx.documentfile.provider.DocumentFile temporary = themes.createFile("application/octet-stream", temporaryName);
            if (temporary == null) throw new java.io.IOException("Cannot create temporary theme archive.");
            boolean promoted = false;
            androidx.documentfile.provider.DocumentFile existing = themes.findFile(archiveName);
            if (existing != null && existing.isDirectory()) {
                temporary.delete();
                throw new java.io.IOException("An incompatible folder already uses the theme archive name.");
            }
            try {
                try (java.io.InputStream in = new java.io.FileInputStream(pendingThemeExport);
                     java.io.OutputStream out = getContentResolver().openOutputStream(temporary.getUri(), "w")) {
                    if (out == null) throw new java.io.IOException("Cannot write temporary theme archive.");
                    byte[] buffer = new byte[8192]; int count;
                    while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                    out.flush();
                }
                if (existing != null && !existing.renameTo(backupName)) {
                    throw new java.io.IOException("Cannot preserve the existing theme archive.");
                }
                if (!temporary.renameTo(archiveName)) {
                    if (existing != null) {
                        androidx.documentfile.provider.DocumentFile backup = themes.findFile(backupName);
                        if (backup == null || !backup.renameTo(archiveName)) {
                            throw new java.io.IOException("Theme export failed and the previous archive could not be restored.");
                        }
                    }
                    throw new java.io.IOException("Cannot finalize the new theme archive.");
                }
                promoted = true;
                androidx.documentfile.provider.DocumentFile backup = themes.findFile(backupName);
                if (backup != null) backup.delete();
            } finally {
                if (!promoted) {
                    androidx.documentfile.provider.DocumentFile leftover = themes.findFile(temporaryName);
                    if (leftover != null) leftover.delete();
                }
            }
            androidx.documentfile.provider.DocumentFile savedTheme = themes.findFile(archiveName);
            if (savedTheme != null) getSharedPreferences("qrierr_theme_sync", MODE_PRIVATE).edit()
                .putBoolean("uri_" + Integer.toHexString(savedTheme.getUri().toString().hashCode()), true).apply();
            pendingThemeExport.delete();
            pendingThemeExport = null;
            showMessage(isIndonesian() ? "Tema tersimpan di QRierr Documents/QRierrM/Themes." :
                "Theme saved to QRierr Documents/QRierrM/Themes.");
            if ("themes".equals(settingsSubpage)) showThemeOrganizer();
        } catch (Exception e) {
            showMessage("Theme export failed: " + e.getMessage());
        }
    }

    private void importThemeFromUri(android.net.Uri uri) {
        File temporary = new File(getCacheDir(), "incoming-theme.zip");
        try (java.io.InputStream in = getContentResolver().openInputStream(uri);
             java.io.FileOutputStream out = new java.io.FileOutputStream(temporary)) {
            if (in == null) throw new java.io.IOException("Cannot read selected archive.");
            byte[] buffer = new byte[8192]; int count; long total = 0;
            while ((count = in.read(buffer)) != -1) {
                total += count;
                if (total > 20L * 1024L * 1024L) throw new java.io.IOException("Theme archive exceeds 20 MB.");
                out.write(buffer, 0, count);
            }
        } catch (Exception e) {
            showMessage("Could not read theme archive: " + e.getMessage());
            return;
        }
        try {
            File rootThemes = new File(getFilesDir(), "themes");
            if (!rootThemes.exists() && !rootThemes.mkdirs()) throw new java.io.IOException("Cannot create theme storage.");
            File destination = new File(rootThemes, "Imported-" + System.currentTimeMillis());
            org.json.JSONObject manifest = ThemeArchive.importTheme(temporary, destination);
            getSharedPreferences("qrierr_theme_sync", MODE_PRIVATE).edit()
                .putBoolean("uri_" + Integer.toHexString(uri.toString().hashCode()), true).apply();
            selectedThemeDirectory = destination;
            selectedThemeName = manifest.optString("name", "Unnamed");
            selectedThemeBuiltIn = false;
            JSONObject importedSettings = manifest.optJSONObject("settings");
            boolean importedHomepack = importedSettings != null && importedSettings.optJSONObject("homepack") != null;
            String importedName = manifest.optString("name", "Unnamed");
            if (importedHomepack) {
                showThemeOrganizer();
                confirmApplyHomepack(destination, importedName);
            } else {
                applyThemeDirectory(destination);
                render();
                showThemeOrganizer();
                showMessage("Imported and applied theme: " + importedName);
            }
        } catch (Exception e) {
            showMessage("Theme import rejected: " + e.getMessage());
        } finally {
            temporary.delete();
        }
    }

    private boolean isDefaultHomeLauncher() {
        if (Build.VERSION.SDK_INT >= 29) {
            android.app.role.RoleManager roles = getSystemService(android.app.role.RoleManager.class);
            return roles != null && roles.isRoleHeld(android.app.role.RoleManager.ROLE_HOME);
        }
        android.content.Intent home = new android.content.Intent(android.content.Intent.ACTION_MAIN);
        home.addCategory(android.content.Intent.CATEGORY_HOME);
        ResolveInfo resolved = getPackageManager().resolveActivity(home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
        return resolved != null && resolved.activityInfo != null && getPackageName().equals(resolved.activityInfo.packageName);
    }
    private void promptSetDefaultLauncher() {
        new AnimatedAlertDialogBuilder()
            .setTitle(isIndonesian() ? "Jadikan launcher default?" : "Set as default launcher?")
            .setMessage(isIndonesian()
                ? "QRierrM dapat menjadi launcher utama saat tombol Home ditekan. Pilihan ini bisa diubah lagi di Pengaturan QRierrM."
                : "Set QRierrM as the Home launcher. You can change this choice later in QRierrM Settings.")
            .setNegativeButton(isIndonesian() ? "Nanti" : "Not now", (d, w) -> showSettings())
            .setPositiveButton(isIndonesian() ? "Atur default" : "Set default", (d, w) -> requestDefaultLauncher())
            .show();
    }
    private void openAndroidHomeSettings() {
        try {
            startActivity(new Intent("android.settings.HOME_SETTINGS"));
        } catch (Exception first) {
            try { startActivity(new Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS")); }
            catch (Exception second) {
                showMessage(isIndonesian() ? "Pengaturan aplikasi default tidak tersedia di perangkat ini." :
                    "Default-app settings are unavailable on this device.");
            }
        }
    }

    private void requestDefaultLauncher() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                android.app.role.RoleManager roles = getSystemService(android.app.role.RoleManager.class);
                if (roles != null && roles.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)) {
                    startActivityForResult(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), 4110);
                    return;
                }
            }
            startActivity(new Intent("android.settings.HOME_SETTINGS"));
        } catch (Exception e) {
            showMessage(isIndonesian() ? "Android tidak menyediakan layar pengaturan launcher default." :
                "Android did not provide the default launcher settings screen.");
        }
    }

    private boolean hasSharedStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) return android.os.Environment.isExternalStorageManager();
        if (Build.VERSION.SDK_INT == 29) return true; // Android 10 requires one persistent SAF grant for a custom root folder.
        if (Build.VERSION.SDK_INT >= 23)
            return checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
        return true;
    }

    private void requestSharedStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                Intent intent = new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    android.net.Uri.parse("package:" + getPackageName()));
                startActivityForResult(intent, 4120);
            } catch (Exception error) {
                try { startActivityForResult(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), 4120); }
                catch (Exception ignored) { showMessage("Allow QRierrM access to manage files in Android Settings."); }
            }
        } else if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 4121);
        }
    }

    private File getPrimaryQrierrDocumentsRoot() {
        return new File(android.os.Environment.getExternalStorageDirectory(), "QRierr Documents");
    }

    private File getSelectedQrierrDocumentsRoot() {
        String selected = getSharedPreferences("qrierr_launcher", MODE_PRIVATE)
            .getString("backup_storage", "internal");
        if ("sd".equals(selected)) {
            android.os.storage.StorageManager manager =
                (android.os.storage.StorageManager)getSystemService(STORAGE_SERVICE);
            if (manager != null) for (android.os.storage.StorageVolume volume : manager.getStorageVolumes()) {
                if (volume == null || !volume.isRemovable()
                        || !android.os.Environment.MEDIA_MOUNTED.equals(volume.getState())) continue;
                try {
                    File root = Build.VERSION.SDK_INT >= 30 ? volume.getDirectory() : null;
                    if (root == null) {
                        java.lang.reflect.Method getPath = volume.getClass().getMethod("getPath");
                        root = new File(String.valueOf(getPath.invoke(volume)));
                    }
                    if (root != null) return new File(root, "QRierr Documents");
                } catch (Exception ignored) { }
            }
            throw new IllegalStateException("The selected SD card is unavailable or not writable.");
        }
        return getPrimaryQrierrDocumentsRoot();
    }

    private File getSelectedBackupDirectory() {
        return new File(new File(getSelectedQrierrDocumentsRoot(), "QRierrM"), "Backup Settings");
    }

    private File getSelectedThemesDirectory() {
        return new File(new File(getSelectedQrierrDocumentsRoot(), "QRierrM"), "Themes");
    }

    private void ensureSharedStorageFolders() {
        if (!hasSharedStorageAccess() || Build.VERSION.SDK_INT == 29) return;
        try {
            File primary = getPrimaryQrierrDocumentsRoot();
            new File(new File(primary, "QRierrM"), "Backup Settings").mkdirs();
            new File(new File(primary, "QRierrM"), "Themes").mkdirs();
            android.os.storage.StorageManager manager =
                (android.os.storage.StorageManager)getSystemService(STORAGE_SERVICE);
            if (manager != null) for (android.os.storage.StorageVolume volume : manager.getStorageVolumes()) {
                if (volume == null || !volume.isRemovable()
                        || !android.os.Environment.MEDIA_MOUNTED.equals(volume.getState())) continue;
                try {
                    File root = Build.VERSION.SDK_INT >= 30 ? volume.getDirectory() : null;
                    if (root == null) {
                        java.lang.reflect.Method getPath = volume.getClass().getMethod("getPath");
                        root = new File(String.valueOf(getPath.invoke(volume)));
                    }
                    File documents = new File(root, "QRierr Documents");
                    new File(new File(documents, "QRierrM"), "Backup Settings").mkdirs();
                    new File(new File(documents, "QRierrM"), "Themes").mkdirs();
                } catch (Exception ignored) { }
            }
        } catch (Exception error) {
            android.util.Log.w("QRierrM", "Could not initialize shared storage folders.", error);
        }
    }

    private void startSettingsExport() {
        pendingSettingsBackup = true;
        if (!hasSharedStorageAccess()) {
            requestSharedStorageAccess();
            return;
        }
        ensureSharedStorageFolders();
        saveSettingsBackupToMediaStore();
    }

    private String selectedRemovableStorageUuid() {
        android.os.storage.StorageManager manager =
            (android.os.storage.StorageManager)getSystemService(STORAGE_SERVICE);
        if (manager != null) for (android.os.storage.StorageVolume volume : manager.getStorageVolumes()) {
            if (volume != null && volume.isRemovable() && volume.getUuid() != null
                    && android.os.Environment.MEDIA_MOUNTED.equals(volume.getState())) return volume.getUuid();
        }
        return null;
    }

    private String selectedMediaStoreVolumeName() {
        if (Build.VERSION.SDK_INT < 29) return null;
        String choice = getSharedPreferences("qrierr_launcher", MODE_PRIVATE)
            .getString("backup_storage", "internal");
        if (!"sd".equals(choice)) return android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY;
        java.util.Set<String> available = android.provider.MediaStore.getExternalVolumeNames(this);
        android.os.storage.StorageManager manager =
            (android.os.storage.StorageManager)getSystemService(STORAGE_SERVICE);
        if (manager != null) for (android.os.storage.StorageVolume volume : manager.getStorageVolumes()) {
            if (volume == null || !volume.isRemovable()
                    || !android.os.Environment.MEDIA_MOUNTED.equals(volume.getState())) continue;
            String candidate = volume.getUuid();
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    String mediaStoreName = volume.getMediaStoreVolumeName();
                    if (mediaStoreName != null) candidate = mediaStoreName;
                } catch (Exception ignored) { }
            }
            if (candidate != null) for (String availableName : available)
                if (availableName.equalsIgnoreCase(candidate)) return availableName;
        }
        return null;
    }

    private void saveSettingsBackupToMediaStore() {
        if (Build.VERSION.SDK_INT == 29) {
            if (getDocumentsTreeUriForSelectedStorage() != null) saveSettingsBackupToDocuments();
            else requestDocumentsRootForStorage("sd".equals(getSharedPreferences("qrierr_launcher", MODE_PRIVATE)
                .getString("backup_storage", "internal")) ? selectedRemovableStorageUuid() : null);
            return;
        }
        if (!hasSharedStorageAccess()) {
            pendingSettingsBackup = true;
            requestSharedStorageAccess();
            return;
        }
        File destination = null;
        File temporary = null;
        try {
            File directory = getSelectedBackupDirectory();
            if (!directory.exists() && !directory.mkdirs())
                throw new java.io.IOException("Cannot create QRierr Documents/QRierrM/Backup Settings.");
            String filename = SettingsBackupNaming.fileName(java.util.Calendar.getInstance());
            destination = new File(directory, filename);
            temporary = new File(directory, filename + ".tmp");
            if (temporary.exists() && !temporary.delete()) throw new java.io.IOException("Cannot clear incomplete backup.");
            writeSettingsBackup(temporary);
            if (destination.exists() && !destination.delete()) throw new java.io.IOException("Cannot replace previous backup.");
            if (!temporary.renameTo(destination)) throw new java.io.IOException("Cannot finalize settings backup.");
            android.media.MediaScannerConnection.scanFile(this, new String[]{destination.getAbsolutePath()}, null, null);
            pendingSettingsBackup = false;
            showMessage((isIndonesian() ? "Pengaturan tersimpan: " : "Settings saved: ") + destination.getAbsolutePath());
            if (showingSettings) showSettings();
        } catch (Exception error) {
            if (temporary != null && temporary.exists()) temporary.delete();
            pendingSettingsBackup = false;
            android.util.Log.e("QRierrM", "Settings backup export failed.", error);
            showMessage("Could not save settings: " + error.getMessage());
        }
    }

    private void saveSettingsBackupToDocuments() {
        try {
            android.net.Uri selectedTree = getDocumentsTreeUriForSelectedStorage();
            String savedTree = selectedTree == null ? null : selectedTree.toString();
            if (savedTree == null) throw new java.io.IOException("QRierr Documents folder has not been selected for this storage.");
            androidx.documentfile.provider.DocumentFile selectedRoot =
                androidx.documentfile.provider.DocumentFile.fromTreeUri(this, android.net.Uri.parse(savedTree));
            if (selectedRoot == null || !selectedRoot.canWrite()) throw new java.io.IOException("Selected storage folder is not writable.");
            androidx.documentfile.provider.DocumentFile rootDirectory = ensureQrierrDocumentsFolder(selectedRoot);
            androidx.documentfile.provider.DocumentFile appDirectory = ensureBackupDirectory(rootDirectory, "QRierrM");
            androidx.documentfile.provider.DocumentFile backupDirectory = ensureBackupDirectory(appDirectory, "Backup Settings");
            String filename = SettingsBackupNaming.fileName(java.util.Calendar.getInstance());
            String temporaryName = filename + ".tmp";
            String previousName = filename + ".previous";
            androidx.documentfile.provider.DocumentFile staleTemporary = backupDirectory.findFile(temporaryName);
            if (staleTemporary != null && !staleTemporary.delete())
                throw new java.io.IOException("Cannot clear an incomplete temporary backup.");
            androidx.documentfile.provider.DocumentFile stalePrevious = backupDirectory.findFile(previousName);
            if (stalePrevious != null)
                throw new java.io.IOException("A previous backup recovery file remains; preserve it before exporting again.");
            androidx.documentfile.provider.DocumentFile temporary =
                backupDirectory.createFile("application/json", temporaryName);
            if (temporary == null) throw new java.io.IOException("Cannot create temporary settings backup.");
            androidx.documentfile.provider.DocumentFile existing = backupDirectory.findFile(filename);
            if (existing != null && existing.isDirectory()) {
                temporary.delete();
                throw new java.io.IOException("A folder already uses the settings backup filename.");
            }
            boolean promoted = false;
            try {
                writeSettingsBackup(temporary.getUri());
                if (existing != null && !existing.renameTo(previousName))
                    throw new java.io.IOException("Cannot preserve the previous settings backup.");
                if (!temporary.renameTo(filename)) {
                    if (existing != null) {
                        androidx.documentfile.provider.DocumentFile backup = backupDirectory.findFile(previousName);
                        if (backup == null || !backup.renameTo(filename))
                            throw new java.io.IOException("Backup export failed and the previous backup could not be restored.");
                    }
                    throw new java.io.IOException("Cannot finalize the settings backup.");
                }
                promoted = true;
                androidx.documentfile.provider.DocumentFile backup = backupDirectory.findFile(previousName);
                if (backup != null) backup.delete();
            } finally {
                if (!promoted) {
                    androidx.documentfile.provider.DocumentFile leftover = backupDirectory.findFile(temporaryName);
                    if (leftover != null) leftover.delete();
                }
            }
            pendingSettingsBackup = false;
            showMessage((isIndonesian() ? "Backup pengaturan tersimpan: " : "Settings backup saved: ") + filename);
            if (showingSettings) showSettings();
        } catch (Exception e) {
            pendingSettingsBackup = false;
            showMessage("Could not save settings backup: " + e.getMessage());
        }
    }

    private androidx.documentfile.provider.DocumentFile ensureQrierrDocumentsFolder(
            androidx.documentfile.provider.DocumentFile selectedRoot) throws java.io.IOException {
        if (selectedRoot == null) throw new java.io.IOException("Storage root is unavailable.");
        if ("QRierr Documents".equalsIgnoreCase(selectedRoot.getName())) return selectedRoot;
        return ensureBackupDirectory(selectedRoot, "QRierr Documents");
    }

    private androidx.documentfile.provider.DocumentFile ensureBackupDirectory(
            androidx.documentfile.provider.DocumentFile parent, String name) throws java.io.IOException {
        androidx.documentfile.provider.DocumentFile directory = parent.findFile(name);
        if (directory == null) directory = parent.createDirectory(name);
        if (directory == null || !directory.isDirectory() || !directory.canWrite())
            throw new java.io.IOException("Cannot access backup folder: " + name);
        return directory;
    }

    private void attemptAutomaticSettingsRestore() {
        android.content.SharedPreferences marker = getSharedPreferences("qrierr_launcher", MODE_PRIVATE);
        if (marker.getBoolean("auto_settings_restore_checked", false)) return;
        if (!hasSharedStorageAccess()) return;
        String[] stores = {"qrierr_launcher", "qrierr_workspace", "qrierr_widgets",
            "qrierr_workspace_simple", "qrierr_workspace_complete", "qrierr_widgets_simple",
            "qrierr_widgets_complete", "qrierr_mode_simple", "qrierr_mode_complete",
            "qrierr_theme_icons_simple", "qrierr_theme_icons_complete"};
        boolean freshInstall = true;
        for (String store : stores) {
            if (!getSharedPreferences(store, MODE_PRIVATE).getAll().isEmpty()) {
                freshInstall = false;
                break;
            }
        }
        if (!freshInstall) {
            marker.edit().putBoolean("auto_settings_restore_checked", true).apply();
            return;
        }
        File directory = getSelectedBackupDirectory();
        File[] backups = directory.isDirectory() ? directory.listFiles((dir, name) ->
            name.endsWith(".qrierrm.settings") && new File(dir, name).isFile()) : null;
        if (backups == null || backups.length == 0) {
            marker.edit().putBoolean("auto_settings_restore_checked", true).apply();
            return;
        }
        java.util.Arrays.sort(backups, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        try {
            readSettingsBackup(android.net.Uri.fromFile(backups[0]));
            marker.edit().putBoolean("auto_settings_restore_checked", true).apply();
            android.util.Log.i("QRierrM", "Restored settings from the latest date-based external backup.");
        } catch (Exception error) {
            android.util.Log.e("QRierrM", "Automatic settings restore failed; manual Load remains available.", error);
            marker.edit().putBoolean("auto_settings_restore_checked", true).apply();
        }
    }

    private void startSettingsImport() {
        File directory = getSelectedBackupDirectory();
        File[] backups = directory.isDirectory() ? directory.listFiles((dir, name) ->
            name.endsWith(".qrierrm.settings") && new File(dir, name).isFile()) : null;
        if (backups != null && backups.length > 0) {
            java.util.Arrays.sort(backups, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            showSettingsBackupList(backups);
            return;
        }
        preserveSettingsOnNextResume = showingSettings || showingAppManager;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "application/octet-stream"});
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { startActivityForResult(intent, IMPORT_SETTINGS_REQUEST); }
        catch (Exception e) {
            showMessage(isIndonesian() ? "Pemilih file backup tidak tersedia." : "Settings backup picker is unavailable.");
        }
    }

    private void showSettingsBackupList(File[] backups) {
        int base = prefs.uiBackgroundColor();
        int ink = colorInt(prefs.uiFontColor(), prefs.isDark() ? Color.WHITE : Color.rgb(38, 33, 29));
        final AlertDialog[] listDialogRef = new AlertDialog[1];
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), dp(8), dp(12), dp(8));
        panel.setBackground(uiSurfaceDrawable(14));
        ScrollView scroll = new ScrollView(this);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        for (File backup : backups) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(9), dp(8), dp(9));
            row.setBackground(round(Color.argb(uiBackgroundAlpha(), Color.red(base), Color.green(base), Color.blue(base)), 12));
            LinearLayout text = new LinearLayout(this);
            text.setOrientation(LinearLayout.VERTICAL);
            TextView title = label(backup.getName().replace(".qrierrm.settings", ""), 13, true, ink);
            TextView date = label(android.text.format.DateFormat.format("dd MMM yyyy · HH:mm", backup.lastModified()).toString(), 10, false, ink);
            text.addView(title);
            text.addView(date);
            row.addView(text, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView remove = label("×", 22, true, Color.WHITE);
            remove.setGravity(Gravity.CENTER);
            remove.setBackground(round(Color.rgb(150, 55, 45), 9));
            row.addView(remove, new LinearLayout.LayoutParams(dp(40), dp(38)));
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            rowParams.bottomMargin = dp(6);
            rows.addView(row, rowParams);
            row.setOnClickListener(v -> new AnimatedAlertDialogBuilder()
                .setTitle(isIndonesian() ? "Muat pengaturan ini?" : "Load these settings?")
                .setMessage(backup.getName())
                .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
                .setPositiveButton(isIndonesian() ? "Muat" : "Load", (dialog, which) -> {
                    try {
                        readSettingsBackup(android.net.Uri.fromFile(backup));
                        if (listDialogRef[0] != null) listDialogRef[0].dismiss();
                        showSettings();
                        showMessage(isIndonesian() ? "Pengaturan berhasil dimuat." : "Settings loaded successfully.");
                    } catch (Exception error) {
                        showMessage((isIndonesian() ? "Gagal memuat pengaturan: " : "Could not load settings: ") + error.getMessage());
                    }
                }).show());
            remove.setOnClickListener(v -> new AnimatedAlertDialogBuilder()
                .setTitle(isIndonesian() ? "Hapus backup?" : "Delete backup?")
                .setMessage(backup.getName())
                .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
                .setPositiveButton(isIndonesian() ? "Hapus" : "Delete", (dialog, which) -> {
                    if (backup.delete()) {
                        row.animate().alpha(0f).setDuration(100).withEndAction(() -> rows.removeView(row)).start();
                    } else showMessage(isIndonesian() ? "Backup tidak dapat dihapus." : "Could not delete backup.");
                }).show());
        }
        scroll.addView(rows);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        listDialogRef[0] = new AnimatedAlertDialogBuilder()
            .setTitle(isIndonesian() ? "Muat Pengaturan" : "Load Settings")
            .setView(panel)
            .setNegativeButton(isIndonesian() ? "Tutup" : "Close", null)
            .setNeutralButton(isIndonesian() ? "Pilih file lain" : "Choose another file", (dialog, which) -> {
                preserveSettingsOnNextResume = showingSettings || showingAppManager;
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "application/octet-stream"});
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                try { startActivityForResult(intent, IMPORT_SETTINGS_REQUEST); }
                catch (Exception error) { showMessage(isIndonesian() ? "Pemilih file tidak tersedia." : "File picker unavailable."); }
            }).create();
        // Replace the platform's legacy alert surface before the first frame is drawn.
        // This prevents the old light dialog panel flashing behind the themed content.
        if (listDialogRef[0].getWindow() != null) {
            listDialogRef[0].getWindow().setBackgroundDrawable(uiSurfaceDrawable(16));
            listDialogRef[0].getWindow().setDimAmount(0.42f);
        }
        listDialogRef[0].show();
        if (listDialogRef[0].getWindow() != null) {
            listDialogRef[0].getWindow().setBackgroundDrawable(uiSurfaceDrawable(16));
            listDialogRef[0].getWindow().setLayout(
                Math.min(getResources().getDisplayMetrics().widthPixels - dp(32), dp(380)), -2);
        }
        int titleId = getResources().getIdentifier("alertTitle", "id", "android");
        TextView titleView = titleId == 0 ? null : listDialogRef[0].findViewById(titleId);
        if (titleView != null) titleView.setTextColor(colorInt(prefs.uiFontColor(), ink));
        for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
            android.widget.Button button = listDialogRef[0].getButton(which);
            if (button != null) button.setTextColor(uiColorInt());
        }
        applyAdaptiveWhiteSurfaceInk((View) listDialogRef[0].getWindow().getDecorView());
    }

    private JSONObject settingsSnapshot() throws org.json.JSONException {
        JSONObject rootObject = new JSONObject();
        for (String name : new String[]{"qrierr_launcher", "qrierr_workspace", "qrierr_widgets",
                "qrierr_workspace_simple", "qrierr_workspace_complete",
                "qrierr_widgets_simple", "qrierr_widgets_complete",
                "qrierr_mode_simple", "qrierr_mode_complete",
                "qrierr_theme_icons_simple", "qrierr_theme_icons_complete"}) {
            JSONObject values = new JSONObject();
            for (Map.Entry<String, ?> entry : getSharedPreferences(name, MODE_PRIVATE).getAll().entrySet()) {
                Object value = entry.getValue();
                if (value instanceof java.util.Set) {
                    JSONArray array = new JSONArray();
                    for (Object item : (java.util.Set<?>) value) array.put(String.valueOf(item));
                    values.put(entry.getKey(), array);
                } else values.put(entry.getKey(), value);
            }
            rootObject.put(name, values);
        }
        rootObject.put("format", "qrierrm-settings");
        rootObject.put("version", 1);
        return rootObject;
    }

    private void writeSettingsBackup(File file) throws Exception {
        byte[] data = settingsSnapshot().toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        try (java.io.FileOutputStream output = new java.io.FileOutputStream(file)) {
            output.write(data);
            output.flush();
            output.getFD().sync();
        }
    }

    private void writeSettingsBackup(android.net.Uri uri) throws Exception {
        byte[] data = settingsSnapshot().toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        try (java.io.OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
            if (output == null) throw new java.io.IOException("Cannot open settings destination.");
            output.write(data);
            output.flush();
        }
    }

    private void readSettingsBackup(android.net.Uri uri) throws Exception {
        StringBuilder json = new StringBuilder();
        try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) throw new java.io.IOException("Cannot open settings backup.");
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (json.length() + count > 2 * 1024 * 1024)
                    throw new java.io.IOException("Settings backup is too large.");
                json.append(new String(buffer, 0, count, java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        JSONObject document = new JSONObject(json.toString());
        if (!"qrierrm-settings".equals(document.optString("format")) || document.optInt("version") != 1)
            throw new java.io.IOException("Unsupported QRierrM settings backup.");
        String[] names = {"qrierr_launcher", "qrierr_workspace", "qrierr_widgets",
            "qrierr_workspace_simple", "qrierr_workspace_complete",
            "qrierr_widgets_simple", "qrierr_widgets_complete",
            "qrierr_mode_simple", "qrierr_mode_complete",
            "qrierr_theme_icons_simple", "qrierr_theme_icons_complete"};
        java.util.Map<String, JSONObject> validated = new java.util.LinkedHashMap<>();
        for (int nameIndex = 0; nameIndex < names.length; nameIndex++) {
            String name = names[nameIndex];
            JSONObject values = document.optJSONObject(name);
            if (values == null) {
                if (nameIndex < 3) throw new java.io.IOException("Backup is missing " + name + ".");
                values = new JSONObject();
            }
            java.util.Iterator<String> keys = values.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (key == null || key.trim().isEmpty() || key.length() > 180)
                    throw new java.io.IOException("Backup contains an invalid setting key.");
                Object value = values.get(key);
                if (value instanceof JSONArray) {
                    JSONArray array = (JSONArray) value;
                    if (array.length() > 10000) throw new java.io.IOException("Backup list is too large.");
                    for (int i = 0; i < array.length(); i++)
                        if (!(array.get(i) instanceof String)) throw new java.io.IOException("Backup list contains a non-text value.");
                } else if (!(value instanceof Boolean || value instanceof Integer || value instanceof Long
                        || value instanceof Number || value instanceof String || value == JSONObject.NULL)) {
                    throw new java.io.IOException("Backup contains an unsupported value type.");
                }
                if (value instanceof Number && (Double.isNaN(((Number) value).doubleValue())
                        || Double.isInfinite(((Number) value).doubleValue())))
                    throw new java.io.IOException("Backup contains a non-finite number.");
                if (value instanceof String && ((String) value).length() > 65536)
                    throw new java.io.IOException("Backup contains an oversized text value.");
            }
            validated.put(name, values);
        }
        for (String name : names) {
            JSONObject values = validated.get(name);
            android.content.SharedPreferences.Editor editor = getSharedPreferences(name, MODE_PRIVATE).edit().clear();
            java.util.Iterator<String> keys = values.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object value = values.get(key);
                if (value instanceof JSONArray) {
                    java.util.Set<String> set = new java.util.HashSet<>();
                    JSONArray array = (JSONArray) value;
                    for (int i = 0; i < array.length(); i++) set.add(array.getString(i));
                    editor.putStringSet(key, set);
                } else if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
                else if (value instanceof Integer) editor.putInt(key, (Integer) value);
                else if (value instanceof Long) editor.putLong(key, (Long) value);
                else if (value instanceof Number) editor.putFloat(key, ((Number) value).floatValue());
                else if (value instanceof String) editor.putString(key, (String) value);
                else if (value == JSONObject.NULL) editor.remove(key);
            }
            if (!editor.commit()) throw new java.io.IOException("Could not restore " + name + ".");
        }
    }

    private String dockPositionLabel(String position) {
        if ("left".equals(position)) return isIndonesian() ? "Kiri" : "Left";
        if ("right".equals(position)) return isIndonesian() ? "Kanan" : "Right";
        return isIndonesian() ? "Bawah" : "Bottom";
    }

    private void showDockSearchAppearance() { chooseUiBackgroundColorFromSettings(); }

    private void addSurfaceControls(LinearLayout panel, boolean dock, int ink, int[] colors, String[] names) {
        TextView title = label(dock ? "Dock" : "Search", 15, true, ink);
        title.setPadding(0, dp(10), 0, dp(4));
        panel.addView(title);
        View swatch = new View(this);
        int current = dock ? prefs.dockSurfaceColor() : prefs.searchSurfaceColor();
        swatch.setBackground(round(current, 10));
        panel.addView(swatch, new LinearLayout.LayoutParams(-1, dp(30)));
        TextView colorButton = label(isIndonesian() ? "Warna" : "Color", 13, true, ACCENT);
        panel.addView(colorButton);
        colorButton.setOnClickListener(v -> new AnimatedAlertDialogBuilder()
            .setTitle(isIndonesian() ? "Pilih warna" : "Choose color")
            .setItems(names, (dialog, which) -> {
                if (which == colors.length) {
                    EditText hex = new EditText(this);
                    hex.setSingleLine(true);
                    hex.setHint("#RRGGBB");
                    new AnimatedAlertDialogBuilder().setTitle(isIndonesian() ? "Warna HEX" : "HEX Color")
                        .setView(hex).setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
                        .setPositiveButton("Apply", (d, w) -> {
                            try {
                                int parsed = Color.parseColor(hex.getText().toString().trim());
                                if (dock) prefs.setDockSurfaceColor(parsed); else prefs.setSearchSurfaceColor(parsed);
                                swatch.setBackground(round(parsed, 10));
                            } catch (Exception error) {
                                showMessage(isIndonesian() ? "Kode warna tidak valid." : "Invalid color code.");
                            }
                        }).show();
                    return;
                }
                if (dock) prefs.setDockSurfaceColor(colors[which]); else prefs.setSearchSurfaceColor(colors[which]);
                swatch.setBackground(round(colors[which], 10));
            }).show());
        int opacity = dock ? prefs.dockSurfaceOpacity() : prefs.searchSurfaceOpacity();
        TextView opacityLabel = label((isIndonesian() ? "Transparansi: " : "Opacity: ") + opacity + "%", 13, false, ink);
        panel.addView(opacityLabel);
        SeekBar slider = new SeekBar(this);
        tintSeekBar(slider);
        slider.setMax(100);
        slider.setProgress(opacity);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                opacityLabel.setText((isIndonesian() ? "Transparansi: " : "Opacity: ") + value + "%");
                int color = dock ? prefs.dockSurfaceColor() : prefs.searchSurfaceColor();
                swatch.setBackground(round(Color.argb(value * 255 / 100, Color.red(color),
                    Color.green(color), Color.blue(color)), 10));
                if (dock) prefs.setDockSurfaceOpacity(value); else prefs.setSearchSurfaceOpacity(value);
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        panel.addView(slider);
    }

    private void showSimplePageTransitionPicker() {
        String[] labels = isIndonesian()
            ? new String[]{"Tanpa Animasi", "Zoom", "Fade", "Geser"}
            : new String[]{"None", "Zoom", "Fade", "Slide"};
        String[] values = new String[]{"none", "zoom", "fade", "slide"};
        int selected = java.util.Arrays.asList(values).indexOf(prefs.simplePageTransition());
        showLauncherChoicePanel(isIndonesian() ? "Transisi Halaman" : "Page Transition",
            labels, Math.max(0, selected), which -> {
                prefs.setSimplePageTransition(values[which]);
                showSettings();
            });
    }


    private void showSearchPositionPicker() {
        String[] labels = isIndonesian()
            ? new String[]{"Atas", "Bawah"} : new String[]{"Top", "Bottom"};
        String[] values = new String[]{"top", "bottom"};
        showLauncherChoicePanel(isIndonesian() ? "Posisi Pencarian" : "Search Position",
            labels, "bottom".equals(prefs.searchPosition()) ? 1 : 0, which -> {
                prefs.setSearchPosition(values[which]);
                showSettings();
            });
    }

    private void showAppControlsPositionPicker() {
        String[] labels = isIndonesian()
            ? new String[]{"Bawah", "Atas"}
            : new String[]{"Bottom", "Top"};
        String[] values = new String[]{"bottom", "top"};
        showLauncherChoicePanel(isIndonesian() ? "Posisi Kontrol Aplikasi" : "App Controls Position",
            labels, "top".equals(prefs.appControlsPosition()) ? 1 : 0, which -> {
                prefs.setAppControlsPosition(values[which]);
                showSettings();
            });
    }

    private void showDockPositionPicker() {
        String[] labels = isIndonesian()
            ? new String[]{"Bawah", "Kiri", "Kanan"}
            : new String[]{"Bottom", "Left", "Right"};
        String[] values = new String[]{"bottom", "left", "right"};
        showLauncherChoicePanel(isIndonesian() ? "Posisi Dock" : "Dock Position",
            labels, java.util.Arrays.asList(values).indexOf(prefs.dockPosition()), which -> {
                prefs.setDockPosition(values[which]);
                showSettings();
            });
    }

    private void showDefaultLauncherDialog() {
        boolean active = isDefaultHomeLauncher();
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(76, 55, 39);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(18), dp(20), dp(16));
        GradientDrawable panelBackground = (GradientDrawable) uiSurfaceDrawable(20);
        panelBackground.setStroke(uiOutlineStroke(), ACCENT);
        panel.setBackground(panelBackground);
        TextView title = label(isIndonesian() ? "Launcher Default" : "Default Launcher", 19, true, ACCENT);
        panel.addView(title);
        TextView status = label(active
            ? (isIndonesian() ? "QRierrM sedang menjadi aplikasi Home default." :
                "QRierrM is currently your default Home app.")
            : (isIndonesian() ? "QRierrM belum menjadi aplikasi Home default." :
                "QRierrM is not currently your default Home app."), 14, false, ink);
        status.setPadding(0, dp(12), 0, dp(16));
        panel.addView(status);
        TextView action = label(active
            ? (isIndonesian() ? "Buka Pengaturan Home Android" : "Open Android Home Settings")
            : (isIndonesian() ? "Jadikan QRierrM Launcher Default" : "Set QRierrM as Default Launcher"),
            14, true, Color.WHITE);
        action.setGravity(Gravity.CENTER);
        action.setPadding(dp(12), dp(12), dp(12), dp(12));
        action.setBackground(round(ACCENT, 12));
        panel.addView(action, new LinearLayout.LayoutParams(-1, -2));
        AlertDialog dialog = new AnimatedAlertDialogBuilder().setView(panel)
            .setNegativeButton(isIndonesian() ? "Tutup" : "Close", null).create();
        action.setOnClickListener(v -> {
            dialog.dismiss();
            if (active) openAndroidHomeSettings(); else requestDefaultLauncher();
        });
        dialog.show();
        dialog.setCanceledOnTouchOutside(true);
        animateDialogEntrance(dialog);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(round(prefs.uiBackgroundColor(), 18));
            dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - dp(36), dp(380)),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(ACCENT);
    }

    private void applySettingsAppearanceInPlace() {
        if (prefs == null || isFinishing()) return;
        try { ACCENT = Color.parseColor(prefs.uiColor()); }
        catch (Exception ignored) { ACCENT = Color.rgb(164, 116, 73); }
        boolean dark = prefs.isDark();
        int page = dark ? Color.rgb(22,20,18) : Color.rgb(246,243,239);
        getWindow().setStatusBarColor(page);
        getWindow().setNavigationBarColor(page);
        if (screenRoot != null) screenRoot.setBackgroundColor(page);
        if (root != null) root.setBackgroundColor(page);
        getWindow().getDecorView().setSystemUiVisibility(dark ? 0 :
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        settingsScrollY = settingsScrollView == null ? settingsScrollY : settingsScrollView.getScrollY();
        showSettings();
    }

    private void showWorkspaceGridSettings() {
        if (isWorkspaceLocked()) {
            showMessage(isIndonesian() ? "Buka kunci Home Screen sebelum mengubah grid." :
                "Unlock the Home Screen before changing its grid.");
            return;
        }
        int surfaceColor = prefs.uiBackgroundColor();
        int alpha = uiBackgroundAlpha();
        int panelColor = Color.argb(alpha, Color.red(surfaceColor), Color.green(surfaceColor), Color.blue(surfaceColor));
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(36, 32, 28);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(16), dp(18), dp(14));
        GradientDrawable panelBackground = round(panelColor, 18);
        panelBackground.setStroke(uiOutlineStroke(), ACCENT);
        panel.setBackground(panelBackground);
        TextView heading = label(isIndonesian() ? "Ukuran Grid Home Screen" : "Home Screen Grid Size", 18, true, ACCENT);
        panel.addView(heading);
        TextView hint = label(isIndonesian()
            ? "Atur jumlah kolom dan baris. Aplikasi akan disusun ulang agar tidak keluar dari grid."
            : "Choose the number of columns and rows. Apps will be rearranged to fit the grid.", 12, false, ink);
        hint.setPadding(0, dp(6), 0, dp(12));
        panel.addView(hint);
        LinearLayout pickers = new LinearLayout(this);
        pickers.setGravity(Gravity.CENTER);
        NumberPicker columns = new NumberPicker(this);
        columns.setMinValue(2); columns.setMaxValue(20); columns.setValue(workspaceGridColumns());
        NumberPicker rows = new NumberPicker(this);
        rows.setMinValue(2); rows.setMaxValue(20); rows.setValue(workspaceGridRows());
        TextView multiply = label("×", 22, true, ACCENT);
        multiply.setGravity(Gravity.CENTER);
        pickers.addView(columns, new LinearLayout.LayoutParams(dp(92), dp(132)));
        pickers.addView(multiply, new LinearLayout.LayoutParams(dp(34), dp(132)));
        pickers.addView(rows, new LinearLayout.LayoutParams(dp(92), dp(132)));
        panel.addView(pickers);
        TextView spacingLabel = label(isIndonesian() ? "Jarak ikon default" : "Default icon spacing", 12, true, ink);
        spacingLabel.setPadding(0, dp(4), 0, 0);
        panel.addView(spacingLabel);
        NumberPicker spacing = new NumberPicker(this);
        spacing.setMinValue(0); spacing.setMaxValue(16); spacing.setValue(workspaceGridSpacing());
        panel.addView(spacing, new LinearLayout.LayoutParams(dp(92), dp(112)));
        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        TextView cancel = label(isIndonesian() ? "Batal" : "Cancel", 13, true, ink);
        cancel.setPadding(dp(16), dp(10), dp(16), dp(10));
        TextView save = label(isIndonesian() ? "Terapkan" : "Apply", 13, true, Color.WHITE);
        save.setGravity(Gravity.CENTER);
        save.setPadding(dp(18), dp(10), dp(18), dp(10));
        save.setBackground(round(ACCENT, 10));
        buttons.addView(cancel);
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(-2, -2);
        saveParams.leftMargin = dp(8);
        buttons.addView(save, saveParams);
        LinearLayout.LayoutParams buttonsParams = new LinearLayout.LayoutParams(-1, -2);
        buttonsParams.topMargin = dp(10);
        panel.addView(buttons, buttonsParams);
        AlertDialog dialog = new AnimatedAlertDialogBuilder().setView(panel).create();
        cancel.setOnClickListener(v -> dialog.dismiss());
        save.setOnClickListener(v -> {
            int cols = columns.getValue();
            int rowCount = rows.getValue();
            java.util.List<String> order = orderedHomePackages();
            android.content.SharedPreferences workspace = workspacePreferences();
            android.content.SharedPreferences.Editor edit = workspace.edit()
                .putInt("grid_columns", cols).putInt("grid_rows", rowCount)
                .putInt("grid_spacing", spacing.getValue());
            int page = 0;
            int slot = 0;
            for (String packageName : order) {
                int pageColumns = Math.max(2, Math.min(20, workspace.getInt("grid_columns_" + page, cols)));
                int pageRows = Math.max(2, Math.min(20, workspace.getInt("grid_rows_" + page, rowCount)));
                int capacity = pageColumns * pageRows;
                if (slot >= capacity) {
                    page++;
                    slot = 0;
                    pageColumns = Math.max(2, Math.min(20, workspace.getInt("grid_columns_" + page, cols)));
                    pageRows = Math.max(2, Math.min(20, workspace.getInt("grid_rows_" + page, rowCount)));
                    capacity = pageColumns * pageRows;
                }
                if (page >= WorkspaceLayout.MAX_PAGES) {
                    showMessage(isIndonesian() ? "Terlalu banyak aplikasi untuk 25 halaman." :
                        "Too many apps to fit within 25 pages.");
                    return;
                }
                edit.putInt("home_page_" + packageName, page).putInt("home_slot_" + packageName, slot++);
            }
            int pages = Math.max(1, page + (slot > 0 ? 1 : 0));
            edit.putInt("home_page_count", Math.min(WorkspaceLayout.MAX_PAGES, pages))
                .putInt("home_current_page", 0).putInt("home_default_page", 0);
            if (!edit.commit()) {
                showMessage(isIndonesian() ? "Ukuran grid gagal disimpan." : "Grid size could not be saved.");
                return;
            }
            dialog.dismiss();
            settingsScrollY = settingsScrollView == null ? 0 : settingsScrollView.getScrollY();
            showSettings();
        });
        dialog.setOnShowListener(d -> {
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - dp(36), dp(360)),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            }
        });
        dialog.show();
        enableOutsideTapDismiss(dialog);
        animateDialogEntrance(dialog);
    }

    private void showSettings() {
        boolean keepWallpaperManagerPage = wallpaperManagerReturnProtected
            && showingSettings && "wallpaper".equals(settingsSubpage);
        if (!keepWallpaperManagerPage) {
            if (wallpaperManagerProtectionRelease != null)
                gestureHandler.removeCallbacks(wallpaperManagerProtectionRelease);
            wallpaperManagerProtectionRelease = null;
            wallpaperManagerReturnProtected = false;
            wallpaperPickerFromSettings = false;
        } else {
            wallpaperPickerFromSettings = true;
        }
        preserveSettingsOnNextResume = false;
        try { ACCENT = Color.parseColor(prefs.uiColor()); } catch (Exception ignored) { ACCENT = Color.rgb(164, 116, 73); }
        if (prefs.isSettingsLockEnabled() && !settingsAuthenticated) {
            requestDeviceCredential(4118, isIndonesian() ? "Buka Pengaturan QRierrM" : "Unlock QRierrM Settings");
            return;
        }
        final int restoreSettingsScrollY = settingsScrollView != null
            ? settingsScrollView.getScrollY() : settingsScrollY;
        if (!keepWallpaperManagerPage) settingsSubpage = "";
        customBorderStatusView = null;
        boolean dark = prefs.isDark();
        background = prefs.uiBackgroundColor();
        foreground = dark ? Color.WHITE : Color.rgb(35,31,27);
        int page = prefs.uiBackgroundColor();
        int surface = page;
        int ink = dark ? Color.WHITE : Color.rgb(38,33,29);
        int muted = dark ? Color.rgb(210,198,186) : Color.rgb(92,82,72);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(20), dp(18), dp(12));
        root.setBackgroundColor(page);
        showingSettings = true;
        showingAppManager = false;
        attachSettingsPage(page);
        // Update system bars only after the replacement Settings surface is attached;
        // changing them before the new opaque page is on screen exposed a one-frame flash.
        getWindow().setStatusBarColor(page);
        getWindow().setNavigationBarColor(page);
        getWindow().getDecorView().setSystemUiVisibility(dark ? 0 :
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = label("‹", 34, false, ink);
        back.setGravity(Gravity.CENTER);
        header.addView(back, new LinearLayout.LayoutParams(dp(42), dp(48)));
        back.setOnClickListener(v -> {
            settingsAuthenticated = false;
            render();
        });
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = label(isIndonesian() ? "Pengaturan" : "Settings", 23, true, ink);
        titles.addView(title);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, -2, 1f);
        titleLp.leftMargin = dp(8);
        header.addView(titles, titleLp);
        root.addView(header);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setSmoothScrollingEnabled(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        settingsScrollView = scroll;
        scroll.getViewTreeObserver().addOnScrollChangedListener(() -> settingsScrollY = scroll.getScrollY());
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(14), 0, dp(12));
        addSettingsRow(content, "文", "Language", languageDisplayName(),
            surface, ink, muted, () -> chooseLanguageFromSettings());
        addSettingsSection(content, isIndonesian() ? "PERSONALISASI" : "PERSONALIZATION", surface, ink, muted);
        addModeSelector(content, surface, ink, muted);
        addSettingsRow(content, "▤", isIndonesian() ? "Posisi Dock" : "Dock Position",
            dockPositionLabel(prefs.dockPosition()), surface, ink, muted, () -> showDockPositionPicker());
        addSettingsRow(content, "⌕", isIndonesian() ? "Posisi Pencarian" : "Search Position",
            "bottom".equals(prefs.searchPosition())
                ? (isIndonesian() ? "Bawah" : "Bottom") : (isIndonesian() ? "Atas" : "Top"),
            surface, ink, muted, () -> showSearchPositionPicker());
        addSettingsRow(content, "☷", isIndonesian() ? "Posisi Kontrol Aplikasi" : "App Controls Position",
            "top".equals(prefs.appControlsPosition())
                ? (isIndonesian() ? "Atas" : "Top") : (isIndonesian() ? "Bawah" : "Bottom"),
            surface, ink, muted, () -> showAppControlsPositionPicker());
        {
            String transition = prefs.simplePageTransition();
            String transitionLabel = "fade".equals(transition) ? "Fade"
                : "zoom".equals(transition) ? "Zoom"
                : "none".equals(transition) ? (isIndonesian() ? "Tanpa Animasi" : "None")
                : (isIndonesian() ? "Geser" : "Slide");
            addSettingsRow(content, "⇆", isIndonesian() ? "Transisi Halaman" : "Page Transition",
                transitionLabel, surface, ink, muted, () -> showSimplePageTransitionPicker());
        }

        addSettingsRow(content, "⌂", isIndonesian() ? "Launcher default" : "Default Launcher",
            isDefaultHomeLauncher()
                ? (isIndonesian() ? "Aktif sebagai Home default" : "Currently active as default Home")
                : (isIndonesian() ? "Belum menjadi Home default" : "Not currently the default Home app"),
            surface, ink, muted, () -> showDefaultLauncherDialog());
        LinearLayout appearanceMode = new LinearLayout(this);
        appearanceMode.setOrientation(LinearLayout.HORIZONTAL);
        appearanceMode.setPadding(dp(5), dp(5), dp(5), dp(5));
        appearanceMode.setBackground(round(surface, 15));
        int selectedAppearance = prefs.appearanceMode();
        TextView darkMode = label("Dark Mode", 12, true,
            selectedAppearance == LauncherPrefs.APPEARANCE_DARK ? Color.WHITE : muted);
        TextView lightMode = label("Light Mode", 12, true,
            selectedAppearance == LauncherPrefs.APPEARANCE_LIGHT ? Color.WHITE : muted);
        TextView adaptiveMode = label("Adaptive", 12, true,
            selectedAppearance == LauncherPrefs.APPEARANCE_ADAPTIVE ? Color.WHITE : muted);
        boolean adaptiveWithoutWallpaper = prefs.isAdaptive()
            && prefs.wallpaperUri() == null
            && prefs.landscapeWallpaperUri() == null
            && prefs.wallpaperSolidColor() == Color.TRANSPARENT;
        TextView[] appearanceChoices = {darkMode, lightMode, adaptiveMode};
        for (int i = 0; i < appearanceChoices.length; i++) {
            final int mode = i;
            TextView choice = appearanceChoices[i];
            choice.setGravity(Gravity.CENTER);
            choice.setSingleLine(true);
            boolean selected = selectedAppearance == mode;
            int selectedSurface = adaptiveWithoutWallpaper ? Color.WHITE : ACCENT;
            int selectedInk = adaptiveWithoutWallpaper ? prefs.uiBackgroundColor() : Color.WHITE;
            choice.setTextColor(selected ? selectedInk : (adaptiveWithoutWallpaper ? Color.WHITE : muted));
            choice.setBackground(round(selected ? selectedSurface : Color.TRANSPARENT, 10));
            LinearLayout.LayoutParams choiceParams = new LinearLayout.LayoutParams(0, dp(42), 1f);
            if (i > 0) choiceParams.leftMargin = dp(3);
            appearanceMode.addView(choice, choiceParams);
            choice.setOnClickListener(v -> {
                if (prefs.appearanceMode() != mode) {
                    prefs.setAppearanceMode(mode);
                    applySettingsAppearanceInPlace();
                }
            });
        }
        LinearLayout.LayoutParams appearanceParams = new LinearLayout.LayoutParams(-1, -2);
        appearanceParams.bottomMargin = dp(8);
        content.addView(appearanceMode, appearanceParams);
        addSettingsRow(content, "▦", isIndonesian() ? "Grid Layar Home" : "Home Screen Grid",
            workspaceGridColumns() + " × " + workspaceGridRows(), surface, ink, muted,
            () -> showWorkspaceGridSettings());
        if (LauncherPrefs.COMPLETE.equals(prefs.mode())) {
            addSettingsRow(content, "▤", isIndonesian() ? "Pengelola Halaman Home" : "Home Page Manager",
                String.valueOf(workspacePageCountIncludingWidgets()) + (isIndonesian() ? " halaman" : " pages"),
                surface, ink, muted, () -> showWorkspacePageManager());
                addSettingsRow(content, "⇆", isIndonesian() ? "Transisi Halaman Home" : "Home Page Transition",
                workspacePreferences().getString("page_transition", "none"),
                surface, ink, muted, () -> showWorkspacePageTransitionPicker());
            addSettingsRow(content, "∞", isIndonesian() ? "Scroll Halaman Tanpa Batas" : "Infinite Page Scrolling",
                workspacePreferences().getBoolean("infinite_scroll", false)
                    ? (isIndonesian() ? "Aktif" : "On") : (isIndonesian() ? "Nonaktif" : "Off"),
                surface, ink, muted, () -> {
                    android.content.SharedPreferences store = workspacePreferences();
                    store.edit().putBoolean("infinite_scroll", !store.getBoolean("infinite_scroll", false)).commit();
                    showSettings();
                });
            addSettingsRow(content, "●", isIndonesian() ? "Indikator Halaman" : "Page Indicator",
                workspacePreferences().getBoolean("show_page_indicator", true)
                    ? (isIndonesian() ? "Tampil" : "Visible") : (isIndonesian() ? "Tersembunyi" : "Hidden"),
                surface, ink, muted, () -> {
                    android.content.SharedPreferences store = workspacePreferences();
                    store.edit().putBoolean("show_page_indicator", !store.getBoolean("show_page_indicator", true)).commit();
                    showSettings();
                });
            addSettingsRow(content, "🔒", isIndonesian() ? "Kunci Home Screen" : "Lock Home Screen",
                isWorkspaceLocked() ? (isIndonesian() ? "Terkunci" : "Locked")
                    : (isIndonesian() ? "Tidak terkunci" : "Unlocked"),
                surface, ink, muted, () -> toggleWorkspaceLock());
        }
        addSettingsRow(content, "▧", isIndonesian() ? "Pengelola Wallpaper" : "Wallpaper Manager",
            "", surface, ink, muted, () -> showWallpaperSettings());
        addSettingsRow(content, "✦", "Icon Manager", "",
            surface, ink, muted, () -> showCustomIconsScreen());
        addSettingsRow(content, "▣", "Theme Manager", "",
            surface, ink, muted, () -> showThemeOrganizer());
        addSettingsSection(content, isIndonesian() ? "UKURAN & GAYA IKON" : "ICON SIZE & STYLE", surface, ink, muted);
        LinearLayout appearancePreviews = new LinearLayout(this);
        appearancePreviews.setGravity(Gravity.CENTER_VERTICAL);
        appearancePreviews.setPadding(dp(8), dp(6), dp(8), dp(8));
        ResolveInfo previewApp = apps.isEmpty() ? null : apps.get(0);
        LinearLayout appPreviewColumn = new LinearLayout(this);
        appPreviewColumn.setOrientation(LinearLayout.VERTICAL);
        appPreviewColumn.setGravity(Gravity.CENTER);
        FrameLayout appPreviewFrame = new FrameLayout(this);
        ImageView previewIcon = new ImageView(this);
        final int[] previewSize = {Math.min(72, prefs.iconSizeDp())};
        if (previewApp != null) configureAppIcon(previewIcon, previewApp, previewSize[0]);
        appPreviewFrame.addView(previewIcon, new FrameLayout.LayoutParams(dp(previewSize[0]), dp(previewSize[0]), Gravity.CENTER));
        appPreviewColumn.addView(appPreviewFrame, new LinearLayout.LayoutParams(dp(82), dp(82)));
        TextView appPreviewLabel = label("Icon", 11, true, ink);
        appPreviewLabel.setGravity(Gravity.CENTER);
        appPreviewColumn.addView(appPreviewLabel);
        appearancePreviews.addView(appPreviewColumn, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout groupPreviewColumn = new LinearLayout(this);
        groupPreviewColumn.setOrientation(LinearLayout.VERTICAL);
        groupPreviewColumn.setGravity(Gravity.CENTER);
        boolean previewStackStyle = modeContentPreferences().getBoolean("group_stack_style", false);
        FrameLayout groupPreview = new FrameLayout(this);
        GradientDrawable groupPreviewBackground = (GradientDrawable) uiSurfaceDrawable(12);
        groupPreviewBackground.setStroke(uiOutlineStroke(), ACCENT);
        groupPreview.setBackground(groupPreviewBackground);
        populateGroupStylePreview(groupPreview, previewStackStyle, ink);
        groupPreviewColumn.addView(groupPreview, new LinearLayout.LayoutParams(dp(82), dp(82)));
        TextView groupPreviewLabel = label(previewStackStyle ? "Stack" : "Grid", 11, true, ink);
        groupPreviewLabel.setGravity(Gravity.CENTER);
        groupPreviewColumn.addView(groupPreviewLabel);
        appearancePreviews.addView(groupPreviewColumn, new LinearLayout.LayoutParams(0, -2, 1f));
        content.addView(appearancePreviews);
        TextView iconSizeLabel = label((isIndonesian() ? "Ukuran ikon " : "Icon Size ") + prefs.iconSizeDp() + " dp", 13, true, ink);
        iconSizeLabel.setPadding(dp(4), dp(8), dp(4), 0);
        content.addView(iconSizeLabel);
        SeekBar iconSizeControl = new SeekBar(this);
        tintSeekBar(iconSizeControl);
        iconSizeControl.setMax(72);
        iconSizeControl.setProgress(prefs.iconSizeDp() - 24);
        iconSizeControl.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                iconSizeLabel.setText((isIndonesian() ? "Ukuran ikon " : "Icon Size ") + (value + 24) + " dp");
                previewSize[0] = Math.min(72, value + 24);
                if (previewApp != null) configureAppIcon(previewIcon, previewApp, previewSize[0]);
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {
                prefs.setIconSizeDp(bar.getProgress() + 24);
                refreshIconSizesInAttachedWorkspace();
            }
        });
        addSeekBarStepperControls(content, iconSizeControl, 2, value -> {
            prefs.setIconSizeDp(value + 24);
            refreshIconSizesInAttachedWorkspace();
        });
        final TextView[] iconShapeSummary = new TextView[1];
        iconShapeSummary[0] = addSettingsRow(content, "◇", isIndonesian() ? "Bentuk ikon" : "Icon Shape",
            new String[]{"Rounded", "Circle", "Square"}[prefs.iconShape()], surface, ink, muted, () -> {
                prefs.setIconShape((prefs.iconShape() + 1) % 3);
                if (iconShapeSummary[0] != null)
                    iconShapeSummary[0].setText(new String[]{"Rounded", "Circle", "Square"}[prefs.iconShape()]);
                if (previewApp != null) configureAppIcon(previewIcon, previewApp, previewSize[0]);
                refreshIconDecorationInAttachedWorkspace();
            });
        addSettingsSwitchRow(content, "◌", "Icon Border",
            prefs.iconBorderEnabled(), surface, ink, muted, enabled -> {
                prefs.setIconBorderEnabled(enabled);
                refreshIconDecorationInAttachedWorkspace();
            });
        boolean groupStackEnabled = modeContentPreferences().getBoolean("group_stack_style", false);
        final boolean[] stackStyle = {groupStackEnabled};
        final TextView[] stackSummary = new TextView[1];
        stackSummary[0] = addSettingsRow(content, "▣", "Group Stack Style",
            groupStackEnabled ? "Stack" : "Grid", surface, ink, muted, () -> {
                stackStyle[0] = !stackStyle[0];
                modeContentPreferences().edit().putBoolean("group_stack_style", stackStyle[0]).apply();
                if (stackSummary[0] != null) stackSummary[0].setText(stackStyle[0] ? "Stack" : "Grid");
                populateGroupStylePreview(groupPreview, stackStyle[0], ink);
                groupPreviewLabel.setText(stackStyle[0] ? "Stack" : "Grid");
            });

        addSettingsSection(content, "UI COLORS", surface, ink, muted);
        int accentPreview;
        try { accentPreview = Color.parseColor(prefs.uiColor()); }
        catch (Exception ignored) { accentPreview = ACCENT; }
        addSettingsSwitchRow(content, "▣", "UI Outline",
            prefs.uiOutlineEnabled(), surface, ink, muted, enabled -> {
                prefs.setUiOutlineEnabled(enabled);
                refreshAllBuiltInClockWidgets();
                if (settingsScrollView != null) settingsScrollView.invalidate();
            });
        TextView uiOutlineThicknessLabel = label(
            (isIndonesian() ? "Ketebalan Outline UI: " : "UI Outline Thickness: ")
                + String.format(Locale.ROOT, "%.1f", prefs.uiOutlineThicknessDp()) + " dp", 13, true, ink);
        uiOutlineThicknessLabel.setPadding(dp(4), dp(8), dp(4), 0);
        content.addView(uiOutlineThicknessLabel);
        SeekBar uiOutlineThickness = new SeekBar(this);
        tintSeekBar(uiOutlineThickness);
        uiOutlineThickness.setMax(12);
        uiOutlineThickness.setProgress(Math.round((prefs.uiOutlineThicknessDp() - 1f) * 2f));
        uiOutlineThickness.setEnabled(prefs.uiOutlineEnabled());
        uiOutlineThickness.setAlpha(prefs.uiOutlineEnabled() ? 1f : 0.45f);
        uiOutlineThickness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                float thickness = 1f + value * 0.5f;
                uiOutlineThicknessLabel.setText((isIndonesian() ? "Ketebalan Outline UI: " : "UI Outline Thickness: ")
                    + String.format(Locale.ROOT, "%.1f", thickness) + " dp");
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {
                prefs.setUiOutlineThicknessDp(1f + bar.getProgress() * 0.5f);
                refreshAllBuiltInClockWidgets();
            }
        });
        addSeekBarStepperControls(content, uiOutlineThickness, 1, value -> {
            prefs.setUiOutlineThicknessDp(1f + value * 0.5f);
            refreshAllBuiltInClockWidgets();
        });
        final TextView[] cornerShapeSummary = new TextView[1];
        cornerShapeSummary[0] = addSettingsRow(content, "▱",
            isIndonesian() ? "Bentuk sudut UI" : "UI Corner Shape",
            prefs.uiCornerShape() == 0 ? "Rounded" : "Square", surface, ink, muted, () -> {
                prefs.setUiCornerShape(prefs.uiCornerShape() == 0 ? 1 : 0);
                if (cornerShapeSummary[0] != null)
                    cornerShapeSummary[0].setText(prefs.uiCornerShape() == 0 ? "Rounded" : "Square");
                refreshAllBuiltInClockWidgets();
                if (settingsScrollView != null) settingsScrollView.invalidate();
            });
        addSettingsColorRow(content, "✎", "UI Color", prefs.uiColor(), accentPreview,
            surface, ink, muted, () -> chooseUiColorFromSettings());
        addSettingsColorRow(content, "▧", "UI Background Color",
            String.format(Locale.ROOT, "#%06X", 0xFFFFFF & prefs.uiBackgroundColor()),
            prefs.uiBackgroundColor(), surface, ink, muted, () -> chooseUiBackgroundColorFromSettings());
        TextView uiTransparencyLabel = label(
            (isIndonesian() ? "Transparansi UI: " : "UI Transparency: ")
                + prefs.uiBackgroundOpacity() + "%", 13, true, ink);
        uiTransparencyLabel.setPadding(dp(4), dp(8), dp(4), 0);
        content.addView(uiTransparencyLabel);
        SeekBar uiTransparency = new SeekBar(this);
        tintSeekBar(uiTransparency);
        uiTransparency.setMax(100);
        uiTransparency.setProgress(prefs.uiBackgroundOpacity());
        uiTransparency.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                uiTransparencyLabel.setText((isIndonesian() ? "Transparansi UI: " : "UI Transparency: ")
                    + value + "%");
                if (fromUser) {
                    prefs.setUiBackgroundOpacity(value);
                    applyUiSurfaceOpacity(root);
                }
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {
                prefs.setUiBackgroundOpacity(bar.getProgress());
                refreshAllBuiltInClockWidgets();
            }
        });
        addSeekBarStepperControls(content, uiTransparency, 2, value -> {
            prefs.setUiBackgroundOpacity(value);
            uiTransparencyLabel.setText((isIndonesian() ? "Transparansi UI: " : "UI Transparency: ")
                + value + "%");
            applyUiSurfaceOpacity(root);
            refreshAllBuiltInClockWidgets();
        });
        addSettingsRow(content, "◌", isIndonesian() ? "Animasi Popup UI" : "UI Popup Animation",
            prefs.popupAnimation().equals("none") ? "None"
                : prefs.popupAnimation().equals("fade") ? "Fade"
                : prefs.popupAnimation().equals("slide") ? "Slide" : "Zoom",
            surface, ink, muted, () -> {
                String[] labels = isIndonesian()
                    ? new String[]{"Tanpa Animasi", "Zoom", "Fade", "Slide"}
                    : new String[]{"None", "Zoom", "Fade", "Slide"};
                String[] values = new String[]{"none", "zoom", "fade", "slide"};
                int selected = java.util.Arrays.asList(values).indexOf(prefs.popupAnimation());
                showLauncherChoicePanel(isIndonesian() ? "Animasi Popup UI" : "UI Popup Animation",
                    labels, Math.max(0, selected), which -> {
                        prefs.setPopupAnimation(values[which]);
                        showSettings();
                    });
            });
        addSettingsFileActionRow(content, "Aa", isIndonesian() ? "Font Launcher" : "Launcher Font",
            prefs.customFontPath() == null ? (isIndonesian() ? "Font Bawaan" : "Default Font")
                : (isIndonesian() ? "Font Kustom Aktif" : "Custom Font Active"),
            isIndonesian() ? "Buka" : "Open", isIndonesian() ? "Hapus" : "Clear",
            surface, ink, () -> openLauncherFontPicker(), () -> {
                String oldFont = prefs.customFontPath();
                prefs.setCustomFontPath(null);
                customLauncherTypeface = null;
                refreshAllBuiltInClockWidgets();
                if (oldFont != null) {
                    File old = new File(oldFont);
                    if (old.getParentFile() != null && old.getParentFile().getName().equals("Fonts")) old.delete();
                }
                showSettings();
            });
        addSettingsColorRow(content, "Aa", "UI Font Color", prefs.uiFontColor(),
            colorInt(prefs.uiFontColor(), foreground), surface, ink, muted,
            () -> chooseUiFontColorFromSettings());
        customBorderStatusView = addSettingsFileActionRow(content, "▧",
            isIndonesian() ? "Border Kustom" : "Custom Border",
            prefs.iconBorderImageUri() == null ? (isIndonesian() ? "Belum ada" : "Not set")
                : (isIndonesian() ? "PNG terpasang" : "PNG applied"),
            isIndonesian() ? "Buka" : "Open", isIndonesian() ? "Hapus" : "Clear",
            surface, ink, () -> openBorderImagePicker(), () -> {
                prefs.setIconBorderImageUri(null);
                cachedBorderUri = null;
                cachedBorderBitmap = null;
                refreshIconSizesInAttachedWorkspace();
                if (customBorderStatusView != null)
                    customBorderStatusView.setText(isIndonesian() ? "Belum ada" : "Not set");
            });
        addSettingsSection(content, isIndonesian() ? "APLIKASI & KEAMANAN" : "APPS & SECURITY", surface, ink, muted);
        addSettingsRow(content, "◷", isIndonesian() ? "Akses penggunaan aplikasi" : "App Usage Access",
            hasUsageStatsAccess() ? (isIndonesian() ? "Aktif — sort memakai data sistem" : "Enabled — sorting uses system data")
                : (isIndonesian() ? "Opsional — untuk sort akurat" : "Optional — for accurate recent sorting"),
            surface, ink, muted, () -> requestUsageStatsAccess());
        addSettingsRow(content, "▤", isIndonesian() ? "Manajer aplikasi" : "App Manager", "", surface, ink, muted, () -> showAppManager());
        addSettingsRow(content, "🔐", isIndonesian() ? "Metode keamanan perangkat" : "Device Security Method",
            isIndonesian() ? "PIN • Sandi • Pola • Sidik jari" : "PIN • Password • Pattern • Fingerprint",
            surface, ink, muted, () -> openDeviceSecuritySettings());
        addSettingsSwitchRow(content, "🔐", isIndonesian() ? "Kunci menu Pengaturan" : "Lock Settings Menu",
            prefs.isSettingsLockEnabled(), surface, ink, muted, enabled -> {
                if (enabled && !hasSecureDeviceCredential()) {
                    prefs.setSettingsLockEnabled(false);
                    settingsAuthenticated = false;
                    showSettings();
                    showMessage(isIndonesian()
                        ? "Atur PIN, pola, atau sandi perangkat terlebih dahulu."
                        : "Set a device PIN, pattern or password first.");
                    return;
                }
                prefs.setSettingsLockEnabled(enabled);
                settingsAuthenticated = enabled;
            });
        addSettingsRow(content, "Ⅱ", "Freezer", "", surface, ink, muted, () -> showFreezerLimits());
        addSettingsSection(content, isIndonesian() ? "PANDUAN" : "GUIDE", surface, ink, muted);
        addSettingsRow(content, "☷", isIndonesian() ? "Manual Fitur QRierrM" : "QRierrM Feature Manual",
            isIndonesian() ? "Gestur tersembunyi dan cara penggunaan" : "Hidden gestures and usage instructions",
            surface, ink, muted, () -> showFeatureManual());
        addSettingsSection(content, isIndonesian() ? "CADANGAN PENGATURAN" : "SETTINGS BACKUP", surface, ink, muted);
        addSettingsRow(content, "▣", isIndonesian() ? "Lokasi penyimpanan" : "Storage Location",
            backupLocationSummary(),
            surface, ink, muted, () -> showBackupStoragePicker());
        addSettingsRow(content, "⇧", isIndonesian() ? "Simpan Pengaturan" : "Save Settings", "", surface, ink, muted, () -> startSettingsExport());
        addSettingsRow(content, "⇩", isIndonesian() ? "Muat Pengaturan" : "Load Settings", "", surface, ink, muted, () -> startSettingsImport());
        addSettingsSection(content, isIndonesian() ? "APLIKASI LAUNCHER" : "LAUNCHER APP", surface, ink, muted);
        addSettingsRow(content, "↺", isIndonesian() ? "Reset Pengaturan" : "Reset Settings", "",
            surface, ink, muted, () -> requestSettingsReset());
        addSettingsRow(content, "▣", isIndonesian() ? "Uninstall QRierrM" : "Uninstall QRierrM", "", surface, ink, muted, () -> requestLauncherUninstall());
        TextView credits = label("©2026 Quirrie Rierr & EsKamprett / eSKa", 11, false, muted);
        credits.setGravity(Gravity.CENTER);
        credits.setPadding(0, dp(16), 0, dp(8));
        content.addView(credits);
        scroll.addView(content);
        // Adaptive's no-wallpaper base uses white UI surfaces with brown ink.
        // Recolor only labels whose nearest actual surface is white; leave white
        // text on brown/dark surfaces untouched.
        applyAdaptiveWhiteSurfaceInk(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        scroll.post(() -> scroll.scrollTo(0, Math.max(0, restoreSettingsScrollY)));
    }

    private void showFeatureManual() {
        showingSettings = true;
        showingAppManager = false;
        settingsSubpage = "manual";
        boolean dark = prefs.isDark();
        int page = dark ? Color.rgb(22,20,18) : Color.rgb(246,243,239);
        int surface = dark ? Color.rgb(39,35,31) : Color.WHITE;
        int ink = dark ? Color.WHITE : Color.rgb(38,33,29);
        int muted = dark ? Color.rgb(184,174,164) : Color.rgb(117,108,99);
        String[] names = isIndonesian()
            ? new String[]{"Pencarian aplikasi","Hide: ketuk 2x","Hide: ketuk 3x","Pemulihan kunci: gear 3x","Urutkan & tampilan","Group aplikasi & Stack","Dock","Wallpaper Manager","UI Color & UI Background Color","Icon Manager","Theme Manager","App Lock","Freeze aplikasi","Backup Settings","Mode Simple & Complete","Widget & Workspace","Navigasi Home / Back","Command Center / Terminal"}
            : new String[]{"App search","Hide: double tap","Hide: triple tap","Lock recovery: gear 3x","Sort & view","App groups & Stack","Dock","Wallpaper Manager","UI Color & UI Background Color","Icon Manager","Theme Manager","App Lock","Freeze apps","Settings backup","Simple & Complete modes","Widgets & workspace","Home / Back navigation","Command Center / Terminal"};
        String[] descriptions = isIndonesian()
            ? new String[]{
                "Simple Mode: ketik nama aplikasi di kolom Search di bagian atas. Hasil langsung disaring; hapus teks untuk melihat seluruh aplikasi.",
                "Ketuk ikon Hide dua kali untuk menampilkan semua aplikasi sekaligus. Aplikasi yang disembunyikan tetap terlihat dengan ikon dan teks lebih transparan; ketuk dua kali lagi untuk kembali ke daftar normal.",
                "Ketuk ikon Hide tiga kali dengan cepat untuk menyembunyikan seluruh aplikasi sementara. Ketuk tiga kali lagi untuk memulihkannya; status Hide tiap aplikasi tidak diubah.",
                "Ketuk roda gigi Settings di pojok kanan bawah tiga kali dengan cepat. App Lock, kunci per aplikasi, dan Settings Lock akan dinonaktifkan tanpa dialog autentikasi.",
                "Gunakan Sort untuk memilih urutan aplikasi. Tombol View mengganti Grid dan List. Beberapa urutan berdasarkan aktivitas membutuhkan izin Usage Access Android.",
                "Group dapat dibuat dan dikelola melalui opsi aplikasi. Ketuk Group untuk membuka aplikasi dalam tampilan grid. Atur Grid atau Stack di Icon Size & Style; preview ikon, border, dan Stack tersedia di sana. Simple Mode tidak memakai drag-and-drop.",
                "Atur posisi Dock melalui Settings: Bottom, Left, atau Right. Aplikasi dapat ditambahkan atau dihapus dari Dock melalui opsi aplikasi.",
                "Pilih gambar, geser gambar di dalam bingkai ukuran layar, lalu Confirm. Atur Dim untuk menggelapkan wallpaper Home. Solid Color menerapkan warna ke wallpaper sistem Home dan Lock Screen. Wallpaper lanskap mengisi area dua halaman Home, ikut bergeser saat layar digeser ke kanan, dan juga diterapkan sebagai wallpaper sistem Home.",
                "Icon Shape mengubah bentuk ikon. Icon Border mengaktifkan border ikon. Tepat di bawahnya, UI Outline Thickness mengatur ketebalan seluruh outline UI (1–8 dp). UI Corner Shape di atas UI Color mengubah sudut seluruh panel antara Rounded dan Square. UI Color mengatur warna teks dan outline; UI Background Color mengatur latar komponen UI; Popup Animation mengatur animasi dialog. Custom Border menerima PNG.",
                "Buka Custom Icon untuk melihat daftar aplikasi. Gunakan Change untuk memilih gambar ikon sendiri dan Clear untuk mengembalikan ikon asli. Berlaku di Simple dan Complete Mode.",
                "Theme Manager menyimpan tema bawaan dan tema buatan sendiri. Pilih kartu untuk menerapkan tema. Save menyimpan tema otomatis ke QRierr Documents/QRierrM/Themes; Import memasukkan .qrierrm.themes atau .qrierrm.themec.",
                "App Lock mengunci aplikasi ketika dibuka melalui QRierrM. Penguncian ini adalah proteksi launcher, bukan pemblokiran sistem untuk semua launcher.",
                "Freeze mendukung Shizuku/Sui (instal dan jalankan terpisah, lalu berikan izin QRierrM) atau Device Owner/Profile Owner. Android 11+: gunakan Wireless debugging. Android 10 ke bawah: jalankan di ADB komputer: adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh. Lalu pilih Hubungkan Shizuku di Freezer.",
                "Pilih Internal Storage atau SD Card melalui Storage Location. Backup otomatis tersimpan di QRierr Documents/QRierrM/Backup Settings; tema tersimpan di QRierr Documents/QRierrM/Themes. Save dan Export tidak meminta lokasi folder lagi.",
                "Simple Mode adalah tampilan launcher ringkas dengan Search, Sort, Grid/List. Complete Mode menyediakan workspace, halaman Home, widget, dan wallpaper lanskap.",
                "Di Complete Mode, tambahkan widget melalui opsi Home. Atur ukuran widget dari kontrol widget yang tersedia dan kelola aplikasi workspace.",
                "Tombol Back Android dari halaman Settings bagian dalam kembali ke halaman Settings sebelumnya. Back dari Settings utama kembali ke Home launcher. Tombol Home sistem meninggalkan Settings; saat QRierrM dibuka kembali, halaman Home launcher ditampilkan.",
                "Ketuk ikon 🤖 di samping Settings untuk membuka Command Run. Ketik help untuk melihat perintah. Ketik freezer untuk membuka Freezer QRierrM, lalu pilih aplikasi yang ingin dibekukan; tindakan suspend memerlukan QRierrM sebagai Device Owner atau Profile Owner. Terminal juga mendukung pwd, ls, cd, history, clear, dan exit. Terminal berjalan dengan izin aplikasi QRierrM, bukan root; aplikasi interaktif yang membutuhkan TTY penuh tidak didukung."
            }
            : new String[]{
                "Simple Mode: type an app name in the Search field at the top. Results filter immediately; clear the text to show all apps.",
                "Double-tap Hide to show all applications together. Hidden apps remain visible with more transparent icons and labels; double-tap again to return to the normal list.",
                "Quickly triple-tap Hide to temporarily hide all apps. Triple-tap again to restore them without changing each app's permanent hidden state.",
                "Quickly triple-tap the Settings gear in the bottom-right corner. App Lock, per-app locks, and Settings Lock are disabled without an authentication dialog.",
                "Use Sort to choose application ordering. View switches between Grid and List. Activity-based sorting may require Android Usage Access permission.",
                "Create and manage groups through app options. Tap a Group to open its apps in a grid. Choose Grid or Stack in Icon Size & Style; icon, border, and Stack previews are available there. Simple Mode does not use drag-and-drop.",
                "Choose Bottom, Left, or Right for Dock placement in Settings. Add or remove apps through their app options.",
                "Choose an image, drag it inside the screen-sized frame, then Confirm. Dim darkens the Home wallpaper. Solid Color applies to both Android system Home and Lock Screen wallpapers. Landscape wallpaper is launcher-only: it spans the Home pages as a panorama and pans with page movement.",
                "Icon Shape changes app icon geometry. Icon Border enables icon borders. The UI Outline Thickness control directly below it adjusts all UI outlines (1–8 dp). UI Corner Shape above UI Color switches panels between Rounded and Square. UI Color controls text and outlines; UI Background Color controls UI surfaces; Popup Animation controls dialog motion. Custom Border accepts a PNG image.",
                "Open Custom Icon to view installed apps. Use Change to choose a replacement image and Clear to restore the original icon. Works in Simple and Complete Mode.",
                "Theme Manager lists the built-in theme and user themes. Select a card to apply it. Save automatically stores themes in QRierr Documents/QRierrM/Themes; Import loads .qrierrm.themes or .qrierrm.themec files.",
                "App Lock protects apps when launched through QRierrM. It is launcher-level protection, not system-wide blocking across every launcher.",
                "Freeze supports Shizuku/Sui (install and start it separately, then grant QRierrM permission) or Device Owner/Profile Owner. Android 11+: use Wireless debugging. Android 10 and below: run in a computer ADB terminal: adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh. Then choose Connect Shizuku in Freezer.",
                "Export settings automatically to QRierr Documents/QRierrM/Backup Settings. Themes are saved automatically to QRierr Documents/QRierrM/Themes. Choose Internal Storage or SD Card once in Storage Location; saving does not ask for a destination folder.",
                "Simple Mode provides a compact launcher with Search, Sort, and Grid/List. Complete Mode adds the workspace, Home pages, widgets, and landscape wallpaper.",
                "In Complete Mode, add widgets from Home options. Adjust widget size using the available widget controls and manage workspace apps.",
                "Android Back from an inner Settings page returns to the Settings root. Back from the Settings root returns to launcher Home. The system Home key leaves Settings; when QRierrM is reopened, the launcher Home screen is shown.",
                "Tap the 🤖 button beside Settings to open Command Run. Type help to list commands. Type freezer to open QRierrM Freezer, then choose the apps to suspend; suspension requires QRierrM to be a Device Owner or Profile Owner. The terminal also supports pwd, ls, cd, history, clear, and exit. It runs with QRierrM app permissions, not root; full interactive TTY applications are not supported."
            };
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(8));
        root.setBackgroundColor(page);
        attachSettingsPage(page);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = label("‹", 32, false, ink);
        back.setGravity(Gravity.CENTER);
        header.addView(back, new LinearLayout.LayoutParams(dp(42), dp(46)));
        back.setOnClickListener(v -> showSettings());
        TextView title = label(isIndonesian() ? "Manual fitur" : "Feature manual", 21, true, ink);
        header.addView(title);
        root.addView(header);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setPadding(0, 0, dp(5), 0);
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(dp(8), dp(10), dp(8), dp(10));
        right.setBackground(round(surface, 12));
        TextView detailTitle = label(names[0], 16, true, ACCENT);
        TextView detail = label(descriptions[0], 14, false, ink);
        detail.setGravity(Gravity.TOP | Gravity.START);
        detail.setLineSpacing(dp(3), 1f);
        right.addView(detailTitle);
        detail.setPadding(0, dp(10), 0, 0);
        right.addView(detail);
        ScrollView leftScroll = new ScrollView(this);
        leftScroll.setFillViewport(false);
        leftScroll.addView(left);
        ScrollView rightScroll = new ScrollView(this);
        rightScroll.setFillViewport(true);
        rightScroll.addView(right);
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            TextView item = label(names[i], 11, true, i == 0 ? ACCENT : muted);
            item.setPadding(dp(7), dp(12), dp(5), dp(12));
            item.setBackground(round(i == 0 ? (dark ? Color.rgb(57,43,32) : Color.rgb(250,241,231)) : surface, 9));
            LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(-1, -2);
            itemLp.bottomMargin = dp(4);
            left.addView(item, itemLp);
            item.setOnClickListener(v -> {
                for (int j = 0; j < left.getChildCount(); j++) {
                    View child = left.getChildAt(j);
                    if (child instanceof TextView) {
                        child.setBackground(round(j == index
                            ? (dark ? Color.rgb(57,43,32) : Color.rgb(250,241,231)) : surface, 9));
                        ((TextView) child).setTextColor(j == index ? ACCENT : muted);
                    }
                }
                detailTitle.setText(names[index]);
                detail.setText(descriptions[index]);
                rightScroll.scrollTo(0, 0);
            });
        }
        body.addView(leftScroll, new LinearLayout.LayoutParams(0, 0, 0.42f));
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, 0, 0.58f);
        rightLp.leftMargin = dp(5);
        body.addView(rightScroll, rightLp);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
        TextView credits = label("©2026 Quirrie Rierr & EsKamprett / eSKa", 11, false, muted);
        credits.setGravity(Gravity.CENTER);
        credits.setPadding(0, dp(8), 0, dp(4));
        root.addView(credits, new LinearLayout.LayoutParams(-1, -2));
    }

    private int blendUiSurface(int surface, int accent, float amount) {
        float t = Math.max(0f, Math.min(1f, amount));
        return Color.rgb(
            Math.round(Color.red(surface) * (1f - t) + Color.red(accent) * t),
            Math.round(Color.green(surface) * (1f - t) + Color.green(accent) * t),
            Math.round(Color.blue(surface) * (1f - t) + Color.blue(accent) * t));
    }

    private void addModeSelector(LinearLayout parent, int surface, int ink, int muted) {
        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        choices.setPadding(0, dp(2), 0, dp(4));
        for (int i = 0; i < 2; i++) {
            final boolean simple = i == 0;
            boolean selected = simple == LauncherPrefs.SIMPLE.equals(prefs.mode());
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER);
            card.setPadding(dp(8), dp(8), dp(8), dp(8));
            GradientDrawable cardBackground = round(selected
                ? blendUiSurface(surface, ACCENT, prefs.isDark() ? 0.22f : 0.12f) : surface, 14);
            cardBackground.setStroke(uiOutlineStroke(), selected ? ACCENT : muted);
            card.setBackground(cardBackground);
            int previewBackground = prefs.uiBackgroundColor();
            int previewAccent = ACCENT;
            try { previewAccent = Color.parseColor(prefs.uiColor()); } catch (Exception ignored) { }
            card.addView(new ModePreview(this, simple ? 0 : 1, previewBackground, previewAccent),
                new LinearLayout.LayoutParams(-1, dp(82)));
            TextView title = label(simple ? "Simple Mode" : "Complete Mode", 13, true, ink);
            title.setGravity(Gravity.CENTER);
            title.setPadding(0, dp(6), 0, 0);
            card.addView(title);
            TextView state = label(selected ? (isIndonesian() ? "Aktif" : "Active")
                : (isIndonesian() ? "Pilih mode" : "Select mode"), 10, false, selected ? ACCENT : muted);
            state.setGravity(Gravity.CENTER);
            card.addView(state);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (!simple) lp.leftMargin = dp(8);
            choices.addView(card, lp);
            card.setOnClickListener(v -> {
                switchLauncherMode(simple ? LauncherPrefs.SIMPLE : LauncherPrefs.COMPLETE);
                settingsSubpage = "";
                showingSettings = true;
                showingAppManager = false;
                showSettings();
            });
        }
        parent.addView(choices, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addSettingsSection(LinearLayout parent, String heading, int surface, int ink, int muted) {
        TextView label = label(titleCaseMenuLabel(heading), 11, true, ACCENT);
        label.setLetterSpacing(0.08f);
        label.setPadding(dp(4), dp(18), dp(4), dp(8));
        parent.addView(label);
    }

    private interface BooleanSettingAction { void accept(boolean enabled); }

    private void applyUiSurfaceOpacity(View view) {
        if (view == null || prefs == null) return;
        Drawable backgroundDrawable = view.getBackground();
        if (Build.VERSION.SDK_INT >= 24 && backgroundDrawable instanceof GradientDrawable) {
            android.content.res.ColorStateList fill = ((GradientDrawable)backgroundDrawable).getColor();
            if (fill != null) {
                int color = fill.getDefaultColor();
                int base = prefs.uiBackgroundColor();
                if ((color & 0x00FFFFFF) == (base & 0x00FFFFFF)) {
                    ((GradientDrawable)backgroundDrawable).setColor(Color.argb(
                        prefs.uiBackgroundOpacity() * 255 / 100,
                        Color.red(base), Color.green(base), Color.blue(base)));
                }
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)view;
            for (int i = 0; i < group.getChildCount(); i++)
                applyUiSurfaceOpacity(group.getChildAt(i));
        }
        view.invalidate();
    }

    private int uiBackgroundAlpha() {
        // Honor the same 0–100% transparency control in both Light and Dark modes.
        return prefs.uiBackgroundOpacity() * 255 / 100;
    }

    private Drawable uiSurfaceDrawable(int radiusDp) {
        int color = prefs.uiBackgroundColor();
        int alpha = uiBackgroundAlpha();
        return round(Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color)), radiusDp);
    }


    private void showUiTransparencyPicker() {
        int initial = prefs.uiBackgroundOpacity();
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(14), dp(18), dp(12));
        TextView value = label((isIndonesian() ? "Transparansi UI: " : "UI Transparency: ")
            + initial + "%", 14, true, prefs.isDark() ? Color.WHITE : Color.DKGRAY);
        panel.addView(value);
        SeekBar slider = new SeekBar(this);
        tintSeekBar(slider);
        slider.setMax(100);
        slider.setProgress(initial);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                value.setText((isIndonesian() ? "Transparansi UI: " : "UI Transparency: ")
                    + progress + "%");
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {
                prefs.setUiBackgroundOpacity(bar.getProgress());
            }
        });
        addSeekBarStepperControls(panel, slider, 2, progress ->
            prefs.setUiBackgroundOpacity(progress));
        AlertDialog dialog = new AnimatedAlertDialogBuilder()
            .setTitle(isIndonesian() ? "Transparansi Semua UI" : "Global UI Transparency")
            .setView(panel)
            .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
            .setPositiveButton(isIndonesian() ? "Terapkan" : "Apply", (d, which) -> {
                prefs.setUiBackgroundOpacity(slider.getProgress());
                refreshAllBuiltInClockWidgets();
                showSettings();
            }).create();
        dialog.show();
        animateDialogEntrance(dialog);
    }

    private int colorAtUiBrightness(int color, int brightness) {
        float factor = Math.max(0, Math.min(200, brightness)) / 100f;
        return Color.rgb(
            Math.min(255, Math.round(Color.red(color) * factor)),
            Math.min(255, Math.round(Color.green(color) * factor)),
            Math.min(255, Math.round(Color.blue(color) * factor)));
    }

    private void chooseUiBackgroundColorFromSettings() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(14), dp(18), dp(10));
        panel.setBackground(uiSurfaceDrawable(14));
        int initial = prefs.uiBackgroundBaseColor();
        final int[] selectedColor = {initial};
        SeekBar brightness = new SeekBar(this);
        tintSeekBar(brightness);
        brightness.setMax(200);
        brightness.setProgress(prefs.uiBackgroundBrightness());
        TextView brightnessLabel = label((isIndonesian() ? "Kecerahan: " : "Brightness: ")
            + brightness.getProgress() + "%", 12, true, foreground);
        TextView preview = label("●", 34, true, initial);
        preview.setTextSize(56f);
        preview.setGravity(Gravity.CENTER);
        ColorWheelView wheel = new ColorWheelView(this);
        wheel.setColor(initial);
        EditText hex = new EditText(this);
        hex.setSingleLine(true);
        hex.setHint("#070707");
        hex.setText(String.format(Locale.ROOT, "#%06X", 0xFFFFFF & initial));
        TextView chip = label(" ", 10, true, Color.WHITE);
        chip.setBackground(round(colorAtUiBrightness(initial, brightness.getProgress()), 8));
        chip.setGravity(Gravity.CENTER);
        Runnable refreshPreview = () -> {
            int shown = colorAtUiBrightness(selectedColor[0], brightness.getProgress());
            preview.setTextColor(shown);
            chip.setBackground(round(shown, 8));
        };
        wheel.setOnColorChanged(color -> {
            selectedColor[0] = color;
            hex.setText(String.format(Locale.ROOT, "#%06X", 0xFFFFFF & color));
            refreshPreview.run();
        });
        brightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                brightnessLabel.setText((isIndonesian() ? "Kecerahan: " : "Brightness: ") + value + "%");
                refreshPreview.run();
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        LinearLayout colors = new LinearLayout(this);
        colors.setOrientation(LinearLayout.HORIZONTAL);
        colors.addView(wheel, new LinearLayout.LayoutParams(0, dp(230), 1f));
        colors.addView(buildColorPaletteColumn(wheel, preview, hex, chip, initial),
            new LinearLayout.LayoutParams(dp(116), dp(220)));
        panel.addView(preview, new LinearLayout.LayoutParams(-1, dp(64)));
        panel.addView(colors);
        panel.addView(brightnessLabel);
        panel.addView(brightness);
        panel.addView(hex);
        bindHexToWheel(hex, wheel, preview, chip);
        AlertDialog dialog = new AnimatedAlertDialogBuilder()
            .setTitle(isIndonesian() ? "Warna Background UI" : "UI Background Color")
            .setView(panel)
            .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
            .setPositiveButton(isIndonesian() ? "Terapkan" : "Apply", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                selectedColor[0] = Color.parseColor(hex.getText().toString().trim());
                rememberRecentColor(selectedColor[0]);
                prefs.setUiBackgroundColor(selectedColor[0]);
                prefs.setUiBackgroundBrightness(brightness.getProgress());
                refreshAllBuiltInClockWidgets();
                dialog.dismiss();
                showSettings();
            } catch (Exception error) {
                showMessage(isIndonesian() ? "Warna HEX tidak valid." : "Invalid HEX color.");
            }
        }));
        if (dialog.getWindow() != null)
            dialog.getWindow().setBackgroundDrawable(uiSurfaceDrawable(14));
        dialog.show();
        styleColorPickerDialog(dialog);
    }

    private void tintSeekBar(SeekBar seekBar) {
        if (seekBar == null || Build.VERSION.SDK_INT < 21) return;
        android.content.res.ColorStateList accentTint =
            android.content.res.ColorStateList.valueOf(ACCENT);
        seekBar.setProgressTintList(accentTint);
        seekBar.setThumbTintList(accentTint);
        seekBar.setProgressBackgroundTintList(accentTint);
    }

    private void addSettingsColorRow(LinearLayout parent, String icon, String title, String summary,
            int color, int surface, int ink, int muted, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(12), dp(10));
        row.setBackground(round(surface, 15));
        TextView glyph = label(icon, 20, true, ACCENT);
        glyph.setGravity(Gravity.CENTER);
        row.addView(glyph, new LinearLayout.LayoutParams(dp(34), dp(40)));
        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        textColumn.addView(label(title, 14, true, ink));
        if (summary != null && !summary.trim().isEmpty()) {
            TextView detail = label(summary, 11, false, muted);
            detail.setPadding(0, dp(2), 0, 0);
            textColumn.addView(detail);
        }
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, -2, 1f);
        textLp.leftMargin = dp(10);
        row.addView(textColumn, textLp);
        View swatch = new View(this);
        GradientDrawable colorBox = round(color, 5);
        colorBox.setStroke(uiOutlineStroke(), prefs.isDark() ? Color.WHITE : Color.DKGRAY);
        swatch.setBackground(colorBox);
        row.addView(swatch, new LinearLayout.LayoutParams(dp(28), dp(28)));
        TextView arrow = label("›", 24, false, muted);
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(-2, -2);
        arrowLp.leftMargin = dp(5);
        row.addView(arrow, arrowLp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(7);
        parent.addView(row, lp);
        row.setOnClickListener(v -> {
            if (settingsScrollView != null && settingsScrollView.getParent() != null)
                settingsScrollY = settingsScrollView.getScrollY();
            action.run();
        });
    }

    private interface SeekBarStepAction { void onValueChanged(int progress); }

    private void addSeekBarStepperControls(LinearLayout parent, SeekBar slider, int step,
            SeekBarStepAction onStep) {
        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        TextView minus = label("−", 23, true, uiColorInt());
        TextView plus = label("+", 23, true, uiColorInt());
        for (TextView button : new TextView[]{minus, plus}) {
            button.setGravity(Gravity.CENTER);
            GradientDrawable background = (GradientDrawable) uiSurfaceDrawable(10);
            background.setStroke(uiOutlineStroke(), uiColorInt());
            button.setBackground(background);
            controls.addView(button, new LinearLayout.LayoutParams(dp(46), dp(42)));
        }
        LinearLayout.LayoutParams sliderParams = new LinearLayout.LayoutParams(0, -2, 1f);
        sliderParams.leftMargin = dp(8);
        sliderParams.rightMargin = dp(8);
        controls.addView(slider, sliderParams);
        minus.setOnClickListener(v -> {
            int value = Math.max(0, slider.getProgress() - Math.max(1, step));
            slider.setProgress(value);
            onStep.onValueChanged(value);
        });
        plus.setOnClickListener(v -> {
            int value = Math.min(slider.getMax(), slider.getProgress() + Math.max(1, step));
            slider.setProgress(value);
            onStep.onValueChanged(value);
        });
        parent.addView(controls, new LinearLayout.LayoutParams(-1, dp(46)));
    }

    private TextView addSettingsFileActionRow(LinearLayout parent, String icon, String title,
            String status, String openText, String clearText, int surface, int ink,
            Runnable openAction, Runnable clearAction) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(8), dp(8), dp(8));
        row.setBackground(round(surface, 14));
        TextView glyph = label(icon, 20, true, uiColorInt());
        glyph.setGravity(Gravity.CENTER);
        row.addView(glyph, new LinearLayout.LayoutParams(dp(30), dp(40)));
        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        TextView heading = label(titleCaseMenuLabel(title), 13, true, ink);
        TextView detail = label(status, 10, false, ink);
        textColumn.addView(heading);
        textColumn.addView(detail);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0, -2, 1f);
        textParams.leftMargin = dp(7);
        row.addView(textColumn, textParams);
        for (String labelText : new String[]{openText, clearText}) {
            TextView action = label(labelText, 11, true, Color.WHITE);
            action.setGravity(Gravity.CENTER);
            action.setPadding(dp(9), dp(8), dp(9), dp(8));
            action.setBackground(round(uiColorInt(), 9));
            LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-2, dp(36));
            actionParams.leftMargin = dp(4);
            row.addView(action, actionParams);
            action.setOnClickListener(v -> {
                if (labelText.equals(openText)) openAction.run(); else clearAction.run();
            });
        }
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.bottomMargin = dp(7);
        parent.addView(row, rowParams);
        return detail;
    }

    private void addSettingsSwitchRow(LinearLayout parent, String icon, String title, boolean checked,
            int surface, int ink, int muted, BooleanSettingAction onChanged) {
        title = titleCaseMenuLabel(title);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(9), dp(12), dp(9));
        row.setBackground(round(surface, 15));
        TextView glyph = label(icon, 20, true, ACCENT);
        glyph.setGravity(Gravity.CENTER);
        row.addView(glyph, new LinearLayout.LayoutParams(dp(34), dp(40)));
        TextView heading = label(title, 14, true, ink);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, -2, 1f);
        titleLp.leftMargin = dp(10);
        row.addView(heading, titleLp);
        android.widget.Switch toggle = new android.widget.Switch(this);
        toggle.setChecked(checked);
        if (Build.VERSION.SDK_INT >= 21) {
            if (toggle.getThumbDrawable() != null) toggle.getThumbDrawable().setTint(ACCENT);
            if (toggle.getTrackDrawable() != null) toggle.getTrackDrawable().setTint(ACCENT);
        }
        toggle.setOnCheckedChangeListener((button, value) -> onChanged.accept(value));
        row.addView(toggle);
        row.setOnClickListener(v -> toggle.setChecked(!toggle.isChecked()));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(7);
        parent.addView(row, lp);
    }

    private void addSettingsHomeButton() {
        if (screenRoot == null) return;
        TextView home = label("⌂", 22, true, ACCENT);
        home.setGravity(Gravity.CENTER);
        home.setContentDescription(isIndonesian() ? "Kembali ke Home launcher" : "Return to launcher Home");
        int uiBg = prefs.uiBackgroundColor();
        GradientDrawable background = round(Color.argb(uiBackgroundAlpha(),
            Color.red(uiBg), Color.green(uiBg), Color.blue(uiBg)), 18);
        background.setStroke(uiOutlineStroke(), ACCENT);
        home.setBackground(background);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(46), dp(46),
            Gravity.RIGHT | Gravity.BOTTOM);
        params.rightMargin = dp(16);
        params.bottomMargin = dp(28);
        screenRoot.addView(home, params);
        home.setOnClickListener(v -> {
            settingsSubpage = "";
            showingSettings = false;
            showingAppManager = false;
            settingsAuthenticated = false;
            if (drawerOverlay != null) {
                screenRoot.removeView(drawerOverlay);
                drawerOverlay = null;
            }
            render();
        });
    }

    private String titleCaseMenuLabel(String value) {
        if (value == null || value.isEmpty()) return value;
        StringBuilder result = new StringBuilder(value.length());
        StringBuilder word = new StringBuilder();
        for (int i = 0; i <= value.length(); i++) {
            char ch = i == value.length() ? ' ' : value.charAt(i);
            if (Character.isLetter(ch)) {
                word.append(ch);
            } else {
                if (word.length() > 0) {
                    String token = word.toString();
                    if ("ui".equalsIgnoreCase(token)) result.append("UI");
                    else if ("qrierrm".equalsIgnoreCase(token)) result.append("QRierrM");
                    else if ("apk".equalsIgnoreCase(token)) result.append("APK");
                    else if ("pin".equalsIgnoreCase(token)) result.append("PIN");
                    else {
                        result.append(Character.toUpperCase(token.charAt(0)));
                        for (int j = 1; j < token.length(); j++)
                            result.append(Character.toLowerCase(token.charAt(j)));
                    }
                    word.setLength(0);
                }
                if (i < value.length()) result.append(ch);
            }
        }
        return result.toString();
    }

    private TextView addSettingsRow(LinearLayout parent, String icon, String title, String summary, int surface, int ink, int muted, Runnable action) {
        title = titleCaseMenuLabel(title);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(11), dp(12), dp(11));
        row.setBackground(round(surface, 15));
        TextView glyph = label(icon, 20, true, ACCENT);
        glyph.setGravity(Gravity.CENTER);
        row.addView(glyph, new LinearLayout.LayoutParams(dp(34), dp(40)));
        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        TextView heading = label(title, 14, true, ink);
        textColumn.addView(heading);
        TextView detail = null;
        if (summary != null && !summary.trim().isEmpty()) {
            detail = label(summary, 11, false, muted);
            detail.setPadding(0, dp(2), 0, 0);
            textColumn.addView(detail);
        }
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, -2, 1f);
        textLp.leftMargin = dp(10);
        row.addView(textColumn, textLp);
        TextView arrow = label("›", 24, false, muted);
        row.addView(arrow);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(7);
        parent.addView(row, lp);
        row.setOnClickListener(v -> {
            if (settingsScrollView != null && settingsScrollView.getParent() != null)
                settingsScrollY = settingsScrollView.getScrollY();
            action.run();
        });
        return detail;
    }

    private void chooseLanguageFromSettings() {
        String[] codes = {"system","en","id","es","fr","de","pt","ja","ko","zh","ar","hi"};
        String[] labels = {"System Default","English","Bahasa Indonesia","Español","Français",
            "Deutsch","Português","日本語","한국어","中文","العربية","हिन्दी"};
        int selected = 1;
        for (int i = 0; i < codes.length; i++) if (codes[i].equals(prefs.language())) selected = i;
        new AnimatedAlertDialogBuilder().setTitle("Language")
            .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                prefs.setLanguage(codes[which]);
                dialog.dismiss();
                showSettings();
            })
            .setNegativeButton("Cancel", null).show();
    }

    private void styleColorPickerDialog(AlertDialog dialog) {
        if (dialog == null) return;
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(uiSurfaceDrawable(14));
            dialog.getWindow().setLayout(
                Math.min(getResources().getDisplayMetrics().widthPixels - dp(40), dp(360)), -2);
        }
        int titleId = getResources().getIdentifier("alertTitle", "id", "android");
        TextView title = titleId == 0 ? null : dialog.findViewById(titleId);
        int ink = colorInt(prefs.uiFontColor(), foreground);
        if (title != null) title.setTextColor(ink);
        for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE,
                AlertDialog.BUTTON_NEUTRAL}) {
            android.widget.Button button = dialog.getButton(which);
            if (button != null) button.setTextColor(uiColorInt());
        }
        enableOutsideTapDismiss(dialog);
    }

    private void chooseUiColorFromSettings() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(14), dp(18), dp(10));
        panel.setBackground(uiSurfaceDrawable(14));
        TextView preview = label("●", 34, true, ACCENT);
        preview.setTextSize(56f);
        preview.setGravity(Gravity.CENTER);
        ColorWheelView wheel = new ColorWheelView(this);
        int initial;
        try { initial = Color.parseColor(prefs.uiColor()); }
        catch (Exception ignored) { initial = ACCENT; }
        wheel.setColor(initial);
        EditText hex = new EditText(this);
        hex.setSingleLine(true);
        hex.setHint("#A47449");
        hex.setText(String.format(Locale.ROOT, "#%06X", 0xFFFFFF & initial));
        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView selectedChip = label(" ", 10, true, Color.WHITE);
        selectedChip.setBackground(round(initial, 8));
        selectedChip.setGravity(Gravity.CENTER);
        wheel.setOnColorChanged(color -> {
            preview.setTextColor(color);
            hex.setText(String.format(Locale.ROOT, "#%06X", 0xFFFFFF & color));
            selectedChip.setBackground(round(color, 8));
        });

        SeekBar brightness = new SeekBar(this);
        tintSeekBar(brightness);
        brightness.setMax(100);
        float[] hsv = new float[3];
        Color.colorToHSV(initial, hsv);
        brightness.setProgress(Math.round(hsv[2] * 100));
        brightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                wheel.setBrightness(value / 100f);
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        wheel.setOnColorChanged(color -> {
            preview.setTextColor(color);
            hex.setText(String.format(Locale.ROOT, "#%06X", 0xFFFFFF & color));
            selectedChip.setBackground(round(color, 8));
            brightness.setProgress(Math.round(wheel.selectedBrightness() * 100));
        });
        panel.addView(preview, new LinearLayout.LayoutParams(-1, dp(64)));
        colorRow.addView(wheel, new LinearLayout.LayoutParams(0, dp(230), 1f));
        colorRow.addView(buildColorPaletteColumn(wheel, preview, hex, selectedChip, initial),
            new LinearLayout.LayoutParams(dp(116), dp(220)));
        panel.addView(colorRow);
        panel.addView(label(isIndonesian() ? "Terang / Gelap" : "Brightness", 12, true,
            prefs.isDark() ? Color.WHITE : Color.DKGRAY));
        panel.addView(brightness);
        panel.addView(hex);
        bindHexToWheel(hex, wheel, preview, selectedChip);
        AlertDialog dialog = new AnimatedAlertDialogBuilder()
            .setTitle(isIndonesian() ? "Pilih UI Color" : "Choose UI Color")
            .setView(panel)
            .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
            .setPositiveButton(isIndonesian() ? "Terapkan" : "Apply", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                String value = hex.getText().toString().trim();
                int selected = value.isEmpty() ? wheel.selectedColor() : Color.parseColor(value);
                rememberRecentColor(selected);
                prefs.setUiColor(String.format(Locale.ROOT, "#%06X", 0xFFFFFF & selected));
                refreshAllBuiltInClockWidgets();
                dialog.dismiss();
                showSettings();
            } catch (IllegalArgumentException e) {
                showMessage(isIndonesian() ? "Gunakan warna HEX yang valid, misalnya #A47449." :
                    "Enter a valid HEX color, for example #A47449.");
            }
        }));
        if (dialog.getWindow() != null)
            dialog.getWindow().setBackgroundDrawable(uiSurfaceDrawable(14));
        dialog.show();
        styleColorPickerDialog(dialog);
    }

    private void chooseUiFontColorFromSettings() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(12), dp(16), dp(10));
        panel.setBackground(uiSurfaceDrawable(14));
        int initial;
        try { initial = Color.parseColor(prefs.uiFontColor()); }
        catch (Exception ignored) { initial = Color.rgb(74, 48, 32); }
        TextView preview = label("●", 34, true, initial);
        preview.setTextSize(56f);
        preview.setGravity(Gravity.CENTER);
        ColorWheelView wheel = new ColorWheelView(this);
        wheel.setColor(initial);
        EditText hex = new EditText(this);
        hex.setSingleLine(true);
        hex.setTextColor(initial);
        hex.setHint("#7E4E2B");
        hex.setText(String.format(Locale.ROOT, "#%06X", 0xFFFFFF & initial));
        TextView selectedChip = label(" ", 10, true, Color.WHITE);
        selectedChip.setBackground(round(initial, 8));
        selectedChip.setGravity(Gravity.CENTER);
        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        SeekBar brightness = new SeekBar(this);
        tintSeekBar(brightness);
        brightness.setMax(100);
        float[] initialHsv = new float[3];
        Color.colorToHSV(initial, initialHsv);
        brightness.setProgress(Math.round(initialHsv[2] * 100));
        brightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                wheel.setBrightness(value / 100f);
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        wheel.setOnColorChanged(color -> {
            preview.setTextColor(color);
            hex.setText(String.format(Locale.ROOT, "#%06X", 0xFFFFFF & color));
            hex.setTextColor(color);
            selectedChip.setBackground(round(color, 8));
            brightness.setProgress(Math.round(wheel.selectedBrightness() * 100));
        });
        panel.addView(preview, new LinearLayout.LayoutParams(-1, dp(64)));
        colorRow.addView(wheel, new LinearLayout.LayoutParams(0, dp(230), 1f));
        colorRow.addView(buildColorPaletteColumn(wheel, preview, hex, selectedChip, initial),
            new LinearLayout.LayoutParams(dp(116), dp(230)));
        panel.addView(colorRow);
        panel.addView(label(isIndonesian() ? "Terang / Gelap" : "Brightness", 12, true, ACCENT));
        panel.addView(brightness);
        panel.addView(hex);
        bindHexToWheel(hex, wheel, preview, selectedChip);
        bindHexToWheel(hex, wheel, preview, null);
        AlertDialog dialog = new AnimatedAlertDialogBuilder()
            .setTitle(isIndonesian() ? "Warna Font UI" : "UI Font Color")
            .setView(panel)
            .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
            .setPositiveButton(isIndonesian() ? "Terapkan" : "Apply", null)
            .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                int selected = Color.parseColor(hex.getText().toString().trim());
                prefs.setUiFontColor(String.format(Locale.ROOT, "#%06X", 0xFFFFFF & selected));
                refreshAllBuiltInClockWidgets();
                dialog.dismiss();
                if (showingSettings) showSettings();
                else render();
            } catch (Exception error) {
                showMessage(isIndonesian() ? "Warna HEX tidak valid." : "Invalid HEX color.");
            }
        }));
        if (dialog.getWindow() != null)
            dialog.getWindow().setBackgroundDrawable(uiSurfaceDrawable(14));
        dialog.show();
        styleColorPickerDialog(dialog);
    }

    private int colorInt(String value, int fallback) {
        try { return Color.parseColor(value); }
        catch (Exception ignored) { return fallback; }
    }

    private void chooseLanguage() {
        String[] choices = {"System default", "English", "Bahasa Indonesia"};
        int selected = "id".equals(prefs.language()) ? 2
            : "en".equals(prefs.language()) ? 1 : 0;
        new AnimatedAlertDialogBuilder().setTitle("Language")
            .setSingleChoiceItems(choices, selected, (dialog, which) -> {
                prefs.setLanguage(which == 2 ? "id" : which == 1 ? "en" : "system");
                dialog.dismiss();
                render();
            }).setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null).show();
    }

    private boolean isIndonesian() {
        String language = prefs.language();
        return "id".equals(language) || ("system".equals(language)
            && "id".equalsIgnoreCase(Locale.getDefault().getLanguage()));
    }

    private int permissionSurfaceForModePicker() {
        int color = prefs.uiBackgroundColor();
        return Color.argb(uiBackgroundAlpha(), Color.red(color), Color.green(color), Color.blue(color));
    }

    private String languageDisplayName() {
        switch (prefs.language()) {
            case "system": return "System Default";
            case "id": return "Bahasa Indonesia";
            case "es": return "Español";
            case "fr": return "Français";
            case "de": return "Deutsch";
            case "pt": return "Português";
            case "ja": return "日本語";
            case "ko": return "한국어";
            case "zh": return "中文";
            case "ar": return "العربية";
            case "hi": return "हिन्दी";
            default: return "English";
        }
    }

    private void appOptions(ResolveInfo app) { appOptions(app, null); }

    private void positionDialogBesideAnchor(AlertDialog dialog, View anchor) {
        if (dialog == null || anchor == null) return;
        anchor.post(() -> {
            if (dialog.getWindow() == null || !dialog.isShowing()) return;
            int[] location = new int[2];
            anchor.getLocationOnScreen(location);
            android.view.Window window = dialog.getWindow();
            int panelWidth = window.getDecorView().getWidth();
            int panelHeight = window.getDecorView().getHeight();
            if (panelWidth <= 0 || panelHeight <= 0) return;
            int screenWidth = getResources().getDisplayMetrics().widthPixels;
            int screenHeight = getResources().getDisplayMetrics().heightPixels;
            int rightX = location[0] + anchor.getWidth() + dp(6);
            int leftX = location[0] - panelWidth - dp(6);
            boolean fitsRight = rightX + panelWidth <= screenWidth - dp(8);
            boolean fitsLeft = leftX >= dp(8);
            int x;
            int y;
            if (fitsRight || fitsLeft) {
                x = fitsRight ? rightX : leftX;
                y = location[1] + anchor.getHeight() / 2 - panelHeight / 2;
            } else {
                // On narrow screens, place the panel above/below rather than covering the icon.
                x = location[0] + anchor.getWidth() / 2 - panelWidth / 2;
                y = location[1] + anchor.getHeight() + dp(6);
                if (y + panelHeight > screenHeight - dp(16))
                    y = location[1] - panelHeight - dp(6);
            }
            x = Math.max(dp(4), Math.min(screenWidth - panelWidth - dp(4), x));
            y = Math.max(dp(24), Math.min(screenHeight - panelHeight - dp(24), y));
            window.setGravity(Gravity.TOP | Gravity.LEFT);
            android.view.WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.x = x;
            attributes.y = y;
            window.setAttributes(attributes);
        });
    }

    private void appOptions(ResolveInfo app, View anchor) {
        String packageName = app.activityInfo.packageName;
        if (LauncherPrefs.COMPLETE.equals(prefs.mode()) && isWorkspaceLocked()) {
            showMessage(isIndonesian() ? "Home Screen terkunci. Buka kunci melalui Pengaturan." :
                "Home Screen is locked. Unlock it from Settings.");
            return;
        }
        boolean fullMode = !LauncherPrefs.SIMPLE.equals(prefs.mode());
        java.util.List<String> actions = new ArrayList<>();
        java.util.List<Runnable> handlers = new ArrayList<>();
        actions.add(isIndonesian() ? "Buka" : "Open");
        handlers.add(() -> launch(app));
        if (fullMode) {
            actions.add(isIndonesian() ? "Tambahkan ke Home" : "Add to Home");
            handlers.add(() -> addPackageToHome(packageName));
        }
        actions.add(isIndonesian() ? "Tambahkan ke Dock" : "Add to Dock");
        handlers.add(() -> addToDock(packageName));
        actions.add(isIndonesian() ? "Tambahkan ke Group" : "Add to Group");
        handlers.add(() -> addToFolder(app, anchor));
        actions.add(prefs.isHidden(packageName)
            ? (isIndonesian() ? "Tampilkan" : "Unhide")
            : (isIndonesian() ? "Hide" : "Hide"));
        handlers.add(() -> toggleAppHiddenState(packageName));
        actions.add(isPackageFrozen(packageName)
            ? (isIndonesian() ? "Buka pembekuan" : "Unfreeze")
            : (isIndonesian() ? "Freeze" : "Freeze"));
        handlers.add(() -> openFreezeControls(app));
        actions.add(prefs.isAppLocked(packageName)
            ? (isIndonesian() ? "Buka Lock Apps" : "Unlock Apps")
            : "Lock Apps");
        handlers.add(() -> toggleAppLock(app));
        actions.add(isIndonesian() ? "Info aplikasi" : "App info");
        handlers.add(() -> openAppInfo(app));
        actions.add("Uninstall");
        handlers.add(() -> requestUninstall(app));

        int dockColor = prefs.uiBackgroundColor();
        int surface = Color.argb(uiBackgroundAlpha(),
            Color.red(dockColor), Color.green(dockColor), Color.blue(dockColor));
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(36,32,28);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(14), dp(18), dp(14));
        GradientDrawable panelBg = round(surface, 22);
        panelBg.setStroke(uiOutlineStroke(), ACCENT);
        panel.setBackground(panelBg);
        TextView title = label(appLabel(app), 18, true, ACCENT);
        title.setPadding(dp(4), dp(2), dp(4), dp(10));
        panel.addView(title);
        for (int i = 0; i < actions.size(); i++) {
            final Runnable handler = handlers.get(i);
            TextView row = label(actions.get(i), 15, true, ink);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(11), dp(14), dp(11));
            GradientDrawable rowBg = round(Color.argb(
                uiBackgroundAlpha(),
                Color.red(dockColor), Color.green(dockColor), Color.blue(dockColor)), 13);
            rowBg.setStroke(uiOutlineStroke(), ACCENT);
            row.setBackground(rowBg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(5);
            panel.addView(row, lp);
            row.setOnClickListener(v -> {
                if (appOptionsDialog != null) appOptionsDialog.dismiss();
                handler.run();
            });
        }
        if (appOptionsOutsideLayer != null && appOptionsOutsideLayer.getParent() instanceof ViewGroup)
            ((ViewGroup) appOptionsOutsideLayer.getParent()).removeView(appOptionsOutsideLayer);
        final AlertDialog dialog = new AnimatedAlertDialogBuilder().setView(panel).create();
        appOptionsDialog = dialog;
        if (screenRoot != null) {
            FrameLayout outsideLayer = new FrameLayout(this);
            outsideLayer.setBackgroundColor(Color.TRANSPARENT);
            outsideLayer.setClickable(true);
            outsideLayer.setFocusable(false);
            outsideLayer.setOnTouchListener((view, event) -> {
                if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                    if (dialog.isShowing()) dialog.dismiss();
                    return true;
                }
                return true;
            });
            appOptionsOutsideLayer = outsideLayer;
            screenRoot.addView(outsideLayer, new FrameLayout.LayoutParams(-1, -1));
        }
        dialog.setOnShowListener(d -> {
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    | android.view.WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH);
                int panelWidth = Math.min(getResources().getDisplayMetrics().widthPixels - dp(28), dp(320));
                // Long-press application actions are always presented at screen center.
                dialog.getWindow().setLayout(panelWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
                dialog.getWindow().setGravity(Gravity.CENTER);
            }
        });
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d -> {
            if (appOptionsDialog == dialog) appOptionsDialog = null;
            if (appOptionsOutsideLayer != null
                    && appOptionsOutsideLayer.getParent() instanceof ViewGroup) {
                ((ViewGroup) appOptionsOutsideLayer.getParent()).removeView(appOptionsOutsideLayer);
            }
            appOptionsOutsideLayer = null;
        });
        dialog.show();
        enableOutsideTapDismiss(dialog);
        animateDialogEntrance(dialog);
    }

    private void launch(ResolveInfo app) {
        setWorkspaceEditMode(false);
        String packageName = app.activityInfo.packageName;
        if (prefs.isAppLocked(packageName)) {
            pendingLaunchPackage = packageName;
            requestDeviceCredential(4116, isIndonesian()
                ? "Buka " + appLabel(app) : "Unlock " + appLabel(app));
            return;
        }
        launchUnlocked(app);
    }

    private void launchUnlocked(ResolveInfo app) {
        Intent i = getPackageManager().getLaunchIntentForPackage(app.activityInfo.packageName);
        if (i != null) {
            try {
                launchedExternalApp = true;
                startActivity(i);
                getSharedPreferences("qrierr_app_usage", MODE_PRIVATE).edit()
                    .putLong("last_opened_" + app.activityInfo.packageName, System.currentTimeMillis()).apply();
            } catch (Exception error) {
                launchedExternalApp = false;
                showMessage(isIndonesian() ? "Aplikasi tidak dapat dibuka." : "Could not launch this application.");
            }
        }
    }

    private void toggleAppLock(ResolveInfo app) {
        String packageName = app.activityInfo.packageName;
        if (prefs.isAppLocked(packageName)) {
            pendingUnlockPackage = packageName;
            requestDeviceCredential(4117, isIndonesian()
                ? "Verifikasi untuk membuka kunci " + appLabel(app)
                : "Verify to disable lock for " + appLabel(app));
            return;
        }
        if (!hasSecureDeviceCredential()) {
            showMessage(isIndonesian()
                ? "Atur PIN, pola, atau sandi layar kunci Android sebelum mengunci aplikasi."
                : "Set a device PIN, pattern or password before enabling App Lock.");
            return;
        }
        if (!prefs.setAppLocked(packageName, true)) {
            showMessage(isIndonesian() ? "Tidak dapat mengaktifkan kunci aplikasi." :
                "Could not enable App Lock for this application.");
            return;
        }
        showMessage((isIndonesian() ? "Kunci perangkat aktif untuk " : "Device lock enabled for ")
            + appLabel(app) + ".");
        showAppManager();
    }

    private void setPinThenLock(ResolveInfo app) {
        showPinEntry("Create a PIN (minimum 4 digits)", pin -> {
            if (pin.length < 4) {
                java.util.Arrays.fill(pin, (char) 0);
                showMessage("PIN must contain at least 4 characters.");
                return;
            }
            try {
                appLock.setPin(pin);
                if (!prefs.setAppLocked(app.activityInfo.packageName, true)) {
                    showMessage("PIN was saved, but App Lock could not be enabled.");
                    return;
                }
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
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(64)});
        input.setHint(hint);
        new AnimatedAlertDialogBuilder().setTitle("QRierrM App Lock").setView(input)
            .setPositiveButton("Continue", (d, w) -> callback.onPin(input.getText().toString().toCharArray()))
            .setNegativeButton("Cancel", null).show();
    }

    private void promptUnlock(ResolveInfo app) {
        if (appLock.isLockedOut()) {
            showMessage("Too many incorrect attempts. Try again in " +
                Math.max(1L, (appLock.lockoutRemainingMillis() + 999L) / 1000L) + " seconds.");
            return;
        }
        showPinEntry("Enter PIN", pin -> {
            boolean valid = appLock.verify(pin);
            java.util.Arrays.fill(pin, (char) 0);
            if (valid) launchUnlocked(app);
            else if (appLock.isLockedOut()) showMessage("Too many incorrect attempts. Try again in " +
                Math.max(1L, (appLock.lockoutRemainingMillis() + 999L) / 1000L) + " seconds.");
            else showMessage("Incorrect PIN.");
        });
    }

    private void setOrChangePin() {
        if (!appLock.hasPin()) {
            showPinEntry("Create a PIN (minimum 4 digits)", pin -> {
                if (pin.length < 4) {
                    java.util.Arrays.fill(pin, (char) 0);
                    showMessage("PIN must contain at least 4 characters.");
                    return;
                }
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
                    if (next.length < 4) {
                        java.util.Arrays.fill(next, (char) 0);
                        showMessage("PIN must contain at least 4 characters.");
                        return;
                    }
                    try { appLock.setPin(next); showMessage("App Lock PIN changed."); }
                    catch (Exception e) { showMessage("Could not update PIN."); }
                    finally { java.util.Arrays.fill(next, (char) 0); }
                });
            });
        }
    }

    private void showAppManager() {
        settingsSubpage = "appmanager";
        showingAppManager = true;
        showingSettings = false;
        loadApps();
        int page = prefs.uiBackgroundColor();
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(38,33,29);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(18), dp(16), dp(12));
        root.setBackgroundColor(page);
        attachSettingsPage(page);
        TextView header = label("‹      " + (isIndonesian() ? "Manajer aplikasi" : "App Manager"), 22, true, ink);
        header.setPadding(0, 0, 0, dp(12));
        header.setOnClickListener(v -> showSettings());
        root.addView(header);
        ListView list = new ListView(this);
        list.setDivider(new ColorDrawable(Color.TRANSPARENT));
        list.setDividerHeight(dp(4));
        BaseAdapter managerAdapter = new BaseAdapter() {
            public int getCount() { return apps.size(); }
            public Object getItem(int position) { return apps.get(position); }
            public long getItemId(int position) { return apps.get(position).activityInfo.packageName.hashCode() & 0xffffffffL; }
            public boolean hasStableIds() { return true; }
            public View getView(int position, View recycled, ViewGroup parent) {
                ResolveInfo app = apps.get(position);
                String packageName = app.activityInfo.packageName;
                LinearLayout row;
                ManagerRowHolder holder;
                if (recycled instanceof LinearLayout && recycled.getTag() instanceof ManagerRowHolder) {
                    row = (LinearLayout) recycled;
                    holder = (ManagerRowHolder) row.getTag();
                } else {
                    row = new LinearLayout(MainActivity.this);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(8), dp(8), dp(6), dp(8));
                    int rowSurface = prefs.uiBackgroundColor();
                    GradientDrawable rowBg = round(Color.argb(uiBackgroundAlpha(),
                        Color.red(rowSurface), Color.green(rowSurface), Color.blue(rowSurface)), 14);
                    rowBg.setStroke(uiOutlineStroke(), uiColorInt());
                    row.setBackground(rowBg);
                    ImageView icon = new ImageView(MainActivity.this);
                    row.addView(icon, new LinearLayout.LayoutParams(dp(38), dp(38)));
                    TextView name = label("", 13, false, ink);
                    name.setMaxLines(2);
                    LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0, -2, 1f);
                    nameParams.leftMargin = dp(8);
                    nameParams.rightMargin = dp(4);
                    row.addView(name, nameParams);
                    TextView[] actions = new TextView[5];
                    for (int i = 0; i < actions.length; i++) actions[i] = addManagerAction(row);
                    holder = new ManagerRowHolder(icon, name, actions);
                    row.setTag(holder);
                }
                bindAppIcon(holder.icon, app, 38);
                holder.name.setText(appLabel(app));
                bindManagerAction(holder.actions[0], "❄", isIndonesian() ? "Bekukan" : "Freeze",
                    () -> openFreezeControls(app));
                bindManagerAction(holder.actions[1], "ⓘ", isIndonesian() ? "Info aplikasi" : "App info",
                    () -> openAppInfo(app));
                bindManagerAction(holder.actions[2], prefs.isHidden(packageName) ? "◉" : "◎",
                    prefs.isHidden(packageName) ? (isIndonesian() ? "Tampilkan" : "Unhide") : "Hide",
                    () -> toggleAppHiddenState(packageName));
                bindManagerAction(holder.actions[3], prefs.isAppLocked(packageName) ? "🔓" : "🔒",
                    prefs.isAppLocked(packageName) ? (isIndonesian() ? "Buka kunci" : "Unlock") : (isIndonesian() ? "Kunci" : "Lock"),
                    () -> toggleAppLock(app));
                bindManagerAction(holder.actions[4], "🗑", "Uninstall", () -> requestUninstall(app));
                return row;
            }
        };
        list.setAdapter(managerAdapter);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    private TextView addManagerAction(LinearLayout row) {
        TextView button = label("", 17, true, ACCENT);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(5), dp(8), dp(5), dp(8));
        button.setBackground(uiSurfaceDrawable(9));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(34), dp(38));
        params.leftMargin = dp(3);
        row.addView(button, params);
        return button;
    }

    private void bindManagerAction(TextView button, String glyph, String description, Runnable action) {
        button.setText(glyph);
        button.setTextColor(uiColorInt());
        button.setContentDescription(description);
        button.setOnClickListener(v -> action.run());
    }

    private boolean isPackageFrozen(String packageName) {
        if (packageName == null || packageName.isEmpty()) return false;
        boolean remembered = getSharedPreferences("qrierr_shizuku_freezer", MODE_PRIVATE)
            .getBoolean("frozen_" + packageName, false);
        if (Build.VERSION.SDK_INT < 24) return remembered;
        try { return getPackageManager().isPackageSuspended(packageName) || remembered; }
        catch (Exception ignored) { return remembered; }
    }

    private void showShizukuSetupHelp() {
        String message = isIndonesian()
            ? "QRierrM mendukung pembekuan aplikasi melalui Shizuku. Shizuku harus dipasang dan dijalankan terlebih dahulu (bukan dibundel di dalam QRierrM).\n\n"
                + "1. Instal Shizuku dari situs resminya.\n"
                + "2. Android 11+: jalankan melalui Wireless debugging. Android 10 ke bawah: sambungkan komputer dan jalankan perintah ADB di panduan Terminal.\n"
                + "3. Kembali ke QRierrM dan pilih Hubungkan Shizuku.\n"
                + "4. Setujui izin QRierrM pada dialog Shizuku.\n"
                + "5. Pilih aplikasi di Freezer untuk Freeze/Unfreeze.\n\n"
                + "Jika perangkat membatasi perintah suspend, gunakan metode Device Owner."
            : "QRierrM can suspend apps through Shizuku. Shizuku must be installed and started separately; it is not bundled inside QRierrM.\n\n"
                + "1. Install Shizuku from its official site.\n"
                + "2. Android 11+: start it using Wireless debugging. Android 10 and below: connect a computer and run the ADB command shown in the Terminal guide.\n"
                + "3. Return to QRierrM and choose Connect Shizuku.\n"
                + "4. Grant QRierrM permission in the Shizuku dialog.\n"
                + "5. Select an app in Freezer to Freeze/Unfreeze.\n\n"
                + "If the device blocks package suspension, use the Device Owner method.";
        showLauncherInfoPanel("Shizuku • QRierrM",
            message, isIndonesian() ? "Buka Shizuku" : "Open Shizuku", () -> {
                try {
                    Intent launch = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
                    if (launch != null) startActivity(launch);
                    else startActivity(new Intent(Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://shizuku.rikka.app/download/")));
                } catch (Exception error) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://shizuku.rikka.app/download/"))); }
                    catch (Exception ignored) { }
                }
            });
    }

    private void initializeShizukuIntegration() {
        if (Build.VERSION.SDK_INT < 24) return;
        try {
            shizukuApiClass = Class.forName("rikka.shizuku.Shizuku");
            Class<?> permissionType = Class.forName("rikka.shizuku.Shizuku$OnRequestPermissionResultListener");
            shizukuPermissionListener = java.lang.reflect.Proxy.newProxyInstance(
                permissionType.getClassLoader(), new Class<?>[]{permissionType}, (proxy, method, args) -> {
                    if ("onRequestPermissionResult".equals(method.getName()) && args != null && args.length >= 2) {
                        int requestCode = (Integer) args[0];
                        int grantResult = (Integer) args[1];
                        runOnUiThread(() -> {
                            if (requestCode != SHIZUKU_FREEZE_PERMISSION_REQUEST) return;
                            if (grantResult == android.content.pm.PackageManager.PERMISSION_GRANTED)
                                bindShizukuFreezeService();
                            else {
                                pendingShizukuPackage = null;
                                showMessage(isIndonesian() ? "Izin Shizuku ditolak." : "Shizuku permission was denied.");
                            }
                        });
                    }
                    return null;
                });
            Class<?> binderType = Class.forName("rikka.shizuku.Shizuku$OnBinderReceivedListener");
            shizukuBinderListener = java.lang.reflect.Proxy.newProxyInstance(
                binderType.getClassLoader(), new Class<?>[]{binderType}, (proxy, method, args) -> {
                    if ("onBinderReceived".equals(method.getName()) && pendingShizukuPackage != null
                            && isShizukuPermissionGranted()) bindShizukuFreezeService();
                    return null;
                });
            shizukuApiClass.getMethod("addRequestPermissionResultListener", permissionType)
                .invoke(null, shizukuPermissionListener);
            shizukuApiClass.getMethod("addBinderReceivedListenerSticky", binderType)
                .invoke(null, shizukuBinderListener);
        } catch (Exception error) {
            shizukuApiClass = null;
            android.util.Log.i("QRierrM", "Shizuku integration is unavailable on this device.", error);
        }
    }

    private Object invokeShizuku(String method, Class<?>[] parameterTypes, Object... arguments) throws Exception {
        if (Build.VERSION.SDK_INT < 24) throw new UnsupportedOperationException("Shizuku requires Android 7.0+ in this build.");
        if (shizukuApiClass == null) shizukuApiClass = Class.forName("rikka.shizuku.Shizuku");
        return shizukuApiClass.getMethod(method, parameterTypes).invoke(null, arguments);
    }

    private boolean isShizukuPermissionGranted() {
        try {
            Object result = invokeShizuku("checkSelfPermission", new Class<?>[0]);
            return result instanceof Integer
                && ((Integer) result) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        } catch (Exception ignored) { return false; }
    }

    private boolean isShizukuReady() {
        try {
            Object ping = invokeShizuku("pingBinder", new Class<?>[0]);
            return Boolean.TRUE.equals(ping) && isShizukuPermissionGranted();
        } catch (Exception ignored) { return false; }
    }

    private void connectShizuku() {
        try {
            if (Build.VERSION.SDK_INT < 24) {
                showMessage(isIndonesian()
                    ? "Integrasi Shizuku memerlukan Android 7.0 atau lebih baru."
                    : "Shizuku integration requires Android 7.0 or newer.");
                return;
            }
            Object ping = invokeShizuku("pingBinder", new Class<?>[0]);
            if (!Boolean.TRUE.equals(ping)) {
                showShizukuSetupHelp();
                return;
            }
            if (!isShizukuPermissionGranted()) {
                invokeShizuku("requestPermission", new Class<?>[]{int.class}, SHIZUKU_FREEZE_PERMISSION_REQUEST);
                return;
            }
            bindShizukuFreezeService();
            showMessage(isIndonesian()
                ? "Izin Shizuku aktif. Pilih aplikasi untuk Freeze."
                : "Shizuku permission is active. Select an app to Freeze.");
        } catch (Exception error) {
            android.util.Log.w("QRierrM", "Could not connect to Shizuku.", error);
            showShizukuSetupHelp();
        }
    }

    private void requestShizukuFreeze(String packageName, boolean suspend) {
        if (packageName == null || packageName.isEmpty()) return;
        pendingShizukuPackage = packageName;
        pendingShizukuSuspend = suspend;
        connectShizuku();
    }

    private void bindShizukuFreezeService() {
        try {
            Object binderReady = invokeShizuku("pingBinder", new Class<?>[0]);
            if (!Boolean.TRUE.equals(binderReady)) {
                showShizukuSetupHelp();
                return;
            }
            if (shizukuFreezeBinder != null) {
                executePendingShizukuFreeze();
                return;
            }
            if (shizukuBinding) return;
            if (shizukuApiClass == null) shizukuApiClass = Class.forName("rikka.shizuku.Shizuku");
            if (shizukuUserServiceArgs == null) {
                Class<?> argsType = Class.forName("rikka.shizuku.Shizuku$UserServiceArgs");
                shizukuUserServiceArgs = argsType.getConstructor(android.content.ComponentName.class)
                    .newInstance(new android.content.ComponentName(this, ShizukuFreezeService.class));
                argsType.getMethod("daemon", boolean.class).invoke(shizukuUserServiceArgs, false);
                argsType.getMethod("processNameSuffix", String.class).invoke(shizukuUserServiceArgs, "qrierrm-freezer");
                argsType.getMethod("tag", String.class).invoke(shizukuUserServiceArgs, "qrierrm-freezer");
                argsType.getMethod("version", int.class).invoke(shizukuUserServiceArgs, 1);
            }
            shizukuBinding = true;
            Class<?> argsType = Class.forName("rikka.shizuku.Shizuku$UserServiceArgs");
            shizukuApiClass.getMethod("bindUserService", argsType, android.content.ServiceConnection.class)
                .invoke(null, shizukuUserServiceArgs, shizukuServiceConnection);
        } catch (Exception error) {
            shizukuBinding = false;
            android.util.Log.e("QRierrM", "Could not bind the Shizuku freezer service.", error);
            showMessage(isIndonesian()
                ? "Tidak dapat menghubungkan layanan Shizuku. Pastikan Shizuku aktif dan izin diberikan."
                : "Could not connect to Shizuku. Make sure its service is running and permission is granted.");
        }
    }

    private void executePendingShizukuFreeze() {
        final String packageName = pendingShizukuPackage;
        final boolean suspend = pendingShizukuSuspend;
        final android.os.IBinder binder = shizukuFreezeBinder;
        if (packageName == null || binder == null || isFinishing()) return;
        pendingShizukuPackage = null;
        shizukuExecutor.execute(() -> {
            int exitCode = 1;
            String output = "Shizuku service did not return a result.";
            android.os.Parcel data = android.os.Parcel.obtain();
            android.os.Parcel reply = android.os.Parcel.obtain();
            try {
                data.writeInterfaceToken(ShizukuFreezeService.DESCRIPTOR);
                data.writeString(packageName);
                data.writeInt(suspend ? 1 : 0);
                if (!binder.transact(ShizukuFreezeService.TRANSACTION_SET_SUSPENDED, data, reply, 0))
                    throw new java.io.IOException("Shizuku service rejected the request.");
                reply.readException();
                exitCode = reply.readInt();
                output = reply.readString();
            } catch (Exception error) {
                output = error.getClass().getSimpleName() + ": " + String.valueOf(error.getMessage());
                android.util.Log.e("QRierrM", "Shizuku suspend command failed.", error);
            } finally {
                data.recycle();
                reply.recycle();
            }
            final int resultCode = exitCode;
            final String resultText = output == null ? "" : output;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (resultCode == 0) {
                    getSharedPreferences("qrierr_shizuku_freezer", MODE_PRIVATE).edit()
                        .putBoolean("frozen_" + packageName, suspend).apply();
                    showMessage((suspend
                        ? (isIndonesian() ? "Aplikasi berhasil di-freeze melalui Shizuku." : "App frozen through Shizuku.")
                        : (isIndonesian() ? "Aplikasi berhasil di-unfreeze melalui Shizuku." : "App unfrozen through Shizuku.")));
                    showFreezerLimits();
                } else {
                    showMessage((isIndonesian() ? "Shizuku gagal: " : "Shizuku failed: ") + resultText);
                }
            });
        });
    }

    private void showLauncherInfoPanel(String title, String message, String actionLabel, Runnable action) {
        int base = prefs.uiBackgroundColor();
        int surface = Color.argb(uiBackgroundAlpha(), Color.red(base), Color.green(base), Color.blue(base));
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(36,32,28);
        android.app.Dialog dialog = new android.app.Dialog(this);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(16), dp(18), dp(14));
        GradientDrawable panelBackground = round(surface, 20);
        panelBackground.setStroke(uiOutlineStroke(), ACCENT);
        panel.setBackground(panelBackground);
        TextView heading = label(title, 18, true, ACCENT);
        heading.setPadding(0, 0, 0, dp(10));
        panel.addView(heading);
        TextView body = label(message, 13, false, ink);
        body.setLineSpacing(dp(3), 1f);
        panel.addView(body);
        TextView button = label(actionLabel, 14, true, Color.WHITE);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(14), dp(11), dp(14), dp(11));
        button.setBackground(round(ACCENT, 12));
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(-1, -2);
        buttonParams.topMargin = dp(16);
        panel.addView(button, buttonParams);
        button.setOnClickListener(v -> {
            dialog.dismiss();
            if (action != null) action.run();
        });
        dialog.setContentView(panel);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - dp(36), dp(440)),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private void showDeviceOwnerProvisioningHelp() {
        String command = "adb shell dpm set-device-owner app.qrierrapps.m/app.qrierr.launcher.QRierrDeviceAdminReceiver";
        showLauncherInfoPanel(isIndonesian() ? "Aktivasi Freeze" : "Enable App Freeze",
            (isIndonesian()
                ? "Android hanya mengizinkan Device Owner atau Profile Owner membekukan aplikasi. Jalankan perintah berikut melalui Android Platform Tools setelah mengaktifkan USB debugging. Biasanya perangkat harus belum disiapkan atau di-reset pabrik:"
                : "Android only allows a Device Owner or Profile Owner to suspend apps. Run this command using Android Platform Tools after enabling USB debugging. The device usually must be unprovisioned or factory-reset:")
                + "\n\n" + command
                + "\n\n" + (isIndonesian()
                    ? "QRierrM tidak dapat menjalankan perintah ini sendiri."
                    : "QRierrM cannot execute this command itself."),
            isIndonesian() ? "Mengerti" : "Got it", null);
    }

    private void openFreezeControls(ResolveInfo app) {
        if (app == null || app.activityInfo == null) {
            showMessage(isIndonesian() ? "Aplikasi tidak ditemukan." : "Application was not found.");
            return;
        }
        if (Build.VERSION.SDK_INT < 24) {
            showMessage("App suspension requires Android 7.0 or newer.");
            return;
        }
        android.app.admin.DevicePolicyManager policy =
            (android.app.admin.DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
        boolean managedOwner = policy != null && (policy.isDeviceOwnerApp(getPackageName())
            || policy.isProfileOwnerApp(getPackageName()));
        if (!managedOwner) {
            boolean shizukuReady = false;
            try {
                shizukuReady = isShizukuReady();
            } catch (Exception ignored) { }
            if (shizukuReady) {
                requestShizukuFreeze(app.activityInfo.packageName, !isPackageFrozen(app.activityInfo.packageName));
            } else {
                new AnimatedAlertDialogBuilder()
                    .setTitle(isIndonesian() ? "Pilih metode Freeze" : "Choose Freeze method")
                    .setMessage(isIndonesian()
                        ? "Gunakan Shizuku (lebih sederhana) atau aktifkan QRierrM sebagai Device Owner/Profile Owner."
                        : "Use Shizuku (simpler) or provision QRierrM as Device Owner/Profile Owner.")
                    .setPositiveButton("Shizuku", (dialog, which) -> {
                        pendingShizukuPackage = app.activityInfo.packageName;
                        pendingShizukuSuspend = !isPackageFrozen(app.activityInfo.packageName);
                        connectShizuku();
                    })
                    .setNeutralButton(isIndonesian() ? "Panduan Device Owner" : "Device Owner guide",
                        (dialog, which) -> showDeviceOwnerProvisioningHelp())
                    .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
                    .show();
            }
            return;
        }
        boolean frozen = isPackageFrozen(app.activityInfo.packageName);
        try {
            String[] failed = policy.setPackagesSuspended(
                new android.content.ComponentName(this, QRierrDeviceAdminReceiver.class),
                new String[]{app.activityInfo.packageName}, !frozen);
            if (failed != null && failed.length > 0) {
                showMessage((isIndonesian() ? "Android menolak membekukan aplikasi: " :
                    "Android refused to suspend: ") + android.text.TextUtils.join(", ", failed));
                return;
            }
            boolean nowFrozen = isPackageFrozen(app.activityInfo.packageName);
            if (nowFrozen == frozen) {
                showMessage(isIndonesian()
                    ? "Status Freeze tidak berubah. Android mungkin melindungi aplikasi sistem ini."
                    : "Freeze state did not change. Android may protect this system package.");
                return;
            }
            showMessage(frozen
                ? (isIndonesian() ? "Aplikasi berhasil di-unfreeze." : "App unfrozen.")
                : (isIndonesian() ? "Aplikasi berhasil di-freeze." : "App frozen."));
            showFreezerLimits();
        } catch (SecurityException e) {
            showMessage("Android denied package suspension. QRierrM must be device owner.");
        } catch (Exception e) {
            showMessage("Could not change the app's frozen state.");
        }
    }

    private void openAppInfo(ResolveInfo app) {
        Intent intent = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(android.net.Uri.parse("package:" + app.activityInfo.packageName));
        try { startActivity(intent); }
        catch (Exception e) { showMessage("Android could not open App Info for this application."); }
    }

    private void requestSettingsReset() {
        int base = prefs.uiBackgroundColor();
        int surface = Color.argb(uiBackgroundAlpha(), Color.red(base), Color.green(base), Color.blue(base));
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(36,32,28);
        android.app.Dialog dialog = new android.app.Dialog(this);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(16), dp(18), dp(14));
        GradientDrawable background = round(surface, 20);
        background.setStroke(uiOutlineStroke(), ACCENT);
        panel.setBackground(background);
        TextView title = label(isIndonesian() ? "Reset Pengaturan?" : "Reset Settings?", 18, true, ACCENT);
        panel.addView(title);
        TextView message = label(isIndonesian()
            ? "Semua pengaturan launcher dikembalikan ke nilai awal. Bahasa, mode, dan wallpaper tetap dipertahankan."
            : "Launcher settings return to their defaults. Your language, mode, and wallpapers are preserved.", 13, false, ink);
        message.setPadding(0, dp(10), 0, dp(14));
        panel.addView(message);
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        TextView cancel = label(isIndonesian() ? "Batal" : "Cancel", 14, true, ink);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(16), dp(10), dp(16), dp(10));
        actions.addView(cancel);
        TextView confirm = label(isIndonesian() ? "Reset" : "Reset", 14, true, Color.WHITE);
        confirm.setGravity(Gravity.CENTER);
        confirm.setPadding(dp(18), dp(10), dp(18), dp(10));
        confirm.setBackground(round(ACCENT, 12));
        LinearLayout.LayoutParams confirmParams = new LinearLayout.LayoutParams(-2, -2);
        confirmParams.leftMargin = dp(8);
        actions.addView(confirm, confirmParams);
        panel.addView(actions);
        cancel.setOnClickListener(v -> dialog.dismiss());
        confirm.setOnClickListener(v -> {
            dialog.dismiss();
            if (!prefs.resetSettingsPreservingWallpaper()) {
                showMessage(isIndonesian() ? "Pengaturan gagal direset." : "Settings could not be reset.");
                return;
            }
            settingsAuthenticated = false;
            settingsScrollY = 0;
            // Reset preserves wallpaper preferences. Keep the decoded wallpaper frames
            // alive as well; discarding/recycling them here forced an unnecessary decode
            // when leaving Settings and produced a visible flash on Home.
            cachedBorderUri = null;
            // Existing ImageViews may still hold drawables backed by this bitmap.
            // Never recycle it during a Settings transition; replace their drawables
            // first so Android cannot render a recycled bitmap on the next frame.
            cachedBorderBitmap = null;
            refreshIconDecorationInAttachedWorkspace();
            showSettings();
        });
        dialog.setContentView(panel);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - dp(36), dp(440)),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private void requestLauncherUninstall() {
        showLauncherInfoPanel("Uninstall QRierrM?",
            isIndonesian()
                ? "Android akan meminta konfirmasi untuk menghapus QRierrM."
                : "Android will ask you to confirm removal of QRierrM.",
            isIndonesian() ? "Lanjutkan" : "Continue", () -> {
                pendingUninstallPackage = getPackageName();
                requestDeviceCredential(4115, isIndonesian() ? "Verifikasi untuk uninstall QRierrM" : "Verify to uninstall QRierrM");
            });
    }

    private void requestUninstall(ResolveInfo app) {
        if (getPackageName().equals(app.activityInfo.packageName)) {
            showMessage(isIndonesian()
                ? "QRierrM tidak dapat menghapus dirinya sendiri dari App Manager."
                : "QRierrM cannot uninstall itself from its own App Manager.");
            return;
        }
        new AnimatedAlertDialogBuilder()
            .setTitle(isIndonesian() ? "Hapus aplikasi?" : "Uninstall application?")
            .setMessage((isIndonesian() ? "Android akan meminta konfirmasi sistem untuk menghapus " : "Android will ask for system confirmation to uninstall ")
                + appLabel(app) + ".")
            .setNegativeButton(isIndonesian() ? "Batal" : "Cancel", null)
            .setPositiveButton(isIndonesian() ? "Lanjutkan" : "Continue", (dialog, which) -> {
                pendingUninstallPackage = app.activityInfo.packageName;
                requestDeviceCredential(4115, isIndonesian()
                    ? "Verifikasi untuk uninstall " + appLabel(app)
                    : "Verify to uninstall " + appLabel(app));
            }).show();
    }

    private void launchSystemUninstall(String packageName) {
        Intent intent = new Intent(Intent.ACTION_DELETE, android.net.Uri.parse("package:" + packageName));
        try { startActivity(intent); }
        catch (Exception e) { showMessage(isIndonesian()
            ? "Android tidak dapat membuka layar penghapusan aplikasi."
            : "Android could not open the system uninstall screen."); }
    }

    private void openDeviceSecuritySettings() {
        showLauncherInfoPanel(isIndonesian() ? "Keamanan perangkat Android" : "Android device security",
            isIndonesian()
                ? "QRierrM menggunakan metode keamanan yang diatur di Android untuk App Lock dan kunci Settings. Atur PIN, sandi, pola, atau biometrik melalui pengaturan perangkat."
                : "QRierrM uses Android's configured security method for App Lock and Settings lock. Configure a PIN, password, pattern or biometrics in Android Settings.",
            isIndonesian() ? "Buka pengaturan" : "Open settings", () -> {
                try { startActivity(new Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)); }
                catch (Exception e) { showMessage(isIndonesian()
                    ? "Pengaturan keamanan Android tidak tersedia." : "Android security settings are unavailable."); }
            });
    }

    private boolean hasSecureDeviceCredential() {
        android.app.KeyguardManager keyguard = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        return keyguard != null && keyguard.isKeyguardSecure();
    }

    private void requestDeviceCredential(int requestCode, String title) {
        if (!hasSecureDeviceCredential()) {
            showMessage(isIndonesian()
                ? "Atur PIN, pola, atau sandi layar kunci Android terlebih dahulu."
                : "Set a device PIN, pattern or password in Android Settings first.");
            return;
        }
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                android.hardware.biometrics.BiometricPrompt prompt =
                    new android.hardware.biometrics.BiometricPrompt.Builder(this)
                        .setTitle(title)
                        .setSubtitle(isIndonesian()
                            ? "Gunakan sidik jari atau biometrik perangkat."
                            : "Use your device fingerprint or biometric.")
                        .setNegativeButton(isIndonesian() ? "Gunakan PIN / Pola / Sandi" : "Use PIN / Pattern / Password",
                            command -> runOnUiThread(command),
                            (dialog, which) -> launchDeviceCredentialFallback(requestCode, title))
                        .build();
                android.os.CancellationSignal cancellation = new android.os.CancellationSignal();
                prompt.authenticate(cancellation, command -> runOnUiThread(command),
                    new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationSucceeded(
                                android.hardware.biometrics.BiometricPrompt.AuthenticationResult result) {
                            onActivityResult(requestCode, RESULT_OK, null);
                        }
                        @Override public void onAuthenticationError(int errorCode, CharSequence errString) {
                            if (errorCode == 5 || errorCode == 10) {
                                showMessage(isIndonesian() ? "Verifikasi biometrik dibatalkan." :
                                    "Biometric verification was cancelled.");
                            } else if (errorCode != 13) {
                                launchDeviceCredentialFallback(requestCode, title);
                            }
                        }
                    });
                return;
            } catch (Exception ignored) {
                // Fall back to Android's device-credential screen on unsupported biometric hardware.
            }
        }
        launchDeviceCredentialFallback(requestCode, title);
    }

    private void launchDeviceCredentialFallback(int requestCode, String title) {
        android.app.KeyguardManager keyguard = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        Intent credential = keyguard == null ? null : keyguard.createConfirmDeviceCredentialIntent(title,
            isIndonesian() ? "Verifikasi identitas melalui keamanan perangkat." : "Verify your identity using device security.");
        if (credential == null) {
            showMessage(isIndonesian() ? "Verifikasi keamanan perangkat tidak tersedia." :
                "Device credential verification is unavailable.");
            return;
        }
        try { startActivityForResult(credential, requestCode); }
        catch (Exception e) { showMessage(isIndonesian() ? "Tidak dapat membuka verifikasi Android." :
            "Could not open Android device verification."); }
    }

    private void chooseCustomIcon(ResolveInfo app) {
        preserveSettingsOnNextResume = showingSettings || showingAppManager;
        pendingCustomIconPackage = app.activityInfo.packageName;
        Intent pick = wallpaperGalleryIntent();
        try { startActivityForResult(pick, PICK_CUSTOM_ICON_REQUEST); }
        catch (Exception e) { pendingCustomIconPackage = null; showMessage("No compatible image picker is available."); }
    }

    private void chooseIconBorderColor() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("#A47449");
        input.setText(prefs.iconBorderColor());
        new AnimatedAlertDialogBuilder().setTitle(isIndonesian() ? "Warna Border Ikon (HEX)" : "Icon Border Color (HEX)").setView(input)
            .setPositiveButton("Apply", (d, w) -> {
                String value = input.getText().toString().trim();
                try {
                    if (!value.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException();
                    Color.parseColor(value);
                    prefs.setIconBorderColor(value.toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) { showMessage("Enter a valid HEX color, for example #A47449."); }
            }).setNegativeButton("Cancel", null).show();
    }

    private void showFreezerLimits() {
        settingsSubpage = "freezer";
        showingSettings = false;
        showingAppManager = true;
        loadApps();
        int page = prefs.uiBackgroundColor();
        int ink = prefs.isDark() ? Color.WHITE : Color.rgb(38,33,29);
        int muted = prefs.isDark() ? Color.rgb(190,177,164) : Color.rgb(105,91,78);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(18), dp(16), dp(12));
        root.setBackgroundColor(page);
        attachSettingsPage(page);
        TextView header = label("‹      Freezer", 22, true, ink);
        header.setPadding(0, 0, 0, dp(12));
        header.setOnClickListener(v -> showSettings());
        root.addView(header);
        TextView filter = label(showAllFreezerApps
            ? (isIndonesian() ? "Tampilkan yang dibekukan saja" : "Show frozen only")
            : (isIndonesian() ? "Kelola semua aplikasi" : "Manage all apps"), 13, true, ACCENT);
        filter.setGravity(Gravity.CENTER);
        filter.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable filterBg = round(prefs.isDark() ? Color.rgb(39, 34, 30) : Color.WHITE, 14);
        filterBg.setStroke(uiOutlineStroke(), ACCENT);
        filter.setBackground(filterBg);
        filter.setOnClickListener(v -> { showAllFreezerApps = !showAllFreezerApps; showFreezerLimits(); });
        root.addView(filter);
        android.app.admin.DevicePolicyManager policy =
            (android.app.admin.DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
        boolean managed = policy != null && (policy.isDeviceOwnerApp(getPackageName())
            || policy.isProfileOwnerApp(getPackageName()));
        if (!managed) {
            TextView notice = label(isIndonesian()
                ? "Pilih Hubungkan Shizuku untuk metode sederhana, atau gunakan Device Owner/Profile Owner."
                : "Choose Connect Shizuku for the simple method, or use Device Owner/Profile Owner.", 12, false, ACCENT);
            notice.setPadding(0, 0, 0, dp(12));
            root.addView(notice);
            TextView guide = label(isIndonesian() ? "Cara mengaktifkan Device Owner" : "How to enable Device Owner", 13, true, Color.WHITE);
            guide.setGravity(Gravity.CENTER);
            guide.setPadding(dp(12), dp(10), dp(12), dp(10));
            guide.setBackground(round(ACCENT, 12));
            LinearLayout.LayoutParams guideParams = new LinearLayout.LayoutParams(-1, -2);
            guideParams.bottomMargin = dp(10);
            root.addView(guide, guideParams);
            guide.setOnClickListener(v -> showDeviceOwnerProvisioningHelp());
            TextView shizukuConnect = label(isIndonesian() ? "Hubungkan Shizuku" : "Connect Shizuku", 13, true, Color.WHITE);
            shizukuConnect.setGravity(Gravity.CENTER);
            shizukuConnect.setPadding(dp(12), dp(10), dp(12), dp(10));
            shizukuConnect.setBackground(round(ACCENT, 12));
            LinearLayout.LayoutParams shizukuParams = new LinearLayout.LayoutParams(-1, -2);
            shizukuParams.bottomMargin = dp(10);
            root.addView(shizukuConnect, shizukuParams);
            shizukuConnect.setOnClickListener(v -> connectShizuku());
        }
        java.util.List<ResolveInfo> freezerApps = new java.util.ArrayList<>();
        for (ResolveInfo app : apps)
            if (showAllFreezerApps || isPackageFrozen(app.activityInfo.packageName))
                freezerApps.add(app);
        ListView list = new ListView(this);
        list.setDivider(new ColorDrawable(Color.TRANSPARENT));
        list.setDividerHeight(dp(6));
        if (freezerApps.isEmpty()) {
            TextView empty = label(isIndonesian() ? "Belum ada aplikasi yang dibekukan." : "No frozen applications.", 13, false, muted);
            empty.setPadding(dp(8), dp(18), dp(8), dp(18));
            root.addView(empty);
        }
        BaseAdapter freezerAdapter = new BaseAdapter() {
            public int getCount() { return freezerApps.size(); }
            public Object getItem(int position) { return freezerApps.get(position); }
            public long getItemId(int position) { return freezerApps.get(position).activityInfo.packageName.hashCode(); }
            public View getView(int position, View recycled, ViewGroup parent) {
                ResolveInfo app = freezerApps.get(position);
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(10), dp(8), dp(10), dp(8));
                GradientDrawable rowBg = round(prefs.isDark() ? Color.rgb(35, 31, 28) : Color.WHITE, 14);
                rowBg.setStroke(uiOutlineStroke(), ACCENT);
                row.setBackground(rowBg);
                ImageView icon = appIcon(app, 40);
                row.addView(icon);
                TextView name = label(appLabel(app), 14, false, ink);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.leftMargin = dp(12);
                row.addView(name, lp);
                TextView state = label(isPackageFrozen(app.activityInfo.packageName) ? "●" : "○", 18, true, ACCENT);
                row.addView(state);
                row.setOnClickListener(v -> openFreezeControls(app));
                return row;
            }
        };
        list.setAdapter(freezerAdapter);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    private void showMessage(String message) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(16), dp(20), dp(14));
        GradientDrawable surface = (GradientDrawable) uiSurfaceDrawable(18);
        surface.setStroke(uiOutlineStroke(), ACCENT);
        panel.setBackground(surface);
        String lowerMessage = message == null ? "" : message.toLowerCase(Locale.ROOT);
        boolean verificationError = lowerMessage.contains("verifikasi")
            || lowerMessage.contains("verification") || lowerMessage.contains("credential");
        if (verificationError) {
            TextView heading = label("Error", 18, true, ACCENT);
            heading.setPadding(0, 0, 0, dp(8));
            panel.addView(heading);
        }
        TextView body = label(message == null ? "" : message, 14, false,
            prefs.isDark() ? Color.WHITE : Color.rgb(38,33,29));
        body.setLineSpacing(dp(2), 1f);
        panel.addView(body);
        TextView close = label("OK", 14, true, Color.WHITE);
        close.setGravity(Gravity.CENTER);
        close.setPadding(dp(18), dp(9), dp(18), dp(9));
        close.setBackground(round(ACCENT, 12));
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(-2, -2);
        closeParams.gravity = Gravity.END;
        closeParams.topMargin = dp(16);
        panel.addView(close, closeParams);
        AlertDialog dialog = new AnimatedAlertDialogBuilder().setView(panel).create();
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        animateDialogEntrance(dialog);
        if (dialog.getWindow() != null)
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    }

    private boolean isSvgUri(android.net.Uri uri) {
        String type = getContentResolver().getType(uri);
        String value = uri.toString().toLowerCase(Locale.ROOT);
        return "image/svg+xml".equalsIgnoreCase(type) || value.endsWith(".svg");
    }

    private ImageView appIcon(ResolveInfo app, int sizeDp) {
        ImageView image = new ImageView(this);
        configureAppIcon(image, app, sizeDp);
        return image;
    }

    private android.graphics.Bitmap loadBorderBitmap(ImageView target, ResolveInfo app, int sizeDp) {
        String uriValue = prefs.iconBorderImageUri();
        if (uriValue == null) {
            cachedBorderUri = null;
            cachedBorderBitmap = null;
            return null;
        }
        if (!uriValue.equals(cachedBorderUri)) {
            cachedBorderUri = uriValue;
            cachedBorderBitmap = null;
        }
        if (!prefs.iconBorderEnabled()) return null;
        if (cachedBorderBitmap == null && pendingBorderBitmapLoads.add(uriValue)) {
            try {
                iconExecutor.execute(() -> {
                    android.graphics.Bitmap decoded = null;
                    try {
                        android.net.Uri uri = android.net.Uri.parse(uriValue);
                        android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
                        bounds.inJustDecodeBounds = true;
                        try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
                            if (input != null) android.graphics.BitmapFactory.decodeStream(input, null, bounds);
                        }
                        if (bounds.outWidth > 0 && bounds.outHeight > 0
                                && bounds.outWidth <= 8192 && bounds.outHeight <= 8192) {
                            android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
                            options.inSampleSize = Math.max(1,
                                (int)Math.ceil(Math.max(bounds.outWidth, bounds.outHeight) / 512.0));
                            try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
                                if (input != null) decoded = android.graphics.BitmapFactory.decodeStream(input, null, options);
                            }
                        }
                    } catch (Exception error) {
                        android.util.Log.w("QRierrM", "Could not decode custom icon border.", error);
                    }
                    final android.graphics.Bitmap result = decoded;
                    if (result != null) borderMaskFor(result);
                    gestureHandler.post(() -> {
                        pendingBorderBitmapLoads.remove(uriValue);
                        if (!uriValue.equals(prefs.iconBorderImageUri())) {
                            if (result != null && !result.isRecycled()) result.recycle();
                            return;
                        }
                        cachedBorderUri = uriValue;
                        cachedBorderBitmap = result;
                        if (result != null && target != null && app != null
                                && !isFinishing() && app.activityInfo.packageName.equals(target.getTag())) {
                            configureAppIcon(target, app, sizeDp);
                        }
                        if (appAdapter != null) appAdapter.notifyDataSetChanged();
                    });
                });
            } catch (java.util.concurrent.RejectedExecutionException ignored) {
                pendingBorderBitmapLoads.remove(uriValue);
            }
        }
        return cachedBorderBitmap;
    }

    private void refreshIconDecorationInAttachedWorkspace() {
        if (workspacePagerView instanceof ViewGroup)
            refreshIconViews((ViewGroup) workspacePagerView, prefs.iconSizeDp());
        if (appDockFrame instanceof ViewGroup)
            refreshIconViews((ViewGroup) appDockFrame, Math.min(56, prefs.iconSizeDp()));
        if (appAdapter != null) appAdapter.notifyDataSetChanged();
        if (simpleAppListHost != null) simpleAppListHost.invalidate();
    }

    private void refreshIconSizesInAttachedWorkspace() {
        int normalSize = prefs.iconSizeDp();
        if (workspacePagerView instanceof ViewGroup)
            refreshIconViews((ViewGroup) workspacePagerView, normalSize);
        if (appDockFrame instanceof ViewGroup)
            refreshIconViews((ViewGroup) appDockFrame, Math.min(56, normalSize));
        if (simpleAppListHost != null) refreshSimplePresentation();
        if (appAdapter != null) appAdapter.notifyDataSetChanged();
    }

    private void refreshIconViews(ViewGroup parent, int sizeDp) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child instanceof ImageView && child.getParent() instanceof LinearLayout) {
                Object tag = child.getTag();
                ResolveInfo app = tag instanceof String ? findApp((String)tag) : null;
                if (app != null) configureAppIcon((ImageView)child, app, sizeDp);
            }
            if (child instanceof ViewGroup) refreshIconViews((ViewGroup)child, sizeDp);
        }
    }

    private void configureAppIcon(ImageView image, ResolveInfo app, int sizeDp) {
        // Recycled GridView cells must start clean. Never wrap a previously decorated
        // drawable with another border layer on every scroll/rebind.
        image.setImageDrawable(null);
        image.setBackground(null);
        image.setPadding(0, 0, 0, 0);
        image.setLayerType(View.LAYER_TYPE_NONE, null);
        if (Build.VERSION.SDK_INT >= 21) image.setClipToOutline(false);
        String packageName = app.activityInfo.packageName;
        image.setTag(packageName);
        String customUri = null;
        String filename = themeIconPreferences()
            .getString(app.activityInfo.packageName, null);
        if (filename != null) {
            File candidate = new File(themeIconDirectory(), filename);
            if (candidate.isFile()) customUri = android.net.Uri.fromFile(candidate).toString();
        }
        if (customUri != null) {
            Drawable.ConstantState customCached = customIconCache.get(customUri);
            if (customCached == null) {
                // Do not flash Android's green generic placeholder while a custom icon
                // is decoded. The cell stays clean until its real image is ready.
                requestCustomIconLoad(image, app, customUri, sizeDp);
            } else {
                Drawable customDrawable = customCached.newDrawable(getResources()).mutate();
                image.setImageDrawable(customDrawable);
                if (customDrawable instanceof PictureDrawable) image.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
                if (customDrawable instanceof AnimatedImageDrawable) ((AnimatedImageDrawable)customDrawable).start();
            }
        } else {
            Drawable.ConstantState cached = appIconCache.get(packageName);
            if (cached == null) {
                // Avoid the green generic Android placeholder during fast scrolling.
                requestAppIconLoad(image, app, sizeDp);
            } else {
                image.setImageDrawable(cached.newDrawable(getResources()).mutate());
            }
        }
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        final int shape = prefs.iconShape();
        if (shape == 2 && Build.VERSION.SDK_INT >= 26
                && image.getDrawable() instanceof android.graphics.drawable.AdaptiveIconDrawable) {
            android.graphics.drawable.AdaptiveIconDrawable adaptive =
                (android.graphics.drawable.AdaptiveIconDrawable) image.getDrawable();
            Drawable iconBackground = adaptive.getBackground();
            Drawable iconForeground = adaptive.getForeground();
            if (iconBackground != null && iconForeground != null) {
                image.setImageDrawable(new LayerDrawable(new Drawable[]{
                    iconBackground.mutate(), iconForeground.mutate()
                }));
            }
        }
        final float radius = shape == 1 ? dp(sizeDp) / 2f : shape == 2 ? 0f : dp(sizeDp) * 0.22f;
        // Clip the actual drawable, not only the ImageView outline. Some adaptive icons
        // keep their own rounded mask and otherwise remain rounded even in Circle mode.
        if (Build.VERSION.SDK_INT >= 21) image.setClipToOutline(false);
        String borderUri = prefs.iconBorderImageUri();
        android.graphics.Bitmap borderBitmap = loadBorderBitmap(image, app, sizeDp);
        if (image.getDrawable() != null) {
            Drawable iconLayer = image.getDrawable();
            image.setImageDrawable(new ShapeBorderDrawable(iconLayer, borderBitmap, shape, radius));
        }
        if (prefs.iconBorderEnabled() && borderUri == null) {
            GradientDrawable border = new GradientDrawable();
            border.setColor(Color.TRANSPARENT);
            if (shape == 1) border.setShape(GradientDrawable.OVAL);
            else border.setCornerRadius(radius);
            border.setStroke(dp(prefs.iconBorderThicknessDp()), uiColorInt());
            // Keep the full outline inside the ImageView bounds so Dock/list cells
            // cannot clip the right-hand stroke on tight layouts.
            image.setBackground(new android.graphics.drawable.InsetDrawable(border, dp(1)));
            image.setPadding(dp(4), dp(4), dp(4), dp(4));
        }
        // Preserve the parent's LayoutParams subtype (FrameLayout, GridView, etc.).
        // Replacing it with LinearLayout.LayoutParams crashes preview cells when Icon Shape changes.
        ViewGroup.LayoutParams currentParams = image.getLayoutParams();
        if (currentParams != null) {
            currentParams.width = dp(sizeDp);
            currentParams.height = dp(sizeDp);
            image.setLayoutParams(currentParams);
        }
    }

    private String modeName() {
        if (LauncherPrefs.SIMPLE.equals(prefs.mode())) return "Simple Mode";
        
        return "Complete Mode";
    }

    private void applyAdaptiveWhiteSurfaceInk(View view) {
        if (!prefs.isAdaptive()
                || (prefs.wallpaperUri() != null && !prefs.wallpaperUri().isEmpty())
                || (prefs.landscapeWallpaperUri() != null && !prefs.landscapeWallpaperUri().isEmpty())
                || prefs.wallpaperSolidColor() != Color.TRANSPARENT) return;
        applyAdaptiveWhiteSurfaceInk(view, Color.TRANSPARENT);
    }

    private int adaptiveSurfaceColor(Drawable drawable, int fallback) {
        if (drawable == null) return fallback;
        if (drawable instanceof android.graphics.drawable.ColorDrawable)
            return ((android.graphics.drawable.ColorDrawable) drawable).getColor();
        if (drawable instanceof GradientDrawable) {
            android.content.res.ColorStateList colors = ((GradientDrawable) drawable).getColor();
            return colors == null ? fallback : colors.getDefaultColor();
        }
        if (drawable instanceof android.graphics.drawable.InsetDrawable)
            return adaptiveSurfaceColor(((android.graphics.drawable.InsetDrawable) drawable).getDrawable(), fallback);
        if (drawable instanceof android.graphics.drawable.LayerDrawable) {
            android.graphics.drawable.LayerDrawable layers = (android.graphics.drawable.LayerDrawable) drawable;
            for (int i = layers.getNumberOfLayers() - 1; i >= 0; i--) {
                int found = adaptiveSurfaceColor(layers.getDrawable(i), fallback);
                if (found != fallback) return found;
            }
        }
        if (Build.VERSION.SDK_INT >= 21 && drawable instanceof android.graphics.drawable.RippleDrawable) {
            android.graphics.drawable.RippleDrawable ripple = (android.graphics.drawable.RippleDrawable) drawable;
            if (ripple.getNumberOfLayers() > 0) return adaptiveSurfaceColor(ripple.getDrawable(0), fallback);
        }
        return fallback;
    }

    private void applyAdaptiveWhiteSurfaceInk(View view, int inheritedSurface) {
        int surfaceColor = adaptiveSurfaceColor(view.getBackground(), inheritedSurface);
        if (view instanceof TextView && surfaceColor != Color.TRANSPARENT
                && Color.red(surfaceColor) >= 238
                && Color.green(surfaceColor) >= 238
                && Color.blue(surfaceColor) >= 238) {
            ((TextView) view).setTextColor(colorInt(prefs.uiFontColor(), Color.rgb(126, 78, 43)));
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++)
                applyAdaptiveWhiteSurfaceInk(group.getChildAt(i), surfaceColor);
        }
    }

    private TextView label(String text, int size, boolean bold, int color) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        int resolvedTextColor = color;
        // UI Font Color replaces ordinary foreground/muted text, while preserving
        // explicit accent and white-on-accent button labels.
        if (prefs != null && (color == foreground
                || color == Color.rgb(35, 31, 27)
                || color == Color.rgb(38, 33, 29)
                || color == Color.LTGRAY || color == Color.DKGRAY)) {
            resolvedTextColor = colorInt(prefs.uiFontColor(), color);
        }
        v.setTextColor(resolvedTextColor);
        if (customLauncherTypeface != null)
            v.setTypeface(Typeface.create(customLauncherTypeface, bold ? Typeface.BOLD : Typeface.NORMAL));
        else if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return v;
    }

    private int uiOutlineStroke() {
        return prefs != null && prefs.uiOutlineEnabled() ? dp(prefs.uiOutlineThicknessDp()) : 0;
    }

    private int uiColorInt() {
        try { return Color.parseColor(prefs == null ? "#A47449" : prefs.uiColor()); }
        catch (Exception ignored) { return ACCENT; }
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        if (prefs != null && (color & 0x00FFFFFF) == (prefs.uiBackgroundColor() & 0x00FFFFFF)) {
            int alpha = prefs.uiBackgroundOpacity() * 255 / 100;
            color = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
        }
        d.setColor(color);
        int effectiveRadius = prefs != null && prefs.uiCornerShape() == 1 ? 0 : radius;
        d.setCornerRadius(dp(effectiveRadius));
        return d;
    }

    private int dp(int value) { return (int)(value * getResources().getDisplayMetrics().density + 0.5f); }
    private int dp(float value) { return (int)(value * getResources().getDisplayMetrics().density + 0.5f); }

    private static final class AppRowHolder {
        final ImageView icon;
        final TextView name;
        AppRowHolder(ImageView icon, TextView name) { this.icon = icon; this.name = name; }
    }

    private static final class ManagerRowHolder {
        final ImageView icon;
        final TextView name;
        final TextView[] actions;
        ManagerRowHolder(ImageView icon, TextView name, TextView[] actions) {
            this.icon = icon; this.name = name; this.actions = actions;
        }
    }

    private String appLabel(ResolveInfo app) {
        if (app == null || app.activityInfo == null) return "";
        String packageName = app.activityInfo.packageName;
        String cached = appLabelCache.get(packageName);
        if (cached != null) return cached;
        String label;
        try {
            CharSequence loaded = app.loadLabel(getPackageManager());
            label = loaded == null ? packageName : loaded.toString();
        } catch (Exception ignored) { label = packageName; }
        appLabelCache.put(packageName, label);
        return label;
    }

    private void requestCustomIconLoad(ImageView target, ResolveInfo app, String uriValue, int sizeDp) {
        if (app == null || app.activityInfo == null || uriValue == null) return;
        if (!pendingCustomIconLoads.add(uriValue)) return;
        try {
            iconExecutor.execute(() -> {
                Drawable.ConstantState state = null;
                try {
                    android.net.Uri uri = android.net.Uri.parse(uriValue);
                    Drawable decoded;
                    if (isSvgUri(uri)) {
                        try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
                            if (input == null) throw new java.io.IOException("Cannot read SVG icon.");
                            SVG svg = SVG.getFromInputStream(input);
                            if (svg == null) throw new java.io.IOException("Invalid SVG icon.");
                            decoded = new PictureDrawable(svg.renderToPicture());
                        }
                    } else {
                        android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
                        bounds.inJustDecodeBounds = true;
                        try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
                            if (input == null) throw new java.io.IOException("Cannot read custom icon.");
                            android.graphics.BitmapFactory.decodeStream(input, null, bounds);
                        }
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0)
                            throw new java.io.IOException("Unsupported custom icon image.");
                        int targetPixels = Math.max(48, dp(sizeDp) * 2);
                        int sample = 1;
                        while (bounds.outWidth / sample > targetPixels * 2
                                || bounds.outHeight / sample > targetPixels * 2) sample *= 2;
                        android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
                        options.inSampleSize = sample;
                        options.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888;
                        android.graphics.Bitmap bitmap;
                        try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
                            if (input == null) throw new java.io.IOException("Cannot read custom icon.");
                            bitmap = android.graphics.BitmapFactory.decodeStream(input, null, options);
                        }
                        if (bitmap == null) throw new java.io.IOException("Custom icon decode failed.");
                        decoded = new android.graphics.drawable.BitmapDrawable(getResources(), bitmap);
                    }
                    state = decoded.getConstantState();
                    if (state != null) customIconCache.put(uriValue, state);
                } catch (Exception error) {
                    android.util.Log.w("QRierrM", "Could not decode custom icon.", error);
                } finally {
                    pendingCustomIconLoads.remove(uriValue);
                }
                if (state != null) {
                    gestureHandler.post(() -> {
                        if (!isFinishing() && app.activityInfo.packageName.equals(target.getTag())) {
                            configureAppIcon(target, app, sizeDp);
                        }
                    });
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            pendingCustomIconLoads.remove(uriValue);
        }
    }

    private void requestAppIconLoad(ImageView target, ResolveInfo app, int sizeDp) {
        if (app == null || app.activityInfo == null) return;
        final String packageName = app.activityInfo.packageName;
        if (!pendingAppIconLoads.add(packageName)) return;
        try {
            iconExecutor.execute(() -> {
                try {
                    Drawable loaded = safeAppIcon(app);
                    Drawable.ConstantState state = loaded == null ? null : loaded.getConstantState();
                    if (state != null) appIconCache.put(packageName, state);
                } catch (Exception error) {
                    android.util.Log.w("QRierrM", "Could not preload app icon: " + packageName, error);
                } finally {
                    pendingAppIconLoads.remove(packageName);
                }
                gestureHandler.post(() -> {
                    if (!isFinishing() && packageName.equals(target.getTag())) {
                        configureAppIcon(target, app, sizeDp);
                    }
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            pendingAppIconLoads.remove(packageName);
        }
    }

    private Drawable safeAppIcon(ResolveInfo app) {
        try {
            Drawable icon = app == null ? null : app.loadIcon(getPackageManager());
            if (icon != null) return icon;
        } catch (Exception ignored) { }
        return null;
    }

    private void bindAppIcon(ImageView image, ResolveInfo app, int sizeDp) {
        configureAppIcon(image, app, sizeDp);
    }

    private final class AppAdapter extends BaseAdapter {
        private final boolean grid;
        private final int color;
        private final int iconSize;
        private final int cellHeight;
        AppAdapter(boolean grid, int color) { this(grid, color, prefs.iconSizeDp(), 0); }
        AppAdapter(boolean grid, int color, int iconSize) { this(grid, color, iconSize, 0); }
        AppAdapter(boolean grid, int color, int iconSize, int cellHeight) {
            this.grid = grid; this.color = color; this.iconSize = iconSize; this.cellHeight = cellHeight;
        }
        public int getCount() { return visibleApps.size(); }
        public Object getItem(int p) { return visibleApps.get(p); }
        public long getItemId(int p) { return visibleApps.get(p).activityInfo.packageName.hashCode() & 0xffffffffL; }
        public boolean hasStableIds() { return true; }
        public View getView(int p, View convert, ViewGroup parent) {
            ResolveInfo app = visibleApps.get(p);
            LinearLayout cell;
            ImageView icon;
            TextView name;
            if (convert instanceof LinearLayout && convert.getTag() instanceof AppRowHolder) {
                cell = (LinearLayout) convert;
                AppRowHolder holder = (AppRowHolder) cell.getTag();
                icon = holder.icon;
                name = holder.name;
            } else {
                cell = new LinearLayout(MainActivity.this);
                cell.setGravity(Gravity.CENTER);
                cell.setOrientation(grid ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
                cell.setPadding(dp(4), dp(2), dp(4), dp(2));
                if (grid && cellHeight > 0) cell.setMinimumHeight(dp(cellHeight));
                icon = new ImageView(MainActivity.this);
                icon.setLayoutParams(new LinearLayout.LayoutParams(dp(iconSize), dp(iconSize)));
                cell.addView(icon);
                name = label("", 12, false, color);
                name.setGravity(grid ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
                name.setMaxLines(2);
                LinearLayout.LayoutParams nameParams = grid
                    ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (grid) nameParams.topMargin = dp(5); else nameParams.leftMargin = dp(12);
                cell.addView(name, nameParams);
                cell.setTag(new AppRowHolder(icon, name));
            }
            cell.setOrientation(grid ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            cell.setGravity(grid ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
            if (grid && cellHeight > 0) cell.setLayoutParams(new GridView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(cellHeight)));
            bindAppIcon(icon, app, iconSize);
            boolean hiddenPreview = showingHiddenSimpleApps && prefs.isHidden(app.activityInfo.packageName);
            icon.setAlpha(hiddenPreview ? 0.48f : 1f);
            name.setAlpha(hiddenPreview ? 0.58f : 1f);
            name.setText(appLabel(app));
            attachAppDragGesture(icon, app);
            attachAppDragGesture(name, app);
            cell.setOnClickListener(v -> launch(app));
            cell.setOnLongClickListener(v -> { appOptions(app, cell); return true; });
            cell.setOnDragListener((v, event) -> {
                if (event.getAction() == android.view.DragEvent.ACTION_DROP && event.getClipData() != null
                        && event.getClipData().getItemCount() > 0) {
                    CharSequence dropped = event.getClipData().getItemAt(0).getText();
                    String packageName = dropped == null ? "" : dropped.toString();
                    if (!packageName.equals(app.activityInfo.packageName)) {
                        String folder = prefs.folderFor(app.activityInfo.packageName);
                        if (folder.isEmpty()) {
                            String nameValue = uniqueFolderName(appLabel(app));
                            if (!assignPackagesToFolder(nameValue, packageName, app.activityInfo.packageName)) return true;
                        } else if (!assignPackagesToFolder(folder, packageName)) return true;
                        refreshVisibleAppsWithoutFlicker();
                    }
                    return true;
                }
                return true;
            });
            return cell;
        }
    }
}