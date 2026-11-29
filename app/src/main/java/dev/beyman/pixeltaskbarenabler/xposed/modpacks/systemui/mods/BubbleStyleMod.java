package dev.beyman.pixeltaskbarenabler.xposed.modpacks.systemui.mods;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;

import de.robv.android.xposed.XposedHelpers;
import dev.beyman.pixeltaskbarenabler.xposed.utils.reflection.ReflectedClass;
import dev.beyman.pixeltaskbarenabler.xposed.utils.toolkit.Logger;

/**
 * Makes the bubble expanded windows (app bubbles and the overflow / all apps window) stand out
 * from the wallpaper:
 * <ul>
 *     <li>A drop shadow around every expanded window.</li>
 *     <li>The backdrop (scrim) behind the expanded stack is tinted with the system accent color
 *     instead of plain black. SystemUI still animates the scrim alpha.</li>
 * </ul>
 */
public class BubbleStyleMod {
    private static final String TAG = "PTE-Bubble";
    private static final String EXPANDED_VIEW = "com.android.wm.shell.bubbles.BubbleExpandedView";
    private static final String STACK_VIEW = "com.android.wm.shell.bubbles.BubbleStackView";

    private static final int ELEVATION_DP = 8;

    private static void log(String message) {
        Log.i(TAG, message);
        Logger.log(message);
    }

    private static int dp(Context context, int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics()));
    }

    // ---------------------------------------------------------------- shadow

    private static void applyShadow(ViewGroup expandedView) {
        try {
            View container = (View) XposedHelpers.getObjectField(expandedView, "mExpandedViewContainer");
            if (container == null) return;
            // The container already has a rounded outline provider, so elevation casts a matching shadow
            int elevation = dp(expandedView.getContext(), ELEVATION_DP);
            container.setElevation(elevation);
            expandedView.setClipChildren(false);

            // The pointer is laid out before the container and overlaps it (mPointerOverlap): keep it
            // above the elevated container, without a shadow of its own darkening the panel
            View pointer = (View) XposedHelpers.getObjectField(expandedView, "mPointerView");
            if (pointer != null) {
                pointer.setElevation(elevation + 1);
                pointer.setOutlineProvider(null);
            }
        } catch (Throwable t) {
            log("BubbleStyleMod: applyShadow failed: " + t);
        }
    }

    /**
     * BubbleStackView.mExpandedViewContainer has horizontal padding and clips to it, which cuts the
     * shadow on the sides; let the shadow draw into that padding.
     */
    private static void unclipStackContainer(ViewGroup expandedView) {
        try {
            Object stack = XposedHelpers.getObjectField(expandedView, "mStackView");
            if (stack == null) return;
            ViewGroup stackContainer = (ViewGroup) XposedHelpers.getObjectField(stack, "mExpandedViewContainer");
            if (stackContainer != null) {
                stackContainer.setClipChildren(false);
                stackContainer.setClipToPadding(false);
            }
        } catch (Throwable t) {
            log("BubbleStyleMod: unclipStackContainer failed: " + t);
        }
    }

    // ---------------------------------------------------------------- scrim

    /**
     * Scrim color: an accent tone that contrasts with the panel in each mode. The color is opaque;
     * SystemUI still animates the scrim view alpha (up to 0.32), which gives the transparency.
     */
    private static int scrimColor(Context context) {
        boolean dark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return context.getColor(dark ? android.R.color.system_accent1_600 : android.R.color.system_accent1_500);
    }

    /** Re-tints the scrim every time it is shown, so theme / wallpaper changes are picked up. */
    private static void tintScrim(View stack) {
        try {
            View scrim = (View) XposedHelpers.getObjectField(stack, "mScrim");
            if (scrim == null) return;
            int color = scrimColor(stack.getContext());
            Drawable background = scrim.getBackground();
            if (background instanceof ColorDrawable) {
                if (((ColorDrawable) background).getColor() != color) ((ColorDrawable) background).setColor(color);
            } else {
                scrim.setBackground(new ColorDrawable(color));
            }
        } catch (Throwable t) {
            log("BubbleStyleMod: tintScrim failed: " + t);
        }
    }

    // ---------------------------------------------------------------- hooks

    public void applyHooks() {
        ReflectedClass expandedViewClass = ReflectedClass.ofIfPossible(EXPANDED_VIEW);
        ReflectedClass stackViewClass = ReflectedClass.ofIfPossible(STACK_VIEW);
        try {
            if (expandedViewClass.getClazz() != null) {
                // Called at the end of onFinishInflate() and on every theme / configuration change
                expandedViewClass.after("applyThemeAttrs").run(param -> applyShadow(param.getThisObject()));
                // mStackView is only set once the expanded view is initialized
                expandedViewClass.after("initialize").run(param -> unclipStackContainer(param.getThisObject()));
            } else {
                log("BubbleStyleMod: " + EXPANDED_VIEW + " not found");
            }

            if (stackViewClass.getClazz() != null) {
                stackViewClass.before("showScrim").run(param -> {
                    if ((Boolean) param.args[0]) tintScrim(param.getThisObject());
                });
            } else {
                log("BubbleStyleMod: " + STACK_VIEW + " not found");
            }
            log("BubbleStyleMod successfully applied.");
        } catch (Throwable t) {
            log("Error hooking bubble views for styling: " + t);
        }
    }
}
