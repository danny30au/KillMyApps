package dedeadend.killmyapps.util;

import android.content.ComponentName;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Looper;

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

    private static Shizuku.UserServiceArgs createUserServiceArgs() {
        String pkgName = App.context != null ? App.context.getPackageName() : App.PACKAGE_NAME;
        return new Shizuku.UserServiceArgs(
                new ComponentName(pkgName, ShizukuUserService.class.getName())
        )
                .daemon(false)
                .processNameSuffix("shizuku")
                .debuggable(false)
                .version(3);
    }

    private static ServiceConnection activeConnection;

    private static ServiceConnection createServiceConnection() {
        return new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder binder) {
                synchronized (BIND_LOCK) {
                    if (activeConnection != this) {
                        return;
                    }
                    killAppService = IKillAppService.Stub.asInterface(binder);
                    CountDownLatch latch = bindLatch;
                    bindLatch = null;
                    if (latch != null) {
                        latch.countDown();
                    }
                }
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                synchronized (BIND_LOCK) {
                    if (activeConnection != this) {
                        return;
                    }
                    killAppService = null;
                    CountDownLatch latch = bindLatch;
                    bindLatch = null;
                    if (latch != null) {
                        latch.countDown();
                    }
                }
            }
        };
    }

    public static boolean checkShizuku() {
        return checkShizuku(true);
    }

    public static boolean checkShizuku(boolean allowInteractivePrompt) {
        return ShizukuUtils.checkShizuku(LogHelper.TAG_SHIZUKU_PLUS, allowInteractivePrompt);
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

        if (Looper.myLooper() == Looper.getMainLooper()) {
            LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, "ensureServiceBound called on main thread");
            return false;
        }

        CountDownLatch latch;
        synchronized (BIND_LOCK) {
            if (isServiceAlive())
                return true;

            latch = bindLatch;
            if (latch == null || latch.getCount() == 0) {
                if (!checkShizuku(false))
                    return false;

                latch = new CountDownLatch(1);
                bindLatch = latch;
                ServiceConnection connection = createServiceConnection();
                activeConnection = connection;
                try {
                    Shizuku.bindUserService(createUserServiceArgs(), connection);
                } catch (Exception e) {
                    LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.getMessage());
                    if (activeConnection == connection) {
                        activeConnection = null;
                    }
                    if (bindLatch == latch) {
                        bindLatch = null;
                    }
                    return isServiceAlive();
                }
            }
        }
        try {
            boolean connected = latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!connected) {
                clearPendingBind(latch);
                return isServiceAlive();
            }
            return isServiceAlive();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            clearPendingBind(latch);
            LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.getMessage());
            return false;
        } catch (Exception e) {
            clearPendingBind(latch);
            LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.getMessage());
            return false;
        }
    }

    private static void clearPendingBind(CountDownLatch latch) {
        ServiceConnection staleConnection = null;
        synchronized (BIND_LOCK) {
            if (bindLatch == latch) {
                bindLatch = null;
                staleConnection = activeConnection;
                activeConnection = null;
            }
        }
        if (staleConnection != null) {
            try {
                Shizuku.unbindUserService(createUserServiceArgs(), staleConnection, false);
            } catch (Exception ignored) {
            }
        }
    }

    private static void invalidateService(IKillAppService service) {
        ServiceConnection staleConnection = null;
        synchronized (BIND_LOCK) {
            if (killAppService == service) {
                killAppService = null;
                bindLatch = null;
                staleConnection = activeConnection;
                activeConnection = null;
            }
        }
        if (staleConnection != null) {
            try {
                Shizuku.unbindUserService(createUserServiceArgs(), staleConnection, false);
            } catch (Exception ignored) {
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