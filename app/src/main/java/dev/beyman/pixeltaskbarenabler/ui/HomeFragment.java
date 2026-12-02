package dev.beyman.pixeltaskbarenabler.ui;

import android.content.res.ColorStateList;
import android.graphics.Paint;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import com.topjohnwu.superuser.Shell;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.beyman.pixeltaskbarenabler.MainActivity;
import dev.beyman.pixeltaskbarenabler.PixelTaskbarEnabler;
import dev.beyman.pixeltaskbarenabler.R;
import dev.beyman.pixeltaskbarenabler.utils.AvatarLoader;
import dev.beyman.pixeltaskbarenabler.utils.ManagerLauncher;
import dev.beyman.pixeltaskbarenabler.utils.UpdateManager;
import dev.beyman.pixeltaskbarenabler.utils.WhatsNewSheet;

/**
 * Top-level home screen displaying the master module switch and base setting categories.
 */
public class HomeFragment extends Fragment {

    private SettingsViewModel viewModel;
    private View cardEnableModule;
    private View cardWarningRoot;
    private View cardWarningXposed;
    private ImageView posterBgView;
    private TextView actionWarningRoot;
    private TextView actionWarningXposed;
    private boolean isRootReady = false;
    private boolean isXposedReady = false;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService rootCheckExecutor = Executors.newSingleThreadExecutor();
    private final Runnable xposedListener = this::updateXposedBanner;
    private final Runnable xposedGraceCheck = this::updateXposedBanner;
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

        cardEnableModule = view.findViewById(R.id.card_enable_module);
        taskbarSwitch = view.findViewById(R.id.taskbar_switch);
        taskbarSubtitle = view.findViewById(R.id.tv_category_taskbar_subtitle);
        recentsSubtitle = view.findViewById(R.id.tv_category_recents_subtitle);
        bubbleLauncherSubtitle = view.findViewById(R.id.tv_category_bubble_launcher_subtitle);

        UiHelpers.bindSwitchCardTap(view, R.id.card_enable_module, R.id.taskbar_switch);
        if (taskbarSwitch != null) {
            taskbarSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isBinding || !isRootReady || !isXposedReady) return;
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
        setupPosterScrollScrub(scrollView, view);
        ViewCompat.requestApplyInsets(view);

        UpdateManager.Release cachedRelease = viewModel.getCachedWhatsNewRelease();
        if (cachedRelease != null) {
            bindWhatsNew(cachedRelease);
        }

        setupWarningBanners(view);
        setupPosterAnimation(view);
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
        PixelTaskbarEnabler.get().addXposedStateListener(xposedListener);
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshStatusBanners();
        setPosterShapesRunning(true);
    }

    @Override
    public void onPause() {
        setPosterShapesRunning(false);
        super.onPause();
    }

    @Override
    public void onStop() {
        PixelTaskbarEnabler.get().removeXposedStateListener(xposedListener);
        mainHandler.removeCallbacks(xposedGraceCheck);
        viewModel.removeListener(settingsListener);
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        setPosterShapesRunning(false);
        posterBgView = null;
        cardEnableModule = null;
        cardWarningRoot = null;
        cardWarningXposed = null;
        actionWarningRoot = null;
        actionWarningXposed = null;
        super.onDestroyView();
    }

    private void setupPosterAnimation(@NonNull View root) {
        posterBgView = root.findViewById(R.id.poster_bg);
        ImageView posterFg = root.findViewById(R.id.poster_fg);
        View posterPhone = root.findViewById(R.id.poster_phone);
        View posterGrid = root.findViewById(R.id.poster_grid);

        android.view.animation.Interpolator easing =
                new androidx.interpolator.view.animation.FastOutSlowInInterpolator();
        float dp = getResources().getDisplayMetrics().density;

        if (posterPhone != null) {
            posterPhone.setAlpha(0f);
            posterPhone.setTranslationX(48f * dp);
            posterPhone.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .setStartDelay(90)
                    .setDuration(460)
                    .setInterpolator(easing)
                    .start();
        }
        if (posterGrid != null) {
            posterGrid.setAlpha(0f);
            posterGrid.setTranslationX(-48f * dp);
            posterGrid.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .setStartDelay(410)
                    .setDuration(460)
                    .setInterpolator(easing)
                    .start();
        }
        if (posterFg != null && posterFg.getDrawable() instanceof Animatable) {
            ((Animatable) posterFg.getDrawable()).start();
        }
    }

    private void setupPosterScrollScrub(@Nullable NestedScrollView scrollView, @NonNull View root) {
        if (scrollView == null) return;
        View posterCard = root.findViewById(R.id.card_home_poster);
        View posterBg = root.findViewById(R.id.poster_bg);
        View posterPhone = root.findViewById(R.id.poster_phone);
        View posterGrid = root.findViewById(R.id.poster_grid);
        View posterFg = root.findViewById(R.id.poster_fg);
        if (posterCard == null) return;

        float dp = getResources().getDisplayMetrics().density;
        scrollView.setOnScrollChangeListener((NestedScrollView v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) -> {
            int h = posterCard.getHeight();
            if (h <= 0) return;
            float p = Math.max(0f, Math.min(1f, (float) scrollY / (h * 0.78f)));

            // Reverse order of entrance as user scrolls down (4 -> 3 -> 2 -> 1), and forward as user scrolls up
            float pGrid = Math.max(0f, Math.min(1f, p * 1.45f));
            float pFg = Math.max(0f, Math.min(1f, (p - 0.12f) * 1.45f));
            float pPhone = Math.max(0f, Math.min(1f, (p - 0.22f) * 1.45f));

            if (posterGrid != null) {
                posterGrid.setTranslationX(-56f * dp * pGrid);
                posterGrid.setAlpha(1f - pGrid);
            }
            if (posterFg != null) {
                posterFg.setTranslationY(-28f * dp * pFg);
                posterFg.setAlpha(1f - pFg);
            }
            if (posterPhone != null) {
                posterPhone.setTranslationX(56f * dp * pPhone);
                posterPhone.setAlpha(1f - pPhone);
            }
            if (posterBg != null) {
                float bgScale = 1f - (0.04f * p);
                posterBg.setScaleX(bgScale);
                posterBg.setScaleY(bgScale);
                posterBg.setAlpha(1f - (0.85f * p));
            }
        });
    }

    private void setPosterShapesRunning(boolean running) {
        if (posterBgView == null) return;
        Drawable d = posterBgView.getDrawable();
        if (d instanceof Animatable) {
            Animatable anim = (Animatable) d;
            if (running && !anim.isRunning()) {
                anim.start();
            } else if (!running && anim.isRunning()) {
                anim.stop();
            }
        }
    }

    private void setupWarningBanners(@NonNull View root) {
        cardWarningRoot = root.findViewById(R.id.card_warning_root);
        actionWarningRoot = root.findViewById(R.id.action_warning_root);
        cardWarningXposed = root.findViewById(R.id.card_warning_xposed);
        actionWarningXposed = root.findViewById(R.id.action_warning_xposed);

        bindWarningAction(cardWarningRoot, actionWarningRoot,
                ManagerLauncher.findRootManager(requireContext()));
        bindWarningAction(cardWarningXposed, actionWarningXposed,
                ManagerLauncher.findXposedManager(requireContext()));
    }

    private void bindWarningAction(
            @Nullable View card,
            @Nullable TextView actionView,
            @Nullable ManagerLauncher.ManagerTarget target) {
        if (card == null || actionView == null) return;
        actionView.setPaintFlags(actionView.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        if (target != null) {
            actionView.setText(getString(R.string.warning_open_manager, target.displayName));
        } else {
            actionView.setText(R.string.warning_open_generic);
        }
        View.OnClickListener clickListener = v -> {
            UiHelpers.vibrate(v, MainActivity.VibrateType.VIRTUAL_KEY);
            ManagerLauncher.launchOrNotify(requireContext(), target);
        };
        card.setOnClickListener(clickListener);
        actionView.setOnClickListener(clickListener);
    }

    private void refreshStatusBanners() {
        rootCheckExecutor.execute(() -> {
            Shell cached = Shell.getCachedShell();
            boolean hasRoot;
            if (cached != null && cached.isRoot()) {
                hasRoot = true;
            } else if (cached != null) {
                try (Shell probe = Shell.Builder.create().build()) {
                    hasRoot = probe.isRoot();
                } catch (Throwable ignored) {
                    hasRoot = false;
                }
            } else {
                hasRoot = Shell.getShell().isRoot();
            }
            boolean rootGranted = hasRoot;
            PixelTaskbarEnabler.get().setRootAccessGranted(rootGranted);
            mainHandler.post(() -> {
                isRootReady = rootGranted;
                if (cardWarningRoot != null) {
                    cardWarningRoot.setVisibility(rootGranted ? View.GONE : View.VISIBLE);
                }
                updateEnableModuleAvailability();
            });
        });

        mainHandler.removeCallbacks(xposedGraceCheck);
        if (PixelTaskbarEnabler.get().isXposedActive()) {
            updateXposedBanner();
        } else {
            isXposedReady = false;
            updateEnableModuleAvailability();
            // Brief grace window so XposedService can finish binding without flashing the banner
            mainHandler.postDelayed(xposedGraceCheck, 450);
        }
    }

    private void updateXposedBanner() {
        isXposedReady = PixelTaskbarEnabler.get().isXposedActive();
        if (cardWarningXposed != null) {
            cardWarningXposed.setVisibility(isXposedReady ? View.GONE : View.VISIBLE);
        }
        updateEnableModuleAvailability();
    }

    private void updateEnableModuleAvailability() {
        boolean ready = isRootReady && isXposedReady;
        if (cardEnableModule != null) {
            cardEnableModule.setEnabled(ready);
            cardEnableModule.setClickable(ready);
            cardEnableModule.setAlpha(ready ? 1.0f : 0.5f);
        }
        if (taskbarSwitch != null) {
            taskbarSwitch.setEnabled(ready);
        }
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
