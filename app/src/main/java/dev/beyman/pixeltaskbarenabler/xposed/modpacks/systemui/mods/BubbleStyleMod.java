package dev.beyman.pixeltaskbarenabler.xposed.modpacks.systemui.mods;

import android.app.ActivityManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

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
 *     <li>App bubbles get the same top inset as the all apps window ({@link BubbleInsets}), so
 *     the app content (e.g. a search bar) isn't glued to the top edge.</li>
 * </ul>
 */
public class BubbleStyleMod {
    private static final String TAG = "PTE-Bubble";
    private static final String EXPANDED_VIEW = "com.android.wm.shell.bubbles.BubbleExpandedView";
    private static final String STACK_VIEW = "com.android.wm.shell.bubbles.BubbleStackView";
    private static final String POSITIONER = "com.android.wm.shell.bubbles.BubblePositioner";
    private static final String TASK_VIEW_TRANSITIONS = "com.android.wm.shell.taskview.TaskViewTransitions";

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

    private static FrameLayout.LayoutParams taskViewParams(Object expandedView) {
        if (XposedHelpers.getBooleanField(expandedView, "mIsOverflow")) return null;
        View taskView = (View) XposedHelpers.getObjectField(expandedView, "mTaskView");
        if (taskView == null || !(taskView.getLayoutParams() instanceof FrameLayout.LayoutParams)) return null;
        return (FrameLayout.LayoutParams) taskView.getLayoutParams();
    }

    /** updateHeight() compares the TaskView height with the full height: give it back first. */
    private static void beforeUpdateHeight(Object expandedView) {
        try {
            FrameLayout.LayoutParams params = taskViewParams(expandedView);
            if (params != null && params.topMargin > 0 && params.height > 0) {
                params.height += params.topMargin;
                params.topMargin = 0;
            }
        } catch (Throwable t) {
            log("BubbleStyleMod: beforeUpdateHeight failed: " + t);
        }
    }

    /**
     * Moves the TaskView down by the shared inset and shortens it by the same amount, so the
     * window keeps its size and position. The strip above is filled with the app background.
     */
    private static void afterUpdateHeight(ViewGroup expandedView) {
        try {
            FrameLayout.LayoutParams params = taskViewParams(expandedView);
            if (params == null) return;
            View taskView = (View) XposedHelpers.getObjectField(expandedView, "mTaskView");
            int inset = BubbleInsets.contentInset(expandedView.getContext());
            if (params.height > inset) {
                params.height -= inset;
                params.topMargin = inset;
                taskView.setLayoutParams(params);
            }
            fillInsetWithAppColor(expandedView, taskView);
        } catch (Throwable t) {
            log("BubbleStyleMod: afterUpdateHeight failed: " + t);
        }
    }

    /** Paints the window container with the app's background color, which shows in the top inset. */
    private static void fillInsetWithAppColor(ViewGroup expandedView, View taskView) {
        try {
            Object controller = XposedHelpers.getObjectField(taskView, "mTaskViewTaskController");
            ActivityManager.RunningTaskInfo info = controller == null ? null
                    : (ActivityManager.RunningTaskInfo) XposedHelpers.getObjectField(controller, "mTaskInfo");
            if (info == null || info.taskDescription == null) return;
            int color = info.taskDescription.getBackgroundColor();
            if ((color >>> 24) != 0xFF) color = info.taskDescription.getStatusBarColor();
            if ((color >>> 24) != 0xFF) return;
            View container = (View) XposedHelpers.getObjectField(expandedView, "mExpandedViewContainer");
            if (container != null) setColor(container, color);
        } catch (Throwable t) {
            log("BubbleStyleMod: fillInsetWithAppColor failed: " + t);
        }
    }

    /**
     * BubbleStackView / BubbleExpandedView compute the task bounds from the window container's
     * location; shift them to where the (inset) TaskView really is.
     */
    private static void adjustTaskBounds(Object taskViewTaskController, Rect rect) {
        try {
            View taskView = (View) XposedHelpers.getObjectField(taskViewTaskController, "mTaskViewBase");
            if (taskView == null || rect == null || !taskView.isAttachedToWindow()) return;
            if (!(taskView.getLayoutParams() instanceof FrameLayout.LayoutParams)) return;
            if (!(taskView.getParent() instanceof View)) return;
            // Use the layout params, not getTop(): this runs right after updateHeight(), before layout
            int inset = ((FrameLayout.LayoutParams) taskView.getLayoutParams()).topMargin;
            if (inset <= 0) return;
            int[] location = new int[2];
            ((View) taskView.getParent()).getLocationOnScreen(location);
            int containerTop = location[1];
            if (Math.abs(rect.top - containerTop) <= 1 && rect.bottom > containerTop + inset) {
                rect.top = containerTop + inset;
            }
        } catch (Throwable t) {
            log("BubbleStyleMod: adjustTaskBounds failed: " + t);
        }
    }

    /** Rest bounds of the task (used by the bubble transitions) must include the top inset too. */
    private static void insetTaskViewRestBounds(Object positioner, Rect rect) {
        try {
            if (rect == null || XposedHelpers.getBooleanField(positioner, "mShowingInBubbleBar")) return;
            // The reversed layout sets these bounds itself, inset included
            if (ReverseBubbleLayoutMod.sActive && ReverseBubbleLayoutMod.isReversed(positioner)) return;
            Context context = (Context) XposedHelpers.getObjectField(positioner, "mContext");
            rect.top = Math.min(rect.bottom, rect.top + BubbleInsets.contentInset(context));
        } catch (Throwable t) {
            log("BubbleStyleMod: insetTaskViewRestBounds failed: " + t);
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
                // Shared top inset for app bubbles
                expandedViewClass.before("updateHeight").run(param -> beforeUpdateHeight(param.thisObject));
                expandedViewClass.after("updateHeight").run(param -> afterUpdateHeight(param.getThisObject()));
                ReflectedClass.ofIfPossible(POSITIONER).after("getTaskViewRestBounds").run(param ->
                        insetTaskViewRestBounds(param.thisObject, (Rect) param.args[0]));
                ReflectedClass.ofIfPossible(TASK_VIEW_TRANSITIONS).before("setTaskBounds").run(param ->
                        adjustTaskBounds(param.args[0], (Rect) param.args[1]));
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
