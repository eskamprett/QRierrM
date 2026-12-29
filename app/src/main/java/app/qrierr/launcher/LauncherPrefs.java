package app.qrierr.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

final class LauncherPrefs {
    static final String SIMPLE = "simple";
    static final String COMPLETE = "complete";
    static final String EXTENDED = "extended";
    private static final String FILE = "qrierr_launcher";
    private final Context context;
    private final SharedPreferences prefs;
    private String adaptiveColorSource;
    private int adaptiveColorCache = android.graphics.Color.TRANSPARENT;

    LauncherPrefs(Context context) {
        this.context = context.getApplicationContext();
        prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        // Slide was the legacy default. Migrate that untouched default to Zoom once;
        // a later explicit user choice is then preserved across app updates.
        if (!prefs.getBoolean("simple_transition_zoom_default_migrated", false)) {
            String previous = prefs.getString("simple_page_transition", null);
            SharedPreferences.Editor migration = prefs.edit()
                .putBoolean("simple_transition_zoom_default_migrated", true);
            if (previous == null || "slide".equals(previous))
                migration.putString("simple_page_transition", "zoom");
            migration.apply();
        }
    }

    private SharedPreferences modePrefs() {
        String activeMode = prefs.getString("mode", SIMPLE);
        String suffix = COMPLETE.equals(activeMode) ? "complete" : "simple";
        return context.getSharedPreferences("qrierr_mode_" + suffix, Context.MODE_PRIVATE);
    }

    String mode() { return prefs.getString("mode", ""); }
    String language() { return prefs.getString("language", "system"); }
    void setLanguage(String value) { prefs.edit().putString("language", value).apply(); }
    void setMode(String mode) { prefs.edit().putString("mode", mode).apply(); }
    static final int APPEARANCE_DARK = 0;
    static final int APPEARANCE_LIGHT = 1;
    static final int APPEARANCE_ADAPTIVE = 2;
    int appearanceMode() {
        if (prefs.contains("appearance_mode"))
            return Math.max(APPEARANCE_DARK, Math.min(APPEARANCE_ADAPTIVE,
                prefs.getInt("appearance_mode", APPEARANCE_DARK)));
        return prefs.getBoolean("dark", true) ? APPEARANCE_DARK : APPEARANCE_LIGHT;
    }
    void setAppearanceMode(int mode) {
        int safe = Math.max(APPEARANCE_DARK, Math.min(APPEARANCE_ADAPTIVE, mode));
        prefs.edit().putInt("appearance_mode", safe)
            .putBoolean("dark", safe != APPEARANCE_LIGHT).apply();
    }
    boolean isAdaptive() { return appearanceMode() == APPEARANCE_ADAPTIVE; }
    boolean isDark() {
        if (appearanceMode() == APPEARANCE_DARK) return true;
        if (appearanceMode() == APPEARANCE_LIGHT) return false;
        int sample = adaptiveWallpaperColor();
        if (sample == android.graphics.Color.TRANSPARENT) return true;
        double luminance = 0.2126 * android.graphics.Color.red(sample)
            + 0.7152 * android.graphics.Color.green(sample)
            + 0.0722 * android.graphics.Color.blue(sample);
        return luminance < 142;
    }
    void setDark(boolean dark) { setAppearanceMode(dark ? APPEARANCE_DARK : APPEARANCE_LIGHT); }
    private int adaptiveWallpaperColor() {
        String source = prefs.getString("wallpaper_uri", null);
        if (source == null || source.isEmpty())
            source = prefs.getString("landscape_wallpaper_uri", null);
        if (source == null || source.isEmpty()) {
            int solid = prefs.getInt("wallpaper_solid_color", android.graphics.Color.TRANSPARENT);
            return solid == android.graphics.Color.TRANSPARENT ? android.graphics.Color.TRANSPARENT : solid;
        }
        if (source.equals(adaptiveColorSource)) return adaptiveColorCache;
        java.io.InputStream input = null;
        android.graphics.Bitmap bitmap = null;
        try {
            android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
            options.inSampleSize = 16;
            input = context.getContentResolver().openInputStream(android.net.Uri.parse(source));
            if (input == null) return android.graphics.Color.TRANSPARENT;
            bitmap = android.graphics.BitmapFactory.decodeStream(input, null, options);
            if (bitmap == null) return android.graphics.Color.TRANSPARENT;
            long red = 0, green = 0, blue = 0, count = 0;
            int stepX = Math.max(1, bitmap.getWidth() / 32);
            int stepY = Math.max(1, bitmap.getHeight() / 32);
            for (int y = 0; y < bitmap.getHeight(); y += stepY) {
                for (int x = 0; x < bitmap.getWidth(); x += stepX) {
                    int pixel = bitmap.getPixel(x, y);
                    red += android.graphics.Color.red(pixel);
                    green += android.graphics.Color.green(pixel);
                    blue += android.graphics.Color.blue(pixel);
                    count++;
                }
            }
            adaptiveColorSource = source;
            adaptiveColorCache = count == 0 ? android.graphics.Color.TRANSPARENT
                : android.graphics.Color.rgb((int)(red / count), (int)(green / count), (int)(blue / count));
            return adaptiveColorCache;
        } catch (Exception ignored) {
            return android.graphics.Color.TRANSPARENT;
        } finally {
            try { if (input != null) input.close(); } catch (Exception ignored) {}
            if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
        }
    }
    String orientation() { return prefs.getString("orientation", "vertical"); }
    void setOrientation(String value) { prefs.edit().putString("orientation", value).apply(); }
    String presentation() { return prefs.getString("presentation", "grid"); }
    void setPresentation(String value) { prefs.edit().putString("presentation", value).apply(); }
    String sorting() { return prefs.getString("sorting", "name"); }
    void setSorting(String value) { prefs.edit().putString("sorting", value).apply(); }
    int tileShape() { return prefs.getInt("tile_shape", 0); }
    void setTileShape(int value) { prefs.edit().putInt("tile_shape", value).apply(); }
    boolean isAppLocked(String packageName) { return prefs.getBoolean("locked_" + packageName, false); }
    boolean isSettingsLockEnabled() { return prefs.getBoolean("settings_lock_enabled", false); }
    boolean setSettingsLockEnabled(boolean enabled) {
        return prefs.edit().putBoolean("settings_lock_enabled", enabled).commit();
    }
    boolean clearAllAppLocks() {
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : prefs.getAll().keySet()) if (key.startsWith("locked_")) editor.remove(key);
        return editor.commit();
    }
    boolean setAppLocked(String packageName, boolean locked) {
        if (packageName == null || packageName.trim().isEmpty()) return false;
        return prefs.edit().putBoolean("locked_" + packageName, locked).commit();
    }
    boolean iconBorderEnabled() { return prefs.getBoolean("icon_border_enabled", false); }
    void setIconBorderEnabled(boolean enabled) { prefs.edit().putBoolean("icon_border_enabled", enabled).apply(); }
    float iconBorderThicknessDp() { return uiOutlineThicknessDp(); }
    void setIconBorderThicknessDp(int value) {
        setUiOutlineThicknessDp(Math.max(1, Math.min(7, value)));
    }
    String iconBorderColor() { return prefs.getString("icon_border_color", "#A47449"); }
    void setIconBorderColor(String color) { prefs.edit().putString("icon_border_color", color).apply(); }
    String uiColor() {
        // Adaptive keeps wallpaper-derived colors as its default, but explicit
        // user-selected UI Color must take precedence until changed again.
        if (isAdaptive() && prefs.contains("ui_color"))
            return prefs.getString("ui_color", "#F3E7D9");
        if (isAdaptive()) {
            int wallpaper = adaptiveWallpaperColor();
            if (wallpaper != android.graphics.Color.TRANSPARENT) {
                float[] hsv = new float[3];
                android.graphics.Color.colorToHSV(wallpaper, hsv);
                hsv[1] = Math.max(0.28f, Math.min(0.62f, hsv[1] * 0.78f));
                hsv[2] = isDark() ? Math.min(0.88f, Math.max(0.58f, hsv[2] + 0.24f))
                    : Math.max(0.28f, Math.min(0.58f, hsv[2] - 0.18f));
                return String.format(java.util.Locale.ROOT, "#%06X", 0xFFFFFF & android.graphics.Color.HSVToColor(hsv));
            }
            return "#F3E7D9";
        }
        return prefs.getString("ui_color", prefs.getString("icon_border_color", "#A47449"));
    }
    void setUiColor(String color) { prefs.edit().putString("ui_color", color).apply(); }
    String uiFontColor() {
        if (prefs.contains("ui_font_color")) return prefs.getString("ui_font_color", "#7E4E2B");
        if (isAdaptive()) {
            int wallpaper = adaptiveWallpaperColor();
            if (wallpaper == android.graphics.Color.TRANSPARENT) return "#7E4E2B";
            double luminance = 0.2126 * android.graphics.Color.red(wallpaper)
                + 0.7152 * android.graphics.Color.green(wallpaper)
                + 0.0722 * android.graphics.Color.blue(wallpaper);
            return luminance >= 150 ? "#4A3020" : "#F5EBDD";
        }
        return isDark() ? "#F5EBDD" : "#302820";
    }
    boolean hasUiFontColor() { return prefs.contains("ui_font_color"); }
    void setUiFontColor(String color) {
        prefs.edit().putString("ui_font_color", color).apply();
    }
    boolean uiOutlineEnabled() { return prefs.getBoolean("ui_outline_enabled", true); }
    void setUiOutlineEnabled(boolean enabled) { prefs.edit().putBoolean("ui_outline_enabled", enabled).apply(); }
    float uiOutlineThicknessDp() {
        float legacy = prefs.contains("ui_outline_thickness_dp")
            ? prefs.getInt("ui_outline_thickness_dp", 2) : 1.5f;
        return Math.max(1f, Math.min(7f, prefs.getFloat("ui_outline_thickness_dp_v2", legacy)));
    }
    void setUiOutlineThicknessDp(float value) {
        prefs.edit().putFloat("ui_outline_thickness_dp_v2", Math.max(1f, Math.min(7f, value))).apply();
    }
    int uiCornerShape() { return Math.max(0, Math.min(1, prefs.getInt("ui_corner_shape", 0))); }
    void setUiCornerShape(int value) { prefs.edit().putInt("ui_corner_shape", Math.max(0, Math.min(1, value))).apply(); }
    String popupAnimation() { return prefs.getString("popup_animation", "zoom"); }
    void setPopupAnimation(String value) {
        if (!"none".equals(value) && !"fade".equals(value) && !"slide".equals(value)) value = "zoom";
        prefs.edit().putString("popup_animation", value).apply();
    }
    int uiBackgroundBaseColor() {
        // In Adaptive mode an explicit selection overrides the wallpaper-derived
        // base color; brightness remains a separate, live adjustment.
        if (isAdaptive() && prefs.contains("ui_background_color"))
            return prefs.getInt("ui_background_color", 0xFF30251D);
        if (isAdaptive()) {
            int wallpaper = adaptiveWallpaperColor();
            if (wallpaper == android.graphics.Color.TRANSPARENT) return 0xFF30251D;
            float[] hsv = new float[3];
            android.graphics.Color.colorToHSV(wallpaper, hsv);
            hsv[1] = Math.min(0.42f, hsv[1] * 0.45f);
            hsv[2] = isDark() ? 0.12f : 0.94f;
            return 0xFF000000 | (android.graphics.Color.HSVToColor(hsv) & 0x00FFFFFF);
        }
        return prefs.getInt("ui_background_color", isDark() ? 0xFF070707 : 0xFFEAE6E0);
    }
    int uiBackgroundBrightness() { return Math.max(0, Math.min(200, prefs.getInt("ui_background_brightness", 100))); }
    int uiBackgroundColor() {
        int base = uiBackgroundBaseColor();
        float factor = uiBackgroundBrightness() / 100f;
        return android.graphics.Color.rgb(
            Math.min(255, Math.round(android.graphics.Color.red(base) * factor)),
            Math.min(255, Math.round(android.graphics.Color.green(base) * factor)),
            Math.min(255, Math.round(android.graphics.Color.blue(base) * factor)));
    }
    void setUiBackgroundColor(int color) { prefs.edit().putInt("ui_background_color", color).apply(); }
    void setUiBackgroundBrightness(int value) { prefs.edit().putInt("ui_background_brightness", Math.max(0, Math.min(200, value))).apply(); }
    int uiBackgroundOpacity() { return Math.max(0, Math.min(100, prefs.getInt("ui_background_opacity", 50))); }
    void setUiBackgroundOpacity(int value) { prefs.edit().putInt("ui_background_opacity", Math.max(0, Math.min(100, value))).apply(); }
    int iconShape() { return Math.max(0, Math.min(2, prefs.getInt("icon_shape", 0))); }
    int iconSizeDp() { return Math.max(24, Math.min(96, prefs.getInt("icon_size_dp", 48))); }
    boolean setIconSizeDp(int size) { return prefs.edit().putInt("icon_size_dp", Math.max(24, Math.min(96, size))).commit(); }
    String iconBorderImageUri() { return prefs.getString("icon_border_image_uri", null); }
    boolean setIconBorderImageUri(String uri) {
        SharedPreferences.Editor editor = prefs.edit();
        if (uri == null) editor.remove("icon_border_image_uri");
        else editor.putString("icon_border_image_uri", uri);
        return editor.commit();
    }
    int dockSurfaceColor() { return prefs.getInt("dock_surface_color", 0xFF070707); }
    void setDockSurfaceColor(int value) { prefs.edit().putInt("dock_surface_color", value).apply(); }
    int dockSurfaceOpacity() { return Math.max(0, Math.min(100, prefs.getInt("dock_surface_opacity", 79))); }
    void setDockSurfaceOpacity(int value) { prefs.edit().putInt("dock_surface_opacity", Math.max(0, Math.min(100, value))).apply(); }
    int searchSurfaceColor() { return prefs.getInt("search_surface_color", 0xFF070707); }
    void setSearchSurfaceColor(int value) { prefs.edit().putInt("search_surface_color", value).apply(); }
    int searchSurfaceOpacity() { return Math.max(0, Math.min(100, prefs.getInt("search_surface_opacity", 79))); }
    void setSearchSurfaceOpacity(int value) { prefs.edit().putInt("search_surface_opacity", Math.max(0, Math.min(100, value))).apply(); }
    String simplePageTransition() {
        String value = prefs.getString("simple_page_transition", "zoom");
        if (!"none".equals(value) && !"fade".equals(value)
                && !"zoom".equals(value) && !"slide".equals(value)) return "zoom";
        return value;
    }
    void setSimplePageTransition(String value) {
        if (!"none".equals(value) && !"fade".equals(value) && !"zoom".equals(value)) value = "slide";
        prefs.edit().putString("simple_page_transition", value).apply();
    }

    boolean resetSettingsPreservingWallpaper() {
        SharedPreferences.Editor editor = prefs.edit().clear();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            String key = entry.getKey();
            if ("mode".equals(key) || "language".equals(key)
                    || "mode_workspace_storage_v1_migrated".equals(key)
                    || key.startsWith("wallpaper_") || key.startsWith("landscape_wallpaper_")
                    || key.startsWith("lock_wallpaper_")) {
                Object value = entry.getValue();
                if (value instanceof String) editor.putString(key, (String) value);
                else if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
                else if (value instanceof Integer) editor.putInt(key, (Integer) value);
                else if (value instanceof Long) editor.putLong(key, (Long) value);
                else if (value instanceof Float) editor.putFloat(key, (Float) value);
                else if (value instanceof Set) {
                    @SuppressWarnings("unchecked")
                    Set<String> values = new HashSet<>((Set<String>) value);
                    editor.putStringSet(key, values);
                }
            }
        }
        // apply() updates the in-memory preferences immediately and persists them off
        // the UI thread. Synchronous commit() here stalled the Settings transition and
        // produced a visible frame hitch/flicker on slower devices.
        editor.apply();
        modePrefs().edit().clear().apply();
        return true;
    }
    String searchPosition() {
        String value = prefs.getString("search_position", "top");
        return "bottom".equals(value) ? "bottom" : "top";
    }
    void setSearchPosition(String value) {
        prefs.edit().putString("search_position", "bottom".equals(value) ? "bottom" : "top").apply();
    }
    String appControlsPosition() { return prefs.getString("app_controls_position", "bottom"); }
    void setAppControlsPosition(String value) {
        if (!"top".equals(value)) value = "bottom";
        prefs.edit().putString("app_controls_position", value).apply();
    }
    String dockPosition() {
        SharedPreferences mode = modePrefs();
        String value = mode.getString("dock_position", "bottom");
        if (!"left".equals(value) && !"right".equals(value)) {
            if (!"bottom".equals(value)) mode.edit().putString("dock_position", "bottom").apply();
            return "bottom";
        }
        return value;
    }
    void setDockPosition(String value) {
        if (!"left".equals(value) && !"right".equals(value)) value = "bottom";
        modePrefs().edit().putString("dock_position", value).apply();
    }
    Set<String> dockApps() { return new HashSet<>(modePrefs().getStringSet("dock_apps", new HashSet<>())); }
    boolean setDockApps(Set<String> packages) {
        if (packages == null || packages.size() > 8) return false;
        return modePrefs().edit().putStringSet("dock_apps", new HashSet<>(packages)).commit();
    }
    void setIconShape(int shape) { prefs.edit().putInt("icon_shape", Math.max(0, Math.min(2, shape))).apply(); }
    String customIconUri(String packageName) { return prefs.getString("custom_icon_" + packageName, null); }
    void setCustomIconUri(String packageName, String uri) { prefs.edit().putString("custom_icon_" + packageName, uri).apply(); }
    boolean isHidden(String packageName) { return modePrefs().getBoolean("hidden_" + packageName, false); }
    boolean setHidden(String packageName, boolean hidden) {
        // Commit visibility before the launcher rebuilds its app list and Dock.
        return modePrefs().edit().putBoolean("hidden_" + packageName, hidden).commit();
    }

    String folderFor(String packageName) { return modePrefs().getString("folder_app_" + packageName, ""); }
    boolean setFolderFor(String packageName, String folder) {
        return setFolderAssignments(java.util.Collections.singletonMap(packageName, folder));
    }
    boolean setFolderAssignments(Map<String, String> assignments) {
        if (assignments == null || assignments.isEmpty()) return false;
        SharedPreferences.Editor editor = modePrefs().edit();
        for (Map.Entry<String, String> item : assignments.entrySet()) {
            String packageName = item.getKey();
            if (packageName == null || packageName.trim().isEmpty()) return false;
            String folder = item.getValue();
            if (folder == null || folder.trim().isEmpty()) editor.remove("folder_app_" + packageName);
            else {
                String normalized = folder.trim();
                if (normalized.length() > 32 || normalized.contains("/") || normalized.contains("\\")) return false;
                editor.putString("folder_app_" + packageName, normalized);
            }
        }
        return editor.commit();
    }
    boolean pruneMissingFolderPackages(Set<String> installedPackages) {
        if (installedPackages == null) return false;
        SharedPreferences mode = modePrefs();
        SharedPreferences.Editor editor = mode.edit();
        boolean changed = false;
        Set<String> remainingFolders = new HashSet<>();
        for (Map.Entry<String, ?> entry : mode.getAll().entrySet()) {
            if (!entry.getKey().startsWith("folder_app_") || !(entry.getValue() instanceof String)) continue;
            String packageName = entry.getKey().substring("folder_app_".length());
            String folder = ((String) entry.getValue()).trim();
            if (!installedPackages.contains(packageName) || folder.isEmpty()) {
                editor.remove(entry.getKey());
                changed = true;
            } else {
                remainingFolders.add(folder);
            }
        }
        Set<String> dock = dockFolders();
        if (dock.retainAll(remainingFolders)) changed = true;
        if (changed) {
            editor.putStringSet("dock_folders", dock);
            return editor.commit();
        }
        return true;
    }

    Set<String> folderNames() {
        Set<String> result = new HashSet<>();
        for (Map.Entry<String, ?> entry : modePrefs().getAll().entrySet()) {
            if (entry.getKey().startsWith("folder_app_") && entry.getValue() instanceof String) {
                String value = ((String) entry.getValue()).trim();
                if (!value.isEmpty()) result.add(value);
            }
        }
        return result;
    }
    Set<String> packagesInFolder(String folder) {
        Set<String> result = new HashSet<>();
        for (Map.Entry<String, ?> entry : modePrefs().getAll().entrySet()) {
            if (entry.getKey().startsWith("folder_app_") && folder.equals(entry.getValue())) {
                result.add(entry.getKey().substring("folder_app_".length()));
            }
        }
        return result;
    }
    boolean renameFolder(String oldName, String newName) {
        if (oldName == null || newName == null || oldName.trim().isEmpty() || newName.trim().isEmpty()) return false;
        String oldValue = oldName.trim();
        String newValue = newName.trim();
        if (newValue.length() > 32 || newValue.contains("/") || newValue.contains("\\")) return false;
        Set<String> names = folderNames();
        if (!names.contains(oldValue)) return false;
        for (String name : names) {
            if (!name.equals(oldValue) && name.equalsIgnoreCase(newValue)) return false;
        }
        if (oldValue.equals(newValue)) return true;
        SharedPreferences mode = modePrefs();
        SharedPreferences.Editor editor = mode.edit();
        for (Map.Entry<String, ?> entry : mode.getAll().entrySet()) {
            if (entry.getKey().startsWith("folder_app_") && oldValue.equals(entry.getValue())) {
                editor.putString(entry.getKey(), newValue);
            }
        }
        Set<String> dock = dockFolders();
        boolean wasDocked = dock.remove(oldValue);
        if (wasDocked) dock.add(newValue);
        editor.putStringSet("dock_folders", dock);
        return editor.commit();
    }
    boolean deleteFolder(String name) {
        if (name == null || name.trim().isEmpty()) return false;
        String target = name.trim();
        SharedPreferences mode = modePrefs();
        SharedPreferences.Editor editor = mode.edit();
        for (Map.Entry<String, ?> entry : mode.getAll().entrySet()) {
            if (entry.getKey().startsWith("folder_app_") && target.equals(entry.getValue())) {
                editor.remove(entry.getKey());
            }
        }
        Set<String> dock = dockFolders();
        dock.remove(target);
        editor.putStringSet("dock_folders", dock);
        return editor.commit();
    }
    Set<String> dockFolders() { return new HashSet<>(modePrefs().getStringSet("dock_folders", new HashSet<>())); }
    boolean setFolderInDock(String folder, boolean enabled) {
        if (folder == null || folder.trim().isEmpty()) return false;
        String normalized = folder.trim();
        if (enabled && !folderNames().contains(normalized)) return false;
        Set<String> values = dockFolders();
        if (enabled) values.add(normalized); else values.remove(normalized);
        return modePrefs().edit().putStringSet("dock_folders", values).commit();
    }
    String customFontPath() { return prefs.getString("custom_launcher_font_path", null); }
    boolean setCustomFontPath(String path) {
        SharedPreferences.Editor editor = prefs.edit();
        if (path == null || path.trim().isEmpty()) editor.remove("custom_launcher_font_path");
        else editor.putString("custom_launcher_font_path", path);
        return editor.commit();
    }

    String wallpaperUri() { return prefs.getString("wallpaper_uri", null); }
    String landscapeWallpaperUri() { return prefs.getString("landscape_wallpaper_uri", null); }
    void setLandscapeWallpaperUri(String value) {
        adaptiveColorSource = null;
        if (value == null) prefs.edit().remove("landscape_wallpaper_uri").apply();
        else prefs.edit().putString("landscape_wallpaper_uri", value).apply();
    }
    int wallpaperSolidColor() { return prefs.getInt("wallpaper_solid_color", 0); }
    void setWallpaperSolidColor(int color) { prefs.edit().putInt("wallpaper_solid_color", color).apply(); }
    void setWallpaperUri(String value) {
        adaptiveColorSource = null;
        if (value == null) prefs.edit().remove("wallpaper_uri").apply();
        else prefs.edit().putString("wallpaper_uri", value).apply();
    }
    int wallpaperDimOpacity() { return prefs.getInt("wallpaper_dim_opacity", 0); }
    void setWallpaperDimOpacity(int value) { prefs.edit().putInt("wallpaper_dim_opacity", Math.max(0, Math.min(100, value))).apply(); }
}
