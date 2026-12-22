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
}
