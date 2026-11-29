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

    /** Tight, not very blurred shadow, slightly offset downwards. */
    private static final int SHADOW_BLUR_DP = 6;
    private static final int SHADOW_OFFSET_DP = 2;
    private static final int SHADOW_COLOR = 0x47000000;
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

    /**
     * Soft shadow painted as the expanded view's background, around its window container. It is
     * not an elevation shadow: elevating the container made the app's TaskView hole punch ignore
     * the rounded outline, which showed square dark corners at the top of app bubbles.
     */
    private static final class ShadowDrawable extends Drawable {
        private final View mExpandedView;
        private final View mContainer;
        private final android.graphics.Paint mPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        ShadowDrawable(View expandedView, View container) {
            mExpandedView = expandedView;
            mContainer = container;
            Context context = expandedView.getContext();
            mPaint.setStyle(android.graphics.Paint.Style.FILL);
            mPaint.setColor(0xFF000000);
            mPaint.setShadowLayer(dp(context, SHADOW_BLUR_DP), 0, dp(context, SHADOW_OFFSET_DP), SHADOW_COLOR);
        }

        private int intField(String name) {
            try {
                return XposedHelpers.getIntField(mExpandedView, name);
            } catch (Throwable t) {
                return 0;
            }
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            if (mContainer.getVisibility() != View.VISIBLE || mContainer.getWidth() == 0) return;
            float radius = 0f;
            try {
                radius = XposedHelpers.getFloatField(mExpandedView, "mCornerRadius");
            } catch (Throwable ignored) {
            }
            float left = mContainer.getLeft() + mContainer.getTranslationX();
            float top = mContainer.getTop() + mContainer.getTranslationY() + intField("mTopClip");
            float right = left + mContainer.getWidth();
            float bottom = mContainer.getTop() + mContainer.getTranslationY() + mContainer.getHeight()
                    - intField("mBottomClip");
            if (bottom <= top) return;
            // Only the shadow around the window is painted: the window area itself is clipped out,
            // so a translucent (blurred) window doesn't show the shape casting the shadow
            float inset = 1f;
            android.graphics.Path window = new android.graphics.Path();
            window.addRoundRect(left, top, right, bottom, radius, radius, android.graphics.Path.Direction.CW);
            int save = canvas.save();
            canvas.clipOutPath(window);
            canvas.drawRoundRect(left + inset, top + inset, right - inset, bottom - inset, radius, radius, mPaint);
            canvas.restoreToCount(save);
        }

        @Override
        public void setAlpha(int alpha) {
            mPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    private static void applyShadow(ViewGroup expandedView) {
        try {
            View container = (View) XposedHelpers.getObjectField(expandedView, "mExpandedViewContainer");
            if (container == null) return;
            container.setElevation(0f);
            if (!(expandedView.getBackground() instanceof ShadowDrawable)) {
                expandedView.setBackground(new ShadowDrawable(expandedView, container));
                // Redraw the shadow whenever the window container moves or resizes
                container.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> expandedView.invalidate());
            }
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
        } catch (Throwable t) {
            log("BubbleStyleMod: applyShadow failed: " + t);
        }
    }

    /**
     * The shadow is drawn outside the expanded view bounds, so its ancestors up to the
     * BubbleStackView (e.g. its mExpandedViewContainer, which has horizontal padding) must not clip
     * it. The expanded view itself keeps its own clipping (the window content is unchanged).
     */
    private static void unclipAncestors(ViewGroup expandedView) {
        try {
            View view = expandedView.getParent() instanceof View ? (View) expandedView.getParent() : null;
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

    /** Redraws the shadow when the window is clipped (expand / collapse animations, IME). */
    private static void invalidateShadow(View expandedView) {
        if (expandedView.getBackground() instanceof ShadowDrawable) expandedView.invalidate();
    }

    // ---------------------------------------------------------------- scrim

    /**
     * Scrim color: an accent tone that contrasts with the panel in each mode. The color is opaque;
     * SystemUI still animates the scrim view alpha (up to 0.32), which gives the transparency.
     */
    private static int scrimColor(Context context) {
        boolean dark = AllAppsOverflowMod.isDark(context);
        return context.getColor(dark ? android.R.color.system_accent1_200 : android.R.color.system_accent1_800);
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
                expandedViewClass.after("onContainerClipUpdate").run(param -> invalidateShadow(param.getThisObject()));
            } else {
                log("BubbleStyleMod: " + EXPANDED_VIEW + " not found");
            }

            // onThemeChanged() resets the scrim to black and a uiMode change needs the other tone
            ReflectedClass controllerClass = ReflectedClass.ofIfPossible("com.android.wm.shell.bubbles.BubbleController");
            for (String method : new String[]{"onThemeChanged", "onConfigurationChanged"}) {
                controllerClass.after(method).run(param -> {
                    try {
                        Object stack = XposedHelpers.getObjectField(param.thisObject, "mStackView");
                        if (stack instanceof ViewGroup) tintScrim((ViewGroup) stack);
                    } catch (Throwable t) {
                        log("BubbleStyleMod: scrim theme refresh failed: " + t);
                    }
                });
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
