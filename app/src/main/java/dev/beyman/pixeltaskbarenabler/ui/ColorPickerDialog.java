package dev.beyman.pixeltaskbarenabler.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

import dev.beyman.pixeltaskbarenabler.R;
import dev.beyman.pixeltaskbarenabler.utils.ThemeColorRoles;

/**
 * Modern Material 3 color picker dialog matching a Figma/iOS-style picker with a 2D
 * saturation/value canvas, hue + checkerboard alpha bars, RGB/HEX/HSV segmented inputs,
 * dynamic Material You theme swatches, and persistent saved swatches.
 */
public final class ColorPickerDialog {

    public interface OnColorSelectedListener {
        void onColorSelected(int argb, String themeRole);
    }

    private static final String PREF_SAVED_SWATCHES = "color_picker_saved_swatches";
    private static final String DEFAULT_SAVED_SWATCHES =
            "#FF8E9299,#FF5856D6,#FF34C759,#FFFF6B3D,#FFE54865,#FFFFD43B,#FF2A9D8F,#FF72DDF7,#FF6C5CE7";

    private static final int MODE_RGB = 0;
    private static final int MODE_HEX = 1;
    private static final int MODE_HSV = 2;

    private ColorPickerDialog() {
    }

    public static void show(Context context, SharedPreferences prefs, String title,
                            int initialArgb, String initialThemeRole,
                            int defaultResetArgb, String defaultResetRole,
                            OnColorSelectedListener listener) {
        final float dp = context.getResources().getDisplayMetrics().density;
        final boolean dark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        final String[] activeRole = new String[]{initialThemeRole != null ? initialThemeRole : ""};
        int effectiveInitial = ThemeColorRoles.resolveArgb(context, activeRole[0], dark, initialArgb);
        final float[] hsv = new float[3];
        Color.colorToHSV(0xFF000000 | (effectiveInitial & 0x00FFFFFF), hsv);
        final int[] alpha = new int[]{(effectiveInitial >>> 24) & 0xFF};
        final int[] mode = new int[]{MODE_RGB};
        final boolean[] syncing = new boolean[]{false};

        int onSurface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0xFF1C1B1F);
        int onSurfaceVar = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F);
        int surfaceContainerHigh = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainerHighest, 0xFFE6E0E9);
        int outlineVariant = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutlineVariant, 0xFFCAC4D0);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * dp);
        root.setPadding(pad, Math.round(16 * dp), pad, Math.round(18 * dp));

        // 1. Header: title + close '✕' button
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, Math.round(14 * dp));

        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setTextColor(onSurface);
        header.addView(titleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView closeBtn = new TextView(context);
        closeBtn.setText("\u2715");
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        closeBtn.setTextColor(onSurface);
        closeBtn.setGravity(Gravity.CENTER);
        TypedValue rippleOut = new TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, rippleOut, true)) {
            closeBtn.setBackgroundResource(rippleOut.resourceId);
        }
        int closeSize = Math.round(32 * dp);
        header.addView(closeBtn, new LinearLayout.LayoutParams(closeSize, closeSize));
        root.addView(header);

        // 2. 2D Saturation-Value Canvas
        final SaturationValueView svCanvas = new SaturationValueView(context, dp);
        svCanvas.setHue(hsv[0]);
        svCanvas.setSatVal(hsv[1], hsv[2]);
        root.addView(svCanvas, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(186 * dp)));

        // 3. Eyedropper reset button + Hue & Alpha bars
        LinearLayout slidersRow = new LinearLayout(context);
        slidersRow.setOrientation(LinearLayout.HORIZONTAL);
        slidersRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams slidersRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slidersRowLp.topMargin = Math.round(16 * dp);
        root.addView(slidersRow, slidersRowLp);

        ImageButton eyedropper = new ImageButton(context);
        eyedropper.setImageResource(R.drawable.ic_eyedropper);
        eyedropper.setColorFilter(onSurfaceVar);
        if (rippleOut.resourceId != 0) eyedropper.setBackgroundResource(rippleOut.resourceId);
        int eyeSize = Math.round(32 * dp);
        slidersRow.addView(eyedropper, new LinearLayout.LayoutParams(eyeSize, eyeSize));

        LinearLayout barsCol = new LinearLayout(context);
        barsCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams barsColLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        barsColLp.setMarginStart(Math.round(12 * dp));
        slidersRow.addView(barsCol, barsColLp);

        final HueBarView hueBar = new HueBarView(context, dp);
        hueBar.setHue(hsv[0]);
        barsCol.addView(hueBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(26 * dp)));

        final AlphaBarView alphaBar = new AlphaBarView(context, dp);
        alphaBar.setColor(Color.HSVToColor(hsv), alpha[0]);
        LinearLayout.LayoutParams alphaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(26 * dp));
        alphaLp.topMargin = Math.round(6 * dp);
        barsCol.addView(alphaBar, alphaLp);

        // 4. Mode Dropdown + Segmented Channel Inputs
        LinearLayout inputsRow = new LinearLayout(context);
        inputsRow.setOrientation(LinearLayout.HORIZONTAL);
        inputsRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams inputsRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        inputsRowLp.topMargin = Math.round(14 * dp);
        root.addView(inputsRow, inputsRowLp);

        final TextView modePill = new TextView(context);
        modePill.setText("RGB \u25BE");
        modePill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        modePill.setTypeface(Typeface.DEFAULT_BOLD);
        modePill.setTextColor(onSurface);
        modePill.setGravity(Gravity.CENTER);
        modePill.setPadding(Math.round(12 * dp), Math.round(10 * dp), Math.round(12 * dp), Math.round(10 * dp));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(surfaceContainerHigh);
        pillBg.setCornerRadius(10 * dp);
        modePill.setBackground(pillBg);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(40 * dp));
        pillLp.setMarginEnd(Math.round(10 * dp));
        inputsRow.addView(modePill, pillLp);

        final LinearLayout segmentedBox = new LinearLayout(context);
        segmentedBox.setOrientation(LinearLayout.HORIZONTAL);
        segmentedBox.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable segBg = new GradientDrawable();
        segBg.setCornerRadius(10 * dp);
        segBg.setStroke(Math.round(1 * dp), outlineVariant);
        segmentedBox.setBackground(segBg);
        inputsRow.addView(segmentedBox, new LinearLayout.LayoutParams(0, Math.round(40 * dp), 1f));

        final EditText c1Input = createSegmentInput(context, onSurface);
        final EditText c2Input = createSegmentInput(context, onSurface);
        final EditText c3Input = createSegmentInput(context, onSurface);
        final EditText hexInput = createSegmentInput(context, onSurface);
        final EditText alphaInput = createSegmentInput(context, onSurface);

        final List<SwatchDotView> allSwatches = new ArrayList<>();
        final LinearLayout savedRow = new LinearLayout(context);

        final Runnable[] refreshUiRef = new Runnable[1];
        final Runnable refreshSwatchesSelection = () -> {
            int curRgb = Color.HSVToColor(hsv) & 0x00FFFFFF;
            String role = activeRole[0];
            for (SwatchDotView dot : allSwatches) {
                if (dot.roleId != null) {
                    dot.setSelected(!role.isEmpty() && dot.roleId.equals(role));
                } else {
                    dot.setSelected(role.isEmpty() && (dot.color & 0x00FFFFFF) == curRgb);
                }
            }
        };

        final Runnable syncFieldsFromColor = () -> {
            syncing[0] = true;
            int rgb = Color.HSVToColor(hsv);
            if (mode[0] == MODE_RGB) {
                c1Input.setText(String.valueOf(Color.red(rgb)));
                c2Input.setText(String.valueOf(Color.green(rgb)));
                c3Input.setText(String.valueOf(Color.blue(rgb)));
            } else if (mode[0] == MODE_HEX) {
                hexInput.setText(String.format("#%06X", rgb & 0x00FFFFFF));
            } else {
                c1Input.setText(String.valueOf(Math.round(hsv[0])));
                c2Input.setText(String.valueOf(Math.round(hsv[1] * 100f)));
                c3Input.setText(String.valueOf(Math.round(hsv[2] * 100f)));
            }
            alphaInput.setText(String.valueOf(Math.round(alpha[0] * 100f / 255f)));
            syncing[0] = false;
        };

        final Runnable rebuildSegments = () -> {
            segmentedBox.removeAllViews();
            if (mode[0] == MODE_HEX) {
                hexInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
                hexInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7)});
                segmentedBox.addView(hexInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 2.5f));
            } else {
                int numericType = InputType.TYPE_CLASS_NUMBER;
                InputFilter[] len3 = new InputFilter[]{new InputFilter.LengthFilter(3)};
                for (EditText et : new EditText[]{c1Input, c2Input, c3Input}) {
                    et.setInputType(numericType);
                    et.setFilters(len3);
                }
                segmentedBox.addView(c1Input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
                segmentedBox.addView(createVerticalDivider(context, dp, outlineVariant));
                segmentedBox.addView(c2Input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
                segmentedBox.addView(createVerticalDivider(context, dp, outlineVariant));
                segmentedBox.addView(c3Input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }
            segmentedBox.addView(createVerticalDivider(context, dp, outlineVariant));
            LinearLayout alphaCell = new LinearLayout(context);
            alphaCell.setOrientation(LinearLayout.HORIZONTAL);
            alphaCell.setGravity(Gravity.CENTER);
            alphaCell.setPadding(Math.round(4 * dp), 0, Math.round(6 * dp), 0);
            alphaInput.setInputType(InputType.TYPE_CLASS_NUMBER);
            alphaInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(3)});
            alphaCell.addView(alphaInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            TextView pct = new TextView(context);
            pct.setText("%");
            pct.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            pct.setTextColor(onSurfaceVar);
            alphaCell.addView(pct);
            segmentedBox.addView(alphaCell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.35f));
            syncFieldsFromColor.run();
        };

        refreshUiRef[0] = () -> {
            int opaqueRgb = Color.HSVToColor(hsv);
            svCanvas.setHue(hsv[0]);
            svCanvas.setSatVal(hsv[1], hsv[2]);
            hueBar.setHue(hsv[0]);
            alphaBar.setColor(opaqueRgb, alpha[0]);
            syncFieldsFromColor.run();
            refreshSwatchesSelection.run();
        };

        TextWatcher channelWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (syncing[0]) return;
                try {
                    if (mode[0] == MODE_RGB) {
                        int r = clampInt(parseSafeInt(c1Input.getText().toString()), 0, 255);
                        int g = clampInt(parseSafeInt(c2Input.getText().toString()), 0, 255);
                        int b = clampInt(parseSafeInt(c3Input.getText().toString()), 0, 255);
                        Color.RGBToHSV(r, g, b, hsv);
                    } else if (mode[0] == MODE_HEX) {
                        String raw = hexInput.getText().toString().trim();
                        if (!raw.startsWith("#")) raw = "#" + raw;
                        if (raw.length() == 7) {
                            int parsed = Color.parseColor(raw);
                            Color.colorToHSV(parsed, hsv);
                        } else {
                            return;
                        }
                    } else {
                        hsv[0] = clampInt(parseSafeInt(c1Input.getText().toString()), 0, 360);
                        hsv[1] = clampInt(parseSafeInt(c2Input.getText().toString()), 0, 100) / 100f;
                        hsv[2] = clampInt(parseSafeInt(c3Input.getText().toString()), 0, 100) / 100f;
                    }
                    activeRole[0] = "";

                    syncing[0] = true;
                    int opaqueRgb = Color.HSVToColor(hsv);
                    svCanvas.setHue(hsv[0]);
                    svCanvas.setSatVal(hsv[1], hsv[2]);
                    hueBar.setHue(hsv[0]);
                    alphaBar.setColor(opaqueRgb, alpha[0]);
                    refreshSwatchesSelection.run();
                    syncing[0] = false;
                } catch (Throwable ignored) {
                }
            }
        };
        TextWatcher alphaWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (syncing[0]) return;
                try {
                    int pct = clampInt(parseSafeInt(alphaInput.getText().toString()), 0, 100);
                    alpha[0] = Math.round(pct * 255f / 100f);
                    syncing[0] = true;
                    alphaBar.setColor(Color.HSVToColor(hsv), alpha[0]);
                    syncing[0] = false;
                } catch (Throwable ignored) {
                }
            }
        };
        c1Input.addTextChangedListener(channelWatcher);
        c2Input.addTextChangedListener(channelWatcher);
        c3Input.addTextChangedListener(channelWatcher);
        hexInput.addTextChangedListener(channelWatcher);
        alphaInput.addTextChangedListener(alphaWatcher);

        modePill.setOnClickListener(v -> {
            PopupMenu popup = new PopupMenu(context, modePill);
            popup.getMenu().add(0, MODE_RGB, 0, "RGB");
            popup.getMenu().add(0, MODE_HEX, 1, "HEX");
            popup.getMenu().add(0, MODE_HSV, 2, "HSV");
            popup.setOnMenuItemClickListener(item -> {
                mode[0] = item.getItemId();
                modePill.setText((mode[0] == MODE_RGB ? "RGB" : mode[0] == MODE_HEX ? "HEX" : "HSV") + " \u25BE");
                rebuildSegments.run();
                return true;
            });
            popup.show();
        });

        rebuildSegments.run();

        svCanvas.setOnChangeListener((s, v) -> {
            activeRole[0] = "";
            hsv[1] = s;
            hsv[2] = v;
            refreshUiRef[0].run();
        });
        hueBar.setOnHueChangeListener(h -> {
            activeRole[0] = "";
            hsv[0] = h;
            refreshUiRef[0].run();
        });
        alphaBar.setOnAlphaChangeListener(a -> {
            alpha[0] = a;
            refreshUiRef[0].run();
        });
        eyedropper.setOnClickListener(v -> {
            activeRole[0] = defaultResetRole != null ? defaultResetRole : "";
            int resetColor = ThemeColorRoles.resolveArgb(context, activeRole[0], dark, defaultResetArgb);
            Color.colorToHSV(0xFF000000 | (resetColor & 0x00FFFFFF), hsv);
            alpha[0] = (resetColor >>> 24) & 0xFF;
            refreshUiRef[0].run();
        });

        // 5. Theme Colors Row
        TextView themeHeader = new TextView(context);
        themeHeader.setText(R.string.bubble_backdrop_custom_color_theme);
        themeHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        themeHeader.setTypeface(Typeface.DEFAULT_BOLD);
        themeHeader.setTextColor(onSurface);
        LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        thLp.topMargin = Math.round(14 * dp);
        thLp.bottomMargin = Math.round(8 * dp);
        root.addView(themeHeader, thLp);

        HorizontalScrollView themeScroll = new HorizontalScrollView(context);
        themeScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout themeRow = new LinearLayout(context);
        themeRow.setOrientation(LinearLayout.HORIZONTAL);
        themeRow.setGravity(Gravity.CENTER_VERTICAL);
        List<Integer> seenThemeColors = new ArrayList<>();
        for (ThemeColorRoles.Role role : ThemeColorRoles.ROLES) {
            int themeColor = ThemeColorRoles.resolveOpaqueRgb(context, role.id, dark, 0);
            if (themeColor == 0) continue;
            boolean isActive = role.id.equals(activeRole[0]);
            if (!isActive && seenThemeColors.contains(themeColor)) continue;
            seenThemeColors.add(themeColor);
            SwatchDotView dot = new SwatchDotView(context, dp, themeColor, role.id);
            dot.setOnClickListener(v -> {
                activeRole[0] = role.id;
                Color.colorToHSV(0xFF000000 | (themeColor & 0x00FFFFFF), hsv);
                refreshUiRef[0].run();
            });
            allSwatches.add(dot);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Math.round(30 * dp), Math.round(30 * dp));
            dlp.setMarginEnd(Math.round(8 * dp));
            themeRow.addView(dot, dlp);
        }
        themeScroll.addView(themeRow);
        root.addView(themeScroll);

        // 6. Saved Colors Section (+ button & persistent swatches)
        LinearLayout savedHeader = new LinearLayout(context);
        savedHeader.setOrientation(LinearLayout.HORIZONTAL);
        savedHeader.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shLp.topMargin = Math.round(12 * dp);
        shLp.bottomMargin = Math.round(6 * dp);
        root.addView(savedHeader, shLp);

        TextView savedLabel = new TextView(context);
        savedLabel.setText(R.string.color_picker_saved_colors);
        savedLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        savedLabel.setTypeface(Typeface.DEFAULT_BOLD);
        savedLabel.setTextColor(onSurface);
        savedHeader.addView(savedLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView addSwatchBtn = new TextView(context);
        addSwatchBtn.setText("+");
        addSwatchBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        addSwatchBtn.setTextColor(onSurface);
        addSwatchBtn.setGravity(Gravity.CENTER);
        if (rippleOut.resourceId != 0) addSwatchBtn.setBackgroundResource(rippleOut.resourceId);
        int addSize = Math.round(32 * dp);
        savedHeader.addView(addSwatchBtn, new LinearLayout.LayoutParams(addSize, addSize));

        HorizontalScrollView savedScroll = new HorizontalScrollView(context);
        savedScroll.setHorizontalScrollBarEnabled(false);
        savedRow.setOrientation(LinearLayout.HORIZONTAL);
        savedRow.setGravity(Gravity.CENTER_VERTICAL);
        savedScroll.addView(savedRow);
        root.addView(savedScroll);

        final List<Integer> savedList = loadSavedSwatches(prefs);
        final Runnable[] rebuildSavedRow = new Runnable[1];
        rebuildSavedRow[0] = () -> {
            for (int i = 0; i < savedRow.getChildCount(); i++) {
                View child = savedRow.getChildAt(i);
                if (child instanceof SwatchDotView) allSwatches.remove(child);
            }
            savedRow.removeAllViews();
            for (int i = 0; i < savedList.size(); i++) {
                final int idx = i;
                final int swatchColor = savedList.get(i);
                SwatchDotView dot = new SwatchDotView(context, dp, swatchColor, null);
                dot.setOnClickListener(v -> {
                    activeRole[0] = "";
                    Color.colorToHSV(0xFF000000 | (swatchColor & 0x00FFFFFF), hsv);
                    alpha[0] = (swatchColor >>> 24) & 0xFF;
                    refreshUiRef[0].run();
                });
                dot.setOnLongClickListener(v -> {
                    if (savedList.size() > 1) {
                        savedList.remove(idx);
                        saveSwatches(prefs, savedList);
                        rebuildSavedRow[0].run();
                        refreshSwatchesSelection.run();
                    }
                    return true;
                });
                allSwatches.add(dot);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Math.round(30 * dp), Math.round(30 * dp));
                dlp.setMarginEnd(Math.round(8 * dp));
                savedRow.addView(dot, dlp);
            }
            refreshSwatchesSelection.run();
        };
        rebuildSavedRow[0].run();

        addSwatchBtn.setOnClickListener(v -> {
            int argb = Color.HSVToColor(alpha[0], hsv);
            if (!savedList.contains(argb)) {
                savedList.add(0, argb);
                saveSwatches(prefs, savedList);
                rebuildSavedRow[0].run();
            }
        });

        // 7. Full-width Confirm button
        MaterialButton confirmBtn = new MaterialButton(context);
        confirmBtn.setText(R.string.bubble_backdrop_custom_color_apply);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnLp.topMargin = Math.round(16 * dp);
        root.addView(confirmBtn, btnLp);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setView(root)
                .create();
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        confirmBtn.setOnClickListener(v -> {
            if (listener != null) listener.onColorSelected(Color.HSVToColor(alpha[0], hsv), activeRole[0]);
            dialog.dismiss();
        });
        dialog.show();
    }

    private static EditText createSegmentInput(Context context, int textColor) {
        EditText et = new EditText(context);
        et.setBackground(null);
        et.setGravity(Gravity.CENTER);
        et.setSingleLine(true);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        et.setTextColor(textColor);
        et.setPadding(2, 0, 2, 0);
        return et;
    }

    private static View createVerticalDivider(Context context, float dp, int color) {
        View div = new View(context);
        div.setBackgroundColor(color);
        div.setLayoutParams(new LinearLayout.LayoutParams(Math.max(1, Math.round(dp)), ViewGroup.LayoutParams.MATCH_PARENT));
        return div;
    }

    private static int parseSafeInt(String s) {
        if (s == null || s.trim().isEmpty()) return 0;
        return Integer.parseInt(s.trim());
    }

    private static int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static List<Integer> loadSavedSwatches(SharedPreferences prefs) {
        String raw = prefs != null ? prefs.getString(PREF_SAVED_SWATCHES, DEFAULT_SAVED_SWATCHES) : DEFAULT_SAVED_SWATCHES;
        List<Integer> list = new ArrayList<>();
        if (raw != null) {
            for (String part : raw.split(",")) {
                try {
                    String trimmed = part.trim();
                    if (!trimmed.isEmpty()) list.add(Color.parseColor(trimmed));
                } catch (Throwable ignored) {
                }
            }
        }
        if (list.isEmpty()) list.add(0xFF5856D6);
        return list;
    }

    private static void saveSwatches(SharedPreferences prefs, List<Integer> list) {
        if (prefs == null) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(String.format("#%08X", list.get(i)));
        }
        prefs.edit().putString(PREF_SAVED_SWATCHES, sb.toString()).apply();
    }

    // ------------------------------------------------------------------ Custom Views

    private static final class SaturationValueView extends View {
        interface OnChangeListener {
            void onChange(float sat, float val);
        }

        private final float mDp;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mThumbFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mThumbStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mClipPath = new Path();
        private final RectF mBounds = new RectF();
        private Shader mValShader;
        private float mHue = 0f, mSat = 1f, mVal = 1f;
        private OnChangeListener mListener;

        SaturationValueView(Context context, float dp) {
            super(context);
            mDp = dp;
            setLayerType(LAYER_TYPE_SOFTWARE, null);
            mThumbFill.setStyle(Paint.Style.FILL);
            mThumbStroke.setStyle(Paint.Style.STROKE);
            mThumbStroke.setColor(0xFFFFFFFF);
            mThumbStroke.setStrokeWidth(3.5f * dp);
            mThumbStroke.setShadowLayer(3f * dp, 0f, 1f * dp, 0x55000000);
        }

        void setOnChangeListener(OnChangeListener l) {
            mListener = l;
        }

        void setHue(float hue) {
            if (mHue != hue) {
                mHue = hue;
                invalidate();
            }
        }

        void setSatVal(float sat, float val) {
            mSat = sat;
            mVal = val;
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            mBounds.set(0, 0, w, h);
            mClipPath.reset();
            mClipPath.addRoundRect(mBounds, 16f * mDp, 16f * mDp, Path.Direction.CW);
            mValShader = new LinearGradient(0f, 0f, 0f, h, 0xFFFFFFFF, 0xFF000000, Shader.TileMode.CLAMP);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            int pureHue = Color.HSVToColor(new float[]{mHue, 1f, 1f});
            Shader satShader = new LinearGradient(0f, 0f, w, 0f, 0xFFFFFFFF, pureHue, Shader.TileMode.CLAMP);
            mPaint.setShader(new ComposeShader(mValShader, satShader, PorterDuff.Mode.MULTIPLY));
            int save = canvas.save();
            canvas.clipPath(mClipPath);
            canvas.drawRect(0f, 0f, w, h, mPaint);
            canvas.restoreToCount(save);

            float cx = Math.max(0f, Math.min(w, mSat * w));
            float cy = Math.max(0f, Math.min(h, (1f - mVal) * h));
            float r = 9f * mDp;
            mThumbFill.setColor(Color.HSVToColor(new float[]{mHue, mSat, mVal}));
            canvas.drawCircle(cx, cy, r, mThumbFill);
            canvas.drawCircle(cx, cy, r, mThumbStroke);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                int w = Math.max(1, getWidth());
                int h = Math.max(1, getHeight());
                float sat = Math.max(0f, Math.min(1f, event.getX() / w));
                float val = Math.max(0f, Math.min(1f, 1f - event.getY() / h));
                if (mListener != null) mListener.onChange(sat, val);
                return true;
            }
            return super.onTouchEvent(event);
        }
    }

    private static final class HueBarView extends View {
        interface OnHueChangeListener {
            void onHueChanged(float hue);
        }

        private static final int[] HUE_COLORS = new int[]{
                0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000
        };
        private final float mDp;
        private final Paint mTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mThumbFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mThumbStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mTrack = new RectF();
        private float mHue = 0f;
        private OnHueChangeListener mListener;

        HueBarView(Context context, float dp) {
            super(context);
            mDp = dp;
            mThumbFill.setStyle(Paint.Style.FILL);
            mThumbStroke.setStyle(Paint.Style.STROKE);
            mThumbStroke.setColor(0xFFFFFFFF);
            mThumbStroke.setStrokeWidth(3.5f * dp);
            mThumbStroke.setShadowLayer(2.5f * dp, 0f, 1f * dp, 0x55000000);
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }

        void setOnHueChangeListener(OnHueChangeListener l) {
            mListener = l;
        }

        void setHue(float hue) {
            if (mHue != hue) {
                mHue = hue;
                invalidate();
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            float padX = 10f * mDp;
            float barH = 12f * mDp;
            float top = (h - barH) / 2f;
            mTrack.set(padX, top, w - padX, top + barH);
            mTrackPaint.setShader(new LinearGradient(mTrack.left, 0f, mTrack.right, 0f,
                    HUE_COLORS, null, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float r = mTrack.height() / 2f;
            canvas.drawRoundRect(mTrack, r, r, mTrackPaint);
            float cx = mTrack.left + (mHue / 360f) * mTrack.width();
            float cy = getHeight() / 2f;
            mThumbFill.setColor(Color.HSVToColor(new float[]{mHue, 1f, 1f}));
            float thumbR = 8f * mDp;
            canvas.drawCircle(cx, cy, thumbR, mThumbFill);
            canvas.drawCircle(cx, cy, thumbR, mThumbStroke);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                float t = mTrack.width() > 0 ? (event.getX() - mTrack.left) / mTrack.width() : 0f;
                float hue = Math.max(0f, Math.min(360f, t * 360f));
                if (mListener != null) mListener.onHueChanged(hue);
                return true;
            }
            return super.onTouchEvent(event);
        }
    }

    private static final class AlphaBarView extends View {
        interface OnAlphaChangeListener {
            void onAlphaChanged(int alpha255);
        }

        private final float mDp;
        private final Paint mCheckerLight = new Paint();
        private final Paint mCheckerDark = new Paint();
        private final Paint mGradPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mThumbFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mThumbStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mTrack = new RectF();
        private final Path mClip = new Path();
        private int mOpaqueRgb = 0xFF000000;
        private int mAlpha = 255;
        private OnAlphaChangeListener mListener;

        AlphaBarView(Context context, float dp) {
            super(context);
            mDp = dp;
            mCheckerLight.setColor(0xFFFFFFFF);
            mCheckerDark.setColor(0xFFD0D4DA);
            mThumbFill.setStyle(Paint.Style.FILL);
            mThumbStroke.setStyle(Paint.Style.STROKE);
            mThumbStroke.setColor(0xFFFFFFFF);
            mThumbStroke.setStrokeWidth(3.5f * dp);
            mThumbStroke.setShadowLayer(2.5f * dp, 0f, 1f * dp, 0x55000000);
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }

        void setOnAlphaChangeListener(OnAlphaChangeListener l) {
            mListener = l;
        }

        void setColor(int opaqueRgb, int alpha255) {
            mOpaqueRgb = 0xFF000000 | (opaqueRgb & 0x00FFFFFF);
            mAlpha = alpha255;
            updateShader();
            invalidate();
        }

        private void updateShader() {
            if (mTrack.width() <= 0) return;
            mGradPaint.setShader(new LinearGradient(mTrack.left, 0f, mTrack.right, 0f,
                    mOpaqueRgb & 0x00FFFFFF, mOpaqueRgb, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            float padX = 10f * mDp;
            float barH = 12f * mDp;
            float top = (h - barH) / 2f;
            mTrack.set(padX, top, w - padX, top + barH);
            mClip.reset();
            mClip.addRoundRect(mTrack, barH / 2f, barH / 2f, Path.Direction.CW);
            updateShader();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int save = canvas.save();
            canvas.clipPath(mClip);
            float cell = 4f * mDp;
            for (float y = mTrack.top; y < mTrack.bottom; y += cell) {
                int row = Math.round((y - mTrack.top) / cell);
                for (float x = mTrack.left; x < mTrack.right; x += cell) {
                    int col = Math.round((x - mTrack.left) / cell);
                    canvas.drawRect(x, y, x + cell, y + cell, ((row + col) % 2 == 0) ? mCheckerLight : mCheckerDark);
                }
            }
            canvas.drawRoundRect(mTrack, mTrack.height() / 2f, mTrack.height() / 2f, mGradPaint);
            canvas.restoreToCount(save);

            float cx = mTrack.left + (mAlpha / 255f) * mTrack.width();
            float cy = getHeight() / 2f;
            mThumbFill.setColor((mAlpha << 24) | (mOpaqueRgb & 0x00FFFFFF));
            float thumbR = 8f * mDp;
            canvas.drawCircle(cx, cy, thumbR, mThumbFill);
            canvas.drawCircle(cx, cy, thumbR, mThumbStroke);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                float t = mTrack.width() > 0 ? (event.getX() - mTrack.left) / mTrack.width() : 0f;
                int a = Math.round(Math.max(0f, Math.min(1f, t)) * 255f);
                if (mListener != null) mListener.onAlphaChanged(a);
                return true;
            }
            return super.onTouchEvent(event);
        }
    }

    private static final class SwatchDotView extends View {
        final int color;
        final String roleId;
        private final float mDp;
        private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mOutline = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean mSelected = false;

        SwatchDotView(Context context, float dp, int color, String roleId) {
            super(context);
            this.color = color;
            this.roleId = roleId;
            mDp = dp;
            mFill.setStyle(Paint.Style.FILL);
            mFill.setColor(0xFF000000 | (color & 0x00FFFFFF));
            mRing.setStyle(Paint.Style.STROKE);
            mRing.setStrokeWidth(2.5f * dp);
            mRing.setColor(0xFF000000 | (color & 0x00FFFFFF));
            mOutline.setStyle(Paint.Style.STROKE);
            mOutline.setStrokeWidth(1f * dp);
            mOutline.setColor(0x40888888);
        }

        void setSelectedDot(boolean selected) {
            if (mSelected != selected) {
                mSelected = selected;
                invalidate();
            }
        }

        @Override
        public void setSelected(boolean selected) {
            setSelectedDot(selected);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float outerR = Math.min(cx, cy) - 2f * mDp;
            if (mSelected) {
                canvas.drawCircle(cx, cy, outerR, mRing);
                canvas.drawCircle(cx, cy, outerR, mOutline);
                float innerR = Math.max(0f, outerR - 4.5f * mDp);
                canvas.drawCircle(cx, cy, innerR, mFill);
                canvas.drawCircle(cx, cy, innerR, mOutline);
            } else {
                canvas.drawCircle(cx, cy, outerR, mFill);
                canvas.drawCircle(cx, cy, outerR, mOutline);
            }
        }
    }
}
