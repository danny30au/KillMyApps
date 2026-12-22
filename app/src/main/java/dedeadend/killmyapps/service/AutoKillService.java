package dedeadend.killmyapps.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.MainActivity;
import dedeadend.killmyapps.R;
import dedeadend.killmyapps.receiver.AutoKillReceiver;
import dedeadend.killmyapps.util.AutoKillHelper;
import dedeadend.killmyapps.util.LogHelper;

public class AutoKillService extends Service {

    public static final String ACTION_CANCEL_SCREEN_OFF_KILL = "dedeadend.killmyapps.action.CANCEL_SCREEN_OFF_KILL";
    public static final String ACTION_SKIP_SCHEDULED_FALLBACK = "dedeadend.killmyapps.action.SKIP_SCHEDULED_FALLBACK";
    private static final String CHANNEL_ID = "auto_kill_channel";
    private static final int NOTIFICATION_ID = 1001;
    private static final long IMMEDIATE_KILL_WAKE_LOCK_MS = 50_000L;

    private final Object wakeLockLock = new Object();
    private PowerManager.WakeLock currentWakeLock;
    private PowerManager powerManager;
    private Notification foregroundNotification;

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || App.settings == null)
                return;
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                if (App.settings.getBoolean(App.SCREEN_OFF_AUTO_KILL, false))
                    startScreenOffCountdown();
            } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                cancelScreenOffCountdown();
                AutoKillHelper.clearScreenOffStartTime();
                AutoKillHelper.executeScheduledKillIfMissedToday();
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        createNotificationChannel();
        foregroundNotification = buildNotification();
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (foregroundNotification == null) {
            createNotificationChannel();
            foregroundNotification = buildNotification();
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            startForeground(NOTIFICATION_ID, foregroundNotification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else
            startForeground(NOTIFICATION_ID, foregroundNotification);

        if (App.settings == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        boolean screenOffEnabled = App.settings.getBoolean(App.SCREEN_OFF_AUTO_KILL, false);
        boolean scheduledEnabled = App.settings.getBoolean(App.SCHEDULED_AUTO_KILL, false);
        boolean hasNotificationPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if ((!screenOffEnabled && !scheduledEnabled) || !hasNotificationPermission) {
            cancelScreenOffCountdown();
            stopSelf();
            return START_NOT_STICKY;
        }

        String action = intent != null ? intent.getAction() : null;
        if (ACTION_CANCEL_SCREEN_OFF_KILL.equals(action))
            cancelScreenOffCountdown();
        else if (screenOffEnabled)
            restoreScreenOffCountdownIfNeeded();

        if (isDisplayInteractive() && !ACTION_SKIP_SCHEDULED_FALLBACK.equals(action))
            AutoKillHelper.executeScheduledKillIfMissedToday();

        return START_STICKY;
    }

    private boolean isDisplayInteractive() {
        return powerManager == null || powerManager.isInteractive();
    }

    private void startScreenOffCountdown() {
        if (!App.settings.getBoolean(App.SCREEN_OFF_AUTO_KILL, false))
            return;

        long startedAtElapsed = SystemClock.elapsedRealtime();
        if (App.autoKillState != null) {
            App.autoKillState.edit()
                    .putLong(App.SCREEN_OFF_AUTO_KILL_START_ELAPSED, startedAtElapsed)
                    .apply();
        }
        scheduleScreenOffKill(startedAtElapsed);
    }

    private void restoreScreenOffCountdownIfNeeded() {
        if (!App.settings.getBoolean(App.SCREEN_OFF_AUTO_KILL, false))
            return;

        if (powerManager == null)
            return;

        if (powerManager.isInteractive()) {
            cancelScreenOffCountdown();
            AutoKillHelper.clearScreenOffStartTime();
            return;
        }

        long startedAtElapsed = App.autoKillState != null
                ? App.autoKillState.getLong(App.SCREEN_OFF_AUTO_KILL_START_ELAPSED, -1L)
                : -1L;
        long nowElapsed = SystemClock.elapsedRealtime();
        if (startedAtElapsed <= 0L || startedAtElapsed > nowElapsed) {
            // No valid active countdown from ACTION_SCREEN_OFF (e.g., already killed or rebooted).
            AutoKillHelper.clearScreenOffStartTime();
            return;
        }

        scheduleScreenOffKill(startedAtElapsed);
    }

    private void scheduleScreenOffKill(long startedAtElapsed) {
        cancelScreenOffCountdown();

        long delayMillis = App.settings.getInt(App.SCREEN_OFF_AUTO_KILL_DELAY, 0) * 60 * 1000L;
        long nowElapsed = SystemClock.elapsedRealtime();
        long elapsedMillis = Math.max(0L, nowElapsed - startedAtElapsed);
        long remainingMillis = Math.max(0L, delayMillis - elapsedMillis);

        if (remainingMillis > 0L) {
            AutoKillReceiver.scheduleScreenOffAlarm(this, nowElapsed + remainingMillis);
            return;
        }

        executeImmediateScreenOffKill();
    }

    private void executeImmediateScreenOffKill() {
        AutoKillHelper.clearScreenOffStartTime();
        PowerManager.WakeLock wakeLock = null;
        if (powerManager != null) {
            wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "KillMyApps:ScreenOffWakeLock"
            );
            wakeLock.acquire(IMMEDIATE_KILL_WAKE_LOCK_MS);
        }

        final PowerManager.WakeLock scheduledWakeLock = wakeLock;
        final PowerManager.WakeLock previousWakeLock;
        synchronized (wakeLockLock) {
            previousWakeLock = currentWakeLock;
            currentWakeLock = scheduledWakeLock;
        }
        if (previousWakeLock != null && previousWakeLock != scheduledWakeLock) {
            releaseWakeLock(previousWakeLock);
        }
        try {
            AutoKillHelper.executeScreenOffKill(() -> clearAndReleaseWakeLock(scheduledWakeLock));
        } catch (RuntimeException e) {
            LogHelper.create(LogHelper.TAG_AUTO_KILL, e.getMessage());
            clearAndReleaseWakeLock(scheduledWakeLock);
        }
    }

    private void clearAndReleaseWakeLock(PowerManager.WakeLock wakeLock) {
        releaseWakeLock(wakeLock);
        synchronized (wakeLockLock) {
            if (currentWakeLock == wakeLock) {
                currentWakeLock = null;
            }
        }
    }

    private void cancelScreenOffCountdown() {
        AutoKillHelper.invalidateScreenOffKill();
        AutoKillReceiver.cancelScreenOffAlarm(this);
        final PowerManager.WakeLock wakeLockToRelease;
        synchronized (wakeLockLock) {
            wakeLockToRelease = currentWakeLock;
            currentWakeLock = null;
        }
        releaseWakeLock(wakeLockToRelease);
    }

    private void releaseWakeLock(PowerManager.WakeLock wakeLock) {
        if (wakeLock == null || !wakeLock.isHeld())
            return;

        try {
            wakeLock.release();
        } catch (RuntimeException e) {
            LogHelper.create(LogHelper.TAG_AUTO_KILL, e.getMessage());
        }
    }

    private void createNotificationChannel() {
        NotificationChannel notificationChannel = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.auto_kill_channel_name),
                NotificationManager.IMPORTANCE_MIN
        );
        notificationChannel.setDescription(getString(R.string.auto_kill_channel_description));
        NotificationManager notificationManager = getSystemService(NotificationManager.class);
        if (notificationManager != null)
            notificationManager.createNotificationChannel(notificationChannel);
    }

    private Notification buildNotification() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        PendingIntent pendingIntent = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(getString(R.string.auto_kill_notification_title))
                .setContentText(getString(R.string.auto_kill_notification_text))
                .setSmallIcon(R.drawable.ic_snow)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build();
    }

    @Override
    public void onDestroy() {
        cancelScreenOffCountdown();
        try {
            unregisterReceiver(screenReceiver);
        } catch (IllegalArgumentException e) {
            LogHelper.create(LogHelper.TAG_AUTO_KILL, e.getMessage());
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}