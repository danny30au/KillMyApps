package dedeadend.killmyapps.util;

import java.util.List;

public class SuUtils {

    public static boolean checkSU() {
        Process process = null;
        try {
            process = new ProcessBuilder("su").redirectErrorStream(true).start();
            return KillCommandHelper.executeProcess(process, "exit\n", true) == 0;
        } catch (Exception e) {
            LogHelper.create(LogHelper.TAG_SU, e.getMessage());
            return false;
        } finally {
            if (process != null && process.isAlive())
                process.destroyForcibly();
        }
    }

    public static boolean killApp(String pkgName, int level) {
        String script = KillCommandHelper.buildSingleKillScript(pkgName, level);
        if (script == null) return false;
        return runScript(script) == 0;
    }

    public static int killListOfPackages(List<String> packages, int level) {
        return runBatch(packages, level, false);
    }

    public static int killAndSleepPackages(List<String> packages, int level) {
        return runBatch(packages, level, true);
    }

    public static boolean sleep() {
        return runScript(KillCommandHelper.CMD_SLEEP + "exit $?\n") == 0;
    }

    private static int runBatch(List<String> packages, int level, boolean includeSleep) {
        if (packages == null) return -1;
        KillCommandHelper.BatchScript batch = KillCommandHelper.buildBatchScript(packages, level, includeSleep);
        if (batch.targetCount == 0 && !includeSleep) {
            return batch.killSelf ? 1 : 0;
        }
        if (batch.script.isEmpty()) {
            return batch.killSelf ? 1 : 0;
        }
        int exitCode = runScript(batch.script);
        if (exitCode != 0) return -1;
        return batch.killSelf ? 1 : 0;
    }

    private static int runScript(String script) {
        Process process = null;
        try {
            process = new ProcessBuilder("su").redirectErrorStream(true).start();
            return KillCommandHelper.executeProcess(process, script, true);
        } catch (Exception e) {
            LogHelper.create(LogHelper.TAG_SU, e.getMessage());
            return -1;
        } finally {
            if (process != null && process.isAlive())
                process.destroyForcibly();
        }
    }
}