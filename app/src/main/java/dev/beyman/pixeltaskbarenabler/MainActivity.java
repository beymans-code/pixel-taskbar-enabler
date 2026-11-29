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
        String taskBarMode;
        boolean mobileRecents;
        int taskbarScale;
        int gridHeaderScale;
        int mobileHeaderScale;
        int taskbarIconCount;
        boolean reverseBubble;
        String dismissPosition;

        SettingsState(String taskBarMode, boolean mobileRecents, int taskbarScale, int gridHeaderScale, int mobileHeaderScale, int taskbarIconCount, boolean reverseBubble, String dismissPosition) {
            this.taskBarMode = taskBarMode;
            this.mobileRecents = mobileRecents;
            this.taskbarScale = taskbarScale;
            this.gridHeaderScale = gridHeaderScale;
            this.mobileHeaderScale = mobileHeaderScale;
            this.taskbarIconCount = taskbarIconCount;
            this.reverseBubble = reverseBubble;
            this.dismissPosition = dismissPosition;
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
            
            MaterialSwitch currentTaskbarSwitch = findViewById(R.id.taskbar_switch);
            MaterialSwitch currentMobileRecentsSwitch = findViewById(R.id.mobile_recents_switch);
            com.google.android.material.slider.Slider currentTaskbarScaleSlider = findViewById(R.id.taskbar_scale_slider);
            com.google.android.material.slider.Slider currentGridHeaderScaleSlider = findViewById(R.id.grid_header_scale_slider);
            com.google.android.material.slider.Slider currentMobileHeaderScaleSlider = findViewById(R.id.mobile_header_scale_slider);
            com.google.android.material.slider.Slider currentTaskbarIconCountSlider = findViewById(R.id.taskbar_icon_count_slider);

            String oldTaskBarMode = prefsProtected.getString("taskBarMode", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("taskBarMode"));
            int oldTaskbarScale = prefsProtected.getInt("taskbar_scale", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("taskbar_scale"));
            int oldHeaderScale = prefsProtected.getInt("grid_header_scale", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("grid_header_scale"));
            int oldMobileHeaderScale = prefsProtected.getInt("mobile_header_scale", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("mobile_header_scale"));
            int oldIconCount = prefsProtected.getInt("taskbar_icon_count", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("taskbar_icon_count"));
            boolean oldMobileRecents = prefsProtected.getBoolean("mobile_recents", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("mobile_recents"));
            String oldDismissPosition = prefsProtected.getString("dismiss_position", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("dismiss_position"));
            boolean oldReverseBubble = prefsProtected.getBoolean("enable_reverse_bubble", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("enable_reverse_bubble"));

            String newTaskBarMode = currentTaskbarSwitch.isChecked() ? "1" : "0";
            int newTaskbarScale = (int) currentTaskbarScaleSlider.getValue();
            int newHeaderScale = (int) currentGridHeaderScaleSlider.getValue();
            int newMobileHeaderScale = currentMobileHeaderScaleSlider != null ? (int) currentMobileHeaderScaleSlider.getValue() : 70;
            int newIconCount = (int) currentTaskbarIconCountSlider.getValue();
            boolean newMobileRecents = currentMobileRecentsSwitch.isChecked();
            
            MaterialSwitch reverseBubbleSwitch = findViewById(R.id.reverse_bubble_switch);
            boolean newReverseBubble = reverseBubbleSwitch != null && reverseBubbleSwitch.isChecked();
            String newDismissPosition = pendingDismissPosition;

            SharedPreferences.Editor editorNormal = prefsNormal.edit();
            SharedPreferences.Editor editorProtected = prefsProtected.edit();
            boolean changed = false;

            if (!newTaskBarMode.equals(oldTaskBarMode)) {
                editorNormal.putString("taskBarMode", newTaskBarMode).putBoolean("IsPrefsInitiated", true);
                editorProtected.putString("taskBarMode", newTaskBarMode).putBoolean("IsPrefsInitiated", true);
                logMessage(currentTaskbarSwitch.isChecked() ? R.string.taskbar_enabled : R.string.taskbar_disabled);
                changed = true;
            }

            if (newTaskbarScale != oldTaskbarScale) {
                editorNormal.putInt("taskbar_scale", newTaskbarScale);
                editorProtected.putInt("taskbar_scale", newTaskbarScale);
                logMessage(R.string.taskbar_scale_saved, newTaskbarScale);
                changed = true;
            }

            if (newHeaderScale != oldHeaderScale) {
                editorNormal.putInt("grid_header_scale", newHeaderScale);
                editorProtected.putInt("grid_header_scale", newHeaderScale);
                logMessage(R.string.header_scale_saved, newHeaderScale);
                changed = true;
            }

            if (newMobileHeaderScale != oldMobileHeaderScale) {
                editorNormal.putInt("mobile_header_scale", newMobileHeaderScale);
                editorProtected.putInt("mobile_header_scale", newMobileHeaderScale);
                logMessage(R.string.header_scale_saved, newMobileHeaderScale);
                changed = true;
            }

            if (newIconCount != oldIconCount) {
                editorNormal.putInt("taskbar_icon_count", newIconCount);
                editorProtected.putInt("taskbar_icon_count", newIconCount);
                changed = true;
            }

            if (newMobileRecents != oldMobileRecents) {
                editorNormal.putBoolean("mobile_recents", newMobileRecents);
                editorProtected.putBoolean("mobile_recents", newMobileRecents);
                logMessage(newMobileRecents ? R.string.mobile_recents_enabled : R.string.mobile_recents_disabled);
                changed = true;
            }

            boolean dismissChanged = false;
            
            if (newReverseBubble != oldReverseBubble) {
                editorNormal.putBoolean("enable_reverse_bubble", newReverseBubble);
                editorProtected.putBoolean("enable_reverse_bubble", newReverseBubble);
                changed = true;
                dismissChanged = true;
            }

            MaterialSwitch overflowAllAppsSwitch = findViewById(R.id.overflow_all_apps_switch);
            boolean oldOverflowAllApps = prefsProtected.getBoolean("overflow_all_apps", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("overflow_all_apps"));
            boolean newOverflowAllApps = overflowAllAppsSwitch != null && overflowAllAppsSwitch.isChecked();
            if (newOverflowAllApps != oldOverflowAllApps) {
                editorNormal.putBoolean("overflow_all_apps", newOverflowAllApps);
                editorProtected.putBoolean("overflow_all_apps", newOverflowAllApps);
                changed = true;
                dismissChanged = true;
            }

            if (!newDismissPosition.equals(oldDismissPosition)) {
                editorNormal.putString("dismiss_position", newDismissPosition);
                editorProtected.putString("dismiss_position", newDismissPosition);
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

        // TaskbarActivator reads taskBarMode as String! "1" is ON, "0" is OFF
        String currentMode = prefsProtected.getString("taskBarMode", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("taskBarMode"));
        boolean isEnabled = "1".equals(currentMode);

        MaterialSwitch mobileRecentsSwitch = findViewById(R.id.mobile_recents_switch);

        taskbarSwitch.setChecked(isEnabled);
        mobileRecentsSwitch.setEnabled(isEnabled);

        boolean isMobileRecentsEnabled = prefsProtected.getBoolean("mobile_recents", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("mobile_recents"));
        mobileRecentsSwitch.setChecked(isMobileRecentsEnabled);
        


        MaterialSwitch reverseBubbleSwitch = findViewById(R.id.reverse_bubble_switch);
        com.google.android.material.card.MaterialCardView cardDismissPosition = findViewById(R.id.card_dismiss_position);

        boolean isReverseBubbleEnabled = prefsProtected.getBoolean("enable_reverse_bubble", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("enable_reverse_bubble"));
        if (reverseBubbleSwitch != null) {
            reverseBubbleSwitch.setChecked(isReverseBubbleEnabled);
            if (cardDismissPosition != null) {
                cardDismissPosition.setEnabled(isReverseBubbleEnabled);
                cardDismissPosition.setAlpha(isReverseBubbleEnabled ? 1.0f : 0.5f);
            }
            reverseBubbleSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                vibrate(buttonView, VibrateType.CLOCK_TICK);
                if (isRestoringState) return;
                saveStateForUndo();
                updateSecondaryContainersAlpha(taskbarSwitch.isChecked(), isChecked);
                setButtonEnabled(true);
                updateCurrentUIState();
            });
        }

        MaterialSwitch overflowAllAppsSwitchInit = findViewById(R.id.overflow_all_apps_switch);
        if (overflowAllAppsSwitchInit != null) {
            overflowAllAppsSwitchInit.setChecked(prefsProtected.getBoolean("overflow_all_apps", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("overflow_all_apps")));
            overflowAllAppsSwitchInit.setOnCheckedChangeListener((buttonView, isChecked) -> {
                vibrate(buttonView, VibrateType.CLOCK_TICK);
                if (isRestoringState) return;
                setButtonEnabled(true);
            });
        }

        pendingDismissPosition = prefsProtected.getString("dismiss_position", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("dismiss_position"));
        updateDismissPositionDesc();

        if (cardDismissPosition != null) {
            cardDismissPosition.setOnClickListener(v -> {
                vibrate(v, VibrateType.VIRTUAL_KEY);
                showDismissPositionBottomSheet();
            });
        }

        com.google.android.material.slider.Slider taskbarScaleSlider = findViewById(R.id.taskbar_scale_slider);
        TextView taskbarScaleLabel = findViewById(R.id.taskbar_scale_label);
        int currentTaskbarScale = prefsProtected.getInt("taskbar_scale", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("taskbar_scale"));
        taskbarScaleSlider.setValue(currentTaskbarScale);
        taskbarScaleLabel.setText(getString(R.string.taskbar_scale_label_format, currentTaskbarScale));
        taskbarScaleSlider.setEnabled(isEnabled);

        com.google.android.material.slider.Slider gridHeaderScaleSlider = findViewById(R.id.grid_header_scale_slider);
        TextView gridHeaderScaleLabel = findViewById(R.id.grid_header_scale_label);
        int currentGridHeaderScale = prefsProtected.getInt("grid_header_scale", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("grid_header_scale"));
        gridHeaderScaleSlider.setValue(currentGridHeaderScale);
        gridHeaderScaleLabel.setText(getString(R.string.grid_header_scale_label_format, currentGridHeaderScale));
        
        com.google.android.material.slider.Slider mobileHeaderScaleSlider = findViewById(R.id.mobile_header_scale_slider);
        TextView mobileHeaderScaleLabel = findViewById(R.id.mobile_header_scale_label);
        int currentMobileHeaderScale = prefsProtected.getInt("mobile_header_scale", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("mobile_header_scale"));
        if (mobileHeaderScaleSlider != null) {
            mobileHeaderScaleSlider.setValue(currentMobileHeaderScale);
            mobileHeaderScaleLabel.setText(getString(R.string.mobile_header_scale_label_format, currentMobileHeaderScale));
        }

        com.google.android.material.slider.Slider taskbarIconCountSlider = findViewById(R.id.taskbar_icon_count_slider);
        TextView taskbarIconCountLabel = findViewById(R.id.taskbar_icon_count_label);
        int currentIconCount = prefsProtected.getInt("taskbar_icon_count", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("taskbar_icon_count"));
        taskbarIconCountSlider.setValue(currentIconCount);
        taskbarIconCountLabel.setText(getString(R.string.taskbar_icon_count_label_format, currentIconCount));
        taskbarIconCountSlider.setEnabled(isEnabled);

        setupSliderTouchInterception(taskbarScaleSlider);
        setupSliderTouchInterception(gridHeaderScaleSlider);
        setupSliderTouchInterception(mobileHeaderScaleSlider);
        setupSliderTouchInterception(taskbarIconCountSlider);

        taskbarSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            vibrate(buttonView, VibrateType.CLOCK_TICK);
            if (isRestoringState) return;
            saveStateForUndo();

            mobileRecentsSwitch.setEnabled(isChecked);
            
            if (taskbarScaleSlider != null) taskbarScaleSlider.setEnabled(isChecked);
            
            if (taskbarIconCountSlider != null) taskbarIconCountSlider.setEnabled(isChecked);

            updateSecondaryContainersAlpha(isChecked, reverseBubbleSwitch != null && reverseBubbleSwitch.isChecked());

            String currentVal = prefsProtected.getString("taskBarMode", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("taskBarMode"));
            boolean currentlyEnabled = "1".equals(currentVal);
            if (isChecked != currentlyEnabled) {
                setButtonEnabled(true);
            }
            updateCurrentUIState();
        });

        taskbarScaleSlider.addOnChangeListener((slider, value, fromUser) -> {
            taskbarScaleLabel.setText(getString(R.string.taskbar_scale_label_format, (int) value));
            if (fromUser) vibrate(slider, VibrateType.CLOCK_TICK);
        });

        taskbarScaleSlider.addOnSliderTouchListener(new com.google.android.material.slider.Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@androidx.annotation.NonNull com.google.android.material.slider.Slider slider) {
                saveStateForUndo();
            }

            @Override
            public void onStopTrackingTouch(@androidx.annotation.NonNull com.google.android.material.slider.Slider slider) {
                vibrate(slider, VibrateType.CLOCK_TICK);
                int val = (int) slider.getValue();
                int currentVal = prefsProtected.getInt("taskbar_scale", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("taskbar_scale"));
                if (val != currentVal) {
                    setButtonEnabled(true);
                }
                updateCurrentUIState();
            }
        });

        gridHeaderScaleSlider.addOnChangeListener((slider, value, fromUser) -> {
            gridHeaderScaleLabel.setText(getString(R.string.grid_header_scale_label_format, (int) value));
            if (fromUser) vibrate(slider, VibrateType.CLOCK_TICK);
        });

        gridHeaderScaleSlider.addOnSliderTouchListener(new com.google.android.material.slider.Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@androidx.annotation.NonNull com.google.android.material.slider.Slider slider) {
                saveStateForUndo();
            }

            @Override
            public void onStopTrackingTouch(@androidx.annotation.NonNull com.google.android.material.slider.Slider slider) {
                vibrate(slider, VibrateType.CLOCK_TICK);
                int val = (int) slider.getValue();
                int currentVal = prefsProtected.getInt("grid_header_scale", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("grid_header_scale"));
                if (val != currentVal) {
                    setButtonEnabled(true);
                }
                updateCurrentUIState();
            }
        });

        if (mobileHeaderScaleSlider != null) {
            mobileHeaderScaleSlider.addOnChangeListener((slider, value, fromUser) -> {
                mobileHeaderScaleLabel.setText(getString(R.string.mobile_header_scale_label_format, (int) value));
                if (fromUser) vibrate(slider, VibrateType.CLOCK_TICK);
            });

            mobileHeaderScaleSlider.addOnSliderTouchListener(new com.google.android.material.slider.Slider.OnSliderTouchListener() {
                @Override
                public void onStartTrackingTouch(@androidx.annotation.NonNull com.google.android.material.slider.Slider slider) {
                    saveStateForUndo();
                }

                @Override
                public void onStopTrackingTouch(@androidx.annotation.NonNull com.google.android.material.slider.Slider slider) {
                    vibrate(slider, VibrateType.CLOCK_TICK);
                    int val = (int) slider.getValue();
                    int currentVal = prefsProtected.getInt("mobile_header_scale", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("mobile_header_scale"));
                    if (val != currentVal) {
                        setButtonEnabled(true);
                    }
                    updateCurrentUIState();
                }
            });
        }

        taskbarIconCountSlider.addOnChangeListener((slider, value, fromUser) -> {
            taskbarIconCountLabel.setText(getString(R.string.taskbar_icon_count_label_format, (int) value));
            if (fromUser) vibrate(slider, VibrateType.CLOCK_TICK);
        });

        taskbarIconCountSlider.addOnSliderTouchListener(new com.google.android.material.slider.Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@androidx.annotation.NonNull com.google.android.material.slider.Slider slider) {
                saveStateForUndo();
            }

            @Override
            public void onStopTrackingTouch(@androidx.annotation.NonNull com.google.android.material.slider.Slider slider) {
                vibrate(slider, VibrateType.CLOCK_TICK);
                int val = (int) slider.getValue();
                int currentVal = prefsProtected.getInt("taskbar_icon_count", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("taskbar_icon_count"));
                if (val != currentVal) {
                    setButtonEnabled(true);
                }
                updateCurrentUIState();
            }
        });

        mobileRecentsSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            vibrate(buttonView, VibrateType.CLOCK_TICK);
            if (isRestoringState) return;
            saveStateForUndo();

            updateSecondaryContainersAlpha(taskbarSwitch.isChecked(), reverseBubbleSwitch != null && reverseBubbleSwitch.isChecked());

            boolean currentVal = prefsProtected.getBoolean("mobile_recents", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("mobile_recents"));
            if (isChecked != currentVal) {
                setButtonEnabled(true);
            }
            updateCurrentUIState();
        });

        // Accordeons have been removed in favor of static cards.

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
        updateSecondaryContainersAlpha(isEnabled, isReverseBubbleEnabled);
        currentUIState = getUiState();
    }

    // =========================================================================
    // MARK: STATE MANAGEMENT & UNDO/REDO LOGIC
    // =========================================================================

    private SettingsState currentUIState;

    private SettingsState getUiState() {
        MaterialSwitch taskbarSwitch = findViewById(R.id.taskbar_switch);
        MaterialSwitch mobileRecentsSwitch = findViewById(R.id.mobile_recents_switch);
        com.google.android.material.slider.Slider taskbarScaleSlider = findViewById(R.id.taskbar_scale_slider);
        com.google.android.material.slider.Slider gridHeaderScaleSlider = findViewById(R.id.grid_header_scale_slider);
        com.google.android.material.slider.Slider mobileHeaderScaleSlider = findViewById(R.id.mobile_header_scale_slider);
        com.google.android.material.slider.Slider taskbarIconCountSlider = findViewById(R.id.taskbar_icon_count_slider);
        MaterialSwitch reverseBubbleSwitch = findViewById(R.id.reverse_bubble_switch);

        return new SettingsState(
            taskbarSwitch != null && taskbarSwitch.isChecked() ? "1" : "0",
            mobileRecentsSwitch != null && mobileRecentsSwitch.isChecked(),
            taskbarScaleSlider != null ? (int) taskbarScaleSlider.getValue() : 100,
            gridHeaderScaleSlider != null ? (int) gridHeaderScaleSlider.getValue() : 70,
            mobileHeaderScaleSlider != null ? (int) mobileHeaderScaleSlider.getValue() : 70,
            taskbarIconCountSlider != null ? (int) taskbarIconCountSlider.getValue() : 4,
            reverseBubbleSwitch != null && reverseBubbleSwitch.isChecked(),
            pendingDismissPosition
        );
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

    private void applyState(SettingsState state) {
        isRestoringState = true;

        MaterialSwitch taskbarSwitch = findViewById(R.id.taskbar_switch);
        MaterialSwitch mobileRecentsSwitch = findViewById(R.id.mobile_recents_switch);
        com.google.android.material.slider.Slider taskbarScaleSlider = findViewById(R.id.taskbar_scale_slider);
        com.google.android.material.slider.Slider gridHeaderScaleSlider = findViewById(R.id.grid_header_scale_slider);
        com.google.android.material.slider.Slider mobileHeaderScaleSlider = findViewById(R.id.mobile_header_scale_slider);
        com.google.android.material.slider.Slider taskbarIconCountSlider = findViewById(R.id.taskbar_icon_count_slider);

        boolean isEnabled = "1".equals(state.taskBarMode);
        if (taskbarSwitch != null) taskbarSwitch.setChecked(isEnabled);
        if (mobileRecentsSwitch != null) {
            mobileRecentsSwitch.setChecked(state.mobileRecents);
            mobileRecentsSwitch.setEnabled(isEnabled);
        }

        if (taskbarScaleSlider != null) {
            taskbarScaleSlider.setValue(state.taskbarScale);
            taskbarScaleSlider.setEnabled(isEnabled);
        }

        if (gridHeaderScaleSlider != null) {
            gridHeaderScaleSlider.setValue(state.gridHeaderScale);
        }

        if (mobileHeaderScaleSlider != null) {
            mobileHeaderScaleSlider.setValue(state.mobileHeaderScale);
        }

        if (taskbarIconCountSlider != null) {
            taskbarIconCountSlider.setValue(state.taskbarIconCount);
            taskbarIconCountSlider.setEnabled(isEnabled);
        }

        MaterialSwitch reverseBubbleSwitch = findViewById(R.id.reverse_bubble_switch);
        if (reverseBubbleSwitch != null) {
            reverseBubbleSwitch.setChecked(state.reverseBubble);
        }
        pendingDismissPosition = state.dismissPosition;
        updateDismissPositionDesc();

        updateSecondaryContainersAlpha(isEnabled, state.reverseBubble);

        currentUIState = state;
        isRestoringState = false;

        setButtonEnabled(true);
        updateUndoRedoButtons();
    }

    private void updateSecondaryContainersAlpha(boolean isEnabled, boolean isReverseBubble) {
        float alpha = isEnabled ? 1.0f : 0.5f;

        com.google.android.material.card.MaterialCardView cardTaskbarIconCount = findViewById(R.id.card_taskbar_icon_count);
        if (cardTaskbarIconCount != null) {
            cardTaskbarIconCount.setAlpha(alpha);
            cardTaskbarIconCount.setEnabled(isEnabled);
        }
        com.google.android.material.card.MaterialCardView cardTaskbarScale = findViewById(R.id.card_taskbar_scale);
        if (cardTaskbarScale != null) {
            cardTaskbarScale.setAlpha(alpha);
            cardTaskbarScale.setEnabled(isEnabled);
        }
        com.google.android.material.card.MaterialCardView cardMobileRecents = findViewById(R.id.card_mobile_recents);
        if (cardMobileRecents != null) {
            cardMobileRecents.setAlpha(alpha);
            cardMobileRecents.setEnabled(isEnabled);
        }
        
        MaterialSwitch mobileRecentsSwitch = findViewById(R.id.mobile_recents_switch);
        boolean isMobileRecents = mobileRecentsSwitch != null && mobileRecentsSwitch.isChecked();
        boolean gridHeaderEnabled = isEnabled && !isMobileRecents;
        boolean mobileHeaderEnabled = isEnabled && isMobileRecents;
        
        com.google.android.material.card.MaterialCardView cardGridHeaderScale = findViewById(R.id.card_grid_header_scale);
        if (cardGridHeaderScale != null) {
            cardGridHeaderScale.setAlpha(gridHeaderEnabled ? 1.0f : 0.5f);
            cardGridHeaderScale.setEnabled(gridHeaderEnabled);
        }
        com.google.android.material.slider.Slider gridHeaderScaleSlider = findViewById(R.id.grid_header_scale_slider);
        if (gridHeaderScaleSlider != null) {
            gridHeaderScaleSlider.setEnabled(gridHeaderEnabled);
        }

        com.google.android.material.card.MaterialCardView cardMobileHeaderScale = findViewById(R.id.card_mobile_header_scale);
        if (cardMobileHeaderScale != null) {
            cardMobileHeaderScale.setAlpha(mobileHeaderEnabled ? 1.0f : 0.5f);
            cardMobileHeaderScale.setEnabled(mobileHeaderEnabled);
        }
        com.google.android.material.slider.Slider mobileHeaderScaleSlider = findViewById(R.id.mobile_header_scale_slider);
        if (mobileHeaderScaleSlider != null) {
            mobileHeaderScaleSlider.setEnabled(mobileHeaderEnabled);
        }
        com.google.android.material.card.MaterialCardView cardReverseBubble = findViewById(R.id.card_reverse_bubble);
        if (cardReverseBubble != null) {
            cardReverseBubble.setAlpha(alpha);
            cardReverseBubble.setEnabled(isEnabled);
        }
        
        com.google.android.material.card.MaterialCardView cardOverflowAllApps = findViewById(R.id.card_overflow_all_apps);
        if (cardOverflowAllApps != null) {
            cardOverflowAllApps.setAlpha(alpha);
            cardOverflowAllApps.setEnabled(isEnabled);
            MaterialSwitch overflowSwitch = findViewById(R.id.overflow_all_apps_switch);
            if (overflowSwitch != null) overflowSwitch.setEnabled(isEnabled);
        }

        com.google.android.material.card.MaterialCardView cardDismissPosition = findViewById(R.id.card_dismiss_position);
        if (cardDismissPosition != null) {
            boolean dismissEnabled = isEnabled && isReverseBubble;
            cardDismissPosition.setEnabled(dismissEnabled);
            cardDismissPosition.setAlpha(dismissEnabled ? 1.0f : 0.5f);
        }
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
                if (checkedId == R.id.radio_dismiss_top) pendingDismissPosition = "TOP_MIDDLE";
                else if (checkedId == R.id.radio_dismiss_left) pendingDismissPosition = "LEFT_MIDDLE";
                else if (checkedId == R.id.radio_dismiss_right) pendingDismissPosition = "RIGHT_MIDDLE";
                else if (checkedId == R.id.radio_dismiss_bottom) pendingDismissPosition = "BOTTOM_MIDDLE";
                else pendingDismissPosition = dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("dismiss_position");
                
                updateDismissPositionDesc();
                setButtonEnabled(true);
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
