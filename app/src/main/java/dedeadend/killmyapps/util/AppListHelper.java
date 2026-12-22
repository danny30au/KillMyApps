package dedeadend.killmyapps.util;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.provider.Telephony;
import android.telecom.TelecomManager;
import android.util.LruCache;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.model.AppInfo;
import dedeadend.killmyapps.model.PKGName;

public class AppListHelper {

    private static final int ICON_SIZE_DP = 50;
    private static final int ICON_CACHE_MAX_KB = Math.min(
            16 * 1024,
            Math.max(4 * 1024, (int) (Runtime.getRuntime().maxMemory() / 1024L / 8L))
    );
    private static final LruCache<String, Bitmap> ICON_CACHE = new LruCache<String, Bitmap>(ICON_CACHE_MAX_KB) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };
    private static volatile int lastIconSizePx;
    private static final ConcurrentHashMap<String, String> LABEL_CACHE = new ConcurrentHashMap<>();

    public static void clearCaches() {
        ICON_CACHE.evictAll();
        LABEL_CACHE.clear();
    }

    /** Compares two drawables by reference or backing Bitmap so cached BitmapDrawable wrappers match. */
    public static boolean hasSameIcon(Drawable a, Drawable b) {
        if (a == b) return true;
        if (a instanceof BitmapDrawable && b instanceof BitmapDrawable) {
            Bitmap ba = ((BitmapDrawable) a).getBitmap();
            Bitmap bb = ((BitmapDrawable) b).getBitmap();
            return ba != null && ba == bb;
        }
        return false;
    }

    public static List<AppInfo> getAppsList(Context context, boolean forceHideKillMyApps) {
        return getAppsList(context, forceHideKillMyApps, false);
    }

    public static List<AppInfo> getAppsList(Context context, boolean forceHideKillMyApps, boolean forceRefreshCache) {
        if (forceRefreshCache) clearCaches();
        List<ApplicationInfo> applications = queryFilteredApplications(context, forceHideKillMyApps, false, false);
        return buildAppInfoList(context, applications);
    }

    public static List<AppInfo> getFilteredAppsList(Context context, boolean forceHideKillMyApps) {
        return getFilteredAppsList(context, forceHideKillMyApps, false);
    }

    public static List<AppInfo> getFilteredAppsList(Context context, boolean forceHideKillMyApps, boolean forceRefreshCache) {
        if (forceRefreshCache) clearCaches();
        List<ApplicationInfo> applications = queryFilteredApplications(context, forceHideKillMyApps, true, true);
        return buildAppInfoList(context, applications);
    }

    /**
     * Fast path for kill engine, widgets, QS tiles, and auto-kill services:
     * returns only target package names without loading labels or icon drawables.
     */
    public static List<String> getFilteredPackageNames(Context context, boolean forceHideKillMyApps) {
        List<ApplicationInfo> applications = queryFilteredApplications(context, forceHideKillMyApps, true, true);
        List<String> packageNames = new ArrayList<>(applications.size());
        for (ApplicationInfo app : applications) {
            packageNames.add(app.packageName);
        }
        return packageNames;
    }

    private static List<ApplicationInfo> queryFilteredApplications(
            Context context,
            boolean forceHideKillMyApps,
            boolean runningOnly,
            boolean applySelection
    ) {
        Set<String> selectionListHash = Collections.emptySet();
        int selectionMode = 0;
        if (applySelection) {
            selectionMode = App.settings.getInt(App.SELECTION_MODE, 0);
            List<PKGName> excludedList = App.database.excludedPkgDao().getAll();
            if (!excludedList.isEmpty()) {
                selectionListHash = new HashSet<>(excludedList.size() * 2);
                for (PKGName pkgName : excludedList) {
                    selectionListHash.add(pkgName.name);
                }
            }
        }

        int listMode = App.settings.getInt(App.LIST_MODE, 0);
        boolean hideKillMyApps = forceHideKillMyApps || App.settings.getBoolean(App.HIDE_KILL_MY_APPS, true);
        boolean hideDefaultLauncher = App.settings.getBoolean(App.HIDE_DEFAULT_LAUNCHER, true);
        boolean hideDefaultAlarm = App.settings.getBoolean(App.HIDE_DEFAULT_ALARM, true);
        boolean hideDefaultKeyboard = App.settings.getBoolean(App.HIDE_DEFAULT_KEYBOARD, true);
        boolean hideDefaultDialer = App.settings.getBoolean(App.HIDE_DEFAULT_DIALER, true);
        boolean hideDefaultSms = App.settings.getBoolean(App.HIDE_DEFAULT_SMS, true);
        boolean hideCriticalPackages = App.settings.getBoolean(App.HIDE_CRITICAL_SYSTEM_APPS, true);

        PackageManager pm = context.getPackageManager();
        // Flags = 0 avoids deserializing every app's manifest <meta-data> Bundle over Binder IPC.
        List<ApplicationInfo> applications = pm.getInstalledApplications(0);

        String launcherPkg = hideDefaultLauncher ? getLauncherPkgName(context, pm) : "";
        String alarmPkg = hideDefaultAlarm ? getAlarmPkgName(pm) : "";
        String keyboardPkg = hideDefaultKeyboard ? getDefaultKeyboardPkgName(context) : "";
        String dialerPkg = hideDefaultDialer ? getDefaultDialerPkgName(context) : "";
        String smsPkg = hideDefaultSms ? getDefaultSmsPkgName(context) : "";

        Set<String> launcherPkgNames = Collections.emptySet();
        if (listMode == 1) {
            Intent intent = new Intent(Intent.ACTION_MAIN, null);
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> launcherApps = pm.queryIntentActivities(intent, 0);
            launcherPkgNames = new HashSet<>(launcherApps.size() * 2);
            for (ResolveInfo resolveInfo : launcherApps) {
                if (resolveInfo.activityInfo != null) {
                    launcherPkgNames.add(resolveInfo.activityInfo.packageName);
                }
            }
        }

        List<ApplicationInfo> result = new ArrayList<>(applications.size());
        for (ApplicationInfo app : applications) {
            if (runningOnly && (app.flags & ApplicationInfo.FLAG_STOPPED) != 0)
                continue;

            String pkgName = app.packageName;
            if (listMode == 0) {
                if ((app.flags & ApplicationInfo.FLAG_SYSTEM) != 0)
                    continue;
            } else if (listMode == 1) {
                if (!launcherPkgNames.contains(pkgName))
                    continue;
            }

            if (applySelection) {
                if (selectionMode == 0 && selectionListHash.contains(pkgName))
                    continue;
                if (selectionMode == 1 && !selectionListHash.contains(pkgName))
                    continue;
            }

            if (hideKillMyApps && App.PACKAGE_NAME.equals(pkgName))
                continue;
            if (hideCriticalPackages && CRITICAL_PACKAGES.contains(pkgName))
                continue;
            if (hideDefaultLauncher && pkgName.equals(launcherPkg))
                continue;
            if (hideDefaultAlarm && pkgName.equals(alarmPkg))
                continue;
            if (hideDefaultKeyboard && pkgName.equals(keyboardPkg))
                continue;
            if (hideDefaultDialer && pkgName.equals(dialerPkg))
                continue;
            if (hideDefaultSms && pkgName.equals(smsPkg))
                continue;

            result.add(app);
        }
        return result;
    }

    private static List<AppInfo> buildAppInfoList(Context context, List<ApplicationInfo> applications) {
        PackageManager pm = context.getPackageManager();
        Resources res = context.getResources();
        int iconSizePx = Math.max(1, Math.round(ICON_SIZE_DP * res.getDisplayMetrics().density));
        if (lastIconSizePx != iconSizePx) {
            ICON_CACHE.evictAll();
            lastIconSizePx = iconSizePx;
        }
        List<AppInfo> appsList = new ArrayList<>(applications.size());

        for (ApplicationInfo app : applications) {
            String pkg = app.packageName;

            String label = LABEL_CACHE.get(pkg);
            if (label == null) {
                CharSequence loaded = app.loadLabel(pm);
                label = loaded != null ? loaded.toString() : pkg;
                LABEL_CACHE.put(pkg, label);
            }

            Drawable icon;
            Bitmap cachedBitmap = ICON_CACHE.get(pkg);
            if (cachedBitmap != null && !cachedBitmap.isRecycled()) {
                icon = new BitmapDrawable(res, cachedBitmap);
            } else {
                Drawable loadedIcon = app.loadIcon(pm);
                Bitmap scaled = toScaledBitmap(loadedIcon, iconSizePx);
                if (scaled != null) {
                    ICON_CACHE.put(pkg, scaled);
                    icon = new BitmapDrawable(res, scaled);
                } else {
                    icon = loadedIcon;
                }
            }

            appsList.add(new AppInfo(label, pkg, icon));
        }
        return appsList;
    }

    private static Bitmap toScaledBitmap(Drawable drawable, int sizePx) {
        if (drawable == null || sizePx <= 0) return null;
        if (drawable instanceof BitmapDrawable) {
            Bitmap src = ((BitmapDrawable) drawable).getBitmap();
            if (src != null
                    && !src.isRecycled()
                    && src.getConfig() != Bitmap.Config.HARDWARE
                    && src.getWidth() == sizePx
                    && src.getHeight() == sizePx) {
                return src;
            }
        }
        try {
            int intrinsicW = drawable.getIntrinsicWidth();
            int intrinsicH = drawable.getIntrinsicHeight();
            int left = 0;
            int top = 0;
            int right = sizePx;
            int bottom = sizePx;
            if (intrinsicW > 0 && intrinsicH > 0 && intrinsicW != intrinsicH) {
                float scale = Math.min((float) sizePx / intrinsicW, (float) sizePx / intrinsicH);
                int drawW = Math.max(1, Math.round(intrinsicW * scale));
                int drawH = Math.max(1, Math.round(intrinsicH * scale));
                left = (sizePx - drawW) / 2;
                top = (sizePx - drawH) / 2;
                right = left + drawW;
                bottom = top + drawH;
            }
            Bitmap bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(left, top, right, bottom);
            drawable.draw(canvas);
            return bitmap;
        } catch (OutOfMemoryError | RuntimeException ignored) {
            return null;
        }
    }

    public static String getLauncherPkgName(Context context) {
        return getLauncherPkgName(context, context.getPackageManager());
    }

    private static String getLauncherPkgName(Context context, PackageManager pm) {
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_HOME);
        ResolveInfo resolveInfo = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
        return (resolveInfo != null && resolveInfo.activityInfo != null) ? resolveInfo.activityInfo.packageName : "";
    }

    public static String getAlarmPkgName(Context context) {
        return getAlarmPkgName(context.getPackageManager());
    }

    private static String getAlarmPkgName(PackageManager pm) {
        Intent intent = new Intent(AlarmClock.ACTION_SET_ALARM);
        ResolveInfo resolveInfo = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
        return (resolveInfo != null && resolveInfo.activityInfo != null) ? resolveInfo.activityInfo.packageName : "";
    }

    public static String getDefaultKeyboardPkgName(Context context) {
        String defaultIME = Settings.Secure.getString(
                context.getContentResolver(),
                Settings.Secure.DEFAULT_INPUT_METHOD
        );
        if (defaultIME != null) {
            int slash = defaultIME.indexOf('/');
            if (slash > 0) {
                return defaultIME.substring(0, slash);
            }
        }
        return "";
    }

    public static String getDefaultDialerPkgName(Context context) {
        try {
            TelecomManager telecomManager = (TelecomManager) context.getSystemService(Context.TELECOM_SERVICE);
            String pkg = telecomManager != null ? telecomManager.getDefaultDialerPackage() : null;
            return pkg != null ? pkg : "";
        } catch (Exception ignored) {
            return "";
        }
    }

    public static String getDefaultSmsPkgName(Context context) {
        try {
            String pkg = Telephony.Sms.getDefaultSmsPackage(context);
            return pkg != null ? pkg : "";
        } catch (Exception ignored) {
            return "";
        }
    }

    public static final Set<String> CRITICAL_PACKAGES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            // === AOSP Core ===
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.providers.downloads",
            "com.android.providers.media",
            "com.android.bluetooth",
            "com.android.nfc",
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.providers.settings",

            // === Google Service / MicroG ===
            "com.google.android.gms",
            "com.google.android.gsf",
            "org.microg.gms.droidguard",
            "com.google.android.packageinstaller",

            // === MIUI / HyperOS ===
            "com.miui.securitycenter",
            "com.miui.powerkeeper",
            "com.miui.guardprovider",
            "com.xiaomi.finddevice",
            "com.miui.core",
            "com.miui.home",

            // === One UI ===
            "com.samsung.android.lool",
            "com.samsung.android.securitylogagent",
            "com.samsung.android.biometrics.app.setting",
            "com.samsung.android.incallui",
            "com.samsung.android.sm_cn",

            // === ColorOS / OxygenOS ===
            "com.coloros.safecenter",
            "com.oplus.battery",
            "com.oplus.safe",

            // === EMUI ===
            "com.huawei.systemmanager"
    )));
}
