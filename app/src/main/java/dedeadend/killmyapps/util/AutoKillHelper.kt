package dedeadend.killmyapps.util

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import dedeadend.killmyapps.App
import dedeadend.killmyapps.data.Killer
import dedeadend.killmyapps.receiver.AutoKillReceiver
import dedeadend.killmyapps.service.AutoKillService
import java.util.Calendar
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

object AutoKillHelper {

    private val STATE_LOCK = Any()
    private val SCREEN_OFF_KILL_GENERATION = AtomicLong()
    private val SCHEDULED_KILL_GENERATION = AtomicLong()
    private val SCHEDULED_KILL_IN_PROGRESS = AtomicBoolean()

    @JvmStatic
    fun hasNotificationPermission(): Boolean {
        val ctx = App.context ?: return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    @JvmStatic
    fun syncServiceState() {
        syncServiceState(null)
    }

    private fun syncServiceState(serviceAction: String?) {
        try {
            val settings = App.settings ?: return
            val ctx = App.context ?: return
            val serviceIntent = Intent(ctx, AutoKillService::class.java)
            val shouldRunService = settings.getBoolean(App.SCREEN_OFF_AUTO_KILL, false) ||
                settings.getBoolean(App.SCHEDULED_AUTO_KILL, false)
            val hasNotificationPermission = hasNotificationPermission()

            if (!shouldRunService || !hasNotificationPermission) {
                ctx.stopService(serviceIntent)
                return
            }

            if (serviceAction != null) {
                serviceIntent.action = serviceAction
            }
            ContextCompat.startForegroundService(ctx, serviceIntent)
        } catch (e: RuntimeException) {
            LogHelper.create(LogHelper.TAG_AUTO_KILL, e.message)
        }
    }

    @JvmStatic
    fun initializeFromSettings(skipScheduledFallback: Boolean) {
        synchronized(STATE_LOCK) {
            val settings = App.settings ?: return
            val ctx = App.context ?: return
            val hasNotificationPermission = hasNotificationPermission()

            val screenOffEnabled = settings.getBoolean(App.SCREEN_OFF_AUTO_KILL, false)
            var serviceAction: String? = null
            if (!screenOffEnabled || !hasNotificationPermission) {
                invalidateScreenOffKill()
                AutoKillReceiver.cancelScreenOffAlarm(ctx)
                clearScreenOffStartTime()
                serviceAction = AutoKillService.ACTION_CANCEL_SCREEN_OFF_KILL
            }

            val scheduledEnabled = settings.getBoolean(App.SCHEDULED_AUTO_KILL, false)
            if (scheduledEnabled && hasNotificationPermission) {
                if (skipScheduledFallback) {
                    SCHEDULED_KILL_GENERATION.incrementAndGet()
                    updateScheduledKillDateForCurrentSettings()
                }
                AutoKillReceiver.scheduleDailyAlarm(ctx)
                if (skipScheduledFallback && serviceAction == null) {
                    serviceAction = AutoKillService.ACTION_SKIP_SCHEDULED_FALLBACK
                }
            } else {
                AutoKillReceiver.cancelDailyAlarm(ctx)
                resetScheduledKillDate()
            }

            syncServiceState(serviceAction)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun executeScreenOffKill(onComplete: Runnable?, postOnMain: Boolean = true) {
        val generation = SCREEN_OFF_KILL_GENERATION.get()
        executeKill(
            canStart = {
                generation == SCREEN_OFF_KILL_GENERATION.get() &&
                    App.settings?.getBoolean(App.SCREEN_OFF_AUTO_KILL, false) == true
            },
            onAttemptFinished = null,
            onComplete = onComplete,
            postOnMain = postOnMain
        )
    }

    @JvmStatic
    fun invalidateScreenOffKill() {
        SCREEN_OFF_KILL_GENERATION.incrementAndGet()
    }

    @JvmStatic
    fun clearScreenOffStartTime() {
        val state = App.autoKillState ?: return
        if (state.contains(App.SCREEN_OFF_AUTO_KILL_START_ELAPSED) ||
            state.contains(App.SCREEN_OFF_AUTO_KILL_START_TIME)
        ) {
            state.edit()
                .remove(App.SCREEN_OFF_AUTO_KILL_START_ELAPSED)
                .remove(App.SCREEN_OFF_AUTO_KILL_START_TIME)
                .apply()
        }
    }

    private fun executeKill(
        canStart: () -> Boolean,
        onAttemptFinished: ((Boolean) -> Unit)?,
        onComplete: Runnable?,
        postOnMain: Boolean
    ) {
        val executor = App.killExecutorService
        if (executor == null) {
            if (onComplete != null) {
                if (postOnMain) {
                    App.handler?.post(onComplete)
                } else {
                    onComplete.run()
                }
            }
            return
        }
        executor.execute {
            try {
                if (canStart()) {
                    val ctx = App.context
                    val succeeded = if (ctx == null) {
                        false
                    } else {
                        val packages = AppListHelper.getFilteredPackageNames(ctx, true)
                        packages.isEmpty() || Killer.killListOfPackages(packages, false)
                    }
                    onAttemptFinished?.invoke(succeeded)
                }
            } catch (e: Exception) {
                LogHelper.create(LogHelper.TAG_AUTO_KILL, e.message)
            } finally {
                if (onComplete != null) {
                    if (postOnMain) {
                        App.handler?.post(onComplete)
                    } else {
                        onComplete.run()
                    }
                }
            }
        }
    }

    @JvmStatic
    fun executeScheduledKillFromAlarm(onFinished: Runnable?) {
        executeScheduledKill(onlyIfMissed = false, fromAlarm = true, postOnMain = false, onFinished = onFinished)
    }

    @JvmStatic
    fun executeScheduledKill(onFinished: Runnable?) {
        executeScheduledKill(onlyIfMissed = false, fromAlarm = false, postOnMain = true, onFinished = onFinished)
    }

    @JvmStatic
    fun executeScheduledKillIfMissedToday() {
        executeScheduledKill(onlyIfMissed = true, fromAlarm = false, postOnMain = true, onFinished = null)
    }

    private fun executeScheduledKill(
        onlyIfMissed: Boolean,
        fromAlarm: Boolean,
        postOnMain: Boolean,
        onFinished: Runnable?
    ) {
        val settings = App.settings
        if (settings == null) {
            onFinished?.run()
            return
        }
        val generation = SCHEDULED_KILL_GENERATION.get()
        // If an alarm for a late-evening slot (e.g., 23:30) arrives after midnight (e.g., 00:05),
        // it belongs to yesterday's date so tonight's upcoming alarm is not skipped.
        val targetDateKey = if (fromAlarm && !hasScheduledTimePassed()) {
            getDateKeyWithDayOffset(-1)
        } else {
            getTodayDateKey()
        }

        if (!settings.getBoolean(App.SCHEDULED_AUTO_KILL, false) ||
            isScheduledKillExecutedFor(targetDateKey) ||
            (onlyIfMissed && !hasScheduledTimePassed())
        ) {
            onFinished?.run()
            return
        }

        if (!SCHEDULED_KILL_IN_PROGRESS.compareAndSet(false, true)) {
            onFinished?.run()
            return
        }

        try {
            executeKill(
                canStart = {
                    generation == SCHEDULED_KILL_GENERATION.get() &&
                        App.settings?.getBoolean(App.SCHEDULED_AUTO_KILL, false) == true &&
                        !isScheduledKillExecutedFor(targetDateKey)
                },
                onAttemptFinished = { succeeded ->
                    if (succeeded) {
                        synchronized(STATE_LOCK) {
                            if (generation == SCHEDULED_KILL_GENERATION.get()) {
                                markScheduledKillExecutedFor(targetDateKey)
                            }
                        }
                    }
                },
                onComplete = Runnable { finishScheduledKill(onFinished) },
                postOnMain = postOnMain
            )
        } catch (e: RuntimeException) {
            LogHelper.create(LogHelper.TAG_AUTO_KILL, e.message)
            finishScheduledKill(onFinished)
        }
    }

    private fun finishScheduledKill(onFinished: Runnable?) {
        SCHEDULED_KILL_IN_PROGRESS.set(false)
        onFinished?.run()
    }

    private fun hasScheduledTimePassed(): Boolean {
        val settings = App.settings ?: return false
        val targetTime = Calendar.getInstance()
        val nowMillis = targetTime.timeInMillis
        targetTime.set(Calendar.HOUR_OF_DAY, settings.getInt(App.SCHEDULED_AUTO_KILL_HOUR, 3))
        targetTime.set(Calendar.MINUTE, settings.getInt(App.SCHEDULED_AUTO_KILL_MINUTE, 30))
        targetTime.set(Calendar.SECOND, 0)
        targetTime.set(Calendar.MILLISECOND, 0)
        return nowMillis >= targetTime.timeInMillis
    }

    private fun isScheduledKillExecutedFor(dateKey: Int): Boolean {
        return App.autoKillState?.getInt(App.SCHEDULED_AUTO_KILL_DATE, 0) == dateKey
    }

    private fun markScheduledKillExecutedFor(dateKey: Int) {
        App.autoKillState?.edit()?.putInt(App.SCHEDULED_AUTO_KILL_DATE, dateKey)?.apply()
    }

    private fun markScheduledKillExecutedToday() {
        markScheduledKillExecutedFor(getTodayDateKey())
    }

    @JvmStatic
    fun resetScheduledKillDate() {
        SCHEDULED_KILL_GENERATION.incrementAndGet()
        clearScheduledKillDateIfPresent()
    }

    @JvmStatic
    fun onScheduledSettingsChanged(enabled: Boolean) {
        synchronized(STATE_LOCK) {
            SCHEDULED_KILL_GENERATION.incrementAndGet()
            val ctx = App.context
            if (enabled && hasNotificationPermission() && ctx != null) {
                updateScheduledKillDateForCurrentSettings()
                AutoKillReceiver.scheduleDailyAlarm(ctx)
            } else {
                if (ctx != null) AutoKillReceiver.cancelDailyAlarm(ctx)
                clearScheduledKillDateIfPresent()
            }
            syncServiceState(AutoKillService.ACTION_SKIP_SCHEDULED_FALLBACK)
        }
    }

    private fun updateScheduledKillDateForCurrentSettings() {
        val settings = App.settings ?: return
        if (settings.getBoolean(App.SCHEDULED_AUTO_KILL, false) && hasScheduledTimePassed()) {
            markScheduledKillExecutedToday()
        } else {
            clearScheduledKillDateIfPresent()
        }
    }

    private fun clearScheduledKillDateIfPresent() {
        val state = App.autoKillState ?: return
        if (state.contains(App.SCHEDULED_AUTO_KILL_DATE)) {
            state.edit().remove(App.SCHEDULED_AUTO_KILL_DATE).apply()
        }
    }

    private fun getTodayDateKey(): Int = getDateKeyWithDayOffset(0)

    private fun getDateKeyWithDayOffset(dayOffset: Int): Int {
        val cal = Calendar.getInstance()
        if (dayOffset != 0) {
            cal.add(Calendar.DAY_OF_YEAR, dayOffset)
        }
        return cal.get(Calendar.YEAR) * 10000 +
            (cal.get(Calendar.MONTH) + 1) * 100 +
            cal.get(Calendar.DAY_OF_MONTH)
    }

    @JvmStatic
    fun enableScreenOffKill() {
        synchronized(STATE_LOCK) {
            syncServiceState(AutoKillService.ACTION_SKIP_SCHEDULED_FALLBACK)
        }
    }

    @JvmStatic
    fun disableScreenOffKill() {
        synchronized(STATE_LOCK) {
            invalidateScreenOffKill()
            App.context?.let { AutoKillReceiver.cancelScreenOffAlarm(it) }
            clearScreenOffStartTime()
            syncServiceState(AutoKillService.ACTION_CANCEL_SCREEN_OFF_KILL)
        }
    }

    @JvmStatic
    fun enableScheduledKill() {
        synchronized(STATE_LOCK) {
            App.context?.let { AutoKillReceiver.scheduleDailyAlarm(it) }
            syncServiceState(AutoKillService.ACTION_SKIP_SCHEDULED_FALLBACK)
        }
    }

    @JvmStatic
    fun initializeScheduledKill() {
        synchronized(STATE_LOCK) {
            App.context?.let { AutoKillReceiver.scheduleDailyAlarm(it) }
            syncServiceState()
        }
    }

    @JvmStatic
    fun disableScheduledKill() {
        synchronized(STATE_LOCK) {
            App.context?.let { AutoKillReceiver.cancelDailyAlarm(it) }
            resetScheduledKillDate()
            syncServiceState()
        }
    }
}
