package dev.beyman.pixeltaskbarenabler.xposed.modpacks.systemui.mods;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.TypedArray;
import android.graphics.drawable.Drawable;
import android.os.Process;
import android.os.UserHandle;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import dev.beyman.pixeltaskbarenabler.xposed.utils.reflection.ReflectedClass;
import dev.beyman.pixeltaskbarenabler.xposed.utils.toolkit.Logger;

/**
 * Replaces the content of the bubble overflow window ("recent bubbles") with a grid of every
 * launchable app. Tapping an app opens it as an app bubble.
 */
public class AllAppsOverflowMod {
    private static final String TAG = "PTE-AllApps";
    private static final String GRID_TAG = "pte_all_apps_grid";
    private static final String CONTAINER_CLASS = "com.android.wm.shell.bubbles.BubbleOverflowContainerView";

    private static final class AppEntry {
        final String label;
        final Drawable icon;
        final Intent intent;

        AppEntry(String label, Drawable icon, Intent intent) {
            this.label = label;
            this.icon = icon;
            this.intent = intent;
        }
    }

    private static void log(String message) {
        Log.i(TAG, message);
        Logger.log(message);
    }

    private static void logE(String message, Throwable t) {
        Log.e(TAG, message, t);
        Logger.log(message, t);
    }

    public void applyHooks() {
        ReflectedClass containerClass = ReflectedClass.ofIfPossible(CONTAINER_CLASS);
        if (containerClass.getClazz() == null) {
            logE("AllAppsOverflowMod: " + CONTAINER_CLASS + " not found", null);
            return;
        }

        try {
            XposedHelpers.findAndHookMethod(containerClass.getClazz(), "show", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        showAllApps((LinearLayout) param.thisObject);
                    } catch (Throwable t) {
                        logE("AllAppsOverflowMod: failed to show all apps", t);
                    }
                }
            });

            // Keep the original empty state / recycler hidden whenever the overflow refreshes
            XposedHelpers.findAndHookMethod(containerClass.getClazz(), "updateEmptyStateVisibility", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        View grid = ((View) param.thisObject).findViewWithTag(GRID_TAG);
                        if (grid != null) {
                            hideOriginalContent(param.thisObject);
                        }
                    } catch (Throwable t) {
                        logE("AllAppsOverflowMod: failed to hide original content", t);
                    }
                }
            });
            log("AllAppsOverflowMod successfully applied.");
        } catch (Throwable t) {
            logE("Error hooking BubbleOverflowContainerView", t);
        }
    }

    private static void hideOriginalContent(Object container) {
        View recycler = (View) XposedHelpers.getObjectField(container, "mRecyclerView");
        View emptyState = (View) XposedHelpers.getObjectField(container, "mEmptyState");
        if (recycler != null) recycler.setVisibility(View.GONE);
        if (emptyState != null) emptyState.setVisibility(View.GONE);
    }

    private void showAllApps(final LinearLayout container) {
        View recycler = (View) XposedHelpers.getObjectField(container, "mRecyclerView");
        if (recycler == null || !(recycler.getParent() instanceof ViewGroup)) return;

        ViewGroup parent = (ViewGroup) recycler.getParent();
        Context context = container.getContext();

        GridView grid = (GridView) container.findViewWithTag(GRID_TAG);
        if (grid == null) {
            grid = new GridView(context);
            grid.setTag(GRID_TAG);
            grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
            grid.setVerticalScrollBarEnabled(false);
            grid.setClipToPadding(false);
            int pad = dp(context, 8);
            grid.setPadding(pad, pad, pad, pad);
            parent.addView(grid, parent.indexOfChild(recycler) + 1, layoutParamsFor(parent));
        }
        final GridView gridView = grid;

        int columnWidth = dp(context, 88);
        int width = container.getWidth() > 0 ? container.getWidth() : context.getResources().getDisplayMetrics().widthPixels;
        gridView.setNumColumns(Math.max(3, width / columnWidth));

        hideOriginalContent(container);
        gridView.setVisibility(View.VISIBLE);

        final Object expandedViewManager = XposedHelpers.getObjectField(container, "mExpandedViewManager");
        final Context appContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;

        new Thread(() -> {
            final List<AppEntry> entries = loadApps(appContext);
            // The overflow view belongs to the WM Shell thread, so post through the view itself
            container.post(() -> {
                gridView.setAdapter(new AppsAdapter(gridView.getContext(), entries));
                gridView.setOnItemClickListener((p, v, position, id) ->
                        launchAsBubble(appContext, expandedViewManager, entries.get(position).intent));
            });
        }, "PTE-AllApps-Loader").start();
    }

    private static ViewGroup.LayoutParams layoutParamsFor(ViewGroup parent) {
        if (parent instanceof LinearLayout) {
            return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        } else if (parent instanceof FrameLayout) {
            return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }
        return new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private static List<AppEntry> loadApps(Context context) {
        PackageManager pm = context.getPackageManager();
        Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = pm.queryIntentActivities(query, 0);
        List<AppEntry> entries = new ArrayList<>(resolved.size());
        for (ResolveInfo info : resolved) {
            try {
                Intent launch = new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setClassName(info.activityInfo.packageName, info.activityInfo.name)
                        .setPackage(info.activityInfo.packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                entries.add(new AppEntry(String.valueOf(info.loadLabel(pm)), info.loadIcon(pm), launch));
            } catch (Throwable t) {
                logE("AllAppsOverflowMod: skipping " + info.activityInfo, t);
            }
        }
        final Collator collator = Collator.getInstance();
        Collections.sort(entries, (a, b) -> collator.compare(a.label, b.label));
        return entries;
    }

    /**
     * Opens the app as a bubble through BubbleController, falling back to a regular launch
     * when the SystemUI internals differ from the expected ones.
     */
    private static void launchAsBubble(Context context, Object expandedViewManager, Intent intent) {
        try {
            Object controller = XposedHelpers.getObjectField(expandedViewManager, "$controller");
            Object bubbleData = XposedHelpers.getObjectField(controller, "mBubbleData");

            Method getOrCreate = null;
            for (Method m : bubbleData.getClass().getDeclaredMethods()) {
                Class<?>[] types = m.getParameterTypes();
                if (m.getName().equals("getOrCreateBubble") && types.length == 2
                        && types[0] == Intent.class && types[1] == UserHandle.class) {
                    getOrCreate = m;
                    break;
                }
            }
            Method expand = null;
            for (Method m : controller.getClass().getDeclaredMethods()) {
                if (m.getName().equals("expandStackAndSelectAppBubble") && m.getParameterTypes().length >= 1) {
                    expand = m;
                    break;
                }
            }
            if (getOrCreate == null || expand == null) {
                throw new NoSuchMethodException("getOrCreateBubble/expandStackAndSelectAppBubble");
            }
            getOrCreate.setAccessible(true);
            expand.setAccessible(true);

            Intent bubbleIntent = new Intent(intent);
            if (bubbleIntent.getPackage() == null && bubbleIntent.getComponent() != null) {
                bubbleIntent.setPackage(bubbleIntent.getComponent().getPackageName());
            }
            log("AllAppsOverflowMod: opening bubble for " + bubbleIntent);
            Object bubble = getOrCreate.invoke(bubbleData, bubbleIntent, Process.myUserHandle());
            Object[] args = new Object[expand.getParameterTypes().length];
            args[0] = bubble;
            expand.invoke(controller, args);
        } catch (Throwable t) {
            logE("AllAppsOverflowMod: bubble launch failed, starting normally", t);
            try {
                context.startActivity(intent);
            } catch (Throwable t2) {
                logE("AllAppsOverflowMod: normal launch failed", t2);
            }
        }
    }

    private static int dp(Context context, int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics()));
    }

    private static final class AppsAdapter extends BaseAdapter {
        private final Context mContext;
        private final List<AppEntry> mEntries;
        private final int mTextColor;

        AppsAdapter(Context context, List<AppEntry> entries) {
            mContext = context;
            mEntries = entries;
            TypedArray a = context.obtainStyledAttributes(new int[]{android.R.attr.textColorPrimary});
            mTextColor = a.getColor(0, 0xFFFFFFFF);
            a.recycle();
        }

        @Override
        public int getCount() {
            return mEntries.size();
        }

        @Override
        public Object getItem(int position) {
            return mEntries.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout item;
            ImageView icon;
            TextView label;
            if (convertView == null) {
                item = new LinearLayout(mContext);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setGravity(Gravity.CENTER_HORIZONTAL);
                int pad = dp(mContext, 6);
                item.setPadding(pad, pad, pad, pad);

                icon = new ImageView(mContext);
                int size = dp(mContext, 48);
                item.addView(icon, new LinearLayout.LayoutParams(size, size));

                label = new TextView(mContext);
                label.setTextColor(mTextColor);
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                label.setGravity(Gravity.CENTER);
                label.setMaxLines(1);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                item.addView(label, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            } else {
                item = (LinearLayout) convertView;
            }
            icon = (ImageView) item.getChildAt(0);
            label = (TextView) item.getChildAt(1);

            AppEntry entry = mEntries.get(position);
            icon.setImageDrawable(entry.icon);
            label.setText(entry.label);
            return item;
        }
    }
}
