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

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.materialswitch.MaterialSwitch;

import dev.beyman.pixeltaskbarenabler.utils.AppUtils;

public class MainActivity extends AppCompatActivity {

    // =========================================================================
    // MARK: ENUMS & INNER CLASSES
    // =========================================================================

    public enum VibrateType {
        CLOCK_TICK,
        VIRTUAL_KEY
    }

    private static class SettingsState {
        final String taskBarMode;
        final boolean mobileRecents;
        final int taskbarScale;
        final int gridHeaderScale;
        final int mobileHeaderScale;
        final int taskbarIconCount;
        final boolean reverseBubble;
        final String dismissPosition;
        final boolean overflowAllApps;
        final int backdropOpacity;
        final boolean backdropBlur;
        final int backdropBlurRadius;
        final int allAppsBlurRadius;
        final boolean customBackdropColorEnabled;
        final int customBackdropColor;
        final boolean customAllAppsColorEnabled;
        final int customAllAppsColor;
        final boolean customAllAppsTextColorEnabled;
        final int customAllAppsTextColor;
        final String customBackdropColorRole;
        final String customAllAppsColorRole;
        final String customAllAppsTextColorRole;

        SettingsState(String taskBarMode, boolean mobileRecents, int taskbarScale, int gridHeaderScale,
                      int mobileHeaderScale, int taskbarIconCount, boolean reverseBubble, String dismissPosition,
                      boolean overflowAllApps, int backdropOpacity, boolean backdropBlur,
                      int backdropBlurRadius, int allAppsBlurRadius,
                      boolean customBackdropColorEnabled, int customBackdropColor,
                      boolean customAllAppsColorEnabled, int customAllAppsColor,
                      boolean customAllAppsTextColorEnabled, int customAllAppsTextColor,
                      String customBackdropColorRole, String customAllAppsColorRole,
                      String customAllAppsTextColorRole) {
            this.taskBarMode = taskBarMode;
            this.mobileRecents = mobileRecents;
            this.taskbarScale = taskbarScale;
            this.gridHeaderScale = gridHeaderScale;
            this.mobileHeaderScale = mobileHeaderScale;
            this.taskbarIconCount = taskbarIconCount;
            this.reverseBubble = reverseBubble;
            this.dismissPosition = dismissPosition;
            this.overflowAllApps = overflowAllApps;
            this.backdropOpacity = backdropOpacity;
            this.backdropBlur = backdropBlur;
            this.backdropBlurRadius = backdropBlurRadius;
            this.allAppsBlurRadius = allAppsBlurRadius;
            this.customBackdropColorEnabled = customBackdropColorEnabled;
            this.customBackdropColor = customBackdropColor;
            this.customAllAppsColorEnabled = customAllAppsColorEnabled;
            this.customAllAppsColor = customAllAppsColor;
            this.customAllAppsTextColorEnabled = customAllAppsTextColorEnabled;
            this.customAllAppsTextColor = customAllAppsTextColor;
            this.customBackdropColorRole = customBackdropColorRole != null ? customBackdropColorRole : "";
            this.customAllAppsColorRole = customAllAppsColorRole != null ? customAllAppsColorRole : "";
            this.customAllAppsTextColorRole = customAllAppsTextColorRole != null ? customAllAppsTextColorRole : "";
        }

        boolean sameAs(SettingsState o) {
            if (o == null) return false;
            return taskBarMode.equals(o.taskBarMode)
                    && mobileRecents == o.mobileRecents
                    && taskbarScale == o.taskbarScale
                    && gridHeaderScale == o.gridHeaderScale
                    && mobileHeaderScale == o.mobileHeaderScale
                    && taskbarIconCount == o.taskbarIconCount
                    && reverseBubble == o.reverseBubble
                    && dismissPosition.equals(o.dismissPosition)
                    && overflowAllApps == o.overflowAllApps
                    && backdropOpacity == o.backdropOpacity
                    && backdropBlur == o.backdropBlur
                    && backdropBlurRadius == o.backdropBlurRadius
                    && allAppsBlurRadius == o.allAppsBlurRadius
                    && customBackdropColorEnabled == o.customBackdropColorEnabled
                    && customBackdropColor == o.customBackdropColor
                    && customAllAppsColorEnabled == o.customAllAppsColorEnabled
                    && customAllAppsColor == o.customAllAppsColor
                    && customAllAppsTextColorEnabled == o.customAllAppsTextColorEnabled
                    && customAllAppsTextColor == o.customAllAppsTextColor
                    && customBackdropColorRole.equals(o.customBackdropColorRole)
                    && customAllAppsColorRole.equals(o.customAllAppsColorRole)
                    && customAllAppsTextColorRole.equals(o.customAllAppsTextColorRole);
        }
    }

    // =========================================================================
    // MARK: CLASS VARIABLES & FIELDS
    // =========================================================================

    // UI Elements
    private TextView logTextView;
    private androidx.core.widget.NestedScrollView logScrollView;
    private boolean isFabExpanded = false;

    // Formatting

    // Storage
    private SharedPreferences prefsNormal;
    private SharedPreferences prefsProtected;
    private LogManager logManager;

    // State Management (Undo/Redo)
    private final java.util.Stack<SettingsState> undoStack = new java.util.Stack<>();
    private final java.util.Stack<SettingsState> redoStack = new java.util.Stack<>();
    private boolean isRestoringState = false;
    FloatingActionButton btnUndo;
    FloatingActionButton btnRedo;
    FloatingActionButton btnApplyChanges;
    FloatingActionButton fabMainToggle;
    
    private String pendingDismissPosition = dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("dismiss_position");
    private int pendingCustomBackdropColor = dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("bubble_backdrop_custom_color");
    private int pendingCustomAllAppsColor = dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("all_apps_custom_color");
    private int pendingCustomAllAppsTextColor = dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("all_apps_custom_text_color");
    private String pendingBackdropColorRole = dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("bubble_backdrop_custom_color_role");
    private String pendingAllAppsColorRole = dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("all_apps_custom_color_role");
    private String pendingAllAppsTextColorRole = dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("all_apps_custom_text_color_role");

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

        com.google.android.material.appbar.AppBarLayout appBarLayout = findViewById(R.id.app_bar_layout);
        android.widget.LinearLayout headerTitle = findViewById(R.id.header_title);

        if (appBarLayout != null && headerTitle != null) {
            appBarLayout.addOnOffsetChangedListener((appBarLayout1, verticalOffset) -> {
                float percentage = Math.abs((float) verticalOffset / appBarLayout1.getTotalScrollRange());
                // scale from 1.0f to 0.5f depending on percentage
                float scale = 1.0f - (percentage * 0.3f);
                headerTitle.setScaleX(scale);
                headerTitle.setScaleY(scale);
                headerTitle.setTranslationY(verticalOffset >> 1);

                // Set pivot to the left center so it scales from the start edge
                headerTitle.setPivotX(0f);
                headerTitle.setPivotY(headerTitle.getHeight() / 2f);
            });
        }

        btnUndo = findViewById(R.id.btnUndo);
        btnRedo = findViewById(R.id.btnRedo);
        btnApplyChanges = findViewById(R.id.btnApplyChanges);
        fabMainToggle = findViewById(R.id.fabMainToggle);

        updateUndoRedoButtons();

        fabMainToggle.setOnClickListener(v -> toggleFabGroup(!isFabExpanded));

        if (btnUndo != null) {
            btnUndo.setOnClickListener(v -> {
                if (!undoStack.isEmpty()) {
                    if (currentUIState == null) currentUIState = getUiState();
                    redoStack.push(currentUIState);
                    applyState(undoStack.pop());
                }
            });
        }

        if (btnRedo != null) {
            btnRedo.setOnClickListener(v -> {
                if (!redoStack.isEmpty()) {
                    if (currentUIState == null) currentUIState = getUiState();
                    undoStack.push(currentUIState);
                    applyState(redoStack.pop());
                }
            });
        }

        btnApplyChanges.setOnClickListener(v -> {
            vibrate(v, VibrateType.VIRTUAL_KEY);

            SettingsState saved = getSavedState();
            SettingsState current = getUiState();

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

            setButtonEnabled(false);
        });

        MaterialSwitch taskbarSwitch = findViewById(R.id.taskbar_switch);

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

        View btnRestartServices = findViewById(R.id.btnRestartServices);
        if (btnRestartServices != null) {
            btnRestartServices.setOnClickListener(v -> {
                vibrate(v, VibrateType.VIRTUAL_KEY);
                Toast.makeText(this, R.string.restarting_systemui_launcher, Toast.LENGTH_SHORT).show();
                restartLauncher();
                restartSystemUI();
            });
        }

        // Write to both regular and device-protected storage to ensure RemotePreferences reads it regardless of DirectBoot state.
        String prefName = BuildConfig.APPLICATION_ID + "_preferences";
        prefsNormal = getSharedPreferences(prefName, MODE_PRIVATE);
        prefsProtected = createDeviceProtectedStorageContext().getSharedPreferences(prefName, MODE_PRIVATE);

        int lastShownChangelog = prefsNormal.getInt("last_shown_changelog_version", 0);
        int currentVersionCode = BuildConfig.VERSION_CODE;
        if (lastShownChangelog < currentVersionCode) {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(this::showChangelogDialog, 2500);
            prefsNormal.edit().putInt("last_shown_changelog_version", currentVersionCode).apply();
            prefsProtected.edit().putInt("last_shown_changelog_version", currentVersionCode).apply();
        }

        // Latest GitHub release on top of the screen; also a quiet check for a newer one
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(this::loadWhatsNew, 1200);

        logManager = new LogManager(this, prefsProtected, prefsNormal);

        // Since logs view is not immediately available, we don't need to populate logTextView here.
        // It will be populated when showLogsBottomSheet() is called.

        // TaskbarActivator & SystemUiActivator read taskBarMode as String! "1" is ON, "0" is OFF
        String currentMode = prefsProtected.getString("taskBarMode", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("taskBarMode"));
        boolean isEnabled = "1".equals(currentMode);

        taskbarSwitch.setChecked(isEnabled);
        taskbarSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            vibrate(buttonView, VibrateType.CLOCK_TICK);
            if (isRestoringState) return;
            saveStateForUndo();
            refreshAllSettingsState();
            updateCurrentUIState();
            setButtonEnabled(hasPendingChanges());
        });

        setupToggleSwitch(R.id.mobile_recents_switch, "mobile_recents");
        setupToggleSwitch(R.id.reverse_bubble_switch, "enable_reverse_bubble");
        setupToggleSwitch(R.id.overflow_all_apps_switch, "overflow_all_apps");
        setupToggleSwitch(R.id.bubble_backdrop_blur_switch, "bubble_backdrop_blur");
        setupToggleSwitch(R.id.bubble_backdrop_custom_color_switch, "bubble_backdrop_custom_color_enabled");
        setupToggleSwitch(R.id.all_apps_custom_color_switch, "all_apps_custom_color_enabled");
        setupToggleSwitch(R.id.all_apps_custom_text_color_switch, "all_apps_custom_text_color_enabled");

        setupPrefSlider(R.id.taskbar_icon_count_slider, R.id.taskbar_icon_count_label,
                R.string.taskbar_icon_count_label_format, "taskbar_icon_count");
        setupPrefSlider(R.id.taskbar_scale_slider, R.id.taskbar_scale_label,
                R.string.taskbar_scale_label_format, "taskbar_scale");
        setupPrefSlider(R.id.grid_header_scale_slider, R.id.grid_header_scale_label,
                R.string.grid_header_scale_label_format, "grid_header_scale");
        setupPrefSlider(R.id.mobile_header_scale_slider, R.id.mobile_header_scale_label,
                R.string.mobile_header_scale_label_format, "mobile_header_scale");
        setupPrefSlider(R.id.bubble_backdrop_opacity_slider, R.id.bubble_backdrop_opacity_label,
                R.string.bubble_backdrop_opacity_label_format, "bubble_backdrop_opacity");
        setupPrefSlider(R.id.bubble_backdrop_blur_radius_slider, R.id.bubble_backdrop_blur_radius_label,
                R.string.bubble_backdrop_blur_radius_label_format, "bubble_backdrop_blur_radius");
        setupPrefSlider(R.id.all_apps_blur_radius_slider, R.id.all_apps_blur_radius_label,
                R.string.all_apps_blur_radius_label_format, "all_apps_blur_radius");

        pendingCustomBackdropColor = prefsProtected.getInt("bubble_backdrop_custom_color",
                dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("bubble_backdrop_custom_color"));
        pendingCustomAllAppsColor = prefsProtected.getInt("all_apps_custom_color",
                dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("all_apps_custom_color"));
        pendingCustomAllAppsTextColor = prefsProtected.getInt("all_apps_custom_text_color",
                dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("all_apps_custom_text_color"));
        pendingBackdropColorRole = prefsProtected.getString("bubble_backdrop_custom_color_role",
                dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("bubble_backdrop_custom_color_role"));
        pendingAllAppsColorRole = prefsProtected.getString("all_apps_custom_color_role",
                dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("all_apps_custom_color_role"));
        pendingAllAppsTextColorRole = prefsProtected.getString("all_apps_custom_text_color_role",
                dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("all_apps_custom_text_color_role"));
        updateAllColorPreviews();

        com.google.android.material.card.MaterialCardView cardCustomColor = findViewById(R.id.card_bubble_backdrop_custom_color);
        if (cardCustomColor != null) {
            cardCustomColor.setOnClickListener(v -> {
                if (!v.isEnabled()) return;
                vibrate(v, VibrateType.VIRTUAL_KEY);
                dev.beyman.pixeltaskbarenabler.ui.ColorPickerDialog.show(
                        this, prefsNormal,
                        getString(R.string.bubble_backdrop_custom_color_picker_title),
                        pendingCustomBackdropColor, pendingBackdropColorRole,
                        resolveThemeDefaultColor(android.R.color.system_accent1_200, android.R.color.system_accent1_800, 0xFF),
                        dev.beyman.pixeltaskbarenabler.utils.ThemeColorRoles.ROLE_BACKDROP_ACCENT,
                        (picked, pickedRole) -> {
                            String nextRole = pickedRole != null ? pickedRole : "";
                            if (picked != pendingCustomBackdropColor || !nextRole.equals(pendingBackdropColorRole)) {
                                saveStateForUndo();
                                pendingCustomBackdropColor = picked;
                                pendingBackdropColorRole = nextRole;
                                updateAllColorPreviews();
                                updateCurrentUIState();
                                setButtonEnabled(hasPendingChanges());
                            }
                        });
            });
        }

        com.google.android.material.card.MaterialCardView cardAllAppsColor = findViewById(R.id.card_all_apps_custom_color);
        if (cardAllAppsColor != null) {
            cardAllAppsColor.setOnClickListener(v -> {
                if (!v.isEnabled()) return;
                vibrate(v, VibrateType.VIRTUAL_KEY);
                dev.beyman.pixeltaskbarenabler.ui.ColorPickerDialog.show(
                        this, prefsNormal,
                        getString(R.string.all_apps_custom_color_picker_title),
                        pendingCustomAllAppsColor, pendingAllAppsColorRole,
                        resolveThemeDefaultColor(android.R.color.system_accent1_800, android.R.color.system_primary_dark, 0xA6),
                        dev.beyman.pixeltaskbarenabler.utils.ThemeColorRoles.ROLE_PRIMARY_SURFACE,
                        (picked, pickedRole) -> {
                            String nextRole = pickedRole != null ? pickedRole : "";
                            if (picked != pendingCustomAllAppsColor || !nextRole.equals(pendingAllAppsColorRole)) {
                                saveStateForUndo();
                                pendingCustomAllAppsColor = picked;
                                pendingAllAppsColorRole = nextRole;
                                updateAllColorPreviews();
                                updateCurrentUIState();
                                setButtonEnabled(hasPendingChanges());
                            }
                        });
            });
        }

        com.google.android.material.card.MaterialCardView cardAllAppsTextColor = findViewById(R.id.card_all_apps_custom_text_color);
        if (cardAllAppsTextColor != null) {
            cardAllAppsTextColor.setOnClickListener(v -> {
                if (!v.isEnabled()) return;
                vibrate(v, VibrateType.VIRTUAL_KEY);
                dev.beyman.pixeltaskbarenabler.ui.ColorPickerDialog.show(
                        this, prefsNormal,
                        getString(R.string.all_apps_custom_text_color_picker_title),
                        pendingCustomAllAppsTextColor, pendingAllAppsTextColorRole,
                        resolveThemeDefaultColor(android.R.color.system_on_surface_dark, android.R.color.system_on_surface_light, 0xFF),
                        dev.beyman.pixeltaskbarenabler.utils.ThemeColorRoles.ROLE_ON_SURFACE,
                        (picked, pickedRole) -> {
                            String nextRole = pickedRole != null ? pickedRole : "";
                            if (picked != pendingCustomAllAppsTextColor || !nextRole.equals(pendingAllAppsTextColorRole)) {
                                saveStateForUndo();
                                pendingCustomAllAppsTextColor = picked;
                                pendingAllAppsTextColorRole = nextRole;
                                updateAllColorPreviews();
                                updateCurrentUIState();
                                setButtonEnabled(hasPendingChanges());
                            }
                        });
            });
        }

        pendingDismissPosition = prefsProtected.getString("dismiss_position", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("dismiss_position"));
        updateDismissPositionDesc();
        com.google.android.material.card.MaterialCardView cardDismissPosition = findViewById(R.id.card_dismiss_position);
        if (cardDismissPosition != null) {
            cardDismissPosition.setOnClickListener(v -> {
                if (!v.isEnabled()) return;
                vibrate(v, VibrateType.VIRTUAL_KEY);
                showDismissPositionBottomSheet();
            });
        }

        androidx.core.widget.NestedScrollView mainScrollView = findViewById(R.id.main_scroll_view);
        if (mainScrollView != null) {
            mainScrollView.setOnScrollChangeListener(new androidx.core.widget.NestedScrollView.OnScrollChangeListener() {
                boolean hitTop = true;
                boolean hitBottom = false;

                @Override
                public void onScrollChange(@androidx.annotation.NonNull androidx.core.widget.NestedScrollView v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                    boolean canScrollUp = v.canScrollVertically(-1);
                    boolean canScrollDown = v.canScrollVertically(1);

                    if (!canScrollUp && !hitTop) {
                        hitTop = true;
                        vibrate(v, VibrateType.CLOCK_TICK);
                    } else if (canScrollUp) {
                        hitTop = false;
                    }

                    if (!canScrollDown && !hitBottom) {
                        hitBottom = true;
                        vibrate(v, VibrateType.CLOCK_TICK);
                    } else if (canScrollDown) {
                        hitBottom = false;
                    }
                }
            });
        }

        updateHeaderIcon();
        refreshAllSettingsState();
        currentUIState = getUiState();
        setButtonEnabled(false);
    }

    // =========================================================================
    // MARK: STATE MANAGEMENT & UNDO/REDO LOGIC
    // =========================================================================

    private SettingsState currentUIState;

    private boolean isSwitchChecked(int switchId, String prefKey) {
        MaterialSwitch sw = findViewById(switchId);
        if (sw != null) return sw.isChecked();
        return prefsProtected.getBoolean(prefKey, dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean(prefKey));
    }

    private int getSliderIntValue(int sliderId, String prefKey) {
        com.google.android.material.slider.Slider s = findViewById(sliderId);
        if (s != null) return (int) s.getValue();
        return prefsProtected.getInt(prefKey, dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt(prefKey));
    }

    private SettingsState getSavedState() {
        return new SettingsState(
                prefsProtected.getString("taskBarMode", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("taskBarMode")),
                prefsProtected.getBoolean("mobile_recents", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("mobile_recents")),
                prefsProtected.getInt("taskbar_scale", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("taskbar_scale")),
                prefsProtected.getInt("grid_header_scale", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("grid_header_scale")),
                prefsProtected.getInt("mobile_header_scale", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("mobile_header_scale")),
                prefsProtected.getInt("taskbar_icon_count", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("taskbar_icon_count")),
                prefsProtected.getBoolean("enable_reverse_bubble", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("enable_reverse_bubble")),
                prefsProtected.getString("dismiss_position", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("dismiss_position")),
                prefsProtected.getBoolean("overflow_all_apps", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("overflow_all_apps")),
                prefsProtected.getInt("bubble_backdrop_opacity", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("bubble_backdrop_opacity")),
                prefsProtected.getBoolean("bubble_backdrop_blur", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("bubble_backdrop_blur")),
                prefsProtected.getInt("bubble_backdrop_blur_radius", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("bubble_backdrop_blur_radius")),
                prefsProtected.getInt("all_apps_blur_radius", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("all_apps_blur_radius")),
                prefsProtected.getBoolean("bubble_backdrop_custom_color_enabled", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("bubble_backdrop_custom_color_enabled")),
                prefsProtected.getInt("bubble_backdrop_custom_color", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("bubble_backdrop_custom_color")),
                prefsProtected.getBoolean("all_apps_custom_color_enabled", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("all_apps_custom_color_enabled")),
                prefsProtected.getInt("all_apps_custom_color", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("all_apps_custom_color")),
                prefsProtected.getBoolean("all_apps_custom_text_color_enabled", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("all_apps_custom_text_color_enabled")),
                prefsProtected.getInt("all_apps_custom_text_color", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("all_apps_custom_text_color")),
                prefsProtected.getString("bubble_backdrop_custom_color_role", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("bubble_backdrop_custom_color_role")),
                prefsProtected.getString("all_apps_custom_color_role", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("all_apps_custom_color_role")),
                prefsProtected.getString("all_apps_custom_text_color_role", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("all_apps_custom_text_color_role"))
        );
    }

    private SettingsState getUiState() {
        MaterialSwitch taskbarSwitch = findViewById(R.id.taskbar_switch);
        String mode = taskbarSwitch != null && taskbarSwitch.isChecked() ? "1" : "0";
        return new SettingsState(
                mode,
                isSwitchChecked(R.id.mobile_recents_switch, "mobile_recents"),
                getSliderIntValue(R.id.taskbar_scale_slider, "taskbar_scale"),
                getSliderIntValue(R.id.grid_header_scale_slider, "grid_header_scale"),
                getSliderIntValue(R.id.mobile_header_scale_slider, "mobile_header_scale"),
                getSliderIntValue(R.id.taskbar_icon_count_slider, "taskbar_icon_count"),
                isSwitchChecked(R.id.reverse_bubble_switch, "enable_reverse_bubble"),
                pendingDismissPosition != null ? pendingDismissPosition : dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("dismiss_position"),
                isSwitchChecked(R.id.overflow_all_apps_switch, "overflow_all_apps"),
                getSliderIntValue(R.id.bubble_backdrop_opacity_slider, "bubble_backdrop_opacity"),
                isSwitchChecked(R.id.bubble_backdrop_blur_switch, "bubble_backdrop_blur"),
                getSliderIntValue(R.id.bubble_backdrop_blur_radius_slider, "bubble_backdrop_blur_radius"),
                getSliderIntValue(R.id.all_apps_blur_radius_slider, "all_apps_blur_radius"),
                isSwitchChecked(R.id.bubble_backdrop_custom_color_switch, "bubble_backdrop_custom_color_enabled"),
                pendingCustomBackdropColor,
                isSwitchChecked(R.id.all_apps_custom_color_switch, "all_apps_custom_color_enabled"),
                pendingCustomAllAppsColor,
                isSwitchChecked(R.id.all_apps_custom_text_color_switch, "all_apps_custom_text_color_enabled"),
                pendingCustomAllAppsTextColor,
                pendingBackdropColorRole,
                pendingAllAppsColorRole,
                pendingAllAppsTextColorRole
        );
    }

    private boolean hasPendingChanges() {
        return !getUiState().sameAs(getSavedState());
    }

    private void saveStateForUndo() {
        if (isRestoringState) return;
        if (currentUIState == null) currentUIState = getUiState();
        undoStack.push(currentUIState);
        redoStack.clear();
        updateUndoRedoButtons();
    }

    private void updateCurrentUIState() {
        if (!isRestoringState) {
            currentUIState = getUiState();
        }
    }

    private void setSwitchChecked(int switchId, boolean checked) {
        MaterialSwitch sw = findViewById(switchId);
        if (sw != null && sw.isChecked() != checked) sw.setChecked(checked);
    }

    private void setSliderValueAndLabel(int sliderId, int labelId, int formatRes, int val) {
        com.google.android.material.slider.Slider slider = findViewById(sliderId);
        if (slider != null) setSliderValueSafe(slider, val);
        TextView label = findViewById(labelId);
        if (label != null && slider != null) {
            label.setText(getString(formatRes, (int) slider.getValue()));
        }
    }

    private void applyState(SettingsState state) {
        isRestoringState = true;

        setSwitchChecked(R.id.taskbar_switch, "1".equals(state.taskBarMode));
        setSwitchChecked(R.id.mobile_recents_switch, state.mobileRecents);
        setSwitchChecked(R.id.reverse_bubble_switch, state.reverseBubble);
        setSwitchChecked(R.id.overflow_all_apps_switch, state.overflowAllApps);
        setSwitchChecked(R.id.bubble_backdrop_blur_switch, state.backdropBlur);
        setSwitchChecked(R.id.bubble_backdrop_custom_color_switch, state.customBackdropColorEnabled);
        setSwitchChecked(R.id.all_apps_custom_color_switch, state.customAllAppsColorEnabled);
        setSwitchChecked(R.id.all_apps_custom_text_color_switch, state.customAllAppsTextColorEnabled);

        setSliderValueAndLabel(R.id.taskbar_scale_slider, R.id.taskbar_scale_label,
                R.string.taskbar_scale_label_format, state.taskbarScale);
        setSliderValueAndLabel(R.id.grid_header_scale_slider, R.id.grid_header_scale_label,
                R.string.grid_header_scale_label_format, state.gridHeaderScale);
        setSliderValueAndLabel(R.id.mobile_header_scale_slider, R.id.mobile_header_scale_label,
                R.string.mobile_header_scale_label_format, state.mobileHeaderScale);
        setSliderValueAndLabel(R.id.taskbar_icon_count_slider, R.id.taskbar_icon_count_label,
                R.string.taskbar_icon_count_label_format, state.taskbarIconCount);
        setSliderValueAndLabel(R.id.bubble_backdrop_opacity_slider, R.id.bubble_backdrop_opacity_label,
                R.string.bubble_backdrop_opacity_label_format, state.backdropOpacity);
        setSliderValueAndLabel(R.id.bubble_backdrop_blur_radius_slider, R.id.bubble_backdrop_blur_radius_label,
                R.string.bubble_backdrop_blur_radius_label_format, state.backdropBlurRadius);
        setSliderValueAndLabel(R.id.all_apps_blur_radius_slider, R.id.all_apps_blur_radius_label,
                R.string.all_apps_blur_radius_label_format, state.allAppsBlurRadius);

        pendingDismissPosition = state.dismissPosition;
        updateDismissPositionDesc();

        pendingCustomBackdropColor = state.customBackdropColor;
        pendingCustomAllAppsColor = state.customAllAppsColor;
        pendingCustomAllAppsTextColor = state.customAllAppsTextColor;
        pendingBackdropColorRole = state.customBackdropColorRole;
        pendingAllAppsColorRole = state.customAllAppsColorRole;
        pendingAllAppsTextColorRole = state.customAllAppsTextColorRole;
        updateAllColorPreviews();

        refreshAllSettingsState();

        currentUIState = state;
        isRestoringState = false;

        setButtonEnabled(hasPendingChanges());
        updateUndoRedoButtons();
    }

    /**
     * Single source of truth for enabling and dimming every settings card and interactive control
     * according to whether the master module switch and any parent option are active.
     */
    private void refreshAllSettingsState() {
        MaterialSwitch taskbarSwitch = findViewById(R.id.taskbar_switch);
        boolean moduleEnabled = taskbarSwitch != null && taskbarSwitch.isChecked();

        boolean isMobileRecents = isSwitchChecked(R.id.mobile_recents_switch, "mobile_recents");
        boolean isReverseBubble = isSwitchChecked(R.id.reverse_bubble_switch, "enable_reverse_bubble");
        boolean isOverflowAllApps = isSwitchChecked(R.id.overflow_all_apps_switch, "overflow_all_apps");
        boolean isBackdropBlur = isSwitchChecked(R.id.bubble_backdrop_blur_switch, "bubble_backdrop_blur");
        boolean isCustomColor = isSwitchChecked(R.id.bubble_backdrop_custom_color_switch, "bubble_backdrop_custom_color_enabled");
        boolean isCustomAllAppsColor = isSwitchChecked(R.id.all_apps_custom_color_switch, "all_apps_custom_color_enabled");
        boolean isCustomAllAppsTextColor = isSwitchChecked(R.id.all_apps_custom_text_color_switch, "all_apps_custom_text_color_enabled");

        // Taskbar & Recents
        setSliderCardEnabled(R.id.card_taskbar_icon_count, R.id.taskbar_icon_count_slider, moduleEnabled);
        setSliderCardEnabled(R.id.card_taskbar_scale, R.id.taskbar_scale_slider, moduleEnabled);
        setSwitchCardEnabled(R.id.card_mobile_recents, R.id.mobile_recents_switch, moduleEnabled);
        setSliderCardEnabled(R.id.card_grid_header_scale, R.id.grid_header_scale_slider, moduleEnabled && !isMobileRecents);
        setSliderCardEnabled(R.id.card_mobile_header_scale, R.id.mobile_header_scale_slider, moduleEnabled && isMobileRecents);

        // Bubbles
        setSwitchCardEnabled(R.id.card_reverse_bubble, R.id.reverse_bubble_switch, moduleEnabled);
        setClickableCardEnabled(R.id.card_dismiss_position, moduleEnabled && isReverseBubble);
        setSwitchCardEnabled(R.id.card_overflow_all_apps, R.id.overflow_all_apps_switch, moduleEnabled);
        setSliderCardEnabled(R.id.card_bubble_backdrop_opacity, R.id.bubble_backdrop_opacity_slider, moduleEnabled);
        setSwitchCardEnabled(R.id.card_bubble_backdrop_blur, R.id.bubble_backdrop_blur_switch, moduleEnabled);
        setSliderCardEnabled(R.id.card_bubble_backdrop_blur_radius, R.id.bubble_backdrop_blur_radius_slider,
                moduleEnabled && isBackdropBlur);
        setSliderCardEnabled(R.id.card_all_apps_blur_radius, R.id.all_apps_blur_radius_slider,
                moduleEnabled && isOverflowAllApps);
        setSwitchCardEnabled(R.id.card_all_apps_custom_color_enabled, R.id.all_apps_custom_color_switch,
                moduleEnabled && isOverflowAllApps);
        setClickableCardEnabled(R.id.card_all_apps_custom_color,
                moduleEnabled && isOverflowAllApps && isCustomAllAppsColor);
        setSwitchCardEnabled(R.id.card_all_apps_custom_text_color_enabled, R.id.all_apps_custom_text_color_switch,
                moduleEnabled && isOverflowAllApps);
        setClickableCardEnabled(R.id.card_all_apps_custom_text_color,
                moduleEnabled && isOverflowAllApps && isCustomAllAppsTextColor);
        setSwitchCardEnabled(R.id.card_bubble_backdrop_custom_color_enabled, R.id.bubble_backdrop_custom_color_switch, moduleEnabled);
        setClickableCardEnabled(R.id.card_bubble_backdrop_custom_color, moduleEnabled && isCustomColor);
    }

    // =========================================================================
    // MARK: UI METHODS & BOTTOM SHEETS
    // =========================================================================

    private void updateDismissPositionDesc() {
        TextView tvDesc = findViewById(R.id.tv_dismiss_position_desc);
        if (tvDesc == null) return;
        switch (pendingDismissPosition) {
            case "TOP_MIDDLE": tvDesc.setText(getString(R.string.dismiss_pos_top)); break;
            case "LEFT_MIDDLE": tvDesc.setText(getString(R.string.dismiss_pos_left)); break;
            case "RIGHT_MIDDLE": tvDesc.setText(getString(R.string.dismiss_pos_right)); break;
            case "BOTTOM_MIDDLE": tvDesc.setText(getString(R.string.dismiss_pos_bottom)); break;
            case "CENTER":
            default: tvDesc.setText(getString(R.string.dismiss_pos_center)); break;
        }
    }

    private void showDismissPositionBottomSheet() {
        android.view.View sheetView = getLayoutInflater().inflate(R.layout.bottom_sheet_dismiss_position, null);
        com.google.android.material.bottomsheet.BottomSheetDialog dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        dialog.setContentView(sheetView);

        android.widget.RadioGroup radioGroup = sheetView.findViewById(R.id.radio_group_dismiss_position);
        if (radioGroup != null) {
            if ("TOP_MIDDLE".equals(pendingDismissPosition)) radioGroup.check(R.id.radio_dismiss_top);
            else if ("LEFT_MIDDLE".equals(pendingDismissPosition)) radioGroup.check(R.id.radio_dismiss_left);
            else if ("RIGHT_MIDDLE".equals(pendingDismissPosition)) radioGroup.check(R.id.radio_dismiss_right);
            else if ("BOTTOM_MIDDLE".equals(pendingDismissPosition)) radioGroup.check(R.id.radio_dismiss_bottom);
            else radioGroup.check(R.id.radio_dismiss_center);

            radioGroup.setOnCheckedChangeListener((group, checkedId) -> {
                String next;
                if (checkedId == R.id.radio_dismiss_top) next = "TOP_MIDDLE";
                else if (checkedId == R.id.radio_dismiss_left) next = "LEFT_MIDDLE";
                else if (checkedId == R.id.radio_dismiss_right) next = "RIGHT_MIDDLE";
                else if (checkedId == R.id.radio_dismiss_bottom) next = "BOTTOM_MIDDLE";
                else next = dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("dismiss_position");

                if (!next.equals(pendingDismissPosition)) {
                    saveStateForUndo();
                    pendingDismissPosition = next;
                    updateDismissPositionDesc();
                    updateCurrentUIState();
                    setButtonEnabled(hasPendingChanges());
                }
                dialog.dismiss();
            });
        }
        dialog.show();
    }

    private void updateHeaderIcon() {
        android.widget.ImageView headerIcon = findViewById(R.id.header_app_icon);
        if (headerIcon == null) return;

        int index = getCurrentIconIndex();
        if (index == 0) {
            headerIcon.setImageResource(R.mipmap.ic_launcher);
        } else if (index == 1) {
            headerIcon.setImageResource(R.mipmap.ic_launcher_themed);
        } else if (index == 2) {
            headerIcon.setImageResource(R.mipmap.ic_launcher_mono);
        }
    }

    private int getCurrentIconIndex() {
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
            // Default icon
            pm.setComponentEnabledSetting(defaultAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(themedAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(monoAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            logMessage(R.string.icon_changed_default);
        } else if (index == 1) {
            // Themed icon
            pm.setComponentEnabledSetting(defaultAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(themedAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(monoAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            logMessage(R.string.icon_changed_themed);
        } else if (index == 2) {
            // Monochrome icon
            pm.setComponentEnabledSetting(defaultAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(themedAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(monoAlias,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP);
            logMessage(R.string.icon_changed_monochrome);
        }

        updateHeaderIcon();

        // MARK: Restart app to apply icon changes safely without being killed by the OS unexpectedly
        android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
        handler.postDelayed(() -> {
            android.content.Intent intent = getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (intent == null) {
                intent = new android.content.Intent(this, MainActivity.class);
            }
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            overrideActivityTransition(android.app.Activity.OVERRIDE_TRANSITION_OPEN, android.R.anim.fade_in, android.R.anim.fade_out);
            finishAffinity();
        }, 1000);
    }

    @android.annotation.SuppressLint("InflateParams")
    private void showSettingsDialog() {
        android.view.View dialogView = getLayoutInflater().inflate(R.layout.dialog_settings, null);

        android.widget.RadioButton radioLangSystem = dialogView.findViewById(R.id.radio_lang_system);
        android.widget.RadioButton radioLangEn = dialogView.findViewById(R.id.radio_lang_en);
        android.widget.RadioButton radioLangEs = dialogView.findViewById(R.id.radio_lang_es);

        android.view.View rowLangSystem = dialogView.findViewById(R.id.row_lang_system);
        android.view.View rowLangEn = dialogView.findViewById(R.id.row_lang_en);
        android.view.View rowLangEs = dialogView.findViewById(R.id.row_lang_es);

        androidx.core.os.LocaleListCompat appLocales = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales();
        String currentLang = appLocales.isEmpty() ? "system" : appLocales.get(0).getLanguage();

        radioLangSystem.setChecked("system".equals(currentLang));
        radioLangEn.setChecked("en".equals(currentLang));
        radioLangEs.setChecked("es".equals(currentLang));

        android.widget.RadioButton radioDefault = dialogView.findViewById(R.id.radio_icon_default);
        android.widget.RadioButton radioThemed = dialogView.findViewById(R.id.radio_icon_themed);
        android.widget.RadioButton radioMono = dialogView.findViewById(R.id.radio_icon_mono);

        android.view.View rowDefault = dialogView.findViewById(R.id.row_default);
        android.view.View rowThemed = dialogView.findViewById(R.id.row_themed);
        android.view.View rowMono = dialogView.findViewById(R.id.row_mono);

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
    }

    @android.annotation.SuppressLint("InflateParams")
    private void showLogsBottomSheet() {
        com.google.android.material.bottomsheet.BottomSheetDialog dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        android.view.View view = getLayoutInflater().inflate(R.layout.bottom_sheet_logs, null);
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
        android.view.View view = getLayoutInflater().inflate(R.layout.bottom_sheet_instructions, null);

        android.widget.LinearLayout instructionsContainer = view.findViewById(R.id.instructions_list_container);
        if (instructionsContainer != null) {
            CharSequence[] instructions = {
                getText(R.string.instruction_0),
                getText(R.string.instruction_1),
                getText(R.string.instruction_2),
                getText(R.string.instruction_3),
                getText(R.string.instruction_4)
            };

            for (CharSequence instruction : instructions) {
                android.view.View itemView = getLayoutInflater().inflate(R.layout.item_feature, instructionsContainer, false);
                android.widget.TextView textView = itemView.findViewById(R.id.feature_text);
                if (textView != null) {
                    textView.setText(instruction);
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
        com.google.android.material.bottomsheet.BottomSheetDialog dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        android.view.View view = getLayoutInflater().inflate(R.layout.bottom_sheet_changelog, null);

        android.widget.LinearLayout container = view.findViewById(R.id.changelog_container);

        String changelog = getString(R.string.changelog_text);
        String[] lines = changelog.split("\\n");

        android.graphics.Typeface bebasFont = androidx.core.content.res.ResourcesCompat.getFont(this, R.font.bebas_neue_regular);

        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty()) continue;

            if (line.startsWith("-")) {
                String featureText = line.substring(1).trim();
                android.view.View itemView = getLayoutInflater().inflate(R.layout.item_feature, container, false);
                android.widget.TextView textView = itemView.findViewById(R.id.feature_text);
                if (textView != null) {
                    textView.setText(featureText);
                }
                container.addView(itemView);
            } else {
                android.widget.TextView titleView = new android.widget.TextView(this);
                titleView.setText(line);
                if (bebasFont != null) titleView.setTypeface(bebasFont);
                titleView.setTextSize(20f);
                
                android.util.TypedValue typedValue = new android.util.TypedValue();
                getTheme().resolveAttribute(com.google.android.material.R.attr.colorOnSurface, typedValue, true);
                titleView.setTextColor(typedValue.data);

                android.widget.LinearLayout.LayoutParams params = new android.widget.LinearLayout.LayoutParams(
                        android.widget.LinearLayout.LayoutParams.MATCH_PARENT, 
                        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
                params.topMargin = container.getChildCount() == 0 ? 0 : (int)(16 * getResources().getDisplayMetrics().density);
                params.bottomMargin = (int)(8 * getResources().getDisplayMetrics().density);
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
        if (prefsProtected != null) updateAllColorPreviews();
        // Back in the app after a while: the repository may have new commits or a new release
        if (lastWhatsNewLoad != 0L && System.currentTimeMillis() - lastWhatsNewLoad > 60_000L) loadWhatsNew();
    }

    /**
     * Fills the "what's new on GitHub" section with the latest release and, when it is newer than
     * the installed version, offers the update (the prompt itself is throttled like the quiet check).
     */
    private void loadWhatsNew() {
        if (isFinishing() || isDestroyed()) return;
        lastWhatsNewLoad = System.currentTimeMillis();
        dev.beyman.pixeltaskbarenabler.utils.UpdateManager.fetchLatest(new dev.beyman.pixeltaskbarenabler.utils.UpdateManager.LatestCallback() {
            @Override
            public void onLatest(dev.beyman.pixeltaskbarenabler.utils.UpdateManager.Release release) {
                if (isFinishing() || isDestroyed()) return;
                boolean canUpdate = release.isNewerThanInstalled() && release.apkUrl != null;

                ((TextView) findViewById(R.id.whats_new_version)).setText(getString(R.string.whats_new_version, release.versionName));
                TextView subtitle = findViewById(R.id.whats_new_subtitle);
                subtitle.setText(canUpdate
                        ? getString(R.string.whats_new_update_available)
                        : getString(R.string.whats_new_card_subtitle, dev.beyman.pixeltaskbarenabler.utils.WhatsNewSheet.PROFILE_USER));
                subtitle.setTextColor(canUpdate
                        ? MaterialColors.getColor(subtitle, androidx.appcompat.R.attr.colorPrimary)
                        : MaterialColors.getColor(subtitle, com.google.android.material.R.attr.colorOnSurfaceVariant));
                dev.beyman.pixeltaskbarenabler.utils.AvatarLoader.load(MainActivity.this,
                        dev.beyman.pixeltaskbarenabler.utils.WhatsNewSheet.PROFILE_AVATAR_URL,
                        findViewById(R.id.whats_new_avatar));

                // Small card; tapping it opens the full release notes and recent activity
                findViewById(R.id.card_whats_new).setOnClickListener(v -> {
                    vibrate(v, VibrateType.VIRTUAL_KEY);
                    dev.beyman.pixeltaskbarenabler.utils.WhatsNewSheet.show(MainActivity.this, release, () -> startUpdate(release));
                });
                findViewById(R.id.whats_new_header).setVisibility(View.VISIBLE);
                findViewById(R.id.card_whats_new).setVisibility(View.VISIBLE);

                // Quiet prompt: at most every 6 hours and not again for a postponed version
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

        dev.beyman.pixeltaskbarenabler.utils.UpdateManager.checkForUpdate(new dev.beyman.pixeltaskbarenabler.utils.UpdateManager.CheckCallback() {
            @Override
            public void onUpdateAvailable(dev.beyman.pixeltaskbarenabler.utils.UpdateManager.Release release) {
                if (isFinishing() || isDestroyed()) return;
                // Automatic checks do not nag again about a version the user already postponed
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

    private void showUpdateDialog(dev.beyman.pixeltaskbarenabler.utils.UpdateManager.Release release) {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.update_available_title)
                .setMessage(getString(R.string.update_available_message, release.versionName, BuildConfig.VERSION_NAME))
                .setPositiveButton(R.string.update_now, (d, w) -> startUpdate(release))
                .setNegativeButton(R.string.update_later, (d, w) ->
                        prefsNormal.edit().putInt("update_dismissed_version", release.versionCode).apply())
                .show();
    }

    private void startUpdate(dev.beyman.pixeltaskbarenabler.utils.UpdateManager.Release release) {
        if (!getPackageManager().canRequestPackageInstalls()) {
            // First time: the user has to allow this app to install packages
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

        dev.beyman.pixeltaskbarenabler.utils.UpdateManager.downloadAndInstall(this, release,
                new dev.beyman.pixeltaskbarenabler.utils.UpdateManager.InstallCallback() {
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
        android.view.View view = getLayoutInflater().inflate(R.layout.bottom_sheet_about, null);

        view.findViewById(R.id.btnPrimaryWeb).setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://beyman.dev"));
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
                getString(R.string.feature_6)
            };

            for (String feature : features) {
                android.view.View itemView = getLayoutInflater().inflate(R.layout.item_feature, featuresContainer, false);
                android.widget.TextView textView = itemView.findViewById(R.id.feature_text);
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

        FloatingActionButton fabMainToggle = findViewById(R.id.fabMainToggle);
        View btnUndo = findViewById(R.id.btnUndo);
        View btnRedo = findViewById(R.id.btnRedo);
        FloatingActionButton btnApplyChanges = findViewById(R.id.btnApplyChanges);

        if (isFabExpanded) {
            fabMainToggle.animate().rotation(135f).setDuration(250).start();

            btnUndo.setVisibility(View.VISIBLE);
            btnRedo.setVisibility(View.VISIBLE);
            btnApplyChanges.setVisibility(View.VISIBLE);

            btnUndo.setScaleX(0f); btnUndo.setScaleY(0f);
            btnRedo.setScaleX(0f); btnRedo.setScaleY(0f);
            btnApplyChanges.setScaleX(0f); btnApplyChanges.setScaleY(0f);

            btnUndo.animate().scaleX(1f).scaleY(1f).setDuration(250).start();
            btnRedo.animate().scaleX(1f).scaleY(1f).setDuration(250).setStartDelay(50).start();
            btnApplyChanges.animate().scaleX(1f).scaleY(1f).setDuration(250).setStartDelay(100).start();
        } else {
            fabMainToggle.animate().rotation(0f).setDuration(250).start();

            btnUndo.animate().scaleX(0f).scaleY(0f).setDuration(250).setStartDelay(100).start();
            btnRedo.animate().scaleX(0f).scaleY(0f).setDuration(250).setStartDelay(50).start();
            btnApplyChanges.animate().scaleX(0f).scaleY(0f).setDuration(250).setStartDelay(0).withEndAction(() -> {
                if (!isFabExpanded) {
                    btnUndo.setVisibility(View.GONE);
                    btnRedo.setVisibility(View.GONE);
                    btnApplyChanges.setVisibility(View.GONE);
                }
            }).start();
        }
    }

    private void vibrate(View v, VibrateType type) {
        int feedback;
        if (type == VibrateType.CLOCK_TICK) {
            feedback = android.view.HapticFeedbackConstants.CLOCK_TICK;
        } else {
            feedback = android.view.HapticFeedbackConstants.VIRTUAL_KEY;
        }
        v.performHapticFeedback(feedback);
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

    private void setSliderValueSafe(com.google.android.material.slider.Slider slider, float raw) {
        float clamped = Math.max(slider.getValueFrom(), Math.min(slider.getValueTo(), raw));
        float step = slider.getStepSize();
        if (step > 0f) {
            clamped = slider.getValueFrom() + Math.round((clamped - slider.getValueFrom()) / step) * step;
            clamped = Math.max(slider.getValueFrom(), Math.min(slider.getValueTo(), clamped));
        }
        slider.setValue(clamped);
    }

    private void setupToggleSwitch(int switchId, String prefKey) {
        MaterialSwitch sw = findViewById(switchId);
        if (sw == null) return;
        sw.setChecked(prefsProtected.getBoolean(prefKey,
                dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean(prefKey)));
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            vibrate(buttonView, VibrateType.CLOCK_TICK);
            if (isRestoringState) return;
            saveStateForUndo();
            refreshAllSettingsState();
            updateCurrentUIState();
            setButtonEnabled(hasPendingChanges());
        });
    }

    private void setupPrefSlider(int sliderId, int labelId, int formatRes, String key) {
        com.google.android.material.slider.Slider slider = findViewById(sliderId);
        TextView label = findViewById(labelId);
        if (slider == null || label == null) return;
        int current = prefsProtected.getInt(key, dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt(key));
        setSliderValueSafe(slider, current);
        label.setText(getString(formatRes, (int) slider.getValue()));
        setupSliderTouchInterception(slider);
        slider.addOnChangeListener((s, value, fromUser) -> {
            label.setText(getString(formatRes, (int) value));
            if (fromUser) vibrate(s, VibrateType.CLOCK_TICK);
        });
        slider.addOnSliderTouchListener(new com.google.android.material.slider.Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@androidx.annotation.NonNull com.google.android.material.slider.Slider s) {
                saveStateForUndo();
            }

            @Override
            public void onStopTrackingTouch(@androidx.annotation.NonNull com.google.android.material.slider.Slider s) {
                vibrate(s, VibrateType.CLOCK_TICK);
                updateCurrentUIState();
                setButtonEnabled(hasPendingChanges());
            }
        });
    }

    private int resolveThemeDefaultColor(int resDark, int resLight, int alpha) {
        boolean dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        try {
            int c = getColor(dark ? resDark : resLight);
            return ((alpha & 0xFF) << 24) | (c & 0x00FFFFFF);
        } catch (Throwable ignored) {
            return (alpha << 24) | 0x6750A4;
        }
    }

    private void updateAllColorPreviews() {
        boolean dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        updateColorSwatchPreview(R.id.bubble_backdrop_custom_color_value,
                R.id.bubble_backdrop_custom_color_swatch,
                dev.beyman.pixeltaskbarenabler.utils.ThemeColorRoles.resolveArgb(
                        this, pendingBackdropColorRole, dark, pendingCustomBackdropColor));
        updateColorSwatchPreview(R.id.all_apps_custom_color_value,
                R.id.all_apps_custom_color_swatch,
                dev.beyman.pixeltaskbarenabler.utils.ThemeColorRoles.resolveArgb(
                        this, pendingAllAppsColorRole, dark, pendingCustomAllAppsColor));
        updateColorSwatchPreview(R.id.all_apps_custom_text_color_value,
                R.id.all_apps_custom_text_color_swatch,
                dev.beyman.pixeltaskbarenabler.utils.ThemeColorRoles.resolveArgb(
                        this, pendingAllAppsTextColorRole, dark, pendingCustomAllAppsTextColor));
    }

    private void updateColorSwatchPreview(int valueViewId, int swatchViewId, int argb) {
        TextView valueView = findViewById(valueViewId);
        int a255 = (argb >>> 24) & 0xFF;
        if (valueView != null) {
            if (a255 >= 255) {
                valueView.setText(String.format("#%06X", argb & 0x00FFFFFF));
            } else {
                int pct = Math.round(a255 * 100f / 255f);
                valueView.setText(String.format("#%06X \u00B7 %d%%", argb & 0x00FFFFFF, pct));
            }
        }
        View swatch = findViewById(swatchViewId);
        if (swatch != null) {
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            bg.setColor(0xFF000000 | (argb & 0x00FFFFFF));
            bg.setStroke((int) android.util.TypedValue.applyDimension(
                    android.util.TypedValue.COMPLEX_UNIT_DIP, 1.5f, getResources().getDisplayMetrics()), 0x40888888);
            swatch.setBackground(bg);
        }
    }

    private void setSwitchCardEnabled(int cardId, int switchId, boolean enabled) {
        com.google.android.material.card.MaterialCardView card = findViewById(cardId);
        if (card != null) {
            card.setAlpha(enabled ? 1.0f : 0.5f);
            card.setEnabled(enabled);
        }
        MaterialSwitch sw = findViewById(switchId);
        if (sw != null) sw.setEnabled(enabled);
    }

    private void setSliderCardEnabled(int cardId, int sliderId, boolean enabled) {
        com.google.android.material.card.MaterialCardView card = findViewById(cardId);
        if (card != null) {
            card.setAlpha(enabled ? 1.0f : 0.5f);
            card.setEnabled(enabled);
        }
        com.google.android.material.slider.Slider slider = findViewById(sliderId);
        if (slider != null) slider.setEnabled(enabled);
    }

    private void setClickableCardEnabled(int cardId, boolean enabled) {
        com.google.android.material.card.MaterialCardView card = findViewById(cardId);
        if (card == null) return;
        card.setEnabled(enabled);
        card.setClickable(enabled);
        card.setAlpha(enabled ? 1.0f : 0.5f);
    }

    private void setButtonEnabled(boolean enabled) {
        // MARK: UPDATE BUTTON SAVE STYLES
        btnApplyChanges.setEnabled(enabled);

        int background = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOutlineVariant);
        int color = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOutline);

        if (enabled) {
            background = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorPrimaryFixed);
            color = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOnPrimaryFixed);
        }

        btnApplyChanges.setBackgroundTintList(ColorStateList.valueOf(background));
        btnApplyChanges.setImageTintList(ColorStateList.valueOf(color));

        if(isFabExpanded == enabled) return;
        toggleFabGroup(enabled);
    }

    private void updateUndoRedoButtons() {
        if (btnUndo == null || btnRedo == null) return;

        int btnUndoBackground = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOutlineVariant);
        int btnUndoColor = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOutline);

        int btnRedoBackground = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOutlineVariant);
        int btnRedoColor = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOutline);

        if(!undoStack.isEmpty()) {
            btnUndoBackground = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorSecondary);
            btnUndoColor = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOnSecondary);
        }

        if(!redoStack.isEmpty()) {
            btnRedoBackground = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorTertiary);
            btnRedoColor = MaterialColors.getColor(btnApplyChanges, com.google.android.material.R.attr.colorOnTertiary);
        }

        btnUndo.setEnabled(!undoStack.isEmpty());
        btnRedo.setEnabled(!redoStack.isEmpty());

        btnUndo.setBackgroundTintList(ColorStateList.valueOf(btnUndoBackground));
        btnUndo.setImageTintList(ColorStateList.valueOf(btnUndoColor));
        btnRedo.setBackgroundTintList(ColorStateList.valueOf(btnRedoBackground));
        btnRedo.setImageTintList(ColorStateList.valueOf(btnRedoColor));
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void setupSliderTouchInterception(com.google.android.material.slider.Slider slider) {
        slider.setOnTouchListener(new android.view.View.OnTouchListener() {
            private float startX;
            private float startY;
            private int touchSlop = android.view.ViewConfiguration.get(slider.getContext()).getScaledTouchSlop();
            private boolean isDragging = false;

            @Override
            public boolean onTouch(android.view.View v, android.view.MotionEvent event) {
                if (!v.isEnabled()) return false;
                
                int action = event.getActionMasked();
                switch (action) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        startX = event.getX();
                        startY = event.getY();
                        isDragging = false;
                        return true; // Consume down to prevent instant snap

                    case android.view.MotionEvent.ACTION_MOVE:
                        if (!isDragging) {
                            float dx = Math.abs(event.getX() - startX);
                            float dy = Math.abs(event.getY() - startY);
                            
                            if (dx > touchSlop && dx > dy) {
                                // It's a horizontal drag
                                isDragging = true;
                                v.getParent().requestDisallowInterceptTouchEvent(true);
                                
                                // Synthesize ACTION_DOWN for the slider
                                android.view.MotionEvent downEvent = android.view.MotionEvent.obtain(event);
                                downEvent.setAction(android.view.MotionEvent.ACTION_DOWN);
                                v.onTouchEvent(downEvent);
                                downEvent.recycle();
                            }
                        }
                        
                        if (isDragging) {
                            v.onTouchEvent(event);
                        }
                        return true;

                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL:
                        if (isDragging) {
                            v.onTouchEvent(event);
                            v.getParent().requestDisallowInterceptTouchEvent(false);
                        } else if (action == android.view.MotionEvent.ACTION_UP) {
                            // It was a click!
                            android.view.MotionEvent downEvent = android.view.MotionEvent.obtain(event);
                            downEvent.setAction(android.view.MotionEvent.ACTION_DOWN);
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
}
