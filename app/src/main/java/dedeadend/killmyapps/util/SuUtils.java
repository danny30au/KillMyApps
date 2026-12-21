package dedeadend.killmyapps.util;

import java.util.List;

public class SuUtils {

    public static boolean killApp(String pkgName, int level) {
        String script = KillCommandHelper.buildSingleKillScript(pkgName, level);
        if (script == null) return false;
        return runScript(script) == 0;
    }

    public static int killListOfPackages(List<String> packages, int level) {
        return KillCommandHelper.runBatch(packages, level, false, SuUtils::runScript);
    }

    public static int killAndSleepPackages(List<String> packages, int level) {
        return KillCommandHelper.runBatch(packages, level, true, SuUtils::runScript);
    }

    public static boolean sleep() {
        return runScript(KillCommandHelper.buildSleepScript()) == 0;
    }

    private static int runScript(String script) {
        try {
            Process process = new ProcessBuilder("su").redirectErrorStream(true).start();
            return KillCommandHelper.executeProcess(process, script, true);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LogHelper.create(LogHelper.TAG_SU, e.getMessage());
            return -1;
        } catch (Exception e) {
            LogHelper.create(LogHelper.TAG_SU, e.getMessage());
            return -1;
        }
    }
}