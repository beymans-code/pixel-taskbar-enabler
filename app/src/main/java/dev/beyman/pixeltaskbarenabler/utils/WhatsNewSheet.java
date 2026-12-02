package dev.beyman.pixeltaskbarenabler.utils;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.progressindicator.CircularProgressIndicator;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import dev.beyman.pixeltaskbarenabler.R;

/**
 * Bottom sheet with the latest GitHub release notes and a timeline of the repository's commits.
 * Everything is read from GitHub every time the sheet opens, and older commits are loaded page by
 * page while scrolling.
 */
public final class WhatsNewSheet {
    public static final String PROFILE_USER = "beymans-code";
    /** Stable avatar address: it always serves the current profile picture (see AvatarLoader). */
    public static final String PROFILE_AVATAR_URL = "https://avatars.githubusercontent.com/u/38570795?s=64&v=4";
    private static final String REPO_OWNER_URL = "https://github.com/" + PROFILE_USER;
    private static final String REPO_URL = REPO_OWNER_URL + "/pixel-taskbar-enabler";

    private WhatsNewSheet() {
    }

    /** The profile avatar at a different pixel size. */
    public static String profileAvatar(int sizePx) {
        return PROFILE_AVATAR_URL.replace("s=64", "s=" + sizePx);
    }

    /** What has been drawn so far, so pages can be appended to the same timeline. */
    private static final class Timeline {
        final Activity activity;
        final LinearLayout container;
        final LayoutInflater inflater;
        final DateTimeFormatter monthFormat;
        final DateTimeFormatter dateFormat;
        final ZoneId zone = ZoneId.systemDefault();
        final int currentYear = java.time.Year.now().getValue();
        final int primary;

        int nextPage = 1;
        boolean loading = false;
        boolean hasMore = true;
        CircularProgressIndicator footer;

        YearMonth month;
        int monthCount;
        final Set<String> monthPeople = new HashSet<>();
        TextView monthSummary;
        View lastLine;

        Timeline(Activity activity, LinearLayout container) {
            this.activity = activity;
            this.container = container;
            this.inflater = LayoutInflater.from(activity);
            Locale locale = Locale.getDefault();
            this.monthFormat = DateTimeFormatter.ofPattern("LLLL", locale);
            this.dateFormat = DateTimeFormatter.ofPattern("d MMM h:mm a", locale);
            this.primary = MaterialColors.getColor(container, androidx.appcompat.R.attr.colorPrimary);
        }

        void updateSummary() {
            monthSummary.setText(activity.getString(R.string.whats_new_month_summary,
                    activity.getResources().getQuantityString(R.plurals.whats_new_commits, monthCount, monthCount),
                    activity.getResources().getQuantityString(R.plurals.whats_new_people, monthPeople.size(), monthPeople.size())));
        }

        void append(List<UpdateManager.Commit> commits) {
            for (UpdateManager.Commit commit : commits) {
                YearMonth commitMonth = YearMonth.from(Instant.ofEpochMilli(commit.timeMillis).atZone(zone));
                boolean firstOfMonth = !commitMonth.equals(month);
                if (firstOfMonth) {
                    // A new month starts its own header; the same month continues across pages
                    month = commitMonth;
                    monthCount = 0;
                    monthPeople.clear();
                    View header = inflater.inflate(R.layout.item_commit_month, container, false);
                    String name = monthFormat.format(commitMonth.atDay(1));
                    if (commitMonth.getYear() != currentYear) name += " " + commitMonth.getYear();
                    ((TextView) header.findViewById(R.id.month_name)).setText(name);
                    monthSummary = header.findViewById(R.id.month_summary);
                    addBeforeFooter(header);
                }
                monthCount++;
                monthPeople.add(commit.authorLogin);
                updateSummary();

                View item = inflater.inflate(R.layout.item_commit, container, false);
                bindCommit(item, commit, firstOfMonth);
                // Only the newest item hides its rail line; the previous one links to it
                if (lastLine != null) lastLine.setVisibility(View.VISIBLE);
                lastLine = item.findViewById(R.id.commit_line);
                lastLine.setVisibility(View.GONE);
                addBeforeFooter(item);
            }
        }

        private void addBeforeFooter(View view) {
            int index = footer != null && footer.getParent() == container ? container.indexOfChild(footer) : -1;
            container.addView(view, index);
        }

        private void bindCommit(View item, UpdateManager.Commit commit, boolean filledDot) {
            ((TextView) item.findViewById(R.id.commit_title)).setText(commit.title);

            TextView hash = item.findViewById(R.id.commit_hash);
            hash.setText(commit.sha.substring(0, Math.min(7, commit.sha.length())));
            android.graphics.Typeface spaceMono = androidx.core.content.res.ResourcesCompat.getFont(
                    activity, R.font.spacemono_bold);
            if (spaceMono != null) hash.setTypeface(spaceMono);
            if (!commit.htmlUrl.isEmpty()) hash.setOnClickListener(v -> open(activity, commit.htmlUrl));

            TextView pr = item.findViewById(R.id.commit_pr);
            if (commit.pullRequest > 0) {
                pr.setVisibility(View.VISIBLE);
                pr.setText("#" + commit.pullRequest);
                if (spaceMono != null) pr.setTypeface(spaceMono);
                pr.setOnClickListener(v -> open(activity, REPO_URL + "/pull/" + commit.pullRequest));
            }

            // The first commit of each month gets the filled dot, like a timeline
            ((ImageView) item.findViewById(R.id.commit_dot)).setImageResource(
                    filledDot ? R.drawable.timeline_dot_filled : R.drawable.timeline_dot);

            String avatar = commit.avatarUrl != null ? commit.avatarUrl : PROFILE_AVATAR_URL;
            avatar += avatar.contains("?") ? "&s=64" : "?s=64";
            AvatarLoader.load(activity, avatar, item.findViewById(R.id.commit_avatar));

            SpannableStringBuilder meta = new SpannableStringBuilder(commit.authorLogin);
            if (!commit.authorLogin.isEmpty()) {
                // Each author name leads to that author's GitHub profile
                meta.setSpan(new ClickableSpan() {
                    @Override
                    public void onClick(View widget) {
                        open(activity, "https://github.com/" + commit.authorLogin);
                    }

                    @Override
                    public void updateDrawState(TextPaint ds) {
                        ds.setColor(primary);
                        ds.setUnderlineText(false);
                    }
                }, 0, meta.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (commit.timeMillis > 0) {
                meta.append("  ·  ").append(dateFormat.format(Instant.ofEpochMilli(commit.timeMillis).atZone(zone)));
            }
            TextView metaView = item.findViewById(R.id.commit_meta);
            metaView.setText(meta);
            dev.beyman.pixeltaskbarenabler.ui.UiHelpers.applySpaceMonoToLinks(metaView);
            metaView.setMovementMethod(LinkMovementMethod.getInstance());
        }

        void showFooter(boolean visible) {
            if (visible) {
                if (footer == null) {
                    footer = new CircularProgressIndicator(activity);
                    int size = (int) (32 * activity.getResources().getDisplayMetrics().density);
                    footer.setIndicatorSize(size);
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    params.gravity = android.view.Gravity.CENTER_HORIZONTAL;
                    params.topMargin = size / 2;
                    footer.setLayoutParams(params);
                    footer.setIndeterminate(true);
                }
                if (footer.getParent() == null) container.addView(footer);
            } else if (footer != null && footer.getParent() != null) {
                ((ViewGroup) footer.getParent()).removeView(footer);
            }
        }
    }

    public static void show(Activity activity, UpdateManager.Release release, Runnable onUpdate) {
        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        View view = LayoutInflater.from(activity).inflate(R.layout.bottom_sheet_whats_new, null);

        int screenHeight = activity.getWindowManager().getCurrentWindowMetrics().getBounds().height();
        int peekHeight = Math.round(screenHeight * 0.70f);
        view.setMinimumHeight(peekHeight);

        AvatarLoader.load(activity, profileAvatar(160), view.findViewById(R.id.whats_new_sheet_avatar));
        ((TextView) view.findViewById(R.id.whats_new_sheet_user)).setText(PROFILE_USER);
        // The username and the avatar lead to the GitHub profile
        View.OnClickListener openProfile = v -> open(activity, REPO_OWNER_URL);
        view.findViewById(R.id.whats_new_sheet_user).setOnClickListener(openProfile);
        view.findViewById(R.id.whats_new_sheet_avatar).setOnClickListener(openProfile);

        // Release notes: what the app already knows right away, refreshed from GitHub on open
        bindRelease(activity, dialog, view, release, onUpdate);
        UpdateManager.fetchLatest(new UpdateManager.LatestCallback() {
            @Override
            public void onLatest(UpdateManager.Release latest) {
                if (dialog.isShowing()) bindRelease(activity, dialog, view, latest, onUpdate);
            }

            @Override
            public void onError(Exception error) {
                // Keep what is already shown
            }
        });

        // Commit timeline, straight from the repository, one page at a time while scrolling
        CircularProgressIndicator spinner = view.findViewById(R.id.whats_new_sheet_spinner);
        TextView status = view.findViewById(R.id.whats_new_sheet_status);
        LinearLayout commitsContainer = view.findViewById(R.id.whats_new_sheet_commits);
        Timeline timeline = new Timeline(activity, commitsContainer);
        loadNextPage(timeline, status, spinner);

        NestedScrollView scroll = (NestedScrollView) view;
        scroll.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener) (v, scrollX, scrollY, oldX, oldY) -> {
            View content = scroll.getChildAt(0);
            int remaining = content.getHeight() - (scrollY + scroll.getHeight());
            if (remaining < scroll.getHeight() / 2) loadNextPage(timeline, status, spinner);
        });

        dialog.setContentView(view);
        dialog.setOnShowListener(d -> {
            FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                sheet.setMinimumHeight(peekHeight);
            }
            BottomSheetBehavior<?> behavior = dialog.getBehavior();
            behavior.setFitToContents(true);
            behavior.setSkipCollapsed(false);
            behavior.setPeekHeight(peekHeight, false);
            behavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
        });
        dialog.show();
    }

    private static void loadNextPage(Timeline timeline, TextView status, CircularProgressIndicator spinner) {
        if (timeline.loading || !timeline.hasMore) return;
        timeline.loading = true;
        boolean firstPage = timeline.nextPage == 1;
        if (!firstPage) timeline.showFooter(true);

        UpdateManager.fetchCommits(timeline.nextPage, new UpdateManager.CommitsCallback() {
            @Override
            public void onCommits(List<UpdateManager.Commit> commits, boolean hasMore) {
                timeline.loading = false;
                timeline.showFooter(false);
                if (spinner != null) spinner.setVisibility(View.GONE);
                status.setVisibility(View.GONE);
                timeline.nextPage++;
                timeline.hasMore = hasMore;
                timeline.append(commits);
            }

            @Override
            public void onError(Exception error) {
                timeline.loading = false;
                timeline.showFooter(false);
                if (spinner != null) spinner.setVisibility(View.GONE);
                if (firstPage) {
                    status.setVisibility(View.VISIBLE);
                    status.setText(R.string.whats_new_activity_failed);
                }
            }
        });
    }

    /** Fills the version, the release notes and the update button from a release. */
    private static void bindRelease(Activity activity, BottomSheetDialog dialog, View view,
                                    UpdateManager.Release release, Runnable onUpdate) {
        ((TextView) view.findViewById(R.id.whats_new_sheet_version))
                .setText(activity.getString(R.string.whats_new_version, release.versionName));
        view.findViewById(R.id.whats_new_sheet_open).setOnClickListener(v ->
                open(activity, release.htmlUrl.isEmpty() ? REPO_URL : release.htmlUrl));

        LinearLayout list = view.findViewById(R.id.whats_new_sheet_list);
        list.removeAllViews();
        boolean spanish = Locale.getDefault().getLanguage().equals("es");
        for (String line : UpdateManager.whatsNew(release.notes, spanish).split("\n")) {
            if (line.trim().isEmpty()) continue;
            View row = LayoutInflater.from(activity).inflate(R.layout.item_feature, list, false);
            TextView text = row.findViewById(R.id.feature_text);
            if (text != null) text.setText(line.startsWith("• ") ? line.substring(2) : line);
            list.addView(row);
        }

        View update = view.findViewById(R.id.whats_new_sheet_update);
        if (release.isNewerThanInstalled() && release.apkUrl != null) {
            update.setVisibility(View.VISIBLE);
            update.setOnClickListener(v -> {
                dialog.dismiss();
                onUpdate.run();
            });
        } else {
            update.setVisibility(View.GONE);
        }
    }

    private static void open(Activity activity, String url) {
        activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
    }
}
