package app.qrierr.launcher;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.widget.RemoteViews;

/** Lightweight built-in clock widget supplied by QRierrM. */
public final class QRierrClockWidgetProvider extends AppWidgetProvider {
    private static final String ACTION_REFRESH = "app.qrierr.launcher.action.REFRESH_CLOCK";

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        if (ids == null) return;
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
            int[] ids = manager.getAppWidgetIds(new ComponentName(context, QRierrClockWidgetProvider.class));
            onUpdate(context, manager, ids);
        }
    }

    private void updateOne(Context context, AppWidgetManager manager, int id, Bundle options) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_qrierr_clock);
        boolean use24Hour = DateFormat.is24HourFormat(context);
        views.setViewVisibility(R.id.qrierr_clock_ampm,
            use24Hour ? android.view.View.GONE : android.view.View.VISIBLE);
        int width = options == null ? 150
            : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 150);
        int height = options == null ? 72
            : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 72);
        float clockSize = Math.max(30f, Math.min(56f, Math.min(width / 4.3f, height / 2.1f)));
        float ampmSize = Math.max(10f, Math.min(16f, clockSize * 0.34f));
        float dateSize = Math.max(11f, Math.min(18f, clockSize * 0.36f));
        views.setTextViewTextSize(R.id.qrierr_clock_time, android.util.TypedValue.COMPLEX_UNIT_SP, clockSize);
        views.setTextViewTextSize(R.id.qrierr_clock_ampm, android.util.TypedValue.COMPLEX_UNIT_SP, ampmSize);
        views.setTextViewTextSize(R.id.qrierr_clock_date, android.util.TypedValue.COMPLEX_UNIT_SP, dateSize);
        manager.updateAppWidget(id, views);
    }
}
