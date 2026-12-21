package dedeadend.killmyapps.service;

import android.util.Log;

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
        return KillCommandHelper.runBatch(packages, level, false, ShizukuUserService::runScript);
    }

    @Override
    public int killAndSleep(List<String> packages, int level) {
        return KillCommandHelper.runBatch(packages, level, true, ShizukuUserService::runScript);
    }

    @Override
    public boolean sleep() {
        return runScript(KillCommandHelper.buildSleepScript()) == 0;
    }

    @Override
    public void destroy() {
        System.exit(0);
    }

    private static int runScript(String script) {
        try {
            Process process = new ProcessBuilder("sh").redirectErrorStream(true).start();
            return KillCommandHelper.executeProcess(process, script, true);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (e.getMessage() != null) {
                Log.w(LogHelper.TAG_SHIZUKU_PLUS, e.getMessage());
            }
            return -1;
        } catch (Exception e) {
            if (e.getMessage() != null) {
                Log.w(LogHelper.TAG_SHIZUKU_PLUS, e.getMessage());
            }
            return -1;
        }
    }
}