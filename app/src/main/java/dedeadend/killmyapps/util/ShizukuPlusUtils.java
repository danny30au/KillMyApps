package dedeadend.killmyapps.util;

import android.content.ComponentName;
import android.content.ServiceConnection;
import android.os.IBinder;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.IKillAppService;
import dedeadend.killmyapps.service.ShizukuUserService;
import rikka.shizuku.Shizuku;

public class ShizukuPlusUtils {

    private static final long TIMEOUT_SECONDS = 10;
    private static final Object BIND_LOCK = new Object();

    private static volatile IKillAppService killAppService;
    private static volatile CountDownLatch bindLatch;

    private static final Shizuku.UserServiceArgs userServiceArgs = new Shizuku.UserServiceArgs(
            new ComponentName(App.PACKAGE_NAME, ShizukuUserService.class.getName())
    )
            .daemon(false)
            .processNameSuffix("shizuku")
            .debuggable(false)
            .version(3);

    private static final ServiceConnection userServiceConnection = new ServiceConnection() {

        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            killAppService = IKillAppService.Stub.asInterface(binder);
            CountDownLatch latch = bindLatch;
            if (latch != null)
                latch.countDown();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            killAppService = null;
            CountDownLatch latch = bindLatch;
            bindLatch = null;
            if (latch != null)
                latch.countDown();
        }
    };

    public static boolean checkShizuku() {
        return ShizukuUtils.checkShizuku(LogHelper.TAG_SHIZUKU_PLUS);
    }

    private static boolean isServiceAlive() {
        IKillAppService service = killAppService;
        if (service == null)
            return false;

        IBinder binder = service.asBinder();
        return binder != null && binder.isBinderAlive();
    }

    private static boolean ensureServiceBound() {
        if (isServiceAlive())
            return true;

        CountDownLatch latch;
        synchronized (BIND_LOCK) {
            if (isServiceAlive())
                return true;

            latch = bindLatch;
            if (latch == null || latch.getCount() == 0) {
                if (!checkShizuku())
                    return false;

                latch = new CountDownLatch(1);
                bindLatch = latch;
                try {
                    Shizuku.bindUserService(userServiceArgs, userServiceConnection);
                } catch (Exception e) {
                    LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.getMessage());
                    if (bindLatch == latch) bindLatch = null;
                    return isServiceAlive();
                }
            }
        }
        try {
            return latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS) && isServiceAlive();
        } catch (Exception e) {
            LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.getMessage());
            return false;
        }
    }

    private static void invalidateService(IKillAppService service) {
        synchronized (BIND_LOCK) {
            if (killAppService == service) {
                killAppService = null;
                bindLatch = null;
            }
        }
    }

    public static boolean killApp(String pkgName, int level) {
        for (int attempt = 0; attempt < 2; attempt++) {
            if (!ensureServiceBound())
                return false;

            IKillAppService service = killAppService;
            if (service == null)
                continue;
            try {
                return service.killApp(pkgName, level);
            } catch (Exception e) {
                LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.getMessage());
                invalidateService(service);
            }
        }
        return false;
    }

    public static int killListOfPackages(List<String> packages, int level) {
        return runBatch(packages, level, false);
    }

    public static int killAndSleepPackages(List<String> packages, int level) {
        return runBatch(packages, level, true);
    }

    private static int runBatch(List<String> packages, int level, boolean includeSleep) {
        if (packages == null)
            return -1;
        if (packages.isEmpty() && !includeSleep)
            return 0;

        for (int attempt = 0; attempt < 2; attempt++) {
            if (!ensureServiceBound())
                return -1;

            IKillAppService service = killAppService;
            if (service == null)
                continue;
            try {
                return includeSleep
                        ? service.killAndSleep(packages, level)
                        : service.killListOfApps(packages, level);
            } catch (Exception e) {
                LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.getMessage());
                invalidateService(service);
            }
        }
        return -1;
    }

    public static boolean sleep() {
        for (int attempt = 0; attempt < 2; attempt++) {
            if (!ensureServiceBound())
                return false;

            IKillAppService service = killAppService;
            if (service == null)
                continue;
            try {
                return service.sleep();
            } catch (Exception e) {
                LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.getMessage());
                invalidateService(service);
            }
        }
        return false;
    }
}