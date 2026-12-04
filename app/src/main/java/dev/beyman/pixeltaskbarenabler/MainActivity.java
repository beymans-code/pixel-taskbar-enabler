package dev.beyman.pixeltaskbarenabler;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import dev.beyman.pixeltaskbarenabler.ui.CategorySettingsFragment;
import dev.beyman.pixeltaskbarenabler.ui.HomeFragment;
import dev.beyman.pixeltaskbarenabler.ui.SettingsCategory;
import dev.beyman.pixeltaskbarenabler.ui.SettingsState;
import dev.beyman.pixeltaskbarenabler.ui.SettingsViewModel;
import dev.beyman.pixeltaskbarenabler.ui.UiHelpers;
import dev.beyman.pixeltaskbarenabler.utils.AppUtils;
import dev.beyman.pixeltaskbarenabler.utils.DefaultSettings;
import dev.beyman.pixeltaskbarenabler.utils.UpdateManager;

/**
 * Main host activity for Pixel Taskbar Enabler settings, navigation, and module actions.
 *
 * <p>Release/Deploy checklist: before tagging {@code <versionCode>-<versionName>} to trigger
 * {@code .github/workflows/release.yml}, update {@code AppChangelog.md}, {@code changelog_text} /
 * {@code feature_*} / {@code instruction_*} in {@code values/strings.xml} and
 * {@code values-es/strings.xml}, {@code README.md}, and bump {@code versionCode} /
 * {@code versionName} in {@code app/build.gradle.kts}. After pushing the tag, ask the user for the
 * new VirusTotal scan URL, update all VirusTotal links in {@code README.md}, push, run
 * {@code graphify update .}, and generate the bilingual GitHub release notes.
 */
public class MainActivity extends AppCompatActivity {

    // =========================================================================
    // MARK: ENUMS & INNER CLASSES
    // =========================================================================

    public enum VibrateType {
        CLOCK_TICK,
        VIRTUAL_KEY
    }

    // =========================================================================
    // MARK: CLASS VARIABLES & FIELDS
    // =========================================================================

    private static final String TAG_HOME = "home";
    private static final String RESTORE_CONFIRM_WORD = "restore";

    private TextView logTextView;
    private androidx.core.widget.NestedScrollView logScrollView;
    private boolean isFabExpanded = false;

    private SharedPreferences prefsNormal;
    private SharedPreferences prefsProtected;
    private LogManager logManager;
    private SettingsViewModel viewModel;

    FloatingActionButton btnUndo;
    FloatingActionButton btnRedo;
    FloatingActionButton btnApplyChanges;
    FloatingActionButton fabMainToggle;

    private final SettingsViewModel.Listener fabStateListener = (draft, hasPendingChanges, canUndo, canRedo) -> {
        setButtonEnabled(hasPendingChanges);
        updateUndoRedoButtons(canUndo, canRedo);
    };

    // =========================================================================
    // MARK: LIFECYCLE METHODS
    // =========================================================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        androidx.core.splashscreen.SplashScreen splashScreen = androidx.core.splashscreen.SplashScreen.installSplashScreen(this);
        final long splashStartTime = System.currentTimeMillis();
        splashScreen.setKeepOnScreenCondition(() -> (System.currentTimeMillis() - splashStartTime) < 2100);
        com.google.android.material.color.DynamicColors.applyToActivityIfAvailable(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        View bottomBarContainer = findViewById(R.id.bottom_bar_container);
        View bottomNavShadow = findViewById(R.id.bottom_nav_shadow);
        if (bottomBarContainer != null) {
            final int baseBottomPad = bottomBarContainer.getPaddingBottom();
            final int baseShadowHeight = bottomNavShadow != null ? bottomNavShadow.getLayoutParams().height : 0;
            ViewCompat.setOnApplyWindowInsetsListener(bottomBarContainer, (v, insets) -> {
                Insets navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), baseBottomPad + navBars.bottom);
                if (bottomNavShadow != null && baseShadowHeight > 0) {
                    android.view.ViewGroup.LayoutParams lp = bottomNavShadow.getLayoutParams();
                    lp.height = baseShadowHeight + navBars.bottom;
                    bottomNavShadow.setLayoutParams(lp);
                }
                return insets;
            });
        }

        // Write to both regular and device-protected storage to ensure RemotePreferences reads it regardless of DirectBoot state.
        String prefName = BuildConfig.APPLICATION_ID + "_preferences";
        prefsNormal = getSharedPreferences(prefName, MODE_PRIVATE);
        prefsProtected = createDeviceProtectedStorageContext().getSharedPreferences(prefName, MODE_PRIVATE);

        logManager = new LogManager(this, prefsProtected, prefsNormal);

        viewModel = new ViewModelProvider(this).get(SettingsViewModel.class);
        viewModel.initIfNeeded(prefsProtected);

        btnUndo = findViewById(R.id.btnUndo);
        btnRedo = findViewById(R.id.btnRedo);
        btnApplyChanges = findViewById(R.id.btnApplyChanges);
        fabMainToggle = findViewById(R.id.fabMainToggle);

        fabMainToggle.setOnClickListener(v -> toggleFabGroup(!isFabExpanded));

        if (btnUndo != null) {
            btnUndo.setOnClickListener(v -> {
                vibrate(v, VibrateType.VIRTUAL_KEY);
                viewModel.undo();
            });
        }

        if (btnRedo != null) {
            btnRedo.setOnClickListener(v -> {
                vibrate(v, VibrateType.VIRTUAL_KEY);
                viewModel.redo();
            });
        }

        btnApplyChanges.setOnClickListener(this::applyPendingChanges);

        findViewById(R.id.btnShowLogs).setOnClickListener(v -> {
            vibrate(v, VibrateType.VIRTUAL_KEY);
            showLogsBottomSheet();
        });
        findViewById(R.id.btnShowInstructions).setOnClickListener(v -> {
            vibrate(v, VibrateType.VIRTUAL_KEY);
            showInstructionsBottomSheet();
        });
        findViewById(R.id.btnShowAbout).setOnClickListener(v -> {
            vibrate(v, VibrateType.VIRTUAL_KEY);
            showAboutBottomSheet();
        });
        findViewById(R.id.btnChangeIcon).setOnClickListener(v -> {
            vibrate(v, VibrateType.VIRTUAL_KEY);
            showSettingsDialog();
        });

        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .setReorderingAllowed(true)
                    .replace(R.id.fragment_container, new HomeFragment(), TAG_HOME)
                    .commit();
        }

        updateUndoRedoButtons(viewModel.canUndo(), viewModel.canRedo());
        setButtonEnabled(viewModel.hasPendingChanges());

        int lastShownChangelog = prefsNormal.getInt("last_shown_changelog_version", 0);
        int currentVersionCode = BuildConfig.VERSION_CODE;
        if (lastShownChangelog < currentVersionCode) {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(this::showChangelogDialog, 2500);
            prefsNormal.edit().putInt("last_shown_changelog_version", currentVersionCode).apply();
            prefsProtected.edit().putInt("last_shown_changelog_version", currentVersionCode).apply();
        }

        // Latest GitHub release on top of the screen; also a quiet check for a newer one
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(this::loadWhatsNew, 1200);
    }

    @Override
    protected void onStart() {
        super.onStart();
        viewModel.addListener(fabStateListener);
    }

    @Override
    protected void onStop() {
        viewModel.removeListener(fabStateListener);
        super.onStop();
    }

    // =========================================================================
    // MARK: NAVIGATION & FRAGMENT HOST API
    // =========================================================================

    public void openCategory(@NonNull SettingsCategory category) {
        if (getSupportFragmentManager().getBackStackEntryCount() > 0) return;
        Fragment home = getSupportFragmentManager().findFragmentByTag(TAG_HOME);
        androidx.fragment.app.FragmentTransaction tx = getSupportFragmentManager()
                .beginTransaction()
                .setReorderingAllowed(true)
                .setCustomAnimations(R.animator.fragment_open_enter, 0, 0, 0);
        if (home != null) {
            tx.hide(home);
        }
        tx.add(R.id.fragment_container, CategorySettingsFragment.newInstance(category))
                .addToBackStack(category.name())
                .commit();
    }

    public SharedPreferences getPrefsNormal() {
        return prefsNormal;
    }

    @android.annotation.SuppressLint("InflateParams")
    public void showHeaderActionsMenu(@NonNull View anchor) {
        vibrate(anchor, VibrateType.VIRTUAL_KEY);
        View popupRoot = getLayoutInflater().inflate(R.layout.popup_home_actions_menu, null);
        android.widget.PopupWindow popupWindow = new android.widget.PopupWindow(
                popupRoot,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                true);
        popupWindow.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        popupWindow.setOutsideTouchable(true);
        popupWindow.setElevation(0f);

        popupRoot.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));

        View menuCard = popupRoot.findViewById(R.id.menu_card);
        View itemRestart = popupRoot.findViewById(R.id.menu_item_restart_services);
        View itemReset = popupRoot.findViewById(R.id.menu_item_reset_settings);

        boolean hasRoot = PixelTaskbarEnabler.get().isRootGranted();
        itemRestart.setEnabled(hasRoot);
        itemRestart.setClickable(hasRoot);
        itemRestart.setAlpha(hasRoot ? 1.0f : 0.45f);
        if (hasRoot) {
            itemRestart.setOnClickListener(v -> {
                vibrate(v, VibrateType.VIRTUAL_KEY);
                popupWindow.dismiss();
                showConfirmationBottomSheet(
                        R.drawable.ic_restart,
                        R.string.confirm_restart_title,
                        R.string.confirm_restart_message,
                        R.string.confirm_restart_positive,
                        false,
                        () -> {
                            Toast.makeText(this, R.string.restarting_systemui_launcher, Toast.LENGTH_SHORT).show();
                            restartLauncher();
                            restartSystemUI();
                        });
            });
        }

        itemReset.setOnClickListener(v -> {
            vibrate(v, VibrateType.VIRTUAL_KEY);
            popupWindow.dismiss();
            showConfirmationBottomSheet(
                    R.drawable.ic_reset_settings,
                    R.string.confirm_reset_title,
                    R.string.confirm_reset_message,
                    R.string.confirm_reset_positive,
                    true,
                    RESTORE_CONFIRM_WORD,
                    this::resetAllSettingsToDefaults);
        });

        float density = getResources().getDisplayMetrics().density;
        int xOff = anchor.getWidth() - popupRoot.getMeasuredWidth() + Math.round(12 * density);
        int yOff = -Math.round(6 * density);

        if (menuCard != null) {
            menuCard.setPivotX(menuCard.getMeasuredWidth());
            menuCard.setPivotY(0f);
            menuCard.setAlpha(0f);
            menuCard.setScaleX(0.92f);
            menuCard.setScaleY(0.92f);
        }

        popupWindow.showAsDropDown(anchor, xOff, yOff);

        if (menuCard != null) {
            menuCard.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(160)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .start();
        }
    }

    private void showConfirmationBottomSheet(
            int iconRes,
            int titleRes,
            int messageRes,
            int positiveLabelRes,
            boolean destructive,
            @NonNull Runnable onConfirm) {
        showConfirmationBottomSheet(iconRes, titleRes, messageRes, positiveLabelRes, destructive, null, onConfirm);
    }

    @android.annotation.SuppressLint("InflateParams")
    private void showConfirmationBottomSheet(
            int iconRes,
            int titleRes,
            int messageRes,
            int positiveLabelRes,
            boolean destructive,
            @androidx.annotation.Nullable String requiredConfirmWord,
            @NonNull Runnable onConfirm) {
        com.google.android.material.bottomsheet.BottomSheetDialog dialog =
                new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        View sheetView = getLayoutInflater().inflate(R.layout.bottom_sheet_confirm_action, null);

        com.google.android.material.card.MaterialCardView iconContainer = sheetView.findViewById(R.id.confirm_icon_container);
        android.widget.ImageView iconView = sheetView.findViewById(R.id.confirm_icon);
        TextView titleView = sheetView.findViewById(R.id.confirm_title);
        TextView messageView = sheetView.findViewById(R.id.confirm_message);
        View confirmWordContainer = sheetView.findViewById(R.id.confirm_word_container);
        TextView confirmWordPrompt = sheetView.findViewById(R.id.confirm_word_prompt);
        com.google.android.material.textfield.TextInputLayout confirmWordInputLayout =
                sheetView.findViewById(R.id.confirm_word_input_layout);
        com.google.android.material.textfield.TextInputEditText confirmWordInput =
                sheetView.findViewById(R.id.confirm_word_input);
        com.google.android.material.button.MaterialButton btnCancel = sheetView.findViewById(R.id.btn_confirm_cancel);
        com.google.android.material.button.MaterialButton btnPositive = sheetView.findViewById(R.id.btn_confirm_positive);

        int containerBg = MaterialColors.getColor(
                sheetView,
                destructive ? com.google.android.material.R.attr.colorErrorContainer : com.google.android.material.R.attr.colorPrimaryContainer);
        int containerFg = MaterialColors.getColor(
                sheetView,
                destructive ? com.google.android.material.R.attr.colorOnErrorContainer : com.google.android.material.R.attr.colorOnPrimaryContainer);
        int buttonBg = MaterialColors.getColor(
                sheetView,
                destructive ? androidx.appcompat.R.attr.colorError : androidx.appcompat.R.attr.colorPrimary);
        int buttonFg = MaterialColors.getColor(
                sheetView,
                destructive ? com.google.android.material.R.attr.colorOnError : com.google.android.material.R.attr.colorOnPrimary);
        int onSurface = MaterialColors.getColor(sheetView, com.google.android.material.R.attr.colorOnSurface);
        int outlineVariant = MaterialColors.getColor(sheetView, com.google.android.material.R.attr.colorOutlineVariant);

        iconContainer.setCardBackgroundColor(containerBg);
        iconView.setImageResource(iconRes);
        iconView.setImageTintList(ColorStateList.valueOf(containerFg));

        titleView.setText(titleRes);
        messageView.setText(messageRes);

        int[][] buttonStates = new int[][]{
                new int[]{android.R.attr.state_enabled},
                new int[]{-android.R.attr.state_enabled}
        };
        int disabledBg = androidx.core.graphics.ColorUtils.setAlphaComponent(onSurface, Math.round(255 * 0.12f));
        int disabledFg = androidx.core.graphics.ColorUtils.setAlphaComponent(onSurface, Math.round(255 * 0.38f));
        ColorStateList buttonBgColors = new ColorStateList(buttonStates, new int[]{buttonBg, disabledBg});
        ColorStateList buttonFgColors = new ColorStateList(buttonStates, new int[]{buttonFg, disabledFg});

        btnPositive.setText(positiveLabelRes);
        btnPositive.setIconResource(iconRes);
        btnPositive.setBackgroundTintList(buttonBgColors);
        btnPositive.setTextColor(buttonFgColors);
        btnPositive.setIconTint(buttonFgColors);

        if (requiredConfirmWord != null && confirmWordContainer != null && confirmWordInput != null) {
            if (messageView.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
                android.view.ViewGroup.MarginLayoutParams lp =
                        (android.view.ViewGroup.MarginLayoutParams) messageView.getLayoutParams();
                lp.bottomMargin = Math.round(14 * getResources().getDisplayMetrics().density);
                messageView.setLayoutParams(lp);
            }
            confirmWordContainer.setVisibility(View.VISIBLE);
            if (confirmWordPrompt != null) {
                confirmWordPrompt.setText(getText(R.string.confirm_reset_type_prompt));
            }
            if (confirmWordInputLayout != null) {
                int[][] strokeStates = new int[][]{
                        new int[]{android.R.attr.state_focused},
                        new int[]{}
                };
                confirmWordInputLayout.setBoxStrokeColorStateList(
                        new ColorStateList(strokeStates, new int[]{buttonBg, outlineVariant}));
            }
            btnPositive.setEnabled(false);
            confirmWordInput.addTextChangedListener(new android.text.TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(android.text.Editable s) {
                    boolean matches = s != null && s.toString().trim().equalsIgnoreCase(requiredConfirmWord);
                    boolean wasEnabled = btnPositive.isEnabled();
                    btnPositive.setEnabled(matches);
                    if (!wasEnabled && matches) {
                        vibrate(confirmWordInput, VibrateType.CLOCK_TICK);
                    }
                }
            });
            confirmWordInput.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                    android.view.inputmethod.InputMethodManager imm =
                            (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
                    }
                    v.clearFocus();
                    return true;
                }
                return false;
            });

            if (dialog.getWindow() != null) {
                dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
            androidx.core.widget.NestedScrollView confirmScrollView = sheetView.findViewById(R.id.confirm_scroll_view);
            if (confirmScrollView != null) {
                confirmScrollView.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                    if (confirmWordInput.hasFocus() && (b - t) < (ob - ot)) {
                        confirmScrollView.post(() -> {
                            View content = confirmScrollView.getChildAt(0);
                            if (content != null) confirmScrollView.smoothScrollTo(0, content.getBottom());
                        });
                    }
                });
            }
            dialog.setOnShowListener(d -> {
                android.widget.FrameLayout bottomSheet =
                        dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
                if (bottomSheet != null) {
                    com.google.android.material.bottomsheet.BottomSheetBehavior<android.widget.FrameLayout> behavior =
                            com.google.android.material.bottomsheet.BottomSheetBehavior.from(bottomSheet);
                    behavior.setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
                    behavior.setSkipCollapsed(true);
                }
            });
        }

        btnCancel.setOnClickListener(v -> {
            vibrate(v, VibrateType.VIRTUAL_KEY);
            dialog.dismiss();
        });
        btnPositive.setOnClickListener(v -> {
            if (!btnPositive.isEnabled()) return;
            vibrate(v, VibrateType.VIRTUAL_KEY);
            dialog.dismiss();
            onConfirm.run();
        });

        dialog.setContentView(sheetView);
        dialog.show();
    }

    private void resetAllSettingsToDefaults() {
        SettingsState defaults = SettingsState.defaults();
        boolean recentsGridDefault = DefaultSettings.getBoolean("enable_recents_grid");

        for (SharedPreferences.Editor editor : new SharedPreferences.Editor[]{prefsNormal.edit(), prefsProtected.edit()}) {
            editor.putString("taskBarMode", defaults.taskBarMode)
                    .putBoolean("IsPrefsInitiated", true)
                    .putInt("taskbar_scale", defaults.taskbarScale)
                    .putInt("grid_header_scale", defaults.gridHeaderScale)
                    .putInt("mobile_header_scale", defaults.mobileHeaderScale)
                    .putInt("taskbar_icon_count", defaults.taskbarIconCount)
                    .putBoolean("taskbar_all_apps_left", defaults.taskbarAllAppsLeft)
                    .putBoolean("mobile_recents", defaults.mobileRecents)
                    .putBoolean("enable_recents_grid", recentsGridDefault)
                    .putBoolean("enable_reverse_bubble", defaults.reverseBubble)
                    .putBoolean("bubble_overflow_left", defaults.bubbleOverflowLeft)
                    .putString("dismiss_position", defaults.dismissPosition)
                    .putBoolean("overflow_all_apps", defaults.overflowAllApps)
                    .putInt("bubble_backdrop_opacity", defaults.backdropOpacity)
                    .putBoolean("bubble_backdrop_blur", defaults.backdropBlur)
                    .putInt("bubble_backdrop_blur_radius", defaults.backdropBlurRadius)
                    .putInt("all_apps_blur_radius", defaults.allAppsBlurRadius)
                    .putBoolean("bubble_backdrop_custom_color_enabled", defaults.customBackdropColorEnabled)
                    .putInt("bubble_backdrop_custom_color", defaults.customBackdropColor)
                    .putString("bubble_backdrop_custom_color_role", defaults.customBackdropColorRole)
                    .putBoolean("all_apps_custom_color_enabled", defaults.customAllAppsColorEnabled)
                    .putInt("all_apps_custom_color", defaults.customAllAppsColor)
                    .putString("all_apps_custom_color_role", defaults.customAllAppsColorRole)
                    .putBoolean("all_apps_custom_text_color_enabled", defaults.customAllAppsTextColorEnabled)
                    .putInt("all_apps_custom_text_color", defaults.customAllAppsTextColor)
                    .putString("all_apps_custom_text_color_role", defaults.customAllAppsTextColorRole)
                    .apply();
        }

        viewModel.resetToDefaults(defaults);
        logMessage(R.string.settings_reset_success);
        Toast.makeText(this, R.string.settings_reset_success, Toast.LENGTH_SHORT).show();
        restartLauncher();
        restartSystemUI();
    }

    public void startUpdateFromFragment(@NonNull UpdateManager.Release release) {
        startUpdate(release);
    }

    // =========================================================================
    // MARK: SAVE & APPLY CHANGES
    // =========================================================================

    private void applyPendingChanges(@NonNull View v) {
        vibrate(v, VibrateType.VIRTUAL_KEY);

        SettingsState saved = SettingsState.readFromPrefs(prefsProtected);
        SettingsState current = viewModel.getDraft();

        SharedPreferences.Editor editorNormal = prefsNormal.edit();
        SharedPreferences.Editor editorProtected = prefsProtected.edit();
        boolean changed = false;
        boolean dismissChanged = false;

        if (!current.taskBarMode.equals(saved.taskBarMode)) {
            editorNormal.putString("taskBarMode", current.taskBarMode).putBoolean("IsPrefsInitiated", true);
            editorProtected.putString("taskBarMode", current.taskBarMode).putBoolean("IsPrefsInitiated", true);
            logMessage("1".equals(current.taskBarMode) ? R.string.taskbar_enabled : R.string.taskbar_disabled);
            changed = true;
            dismissChanged = true;
        }

        if (current.taskbarScale != saved.taskbarScale) {
            editorNormal.putInt("taskbar_scale", current.taskbarScale);
            editorProtected.putInt("taskbar_scale", current.taskbarScale);
            logMessage(R.string.taskbar_scale_saved, current.taskbarScale);
            changed = true;
        }

        if (current.gridHeaderScale != saved.gridHeaderScale) {
            editorNormal.putInt("grid_header_scale", current.gridHeaderScale);
            editorProtected.putInt("grid_header_scale", current.gridHeaderScale);
            logMessage(R.string.header_scale_saved, current.gridHeaderScale);
            changed = true;
        }

        if (current.mobileHeaderScale != saved.mobileHeaderScale) {
            editorNormal.putInt("mobile_header_scale", current.mobileHeaderScale);
            editorProtected.putInt("mobile_header_scale", current.mobileHeaderScale);
            logMessage(R.string.header_scale_saved, current.mobileHeaderScale);
            changed = true;
        }

        if (current.taskbarIconCount != saved.taskbarIconCount) {
            editorNormal.putInt("taskbar_icon_count", current.taskbarIconCount);
            editorProtected.putInt("taskbar_icon_count", current.taskbarIconCount);
            changed = true;
        }

        if (current.taskbarAllAppsLeft != saved.taskbarAllAppsLeft) {
            editorNormal.putBoolean("taskbar_all_apps_left", current.taskbarAllAppsLeft);
            editorProtected.putBoolean("taskbar_all_apps_left", current.taskbarAllAppsLeft);
            changed = true;
        }

        if (current.mobileRecents != saved.mobileRecents) {
            editorNormal.putBoolean("mobile_recents", current.mobileRecents);
            editorProtected.putBoolean("mobile_recents", current.mobileRecents);
            logMessage(current.mobileRecents ? R.string.mobile_recents_enabled : R.string.mobile_recents_disabled);
            changed = true;
        }

        if (current.reverseBubble != saved.reverseBubble) {
            editorNormal.putBoolean("enable_reverse_bubble", current.reverseBubble);
            editorProtected.putBoolean("enable_reverse_bubble", current.reverseBubble);
            changed = true;
            dismissChanged = true;
        }

        if (current.bubbleOverflowLeft != saved.bubbleOverflowLeft) {
            editorNormal.putBoolean("bubble_overflow_left", current.bubbleOverflowLeft);
            editorProtected.putBoolean("bubble_overflow_left", current.bubbleOverflowLeft);
            changed = true;
            dismissChanged = true;
        }

        if (current.overflowAllApps != saved.overflowAllApps) {
            editorNormal.putBoolean("overflow_all_apps", current.overflowAllApps);
            editorProtected.putBoolean("overflow_all_apps", current.overflowAllApps);
            changed = true;
            dismissChanged = true;
        }

        if (current.backdropOpacity != saved.backdropOpacity) {
            editorNormal.putInt("bubble_backdrop_opacity", current.backdropOpacity);
            editorProtected.putInt("bubble_backdrop_opacity", current.backdropOpacity);
            logMessage(R.string.bubble_backdrop_opacity_saved, current.backdropOpacity);
            changed = true;
            dismissChanged = true;
        }

        if (current.backdropBlur != saved.backdropBlur) {
            editorNormal.putBoolean("bubble_backdrop_blur", current.backdropBlur);
            editorProtected.putBoolean("bubble_backdrop_blur", current.backdropBlur);
            changed = true;
            dismissChanged = true;
        }

        if (current.backdropBlurRadius != saved.backdropBlurRadius) {
            editorNormal.putInt("bubble_backdrop_blur_radius", current.backdropBlurRadius);
            editorProtected.putInt("bubble_backdrop_blur_radius", current.backdropBlurRadius);
            logMessage(R.string.bubble_backdrop_blur_radius_saved, current.backdropBlurRadius);
            changed = true;
            dismissChanged = true;
        }

        if (current.allAppsBlurRadius != saved.allAppsBlurRadius) {
            editorNormal.putInt("all_apps_blur_radius", current.allAppsBlurRadius);
            editorProtected.putInt("all_apps_blur_radius", current.allAppsBlurRadius);
            logMessage(R.string.all_apps_blur_radius_saved, current.allAppsBlurRadius);
            changed = true;
            dismissChanged = true;
        }

        if (current.customBackdropColorEnabled != saved.customBackdropColorEnabled) {
            editorNormal.putBoolean("bubble_backdrop_custom_color_enabled", current.customBackdropColorEnabled);
            editorProtected.putBoolean("bubble_backdrop_custom_color_enabled", current.customBackdropColorEnabled);
            changed = true;
            dismissChanged = true;
        }

        if (current.customBackdropColor != saved.customBackdropColor) {
            editorNormal.putInt("bubble_backdrop_custom_color", current.customBackdropColor);
            editorProtected.putInt("bubble_backdrop_custom_color", current.customBackdropColor);
            changed = true;
            dismissChanged = true;
        }

        if (current.customAllAppsColorEnabled != saved.customAllAppsColorEnabled) {
            editorNormal.putBoolean("all_apps_custom_color_enabled", current.customAllAppsColorEnabled);
            editorProtected.putBoolean("all_apps_custom_color_enabled", current.customAllAppsColorEnabled);
            changed = true;
            dismissChanged = true;
        }

        if (current.customAllAppsColor != saved.customAllAppsColor) {
            editorNormal.putInt("all_apps_custom_color", current.customAllAppsColor);
            editorProtected.putInt("all_apps_custom_color", current.customAllAppsColor);
            changed = true;
            dismissChanged = true;
        }

        if (current.customAllAppsTextColorEnabled != saved.customAllAppsTextColorEnabled) {
            editorNormal.putBoolean("all_apps_custom_text_color_enabled", current.customAllAppsTextColorEnabled);
            editorProtected.putBoolean("all_apps_custom_text_color_enabled", current.customAllAppsTextColorEnabled);
            changed = true;
            dismissChanged = true;
        }

        if (current.customAllAppsTextColor != saved.customAllAppsTextColor) {
            editorNormal.putInt("all_apps_custom_text_color", current.customAllAppsTextColor);
            editorProtected.putInt("all_apps_custom_text_color", current.customAllAppsTextColor);
            changed = true;
            dismissChanged = true;
        }

        if (!current.customBackdropColorRole.equals(saved.customBackdropColorRole)) {
            editorNormal.putString("bubble_backdrop_custom_color_role", current.customBackdropColorRole);
            editorProtected.putString("bubble_backdrop_custom_color_role", current.customBackdropColorRole);
            changed = true;
            dismissChanged = true;
        }

        if (!current.customAllAppsColorRole.equals(saved.customAllAppsColorRole)) {
            editorNormal.putString("all_apps_custom_color_role", current.customAllAppsColorRole);
            editorProtected.putString("all_apps_custom_color_role", current.customAllAppsColorRole);
            changed = true;
            dismissChanged = true;
        }

        if (!current.customAllAppsTextColorRole.equals(saved.customAllAppsTextColorRole)) {
            editorNormal.putString("all_apps_custom_text_color_role", current.customAllAppsTextColorRole);
            editorProtected.putString("all_apps_custom_text_color_role", current.customAllAppsTextColorRole);
            changed = true;
            dismissChanged = true;
        }

        if (!current.dismissPosition.equals(saved.dismissPosition)) {
            editorNormal.putString("dismiss_position", current.dismissPosition);
            editorProtected.putString("dismiss_position", current.dismissPosition);
            changed = true;
            dismissChanged = true;
        }

        if (changed) {
            editorNormal.apply();
            editorProtected.apply();
            restartLauncher();
            if (dismissChanged) {
                restartSystemUI();
            }
        }

        viewModel.markSaved(current);
    }

    // =========================================================================
    // MARK: UI METHODS & BOTTOM SHEETS
    // =========================================================================

    public int getCurrentIconIndex() {
        android.content.ComponentName themedAlias = new android.content.ComponentName(this, getPackageName() + ".MainActivityThemed");
        android.content.ComponentName monoAlias = new android.content.ComponentName(this, getPackageName() + ".MainActivityMono");

        android.content.pm.PackageManager pm = getPackageManager();
        if (pm.getComponentEnabledSetting(monoAlias) == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
            return 2;
        } else if (pm.getComponentEnabledSetting(themedAlias) == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
            return 1;
        }
        return 0;
    }

    private void changeAppIcon(int index) {
        android.content.ComponentName defaultAlias = new android.content.ComponentName(this, getPackageName() + ".MainActivityDefault");
        android.content.ComponentName themedAlias = new android.content.ComponentName(this, getPackageName() + ".MainActivityThemed");
        android.content.ComponentName monoAlias = new android.content.ComponentName(this, getPackageName() + ".MainActivityMono");

        android.content.pm.PackageManager pm = getPackageManager();

        if (index == 0) {
            pm.setComponentEnabledSetting(defaultAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(themedAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(monoAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            logMessage(R.string.icon_changed_default);
        } else if (index == 1) {
            pm.setComponentEnabledSetting(defaultAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(themedAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(monoAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            logMessage(R.string.icon_changed_themed);
        } else if (index == 2) {
            pm.setComponentEnabledSetting(defaultAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(themedAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(monoAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            logMessage(R.string.icon_changed_monochrome);
        }

        // Restart app to apply icon changes safely without being killed by the OS unexpectedly
        android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
        handler.postDelayed(() -> {
            Intent intent = getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (intent == null) {
                intent = new Intent(this, MainActivity.class);
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            overrideActivityTransition(android.app.Activity.OVERRIDE_TRANSITION_OPEN, android.R.anim.fade_in, android.R.anim.fade_out);
            finishAffinity();
        }, 1000);
    }

    @android.annotation.SuppressLint("InflateParams")
    private void showSettingsDialog() {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_settings, null);

        android.widget.RadioButton radioLangSystem = dialogView.findViewById(R.id.radio_lang_system);
        android.widget.RadioButton radioLangEn = dialogView.findViewById(R.id.radio_lang_en);
        android.widget.RadioButton radioLangEs = dialogView.findViewById(R.id.radio_lang_es);
        android.widget.RadioButton radioLangZh = dialogView.findViewById(R.id.radio_lang_zh);

        View rowLangSystem = dialogView.findViewById(R.id.row_lang_system);
        View rowLangEn = dialogView.findViewById(R.id.row_lang_en);
        View rowLangEs = dialogView.findViewById(R.id.row_lang_es);
        View rowLangZh = dialogView.findViewById(R.id.row_lang_zh);

        androidx.core.os.LocaleListCompat appLocales = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales();
        String currentLang = appLocales.isEmpty() ? "system" : appLocales.get(0).getLanguage();

        radioLangSystem.setChecked("system".equals(currentLang));
        radioLangEn.setChecked("en".equals(currentLang));
        radioLangEs.setChecked("es".equals(currentLang));
        radioLangZh.setChecked("zh".equals(currentLang));

        android.widget.RadioButton radioDefault = dialogView.findViewById(R.id.radio_icon_default);
        android.widget.RadioButton radioThemed = dialogView.findViewById(R.id.radio_icon_themed);
        android.widget.RadioButton radioMono = dialogView.findViewById(R.id.radio_icon_mono);

        View rowDefault = dialogView.findViewById(R.id.row_default);
        View rowThemed = dialogView.findViewById(R.id.row_themed);
        View rowMono = dialogView.findViewById(R.id.row_mono);

        int currentSelection = getCurrentIconIndex();
        radioDefault.setChecked(currentSelection == 0);
        radioThemed.setChecked(currentSelection == 1);
        radioMono.setChecked(currentSelection == 2);

        com.google.android.material.bottomsheet.BottomSheetDialog dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        dialog.setContentView(dialogView);
        dialog.show();

        rowDefault.setOnClickListener(v -> {
            changeAppIcon(0);
            dialog.dismiss();
        });

        rowThemed.setOnClickListener(v -> {
            changeAppIcon(1);
            dialog.dismiss();
        });

        rowMono.setOnClickListener(v -> {
            changeAppIcon(2);
            dialog.dismiss();
        });

        rowLangSystem.setOnClickListener(v -> {
            androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.getEmptyLocaleList());
            logMessage(R.string.lang_changed);
            dialog.dismiss();
        });

        rowLangEn.setOnClickListener(v -> {
            androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.forLanguageTags("en"));
            logMessage(R.string.lang_changed);
            dialog.dismiss();
        });

        rowLangEs.setOnClickListener(v -> {
            androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.forLanguageTags("es"));
            logMessage(R.string.lang_changed);
            dialog.dismiss();
        });

        rowLangZh.setOnClickListener(v -> {
            androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.forLanguageTags("zh-Hans"));
            logMessage(R.string.lang_changed);
            dialog.dismiss();
        });
    }

    @android.annotation.SuppressLint("InflateParams")
    private void showLogsBottomSheet() {
        com.google.android.material.bottomsheet.BottomSheetDialog dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        View view = getLayoutInflater().inflate(R.layout.bottom_sheet_logs, null);
        dialog.setContentView(view);

        logTextView = view.findViewById(R.id.log_text_view);
        logScrollView = view.findViewById(R.id.log_scroll_view);

        logManager.setLogUpdateListener(() -> {
            String updatedLogs = logManager.buildLogString();
            if (!updatedLogs.isEmpty()) {
                updateLogText(updatedLogs);
                if (logScrollView != null) {
                    logScrollView.post(() -> logScrollView.fullScroll(ScrollView.FOCUS_UP));
                }
            } else {
                updateLogText(getString(R.string.no_logs));
            }
        });

        view.findViewById(R.id.btnClearLogs).setOnClickListener(v -> {
            logManager.clearLogs();
            Toast.makeText(this, R.string.logs_cleared, Toast.LENGTH_SHORT).show();
        });

        dialog.setOnDismissListener(d -> {
            logTextView = null;
            logScrollView = null;
            logManager.setLogUpdateListener(null);
        });

        String logsText = logManager.buildLogString();
        if (!logsText.isEmpty()) {
            updateLogText(logsText);
            logScrollView.post(() -> logScrollView.fullScroll(ScrollView.FOCUS_UP));
        } else {
            updateLogText(getString(R.string.no_logs));
        }

        dialog.show();
    }

    @android.annotation.SuppressLint("InflateParams")
    private void showInstructionsBottomSheet() {
        com.google.android.material.bottomsheet.BottomSheetDialog dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        View view = getLayoutInflater().inflate(R.layout.bottom_sheet_instructions, null);

        android.widget.LinearLayout instructionsContainer = view.findViewById(R.id.instructions_list_container);
        if (instructionsContainer != null) {
            CharSequence[] instructions = {
                getText(R.string.instruction_0),
                getText(R.string.instruction_1),
                getText(R.string.instruction_2),
                getText(R.string.instruction_3),
                getText(R.string.instruction_4),
                getText(R.string.instruction_5)
            };

            for (CharSequence instruction : instructions) {
                View itemView = getLayoutInflater().inflate(R.layout.item_feature, instructionsContainer, false);
                TextView textView = itemView.findViewById(R.id.feature_text);
                if (textView != null) {
                    textView.setText(instruction);
                    UiHelpers.applySpaceMonoToLinks(textView);
                    textView.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
                }
                instructionsContainer.addView(itemView);
            }
        }

        dialog.setContentView(view);
        dialog.show();
    }

    @android.annotation.SuppressLint("InflateParams")
    private void showChangelogDialog() {
        if (isFinishing() || isDestroyed()) return;
        com.google.android.material.bottomsheet.BottomSheetDialog dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        View view = getLayoutInflater().inflate(R.layout.bottom_sheet_changelog, null);

        android.widget.LinearLayout container = view.findViewById(R.id.changelog_container);

        String changelog = getString(R.string.changelog_text);
        String[] lines = changelog.split("\\n");

        android.graphics.Typeface bebasFont = androidx.core.content.res.ResourcesCompat.getFont(this, R.font.bebas_neue_regular);

        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty()) continue;

            if (line.startsWith("-")) {
                String featureText = line.substring(1).trim();
                View itemView = getLayoutInflater().inflate(R.layout.item_feature, container, false);
                TextView textView = itemView.findViewById(R.id.feature_text);
                if (textView != null) {
                    textView.setText(featureText);
                }
                container.addView(itemView);
            } else {
                TextView titleView = new TextView(this);
                titleView.setText(line);
                if (bebasFont != null) titleView.setTypeface(bebasFont);
                titleView.setTextSize(20f);

                android.util.TypedValue typedValue = new android.util.TypedValue();
                getTheme().resolveAttribute(com.google.android.material.R.attr.colorOnSurface, typedValue, true);
                titleView.setTextColor(typedValue.data);

                android.widget.LinearLayout.LayoutParams params = new android.widget.LinearLayout.LayoutParams(
                        android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
                params.topMargin = container.getChildCount() == 0 ? 0 : (int) (16 * getResources().getDisplayMetrics().density);
                params.bottomMargin = (int) (8 * getResources().getDisplayMetrics().density);
                titleView.setLayoutParams(params);

                container.addView(titleView);
            }
        }

        dialog.setContentView(view);
        dialog.show();
    }

    // =========================================================================
    // MARK: UPDATES (GitHub Releases)
    // =========================================================================

    private static final long UPDATE_CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000;

    private long lastWhatsNewLoad = 0L;

    @Override
    protected void onResume() {
        super.onResume();
        if (lastWhatsNewLoad != 0L && System.currentTimeMillis() - lastWhatsNewLoad > 60_000L) loadWhatsNew();
    }

    /**
     * Fills the "what's new on GitHub" section with the latest release and, when it is newer than
     * the installed version, offers the update (the prompt itself is throttled like the quiet check).
     */
    private void loadWhatsNew() {
        if (isFinishing() || isDestroyed()) return;
        lastWhatsNewLoad = System.currentTimeMillis();
        UpdateManager.fetchLatest(new UpdateManager.LatestCallback() {
            @Override
            public void onLatest(UpdateManager.Release release) {
                if (isFinishing() || isDestroyed()) return;
                viewModel.setCachedWhatsNewRelease(release);
                Fragment home = getSupportFragmentManager().findFragmentByTag(TAG_HOME);
                if (home instanceof HomeFragment) {
                    ((HomeFragment) home).bindWhatsNew(release);
                }

                boolean canUpdate = release.isNewerThanInstalled() && release.apkUrl != null;
                long now = System.currentTimeMillis();
                if (canUpdate
                        && now - prefsNormal.getLong("last_update_check", 0L) >= UPDATE_CHECK_INTERVAL_MS
                        && prefsNormal.getInt("update_dismissed_version", 0) < release.versionCode) {
                    prefsNormal.edit().putLong("last_update_check", now).apply();
                    showUpdateDialog(release);
                }
            }

            @Override
            public void onError(Exception error) {
                // Offline or rate limited: the section simply stays hidden
            }
        });
    }

    /** Looks for a newer GitHub release. Manual checks always answer; automatic ones stay quiet. */
    private void checkForUpdates(boolean manual) {
        if (isFinishing() || isDestroyed()) return;
        long now = System.currentTimeMillis();
        if (!manual && now - prefsNormal.getLong("last_update_check", 0L) < UPDATE_CHECK_INTERVAL_MS) return;
        prefsNormal.edit().putLong("last_update_check", now).apply();

        UpdateManager.checkForUpdate(new UpdateManager.CheckCallback() {
            @Override
            public void onUpdateAvailable(UpdateManager.Release release) {
                if (isFinishing() || isDestroyed()) return;
                if (!manual && prefsNormal.getInt("update_dismissed_version", 0) >= release.versionCode) return;
                showUpdateDialog(release);
            }

            @Override
            public void onUpToDate() {
                if (manual) Toast.makeText(MainActivity.this, R.string.update_up_to_date, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(Exception error) {
                if (manual) Toast.makeText(MainActivity.this, R.string.update_check_failed, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showUpdateDialog(UpdateManager.Release release) {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.update_available_title)
                .setMessage(getString(R.string.update_available_message, release.versionName, BuildConfig.VERSION_NAME))
                .setPositiveButton(R.string.update_now, (d, w) -> startUpdate(release))
                .setNegativeButton(R.string.update_later, (d, w) ->
                        prefsNormal.edit().putInt("update_dismissed_version", release.versionCode).apply())
                .show();
    }

    private void startUpdate(UpdateManager.Release release) {
        if (!getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(this, R.string.update_allow_install, Toast.LENGTH_LONG).show();
            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())));
            return;
        }

        android.widget.LinearLayout content = new android.widget.LinearLayout(this);
        content.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad, pad, pad / 2);
        TextView label = new TextView(this);
        label.setText(getString(R.string.update_downloading, 0));
        content.addView(label);
        com.google.android.material.progressindicator.LinearProgressIndicator bar =
                new com.google.android.material.progressindicator.LinearProgressIndicator(this);
        bar.setIndeterminate(false);
        bar.setMax(100);
        android.widget.LinearLayout.LayoutParams barParams = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        barParams.topMargin = pad / 2;
        content.addView(bar, barParams);

        androidx.appcompat.app.AlertDialog progress = new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.update_available_title)
                .setView(content)
                .setCancelable(false)
                .show();

        UpdateManager.downloadAndInstall(this, release,
                new UpdateManager.InstallCallback() {
                    @Override
                    public void onProgress(int percent) {
                        bar.setProgress(percent);
                        label.setText(getString(R.string.update_downloading, percent));
                    }

                    @Override
                    public void onHandedToInstaller() {
                        progress.dismiss();
                    }

                    @Override
                    public void onError(Exception error) {
                        progress.dismiss();
                        Toast.makeText(MainActivity.this,
                                getString(R.string.update_install_failed, String.valueOf(error.getMessage())),
                                Toast.LENGTH_LONG).show();
                    }
                });
    }

    @android.annotation.SuppressLint("InflateParams")
    private void showAboutBottomSheet() {
        com.google.android.material.bottomsheet.BottomSheetDialog dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        View view = getLayoutInflater().inflate(R.layout.bottom_sheet_about, null);

        view.findViewById(R.id.btnPrimaryWeb).setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://beyman.dev"));
            startActivity(intent);
            dialog.dismiss();
        });

        view.findViewById(R.id.btnGithub).setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/beymans-code"));
            startActivity(intent);
            dialog.dismiss();
        });

        view.findViewById(R.id.btnCheckUpdates).setOnClickListener(v -> {
            vibrate(v, VibrateType.VIRTUAL_KEY);
            dialog.dismiss();
            checkForUpdates(true);
        });

        view.findViewById(R.id.btnShowChangelog).setOnClickListener(v -> {
            dialog.dismiss();
            showChangelogDialog();
        });

        view.findViewById(R.id.btnCreditPixelXpert).setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/siavash79/PixelXpert"));
            startActivity(intent);
            dialog.dismiss();
        });

        view.findViewById(R.id.btnCreditXposed).setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/rovo89/XposedBridge"));
            startActivity(intent);
            dialog.dismiss();
        });

        view.findViewById(R.id.btnCreditVector).setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/JingMatrix/Vector"));
            startActivity(intent);
            dialog.dismiss();
        });

        android.widget.LinearLayout featuresContainer = view.findViewById(R.id.features_list_container);
        if (featuresContainer != null) {
            String[] features = {
                getString(R.string.feature_1),
                getString(R.string.feature_2),
                getString(R.string.feature_3),
                getString(R.string.feature_4),
                getString(R.string.feature_5),
                getString(R.string.feature_6),
                getString(R.string.feature_7),
                getString(R.string.feature_8),
                getString(R.string.feature_9),
                getString(R.string.feature_10)
            };

            for (String feature : features) {
                View itemView = getLayoutInflater().inflate(R.layout.item_feature, featuresContainer, false);
                TextView textView = itemView.findViewById(R.id.feature_text);
                if (textView != null) {
                    textView.setText(feature);
                }
                featuresContainer.addView(itemView);
            }
        }

        dialog.setContentView(view);
        dialog.show();
    }

    // =========================================================================
    // MARK: UTILITY METHODS
    // =========================================================================

    private void toggleFabGroup(boolean expand) {
        isFabExpanded = expand;

        FloatingActionButton fabMain = findViewById(R.id.fabMainToggle);
        View undoBtn = findViewById(R.id.btnUndo);
        View redoBtn = findViewById(R.id.btnRedo);
        FloatingActionButton applyBtn = findViewById(R.id.btnApplyChanges);

        if (isFabExpanded) {
            fabMain.animate().rotation(135f).setDuration(250).start();

            undoBtn.setVisibility(View.VISIBLE);
            redoBtn.setVisibility(View.VISIBLE);
            applyBtn.setVisibility(View.VISIBLE);

            undoBtn.setScaleX(0f); undoBtn.setScaleY(0f);
            redoBtn.setScaleX(0f); redoBtn.setScaleY(0f);
            applyBtn.setScaleX(0f); applyBtn.setScaleY(0f);

            undoBtn.animate().scaleX(1f).scaleY(1f).setDuration(250).start();
            redoBtn.animate().scaleX(1f).scaleY(1f).setDuration(250).setStartDelay(50).start();
            applyBtn.animate().scaleX(1f).scaleY(1f).setDuration(250).setStartDelay(100).start();
        } else {
            fabMain.animate().rotation(0f).setDuration(250).start();

            undoBtn.animate().scaleX(0f).scaleY(0f).setDuration(250).setStartDelay(100).start();
            redoBtn.animate().scaleX(0f).scaleY(0f).setDuration(250).setStartDelay(50).start();
            applyBtn.animate().scaleX(0f).scaleY(0f).setDuration(250).setStartDelay(0).withEndAction(() -> {
                if (!isFabExpanded) {
                    undoBtn.setVisibility(View.GONE);
                    redoBtn.setVisibility(View.GONE);
                    applyBtn.setVisibility(View.GONE);
                }
            }).start();
        }
    }

    private void vibrate(View v, VibrateType type) {
        UiHelpers.vibrate(v, type);
    }

    private void restartLauncher() {
        logMessage(R.string.restarting_launcher);
        new Thread(() -> {
            if (com.topjohnwu.superuser.Shell.getShell().isRoot()) {
                com.topjohnwu.superuser.Shell.cmd("chmod -R 777 /data/data/" + BuildConfig.APPLICATION_ID + "/shared_prefs").exec();
                AppUtils.restart("com.google.android.apps.nexuslauncher");
                runOnUiThread(() -> logMessage(R.string.launcher_restarted_success));
            } else {
                runOnUiThread(() -> logMessage(R.string.error_root_denied));
            }
        }).start();
    }

    private void restartSystemUI() {
        logMessage(R.string.restarting_systemui);
        new Thread(() -> {
            if (com.topjohnwu.superuser.Shell.getShell().isRoot()) {
                AppUtils.restart("com.android.systemui");
                runOnUiThread(() -> logMessage(R.string.systemui_restarted_success));
            } else {
                runOnUiThread(() -> logMessage(R.string.error_root_denied));
            }
        }).start();
    }

    private void updateLogText(String logs) {
        if (logTextView == null) return;

        if (logs.isEmpty() || logs.equals(getString(R.string.no_logs))) {
            logTextView.setText(R.string.no_logs);
            return;
        }

        android.text.SpannableString spannable = new android.text.SpannableString(logs);
        int firstNewLine = logs.indexOf('\n');
        if (firstNewLine == -1) firstNewLine = logs.length();

        android.util.TypedValue typedValue = new android.util.TypedValue();
        getTheme().resolveAttribute(R.attr.colorTertiary, typedValue, true);
        int colorTertiary = typedValue.data;

        spannable.setSpan(new android.text.style.ForegroundColorSpan(colorTertiary), 0, firstNewLine, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        spannable.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, firstNewLine, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);

        logTextView.setText(spannable);
    }

    private void logMessage(int resId, Object... args) {
        logManager.logMessage(resId, args);
    }

    private void setButtonEnabled(boolean enabled) {
        btnApplyChanges.setEnabled(enabled);

        int background = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOutlineVariant);
        int color = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOutline);

        if (enabled) {
            background = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorPrimaryFixed);
            color = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOnPrimaryFixed);
        }

        btnApplyChanges.setBackgroundTintList(ColorStateList.valueOf(background));
        btnApplyChanges.setImageTintList(ColorStateList.valueOf(color));

        if (isFabExpanded == enabled) return;
        toggleFabGroup(enabled);
    }

    private void updateUndoRedoButtons(boolean canUndo, boolean canRedo) {
        if (btnUndo == null || btnRedo == null) return;

        int btnUndoBackground = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOutlineVariant);
        int btnUndoColor = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOutline);

        int btnRedoBackground = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOutlineVariant);
        int btnRedoColor = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOutline);

        if (canUndo) {
            btnUndoBackground = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorSecondary);
            btnUndoColor = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOnSecondary);
        }

        if (canRedo) {
            btnRedoBackground = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorTertiary);
            btnRedoColor = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOnTertiary);
        }

        btnUndo.setEnabled(canUndo);
        btnRedo.setEnabled(canRedo);

        btnUndo.setBackgroundTintList(ColorStateList.valueOf(btnUndoBackground));
        btnUndo.setImageTintList(ColorStateList.valueOf(btnUndoColor));
        btnRedo.setBackgroundTintList(ColorStateList.valueOf(btnRedoBackground));
        btnRedo.setImageTintList(ColorStateList.valueOf(btnRedoColor));
    }
}
