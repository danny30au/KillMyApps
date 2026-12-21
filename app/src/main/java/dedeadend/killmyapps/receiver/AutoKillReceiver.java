package dedeadend.killmyapps.receiver;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

import java.util.Calendar;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.util.AutoKillHelper;
import dedeadend.killmyapps.util.LogHelper;

public class AutoKillReceiver extends BroadcastReceiver {

    public static final String ACTION_SCHEDULED_KILL = "dedeadend.killmyapps.action.SCHEDULED_KILL";
    public static final String ACTION_SCREEN_OFF_KILL = "dedeadend.killmyapps.action.SCREEN_OFF_KILL";
    private static final int ALARM_REQUEST_CODE = 2001;
    private static final int SCREEN_OFF_ALARM_REQUEST_CODE = 2002;
    private static final long KILL_WAKE_LOCK_TIMEOUT_MS = 30_000L;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || App.settings == null)
            return;

        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            if (Intent.ACTION_BOOT_COMPLETED.equals(action)) {
                AutoKillHelper.clearScreenOffStartTime();
            }
            if (App.settings.getBoolean(App.SCHEDULED_AUTO_KILL, false))
                scheduleDailyAlarm(context);
            else
                cancelDailyAlarm(context);
            AutoKillHelper.syncServiceState();
            return;
        }

        if (ACTION_SCREEN_OFF_KILL.equals(action)) {
            handleScreenOffAlarm(context);
            return;
        }

        if (!ACTION_SCHEDULED_KILL.equals(action))
            return;

        if (!App.settings.getBoolean(App.SCHEDULED_AUTO_KILL, false)) {
            cancelDailyAlarm(context);
            return;
        }

        scheduleDailyAlarm(context);
        PowerManager powerManager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        PowerManager.WakeLock wakeLock = null;
        if (powerManager != null) {
            wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "KillMyApps:ScheduledKillWakeLock"
            );
            wakeLock.acquire(KILL_WAKE_LOCK_TIMEOUT_MS);
        }
        final PowerManager.WakeLock activeWakeLock = wakeLock;
        final PendingResult pendingResult = goAsync();
        try {
            AutoKillHelper.executeScheduledKillFromAlarm(() -> {
                releaseWakeLock(activeWakeLock);
                pendingResult.finish();
            });
        } catch (RuntimeException e) {
            LogHelper.create(LogHelper.TAG_AUTO_KILL, e.getMessage());
            releaseWakeLock(activeWakeLock);
            pendingResult.finish();
        }
    }

    private void handleScreenOffAlarm(Context context) {
        if (!App.settings.getBoolean(App.SCREEN_OFF_AUTO_KILL, false)) {
            AutoKillHelper.clearScreenOffStartTime();
            return;
        }
        PowerManager powerManager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        if (powerManager != null && powerManager.isInteractive()) {
            AutoKillHelper.clearScreenOffStartTime();
            return;
        }
        AutoKillHelper.clearScreenOffStartTime();

        PowerManager.WakeLock wakeLock = null;
        if (powerManager != null) {
            wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "KillMyApps:ScreenOffKillWakeLock"
            );
            wakeLock.acquire(KILL_WAKE_LOCK_TIMEOUT_MS);
        }

        final PowerManager.WakeLock activeWakeLock = wakeLock;
        final PendingResult pendingResult = goAsync();
        try {
            AutoKillHelper.executeScreenOffKill(() -> {
                releaseWakeLock(activeWakeLock);
                pendingResult.finish();
            }, false);
        } catch (RuntimeException e) {
            LogHelper.create(LogHelper.TAG_AUTO_KILL, e.getMessage());
            releaseWakeLock(activeWakeLock);
            pendingResult.finish();
        }
    }

    private static void releaseWakeLock(PowerManager.WakeLock wakeLock) {
        if (wakeLock == null || !wakeLock.isHeld())
            return;
        try {
            wakeLock.release();
        } catch (RuntimeException e) {
            LogHelper.create(LogHelper.TAG_AUTO_KILL, e.getMessage());
        }
    }

    public static void scheduleScreenOffAlarm(Context context, long triggerAtElapsedRealtime) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null)
            return;
        alarmManager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAtElapsedRealtime,
                getScreenOffPendingIntent(context, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
        );
    }

    public static void cancelScreenOffAlarm(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = getScreenOffPendingIntent(context, PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pi != null) {
            if (alarmManager != null)
                alarmManager.cancel(pi);
            pi.cancel();
        }
    }

    public static void scheduleDailyAlarm(Context context) {
        if (App.settings == null || !App.settings.getBoolean(App.SCHEDULED_AUTO_KILL, false)) {
            cancelDailyAlarm(context);
            return;
        }

        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null)
            return;

        Calendar scheduledTime = Calendar.getInstance();
        long nowMillis = scheduledTime.getTimeInMillis();
        scheduledTime.set(Calendar.HOUR_OF_DAY, App.settings.getInt(App.SCHEDULED_AUTO_KILL_HOUR, 3));
        scheduledTime.set(Calendar.MINUTE, App.settings.getInt(App.SCHEDULED_AUTO_KILL_MINUTE, 30));
        scheduledTime.set(Calendar.SECOND, 0);
        scheduledTime.set(Calendar.MILLISECOND, 0);
        if (scheduledTime.getTimeInMillis() <= nowMillis)
            scheduledTime.add(Calendar.DAY_OF_YEAR, 1);

        alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                scheduledTime.getTimeInMillis(),
                getAlarmPendingIntent(context, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
        );
    }

    public static void cancelDailyAlarm(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = getAlarmPendingIntent(context, PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pi != null) {
            if (alarmManager != null)
                alarmManager.cancel(pi);
            pi.cancel();
        }
    }

    private static PendingIntent getAlarmPendingIntent(Context context, int flags) {
        Intent intent = new Intent(context, AutoKillReceiver.class);
        intent.setAction(ACTION_SCHEDULED_KILL);
        return PendingIntent.getBroadcast(
                context,
                ALARM_REQUEST_CODE,
                intent,
                flags
        );
    }

    private static PendingIntent getScreenOffPendingIntent(Context context, int flags) {
        Intent intent = new Intent(context, AutoKillReceiver.class);
        intent.setAction(ACTION_SCREEN_OFF_KILL);
        return PendingIntent.getBroadcast(
                context,
                SCREEN_OFF_ALARM_REQUEST_CODE,
                intent,
                flags
        );
    }
}