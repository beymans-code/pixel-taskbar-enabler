package dev.beyman.pixeltaskbarenabler.xposed.modpacks.systemui.mods;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import dev.beyman.pixeltaskbarenabler.xposed.utils.reflection.ReflectedClass;
import dev.beyman.pixeltaskbarenabler.xposed.utils.toolkit.Logger;
import de.robv.android.xposed.XposedHelpers;

/**
 * Reverses the classic (phone, portrait) bubble layout so it can be reached with one hand:
 * <ul>
 *     <li>The row of bubble icons is moved to the bottom of the screen.</li>
 *     <li>The expanded view grows from the top and ends right above the icons row.</li>
 *     <li>The "Manage" button is moved to the top of the expanded view and the pointer is hidden.</li>
 * </ul>
 * Landscape, large screen and bubble bar layouts are left untouched.
 * <p>
 * The currently selected bubble icon is also scaled up while the stack is expanded, so it is easy
 * to tell apart from the others.
 */
public class ReverseBubbleLayoutMod {
    private static final String TAG = "PTE-Bubble";
    private static final String POSITIONER = "com.android.wm.shell.bubbles.BubblePositioner";
    private static final String EXPANDED_VIEW = "com.android.wm.shell.bubbles.BubbleExpandedView";
    private static final String STACK_VIEW = "com.android.wm.shell.bubbles.BubbleStackView";
    private static final String EXPANDED_ANIMATION_CONTROLLER =
            "com.android.wm.shell.bubbles.animation.ExpandedViewAnimationControllerImpl";

    /** Scale applied to the selected bubble icon while the stack is expanded. */
    private static final float SELECTED_SCALE = 1.18f;
    private static final long SCALE_ANIM_DURATION_MS = 180L;
    /** SystemUI's springs reset the scale during (un)expansion; re-check shortly after. */
    private static final long[] RECHECK_DELAYS_MS = {0L, 350L, 750L};

    /** True once the hooks are installed (the all apps window relies on it for IME handling). */
    static volatile boolean sApplied = false;
    private static volatile long sIgnoreImeUntil = 0L;

    /**
     * Sizes and places bubbles as if the IME were already hidden for a short while. Used when an
     * app is opened from the all apps search: the IME is closing, so the bubble must open at its
     * final size instead of being sized for the IME and growing later.
     */
    static void ignoreImeFor(long durationMs) {
        sIgnoreImeUntil = android.os.SystemClock.uptimeMillis() + durationMs;
    }

    private static boolean imeIgnored() {
        return android.os.SystemClock.uptimeMillis() < sIgnoreImeUntil;
    }

    private Context mContext;

    public ReverseBubbleLayoutMod(Context context) {
        mContext = context;
    }

    private static void log(String message) {
        Log.i(TAG, message);
        Logger.log(message);
    }

    // ---------------------------------------------------------------- positioner helpers

    /** True when the bubbles are shown in a horizontal row (phone in portrait, no bubble bar). */
    private static boolean isReversed(Object positioner) {
        try {
            if (XposedHelpers.getBooleanField(positioner, "mShowingInBubbleBar")) return false;
            return !(Boolean) XposedHelpers.callMethod(positioner, "showBubblesVertically");
        } catch (Throwable t) {
            return false;
        }
    }

    private static int intField(Object o, String name) {
        return XposedHelpers.getIntField(o, name);
    }

    private static int dp(Object positioner, int value) {
        Context ctx = (Context) XposedHelpers.getObjectField(positioner, "mContext");
        return Math.round(android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_DIP, value, ctx.getResources().getDisplayMetrics()));
    }

    /** Y (top) of the bubbles row when placed at the bottom, above the IME / navigation bar. */
    private static float bottomRowY(Object positioner) {
        Rect position = (Rect) XposedHelpers.getObjectField(positioner, "mPositionRect");
        int ime = imeIgnored() ? 0 : (Integer) XposedHelpers.callMethod(positioner, "getImeHeight");
        int drop = ime == 0 ? Math.min(dp(positioner, 8), intField(positioner, "mExpandedViewPadding")) : 0;
        return position.bottom - ime - intField(positioner, "mBubbleSize") - intField(positioner, "mExpandedViewPadding") + drop;
    }

    /** Reference Y used to size/position the expanded window so it keeps a gap above the lowered icons. */
    private static float windowAnchorY(Object positioner) {
        Rect position = (Rect) XposedHelpers.getObjectField(positioner, "mPositionRect");
        int ime = imeIgnored() ? 0 : (Integer) XposedHelpers.callMethod(positioner, "getImeHeight");
        return position.bottom - ime - intField(positioner, "mBubbleSize") - intField(positioner, "mExpandedViewPadding");
    }

    /** Y where the expanded view starts: the top of the usable area. */
    private static int expandedTopY(Object positioner) {
        Rect position = (Rect) XposedHelpers.getObjectField(positioner, "mPositionRect");
        return position.top + intField(positioner, "mExpandedViewPadding");
    }

    /** Maximum height the expanded view (task view) may use so it stays above the bubbles row. */
    private static int expandedMaxHeight(Object positioner, boolean overflow) {
        int padding = intField(positioner, "mExpandedViewPadding");
        int reserved = overflow ? padding : intField(positioner, "mManageButtonHeightIncludingMargins");
        float available = (windowAnchorY(positioner) - padding) - expandedTopY(positioner)
                - reserved - intField(positioner, "mPointerMargin");
        return Math.max(0, (int) available);
    }

    // ---------------------------------------------------------------- expanded view helpers

    private static boolean isReversedForView(ViewGroup expandedView) {
        try {
            Object positioner = XposedHelpers.getObjectField(expandedView, "mPositioner");
            if (positioner != null) return isReversed(positioner);
        } catch (Throwable ignored) {
        }
        // Positioner not attached yet: fall back to phone + portrait
        Configuration config = expandedView.getResources().getConfiguration();
        return config.orientation == Configuration.ORIENTATION_PORTRAIT && config.smallestScreenWidthDp < 600;
    }

    private static void applyExpandedViewLayout(ViewGroup expandedView) {
        try {
            View manage = (View) XposedHelpers.getObjectField(expandedView, "mManageButton");
            boolean reversed = isReversedForView(expandedView);

            if (manage != null && manage.getParent() == expandedView) {
                int wanted = reversed ? 0 : expandedView.getChildCount() - 1;
                if (expandedView.indexOfChild(manage) != wanted) {
                    expandedView.removeView(manage);
                    expandedView.addView(manage, reversed ? 0 : -1);
                }
            }

            if (reversed) {
                View pointer = (View) XposedHelpers.getObjectField(expandedView, "mPointerView");
                if (pointer != null) pointer.setVisibility(View.GONE);
            }
        } catch (Throwable t) {
            log("applyExpandedViewLayout failed: " + t);
        }
    }

    // ---------------------------------------------------------------- selected icon scale

    private static void applySelectedScale(ViewGroup stack) {
        try {
            ViewGroup container = (ViewGroup) XposedHelpers.getObjectField(stack, "mBubbleContainer");
            boolean expanded = XposedHelpers.getBooleanField(stack, "mIsExpanded");
            Object selected = XposedHelpers.getObjectField(stack, "mExpandedBubble");
            String selectedKey = (expanded && selected != null)
                    ? (String) XposedHelpers.callMethod(selected, "getKey") : null;
            Object dragged = null;
            try {
                Object magnetized = XposedHelpers.getObjectField(stack, "mMagnetizedObject");
                if (magnetized != null) dragged = XposedHelpers.getObjectField(magnetized, "underlyingObject");
            } catch (Throwable ignored) {
            }

            for (int i = 0; i < container.getChildCount(); i++) {
                View icon = container.getChildAt(i);
                if (icon == dragged) continue; // don't fight the drag-to-dismiss animation
                Object bubble = XposedHelpers.getObjectField(icon, "mBubble");
                String key = bubble != null ? (String) XposedHelpers.callMethod(bubble, "getKey") : null;
                float target = (selectedKey != null && selectedKey.equals(key)) ? SELECTED_SCALE : 1f;
                if (Math.abs(icon.getScaleX() - target) > 0.01f) {
                    icon.animate().scaleX(target).scaleY(target)
                            .setDuration(SCALE_ANIM_DURATION_MS).start();
                }
            }
        } catch (Throwable t) {
            log("applySelectedScale failed: " + t);
        }
    }

    private static void scheduleSelectedScale(ViewGroup stack) {
        for (long delay : RECHECK_DELAYS_MS) {
            if (delay == 0L) applySelectedScale(stack);
            else stack.postDelayed(() -> applySelectedScale(stack), delay);
        }
    }

    // ---------------------------------------------------------------- IME handling

    /** Moves every bubble icon to the Y the (hooked) positioner wants for the current IME state. */
    private static void animateBubbleRow(Object stack, Object positioner) {
        ViewGroup container = (ViewGroup) XposedHelpers.getObjectField(stack, "mBubbleContainer");
        Object state = XposedHelpers.callMethod(stack, "getState");
        for (int i = 0; i < container.getChildCount(); i++) {
            PointF point = (PointF) XposedHelpers.callMethod(positioner, "getExpandedBubbleXY", i, state);
            ObjectAnimator.ofFloat(container.getChildAt(i), View.TRANSLATION_Y, point.y).start();
        }
    }

    /**
     * SystemUI only re-lays out the expanded stack for the IME when the bubbles are shown
     * vertically; in the horizontal (reversed) layout it just clips the bottom of the window.
     * For the overflow window that leaves the content clipped to a single row and, once the IME
     * hides, the window stuck where it was. Instead, resize and move it so it fills the space
     * above the IME, and restore the regular layout when the IME hides.
     */
    private static void relayoutForIme(Object animationController, boolean imeVisible) {
        try {
            Object positioner = XposedHelpers.getObjectField(animationController, "mPositioner");
            ViewGroup expandedView = (ViewGroup) XposedHelpers.getObjectField(animationController, "mExpandedView");
            if (positioner == null || expandedView == null || !isReversed(positioner)) return;
            Object stack = XposedHelpers.getObjectField(expandedView, "mStackView");
            if (stack == null || !XposedHelpers.getBooleanField(stack, "mIsExpanded")) return;

            boolean overflow = XposedHelpers.getBooleanField(expandedView, "mIsOverflow");
            // While an app is being opened from the all apps window the IME is ignored: moving the
            // overflow window for it would leave the container misplaced for the app bubble
            if (overflow && !imeIgnored()) {
                // Drop the IME bottom clip: the window itself is resized instead
                ObjectAnimator clipAnim = (ObjectAnimator) XposedHelpers.getObjectField(animationController, "mBottomClipAnim");
                if (clipAnim != null) clipAnim.cancel();
                XposedHelpers.setIntField(expandedView, "mBottomClip", 0);
                XposedHelpers.callMethod(expandedView, "onContainerClipUpdate");

                // Apply the height for the current IME state (updateHeight(false) is a no-op while the IME is shown)
                XposedHelpers.callMethod(expandedView, "updateHeight", true);
                Object provider = XposedHelpers.getObjectField(stack, "mExpandedBubble");
                float y = (Float) XposedHelpers.callMethod(positioner, "getExpandedViewY", provider, 0f);
                View container = (View) XposedHelpers.getObjectField(stack, "mExpandedViewContainer");
                container.animate().translationY(y).start();
            }
            // Keep the icons row right above the IME for the overflow, and always bring it back when it hides
            if (overflow || !imeVisible) animateBubbleRow(stack, positioner);
        } catch (Throwable t) {
            log("relayoutForIme failed: " + t);
        }
    }

    /**
     * Puts the expanded view container where the bottom layout wants the selected app bubble
     * (top of the usable area). Stack animations that were started while the previous window
     * (e.g. the all apps window) was still selected can leave it somewhere else.
     */
    static void settleExpandedView(Object controller) {
        try {
            Object stack = XposedHelpers.getObjectField(controller, "mStackView");
            if (stack == null || !XposedHelpers.getBooleanField(stack, "mIsExpanded")) return;
            Object provider = XposedHelpers.getObjectField(stack, "mExpandedBubble");
            if (provider == null || "Overflow".equals(XposedHelpers.callMethod(provider, "getKey"))) return;
            Object positioner = XposedHelpers.getObjectField(stack, "mPositioner");
            if (positioner == null || !isReversed(positioner)) return;
            float y = (Float) XposedHelpers.callMethod(positioner, "getExpandedViewY", provider, 0f);
            View container = (View) XposedHelpers.getObjectField(stack, "mExpandedViewContainer");
            if (Math.abs(container.getTranslationY() - y) > 1f) {
                log("settleExpandedView: translationY " + container.getTranslationY() + " -> " + y);
                container.animate().translationY(y).setDuration(150).start();
            }
        } catch (Throwable t) {
            log("settleExpandedView failed: " + t);
        }
    }

    // ---------------------------------------------------------------- hooks

    public void applyHooks() throws Throwable {
        ReflectedClass positionerClass = ReflectedClass.ofIfPossible(POSITIONER);
        ReflectedClass expandedViewClass = ReflectedClass.ofIfPossible(EXPANDED_VIEW);
        sApplied = true;
        log("ReverseBubbleLayoutMod: positioner=" + (positionerClass.getClazz() != null)
                + " expandedView=" + (expandedViewClass.getClazz() != null));

        // Bubbles row -> bottom of the screen
        positionerClass.after("getExpandedBubbleXY").run(param -> {
            try {
                Object positioner = param.thisObject;
                PointF point = param.getResult();
                if (point != null && isReversed(positioner)) {
                    point.y = bottomRowY(positioner);
                }
            } catch (Throwable t) {
                log("getExpandedBubbleXY hook failed: " + t);
            }
        });

        // Expanded view -> starts at the top
        positionerClass.after("getExpandedViewYTopAligned").run(param -> {
            try {
                if (isReversed(param.thisObject)) param.setResult(expandedTopY(param.thisObject));
            } catch (Throwable t) {
                log("getExpandedViewYTopAligned hook failed: " + t);
            }
        });

        positionerClass.after("getExpandedViewY").run(param -> {
            try {
                Object positioner = param.thisObject;
                if (!isReversed(positioner)) return;
                Object provider = param.args[0];
                boolean overflow = provider == null
                        || "Overflow".equals(XposedHelpers.callMethod(provider, "getKey"));
                if (overflow) {
                    // "Recent bubbles" window: stick it to the icons row so the thumb reaches it
                    float height = (Float) XposedHelpers.callMethod(positioner, "getExpandedViewHeight", provider);
                    int max = expandedMaxHeight(positioner, true);
                    float used = height == -1f ? max : Math.min(height, max);
                    float y = windowAnchorY(positioner) - intField(positioner, "mExpandedViewPadding")
                            - intField(positioner, "mPointerMargin") - used;
                    param.setResult(Math.max(y, expandedTopY(positioner)));
                } else {
                    param.setResult((float) expandedTopY(positioner));
                }
            } catch (Throwable t) {
                log("getExpandedViewY hook failed: " + t);
            }
        });

        // ...and ends right above the bubbles row
        positionerClass.after("getMaxExpandedViewHeight").run(param -> {
            try {
                if (isReversed(param.thisObject)) {
                    param.setResult(expandedMaxHeight(param.thisObject, (Boolean) param.args[0]));
                }
            } catch (Throwable t) {
                log("getMaxExpandedViewHeight hook failed: " + t);
            }
        });

        positionerClass.after("getTaskViewRestBounds").run(param -> {
            try {
                Object positioner = param.thisObject;
                if (isReversed(positioner)) {
                    Rect rect = (Rect) param.args[0];
                    int top = expandedTopY(positioner);
                    rect.set(rect.left, top, rect.right, top + expandedMaxHeight(positioner, false));
                }
            } catch (Throwable t) {
                log("getTaskViewRestBounds hook failed: " + t);
            }
        });

        // Overflow window -> fill the space above the IME, restore it when the IME hides
        ReflectedClass animationControllerClass = ReflectedClass.ofIfPossible(EXPANDED_ANIMATION_CONTROLLER);
        animationControllerClass.after("animateForImeVisibilityChange").run(param ->
                relayoutForIme(param.thisObject, (Boolean) param.args[0]));

        // Manage button -> top of the expanded view, pointer hidden
        expandedViewClass.after("onFinishInflate").run(param -> applyExpandedViewLayout(param.getThisObject()));
        expandedViewClass.after("initialize").run(param -> applyExpandedViewLayout(param.getThisObject()));
        expandedViewClass.after("updateDimensions").run(param -> applyExpandedViewLayout(param.getThisObject()));
        expandedViewClass.after("updateManageButtonIfExists").run(param -> applyExpandedViewLayout(param.getThisObject()));
        expandedViewClass.after("updatePointerViewIfExists").run(param -> applyExpandedViewLayout(param.getThisObject()));
        expandedViewClass.after("lambda$setPointerPosition$0").run(param -> applyExpandedViewLayout(param.getThisObject()));

        // Selected bubble icon -> bigger than the rest
        ReflectedClass stackViewClass = ReflectedClass.ofIfPossible(STACK_VIEW);
        for (String method : new String[]{"setSelectedBubble", "setExpanded", "updateExpandedView",
                "updateBubbleOrderInternal", "updateBubbleShadows"}) {
            stackViewClass.after(method).run(param -> scheduleSelectedScale(param.getThisObject()));
        }

        // Initial bubble position -> bottom right
        positionerClass.after("getStartPosition").run(param -> {
            try {
                Object positioner = param.thisObject;
                PointF point = param.getResult();
                if (point != null && isReversed(positioner)) {
                    RectF allowable = (RectF) XposedHelpers.callMethod(positioner, "getAllowableStackPositionRegion", 1);
                    point.x = allowable.right;
                    point.y = allowable.bottom;
                }
            } catch (Throwable t) {
                log("getStartPosition hook failed: " + t);
            }
        });
    }
}
