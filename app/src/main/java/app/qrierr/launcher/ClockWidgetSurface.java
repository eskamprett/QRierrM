package app.qrierr.launcher;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.widget.LinearLayout;
import android.widget.RemoteViews;

/**
 * RemoteViews-compatible clock surface. The fill, outline and corner radius
 * are independently updated from the launcher's global UI appearance settings.
 */
@RemoteViews.RemoteView
public final class ClockWidgetSurface extends LinearLayout {
    private final GradientDrawable surface = new GradientDrawable();
    private int surfaceColor = 0x80000000;
    private int outlineColor = 0xFFA47449;
    private float cornerRadiusPx = 14f;
    private float outlineWidthPx = 1.5f;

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
        setOrientation(VERTICAL);
        surface.setShape(GradientDrawable.RECTANGLE);
        setBackground(surface);
        rebuildSurface();
    }

    @RemoteViews.RemotableViewMethod
    public void setSurfaceColor(int color) {
        surfaceColor = color;
        rebuildSurface();
    }

    @RemoteViews.RemotableViewMethod
    public void setSurfaceCornerRadius(float radiusPx) {
        cornerRadiusPx = Math.max(0f, radiusPx);
        rebuildSurface();
    }

    @RemoteViews.RemotableViewMethod
    public void setSurfaceOutlineColor(int color) {
        outlineColor = color;
        rebuildSurface();
    }

    @RemoteViews.RemotableViewMethod
    public void setSurfaceOutlineThickness(float widthPx) {
        outlineWidthPx = Math.max(0f, widthPx);
        rebuildSurface();
    }

    private void rebuildSurface() {
        surface.setColor(surfaceColor);
        surface.setCornerRadius(cornerRadiusPx);
        if (outlineWidthPx > 0f) {
            surface.setStroke(Math.max(1, Math.round(outlineWidthPx)), outlineColor);
        } else {
            surface.setStroke(0, outlineColor);
        }
        invalidate();
    }
}
