package dev.beyman.pixeltaskbarenabler.ui;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.transition.MaterialSharedAxis;

import dev.beyman.pixeltaskbarenabler.MainActivity;
import dev.beyman.pixeltaskbarenabler.R;
import dev.beyman.pixeltaskbarenabler.utils.AvatarLoader;
import dev.beyman.pixeltaskbarenabler.utils.UpdateManager;
import dev.beyman.pixeltaskbarenabler.utils.WhatsNewSheet;

/**
 * Top-level home screen displaying the master module switch and base setting categories.
 */
public class HomeFragment extends Fragment {

    private SettingsViewModel viewModel;
    private boolean isBinding = false;

    private MaterialSwitch taskbarSwitch;
    private TextView taskbarSubtitle;
    private TextView recentsSubtitle;
    private TextView bubbleLauncherSubtitle;

    private final SettingsViewModel.Listener settingsListener = (draft, hasPendingChanges, canUndo, canRedo) -> {
        if (getView() != null) {
            renderState(draft);
        }
    };

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        MainActivity activity = (MainActivity) requireActivity();
        viewModel = new ViewModelProvider(activity).get(SettingsViewModel.class);

        AppBarLayout appBarLayout = view.findViewById(R.id.app_bar_layout);
        LinearLayout headerTitle = view.findViewById(R.id.header_title);
        if (appBarLayout != null && headerTitle != null) {
            appBarLayout.addOnOffsetChangedListener((appBar, verticalOffset) -> {
                int totalRange = appBar.getTotalScrollRange();
                if (totalRange <= 0) return;
                float percentage = Math.abs((float) verticalOffset / totalRange);
                float scale = 1.0f - (percentage * 0.3f);
                headerTitle.setScaleX(scale);
                headerTitle.setScaleY(scale);
                headerTitle.setTranslationY(verticalOffset >> 1);
                headerTitle.setPivotX(0f);
                headerTitle.setPivotY(headerTitle.getHeight() / 2f);
            });
        }

        updateHeaderIcon(view, activity.getCurrentIconIndex());

        View btnHeaderMenu = view.findViewById(R.id.btnHeaderMenu);
        if (btnHeaderMenu != null) {
            btnHeaderMenu.setOnClickListener(activity::showHeaderActionsMenu);
        }

        taskbarSwitch = view.findViewById(R.id.taskbar_switch);
        taskbarSubtitle = view.findViewById(R.id.tv_category_taskbar_subtitle);
        recentsSubtitle = view.findViewById(R.id.tv_category_recents_subtitle);
        bubbleLauncherSubtitle = view.findViewById(R.id.tv_category_bubble_launcher_subtitle);

        UiHelpers.bindSwitchCardTap(view, R.id.card_enable_module, R.id.taskbar_switch);
        if (taskbarSwitch != null) {
            taskbarSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isBinding) return;
                UiHelpers.vibrate(buttonView, MainActivity.VibrateType.CLOCK_TICK);
                viewModel.updateDraft(
                        viewModel.getDraft().toBuilder()
                                .taskBarMode(isChecked ? "1" : "0")
                                .build()
                );
            });
        }

        wireCategoryCard(view, R.id.card_category_taskbar, SettingsCategory.TASKBAR);
        wireCategoryCard(view, R.id.card_category_recents, SettingsCategory.RECENTS);
        wireCategoryCard(view, R.id.card_category_bubbles, SettingsCategory.BUBBLES);
        wireCategoryCard(view, R.id.card_category_bubble_launcher, SettingsCategory.BUBBLE_LAUNCHER);

        NestedScrollView scrollView = view.findViewById(R.id.home_scroll_view);
        UiHelpers.attachScrollEdgeHaptics(scrollView);
        UiHelpers.applyBottomNavBarInsets(scrollView);
        ViewCompat.requestApplyInsets(view);

        UpdateManager.Release cachedRelease = viewModel.getCachedWhatsNewRelease();
        if (cachedRelease != null) {
            bindWhatsNew(cachedRelease);
        }

        renderState(viewModel.getDraft());
    }

    @Override
    public void onViewStateRestored(@Nullable Bundle savedInstanceState) {
        super.onViewStateRestored(savedInstanceState);
        View view = getView();
        if (view == null) return;
        NestedScrollView scrollView = view.findViewById(R.id.home_scroll_view);
        AppBarLayout appBarLayout = view.findViewById(R.id.app_bar_layout);
        if (scrollView != null && appBarLayout != null) {
            scrollView.post(() -> {
                if (scrollView.getScrollY() > 0) {
                    appBarLayout.setExpanded(false, false);
                }
            });
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        viewModel.addListener(settingsListener);
    }

    @Override
    public void onStop() {
        viewModel.removeListener(settingsListener);
        super.onStop();
    }

    private void wireCategoryCard(@NonNull View root, int cardId, @NonNull SettingsCategory category) {
        View card = root.findViewById(cardId);
        if (card == null) return;
        card.setOnClickListener(v -> {
            UiHelpers.vibrate(v, MainActivity.VibrateType.VIRTUAL_KEY);
            ((MainActivity) requireActivity()).openCategory(category);
        });
    }

    private void updateHeaderIcon(@NonNull View root, int iconIndex) {
        ImageView headerIcon = root.findViewById(R.id.header_app_icon);
        if (headerIcon == null) return;
        if (iconIndex == 1) {
            headerIcon.setImageResource(R.drawable.ic_launcher_foreground_themed);
            headerIcon.setImageTintList(null);
        } else if (iconIndex == 2) {
            headerIcon.setImageResource(R.drawable.ic_launcher_monochrome);
            headerIcon.setImageTintList(ColorStateList.valueOf(
                    MaterialColors.getColor(headerIcon, com.google.android.material.R.attr.colorOnSurface)));
        } else {
            headerIcon.setImageResource(R.drawable.ic_launcher_foreground);
            headerIcon.setImageTintList(null);
        }
    }

    private void renderState(@NonNull SettingsState state) {
        isBinding = true;
        if (taskbarSwitch != null && taskbarSwitch.isChecked() != state.isModuleEnabled()) {
            taskbarSwitch.setChecked(state.isModuleEnabled());
        }
        isBinding = false;

        if (taskbarSubtitle != null) {
            taskbarSubtitle.setText(getString(
                    R.string.category_taskbar_subtitle,
                    state.taskbarIconCount,
                    state.taskbarScale));
        }

        if (recentsSubtitle != null) {
            recentsSubtitle.setText(state.mobileRecents
                    ? getString(R.string.category_recents_subtitle_mobile, state.mobileHeaderScale)
                    : getString(R.string.category_recents_subtitle_grid, state.gridHeaderScale));
        }

        if (bubbleLauncherSubtitle != null) {
            bubbleLauncherSubtitle.setText(state.overflowAllApps
                    ? getString(R.string.category_bubble_launcher_subtitle_on, state.allAppsBlurRadius)
                    : getString(R.string.category_bubble_launcher_subtitle_off));
        }
    }

    public void bindWhatsNew(@NonNull UpdateManager.Release release) {
        View view = getView();
        if (view == null || !isAdded()) return;
        MainActivity activity = (MainActivity) requireActivity();
        boolean canUpdate = release.isNewerThanInstalled() && release.apkUrl != null;

        TextView versionView = view.findViewById(R.id.whats_new_version);
        TextView subtitle = view.findViewById(R.id.whats_new_subtitle);
        ImageView avatar = view.findViewById(R.id.whats_new_avatar);
        View header = view.findViewById(R.id.whats_new_header);
        View card = view.findViewById(R.id.card_whats_new);
        if (versionView == null || subtitle == null || card == null || header == null) return;

        versionView.setText(getString(R.string.whats_new_version, release.versionName));
        subtitle.setText(canUpdate
                ? getString(R.string.whats_new_update_available)
                : getString(R.string.whats_new_card_subtitle, WhatsNewSheet.PROFILE_USER));
        subtitle.setTextColor(canUpdate
                ? MaterialColors.getColor(subtitle, androidx.appcompat.R.attr.colorPrimary)
                : MaterialColors.getColor(subtitle, com.google.android.material.R.attr.colorOnSurfaceVariant));
        AvatarLoader.load(activity, WhatsNewSheet.PROFILE_AVATAR_URL, avatar);

        card.setOnClickListener(v -> {
            UiHelpers.vibrate(v, MainActivity.VibrateType.VIRTUAL_KEY);
            WhatsNewSheet.show(activity, release, () -> activity.startUpdateFromFragment(release));
        });
        header.setVisibility(View.VISIBLE);
        card.setVisibility(View.VISIBLE);
    }
}
