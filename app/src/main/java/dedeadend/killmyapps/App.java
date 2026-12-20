package dedeadend.killmyapps;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.room.Room;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

import dedeadend.killmyapps.data.Database;
import dedeadend.killmyapps.util.AppListHelper;
import dedeadend.killmyapps.util.AutoKillHelper;

public class App extends Application {

    public static final String PACKAGE_NAME = "dedeadend.killmyapps";

    public static final String THEME_MODE = "themeMode";
    public static final String KILLER_MODE = "killerMode";
    public static final String KILLER_LEVEL = "killLevel";
    public static final String LIST_MODE = "listMode";
    public static final String SELECTION_MODE = "selectionMode";
    public static final String HIDE_KILL_MY_APPS = "hideKillMyApps";
    public static final String HIDE_DEFAULT_LAUNCHER = "hideDefaultLauncher";
    public static final String HIDE_DEFAULT_ALARM = "hideDefaultAlarm";
    public static final String HIDE_DEFAULT_KEYBOARD = "hideDefaultKeyboard";
    public static final String HIDE_DEFAULT_DIALER = "hideDefaultDialer";
    public static final String HIDE_DEFAULT_SMS = "hideDefaultSMS";
    public static final String HIDE_CRITICAL_SYSTEM_APPS = "hideCriticalSystemApps";
    public static final String SHOW_PKG_NAME = "showPkgName";
    public static final String CLICK_TO_APP_INFO = "clickToAppInfo";
    public static final String LONG_CLICK_TO_MENU = "longClickToMenu";
    public static final String SHOW_SCROLL_ANIMATION = "showScrollAnimation";
    public static final String SCREEN_OFF_AUTO_KILL = "screenOffAutoKill";
    public static final String SCREEN_OFF_AUTO_KILL_DELAY = "screenOffAutoKillDelay";
    public static final String SCREEN_OFF_AUTO_KILL_START_TIME = "screenOffAutoKillStartTime";
    public static final String SCHEDULED_AUTO_KILL = "scheduledTimeAutoKill";
    public static final String SCHEDULED_AUTO_KILL_HOUR = "scheduledTimeAutoKillHour";
    public static final String SCHEDULED_AUTO_KILL_MINUTE = "scheduledTimeAutoKillMinute";
    public static final String SCHEDULED_AUTO_KILL_DATE = "scheduledTimeAutoKillDate";

    public static volatile Database database;
    public static SharedPreferences settings;
    public static Context context;
    /** Pool for fast non-blocking PackageManager and backup I/O at background CPU priority. */
    public static ExecutorService executorService;
    /** Serialized single-thread executor for Room database reads and writes to avoid races. */
    public static ExecutorService dbExecutorService;
    /** Serialized single-thread executor dedicated to root/Shizuku shell and kill operations. */
    public static ExecutorService killExecutorService;
    /**
     * Single-thread executor at default priority for loads the user is actively waiting on
     * (e.g. the home app list). Background priority would let it be starved by the UI and
     * render threads during the CPU-contended cold start window.
     */
    public static ExecutorService uiLoadExecutorService;
    public static Handler handler;
    public static volatile boolean isFirstRun;
    private Locale lastLocale;

    @Override
    public void onCreate() {
        super.onCreate();
        context = getApplicationContext();
        handler = new Handler(Looper.getMainLooper());
        if (!getPackageName().equals(Application.getProcessName())) {
            return;
        }
        settings = getSharedPreferences("settings", MODE_PRIVATE);
        lastLocale = getResources().getConfiguration().getLocales().get(0);
        // Apply night mode before MainActivity inflates to avoid cold-boot recreation & flash.
        setAppThemeMode();
        database = Room.databaseBuilder(context, Database.class, "database").build();
        executorService = Executors.newFixedThreadPool(2, new BackgroundThreadFactory("kma-io-"));
        dbExecutorService = Executors.newSingleThreadExecutor(new BackgroundThreadFactory("kma-db-"));
        killExecutorService = Executors.newSingleThreadExecutor(new BackgroundThreadFactory("kma-kill-"));
        uiLoadExecutorService = Executors.newSingleThreadExecutor(
                new BackgroundThreadFactory("kma-ui-", Process.THREAD_PRIORITY_DEFAULT));
        isFirstRun = settings.getBoolean("isFirstRun", true);
        if (isFirstRun)
            settings.edit().putBoolean("isFirstRun", false).apply();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        Locale currentLocale = newConfig.getLocales().get(0);
        if (currentLocale != null && !currentLocale.equals(lastLocale)) {
            lastLocale = currentLocale;
            AppListHelper.clearCaches();
        }
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // UI_HIDDEN fires every time the user briefly leaves (e.g. to App Info) — keep the
        // label/icon caches then so returning doesn't reload every icon. Only drop them once
        // the process is actually in the background LRU list and at risk of being reclaimed.
        if (level >= TRIM_MEMORY_BACKGROUND) {
            AppListHelper.clearCaches();
        }
    }

    public static void setAppThemeMode() {
        int themeMode = settings.getInt(THEME_MODE, 0);
        int desiredMode;
        if (themeMode == 1)
            desiredMode = AppCompatDelegate.MODE_NIGHT_NO;
        else if (themeMode == 2)
            desiredMode = AppCompatDelegate.MODE_NIGHT_YES;
        else
            desiredMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        if (AppCompatDelegate.getDefaultNightMode() != desiredMode)
            AppCompatDelegate.setDefaultNightMode(desiredMode);
    }

    public static void initAutoKillServices() {
        if (settings.getBoolean(SCREEN_OFF_AUTO_KILL, false)) {
            boolean hasNotificationPermission = true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                hasNotificationPermission = ContextCompat.checkSelfPermission(
                        context,
                        android.Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED;
            }
            if (hasNotificationPermission)
                AutoKillHelper.enableScreenOffKill();
            else
                AutoKillHelper.disableScreenOffKill();
        } else {
            AutoKillHelper.disableScreenOffKill();
        }
        if (settings.getBoolean(SCHEDULED_AUTO_KILL, false))
            AutoKillHelper.initializeScheduledKill();
        else
            AutoKillHelper.disableScheduledKill();
    }

    private static final class BackgroundThreadFactory implements ThreadFactory {
        private final String prefix;
        private final int priority;
        private final AtomicInteger counter = new AtomicInteger(1);

        BackgroundThreadFactory(String prefix) {
            this(prefix, Process.THREAD_PRIORITY_BACKGROUND);
        }

        BackgroundThreadFactory(String prefix, int priority) {
            this.prefix = prefix;
            this.priority = priority;
        }

        @Override
        public Thread newThread(@NonNull Runnable r) {
            Thread t = new Thread(() -> {
                Process.setThreadPriority(priority);
                r.run();
            }, prefix + counter.getAndIncrement());
            t.setDaemon(false);
            return t;
        }
    }
}