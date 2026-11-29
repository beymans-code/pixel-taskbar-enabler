package dev.beyman.pixeltaskbarenabler.xposed.modpacks.systemui.mods;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Rect;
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
 *     <li>App bubbles get the same top inset as the all apps window ({@link BubbleInsets}) as a
 *     caption bar inset, so the app content (e.g. a search bar) isn't glued to the top edge.</li>
 * </ul>
 */
public class BubbleStyleMod {
    private static final String TAG = "PTE-Bubble";
    private static final String EXPANDED_VIEW = "com.android.wm.shell.bubbles.BubbleExpandedView";
    private static final String STACK_VIEW = "com.android.wm.shell.bubbles.BubbleStackView";
    private static final String TASK_VIEW_TASK_CONTROLLER = "com.android.wm.shell.taskview.TaskViewTaskController";

    /** Low elevation: a tighter, less blurred shadow. */
    private static final int ELEVATION_DP = 4;
    private static final int UNCLIP_LISTENER_TAG = 0x7f5e0001;
    private static final int SCRIM_BOOST_TAG = 0x7f5e0002;
    /** SystemUI animates the scrim up to this alpha (and lowers it proportionally while dragging). */
    private static final float SYSTEM_SCRIM_ALPHA = 0.32f;
    /** Resulting backdrop opacity when the stack is fully expanded. */
    private static final float SCRIM_ALPHA = 0.48f;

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
            unclipAncestors(expandedView);
            if (expandedView.getTag(UNCLIP_LISTENER_TAG) == null) {
                // Ancestors only exist once attached, and may change when the view is re-added
                View.OnAttachStateChangeListener listener = new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View v) {
                        unclipAncestors((ViewGroup) v);
                    }

                    @Override
                    public void onViewDetachedFromWindow(View v) {
                    }
                };
                expandedView.addOnAttachStateChangeListener(listener);
                expandedView.setTag(UNCLIP_LISTENER_TAG, listener);
            }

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
     * The shadow is drawn outside the container bounds, so the expanded view and every ancestor up
     * to the BubbleStackView (e.g. its mExpandedViewContainer, which has horizontal padding) must
     * not clip it, otherwise its edges are cut.
     */
    private static void unclipAncestors(ViewGroup expandedView) {
        try {
            View view = expandedView;
            while (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                group.setClipChildren(false);
                group.setClipToPadding(false);
                if (group.getClass().getName().endsWith(".BubbleStackView")) break;
                view = group.getParent() instanceof View ? (View) group.getParent() : null;
            }
        } catch (Throwable t) {
            log("BubbleStyleMod: unclipAncestors failed: " + t);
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

    private static void setColor(View view, int color) {
        Drawable background = view.getBackground();
        if (background instanceof ColorDrawable) {
            if (((ColorDrawable) background).getColor() != color) ((ColorDrawable) background).setColor(color);
        } else {
            view.setBackground(new ColorDrawable(color));
        }
    }

    /**
     * Alpha of the boost layer drawn under the scrim so both together reach
     * {@code scrimAlpha * SCRIM_ALPHA / SYSTEM_SCRIM_ALPHA}: 1 - (1 - target) / (1 - scrimAlpha).
     */
    private static float boostAlpha(float scrimAlpha) {
        float target = Math.min(1f, scrimAlpha * SCRIM_ALPHA / SYSTEM_SCRIM_ALPHA);
        if (scrimAlpha >= 1f) return 0f;
        return Math.max(0f, 1f - (1f - target) / (1f - scrimAlpha));
    }

    /**
     * SystemUI sets the scrim alpha itself (show / hide animation, drag to collapse), so instead of
     * fighting it, a second layer with the same color under it follows its alpha on every frame,
     * making the backdrop more opaque while keeping all of SystemUI's alpha changes.
     */
    private static void ensureScrimBoost(ViewGroup stack, View scrim) {
        if (stack.getTag(SCRIM_BOOST_TAG) != null) return;
        View boost = new View(stack.getContext());
        boost.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        boost.setAlpha(0f);
        stack.addView(boost, stack.indexOfChild(scrim), new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        stack.setTag(SCRIM_BOOST_TAG, boost);
        stack.getViewTreeObserver().addOnPreDrawListener(() -> {
            try {
                boost.setVisibility(scrim.getVisibility());
                boost.setElevation(scrim.getElevation());
                boost.setTranslationZ(scrim.getTranslationZ());
                float alpha = boostAlpha(scrim.getAlpha());
                if (boost.getAlpha() != alpha) boost.setAlpha(alpha);
            } catch (Throwable t) {
                log("BubbleStyleMod: scrim boost update failed: " + t);
            }
            return true;
        });
    }

    /** Re-tints the scrim every time it is shown, so theme / wallpaper changes are picked up. */
    private static void tintScrim(ViewGroup stack) {
        try {
            View scrim = (View) XposedHelpers.getObjectField(stack, "mScrim");
            if (scrim == null) return;
            int color = scrimColor(stack.getContext());
            setColor(scrim, color);
            ensureScrimBoost(stack, scrim);
            setColor((View) stack.getTag(SCRIM_BOOST_TAG), color);
        } catch (Throwable t) {
            log("BubbleStyleMod: tintScrim failed: " + t);
        }
    }

    // ---------------------------------------------------------------- app top inset

    /**
     * Gives app bubbles the shared top inset as a caption bar inset of the task, the same way
     * SystemUI does for windows with a caption: the app keeps drawing its own background up to the
     * window edge and only moves its content down (apps that ignore insets look as before).
     * TaskView.mCaptionInsets stays null, so touches in that area still reach the app.
     */
    private static void applyCaptionInset(ViewGroup expandedView) {
        try {
            if (XposedHelpers.getBooleanField(expandedView, "mIsOverflow")) return;
            View taskView = (View) XposedHelpers.getObjectField(expandedView, "mTaskView");
            if (taskView == null) return;
            Object controller = XposedHelpers.getObjectField(taskView, "mTaskViewTaskController");
            if (controller == null) return;
            int inset = BubbleInsets.contentInset(expandedView.getContext());
            // Only the height is used: Insets.of(0, rect.height(), 0, 0)
            XposedHelpers.callMethod(controller, "setCaptionInsets", new Rect(0, 0, 0, inset));
        } catch (Throwable t) {
            log("BubbleStyleMod: applyCaptionInset failed: " + t);
        }
    }

    /**
     * resetTaskInfo() clears the caption insets when the task vanishes; a relaunched task reuses
     * the same TaskView without going through initialize(), so restore the inset when it appears.
     */
    private static void restoreCaptionInset(Object controller) {
        try {
            if (XposedHelpers.getObjectField(controller, "mCaptionInsets") != null) return;
            View taskView = (View) XposedHelpers.getObjectField(controller, "mTaskViewBase");
            if (taskView == null || !(taskView.getParent() instanceof View)) return;
            Object expandedView = ((View) taskView.getParent()).getParent();
            if (expandedView == null || !expandedView.getClass().getName().endsWith(".BubbleExpandedView")) return;
            if (XposedHelpers.getBooleanField(expandedView, "mIsOverflow")) return;
            int inset = BubbleInsets.contentInset(taskView.getContext());
            XposedHelpers.callMethod(controller, "setCaptionInsets", new Rect(0, 0, 0, inset));
        } catch (Throwable t) {
            log("BubbleStyleMod: restoreCaptionInset failed: " + t);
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
                expandedViewClass.after("initialize").run(param -> unclipAncestors(param.getThisObject()));
                // Shared top inset for app bubbles (initialize() resets the caption insets to null)
                expandedViewClass.after("initialize").run(param -> applyCaptionInset(param.getThisObject()));
                ReflectedClass.ofIfPossible(TASK_VIEW_TASK_CONTROLLER).after("onTaskAppeared").run(param ->
                        restoreCaptionInset(param.thisObject));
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
