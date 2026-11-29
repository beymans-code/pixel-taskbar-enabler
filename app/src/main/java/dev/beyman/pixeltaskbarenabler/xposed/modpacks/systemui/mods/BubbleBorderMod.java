package dev.beyman.pixeltaskbarenabler.xposed.modpacks.systemui.mods;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import de.robv.android.xposed.XposedHelpers;
import dev.beyman.pixeltaskbarenabler.xposed.utils.reflection.ReflectedClass;
import dev.beyman.pixeltaskbarenabler.xposed.utils.toolkit.Logger;

/**
 * Draws an accent colored border and a drop shadow around every bubble expanded window (app
 * bubbles and the overflow / all apps window), so they stand out from the wallpaper.
 */
public class BubbleBorderMod {
    private static final String TAG = "PTE-Bubble";
    private static final String EXPANDED_VIEW = "com.android.wm.shell.bubbles.BubbleExpandedView";

    private static final int BORDER_WIDTH_DP = 2;
    private static final int ELEVATION_DP = 8;
    /** Used when the dynamic accent color can't be resolved. */
    private static final int FALLBACK_BORDER_COLOR = 0xFFA8C7FA;

    private static void log(String message) {
        Log.i(TAG, message);
        Logger.log(message);
    }

    private static int dp(Context context, int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics()));
    }

    /** Light tone of the system accent, readable on the dark bubble background. */
    private static int borderColor(Context context) {
        try {
            return context.getColor(android.R.color.system_accent1_300);
        } catch (Throwable t) {
            return FALLBACK_BORDER_COLOR;
        }
    }

    /**
     * Border that follows the rounded outline of the expanded view container, including the top
     * and bottom clips applied while animating or while the IME is shown.
     */
    private static final class BorderDrawable extends Drawable {
        private final View mExpandedView;
        private final GradientDrawable mStroke = new GradientDrawable();

        BorderDrawable(View expandedView) {
            mExpandedView = expandedView;
            mStroke.setShape(GradientDrawable.RECTANGLE);
            mStroke.setColor(0);
        }

        void update(int strokeWidth, int color, float cornerRadius) {
            mStroke.setStroke(strokeWidth, color);
            mStroke.setCornerRadius(cornerRadius);
            invalidateSelf();
        }

        private int clip(String field) {
            try {
                return XposedHelpers.getIntField(mExpandedView, field);
            } catch (Throwable t) {
                return 0;
            }
        }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            int top = bounds.top + clip("mTopClip");
            int bottom = bounds.bottom - clip("mBottomClip");
            if (bottom <= top) return;
            mStroke.setBounds(bounds.left, top, bounds.right, bottom);
            mStroke.draw(canvas);
        }

        @Override
        public void setAlpha(int alpha) {
            mStroke.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            mStroke.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private static void applyBorder(ViewGroup expandedView) {
        try {
            FrameLayout container = (FrameLayout) XposedHelpers.getObjectField(expandedView, "mExpandedViewContainer");
            if (container == null) return;
            Context context = expandedView.getContext();
            float radius = XposedHelpers.getFloatField(expandedView, "mCornerRadius");

            BorderDrawable border = container.getForeground() instanceof BorderDrawable
                    ? (BorderDrawable) container.getForeground() : new BorderDrawable(expandedView);
            border.update(dp(context, BORDER_WIDTH_DP), borderColor(context), radius);
            if (container.getForeground() != border) container.setForeground(border);

            // The container already has a rounded outline provider, so elevation casts a matching shadow
            container.setElevation(dp(context, ELEVATION_DP));
            expandedView.setClipChildren(false);
        } catch (Throwable t) {
            log("BubbleBorderMod: applyBorder failed: " + t);
        }
    }

    private static void invalidateBorder(ViewGroup expandedView) {
        try {
            View container = (View) XposedHelpers.getObjectField(expandedView, "mExpandedViewContainer");
            if (container != null) container.invalidate();
        } catch (Throwable t) {
            log("BubbleBorderMod: invalidateBorder failed: " + t);
        }
    }

    public void applyHooks() {
        ReflectedClass expandedViewClass = ReflectedClass.ofIfPossible(EXPANDED_VIEW);
        if (expandedViewClass.getClazz() == null) {
            log("BubbleBorderMod: " + EXPANDED_VIEW + " not found");
            return;
        }
        try {
            // Called at the end of onFinishInflate() and on every theme / configuration change
            expandedViewClass.after("applyThemeAttrs").run(param -> applyBorder(param.getThisObject()));
            // Redraw the border when the top / bottom clip changes
            expandedViewClass.after("onContainerClipUpdate").run(param -> invalidateBorder(param.getThisObject()));
            log("BubbleBorderMod successfully applied.");
        } catch (Throwable t) {
            log("Error hooking BubbleExpandedView for borders: " + t);
        }
    }
}
