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

    public static final class KillOutcome {
        public final boolean success;
        public final boolean killSelf;
        public final boolean accessError;

        public KillOutcome(boolean success, boolean killSelf) {
            this(success, killSelf, false);
        }

        public KillOutcome(boolean success, boolean killSelf, boolean accessError) {
            this.success = success;
            this.killSelf = killSelf;
            this.accessError = accessError;
        }
    }

    private static boolean ensureShizukuAccessIfNeeded(int killerMode, boolean allowInteractivePrompt) {
        if (killerMode == 2)
            return ShizukuUtils.checkShizuku(allowInteractivePrompt);
        if (killerMode == 3)
            return ShizukuPlusUtils.checkShizuku(allowInteractivePrompt);
        // Root mode (1) avoids spawning a redundant probe `su` process; failure is detected directly.
        return killerMode == 1;
    }

    public static boolean killListOfApps(List<AppInfo> appList) {
        if (appList == null)
            return false;
        List<String> packages = new ArrayList<>(appList.size());
        for (AppInfo app : appList) {
            if (app != null && app.getPkgName() != null) {
                packages.add(app.getPkgName());
            }
        }
        return killListOfPackages(packages);
    }

    public static boolean killListOfPackages(List<String> packages) {
        return killListOfPackages(packages, true);
    }

    public static boolean killListOfPackages(List<String> packages, boolean allowInteractivePrompt) {
        KillOutcome outcome = executeBatch(packages, false, allowInteractivePrompt);
        if (outcome.success && outcome.killSelf) {
            selfDestruct();
        }
        return outcome.success;
    }

    /**
     * Executes kill + sleep in a single shell process for Combo actions, and sleeps
     * before triggering self-destruct if KillMyApps itself is included in the target list.
     */
    public static boolean killAndSleepPackages(List<String> packages) {
        KillOutcome outcome = executeBatch(packages, true, true);
        if (outcome.success && outcome.killSelf) {
            selfDestruct();
        }
        return outcome.success;
    }

    /**
     * Executes a batch kill (and optional sleep) without immediately killing this process,
     * allowing callers to update UI/widgets/broadcasts before calling {@link #selfDestruct()}.
     */
    public static KillOutcome executeBatch(List<String> packages, boolean includeSleep, boolean allowInteractivePrompt) {
        if (packages == null || App.settings == null)
            return new KillOutcome(false, false);
        int killerMode = App.settings.getInt(App.KILLER_MODE, 1);
        int killLevel = App.settings.getInt(App.KILLER_LEVEL, 1);

        if (!ensureShizukuAccessIfNeeded(killerMode, allowInteractivePrompt))
            return new KillOutcome(false, false, true);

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
            return new KillOutcome(false, false, true);
        }

        if (result == 0)
            return new KillOutcome(true, false);
        if (result == 1)
            return new KillOutcome(true, true);
        return new KillOutcome(false, false, killerMode == 1);
    }

    public static KillOutcome killAppOutcome(String pkgName) {
        if (pkgName == null || pkgName.isEmpty() || App.settings == null)
            return new KillOutcome(false, false);
        if (App.PACKAGE_NAME.equals(pkgName)) {
            return new KillOutcome(true, true);
        }

        int killerMode = App.settings.getInt(App.KILLER_MODE, 1);
        int killLevel = App.settings.getInt(App.KILLER_LEVEL, 1);

        if (!ensureShizukuAccessIfNeeded(killerMode, true))
            return new KillOutcome(false, false, true);

        boolean ok;
        if (killerMode == 1)
            ok = SuUtils.killApp(pkgName, killLevel);
        else if (killerMode == 2)
            ok = ShizukuUtils.killApp(pkgName, killLevel);
        else if (killerMode == 3)
            ok = ShizukuPlusUtils.killApp(pkgName, killLevel);
        else
            return new KillOutcome(false, false, true);
        return new KillOutcome(ok, false, killerMode == 1 && !ok);
    }

    public static boolean killApp(String pkgName) {
        KillOutcome outcome = killAppOutcome(pkgName);
        if (outcome.success && outcome.killSelf) {
            selfDestruct();
        }
        return outcome.success;
    }

    public static boolean sleep() {
        return sleep(true);
    }

    public static boolean sleep(boolean allowInteractivePrompt) {
        if (App.settings == null)
            return false;
        int killerMode = App.settings.getInt(App.KILLER_MODE, 1);
        if (!ensureShizukuAccessIfNeeded(killerMode, allowInteractivePrompt))
            return false;

        if (killerMode == 1)
            return SuUtils.sleep();
        if (killerMode == 2)
            return ShizukuUtils.sleep();
        if (killerMode == 3)
            return ShizukuPlusUtils.sleep();
        return false;
    }

    public static void selfDestruct() {
        try {
            ActivityManager activityManager = (ActivityManager) App.context.getSystemService(Context.ACTIVITY_SERVICE);
            if (activityManager != null) {
                List<ActivityManager.AppTask> appTasks = activityManager.getAppTasks();
                if (appTasks != null) {
                    for (ActivityManager.AppTask task : appTasks) {
                        if (task == null) continue;
                        try {
                            task.finishAndRemoveTask();
                        } catch (RuntimeException ignored) {
                        }
                    }
                }
            }
        } finally {
            android.os.Process.killProcess(android.os.Process.myPid());
        }
    }
}
