package dedeadend.killmyapps.util;

import android.content.pm.PackageManager;
import android.os.Looper;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import rikka.shizuku.Shizuku;

public class ShizukuUtils {

    private static final long TIMEOUT_SECONDS = 30;
    private static final int SHIZUKU_REQ_CODE = 1001;

    public static boolean checkShizuku() {
        return checkShizuku(LogHelper.TAG_SHIZUKU, true);
    }

    public static boolean checkShizuku(boolean allowInteractivePrompt) {
        return checkShizuku(LogHelper.TAG_SHIZUKU, allowInteractivePrompt);
    }

    static boolean checkShizuku(String logTag, boolean allowInteractivePrompt) {
        try {
            if (!Shizuku.pingBinder())
                return false;

            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED)
                return true;

            if (!allowInteractivePrompt)
                return false;

            if (Looper.myLooper() == Looper.getMainLooper()) {
                LogHelper.create(logTag, "checkShizuku called on main thread while awaiting permission");
                return false;
            }

            CountDownLatch permissionLatch = new CountDownLatch(1);
            AtomicInteger grantResult = new AtomicInteger(PackageManager.PERMISSION_DENIED);

            Shizuku.OnRequestPermissionResultListener listener = (requestCode, result) -> {
                if (requestCode == SHIZUKU_REQ_CODE) {
                    grantResult.set(result);
                    permissionLatch.countDown();
                }
            };

            Shizuku.addRequestPermissionResultListener(listener);
            try {
                if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED)
                    return true;

                Shizuku.requestPermission(SHIZUKU_REQ_CODE);
                if (!permissionLatch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                    return false;

                return grantResult.get() == PackageManager.PERMISSION_GRANTED
                        && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
            } finally {
                Shizuku.removeRequestPermissionResultListener(listener);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LogHelper.create(logTag, e.getMessage());
            return false;
        } catch (Exception e) {
            LogHelper.create(logTag, e.getMessage());
            return false;
        }
    }

    public static boolean killApp(String pkgName, int level) {
        String script = KillCommandHelper.buildSingleKillScript(pkgName, level);
        if (script == null) return false;
        return runScript(script) == 0;
    }

    public static int killListOfPackages(List<String> packages, int level) {
        return KillCommandHelper.runBatch(packages, level, false, ShizukuUtils::runScript);
    }

    public static int killAndSleepPackages(List<String> packages, int level) {
        return KillCommandHelper.runBatch(packages, level, true, ShizukuUtils::runScript);
    }

    public static boolean sleep() {
        return runScript(KillCommandHelper.buildSleepScript()) == 0;
    }

    private static int runScript(String script) {
        try {
            Process process = Shizuku.newProcess(new String[]{"sh"}, null, null);
            return KillCommandHelper.executeProcess(process, script, false);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LogHelper.create(LogHelper.TAG_SHIZUKU, e.getMessage());
            return -1;
        } catch (Exception e) {
            LogHelper.create(LogHelper.TAG_SHIZUKU, e.getMessage());
            return -1;
        }
    }
}