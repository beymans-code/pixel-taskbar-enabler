package dev.beyman.pixeltaskbarenabler.xposed.modpacks.systemui.mods;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

import dev.beyman.pixeltaskbarenabler.xposed.utils.reflection.ReflectedClass;
import dev.beyman.pixeltaskbarenabler.xposed.utils.toolkit.Logger;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import android.util.Log;

public class DismissPositionMod {
    private static final String TAG = "PTE-Bubble";
    private static final int BUBBLE_DISMISS_TAG = 0x7f5e0101;
    private static final int DISMISS_BLUR_TAG = 0x7f5e0102;
    private static final int DISMISS_BLUR_ANIM_TAG = 0x7f5e0103;

    public enum DismissPosition {
        BOTTOM_MIDDLE,
        TOP_MIDDLE,
        LEFT_MIDDLE,
        RIGHT_MIDDLE,
        CENTER
    }

    private Context mContext;
    // Configurable position
    private DismissPosition mPosition = DismissPosition.RIGHT_MIDDLE; // User requested parametrizable, right-middle as default

    public DismissPositionMod(Context context) {
        this.mContext = context;
        if (dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs != null) {
            String positionStr = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getString("dismiss_position", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("dismiss_position"));
            try {
                mPosition = DismissPosition.valueOf(positionStr);
            } catch (Exception e) {
                mPosition = DismissPosition.BOTTOM_MIDDLE;
            }
        }
    }

    private static void log(String message) {
        Log.i(TAG, message);
        Logger.log(message);
    }

    private static void logE(String message) {
        Log.e(TAG, message);
        Logger.log(message);
    }

    private static void logE(String message, Throwable t) {
        Log.e(TAG, message, t);
        Logger.log(message, t);
    }

    /**
     * Older System UI builds keep the gradient height resource id in DismissView.Config
     * (floatingGradientHeightResId); newer builds dropped that field and read
     * R.dimen.floating_dismiss_gradient_height directly, so fall back to a lookup by name.
     */
    private static int resolveGradientHeight(View dismissView, Object config) {
        android.content.res.Resources res = dismissView.getResources();
        try {
            if (config != null) {
                int resId = XposedHelpers.getIntField(config, "floatingGradientHeightResId");
                return res.getDimensionPixelSize(resId);
            }
        } catch (Throwable ignored) {
            // Field missing in newer System UI versions
        }
        int resId = res.getIdentifier("floating_dismiss_gradient_height", "dimen",
                dismissView.getContext().getPackageName());
        if (resId == 0) {
            resId = res.getIdentifier("floating_dismiss_gradient_height", "dimen", "com.android.systemui");
        }
        if (resId != 0) {
            return res.getDimensionPixelSize(resId);
        }
        return (int) (254 * res.getDisplayMetrics().density);
    }

    private static boolean isBubbleCaller() {
        for (StackTraceElement frame : Thread.currentThread().getStackTrace()) {
            if (frame.getClassName().startsWith("com.android.wm.shell.bubbles.")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBubbleDismiss(View dismissView) {
        Object tag = dismissView.getTag(BUBBLE_DISMISS_TAG);
        if (tag instanceof Boolean) {
            return (Boolean) tag;
        }
        for (android.view.ViewParent p = dismissView.getParent(); p != null; p = p.getParent()) {
            if (p.getClass().getName().startsWith("com.android.wm.shell.bubbles.")) {
                dismissView.setTag(BUBBLE_DISMISS_TAG, Boolean.TRUE);
                return true;
            }
        }
        return false;
    }

    private static void applyBackdropColors(View dismissView, GradientDrawable gradient) {
        int accent = BubbleStyleMod.scrimColor(dismissView.getContext());
        int scrimAlpha = Math.round(BubbleStyleMod.scrimAlpha() * 255);
        int solid = (accent & 0x00FFFFFF) | (scrimAlpha << 24);
        gradient.setColors(new int[]{solid, solid});
    }

    private static void animateDismissBlur(View dismissView, boolean show, Runnable onEnd) {
        Object oldAnim = dismissView.getTag(DISMISS_BLUR_ANIM_TAG);
        if (oldAnim instanceof ValueAnimator) ((ValueAnimator) oldAnim).cancel();
        Drawable blur = BubbleStyleMod.ensureBlurDrawable(dismissView, DISMISS_BLUR_TAG);
        if (blur == null) {
            if (onEnd != null) onEnd.run();
            return;
        }
        int accent = BubbleStyleMod.scrimColor(dismissView.getContext());
        int scrimAlpha = Math.round(BubbleStyleMod.scrimAlpha() * 255f);
        XposedHelpers.callMethod(blur, "setColor", (accent & 0x00FFFFFF) | (scrimAlpha << 24));
        if (dismissView.getBackground() != blur) dismissView.setBackground(blur);

        int maxBlur = Math.round(android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_DIP, 30f,
                dismissView.getResources().getDisplayMetrics()));
        float start = blur.getAlpha() / 255f;
        float end = show ? 1f : 0f;
        ValueAnimator anim = ValueAnimator.ofFloat(start, end);
        anim.setDuration(200);
        anim.addUpdateListener(a -> {
            float p = (float) a.getAnimatedValue();
            try {
                XposedHelpers.callMethod(blur, "setBlurRadius", Math.round(maxBlur * p));
            } catch (Throwable ignored) {
            }
            blur.setAlpha(Math.round(255f * p));
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (onEnd != null) onEnd.run();
            }
        });
        dismissView.setTag(DISMISS_BLUR_ANIM_TAG, anim);
        anim.start();
    }

    private static float hiddenOffsetPx(View dismissView) {
        return android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_DIP, 180f,
                dismissView.getResources().getDisplayMetrics());
    }

    private static void applyHiddenState(View dismissView, View circle, DismissPosition position) {
        float offset = hiddenOffsetPx(dismissView);
        switch (position) {
            case TOP_MIDDLE:
                circle.setTranslationX(0f);
                circle.setTranslationY(-offset);
                break;
            case LEFT_MIDDLE:
                circle.setTranslationX(-offset);
                circle.setTranslationY(0f);
                break;
            case RIGHT_MIDDLE:
                circle.setTranslationX(offset);
                circle.setTranslationY(0f);
                break;
            case CENTER:
                circle.setTranslationX(0f);
                circle.setTranslationY(0f);
                circle.setScaleX(0.6f);
                circle.setScaleY(0.6f);
                circle.setAlpha(0f);
                break;
            case BOTTOM_MIDDLE:
            default:
                circle.setTranslationX(0f);
                circle.setTranslationY(offset);
                break;
        }
    }

    private static void applyCircleShadow(View circle) {
        float elevationPx = android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_DIP, 12f,
                circle.getResources().getDisplayMetrics());
        circle.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        circle.setClipToOutline(false);
        circle.setElevation(elevationPx);
        circle.setOutlineAmbientShadowColor(0x66000000);
        circle.setOutlineSpotShadowColor(0x99000000);
    }

    public void applyHooks() {
        ReflectedClass dismissViewClass = ReflectedClass.ofIfPossible("com.android.wm.shell.shared.bubbles.DismissView");
        if (dismissViewClass.getClazz() == null) {
            logE("DismissPositionMod: DismissView class not found");
            return;
        }

        try {
            // Hook setup method
            XposedHelpers.findAndHookMethod(
                    dismissViewClass.getClazz(),
                    "setup",
                    "com.android.wm.shell.shared.bubbles.DismissView$Config",
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            FrameLayout dismissView = (FrameLayout) param.thisObject;
                            dismissView.setTag(BUBBLE_DISMISS_TAG, isBubbleCaller());
                        }

                        @Override
                        protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                            FrameLayout dismissView = (FrameLayout) param.thisObject;
                            if (!isBubbleDismiss(dismissView)) {
                                return;
                            }
                            
                            View circle = (View) XposedHelpers.getObjectField(dismissView, "circle");
                            GradientDrawable gradient = (GradientDrawable) XposedHelpers.getObjectField(dismissView, "gradientDrawable");
                            
                            FrameLayout.LayoutParams dvParams = (FrameLayout.LayoutParams) dismissView.getLayoutParams();
                            FrameLayout.LayoutParams circleParams = (FrameLayout.LayoutParams) circle.getLayoutParams();

                            dvParams.width = FrameLayout.LayoutParams.MATCH_PARENT;
                            dvParams.height = FrameLayout.LayoutParams.MATCH_PARENT;
                            dvParams.gravity = Gravity.CENTER;

                            switch (mPosition) {
                                case TOP_MIDDLE:
                                    circleParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                                    break;
                                case LEFT_MIDDLE:
                                    circleParams.gravity = Gravity.LEFT | Gravity.CENTER_VERTICAL;
                                    break;
                                case RIGHT_MIDDLE:
                                    circleParams.gravity = Gravity.RIGHT | Gravity.CENTER_VERTICAL;
                                    break;
                                case CENTER:
                                    circleParams.gravity = Gravity.CENTER;
                                    break;
                                case BOTTOM_MIDDLE:
                                default:
                                    circleParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                                    break;
                            }

                            if (gradient != null) {
                                applyBackdropColors(dismissView, gradient);
                            }

                            dismissView.setLayoutParams(dvParams);
                            circle.setLayoutParams(circleParams);
                            applyCircleShadow(circle);
                            applyHiddenState(dismissView, circle, mPosition);

                            log("DismissPositionMod: setup hooked and applied position " + mPosition);
                        }
                    }
            );

            // Hook updatePadding to apply edge padding matching the selected position
            XposedHelpers.findAndHookMethod(
                    dismissViewClass.getClazz(),
                    "updatePadding",
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            if (mPosition == DismissPosition.BOTTOM_MIDDLE) return;
                            FrameLayout dismissView = (FrameLayout) param.thisObject;
                            if (!isBubbleDismiss(dismissView)) return;
                            int sidePad = Math.round(android.util.TypedValue.applyDimension(
                                    android.util.TypedValue.COMPLEX_UNIT_DIP, 10f,
                                    dismissView.getResources().getDisplayMetrics()));
                            switch (mPosition) {
                                case LEFT_MIDDLE:
                                    dismissView.setPadding(sidePad, 0, 0, 0);
                                    break;
                                case RIGHT_MIDDLE:
                                    dismissView.setPadding(0, 0, sidePad, 0);
                                    break;
                                case TOP_MIDDLE:
                                    int margin = 0;
                                    try {
                                        Object config = XposedHelpers.getObjectField(dismissView, "config");
                                        if (config != null) {
                                            margin = dismissView.getResources().getDimensionPixelSize(
                                                    XposedHelpers.getIntField(config, "bottomMarginResId"));
                                        }
                                    } catch (Throwable ignored) {
                                    }
                                    int statusBarTop = 0;
                                    try {
                                        android.view.WindowManager wm = (android.view.WindowManager) XposedHelpers.getObjectField(dismissView, "wm");
                                        if (wm != null) {
                                            statusBarTop = wm.getCurrentWindowMetrics().getWindowInsets()
                                                    .getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars()).top;
                                        }
                                    } catch (Throwable ignored) {
                                    }
                                    dismissView.setPadding(0, margin + statusBarTop, 0, 0);
                                    break;
                                case CENTER:
                                default:
                                    dismissView.setPadding(0, 0, 0, 0);
                                    break;
                            }
                            param.setResult(null); // skip original
                        }
                    }
            );
            
            // Hook show to animate the button in from its edge
            XposedHelpers.findAndHookMethod(
                    dismissViewClass.getClazz(),
                    "show",
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            FrameLayout dismissView = (FrameLayout) param.thisObject;
                            if (!isBubbleDismiss(dismissView)) return;
                            if (XposedHelpers.getBooleanField(dismissView, "isShowing")) {
                                param.setResult(false);
                                return;
                            }
                            GradientDrawable gradient = (GradientDrawable) XposedHelpers.getObjectField(dismissView, "gradientDrawable");
                            if (gradient == null) {
                                param.setResult(false);
                                return;
                            }
                            XposedHelpers.setBooleanField(dismissView, "isShowing", true);
                            dismissView.setVisibility(View.VISIBLE);
                            if (BubbleStyleMod.backdropBlurEnabled(dismissView.getContext())) {
                                animateDismissBlur(dismissView, true, null);
                            } else {
                                if (dismissView.getBackground() != gradient) dismissView.setBackground(gradient);
                                ObjectAnimator fade = ObjectAnimator.ofInt(gradient, "alpha", gradient.getAlpha(), 255);
                                fade.setDuration(200);
                                fade.start();
                            }

                            View circle = (View) XposedHelpers.getObjectField(dismissView, "circle");
                            circle.animate().cancel();
                            circle.animate()
                                    .translationX(0f)
                                    .translationY(0f)
                                    .scaleX(1f)
                                    .scaleY(1f)
                                    .alpha(1f)
                                    .setDuration(240)
                                    .setInterpolator(new DecelerateInterpolator(1.6f))
                                    .start();
                            param.setResult(true);
                        }
                    }
            );

            // Hook hide to animate the button back out toward its edge
            XposedHelpers.findAndHookMethod(
                    dismissViewClass.getClazz(),
                    "hide",
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            FrameLayout dismissView = (FrameLayout) param.thisObject;
                            if (!isBubbleDismiss(dismissView)) return;
                            if (!XposedHelpers.getBooleanField(dismissView, "isShowing")) {
                                param.setResult(null);
                                return;
                            }
                            GradientDrawable gradient = (GradientDrawable) XposedHelpers.getObjectField(dismissView, "gradientDrawable");
                            if (gradient == null) {
                                param.setResult(null);
                                return;
                            }
                            XposedHelpers.setBooleanField(dismissView, "isShowing", false);
                            if (BubbleStyleMod.backdropBlurEnabled(dismissView.getContext())) {
                                animateDismissBlur(dismissView, false, null);
                            } else {
                                if (dismissView.getBackground() != gradient) dismissView.setBackground(gradient);
                                ObjectAnimator fade = ObjectAnimator.ofInt(gradient, "alpha", gradient.getAlpha(), 0);
                                fade.setDuration(200);
                                fade.start();
                            }

                            View circle = (View) XposedHelpers.getObjectField(dismissView, "circle");
                            float offset = hiddenOffsetPx(dismissView);
                            float tx = 0f;
                            float ty = 0f;
                            float scale = 1f;
                            float alpha = 1f;
                            switch (mPosition) {
                                case TOP_MIDDLE: ty = -offset; break;
                                case LEFT_MIDDLE: tx = -offset; break;
                                case RIGHT_MIDDLE: tx = offset; break;
                                case CENTER: scale = 0.6f; alpha = 0f; break;
                                case BOTTOM_MIDDLE: default: ty = offset; break;
                            }
                            circle.animate().cancel();
                            circle.animate()
                                    .translationX(tx)
                                    .translationY(ty)
                                    .scaleX(scale)
                                    .scaleY(scale)
                                    .alpha(alpha)
                                    .setDuration(200)
                                    .setInterpolator(new AccelerateInterpolator(1.4f))
                                    .withEndAction(() -> {
                                        if (!XposedHelpers.getBooleanField(dismissView, "isShowing")) {
                                            dismissView.setVisibility(View.INVISIBLE);
                                        }
                                    })
                                    .start();
                            param.setResult(null);
                        }
                    }
            );

            // Hook updateResources to handle layout changes properly
            XposedHelpers.findAndHookMethod(
                    dismissViewClass.getClazz(),
                    "updateResources",
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                            FrameLayout dismissView = (FrameLayout) param.thisObject;
                            if (!isBubbleDismiss(dismissView)) return;
                            FrameLayout.LayoutParams dvParams = (FrameLayout.LayoutParams) dismissView.getLayoutParams();
                            dvParams.width = FrameLayout.LayoutParams.MATCH_PARENT;
                            dvParams.height = FrameLayout.LayoutParams.MATCH_PARENT;
                            dismissView.setLayoutParams(dvParams);
                            Object gradient = XposedHelpers.getObjectField(dismissView, "gradientDrawable");
                            if (gradient instanceof GradientDrawable) {
                                applyBackdropColors(dismissView, (GradientDrawable) gradient);
                            }
                        }
                    }
            );

            log("DismissPositionMod successfully applied.");
        } catch (Throwable t) {
            logE("Error hooking DismissView", t);
        }
    }
}
