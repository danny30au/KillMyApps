package dedeadend.killmyapps.util;

import android.content.pm.ApplicationInfo;
import android.util.Log;

import dedeadend.killmyapps.App;

public class LogHelper {

    private static final String BASE_TAG = "LogHelper/";
    public static final String TAG_SU = BASE_TAG + "SU";
    public static final String TAG_SHIZUKU = BASE_TAG + "Shizuku";
    public static final String TAG_SHIZUKU_PLUS = BASE_TAG + "ShizukuPlus";
    public static final String TAG_AUTO_KILL = BASE_TAG + "AutoKill";
    public static final String TAG_QUICK_ACTIONS = BASE_TAG + "QuickActions";
    public static final String TAG_WIDGET_PROVIDER = BASE_TAG + "WidgetProvider";

    private static volatile Boolean debuggableCache;

    private static boolean isDebuggable() {
        Boolean cached = debuggableCache;
        if (cached != null) return cached;
        if (App.context == null) return false;
        ApplicationInfo info = App.context.getApplicationInfo();
        boolean debuggable = info != null && (info.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        debuggableCache = debuggable;
        return debuggable;
    }

    public static void create(String tag, String message) {
        if (isDebuggable() && message != null) {
            Log.w(tag, message);
        }
    }
}
