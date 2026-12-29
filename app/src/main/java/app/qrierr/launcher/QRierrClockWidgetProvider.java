package app.qrierr.launcher;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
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
        String timeText = DateFormat.format(use24Hour ? "HH:mm" : "h:mm", now).toString();
        String dateText = DateFormat.format("yyyy, MMMM d", now).toString();
        views.setTextViewText(R.id.qrierr_clock_ampm, DateFormat.format("a", now));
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

        // Render the surface and outline at runtime. This keeps the widget in
        // exact sync with the launcher settings without referencing generated
        // drawable resources or unsupported custom RemoteViews setters.
        float density = context.getResources().getDisplayMetrics().density;
        boolean square = launcherPrefs.uiCornerShape() == 1;
        float radiusPx = square ? 0f : 14f * density;
        float strokePx = launcherPrefs.uiOutlineEnabled()
            ? launcherPrefs.uiOutlineThicknessDp() * density : 0f;
        Bitmap surfaceBitmap = createSurfaceBitmap(
            256, 256, surface, radiusPx, 0f, density);
        Bitmap outlineBitmap = createSurfaceBitmap(
            256, 256, uiColor, radiusPx, strokePx, density);
        views.setImageViewBitmap(R.id.qrierr_clock_surface, surfaceBitmap);
        views.setImageViewBitmap(R.id.qrierr_clock_outline, outlineBitmap);
        views.setViewVisibility(R.id.qrierr_clock_outline,
            launcherPrefs.uiOutlineEnabled() ? android.view.View.VISIBLE : android.view.View.GONE);
        int fontColor;
        try { fontColor = android.graphics.Color.parseColor(launcherPrefs.uiFontColor()); }
        catch (Exception ignored) { fontColor = uiColor; }
        views.setTextColor(R.id.qrierr_clock_ampm, fontColor);
        views.setInt(R.id.qrierr_clock_divider, "setBackgroundColor", uiColor);
        int width = options == null ? 150
            : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 150);
        int height = options == null ? 56
            : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 56);
        float clockSize = Math.max(24f, Math.min(42f, Math.min(width / 5.0f, height / 1.65f)));
        float ampmSize = Math.max(10f, Math.min(16f, clockSize * 0.32f));
        float dateSize = Math.max(11f, Math.min(18f, clockSize * 0.34f));
        views.setTextViewTextSize(R.id.qrierr_clock_ampm,
            android.util.TypedValue.COMPLEX_UNIT_SP, ampmSize);
        float density = context.getResources().getDisplayMetrics().density;
        android.graphics.Typeface customTypeface = null;
        String customFontPath = launcherPrefs.customFontPath();
        if (customFontPath != null && !customFontPath.isEmpty()) {
            try { customTypeface = android.graphics.Typeface.createFromFile(customFontPath); }
            catch (Exception ignored) { customTypeface = null; }
        }
        views.setImageViewBitmap(R.id.qrierr_clock_time,
            createTextBitmap(timeText, fontColor, clockSize * density, customTypeface));
        views.setImageViewBitmap(R.id.qrierr_clock_date,
            createTextBitmap(dateText, fontColor, dateSize * density, customTypeface));
        manager.updateAppWidget(id, views);
    }
    /** Draws widget text to bitmaps so imported TTF/OTF files work in RemoteViews. */
    private static Bitmap createTextBitmap(String text, int color, float textSize,
            android.graphics.Typeface typeface) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        paint.setColor(color);
        paint.setTextSize(textSize);
        paint.setTypeface(typeface == null ? android.graphics.Typeface.create(
            android.graphics.Typeface.DEFAULT, android.graphics.Typeface.NORMAL) : typeface);
        Paint.FontMetrics metrics = paint.getFontMetrics();
        int width = Math.max(1, (int) Math.ceil(paint.measureText(text) + textSize * 0.25f));
        int height = Math.max(1, (int) Math.ceil(metrics.descent - metrics.ascent + textSize * 0.2f));
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawText(text, textSize * 0.12f, -metrics.ascent + textSize * 0.1f, paint);
        return bitmap;
    }

    /** Creates an alpha-aware rounded/square surface or a transparent outline. */
    private static Bitmap createSurfaceBitmap(int width, int height, int color,
            float radiusPx, float strokePx, float density) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        float scale = width / (100f * density);
        canvas.save();
        canvas.scale(scale, scale);
        RectF bounds = new RectF(0f, 0f, 100f * density, 100f * density);
        if (strokePx <= 0f) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            canvas.drawRoundRect(bounds, radiusPx, radiusPx, paint);
        } else {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(strokePx);
            paint.setColor(color);
            float half = strokePx / 2f;
            bounds.inset(half, half);
            canvas.drawRoundRect(bounds, Math.max(0f, radiusPx - half),
                Math.max(0f, radiusPx - half), paint);
        }
        canvas.restore();
        return bitmap;
    }

}
