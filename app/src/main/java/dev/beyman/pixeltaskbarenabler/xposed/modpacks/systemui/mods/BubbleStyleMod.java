package dev.beyman.pixeltaskbarenabler.xposed.modpacks.systemui.mods;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.util.TypedValue;
import android.view.SurfaceControl;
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
    private static final String BADGED_ICON = "com.android.wm.shell.bubbles.BadgedImageView";
    private static final String BUBBLE_OVERFLOW = "com.android.wm.shell.bubbles.BubbleOverflow";

    /** Tight, not very blurred shadow, slightly offset downwards. */
    private static final int SHADOW_BLUR_DP = 6;
    private static final int SHADOW_OFFSET_DP = 2;
    private static final int SHADOW_COLOR = 0x47000000;
    private static final int UNCLIP_LISTENER_TAG = 0x7f5e0001;
    private static final int SCRIM_BOOST_TAG = 0x7f5e0002;
    private static final int SCRIM_BLUR_TAG = 0x7f5e0006;
    static final int BACKDROP_BLUR_RADIUS_DP = 15;
    /** SystemUI animates the scrim up to this alpha (and lowers it proportionally while dragging). */
    private static final float SYSTEM_SCRIM_ALPHA = 0.32f;
    /** Default backdrop opacity when the stack is fully expanded. */
    static final float DEFAULT_SCRIM_ALPHA = 0.50f;

    /** Whether the bubble overflow / All-Apps button should sit on the left side. */
    static boolean overflowOnLeft() {
        try {
            if (dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs != null) {
                return dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getBoolean(
                        "bubble_overflow_left",
                        dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("bubble_overflow_left"));
            }
        } catch (Throwable ignored) {}
        return dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("bubble_overflow_left");
    }

    private static void positionOverflowIfNeeded(Object stackView) {
        if (!overflowOnLeft() || stackView == null) return;
        try {
            Object container = XposedHelpers.getObjectField(stackView, "mBubbleContainer");
            Object overflow = XposedHelpers.getObjectField(stackView, "mBubbleOverflow");
            if (!(container instanceof ViewGroup) || overflow == null) return;
            Object iconObj = XposedHelpers.callMethod(overflow, "getIconView");
            if (!(iconObj instanceof View)) return;
            View iconView = (View) iconObj;
            ViewGroup vg = (ViewGroup) container;
            if (iconView.getParent() == vg && vg.indexOfChild(iconView) != 0) {
                XposedHelpers.callMethod(vg, "reorderView", iconView, 0);
            }
        } catch (Throwable t) {
            log("BubbleStyleMod: failed to reorder overflow icon: " + t);
        }
    }

    /** Configured backdrop opacity (0.0 - 1.0), defaulting to 50%. */
    static float scrimAlpha() {
        try {
            if (dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs != null) {
                int pct = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getInt(
                        "bubble_backdrop_opacity",
                        dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("bubble_backdrop_opacity"));
                float base = Math.max(0f, Math.min(1f, pct / 100f));
                boolean customEnabled = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getBoolean(
                        "bubble_backdrop_custom_color_enabled",
                        dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("bubble_backdrop_custom_color_enabled"));
                if (customEnabled) {
                    int color = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getInt(
                            "bubble_backdrop_custom_color",
                            dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("bubble_backdrop_custom_color"));
                    base *= (((color >>> 24) & 0xFF) / 255f);
                }
                return base;
            }
        } catch (Throwable ignored) {
        }
        return DEFAULT_SCRIM_ALPHA;
    }

    /** Configured backdrop blur radius in dp (0-60), defaulting to 15dp. */
    static int backdropBlurRadiusDp() {
        try {
            if (dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs != null) {
                int val = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getInt(
                        "bubble_backdrop_blur_radius",
                        dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("bubble_backdrop_blur_radius"));
                return Math.max(0, Math.min(60, val));
            }
        } catch (Throwable ignored) {
        }
        return BACKDROP_BLUR_RADIUS_DP;
    }

    /** Whether cross-window blur is enabled for bubble & dismiss backdrops. */
    static boolean backdropBlurEnabled(Context context) {
        try {
            if (dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs != null) {
                boolean pref = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getBoolean(
                        "bubble_backdrop_blur",
                        dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("bubble_backdrop_blur"));
                if (!pref) return false;
            } else {
                return false;
            }
            android.view.WindowManager wm = context.getSystemService(android.view.WindowManager.class);
            return wm != null && wm.isCrossWindowBlurEnabled();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Creates or reuses a BackgroundBlurDrawable bound to the view's current ViewRootImpl. */
    static Drawable ensureBlurDrawable(View view, int tagKey) {
        try {
            Object viewRoot = XposedHelpers.callMethod(view, "getViewRootImpl");
            if (viewRoot == null) return null;
            Object blur = view.getTag(tagKey);
            if (!(blur instanceof Drawable) || view.getTag(tagKey + 0x100) != viewRoot) {
                blur = XposedHelpers.callMethod(viewRoot, "createBackgroundBlurDrawable");
                view.setTag(tagKey, blur);
                view.setTag(tagKey + 0x100, viewRoot);
            }
            return (Drawable) blur;
        } catch (Throwable t) {
            return null;
        }
    }

    private final boolean mReplaceOverflowIcon;

    public BubbleStyleMod() {
        this(false);
    }

    public BubbleStyleMod(boolean replaceOverflowIcon) {
        mReplaceOverflowIcon = replaceOverflowIcon;
    }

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
        private final android.graphics.Path mWindowPath = new android.graphics.Path();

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
            mWindowPath.reset();
            mWindowPath.addRoundRect(left, top, right, bottom, radius, radius, android.graphics.Path.Direction.CW);
            int save = canvas.save();
            canvas.clipOutPath(mWindowPath);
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

    /** Soft circular shadow and icon-tinted pastel border painted around a bubble icon. */
    private static final class IconShadowDrawable extends Drawable {
        private static final float BORDER_WIDTH_DP = 5f;
        private final View mIcon;
        private final android.graphics.Paint mPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint mBorderPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path mCircle = new android.graphics.Path();
        private final float mBorderWidth;
        private Drawable mLastDrawable;
        private int mCachedBorderColor;

        IconShadowDrawable(View icon) {
            mIcon = icon;
            Context context = icon.getContext();
            mBorderWidth = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, BORDER_WIDTH_DP,
                    context.getResources().getDisplayMetrics());
            mPaint.setStyle(android.graphics.Paint.Style.FILL);
            mPaint.setColor(0xFF000000);
            mPaint.setShadowLayer(dp(context, SHADOW_BLUR_DP), 0, dp(context, SHADOW_OFFSET_DP), SHADOW_COLOR);
            mBorderPaint.setStyle(android.graphics.Paint.Style.STROKE);
            mBorderPaint.setStrokeWidth(mBorderWidth + 0.5f);
            mCachedBorderColor = defaultBorderColor(context);
        }

        private static int defaultBorderColor(Context context) {
            return context.getColor(AllAppsOverflowMod.isDark(context)
                    ? android.R.color.system_accent1_200
                    : android.R.color.system_accent1_100);
        }

        private int resolveBorderColor() {
            Drawable iconDrawable = null;
            if (mIcon instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) mIcon;
                for (int i = 0; i < group.getChildCount(); i++) {
                    View child = group.getChildAt(i);
                    if (child instanceof android.widget.ImageView) {
                        iconDrawable = ((android.widget.ImageView) child).getDrawable();
                        if (iconDrawable != null) break;
                    }
                }
            }
            if (iconDrawable == null) {
                return defaultBorderColor(mIcon.getContext());
            }
            if (iconDrawable == mLastDrawable) {
                return mCachedBorderColor;
            }
            mLastDrawable = iconDrawable;
            int extracted = extractAccentColor(iconDrawable);
            mCachedBorderColor = extracted != 0 ? pastelTint(extracted) : defaultBorderColor(mIcon.getContext());
            return mCachedBorderColor;
        }

        private static int extractAccentColor(Drawable drawable) {
            int size = 16;
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(
                    size, size, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(bmp);
            android.graphics.Rect prev = drawable.copyBounds();
            drawable.setBounds(0, 0, size, size);
            drawable.draw(c);
            drawable.setBounds(prev);

            long rSat = 0, gSat = 0, bSat = 0, countSat = 0;
            float[] hsv = new float[3];
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int px = bmp.getPixel(x, y);
                    if (android.graphics.Color.alpha(px) < 160) continue;
                    android.graphics.Color.colorToHSV(px, hsv);
                    if (hsv[1] > 0.25f && hsv[2] > 0.15f) {
                        rSat += android.graphics.Color.red(px);
                        gSat += android.graphics.Color.green(px);
                        bSat += android.graphics.Color.blue(px);
                        countSat++;
                    }
                }
            }
            bmp.recycle();
            if (countSat == 0) return 0;
            return android.graphics.Color.rgb(
                    (int) (rSat / countSat),
                    (int) (gSat / countSat),
                    (int) (bSat / countSat));
        }

        private static int pastelTint(int color) {
            float ratio = 0.55f;
            int r = Math.round(android.graphics.Color.red(color) * (1f - ratio) + 255f * ratio);
            int g = Math.round(android.graphics.Color.green(color) * (1f - ratio) + 255f * ratio);
            int b = Math.round(android.graphics.Color.blue(color) * (1f - ratio) + 255f * ratio);
            return android.graphics.Color.rgb(r, g, b);
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            int w = mIcon.getWidth();
            int h = mIcon.getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f;
            float cy = h / 2f;
            float r = Math.min(w, h) * 0.92f / 2f;
            float outerR = r + mBorderWidth;
            mCircle.reset();
            mCircle.addCircle(cx, cy, outerR, android.graphics.Path.Direction.CW);
            int save = canvas.save();
            canvas.clipOutPath(mCircle);
            canvas.drawCircle(cx, cy, Math.max(0f, outerR - 1f), mPaint);
            canvas.restoreToCount(save);

            mBorderPaint.setColor(resolveBorderColor());
            canvas.drawCircle(cx, cy, r + mBorderWidth / 2f - 0.25f, mBorderPaint);
        }

        @Override
        public void setAlpha(int alpha) {
            mPaint.setAlpha(alpha);
            mBorderPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    private static void applyIconShadow(View icon) {
        if (!(icon.getBackground() instanceof IconShadowDrawable)) {
            icon.setBackground(new IconShadowDrawable(icon));
        }
        if (icon.getParent() instanceof ViewGroup) {
            ((ViewGroup) icon.getParent()).setClipChildren(false);
        }
    }

    /**
     * Replaces the default '+' overflow icon with a 2x2 apps+search glyph on the theme's
     * background color, matching the all-apps window.
     */
    private static void applyOverflowIcon(View badgedIcon) {
        try {
            android.widget.ImageView iconView =
                    (android.widget.ImageView) XposedHelpers.getObjectField(badgedIcon, "mBubbleIcon");
            if (iconView == null) return;
            Context context = badgedIcon.getContext();
            int bg = AllAppsOverflowMod.resolvePanelSolidColor(context);
            int fg = AllAppsOverflowMod.resolveTextColor(context);

            int size = dp(context, 56);
            Drawable current = iconView.getDrawable();
            if (current != null && current.getIntrinsicWidth() > 0) {
                size = current.getIntrinsicWidth();
            }
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(
                    size, size, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(bmp);

            android.graphics.Paint bgPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            bgPaint.setStyle(android.graphics.Paint.Style.FILL);
            bgPaint.setColor(bg);
            // Match BubbleIconFactory's 0.92x inner circle so the 5dp border has the exact same width
            canvas.drawCircle(size / 2f, size / 2f, size * 0.92f / 2f, bgPaint);

            float glyphSize = size * 0.52f;
            float offset = (size - glyphSize) / 2f;
            float s = glyphSize / 24f;
            canvas.save();
            canvas.translate(offset, offset);

            android.graphics.Paint fill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            fill.setStyle(android.graphics.Paint.Style.FILL);
            fill.setColor(fg);
            canvas.drawCircle(7f * s, 7f * s, 3.2f * s, fill);
            canvas.drawCircle(17f * s, 7f * s, 3.2f * s, fill);
            canvas.drawCircle(7f * s, 17f * s, 3.2f * s, fill);

            android.graphics.Paint stroke = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            stroke.setStyle(android.graphics.Paint.Style.STROKE);
            stroke.setStrokeWidth(1.9f * s);
            stroke.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            stroke.setColor(fg);
            canvas.drawCircle(16.2f * s, 16.2f * s, 2.6f * s, stroke);
            canvas.drawLine(18.1f * s, 18.1f * s, 20.8f * s, 20.8f * s, stroke);
            canvas.restore();

            iconView.setImageBitmap(bmp);
            badgedIcon.invalidate();
        } catch (Throwable t) {
            log("BubbleStyleMod: failed to apply overflow icon: " + t);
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
    static int scrimColor(Context context) {
        try {
            if (dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs != null) {
                boolean customEnabled = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getBoolean(
                        "bubble_backdrop_custom_color_enabled",
                        dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("bubble_backdrop_custom_color_enabled"));
                if (customEnabled) {
                    int color = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getInt(
                            "bubble_backdrop_custom_color",
                            dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("bubble_backdrop_custom_color"));
                    String role = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getString(
                            "bubble_backdrop_custom_color_role",
                            dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("bubble_backdrop_custom_color_role"));
                    return dev.beyman.pixeltaskbarenabler.utils.ThemeColorRoles.resolveOpaqueRgb(
                            context, role, AllAppsOverflowMod.isDark(context), color);
                }
            }
        } catch (Throwable ignored) {
        }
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
    private static float boostAlpha(float scrimAlpha, float targetOpacity) {
        float target = Math.min(1f, scrimAlpha * targetOpacity / SYSTEM_SCRIM_ALPHA);
        if (scrimAlpha >= 1f) return 0f;
        return Math.max(0f, 1f - (1f - target) / (1f - scrimAlpha));
    }

    private static final class ScrimBoostState {
        final View tintView;
        final android.graphics.Rect cropRect = new android.graphics.Rect();
        SurfaceControl parentSurface;
        SurfaceControl blurSurface;
        boolean blurShown;
        float lastBlurAlpha = -1f;
        int lastBlurRadius = -1;
        int lastCropW = -1;
        int lastCropH = -1;
        boolean blurOn;
        int accentColor;
        float targetScrimAlpha;
        int maxBlurRadius;
        int lastTintColor = Integer.MIN_VALUE;
        android.view.ViewTreeObserver attachedObserver;
        android.view.ViewTreeObserver.OnPreDrawListener preDrawListener;

        ScrimBoostState(View tintView) {
            this.tintView = tintView;
        }

        void attachPreDraw(View stack) {
            if (preDrawListener == null || !stack.isAttachedToWindow()) return;
            android.view.ViewTreeObserver vto = stack.getViewTreeObserver();
            if (vto != null && vto.isAlive() && attachedObserver != vto) {
                detachPreDraw();
                vto.addOnPreDrawListener(preDrawListener);
                attachedObserver = vto;
            }
        }

        void detachPreDraw() {
            if (attachedObserver != null && preDrawListener != null && attachedObserver.isAlive()) {
                attachedObserver.removeOnPreDrawListener(preDrawListener);
            }
            attachedObserver = null;
        }

        void refreshConfig(Context ctx) {
            maxBlurRadius = dp(ctx, backdropBlurRadiusDp());
            blurOn = backdropBlurEnabled(ctx) && maxBlurRadius > 0;
            accentColor = scrimColor(ctx);
            targetScrimAlpha = scrimAlpha();
        }

        void releaseBlurSurface() {
            if (blurSurface != null) {
                try {
                    if (blurSurface.isValid()) {
                        try (SurfaceControl.Transaction tx = new SurfaceControl.Transaction()) {
                            tx.reparent(blurSurface, null);
                            tx.apply();
                        }
                    }
                    blurSurface.release();
                } catch (Throwable ignored) {
                }
                blurSurface = null;
            }
            parentSurface = null;
            blurShown = false;
            lastBlurAlpha = -1f;
            lastBlurRadius = -1;
            lastCropW = -1;
            lastCropH = -1;
        }

        void hideBlurSurface() {
            if (blurSurface != null && blurShown) {
                try {
                    if (blurSurface.isValid()) {
                        try (SurfaceControl.Transaction tx = new SurfaceControl.Transaction()) {
                            tx.setAlpha(blurSurface, 0f);
                            tx.setVisibility(blurSurface, false);
                            tx.apply();
                        }
                    }
                } catch (Throwable ignored) {
                }
                blurShown = false;
                lastBlurAlpha = 0f;
            }
        }

        void updateBlurSurface(View stack, float progress, int width, int height) {
            if (width <= 0 || height <= 0 || progress <= 0f) {
                hideBlurSurface();
                return;
            }
            try {
                Object viewRoot = XposedHelpers.callMethod(stack, "getViewRootImpl");
                if (viewRoot == null) return;
                SurfaceControl parentSc = (SurfaceControl) XposedHelpers.callMethod(viewRoot, "getSurfaceControl");
                if (parentSc == null || !parentSc.isValid()) return;

                if (parentSc != parentSurface || blurSurface == null || !blurSurface.isValid()) {
                    releaseBlurSurface();
                    SurfaceControl.Builder builder = new SurfaceControl.Builder()
                            .setName("BubbleBackdropBlur")
                            .setParent(parentSc);
                    XposedHelpers.callMethod(builder, "setEffectLayer");
                    blurSurface = builder.build();
                    parentSurface = parentSc;
                    cropRect.set(0, 0, width, height);
                    try (SurfaceControl.Transaction tx = new SurfaceControl.Transaction()) {
                        // TaskView uses APPLICATION_MEDIA_SUBLAYER (-2); -10 places blur behind both TaskView and Bubbles window
                        tx.setLayer(blurSurface, -10);
                        XposedHelpers.callMethod(tx, "setBackgroundBlurRadius", blurSurface, maxBlurRadius);
                        tx.setCrop(blurSurface, cropRect);
                        tx.setAlpha(blurSurface, progress);
                        tx.setVisibility(blurSurface, true);
                        tx.apply();
                    }
                    blurShown = true;
                    lastBlurRadius = maxBlurRadius;
                    lastCropW = width;
                    lastCropH = height;
                    lastBlurAlpha = progress;
                    return;
                }

                boolean needShow = !blurShown;
                boolean needRadius = lastBlurRadius != maxBlurRadius;
                boolean needCrop = lastCropW != width || lastCropH != height;
                boolean needAlpha = Math.abs(progress - lastBlurAlpha) > 0.002f;
                if (!needShow && !needRadius && !needCrop && !needAlpha) return;

                try (SurfaceControl.Transaction tx = new SurfaceControl.Transaction()) {
                    if (needShow) {
                        tx.setVisibility(blurSurface, true);
                        blurShown = true;
                    }
                    if (needRadius) {
                        XposedHelpers.callMethod(tx, "setBackgroundBlurRadius", blurSurface, maxBlurRadius);
                        lastBlurRadius = maxBlurRadius;
                    }
                    if (needCrop) {
                        cropRect.set(0, 0, width, height);
                        tx.setCrop(blurSurface, cropRect);
                        lastCropW = width;
                        lastCropH = height;
                    }
                    if (needAlpha || needShow) {
                        tx.setAlpha(blurSurface, progress);
                        lastBlurAlpha = progress;
                    }
                    tx.apply();
                }
            } catch (Throwable t) {
                log("BubbleStyleMod: blur surface update failed: " + t);
            }
        }
    }

    /**
     * SystemUI sets the scrim alpha itself (show / hide animation, drag to collapse), so instead of
     * fighting it, a second layer with the same color under it follows its alpha on every frame,
     * making the backdrop more opaque while keeping all of SystemUI's alpha changes.
     */
    private static ScrimBoostState ensureScrimBoost(ViewGroup stack, View scrim) {
        Object existing = stack.getTag(SCRIM_BOOST_TAG);
        if (existing instanceof ScrimBoostState) {
            ScrimBoostState existingState = (ScrimBoostState) existing;
            existingState.attachPreDraw(stack);
            return existingState;
        }

        Context ctx = stack.getContext();
        final View tintView = new View(ctx);
        tintView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        tintView.setAlpha(0f);

        final ScrimBoostState state = new ScrimBoostState(tintView);
        state.refreshConfig(ctx);

        stack.addView(tintView, stack.indexOfChild(scrim), new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        stack.setTag(SCRIM_BOOST_TAG, state);
        state.preDrawListener = () -> {
            try {
                int vis = scrim.getVisibility();
                if (tintView.getVisibility() != vis) tintView.setVisibility(vis);
                float elev = scrim.getElevation();
                if (tintView.getElevation() != elev) tintView.setElevation(elev);
                float tz = scrim.getTranslationZ();
                if (tintView.getTranslationZ() != tz) tintView.setTranslationZ(tz);

                float scrimCurAlpha = scrim.getAlpha();
                if (vis != View.VISIBLE || scrimCurAlpha <= 0f) {
                    state.hideBlurSurface();
                    if (tintView.getAlpha() != 0f) tintView.setAlpha(0f);
                    return true;
                }

                if (state.blurOn) {
                    float progress = Math.max(0f, Math.min(1f, scrimCurAlpha / SYSTEM_SCRIM_ALPHA));
                    int tintAlpha = Math.round(state.targetScrimAlpha * progress * 255f);
                    int tintColor = (state.accentColor & 0x00FFFFFF) | (tintAlpha << 24);
                    if (state.lastTintColor != tintColor) {
                        setColor(tintView, tintColor);
                        state.lastTintColor = tintColor;
                    }
                    if (tintView.getAlpha() != 1f) tintView.setAlpha(1f);
                    state.updateBlurSurface(stack, progress, stack.getWidth(), stack.getHeight());
                    return true;
                }
                state.hideBlurSurface();
                float alpha = boostAlpha(scrimCurAlpha, state.targetScrimAlpha);
                if (tintView.getAlpha() != alpha) tintView.setAlpha(alpha);
            } catch (Throwable t) {
                log("BubbleStyleMod: scrim boost update failed: " + t);
            }
            return true;
        };
        stack.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                state.attachPreDraw(v);
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                state.detachPreDraw();
                state.releaseBlurSurface();
            }
        });
        state.attachPreDraw(stack);
        return state;
    }

    /** Re-tints the scrim every time it is shown, so theme / wallpaper changes are picked up. */
    private static void tintScrim(ViewGroup stack) {
        try {
            View scrim = (View) XposedHelpers.getObjectField(stack, "mScrim");
            if (scrim == null) return;
            ScrimBoostState state = ensureScrimBoost(stack, scrim);
            state.refreshConfig(stack.getContext());
            int color = state.accentColor;
            int scrimDrawableColor = color;
            float targetAlpha = state.targetScrimAlpha;
            if (targetAlpha < SYSTEM_SCRIM_ALPHA) {
                // Scale the drawable alpha so SystemUI's 0.32f view alpha lands on targetAlpha
                int scaledAlpha = Math.round((targetAlpha / SYSTEM_SCRIM_ALPHA) * 255f);
                scrimDrawableColor = (color & 0x00FFFFFF) | (scaledAlpha << 24);
            }
            setColor(scrim, state.blurOn ? 0x00000000 : scrimDrawableColor);
            if (!state.blurOn) {
                setColor(state.tintView, color);
                state.lastTintColor = color;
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
                stackViewClass.after("updateOverflow").run(param -> positionOverflowIfNeeded(param.getThisObject()));
                stackViewClass.after("addBubble").run(param -> positionOverflowIfNeeded(param.getThisObject()));
            } else {
                log("BubbleStyleMod: " + STACK_VIEW + " not found");
            }

            ReflectedClass badgedIconClass = ReflectedClass.ofIfPossible(BADGED_ICON);
            if (badgedIconClass.getClazz() != null) {
                badgedIconClass.after("initialize").run(param -> applyIconShadow(param.getThisObject()));
                if (mReplaceOverflowIcon) {
                    badgedIconClass.after("setRenderedBubble").run(param -> {
                        Object bubble = param.args.length > 0 ? param.args[0] : null;
                        if (bubble != null && bubble.getClass().getName().equals(BUBBLE_OVERFLOW)) {
                            applyOverflowIcon(param.getThisObject());
                        }
                    });
                }
            } else {
                log("BubbleStyleMod: " + BADGED_ICON + " not found");
            }

            if (mReplaceOverflowIcon) {
                ReflectedClass overflowClass = ReflectedClass.ofIfPossible(BUBBLE_OVERFLOW);
                if (overflowClass.getClazz() != null) {
                    overflowClass.after("updateBtnTheme").run(param -> {
                        try {
                            Object btn = XposedHelpers.getObjectField(param.thisObject, "overflowBtn");
                            if (btn instanceof View) applyOverflowIcon((View) btn);
                        } catch (Throwable t) {
                            log("BubbleStyleMod: overflow updateBtnTheme failed: " + t);
                        }
                    });
                }
            }

            ReflectedClass positionerClass = ReflectedClass.ofIfPossible("com.android.wm.shell.bubbles.BubblePositioner");
            if (positionerClass.getClazz() != null) {
                positionerClass.after("updateInternal").run(param -> {
                    try {
                        Context ctx = (Context) XposedHelpers.getObjectField(param.thisObject, "mContext");
                        int spacing = XposedHelpers.getIntField(param.thisObject, "mSpacingBetweenBubbles");
                        // Add 14dp: 5dp border on each adjacent bubble (10dp) + 4dp visible gap
                        XposedHelpers.setIntField(param.thisObject, "mSpacingBetweenBubbles", spacing + dp(ctx, 14));
                    } catch (Throwable t) {
                        log("BubbleStyleMod: failed to increase bubble spacing: " + t);
                    }
                });
            }
            log("BubbleStyleMod successfully applied.");
        } catch (Throwable t) {
            log("Error hooking bubble views for styling: " + t);
        }
    }
}
