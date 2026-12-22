package app.qrierr.launcher;

import android.content.Context;
import android.content.SharedPreferences;

final class LauncherPrefs {
    static final String SIMPLE = "simple";
    static final String COMPLETE = "complete";
    static final String EXTENDED = "extended";
    private static final String FILE = "qrierr_launcher";
    private final SharedPreferences prefs;

    LauncherPrefs(Context context) {
        prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    String mode() { return prefs.getString("mode", ""); }
    String language() { return prefs.getString("language", "en"); }
    void setLanguage(String value) { prefs.edit().putString("language", value).apply(); }
    String language() { return prefs.getString("language", "en"); }
    void setLanguage(String value) { prefs.edit().putString("language", value).apply(); }
    void setMode(String mode) { prefs.edit().putString("mode", mode).apply(); }
    boolean isDark() { return prefs.getBoolean("dark", true); }
    void setDark(boolean dark) { prefs.edit().putBoolean("dark", dark).apply(); }
    String orientation() { return prefs.getString("orientation", "vertical"); }
    void setOrientation(String value) { prefs.edit().putString("orientation", value).apply(); }
    String presentation() { return prefs.getString("presentation", "grid"); }
    void setPresentation(String value) { prefs.edit().putString("presentation", value).apply(); }
    String sorting() { return prefs.getString("sorting", "name"); }
    void setSorting(String value) { prefs.edit().putString("sorting", value).apply(); }
    int tileShape() { return prefs.getInt("tile_shape", 0); }
    void setTileShape(int value) { prefs.edit().putInt("tile_shape", value).apply(); }
    boolean isAppLocked(String packageName) { return prefs.getBoolean("locked_" + packageName, false); }
    void setAppLocked(String packageName, boolean locked) { prefs.edit().putBoolean("locked_" + packageName, locked).apply(); }
    boolean iconBorderEnabled() { return prefs.getBoolean("icon_border_enabled", true); }
    void setIconBorderEnabled(boolean enabled) { prefs.edit().putBoolean("icon_border_enabled", enabled).apply(); }
    String iconBorderColor() { return prefs.getString("icon_border_color", "#A47449"); }
    void setIconBorderColor(String color) { prefs.edit().putString("icon_border_color", color).apply(); }
    int iconShape() { return prefs.getInt("icon_shape", 0); }
    void setIconShape(int shape) { prefs.edit().putInt("icon_shape", shape).apply(); }
    String customIconUri(String packageName) { return prefs.getString("custom_icon_" + packageName, null); }
    void setCustomIconUri(String packageName, String uri) { prefs.edit().putString("custom_icon_" + packageName, uri).apply(); }
    boolean isHidden(String packageName) { return prefs.getBoolean("hidden_" + packageName, false); }
    void setHidden(String packageName, boolean hidden) { prefs.edit().putBoolean("hidden_" + packageName, hidden).apply(); }
}
