package dev.beyman.pixeltaskbarenabler.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.ClickableSpan;
import android.text.style.MetricAffectingSpan;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;

import dev.beyman.pixeltaskbarenabler.MainActivity;
import dev.beyman.pixeltaskbarenabler.R;

/**
 * Shared UI utilities for haptics, sliders, switch cards, color swatches, and option labels.
 */
public final class UiHelpers {

    private UiHelpers() {
    }

    public static void vibrate(@NonNull View v, @NonNull MainActivity.VibrateType type) {
        int feedback = type == MainActivity.VibrateType.CLOCK_TICK
                ? HapticFeedbackConstants.CLOCK_TICK
                : HapticFeedbackConstants.VIRTUAL_KEY;
        v.performHapticFeedback(feedback);
    }

    public static void applyBottomNavBarInsets(NestedScrollView scrollView) {
        if (scrollView == null) return;
        final int baseBottom = scrollView.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(scrollView, (v, insets) -> {
            Insets navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
            int bottomInset = navBars.bottom;
            if (bottomInset == 0) {
                WindowInsetsCompat rootInsets = ViewCompat.getRootWindowInsets(v);
                if (rootInsets != null) {
                    bottomInset = rootInsets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
                }
            }
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), baseBottom + bottomInset);
            return insets;
        });
    }

    public static void attachScrollEdgeHaptics(NestedScrollView scrollView) {
        if (scrollView == null) return;
        scrollView.setOnScrollChangeListener(new NestedScrollView.OnScrollChangeListener() {
            boolean hitTop = true;
            boolean hitBottom = false;

            @Override
            public void onScrollChange(
                    @NonNull NestedScrollView v,
                    int scrollX,
                    int scrollY,
                    int oldScrollX,
                    int oldScrollY) {
                boolean canScrollUp = v.canScrollVertically(-1);
                boolean canScrollDown = v.canScrollVertically(1);

                if (!canScrollUp && !hitTop) {
                    hitTop = true;
                    vibrate(v, MainActivity.VibrateType.CLOCK_TICK);
                } else if (canScrollUp) {
                    hitTop = false;
                }

                if (!canScrollDown && !hitBottom) {
                    hitBottom = true;
                    vibrate(v, MainActivity.VibrateType.CLOCK_TICK);
                } else if (canScrollDown) {
                    hitBottom = false;
                }
            }
        });
    }

    /**
     * Prevents vertical scroll containers from swallowing horizontal slider drags while avoiding
     * accidental snaps when tapping/scrolling past a slider.
     */
    @SuppressLint("ClickableViewAccessibility")
    public static void setupSliderTouchInterception(@NonNull Slider slider) {
        slider.setOnTouchListener(new View.OnTouchListener() {
            private float startX;
            private float startY;
            private final int touchSlop = ViewConfiguration.get(slider.getContext()).getScaledTouchSlop();
            private boolean isDragging = false;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (!v.isEnabled()) return false;

                int action = event.getActionMasked();
                switch (action) {
                    case MotionEvent.ACTION_DOWN:
                        startX = event.getX();
                        startY = event.getY();
                        isDragging = false;
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        if (!isDragging) {
                            float dx = Math.abs(event.getX() - startX);
                            float dy = Math.abs(event.getY() - startY);

                            if (dx > touchSlop && dx > dy) {
                                isDragging = true;
                                v.getParent().requestDisallowInterceptTouchEvent(true);

                                MotionEvent downEvent = MotionEvent.obtain(event);
                                downEvent.setAction(MotionEvent.ACTION_DOWN);
                                v.onTouchEvent(downEvent);
                                downEvent.recycle();
                            }
                        }

                        if (isDragging) {
                            v.onTouchEvent(event);
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (isDragging) {
                            v.onTouchEvent(event);
                            v.getParent().requestDisallowInterceptTouchEvent(false);
                        } else if (action == MotionEvent.ACTION_UP) {
                            MotionEvent downEvent = MotionEvent.obtain(event);
                            downEvent.setAction(MotionEvent.ACTION_DOWN);
                            v.onTouchEvent(downEvent);
                            downEvent.recycle();
                            v.onTouchEvent(event);
                        }
                        isDragging = false;
                        return true;
                }
                return false;
            }
        });
    }

    public static void setSliderValueSafe(@NonNull Slider slider, float raw) {
        float clamped = Math.max(slider.getValueFrom(), Math.min(slider.getValueTo(), raw));
        float step = slider.getStepSize();
        if (step > 0f) {
            clamped = slider.getValueFrom() + Math.round((clamped - slider.getValueFrom()) / step) * step;
            clamped = Math.max(slider.getValueFrom(), Math.min(slider.getValueTo(), clamped));
        }
        slider.setValue(clamped);
    }

    public static void bindSwitchCardTap(@NonNull View root, int cardId, int switchId) {
        MaterialCardView card = root.findViewById(cardId);
        MaterialSwitch sw = root.findViewById(switchId);
        if (card == null || sw == null) return;
        card.setOnClickListener(v -> {
            if (!card.isEnabled() || !sw.isEnabled()) return;
            sw.toggle();
        });
    }

    public static void setSwitchCardEnabled(@NonNull View root, int cardId, int switchId, boolean enabled) {
        MaterialCardView card = root.findViewById(cardId);
        if (card != null) {
            card.setAlpha(enabled ? 1.0f : 0.5f);
            card.setEnabled(enabled);
            card.setClickable(enabled);
        }
        MaterialSwitch sw = root.findViewById(switchId);
        if (sw != null) {
            sw.setEnabled(enabled);
        }
    }

    public static void setSliderCardEnabled(@NonNull View root, int cardId, int sliderId, boolean enabled) {
        MaterialCardView card = root.findViewById(cardId);
        if (card != null) {
            card.setAlpha(enabled ? 1.0f : 0.5f);
            card.setEnabled(enabled);
        }
        Slider slider = root.findViewById(sliderId);
        if (slider != null) {
            slider.setEnabled(enabled);
        }
    }

    public static void setClickableCardEnabled(@NonNull View root, int cardId, boolean enabled) {
        MaterialCardView card = root.findViewById(cardId);
        if (card == null) return;
        card.setEnabled(enabled);
        card.setClickable(enabled);
        card.setAlpha(enabled ? 1.0f : 0.5f);
    }

    public static void updateColorSwatchPreview(
            @NonNull View root,
            int valueViewId,
            int swatchViewId,
            int argb) {
        TextView valueView = root.findViewById(valueViewId);
        int a255 = (argb >>> 24) & 0xFF;
        if (valueView != null) {
            if (a255 >= 255) {
                valueView.setText(String.format("#%06X", argb & 0x00FFFFFF));
            } else {
                int pct = Math.round(a255 * 100f / 255f);
                valueView.setText(String.format("#%06X \u00B7 %d%%", argb & 0x00FFFFFF, pct));
            }
        }
        View swatch = root.findViewById(swatchViewId);
        if (swatch != null) {
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(0xFF000000 | (argb & 0x00FFFFFF));
            bg.setStroke(
                    (int) TypedValue.applyDimension(
                            TypedValue.COMPLEX_UNIT_DIP, 1.5f, root.getResources().getDisplayMetrics()),
                    0x40888888);
            swatch.setBackground(bg);
        }
    }

    public static int resolveThemeDefaultColor(@NonNull Context context, int resDark, int resLight, int alpha) {
        boolean dark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        try {
            int c = context.getColor(dark ? resDark : resLight);
            return ((alpha & 0xFF) << 24) | (c & 0x00FFFFFF);
        } catch (Throwable ignored) {
            return (alpha << 24) | 0x6750A4;
        }
    }

    @NonNull
    public static String getDismissPositionLabel(@NonNull Context context, String dismissPosition) {
        if ("TOP_MIDDLE".equals(dismissPosition)) return context.getString(R.string.dismiss_pos_top);
        if ("LEFT_MIDDLE".equals(dismissPosition)) return context.getString(R.string.dismiss_pos_left);
        if ("RIGHT_MIDDLE".equals(dismissPosition)) return context.getString(R.string.dismiss_pos_right);
        if ("BOTTOM_MIDDLE".equals(dismissPosition)) return context.getString(R.string.dismiss_pos_bottom);
        return context.getString(R.string.dismiss_pos_center);
    }

    /**
     * Applies Space Mono Bold to all clickable/URL spans inside the given TextView.
     */
    public static void applySpaceMonoToLinks(@NonNull TextView textView) {
        CharSequence text = textView.getText();
        if (!(text instanceof Spanned)) return;
        Typeface spaceMono = ResourcesCompat.getFont(textView.getContext(), R.font.spacemono_bold);
        if (spaceMono == null) return;
        Spanned spanned = (Spanned) text;
        ClickableSpan[] spans = spanned.getSpans(0, spanned.length(), ClickableSpan.class);
        if (spans.length == 0) return;

        SpannableStringBuilder ssb = new SpannableStringBuilder(spanned);
        for (ClickableSpan span : spans) {
            int start = ssb.getSpanStart(span);
            int end = ssb.getSpanEnd(span);
            ssb.setSpan(new MetricAffectingSpan() {
                @Override
                public void updateDrawState(@NonNull TextPaint tp) {
                    tp.setTypeface(spaceMono);
                }

                @Override
                public void updateMeasureState(@NonNull TextPaint tp) {
                    tp.setTypeface(spaceMono);
                }
            }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        textView.setText(ssb);
    }
}
