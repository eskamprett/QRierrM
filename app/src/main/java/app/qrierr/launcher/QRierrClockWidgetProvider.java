package app.qrierr.launcher;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.widget.RemoteViews;

import java.util.Calendar;
import java.util.Date;

/** Lightweight built-in clock widget supplied by QRierrM. */
public final class QRierrClockWidgetProvider extends AppWidgetProvider {
    private static final String ACTION_REFRESH = "app.qrierr.launcher.action.REFRESH_CLOCK";
    private static final long MINUTE_MS = 60_000L;

    @Override public void onEnabled(Context context) {
        super.onEnabled(context);
        scheduleRefresh(context);
    }

    @Override public void onDisabled(Context context) {
        cancelRefresh(context);
        super.onDisabled(context);
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        if (ids == null) return;
        scheduleRefresh(context);
        for (int id : ids) updateOne(context, manager, id, manager.getAppWidgetOptions(id));
    }

    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
            int id, Bundle options) {
        super.onAppWidgetOptionsChanged(context, manager, id, options);
        updateOne(context, manager, id, options);
    }

    @Override public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || Intent.ACTION_LOCALE_CHANGED.equals(action)
                || Intent.ACTION_CONFIGURATION_CHANGED.equals(action)
                || "android.intent.action.TIME_SET".equals(action)
                || "android.intent.action.TIME_FORMAT_CHANGED".equals(action)
                || ACTION_REFRESH.equals(action)) {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            int[] ids = manager.getAppWidgetIds(
                new ComponentName(context, QRierrClockWidgetProvider.class));
            onUpdate(context, manager, ids);
        }
    }

    private void scheduleRefresh(Context context) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) return;
        PendingIntent pending = refreshPendingIntent(context);
        Calendar next = Calendar.getInstance();
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        next.add(Calendar.MINUTE, 1);
        alarms.setRepeating(AlarmManager.RTC, next.getTimeInMillis(), MINUTE_MS, pending);
    }

    private void cancelRefresh(Context context) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pending = refreshPendingIntent(context);
        if (alarms != null) alarms.cancel(pending);
        pending.cancel();
    }

    private PendingIntent refreshPendingIntent(Context context) {
        Intent refresh = new Intent(context, QRierrClockWidgetProvider.class);
        refresh.setAction(ACTION_REFRESH);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (android.os.Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(context, 0, refresh, flags);
    }

    private void updateOne(Context context, AppWidgetManager manager, int id, Bundle options) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_qrierr_clock);
        Date now = new Date();
        boolean use24Hour = DateFormat.is24HourFormat(context);
        views.setTextViewText(R.id.qrierr_clock_time,
            DateFormat.format(use24Hour ? "HH:mm" : "h:mm", now));
        views.setTextViewText(R.id.qrierr_clock_ampm, DateFormat.format("a", now));
        views.setTextViewText(R.id.qrierr_clock_date, DateFormat.format("yyyy, MMMM d", now));
        views.setViewVisibility(R.id.qrierr_clock_ampm,
            use24Hour ? android.view.View.GONE : android.view.View.VISIBLE);
        LauncherPrefs launcherPrefs = new LauncherPrefs(context);
        int background = launcherPrefs.uiBackgroundColor();
        // Match the actual global UI Background Color and transparency setting.
        int opacity = launcherPrefs.uiBackgroundOpacity();
        int surface = android.graphics.Color.argb(
            opacity * 255 / 100,
            android.graphics.Color.red(background),
            android.graphics.Color.green(background),
            android.graphics.Color.blue(background));
        int uiColor;
        try { uiColor = android.graphics.Color.parseColor(launcherPrefs.uiColor()); }
        catch (Exception ignored) { uiColor = 0xFFA47449; }

        // Use ordinary ImageView RemoteViews actions only: custom view setters are
        // not part of the public SDK and caused the previous builds to fail.
        boolean square = launcherPrefs.uiCornerShape() == 1;
        int surfaceDrawable = square
            ? R.drawable.qrierr_clock_surface_square
            : R.drawable.qrierr_clock_surface_rounded;
        // The settings slider supports 1.0dp through 7.0dp in 0.5dp steps.
        // Pick a matching native drawable so RemoteViews renders the exact stroke
        // width without unsupported custom setters or lossy four-level buckets.
        int thicknessTier = Math.max(2, Math.min(14,
            Math.round(launcherPrefs.uiOutlineThicknessDp() * 2f)));
        int outlineDrawable;
        if (square) {
            switch (thicknessTier) {
                case 2: outlineDrawable = R.drawable.qrierr_clock_outline_square_t2; break;
                case 3: outlineDrawable = R.drawable.qrierr_clock_outline_square_t3; break;
                case 4: outlineDrawable = R.drawable.qrierr_clock_outline_square_t4; break;
                case 5: outlineDrawable = R.drawable.qrierr_clock_outline_square_t5; break;
                case 6: outlineDrawable = R.drawable.qrierr_clock_outline_square_t6; break;
                case 7: outlineDrawable = R.drawable.qrierr_clock_outline_square_t7; break;
                case 8: outlineDrawable = R.drawable.qrierr_clock_outline_square_t8; break;
                case 9: outlineDrawable = R.drawable.qrierr_clock_outline_square_t9; break;
                case 10: outlineDrawable = R.drawable.qrierr_clock_outline_square_t10; break;
                case 11: outlineDrawable = R.drawable.qrierr_clock_outline_square_t11; break;
                case 12: outlineDrawable = R.drawable.qrierr_clock_outline_square_t12; break;
                case 13: outlineDrawable = R.drawable.qrierr_clock_outline_square_t13; break;
                default: outlineDrawable = R.drawable.qrierr_clock_outline_square_t14; break;
            }
        } else {
            switch (thicknessTier) {
                case 2: outlineDrawable = R.drawable.qrierr_clock_outline_rounded_t2; break;
                case 3: outlineDrawable = R.drawable.qrierr_clock_outline_rounded_t3; break;
                case 4: outlineDrawable = R.drawable.qrierr_clock_outline_rounded_t4; break;
                case 5: outlineDrawable = R.drawable.qrierr_clock_outline_rounded_t5; break;
                case 6: outlineDrawable = R.drawable.qrierr_clock_outline_rounded_t6; break;
                case 7: outlineDrawable = R.drawable.qrierr_clock_outline_rounded_t7; break;
                case 8: outlineDrawable = R.drawable.qrierr_clock_outline_rounded_t8; break;
                case 9: outlineDrawable = R.drawable.qrierr_clock_outline_rounded_t9; break;
                case 10: outlineDrawable = R.drawable.qrierr_clock_outline_rounded_t10; break;
                case 11: outlineDrawable = R.drawable.qrierr_clock_outline_rounded_t11; break;
                case 12: outlineDrawable = R.drawable.qrierr_clock_outline_rounded_t12; break;
                case 13: outlineDrawable = R.drawable.qrierr_clock_outline_rounded_t13; break;
                default: outlineDrawable = R.drawable.qrierr_clock_outline_rounded_t14; break;
            }
        }
        views.setImageViewResource(R.id.qrierr_clock_surface, surfaceDrawable);
        views.setInt(R.id.qrierr_clock_surface, "setColorFilter", background);
        views.setInt(R.id.qrierr_clock_surface, "setImageAlpha", opacity * 255 / 100);
        views.setImageViewResource(R.id.qrierr_clock_outline, outlineDrawable);
        views.setInt(R.id.qrierr_clock_outline, "setColorFilter", uiColor);
        int outlineAlpha = launcherPrefs.uiOutlineEnabled() ? 255 : 0;
        views.setInt(R.id.qrierr_clock_outline, "setImageAlpha", outlineAlpha);
        views.setViewVisibility(R.id.qrierr_clock_outline,
            launcherPrefs.uiOutlineEnabled() ? android.view.View.VISIBLE : android.view.View.GONE);
        views.setTextColor(R.id.qrierr_clock_time, uiColor);
        views.setTextColor(R.id.qrierr_clock_ampm, uiColor);
        views.setTextColor(R.id.qrierr_clock_date, uiColor);
        views.setInt(R.id.qrierr_clock_divider, "setBackgroundColor", uiColor);
        int width = options == null ? 150
            : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 150);
        int height = options == null ? 56
            : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 56);
        float clockSize = Math.max(20f, Math.min(34f, Math.min(width / 5.8f, height / 1.9f)));
        float ampmSize = Math.max(10f, Math.min(16f, clockSize * 0.34f));
        float dateSize = Math.max(11f, Math.min(18f, clockSize * 0.36f));
        views.setTextViewTextSize(R.id.qrierr_clock_time,
            android.util.TypedValue.COMPLEX_UNIT_SP, clockSize);
        views.setTextViewTextSize(R.id.qrierr_clock_ampm,
            android.util.TypedValue.COMPLEX_UNIT_SP, ampmSize);
        views.setTextViewTextSize(R.id.qrierr_clock_date,
            android.util.TypedValue.COMPLEX_UNIT_SP, dateSize);
        manager.updateAppWidget(id, views);
    }
}
