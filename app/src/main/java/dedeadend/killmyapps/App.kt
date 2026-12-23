package dedeadend.killmyapps

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.appcompat.app.AppCompatDelegate
import dedeadend.killmyapps.data.Database
import dedeadend.killmyapps.util.AppListHelper
import dedeadend.killmyapps.util.AutoKillHelper
import dedeadend.killmyapps.util.ShizukuPlusUtils
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class App : Application() {

    private var lastLocale: Locale? = null
    private var lastNightMode: Int = 0

    override fun onCreate() {
        super.onCreate()
        val appContext = applicationContext
        context = appContext
        handler = Handler(Looper.getMainLooper())
        if (packageName != getProcessName()) {
            return
        }
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        settings = prefs
        autoKillState = getSharedPreferences("auto_kill_state", MODE_PRIVATE)
        when (prefs.getInt(KILLER_MODE, 1)) {
            0 -> prefs.edit().putInt(KILLER_MODE, 1).apply()
            2 -> prefs.edit().putInt(KILLER_MODE, 3).apply()
        }
        if (prefs.contains(SCREEN_OFF_AUTO_KILL_START_TIME) ||
            prefs.contains(SCREEN_OFF_AUTO_KILL_START_ELAPSED) ||
            prefs.contains(SCHEDULED_AUTO_KILL_DATE)
        ) {
            prefs.edit()
                .remove(SCREEN_OFF_AUTO_KILL_START_TIME)
                .remove(SCREEN_OFF_AUTO_KILL_START_ELAPSED)
                .remove(SCHEDULED_AUTO_KILL_DATE)
                .apply()
        }
        val config = resources.configuration
        lastLocale = config.locales.get(0)
        lastNightMode = config.uiMode and Configuration.UI_MODE_NIGHT_MASK
        // Apply night mode before MainActivity inflates to avoid cold-boot recreation & flash.
        setAppThemeMode()
        database = Database.create(appContext)
        executorService = createIdleTimeoutPool(2, BackgroundThreadFactory("kma-io-"))
        dbExecutorService = createIdleTimeoutPool(1, BackgroundThreadFactory("kma-db-"))
        killExecutorService = createIdleTimeoutPool(1, BackgroundThreadFactory("kma-kill-"))
        uiLoadExecutorService = createIdleTimeoutPool(
            1,
            BackgroundThreadFactory("kma-ui-", Process.THREAD_PRIORITY_DEFAULT)
        )
        isFirstRun = prefs.getBoolean("isFirstRun", true)
    }

    private fun createIdleTimeoutPool(poolSize: Int, factory: ThreadFactory): ExecutorService {
        return ThreadPoolExecutor(
            poolSize,
            poolSize,
            60L,
            TimeUnit.SECONDS,
            LinkedBlockingQueue(),
            factory
        ).apply {
            allowCoreThreadTimeOut(true)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val currentLocale = newConfig.locales.get(0)
        val currentNightMode = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val localeChanged = currentLocale != null && currentLocale != lastLocale
        val nightModeChanged = currentNightMode != lastNightMode
        if (localeChanged || nightModeChanged) {
            if (currentLocale != null) {
                lastLocale = currentLocale
            }
            lastNightMode = currentNightMode
            AppListHelper.clearCaches()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // UI_HIDDEN fires every time the user briefly leaves (e.g. to App Info) — keep the
        // label/icon caches then so returning doesn't reload every icon. Only drop them once
        // the process is actually in the background LRU list and at risk of being reclaimed.
        if (level >= TRIM_MEMORY_BACKGROUND) {
            AppListHelper.clearCaches()
            val ioExecutor = executorService
            if (ioExecutor != null) {
                ioExecutor.execute { ShizukuPlusUtils.unbindService() }
            } else {
                ShizukuPlusUtils.unbindService()
            }
        }
    }

    private class BackgroundThreadFactory(
        private val prefix: String,
        private val priority: Int = Process.THREAD_PRIORITY_BACKGROUND
    ) : ThreadFactory {
        private val counter = AtomicInteger(1)

        override fun newThread(r: Runnable): Thread {
            return Thread({
                Process.setThreadPriority(priority)
                r.run()
            }, prefix + counter.getAndIncrement()).apply {
                isDaemon = false
            }
        }
    }

    companion object {
        const val PACKAGE_NAME = "dedeadend.killmyapps"

        const val THEME_MODE = "themeMode"
        const val KILLER_MODE = "killerMode"
        const val KILLER_LEVEL = "killLevel"
        const val LIST_MODE = "listMode"
        const val SELECTION_MODE = "selectionMode"
        const val HIDE_KILL_MY_APPS = "hideKillMyApps"
        const val HIDE_DEFAULT_LAUNCHER = "hideDefaultLauncher"
        const val HIDE_DEFAULT_ALARM = "hideDefaultAlarm"
        const val HIDE_DEFAULT_KEYBOARD = "hideDefaultKeyboard"
        const val HIDE_DEFAULT_DIALER = "hideDefaultDialer"
        const val HIDE_DEFAULT_SMS = "hideDefaultSMS"
        const val HIDE_CRITICAL_SYSTEM_APPS = "hideCriticalSystemApps"
        const val SHOW_PKG_NAME = "showPkgName"
        const val CLICK_TO_APP_INFO = "clickToAppInfo"
        const val LONG_CLICK_TO_MENU = "longClickToMenu"
        const val SHOW_SCROLL_ANIMATION = "showScrollAnimation"
        const val SCREEN_OFF_AUTO_KILL = "screenOffAutoKill"
        const val SCREEN_OFF_AUTO_KILL_DELAY = "screenOffAutoKillDelay"
        const val SCREEN_OFF_AUTO_KILL_START_TIME = "screenOffAutoKillStartTime"
        const val SCREEN_OFF_AUTO_KILL_START_ELAPSED = "screenOffAutoKillStartElapsed"
        const val SCHEDULED_AUTO_KILL = "scheduledTimeAutoKill"
        const val SCHEDULED_AUTO_KILL_HOUR = "scheduledTimeAutoKillHour"
        const val SCHEDULED_AUTO_KILL_MINUTE = "scheduledTimeAutoKillMinute"
        const val SCHEDULED_AUTO_KILL_DATE = "scheduledTimeAutoKillDate"

        @JvmField
        @Volatile
        var database: Database? = null

        @JvmField
        var settings: SharedPreferences? = null

        /** Un-backed-up runtime state for boot/day-scoped auto-kill tracking. */
        @JvmField
        var autoKillState: SharedPreferences? = null

        @JvmField
        var context: Context? = null

        /** Pool for fast non-blocking PackageManager and backup I/O at background CPU priority. */
        @JvmField
        var executorService: ExecutorService? = null

        /** Serialized single-thread executor for Room database reads and writes to avoid races. */
        @JvmField
        var dbExecutorService: ExecutorService? = null

        /** Serialized single-thread executor dedicated to root/Shizuku shell and kill operations. */
        @JvmField
        var killExecutorService: ExecutorService? = null

        /**
         * Single-thread executor at default priority for loads the user is actively waiting on
         * (e.g. the home app list). Background priority would let it be starved by the UI and
         * render threads during the CPU-contended cold start window.
         */
        @JvmField
        var uiLoadExecutorService: ExecutorService? = null

        @JvmField
        var handler: Handler? = null

        @JvmField
        @Volatile
        var isFirstRun: Boolean = false

        /** Marks first run as consumed only once the main UI actually opens. */
        @JvmStatic
        fun consumeFirstRun(): Boolean {
            if (!isFirstRun) return false
            isFirstRun = false
            settings?.edit()?.putBoolean("isFirstRun", false)?.apply()
            return true
        }

        @JvmStatic
        fun setAppThemeMode() {
            val prefs = settings ?: return
            val desiredMode = when (prefs.getInt(THEME_MODE, 0)) {
                1 -> AppCompatDelegate.MODE_NIGHT_NO
                2 -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
            if (AppCompatDelegate.getDefaultNightMode() != desiredMode) {
                AppCompatDelegate.setDefaultNightMode(desiredMode)
            }
        }

        @JvmStatic
        fun initAutoKillServices() {
            AutoKillHelper.initializeFromSettings(false)
        }

        @JvmStatic
        fun initAutoKillServicesAfterRestore() {
            AutoKillHelper.initializeFromSettings(true)
        }
    }
}
