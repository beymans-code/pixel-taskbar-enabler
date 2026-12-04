package dev.beyman.pixeltaskbarenabler.ui;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.view.ViewCompat;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.appbar.CollapsingToolbarLayout;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;
import com.google.android.material.transition.MaterialSharedAxis;

import dev.beyman.pixeltaskbarenabler.MainActivity;
import dev.beyman.pixeltaskbarenabler.PixelTaskbarEnabler;
import dev.beyman.pixeltaskbarenabler.R;
import dev.beyman.pixeltaskbarenabler.utils.DefaultSettings;
import dev.beyman.pixeltaskbarenabler.utils.ThemeColorRoles;

/**
 * Detail sub-page displaying the grouped settings for a single {@link SettingsCategory}.
 */
public class CategorySettingsFragment extends Fragment {

    private static final String ARG_CATEGORY = "category";

    private SettingsCategory category;
    private SettingsViewModel viewModel;
    private boolean isBinding = false;

    private final SettingsViewModel.Listener settingsListener = (draft, hasPendingChanges, canUndo, canRedo) -> {
        View root = getView();
        if (root != null) {
            renderState(root, draft);
        }
    };

    @NonNull
    public static CategorySettingsFragment newInstance(@NonNull SettingsCategory category) {
        CategorySettingsFragment fragment = new CategorySettingsFragment();
        Bundle args = new Bundle();
        args.putString(ARG_CATEGORY, category.name());
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String name = getArguments() != null ? getArguments().getString(ARG_CATEGORY) : null;
        category = name != null ? SettingsCategory.valueOf(name) : SettingsCategory.TASKBAR;
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_category_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        MainActivity activity = (MainActivity) requireActivity();
        viewModel = new ViewModelProvider(activity).get(SettingsViewModel.class);

        CollapsingToolbarLayout collapsingToolbar = view.findViewById(R.id.category_collapsing_toolbar);
        if (collapsingToolbar != null) {
            collapsingToolbar.setTitle(getString(category.titleRes));
            Typeface bebasFont = ResourcesCompat.getFont(requireContext(), R.font.bebas_neue_regular);
            if (bebasFont != null) {
                collapsingToolbar.setExpandedTitleTypeface(bebasFont);
                collapsingToolbar.setCollapsedTitleTypeface(bebasFont);
            }
        }

        MaterialToolbar toolbar = view.findViewById(R.id.category_toolbar);
        if (toolbar != null) {
            toolbar.setNavigationOnClickListener(v -> {
                UiHelpers.vibrate(v, MainActivity.VibrateType.VIRTUAL_KEY);
                requireActivity().getOnBackPressedDispatcher().onBackPressed();
            });
        }

        FrameLayout contentContainer = view.findViewById(R.id.category_content_container);
        if (contentContainer != null) {
            getLayoutInflater().inflate(category.contentLayoutRes, contentContainer, true);
        }

        MaterialButton btnEnableQuick = view.findViewById(R.id.btn_enable_module_quick);
        if (btnEnableQuick != null) {
            btnEnableQuick.setOnClickListener(v -> {
                UiHelpers.vibrate(v, MainActivity.VibrateType.VIRTUAL_KEY);
                viewModel.updateDraft(viewModel.getDraft().toBuilder().taskBarMode("1").build());
            });
        }

        switch (category) {
            case TASKBAR:
                setupTaskbarControls(view);
                break;
            case RECENTS:
                setupRecentsControls(view);
                break;
            case BUBBLES:
                setupBubblesControls(view);
                break;
            case BUBBLE_LAUNCHER:
                setupBubbleLauncherControls(view);
                break;
        }

        NestedScrollView scrollView = view.findViewById(R.id.category_scroll_view);
        UiHelpers.attachScrollEdgeHaptics(scrollView);
        UiHelpers.applyBottomNavBarInsets(scrollView);
        ViewCompat.requestApplyInsets(view);

        renderState(view, viewModel.getDraft());
        setupPredictiveBack(view);
    }

    @Override
    public void onStart() {
        super.onStart();
        viewModel.addListener(settingsListener);
    }

    @Override
    public void onResume() {
        super.onResume();
        View root = getView();
        if (root != null && viewModel != null
                && (category == SettingsCategory.BUBBLES || category == SettingsCategory.BUBBLE_LAUNCHER)) {
            updateColorPreviews(root, viewModel.getDraft());
        }
    }

    @Override
    public void onStop() {
        viewModel.removeListener(settingsListener);
        super.onStop();
    }

    // =========================================================================
    // MARK: CATEGORY SETUP
    // =========================================================================

    private void setupTaskbarControls(@NonNull View root) {
        View cardAllAppsPos = root.findViewById(R.id.card_taskbar_all_apps_left);
        if (cardAllAppsPos != null) {
            cardAllAppsPos.setOnClickListener(v -> {
                if (!v.isEnabled()) return;
                UiHelpers.vibrate(v, MainActivity.VibrateType.VIRTUAL_KEY);
                showIconPositionBottomSheet(
                        R.string.taskbar_all_apps_left,
                        viewModel.getDraft().taskbarAllAppsLeft,
                        isLeft -> viewModel.updateDraft(viewModel.getDraft().toBuilder()
                                .taskbarAllAppsLeft(isLeft)
                                .build()));
            });
        }
        setupSlider(root, R.id.taskbar_icon_count_slider, R.id.taskbar_icon_count_label,
                R.string.taskbar_icon_count_label_format,
                (builder, value) -> builder.taskbarIconCount(value));
        setupSlider(root, R.id.taskbar_scale_slider, R.id.taskbar_scale_label,
                R.string.taskbar_scale_label_format,
                (builder, value) -> builder.taskbarScale(value));
    }

    private void setupRecentsControls(@NonNull View root) {
        setupSwitch(root, R.id.card_mobile_recents, R.id.mobile_recents_switch,
                (builder, checked) -> builder.mobileRecents(checked));
        setupSwitch(root, R.id.card_hide_mobile_recents_actions, R.id.hide_mobile_recents_actions_switch,
                (builder, checked) -> builder.hideMobileRecentsActions(checked));
        setupSlider(root, R.id.mobile_header_scale_slider, R.id.mobile_header_scale_label,
                R.string.mobile_header_scale_label_format,
                (builder, value) -> builder.mobileHeaderScale(value));
        setupSlider(root, R.id.grid_header_scale_slider, R.id.grid_header_scale_label,
                R.string.grid_header_scale_label_format,
                (builder, value) -> builder.gridHeaderScale(value));
    }

    private void setupBubblesControls(@NonNull View root) {
        setupSwitch(root, R.id.card_reverse_bubble, R.id.reverse_bubble_switch,
                (builder, checked) -> builder.reverseBubble(checked));

        View cardDismissPosition = root.findViewById(R.id.card_dismiss_position);
        if (cardDismissPosition != null) {
            cardDismissPosition.setOnClickListener(v -> {
                if (!v.isEnabled()) return;
                UiHelpers.vibrate(v, MainActivity.VibrateType.VIRTUAL_KEY);
                showDismissPositionBottomSheet();
            });
        }

        setupSlider(root, R.id.bubble_backdrop_opacity_slider, R.id.bubble_backdrop_opacity_label,
                R.string.bubble_backdrop_opacity_label_format,
                (builder, value) -> builder.backdropOpacity(value));
        setupSwitch(root, R.id.card_bubble_backdrop_blur, R.id.bubble_backdrop_blur_switch,
                (builder, checked) -> builder.backdropBlur(checked));
        setupSlider(root, R.id.bubble_backdrop_blur_radius_slider, R.id.bubble_backdrop_blur_radius_label,
                R.string.bubble_backdrop_blur_radius_label_format,
                (builder, value) -> builder.backdropBlurRadius(value));

        setupSwitch(root, R.id.card_bubble_backdrop_custom_color_enabled,
                R.id.bubble_backdrop_custom_color_switch,
                (builder, checked) -> builder.customBackdropColorEnabled(checked));

        View cardCustomColor = root.findViewById(R.id.card_bubble_backdrop_custom_color);
        if (cardCustomColor != null) {
            cardCustomColor.setOnClickListener(v -> {
                if (!v.isEnabled()) return;
                UiHelpers.vibrate(v, MainActivity.VibrateType.VIRTUAL_KEY);
                MainActivity activity = (MainActivity) requireActivity();
                SettingsState draft = viewModel.getDraft();
                ColorPickerDialog.show(
                        activity,
                        activity.getPrefsNormal(),
                        getString(R.string.bubble_backdrop_custom_color_picker_title),
                        draft.customBackdropColor,
                        draft.customBackdropColorRole,
                        UiHelpers.resolveThemeDefaultColor(
                                activity, android.R.color.system_accent1_200, android.R.color.system_accent1_800, 0xFF),
                        ThemeColorRoles.ROLE_BACKDROP_ACCENT,
                        (picked, pickedRole) -> {
                            String nextRole = pickedRole != null ? pickedRole : "";
                            SettingsState current = viewModel.getDraft();
                            if (picked != current.customBackdropColor
                                    || !nextRole.equals(current.customBackdropColorRole)) {
                                viewModel.updateDraft(current.toBuilder()
                                        .customBackdropColor(picked)
                                        .customBackdropColorRole(nextRole)
                                        .build());
                            }
                        });
            });
        }
    }

    private void setupBubbleLauncherControls(@NonNull View root) {
        setupSwitch(root, R.id.card_overflow_all_apps, R.id.overflow_all_apps_switch,
                (builder, checked) -> builder.overflowAllApps(checked));
        View cardBubblePos = root.findViewById(R.id.card_bubble_overflow_left);
        if (cardBubblePos != null) {
            cardBubblePos.setOnClickListener(v -> {
                if (!v.isEnabled()) return;
                UiHelpers.vibrate(v, MainActivity.VibrateType.VIRTUAL_KEY);
                showIconPositionBottomSheet(
                        R.string.bubble_overflow_left,
                        viewModel.getDraft().bubbleOverflowLeft,
                        isLeft -> viewModel.updateDraft(viewModel.getDraft().toBuilder()
                                .bubbleOverflowLeft(isLeft)
                                .build()));
            });
        }
        setupSlider(root, R.id.all_apps_blur_radius_slider, R.id.all_apps_blur_radius_label,
                R.string.all_apps_blur_radius_label_format,
                (builder, value) -> builder.allAppsBlurRadius(value));

        setupSwitch(root, R.id.card_all_apps_custom_color_enabled, R.id.all_apps_custom_color_switch,
                (builder, checked) -> builder.customAllAppsColorEnabled(checked));

        View cardAllAppsColor = root.findViewById(R.id.card_all_apps_custom_color);
        if (cardAllAppsColor != null) {
            cardAllAppsColor.setOnClickListener(v -> {
                if (!v.isEnabled()) return;
                UiHelpers.vibrate(v, MainActivity.VibrateType.VIRTUAL_KEY);
                MainActivity activity = (MainActivity) requireActivity();
                SettingsState draft = viewModel.getDraft();
                ColorPickerDialog.show(
                        activity,
                        activity.getPrefsNormal(),
                        getString(R.string.all_apps_custom_color_picker_title),
                        draft.customAllAppsColor,
                        draft.customAllAppsColorRole,
                        UiHelpers.resolveThemeDefaultColor(
                                activity, android.R.color.system_accent1_800, android.R.color.system_primary_dark, 0xA6),
                        ThemeColorRoles.ROLE_PRIMARY_SURFACE,
                        (picked, pickedRole) -> {
                            String nextRole = pickedRole != null ? pickedRole : "";
                            SettingsState current = viewModel.getDraft();
                            if (picked != current.customAllAppsColor
                                    || !nextRole.equals(current.customAllAppsColorRole)) {
                                viewModel.updateDraft(current.toBuilder()
                                        .customAllAppsColor(picked)
                                        .customAllAppsColorRole(nextRole)
                                        .build());
                            }
                        });
            });
        }

        setupSwitch(root, R.id.card_all_apps_custom_text_color_enabled,
                R.id.all_apps_custom_text_color_switch,
                (builder, checked) -> builder.customAllAppsTextColorEnabled(checked));

        View cardAllAppsTextColor = root.findViewById(R.id.card_all_apps_custom_text_color);
        if (cardAllAppsTextColor != null) {
            cardAllAppsTextColor.setOnClickListener(v -> {
                if (!v.isEnabled()) return;
                UiHelpers.vibrate(v, MainActivity.VibrateType.VIRTUAL_KEY);
                MainActivity activity = (MainActivity) requireActivity();
                SettingsState draft = viewModel.getDraft();
                ColorPickerDialog.show(
                        activity,
                        activity.getPrefsNormal(),
                        getString(R.string.all_apps_custom_text_color_picker_title),
                        draft.customAllAppsTextColor,
                        draft.customAllAppsTextColorRole,
                        UiHelpers.resolveThemeDefaultColor(
                                activity, android.R.color.system_on_surface_dark, android.R.color.system_on_surface_light, 0xFF),
                        ThemeColorRoles.ROLE_ON_SURFACE,
                        (picked, pickedRole) -> {
                            String nextRole = pickedRole != null ? pickedRole : "";
                            SettingsState current = viewModel.getDraft();
                            if (picked != current.customAllAppsTextColor
                                    || !nextRole.equals(current.customAllAppsTextColorRole)) {
                                viewModel.updateDraft(current.toBuilder()
                                        .customAllAppsTextColor(picked)
                                        .customAllAppsTextColorRole(nextRole)
                                        .build());
                            }
                        });
            });
        }
    }

    // =========================================================================
    // MARK: CONTROL BINDING & STATE RENDERING
    // =========================================================================

    private interface SwitchUpdater {
        void apply(@NonNull SettingsState.Builder builder, boolean checked);
    }

    private interface SliderUpdater {
        void apply(@NonNull SettingsState.Builder builder, int value);
    }

    private void setupSwitch(@NonNull View root, int cardId, int switchId, @NonNull SwitchUpdater updater) {
        UiHelpers.bindSwitchCardTap(root, cardId, switchId);
        MaterialSwitch sw = root.findViewById(switchId);
        if (sw == null) return;
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBinding) return;
            UiHelpers.vibrate(buttonView, MainActivity.VibrateType.CLOCK_TICK);
            SettingsState.Builder builder = viewModel.getDraft().toBuilder();
            updater.apply(builder, isChecked);
            viewModel.updateDraft(builder.build());
        });
    }

    private void setupSlider(
            @NonNull View root,
            int sliderId,
            int labelId,
            int labelFormatRes,
            @NonNull SliderUpdater updater) {
        Slider slider = root.findViewById(sliderId);
        TextView label = root.findViewById(labelId);
        if (slider == null || label == null) return;

        UiHelpers.setupSliderTouchInterception(slider);
        final SettingsState[] preDragState = new SettingsState[1];

        slider.addOnChangeListener((s, value, fromUser) -> {
            label.setText(getString(labelFormatRes, (int) value));
            if (fromUser) {
                UiHelpers.vibrate(s, MainActivity.VibrateType.CLOCK_TICK);
            }
        });

        slider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@NonNull Slider s) {
                preDragState[0] = viewModel.getDraft();
            }

            @Override
            public void onStopTrackingTouch(@NonNull Slider s) {
                UiHelpers.vibrate(s, MainActivity.VibrateType.CLOCK_TICK);
                SettingsState base = preDragState[0] != null ? preDragState[0] : viewModel.getDraft();
                SettingsState.Builder builder = base.toBuilder();
                updater.apply(builder, (int) s.getValue());
                viewModel.commitSliderDraft(base, builder.build());
                preDragState[0] = null;
            }
        });
    }

    private void renderState(@NonNull View root, @NonNull SettingsState state) {
        isBinding = true;

        boolean moduleEnabled = state.isModuleEnabled();
        boolean envReady = PixelTaskbarEnabler.get().isEnvironmentReady();
        View banner = root.findViewById(R.id.card_module_disabled_banner);
        if (banner != null) {
            banner.setVisibility(moduleEnabled ? View.GONE : View.VISIBLE);
        }
        View quickEnableBtn = root.findViewById(R.id.btn_enable_module_quick);
        if (quickEnableBtn != null) {
            quickEnableBtn.setVisibility(envReady ? View.VISIBLE : View.GONE);
        }

        switch (category) {
            case TASKBAR:
                TextView taskbarPosDesc = root.findViewById(R.id.tv_taskbar_all_apps_position_desc);
                if (taskbarPosDesc != null) {
                    taskbarPosDesc.setText(state.taskbarAllAppsLeft ? R.string.icon_position_left : R.string.icon_position_right);
                }
                setSliderState(root, R.id.taskbar_icon_count_slider, R.id.taskbar_icon_count_label,
                        R.string.taskbar_icon_count_label_format, state.taskbarIconCount);
                setSliderState(root, R.id.taskbar_scale_slider, R.id.taskbar_scale_label,
                        R.string.taskbar_scale_label_format, state.taskbarScale);
                UiHelpers.setClickableCardEnabled(root, R.id.card_taskbar_all_apps_left, moduleEnabled);
                UiHelpers.setSliderCardEnabled(root, R.id.card_taskbar_icon_count, R.id.taskbar_icon_count_slider, moduleEnabled);
                UiHelpers.setSliderCardEnabled(root, R.id.card_taskbar_scale, R.id.taskbar_scale_slider, moduleEnabled);
                break;

            case RECENTS:
                setSwitchState(root, R.id.mobile_recents_switch, state.mobileRecents);
                setSwitchState(root, R.id.hide_mobile_recents_actions_switch, state.hideMobileRecentsActions);
                setSliderState(root, R.id.mobile_header_scale_slider, R.id.mobile_header_scale_label,
                        R.string.mobile_header_scale_label_format, state.mobileHeaderScale);
                setSliderState(root, R.id.grid_header_scale_slider, R.id.grid_header_scale_label,
                        R.string.grid_header_scale_label_format, state.gridHeaderScale);
                UiHelpers.setSwitchCardEnabled(root, R.id.card_mobile_recents, R.id.mobile_recents_switch, moduleEnabled);
                UiHelpers.setSwitchCardEnabled(root, R.id.card_hide_mobile_recents_actions,
                        R.id.hide_mobile_recents_actions_switch, moduleEnabled && state.mobileRecents);
                UiHelpers.setSliderCardEnabled(root, R.id.card_mobile_header_scale, R.id.mobile_header_scale_slider,
                        moduleEnabled && state.mobileRecents);
                UiHelpers.setSliderCardEnabled(root, R.id.card_grid_header_scale, R.id.grid_header_scale_slider,
                        moduleEnabled && !state.mobileRecents);
                break;

            case BUBBLES:
                setSwitchState(root, R.id.reverse_bubble_switch, state.reverseBubble);
                TextView dismissDesc = root.findViewById(R.id.tv_dismiss_position_desc);
                if (dismissDesc != null) {
                    dismissDesc.setText(UiHelpers.getDismissPositionLabel(requireContext(), state.dismissPosition));
                }
                setSliderState(root, R.id.bubble_backdrop_opacity_slider, R.id.bubble_backdrop_opacity_label,
                        R.string.bubble_backdrop_opacity_label_format, state.backdropOpacity);
                setSwitchState(root, R.id.bubble_backdrop_blur_switch, state.backdropBlur);
                setSliderState(root, R.id.bubble_backdrop_blur_radius_slider, R.id.bubble_backdrop_blur_radius_label,
                        R.string.bubble_backdrop_blur_radius_label_format, state.backdropBlurRadius);
                setSwitchState(root, R.id.bubble_backdrop_custom_color_switch, state.customBackdropColorEnabled);
                updateColorPreviews(root, state);

                UiHelpers.setSwitchCardEnabled(root, R.id.card_reverse_bubble, R.id.reverse_bubble_switch, moduleEnabled);
                UiHelpers.setClickableCardEnabled(root, R.id.card_dismiss_position, moduleEnabled && state.reverseBubble);
                UiHelpers.setSliderCardEnabled(root, R.id.card_bubble_backdrop_opacity, R.id.bubble_backdrop_opacity_slider, moduleEnabled);
                UiHelpers.setSwitchCardEnabled(root, R.id.card_bubble_backdrop_blur, R.id.bubble_backdrop_blur_switch, moduleEnabled);
                UiHelpers.setSliderCardEnabled(root, R.id.card_bubble_backdrop_blur_radius, R.id.bubble_backdrop_blur_radius_slider,
                        moduleEnabled && state.backdropBlur);
                UiHelpers.setSwitchCardEnabled(root, R.id.card_bubble_backdrop_custom_color_enabled,
                        R.id.bubble_backdrop_custom_color_switch, moduleEnabled);
                UiHelpers.setClickableCardEnabled(root, R.id.card_bubble_backdrop_custom_color,
                        moduleEnabled && state.customBackdropColorEnabled);
                break;

            case BUBBLE_LAUNCHER:
                setSwitchState(root, R.id.overflow_all_apps_switch, state.overflowAllApps);
                TextView bubblePosDesc = root.findViewById(R.id.tv_bubble_overflow_position_desc);
                if (bubblePosDesc != null) {
                    bubblePosDesc.setText(state.bubbleOverflowLeft ? R.string.icon_position_left : R.string.icon_position_right);
                }
                setSliderState(root, R.id.all_apps_blur_radius_slider, R.id.all_apps_blur_radius_label,
                        R.string.all_apps_blur_radius_label_format, state.allAppsBlurRadius);
                setSwitchState(root, R.id.all_apps_custom_color_switch, state.customAllAppsColorEnabled);
                setSwitchState(root, R.id.all_apps_custom_text_color_switch, state.customAllAppsTextColorEnabled);
                updateColorPreviews(root, state);

                boolean launcherActive = moduleEnabled && state.overflowAllApps;
                UiHelpers.setSwitchCardEnabled(root, R.id.card_overflow_all_apps, R.id.overflow_all_apps_switch, moduleEnabled);
                UiHelpers.setClickableCardEnabled(root, R.id.card_bubble_overflow_left, moduleEnabled);
                UiHelpers.setSliderCardEnabled(root, R.id.card_all_apps_blur_radius, R.id.all_apps_blur_radius_slider, launcherActive);
                UiHelpers.setSwitchCardEnabled(root, R.id.card_all_apps_custom_color_enabled, R.id.all_apps_custom_color_switch, launcherActive);
                UiHelpers.setClickableCardEnabled(root, R.id.card_all_apps_custom_color,
                        launcherActive && state.customAllAppsColorEnabled);
                UiHelpers.setSwitchCardEnabled(root, R.id.card_all_apps_custom_text_color_enabled,
                        R.id.all_apps_custom_text_color_switch, launcherActive);
                UiHelpers.setClickableCardEnabled(root, R.id.card_all_apps_custom_text_color,
                        launcherActive && state.customAllAppsTextColorEnabled);
                break;
        }

        isBinding = false;
    }

    private void setSwitchState(@NonNull View root, int switchId, boolean checked) {
        MaterialSwitch sw = root.findViewById(switchId);
        if (sw != null && sw.isChecked() != checked) {
            sw.setChecked(checked);
        }
    }

    private void setSliderState(@NonNull View root, int sliderId, int labelId, int formatRes, int val) {
        Slider slider = root.findViewById(sliderId);
        if (slider != null) {
            UiHelpers.setSliderValueSafe(slider, val);
        }
        TextView label = root.findViewById(labelId);
        if (label != null && slider != null) {
            label.setText(getString(formatRes, (int) slider.getValue()));
        }
    }

    private void updateColorPreviews(@NonNull View root, @NonNull SettingsState state) {
        boolean dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;

        if (category == SettingsCategory.BUBBLES) {
            UiHelpers.updateColorSwatchPreview(
                    root,
                    R.id.bubble_backdrop_custom_color_value,
                    R.id.bubble_backdrop_custom_color_swatch,
                    ThemeColorRoles.resolveArgb(
                            requireContext(), state.customBackdropColorRole, dark, state.customBackdropColor));
        } else if (category == SettingsCategory.BUBBLE_LAUNCHER) {
            UiHelpers.updateColorSwatchPreview(
                    root,
                    R.id.all_apps_custom_color_value,
                    R.id.all_apps_custom_color_swatch,
                    ThemeColorRoles.resolveArgb(
                            requireContext(), state.customAllAppsColorRole, dark, state.customAllAppsColor));
            UiHelpers.updateColorSwatchPreview(
                    root,
                    R.id.all_apps_custom_text_color_value,
                    R.id.all_apps_custom_text_color_swatch,
                    ThemeColorRoles.resolveArgb(
                            requireContext(), state.customAllAppsTextColorRole, dark, state.customAllAppsTextColor));
        }
    }

    private void showDismissPositionBottomSheet() {
        View sheetView = getLayoutInflater().inflate(R.layout.bottom_sheet_dismiss_position, null);
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        dialog.setContentView(sheetView);

        String currentPos = viewModel.getDraft().dismissPosition;
        RadioGroup radioGroup = sheetView.findViewById(R.id.radio_group_dismiss_position);
        if (radioGroup != null) {
            if ("TOP_MIDDLE".equals(currentPos)) radioGroup.check(R.id.radio_dismiss_top);
            else if ("LEFT_MIDDLE".equals(currentPos)) radioGroup.check(R.id.radio_dismiss_left);
            else if ("RIGHT_MIDDLE".equals(currentPos)) radioGroup.check(R.id.radio_dismiss_right);
            else if ("BOTTOM_MIDDLE".equals(currentPos)) radioGroup.check(R.id.radio_dismiss_bottom);
            else radioGroup.check(R.id.radio_dismiss_center);

            radioGroup.setOnCheckedChangeListener((group, checkedId) -> {
                String next;
                if (checkedId == R.id.radio_dismiss_top) next = "TOP_MIDDLE";
                else if (checkedId == R.id.radio_dismiss_left) next = "LEFT_MIDDLE";
                else if (checkedId == R.id.radio_dismiss_right) next = "RIGHT_MIDDLE";
                else if (checkedId == R.id.radio_dismiss_bottom) next = "BOTTOM_MIDDLE";
                else next = DefaultSettings.getString("dismiss_position");

                SettingsState current = viewModel.getDraft();
                if (!next.equals(current.dismissPosition)) {
                    viewModel.updateDraft(current.toBuilder().dismissPosition(next).build());
                }
                dialog.dismiss();
            });
        }
        dialog.show();
    }

    private void showIconPositionBottomSheet(int titleRes, boolean currentIsLeft, @NonNull java.util.function.Consumer<Boolean> onSelect) {
        View sheetView = getLayoutInflater().inflate(R.layout.bottom_sheet_icon_position, null);
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        dialog.setContentView(sheetView);

        TextView titleView = sheetView.findViewById(R.id.icon_position_title);
        if (titleView != null) {
            titleView.setText(titleRes);
        }

        RadioGroup radioGroup = sheetView.findViewById(R.id.radio_group_icon_position);
        if (radioGroup != null) {
            radioGroup.check(currentIsLeft ? R.id.radio_position_left : R.id.radio_position_right);
            radioGroup.setOnCheckedChangeListener((group, checkedId) -> {
                boolean nextIsLeft = checkedId == R.id.radio_position_left;
                if (nextIsLeft != currentIsLeft) {
                    onSelect.accept(nextIsLeft);
                }
                dialog.dismiss();
            });
        }
        dialog.show();
    }

    private void setupPredictiveBack(@NonNull View root) {
        final float maxCornerPx = 28f * getResources().getDisplayMetrics().density;
        final float[] cornerRadius = {0f};
        root.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerRadius[0]);
            }
        });

        requireActivity().getOnBackPressedDispatcher().addCallback(
                getViewLifecycleOwner(),
                new androidx.activity.OnBackPressedCallback(true) {
                    private float startTouchY = 0f;
                    private int lastEdge = androidx.activity.BackEventCompat.EDGE_LEFT;
                    private boolean gestureActive = false;

                    private View findHomeView() {
                        Fragment home = getParentFragmentManager().findFragmentByTag("home");
                        return home != null ? home.getView() : null;
                    }

                    @Override
                    public void handleOnBackStarted(@NonNull androidx.activity.BackEventCompat backEvent) {
                        gestureActive = true;
                        startTouchY = backEvent.getTouchY();
                        lastEdge = backEvent.getSwipeEdge();
                        root.setClipToOutline(true);
                        root.setElevation(16f * getResources().getDisplayMetrics().density);
                        View homeView = findHomeView();
                        if (homeView != null) {
                            homeView.setVisibility(View.VISIBLE);
                            homeView.setAlpha(0.55f);
                            homeView.setScaleX(0.95f);
                            homeView.setScaleY(0.95f);
                        }
                    }

                    @Override
                    public void handleOnBackProgressed(@NonNull androidx.activity.BackEventCompat backEvent) {
                        float p = backEvent.getProgress();
                        lastEdge = backEvent.getSwipeEdge();
                        float scale = 1f - 0.10f * p;
                        float shiftX = (lastEdge == androidx.activity.BackEventCompat.EDGE_LEFT ? 1f : -1f)
                                * root.getWidth() * 0.14f * p;
                        float shiftY = (backEvent.getTouchY() - startTouchY) * 0.10f;
                        cornerRadius[0] = maxCornerPx * Math.min(1f, p * 3f);
                        root.invalidateOutline();
                        root.setScaleX(scale);
                        root.setScaleY(scale);
                        root.setTranslationX(shiftX);
                        root.setTranslationY(shiftY);

                        View homeView = findHomeView();
                        if (homeView != null) {
                            homeView.setAlpha(0.55f + 0.45f * p);
                            float homeScale = 0.95f + 0.05f * p;
                            homeView.setScaleX(homeScale);
                            homeView.setScaleY(homeScale);
                        }
                    }

                    @Override
                    public void handleOnBackCancelled() {
                        gestureActive = false;
                        root.animate()
                                .scaleX(1f)
                                .scaleY(1f)
                                .translationX(0f)
                                .translationY(0f)
                                .setDuration(180)
                                .withEndAction(() -> {
                                    cornerRadius[0] = 0f;
                                    root.setClipToOutline(false);
                                    root.setElevation(0f);
                                    View homeView = findHomeView();
                                    if (homeView != null) {
                                        homeView.setAlpha(1f);
                                        homeView.setScaleX(1f);
                                        homeView.setScaleY(1f);
                                        homeView.setVisibility(View.GONE);
                                    }
                                })
                                .start();
                    }

                    @Override
                    public void handleOnBackPressed() {
                        setEnabled(false);
                        View homeView = findHomeView();
                        if (homeView != null) {
                            homeView.setVisibility(View.VISIBLE);
                            homeView.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start();
                        }
                        if (!gestureActive) {
                            cornerRadius[0] = maxCornerPx * 0.5f;
                            root.setClipToOutline(true);
                            root.invalidateOutline();
                        }
                        float targetX = (lastEdge == androidx.activity.BackEventCompat.EDGE_LEFT ? 1f : -1f)
                                * root.getWidth() * 0.28f;
                        root.animate()
                                .alpha(0f)
                                .scaleX(0.86f)
                                .scaleY(0.86f)
                                .translationX(targetX)
                                .setDuration(180)
                                .withEndAction(() -> {
                                    if (isAdded()) {
                                        getParentFragmentManager().popBackStack();
                                    }
                                })
                                .start();
                    }
                });
    }
}
