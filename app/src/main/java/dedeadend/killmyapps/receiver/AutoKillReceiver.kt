package dedeadend.killmyapps.receiver

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import dedeadend.killmyapps.App
import dedeadend.killmyapps.util.AutoKillHelper
import dedeadend.killmyapps.util.LogHelper
import java.util.Calendar
import java.util.concurrent.atomic.AtomicBoolean

class AutoKillReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val settings = App.settings
        if (intent == null || settings == null) return

        val action = intent.action
        if (Intent.ACTION_BOOT_COMPLETED == action ||
            Intent.ACTION_MY_PACKAGE_REPLACED == action ||
            Intent.ACTION_TIME_CHANGED == action ||
            Intent.ACTION_TIMEZONE_CHANGED == action
        ) {
            if (Intent.ACTION_BOOT_COMPLETED == action) {
                AutoKillHelper.clearScreenOffStartTime()
            }
            if (settings.getBoolean(App.SCHEDULED_AUTO_KILL, false) && AutoKillHelper.hasNotificationPermission()) {
                scheduleDailyAlarm(context)
            } else {
                cancelDailyAlarm(context)
            }
            AutoKillHelper.syncServiceState()
            return
        }

        if (ACTION_SCREEN_OFF_KILL == action) {
            handleScreenOffAlarm(context)
            return
        }

        if (ACTION_SCHEDULED_KILL != action) return

        if (!settings.getBoolean(App.SCHEDULED_AUTO_KILL, false) || !AutoKillHelper.hasNotificationPermission()) {
            cancelDailyAlarm(context)
            return
        }

        scheduleDailyAlarm(context)
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        var wakeLock: PowerManager.WakeLock? = null
        if (powerManager != null) {
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "KillMyApps:ScheduledKillWakeLock"
            ).apply {
                setReferenceCounted(false)
                acquire(KILL_WAKE_LOCK_TIMEOUT_MS)
            }
        }
        val finishOnce = createGuardedFinisher(goAsync(), wakeLock)
        try {
            AutoKillHelper.executeScheduledKillFromAlarm(finishOnce)
        } catch (e: RuntimeException) {
            LogHelper.create(LogHelper.TAG_AUTO_KILL, e.message)
            finishOnce.run()
        }
    }

    private fun handleScreenOffAlarm(context: Context) {
        val settings = App.settings ?: return
        if (!settings.getBoolean(App.SCREEN_OFF_AUTO_KILL, false)) {
            AutoKillHelper.clearScreenOffStartTime()
            return
        }
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (powerManager != null && powerManager.isInteractive) {
            AutoKillHelper.clearScreenOffStartTime()
            return
        }
        AutoKillHelper.clearScreenOffStartTime()

        var wakeLock: PowerManager.WakeLock? = null
        if (powerManager != null) {
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "KillMyApps:ScreenOffKillWakeLock"
            ).apply {
                setReferenceCounted(false)
                acquire(KILL_WAKE_LOCK_TIMEOUT_MS)
            }
        }

        val finishOnce = createGuardedFinisher(goAsync(), wakeLock)
        try {
            AutoKillHelper.executeScreenOffKill(finishOnce, false)
        } catch (e: RuntimeException) {
            LogHelper.create(LogHelper.TAG_AUTO_KILL, e.message)
            finishOnce.run()
        }
    }

    companion object {
        const val ACTION_SCHEDULED_KILL = "dedeadend.killmyapps.action.SCHEDULED_KILL"
        const val ACTION_SCREEN_OFF_KILL = "dedeadend.killmyapps.action.SCREEN_OFF_KILL"
        private const val ALARM_REQUEST_CODE = 2001
        private const val SCREEN_OFF_ALARM_REQUEST_CODE = 2002
        private const val KILL_WAKE_LOCK_TIMEOUT_MS = 50_000L
        private const val BROADCAST_GUARD_MS = 45_000L

        private fun createGuardedFinisher(
            pendingResult: PendingResult?,
            wakeLock: PowerManager.WakeLock?
        ): Runnable {
            val finished = AtomicBoolean(false)
            val timeoutRef = arrayOfNulls<Runnable>(1)
            val finishOnce = Runnable {
                if (!finished.compareAndSet(false, true)) return@Runnable
                val timeout = timeoutRef[0]
                if (timeout != null) {
                    App.handler?.removeCallbacks(timeout)
                }
                releaseWakeLock(wakeLock)
                pendingResult?.finish()
            }
            App.handler?.let { handler ->
                timeoutRef[0] = finishOnce
                handler.postDelayed(finishOnce, BROADCAST_GUARD_MS)
            }
            return finishOnce
        }

        private fun releaseWakeLock(wakeLock: PowerManager.WakeLock?) {
            if (wakeLock == null || !wakeLock.isHeld) return
            try {
                wakeLock.release()
            } catch (e: RuntimeException) {
                LogHelper.create(LogHelper.TAG_AUTO_KILL, e.message)
            }
        }

        @JvmStatic
        fun scheduleScreenOffAlarm(context: Context, triggerAtElapsedRealtime: Long) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pi = getScreenOffPendingIntent(
                context,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            ) ?: return
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAtElapsedRealtime,
                pi
            )
        }

        @JvmStatic
        fun cancelScreenOffAlarm(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            val pi = getScreenOffPendingIntent(
                context,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmManager?.cancel(pi)
                pi.cancel()
            }
        }

        @JvmStatic
        fun scheduleDailyAlarm(context: Context) {
            val settings = App.settings
            if (settings == null ||
                !settings.getBoolean(App.SCHEDULED_AUTO_KILL, false) ||
                !AutoKillHelper.hasNotificationPermission()
            ) {
                cancelDailyAlarm(context)
                return
            }

            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

            val scheduledTime = Calendar.getInstance()
            val nowMillis = scheduledTime.timeInMillis
            scheduledTime.set(Calendar.HOUR_OF_DAY, settings.getInt(App.SCHEDULED_AUTO_KILL_HOUR, 3))
            scheduledTime.set(Calendar.MINUTE, settings.getInt(App.SCHEDULED_AUTO_KILL_MINUTE, 30))
            scheduledTime.set(Calendar.SECOND, 0)
            scheduledTime.set(Calendar.MILLISECOND, 0)
            if (scheduledTime.timeInMillis <= nowMillis) {
                scheduledTime.add(Calendar.DAY_OF_YEAR, 1)
            }

            val pi = getAlarmPendingIntent(
                context,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            ) ?: return
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                scheduledTime.timeInMillis,
                pi
            )
        }

        @JvmStatic
        fun cancelDailyAlarm(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            val pi = getAlarmPendingIntent(
                context,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmManager?.cancel(pi)
                pi.cancel()
            }
        }

        private fun getAlarmPendingIntent(context: Context, flags: Int): PendingIntent? {
            val intent = Intent(context, AutoKillReceiver::class.java).apply {
                action = ACTION_SCHEDULED_KILL
            }
            return PendingIntent.getBroadcast(context, ALARM_REQUEST_CODE, intent, flags)
        }

        private fun getScreenOffPendingIntent(context: Context, flags: Int): PendingIntent? {
            val intent = Intent(context, AutoKillReceiver::class.java).apply {
                action = ACTION_SCREEN_OFF_KILL
            }
            return PendingIntent.getBroadcast(context, SCREEN_OFF_ALARM_REQUEST_CODE, intent, flags)
        }
    }
}
