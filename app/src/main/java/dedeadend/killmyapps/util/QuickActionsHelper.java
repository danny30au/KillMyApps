package dedeadend.killmyapps.util;

import java.util.List;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.data.Killer;

public class QuickActionsHelper {

    public static final int ACTION_KILL = 1;
    public static final int ACTION_SLEEP = 2;
    public static final int ACTION_COMBO = 3;

    public static final String STATUS_ALL_DEAD = "All Dead";
    public static final String STATUS_FAILED = "Failed";
    public static final String STATUS_SLEPT = "Slept";
    public static final String STATUS_KILLING = "Killing...";
    public static final String STATUS_SLEEPING = "Sleeping...";

    public interface Callback {
        void onComplete(Result result);
    }

    public static class Result {
        public final boolean success;
        public final String status;
        public final boolean killSelf;

        public Result(boolean success, String status) {
            this(success, status, false);
        }

        public Result(boolean success, String status, boolean killSelf) {
            this.success = success;
            this.status = status;
            this.killSelf = killSelf;
        }
    }

    public static void runAsync(int action, Callback callback) {
        runAsync(action, callback, true);
    }

    public static void runAsync(int action, Callback callback, boolean allowInteractivePrompt) {
        App.killExecutorService.execute(() -> {
            Result result = null;
            try {
                result = execute(action, allowInteractivePrompt);
            } catch (Exception e) {
                LogHelper.create(LogHelper.TAG_QUICK_ACTIONS, e.getMessage());
                result = new Result(false, STATUS_FAILED);
            } finally {
                final Result finalResult = result != null ? result : new Result(false, STATUS_FAILED);
                App.handler.post(() -> {
                    if (callback != null) {
                        callback.onComplete(finalResult);
                    }
                    if (finalResult.killSelf) {
                        App.handler.postDelayed(Killer::selfDestruct, 300L);
                    }
                });
            }
        });
    }

    private static Result execute(int action, boolean allowInteractivePrompt) {
        if (action == ACTION_KILL) {
            List<String> packages = AppListHelper.getFilteredPackageNames(App.context, true);
            int targetCount = 0;
            for (String pkg : packages) {
                if (App.PACKAGE_NAME.equals(pkg) || KillCommandHelper.isSafePackageName(pkg)) {
                    targetCount++;
                }
            }
            if (targetCount == 0)
                return new Result(true, STATUS_ALL_DEAD);
            Killer.KillOutcome outcome = Killer.executeBatch(packages, false, allowInteractivePrompt);
            if (!outcome.success)
                return new Result(false, STATUS_FAILED);
            return new Result(true, targetCount + " Dead", outcome.killSelf);
        }
        if (action == ACTION_COMBO) {
            List<String> packages = AppListHelper.getFilteredPackageNames(App.context, true);
            Killer.KillOutcome outcome = Killer.executeBatch(packages, true, allowInteractivePrompt);
            return outcome.success
                    ? new Result(true, STATUS_SLEPT, outcome.killSelf)
                    : new Result(false, STATUS_FAILED);
        }
        if (action == ACTION_SLEEP) {
            return Killer.sleep(allowInteractivePrompt)
                    ? new Result(true, STATUS_SLEPT)
                    : new Result(false, STATUS_FAILED);
        }
        return new Result(false, STATUS_FAILED);
    }
}
