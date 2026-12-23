package dedeadend.killmyapps.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dedeadend.killmyapps.App
import dedeadend.killmyapps.MainActivity
import dedeadend.killmyapps.R
import dedeadend.killmyapps.receiver.AutoKillReceiver
import dedeadend.killmyapps.util.AutoKillHelper
import dedeadend.killmyapps.util.LogHelper
import kotlin.math.max

class AutoKillService : Service() {

    private val wakeLockLock = Any()
    private var currentWakeLock: PowerManager.WakeLock? = null
    private var powerManager: PowerManager? = null
    private var foregroundNotification: Notification? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            val settings = App.settings
            if (intent == null || settings == null) return
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    if (settings.getBoolean(App.SCREEN_OFF_AUTO_KILL, false)) {
                        startScreenOffCountdown()
                    }
                }
                Intent.ACTION_SCREEN_ON -> {
                    cancelScreenOffCountdown()
                    AutoKillHelper.clearScreenOffStartTime()
                    AutoKillHelper.executeScheduledKillIfMissedToday()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        powerManager = getSystemService(POWER_SERVICE) as? PowerManager
        createNotificationChannel()
        foregroundNotification = buildNotification()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        var notification = foregroundNotification
        if (notification == null) {
            createNotificationChannel()
            notification = buildNotification()
            foregroundNotification = notification
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: RuntimeException) {
            LogHelper.create(LogHelper.TAG_AUTO_KILL, e.message)
            stopSelf()
            return START_NOT_STICKY
        }

        val settings = App.settings
        if (settings == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val screenOffEnabled = settings.getBoolean(App.SCREEN_OFF_AUTO_KILL, false)
        val scheduledEnabled = settings.getBoolean(App.SCHEDULED_AUTO_KILL, false)
        val hasNotificationPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if ((!screenOffEnabled && !scheduledEnabled) || !hasNotificationPermission) {
            cancelScreenOffCountdown()
            stopSelf()
            return START_NOT_STICKY
        }

        val action = intent?.action
        if (ACTION_CANCEL_SCREEN_OFF_KILL == action) {
            cancelScreenOffCountdown()
        } else if (screenOffEnabled) {
            restoreScreenOffCountdownIfNeeded()
        }

        if (isDisplayInteractive() && ACTION_SKIP_SCHEDULED_FALLBACK != action) {
            AutoKillHelper.executeScheduledKillIfMissedToday()
        }

        return START_STICKY
    }

    private fun isDisplayInteractive(): Boolean {
        val pm = powerManager ?: return true
        return pm.isInteractive
    }

    private fun startScreenOffCountdown() {
        val settings = App.settings ?: return
        if (!settings.getBoolean(App.SCREEN_OFF_AUTO_KILL, false)) return

        val startedAtElapsed = SystemClock.elapsedRealtime()
        App.autoKillState?.edit()
            ?.putLong(App.SCREEN_OFF_AUTO_KILL_START_ELAPSED, startedAtElapsed)
            ?.apply()
        scheduleScreenOffKill(startedAtElapsed)
    }

    private fun restoreScreenOffCountdownIfNeeded() {
        val settings = App.settings ?: return
        if (!settings.getBoolean(App.SCREEN_OFF_AUTO_KILL, false)) return

        val pm = powerManager ?: return
        if (pm.isInteractive) {
            cancelScreenOffCountdown()
            AutoKillHelper.clearScreenOffStartTime()
            return
        }

        val startedAtElapsed = App.autoKillState?.getLong(App.SCREEN_OFF_AUTO_KILL_START_ELAPSED, -1L) ?: -1L
        val nowElapsed = SystemClock.elapsedRealtime()
        if (startedAtElapsed <= 0L || startedAtElapsed > nowElapsed) {
            // No valid active countdown from ACTION_SCREEN_OFF (e.g., already killed or rebooted).
            AutoKillHelper.clearScreenOffStartTime()
            return
        }

        scheduleScreenOffKill(startedAtElapsed)
    }

    private fun scheduleScreenOffKill(startedAtElapsed: Long) {
        cancelScreenOffCountdown()

        val delayMillis = (App.settings?.getInt(App.SCREEN_OFF_AUTO_KILL_DELAY, 0) ?: 0) * 60 * 1000L
        val nowElapsed = SystemClock.elapsedRealtime()
        val elapsedMillis = max(0L, nowElapsed - startedAtElapsed)
        val remainingMillis = max(0L, delayMillis - elapsedMillis)

        if (remainingMillis > 0L) {
            AutoKillReceiver.scheduleScreenOffAlarm(this, nowElapsed + remainingMillis)
            return
        }

        executeImmediateScreenOffKill()
    }

    private fun executeImmediateScreenOffKill() {
        AutoKillHelper.clearScreenOffStartTime()
        var wakeLock: PowerManager.WakeLock? = null
        powerManager?.let { pm ->
            wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "KillMyApps:ScreenOffWakeLock"
            ).apply {
                setReferenceCounted(false)
                acquire(IMMEDIATE_KILL_WAKE_LOCK_MS)
            }
        }

        val scheduledWakeLock = wakeLock
        val previousWakeLock: PowerManager.WakeLock?
        synchronized(wakeLockLock) {
            previousWakeLock = currentWakeLock
            currentWakeLock = scheduledWakeLock
        }
        if (previousWakeLock != null && previousWakeLock !== scheduledWakeLock) {
            releaseWakeLock(previousWakeLock)
        }
        try {
            AutoKillHelper.executeScreenOffKill(Runnable { clearAndReleaseWakeLock(scheduledWakeLock) })
        } catch (e: RuntimeException) {
            LogHelper.create(LogHelper.TAG_AUTO_KILL, e.message)
            clearAndReleaseWakeLock(scheduledWakeLock)
        }
    }

    private fun clearAndReleaseWakeLock(wakeLock: PowerManager.WakeLock?) {
        releaseWakeLock(wakeLock)
        synchronized(wakeLockLock) {
            if (currentWakeLock === wakeLock) {
                currentWakeLock = null
            }
        }
    }

    private fun cancelScreenOffCountdown() {
        AutoKillHelper.invalidateScreenOffKill()
        AutoKillReceiver.cancelScreenOffAlarm(this)
        val wakeLockToRelease: PowerManager.WakeLock?
        synchronized(wakeLockLock) {
            wakeLockToRelease = currentWakeLock
            currentWakeLock = null
        }
        releaseWakeLock(wakeLockToRelease)
    }

    private fun releaseWakeLock(wakeLock: PowerManager.WakeLock?) {
        if (wakeLock == null || !wakeLock.isHeld) return
        try {
            wakeLock.release()
        } catch (e: RuntimeException) {
            LogHelper.create(LogHelper.TAG_AUTO_KILL, e.message)
        }
    }

    private fun createNotificationChannel() {
        val notificationChannel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.auto_kill_channel_name),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = getString(R.string.auto_kill_channel_description)
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(notificationChannel)
    }

    private fun buildNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.auto_kill_notification_title))
            .setContentText(getString(R.string.auto_kill_notification_text))
            .setSmallIcon(R.drawable.ic_snow)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        cancelScreenOffCountdown()
        try {
            unregisterReceiver(screenReceiver)
        } catch (e: IllegalArgumentException) {
            LogHelper.create(LogHelper.TAG_AUTO_KILL, e.message)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_CANCEL_SCREEN_OFF_KILL = "dedeadend.killmyapps.action.CANCEL_SCREEN_OFF_KILL"
        const val ACTION_SKIP_SCHEDULED_FALLBACK = "dedeadend.killmyapps.action.SKIP_SCHEDULED_FALLBACK"
        private const val CHANNEL_ID = "auto_kill_channel"
        private const val NOTIFICATION_ID = 1001
        private const val IMMEDIATE_KILL_WAKE_LOCK_MS = 95_000L
    }
}
