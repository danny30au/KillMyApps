package dedeadend.killmyapps.data;

import android.app.ActivityManager;
import android.content.Context;

import java.util.ArrayList;
import java.util.List;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.model.AppInfo;
import dedeadend.killmyapps.util.ShizukuPlusUtils;
import dedeadend.killmyapps.util.ShizukuUtils;
import dedeadend.killmyapps.util.SuUtils;

public class Killer {

    private static boolean ensureShizukuAccessIfNeeded(int killerMode) {
        if (killerMode == 2)
            return ShizukuUtils.checkShizuku();
        if (killerMode == 3)
            return ShizukuPlusUtils.checkShizuku();
        // Root mode (1) avoids spawning a redundant probe `su` process; failure is detected directly.
        return killerMode == 1;
    }

    public static boolean killListOfApps(List<AppInfo> appList) {
        if (appList == null)
            return false;
        List<String> packages = new ArrayList<>(appList.size());
        for (AppInfo app : appList) {
            packages.add(app.getPkgName());
        }
        return killListOfPackages(packages);
    }

    public static boolean killListOfPackages(List<String> packages) {
        return executeBatch(packages, false);
    }

    /**
     * Executes kill + sleep in a single shell process for Combo actions, and sleeps
     * before triggering self-destruct if KillMyApps itself is included in the target list.
     */
    public static boolean killAndSleepPackages(List<String> packages) {
        return executeBatch(packages, true);
    }

    private static boolean executeBatch(List<String> packages, boolean includeSleep) {
        if (packages == null)
            return false;
        int killerMode = App.settings.getInt(App.KILLER_MODE, 1);
        int killLevel = App.settings.getInt(App.KILLER_LEVEL, 1);

        if (!ensureShizukuAccessIfNeeded(killerMode))
            return false;

        int result;
        if (killerMode == 1) {
            result = includeSleep
                    ? SuUtils.killAndSleepPackages(packages, killLevel)
                    : SuUtils.killListOfPackages(packages, killLevel);
        } else if (killerMode == 2) {
            result = includeSleep
                    ? ShizukuUtils.killAndSleepPackages(packages, killLevel)
                    : ShizukuUtils.killListOfPackages(packages, killLevel);
        } else if (killerMode == 3) {
            result = includeSleep
                    ? ShizukuPlusUtils.killAndSleepPackages(packages, killLevel)
                    : ShizukuPlusUtils.killListOfPackages(packages, killLevel);
        } else {
            return false;
        }

        if (result == 0)
            return true;
        if (result == 1) {
            selfDestruct();
            return true;
        }
        return false;
    }

    public static boolean killApp(String pkgName) {
        if (pkgName == null || pkgName.isEmpty())
            return false;
        if (App.PACKAGE_NAME.equals(pkgName)) {
            selfDestruct();
            return true;
        }

        int killerMode = App.settings.getInt(App.KILLER_MODE, 1);
        int killLevel = App.settings.getInt(App.KILLER_LEVEL, 1);

        if (!ensureShizukuAccessIfNeeded(killerMode))
            return false;

        if (killerMode == 1)
            return SuUtils.killApp(pkgName, killLevel);
        if (killerMode == 2)
            return ShizukuUtils.killApp(pkgName, killLevel);
        if (killerMode == 3)
            return ShizukuPlusUtils.killApp(pkgName, killLevel);
        return false;
    }

    public static boolean sleep() {
        int killerMode = App.settings.getInt(App.KILLER_MODE, 1);
        if (!ensureShizukuAccessIfNeeded(killerMode))
            return false;

        if (killerMode == 1)
            return SuUtils.sleep();
        if (killerMode == 2)
            return ShizukuUtils.sleep();
        if (killerMode == 3)
            return ShizukuPlusUtils.sleep();
        return false;
    }

    private static void selfDestruct() {
        try {
            ActivityManager activityManager = (ActivityManager) App.context.getSystemService(Context.ACTIVITY_SERVICE);
            if (activityManager != null) {
                List<ActivityManager.AppTask> appTasks = activityManager.getAppTasks();
                if (appTasks != null) {
                    for (ActivityManager.AppTask task : appTasks) {
                        task.finishAndRemoveTask();
                    }
                }
            }
        } finally {
            android.os.Process.killProcess(android.os.Process.myPid());
        }
    }
}
