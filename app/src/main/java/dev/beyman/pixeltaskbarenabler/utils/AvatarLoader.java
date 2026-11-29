package dev.beyman.pixeltaskbarenabler.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Loads GitHub avatars into circular ImageViews.
 *
 * GitHub serves an avatar from a stable URL (".../u/<id>") that keeps the same address when the
 * user uploads a new picture, and its CDN caches it. So the avatar is kept on disk to show up
 * instantly (and offline), and refreshed in the background when the stored copy is older than
 * {@link #REFRESH_MS}. The refresh request carries a cache-buster that changes every
 * {@link #REFRESH_MS}, so a profile picture change shows up within that time.
 */
public final class AvatarLoader {
    private static final long REFRESH_MS = 15 * 60 * 1000L;
    private static final LruCache<String, Bitmap> MEMORY = new LruCache<>(40);
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private AvatarLoader() {
    }

    public static void load(Context context, String url, ImageView target) {
        final Context appContext = context.getApplicationContext();
        target.setTag(url);
        Bitmap cached = MEMORY.get(url);
        if (cached != null) show(appContext, target, url, cached);

        POOL.execute(() -> {
            File file = fileFor(appContext, url);
            boolean fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < REFRESH_MS;
            if (cached == null && file.exists()) {
                Bitmap stored = BitmapFactory.decodeFile(file.getAbsolutePath());
                if (stored != null) {
                    MEMORY.put(url, stored);
                    MAIN.post(() -> show(appContext, target, url, stored));
                }
            }
            if (fresh) return;
            try {
                // Same picture URL, but a different address for the CDN every REFRESH_MS
                String bustedUrl = url + (url.contains("?") ? "&" : "?") + "cb=" + System.currentTimeMillis() / REFRESH_MS;
                HttpURLConnection connection = (HttpURLConnection) new URL(bustedUrl).openConnection();
                connection.setConnectTimeout(10_000);
                connection.setReadTimeout(15_000);
                connection.setUseCaches(false);
                try (InputStream in = connection.getInputStream()) {
                    byte[] bytes = in.readAllBytes();
                    Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                    if (bitmap == null) return;
                    try (FileOutputStream out = new FileOutputStream(file)) {
                        out.write(bytes);
                    }
                    MEMORY.put(url, bitmap);
                    MAIN.post(() -> show(appContext, target, url, bitmap));
                }
            } catch (Exception ignored) {
                // Offline: the stored copy (if any) stays on screen
                if (file.exists()) file.setLastModified(file.lastModified());
            }
        });
    }

    private static File fileFor(Context context, String url) {
        File dir = new File(context.getCacheDir(), "avatars");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new File(dir, Integer.toHexString(url.hashCode()) + ".img");
    }

    private static void show(Context context, ImageView target, String url, Bitmap bitmap) {
        // The view may have been reused for another avatar meanwhile
        if (!url.equals(target.getTag())) return;
        RoundedBitmapDrawable drawable = RoundedBitmapDrawableFactory.create(context.getResources(), bitmap);
        drawable.setCircular(true);
        target.setImageDrawable(drawable);
    }
}
