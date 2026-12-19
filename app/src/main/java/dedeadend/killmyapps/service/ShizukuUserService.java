package dedeadend.killmyapps.service;

import java.util.List;

import dedeadend.killmyapps.IKillAppService;
import dedeadend.killmyapps.util.KillCommandHelper;
import dedeadend.killmyapps.util.LogHelper;

public class ShizukuUserService extends IKillAppService.Stub {

    @Override
    public boolean killApp(String pkgName, int level) {
        String script = KillCommandHelper.buildSingleKillScript(pkgName, level);
        if (script == null) return false;
        return runScript(script) == 0;
    }

    @Override
    public int killListOfApps(List<String> packages, int level) {
        return runBatch(packages, level, false);
    }

    @Override
    public int killAndSleep(List<String> packages, int level) {
        return runBatch(packages, level, true);
    }

    @Override
    public boolean sleep() {
        return runScript(KillCommandHelper.CMD_SLEEP + "exit $?\n") == 0;
    }

    @Override
    public void destroy() {
        System.exit(0);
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
            process = new ProcessBuilder("sh").redirectErrorStream(true).start();
            return KillCommandHelper.executeProcess(process, script, true);
        } catch (Exception e) {
            LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.getMessage());
            return -1;
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }
}