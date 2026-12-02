package dev.beyman.pixeltaskbarenabler.utils;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.Locale;

import dev.beyman.pixeltaskbarenabler.R;

/**
 * Discovers and launches installed Root (Magisk, KernelSU, APatch) and Xposed
 * (LSPosed, Vector, EdXposed, Xposed) manager applications.
 */
public final class ManagerLauncher {

    public static final class ManagerTarget {
        public final String displayName;
        public final Intent launchIntent;

        ManagerTarget(@NonNull String displayName, @NonNull Intent launchIntent) {
            this.displayName = displayName;
            this.launchIntent = launchIntent;
        }
    }

    private static final String[] ROOT_MANAGER_PACKAGES = {
            "com.rifsxd.ksunext",
            "me.weishu.kernelsu",
            "com.sukisu.ultra",
            "me.bmax.apatch",
            "io.github.vvb2060.magisk",
            "com.topjohnwu.magisk",
            "io.github.huskydg.magisk",
            "eu.chainfire.supersu"
    };

    private static final String[] ROOT_KEYWORDS = {
            "kernelsu", "ksunext", "sukisu", "apatch", "magisk", "superuser", "supersu"
    };

    private static final String[] XPOSED_MANAGER_PACKAGES = {
            "org.lsposed.manager",
            "io.github.lsposed.manager",
            "org.matrix.vector",
            "com.jingmatrix.vector",
            "io.github.jingmatrix.vector",
            "org.meowcat.edxposed.manager",
            "de.robv.android.xposed.installer"
    };

    private static final String[] XPOSED_KEYWORDS = {
            "vector", "lsposed", "edxposed", "xposed"
    };

    private ManagerLauncher() {}

    @Nullable
    public static ManagerTarget findRootManager(@NonNull Context context) {
        return findManager(context, ROOT_MANAGER_PACKAGES, ROOT_KEYWORDS);
    }

    @Nullable
    public static ManagerTarget findXposedManager(@NonNull Context context) {
        ManagerTarget found = findManager(context, XPOSED_MANAGER_PACKAGES, XPOSED_KEYWORDS);
        if (found != null) {
            return found;
        }
        // Fallback for LSPosed/Vector in parasite mode: secret dialer code opens the manager
        Intent dialIntent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode("*#*#5776733#*#*")));
        dialIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (dialIntent.resolveActivity(context.getPackageManager()) != null) {
            return new ManagerTarget("LSPosed", dialIntent);
        }
        return null;
    }

    public static void launchOrNotify(@NonNull Context context, @Nullable ManagerTarget target) {
        if (target == null) {
            Toast.makeText(context, R.string.warning_manager_not_found, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            target.launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(target.launchIntent);
        } catch (Throwable t) {
            Toast.makeText(context, R.string.warning_manager_not_found, Toast.LENGTH_SHORT).show();
        }
    }

    @Nullable
    private static ManagerTarget findManager(
            @NonNull Context context,
            @NonNull String[] knownPackages,
            @NonNull String[] keywords) {
        PackageManager pm = context.getPackageManager();
        for (String pkg : knownPackages) {
            Intent launch = pm.getLaunchIntentForPackage(pkg);
            if (launch != null) {
                CharSequence label = loadAppLabel(pm, pkg);
                return new ManagerTarget(label != null ? label.toString() : pkg, launch);
            }
        }

        Intent queryIntent = new Intent(Intent.ACTION_MAIN);
        queryIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(queryIntent, 0);
        String selfPkg = context.getPackageName();
        for (ResolveInfo info : apps) {
            if (info.activityInfo == null) continue;
            String pkg = info.activityInfo.packageName;
            if (selfPkg.equals(pkg)) continue;
            String label = info.loadLabel(pm).toString();
            String pkgLower = pkg.toLowerCase(Locale.ROOT);
            String labelLower = label.toLowerCase(Locale.ROOT);
            for (String kw : keywords) {
                if (pkgLower.contains(kw) || labelLower.contains(kw)) {
                    Intent launch = pm.getLaunchIntentForPackage(pkg);
                    if (launch != null) {
                        return new ManagerTarget(label, launch);
                    }
                }
            }
        }
        return null;
    }

    @Nullable
    private static CharSequence loadAppLabel(@NonNull PackageManager pm, @NonNull String pkg) {
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
        } catch (PackageManager.NameNotFoundException ignored) {
            return null;
        }
    }
}
