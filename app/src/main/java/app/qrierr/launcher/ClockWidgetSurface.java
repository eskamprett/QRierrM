package app.qrierr.launcher;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.widget.LinearLayout;
import android.widget.RemoteViews;

/**
 * RemoteViews-compatible clock surface. Its color, alpha and corner radius are
 * updated by the widget provider without replacing the drawable with a square fill.
 */
@RemoteViews.RemoteView
public final class ClockWidgetSurface extends LinearLayout {
    private final GradientDrawable surface = new GradientDrawable();
    private int surfaceColor = Color.argb(128, 164, 116, 73);
    private float cornerRadiusPx;

    public ClockWidgetSurface(Context context) {
        super(context);
        initialize();
    }

    public ClockWidgetSurface(Context context, AttributeSet attrs) {
        super(context, attrs);
        initialize();
    }

    public ClockWidgetSurface(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        initialize();
    }

    private void initialize() {
        surface.setColor(surfaceColor);
        surface.setCornerRadius(cornerRadiusPx);
        setBackground(surface);
    }

    @RemoteViews.RemotableViewMethod
    public void setSurfaceColor(int color) {
        surfaceColor = color;
        surface.setColor(color);
        invalidate();
    }

    @RemoteViews.RemotableViewMethod
    public void setSurfaceCornerRadius(float radiusPx) {
        cornerRadiusPx = Math.max(0f, radiusPx);
        surface.setCornerRadius(cornerRadiusPx);
        invalidate();
    }
}
