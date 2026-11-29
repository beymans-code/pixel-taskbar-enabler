package dev.beyman.pixeltaskbarenabler.utils;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.beyman.pixeltaskbarenabler.BuildConfig;

/**
 * Checks GitHub Releases for a newer version of the app and installs it through PackageInstaller.
 * Release tags look like "<versionCode>-<versionName>" (e.g. "5-1.3.0"), and each release carries
 * the signed APK as an asset.
 */
public final class UpdateManager {
    private static final String LATEST_RELEASE_URL =
            "https://api.github.com/repos/beymans-code/pixel-taskbar-enabler/releases/latest";
    private static final Pattern TAG_PATTERN = Pattern.compile("^(\\d+)-(.+)$");
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private UpdateManager() {
    }

    public static final class Release {
        public final int versionCode;
        public final String versionName;
        /** Null when the release has no APK asset. */
        public final String apkUrl;
        public final long apkSize;
        public final String notes;
        public final String htmlUrl;

        Release(int versionCode, String versionName, String apkUrl, long apkSize, String notes, String htmlUrl) {
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.apkUrl = apkUrl;
            this.apkSize = apkSize;
            this.notes = notes;
            this.htmlUrl = htmlUrl;
        }

        public boolean isNewerThanInstalled() {
            return versionCode > BuildConfig.VERSION_CODE;
        }

        /** The git tag of this release, "<versionCode>-<versionName>". */
        public String tag() {
            return versionCode + "-" + versionName;
        }
    }

    public static final class Commit {
        public final String sha;
        public final String title;
        public final String htmlUrl;
        public final String authorLogin;
        /** Null when GitHub has no avatar for the author. */
        public final String avatarUrl;
        /** Pull request number from a trailing "(#123)" in the title, or 0. */
        public final int pullRequest;
        public final long timeMillis;

        Commit(String sha, String title, String htmlUrl, String authorLogin, String avatarUrl, int pullRequest, long timeMillis) {
            this.sha = sha;
            this.title = title;
            this.htmlUrl = htmlUrl;
            this.authorLogin = authorLogin;
            this.avatarUrl = avatarUrl;
            this.pullRequest = pullRequest;
            this.timeMillis = timeMillis;
        }
    }

    public interface CommitsCallback {
        void onCommits(java.util.List<Commit> commits, boolean hasMore);

        void onError(Exception error);
    }

    public interface LatestCallback {
        void onLatest(Release release);

        void onError(Exception error);
    }

    public interface CheckCallback {
        void onUpdateAvailable(Release release);

        void onUpToDate();

        void onError(Exception error);
    }

    public interface InstallCallback {
        /** Download progress, 0-100. */
        void onProgress(int percent);

        /** The APK was handed to the system installer, which now asks for confirmation. */
        void onHandedToInstaller();

        void onError(Exception error);
    }

    private static Release fetchLatestBlocking() throws Exception {
        HttpURLConnection connection = open(LATEST_RELEASE_URL);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
            throw new IllegalStateException("GitHub answered " + connection.getResponseCode());
        }
        JSONObject json = new JSONObject(readFully(connection.getInputStream()));
        Matcher matcher = TAG_PATTERN.matcher(json.getString("tag_name"));
        if (!matcher.matches()) {
            throw new IllegalStateException("Unsupported tag: " + json.getString("tag_name"));
        }
        String apkUrl = null;
        long apkSize = -1;
        JSONArray assets = json.optJSONArray("assets");
        for (int i = 0; assets != null && i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (asset.getString("name").endsWith(".apk")) {
                apkUrl = asset.getString("browser_download_url");
                apkSize = asset.optLong("size", -1);
                break;
            }
        }
        return new Release(Integer.parseInt(matcher.group(1)), matcher.group(2), apkUrl, apkSize,
                json.optString("body", ""), json.optString("html_url", ""));
    }

    /** Fetches the latest GitHub release (newer or not) in the background; reports on the main thread. */
    public static void fetchLatest(LatestCallback callback) {
        new Thread(() -> {
            try {
                final Release release = fetchLatestBlocking();
                MAIN.post(() -> callback.onLatest(release));
            } catch (Exception e) {
                MAIN.post(() -> callback.onError(e));
            }
        }, "PTE-LatestRelease").start();
    }

    private static final String REPO_API = "https://api.github.com/repos/beymans-code/pixel-taskbar-enabler";
    private static final Pattern PR_SUFFIX = Pattern.compile("\\s*\\(#(\\d+)\\)\\s*$");

    private static final int COMMITS_PER_PAGE = 30;

    /** Fetches one page of the default branch commits (newest first); reports on the main thread. */
    public static void fetchCommits(int page, CommitsCallback callback) {
        new Thread(() -> {
            try {
                HttpURLConnection connection = open(REPO_API + "/commits?per_page=" + COMMITS_PER_PAGE + "&page=" + page);
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("Cache-Control", "no-cache");
                if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                    throw new IllegalStateException("GitHub answered " + connection.getResponseCode());
                }
                JSONArray array = new JSONArray(readFully(connection.getInputStream()));
                java.util.List<Commit> commits = new java.util.ArrayList<>();
                for (int i = 0; i < array.length(); i++) {
                    JSONObject item = array.getJSONObject(i);
                    JSONObject commit = item.getJSONObject("commit");
                    String message = commit.optString("message", "").split("\n")[0];
                    int pr = 0;
                    Matcher matcher = PR_SUFFIX.matcher(message);
                    if (matcher.find()) {
                        pr = Integer.parseInt(matcher.group(1));
                        message = message.substring(0, matcher.start());
                    }
                    JSONObject author = item.optJSONObject("author");
                    JSONObject gitAuthor = commit.optJSONObject("author");
                    String login = author != null ? author.optString("login", "")
                            : (gitAuthor != null ? gitAuthor.optString("name", "") : "");
                    String avatar = author != null ? author.optString("avatar_url", null) : null;
                    long time = gitAuthor != null && gitAuthor.has("date")
                            ? java.time.Instant.parse(gitAuthor.getString("date")).toEpochMilli() : 0L;
                    commits.add(new Commit(item.getString("sha"), message, item.optString("html_url", ""),
                            login, avatar, pr, time));
                }
                final boolean hasMore = array.length() >= COMMITS_PER_PAGE;
                MAIN.post(() -> callback.onCommits(commits, hasMore));
            } catch (Exception e) {
                MAIN.post(() -> callback.onError(e));
            }
        }, "PTE-Commits").start();
    }

    /** Looks up the latest GitHub release in the background and reports on the main thread. */
    public static void checkForUpdate(CheckCallback callback) {
        new Thread(() -> {
            try {
                Release release = fetchLatestBlocking();
                if (!release.isNewerThanInstalled()) {
                    MAIN.post(callback::onUpToDate);
                } else if (release.apkUrl == null) {
                    throw new IllegalStateException("The release has no APK");
                } else {
                    MAIN.post(() -> callback.onUpdateAvailable(release));
                }
            } catch (Exception e) {
                MAIN.post(() -> callback.onError(e));
            }
        }, "PTE-UpdateCheck").start();
    }

    /**
     * Extracts the "what's new" bullets of a release body written in the project's release
     * format ("### ✨ Novedades" / "### ✨ What's New"), as plain text bullets. Falls back to the
     * start of the body when the section is not found.
     */
    public static String whatsNew(String body, boolean spanish) {
        if (body == null) return "";
        String text = body.replace("\r\n", "\n");
        String marker = spanish ? "Novedades" : "What's New";
        int start = text.indexOf("### ✨ " + marker);
        String section;
        if (start >= 0) {
            int from = text.indexOf('\n', start) + 1;
            int end = text.indexOf("###", from);
            section = text.substring(from, end >= 0 ? end : text.length());
        } else {
            section = text.length() > 400 ? text.substring(0, 400) + "…" : text;
        }
        StringBuilder out = new StringBuilder();
        for (String line : section.split("\n")) {
            String clean = line.trim();
            if (clean.isEmpty() || clean.startsWith("<") || clean.startsWith("---")) continue;
            if (clean.startsWith("* ") || clean.startsWith("- ")) clean = "• " + clean.substring(2);
            clean = clean.replace("**", "").replace("`", "");
            if (out.length() > 0) out.append('\n');
            out.append(clean);
        }
        return out.toString();
    }

    /**
     * Downloads the release APK straight into a PackageInstaller session and commits it. The
     * result (including the confirmation prompt) is delivered to {@link UpdateInstallReceiver}.
     */
    public static void downloadAndInstall(Context context, Release release, InstallCallback callback) {
        final Context appContext = context.getApplicationContext();
        new Thread(() -> {
            PackageInstaller installer = appContext.getPackageManager().getPackageInstaller();
            int sessionId = -1;
            try {
                PackageInstaller.SessionParams params =
                        new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setAppPackageName(appContext.getPackageName());
                if (release.apkSize > 0) params.setSize(release.apkSize);
                params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
                sessionId = installer.createSession(params);

                try (PackageInstaller.Session session = installer.openSession(sessionId)) {
                    HttpURLConnection connection = open(release.apkUrl);
                    if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                        throw new IllegalStateException("Download failed: " + connection.getResponseCode());
                    }
                    long total = connection.getContentLengthLong() > 0 ? connection.getContentLengthLong() : release.apkSize;
                    try (InputStream in = connection.getInputStream();
                         OutputStream out = session.openWrite("update.apk", 0, total > 0 ? total : -1)) {
                        byte[] buffer = new byte[64 * 1024];
                        long done = 0;
                        int lastPercent = -1;
                        int read;
                        while ((read = in.read(buffer)) != -1) {
                            out.write(buffer, 0, read);
                            done += read;
                            if (total > 0) {
                                int percent = (int) (done * 100 / total);
                                if (percent != lastPercent) {
                                    lastPercent = percent;
                                    final int shown = percent;
                                    MAIN.post(() -> callback.onProgress(shown));
                                }
                            }
                        }
                        session.fsync(out);
                    }

                    Intent resultIntent = new Intent(appContext, UpdateInstallReceiver.class)
                            .setPackage(appContext.getPackageName());
                    PendingIntent pending = PendingIntent.getBroadcast(appContext, sessionId, resultIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
                    session.commit(pending.getIntentSender());
                }
                MAIN.post(callback::onHandedToInstaller);
            } catch (Exception e) {
                if (sessionId != -1) {
                    try {
                        installer.abandonSession(sessionId);
                    } catch (Exception ignored) {
                    }
                }
                MAIN.post(() -> callback.onError(e));
            }
        }, "PTE-UpdateInstall").start();
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(20_000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "PixelTaskbarEnabler/" + BuildConfig.VERSION_NAME);
        return connection;
    }

    private static String readFully(InputStream in) throws Exception {
        try (InputStream input = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) out.write(buffer, 0, read);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
}
