package dedeadend.killmyapps.util;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.content.ContextCompat;

import java.util.Calendar;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.data.Killer;
import dedeadend.killmyapps.receiver.AutoKillReceiver;
import dedeadend.killmyapps.service.AutoKillService;

public class AutoKillHelper {

    private static final Object STATE_LOCK = new Object();
    private static final AtomicLong SCREEN_OFF_KILL_GENERATION = new AtomicLong();
    private static final AtomicLong SCHEDULED_KILL_GENERATION = new AtomicLong();
    private static final AtomicBoolean SCHEDULED_KILL_IN_PROGRESS = new AtomicBoolean();

    public static boolean hasNotificationPermission() {
        return App.context != null && (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(App.context, android.Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED);
    }

    public static void syncServiceState() {
        syncServiceState(null);
    }

    private static void syncServiceState(String serviceAction) {
        try {
            if (App.settings == null || App.context == null)
                return;
            Intent serviceIntent = new Intent(App.context, AutoKillService.class);
            boolean shouldRunService = App.settings.getBoolean(App.SCREEN_OFF_AUTO_KILL, false)
                    || App.settings.getBoolean(App.SCHEDULED_AUTO_KILL, false);
            boolean hasNotificationPermission = hasNotificationPermission();

            if (!shouldRunService || !hasNotificationPermission) {
                App.context.stopService(serviceIntent);
                return;
            }

            if (serviceAction != null)
                serviceIntent.setAction(serviceAction);
            ContextCompat.startForegroundService(App.context, serviceIntent);
        } catch (RuntimeException e) {
            LogHelper.create(LogHelper.TAG_AUTO_KILL, e.getMessage());
        }
    }

    public static void initializeFromSettings(boolean skipScheduledFallback) {
        synchronized (STATE_LOCK) {
            if (App.settings == null || App.context == null)
                return;
            boolean hasNotificationPermission = hasNotificationPermission();

            boolean screenOffEnabled = App.settings.getBoolean(App.SCREEN_OFF_AUTO_KILL, false);
            String serviceAction = null;
            if (!screenOffEnabled || !hasNotificationPermission) {
                invalidateScreenOffKill();
                AutoKillReceiver.cancelScreenOffAlarm(App.context);
                clearScreenOffStartTime();
                serviceAction = AutoKillService.ACTION_CANCEL_SCREEN_OFF_KILL;
            }

            boolean scheduledEnabled = App.settings.getBoolean(App.SCHEDULED_AUTO_KILL, false);
            if (scheduledEnabled && hasNotificationPermission) {
                if (skipScheduledFallback) {
                    SCHEDULED_KILL_GENERATION.incrementAndGet();
                    updateScheduledKillDateForCurrentSettings();
                }
                AutoKillReceiver.scheduleDailyAlarm(App.context);
                if (skipScheduledFallback && serviceAction == null) {
                    serviceAction = AutoKillService.ACTION_SKIP_SCHEDULED_FALLBACK;
                }
            } else {
                AutoKillReceiver.cancelDailyAlarm(App.context);
                resetScheduledKillDate();
            }

            syncServiceState(serviceAction);
        }
    }

    public static void executeScreenOffKill(Runnable onComplete) {
        executeScreenOffKill(onComplete, true);
    }

    public static void executeScreenOffKill(Runnable onComplete, boolean postOnMain) {
        long generation = SCREEN_OFF_KILL_GENERATION.get();
        executeKill(() -> generation == SCREEN_OFF_KILL_GENERATION.get()
                        && App.settings != null
                        && App.settings.getBoolean(App.SCREEN_OFF_AUTO_KILL, false),
                null,
                onComplete,
                postOnMain
        );
    }

    public static void invalidateScreenOffKill() {
        SCREEN_OFF_KILL_GENERATION.incrementAndGet();
    }

    public static void clearScreenOffStartTime() {
        if (App.autoKillState != null
                && (App.autoKillState.contains(App.SCREEN_OFF_AUTO_KILL_START_ELAPSED)
                || App.autoKillState.contains(App.SCREEN_OFF_AUTO_KILL_START_TIME))) {
            App.autoKillState.edit()
                    .remove(App.SCREEN_OFF_AUTO_KILL_START_ELAPSED)
                    .remove(App.SCREEN_OFF_AUTO_KILL_START_TIME)
                    .apply();
        }
    }

    private static void executeKill(
            BooleanSupplier canStart,
            Consumer<Boolean> onAttemptFinished,
            Runnable onComplete,
            boolean postOnMain
    ) {
        App.killExecutorService.execute(() -> {
            try {
                if (canStart.getAsBoolean()) {
                    List<String> packages = AppListHelper.getFilteredPackageNames(App.context, true);
                    boolean succeeded = packages.isEmpty() || Killer.killListOfPackages(packages, false);
                    if (onAttemptFinished != null) {
                        onAttemptFinished.accept(succeeded);
                    }
                }
            } finally {
                if (onComplete != null) {
                    if (postOnMain) {
                        App.handler.post(onComplete);
                    } else {
                        onComplete.run();
                    }
                }
            }
        });
    }

    public static void executeScheduledKillFromAlarm(Runnable onFinished) {
        executeScheduledKill(false, true, false, onFinished);
    }

    public static void executeScheduledKill(Runnable onFinished) {
        executeScheduledKill(false, false, true, onFinished);
    }

    public static void executeScheduledKillIfMissedToday() {
        executeScheduledKill(true, false, true, null);
    }

    private static void executeScheduledKill(
            boolean onlyIfMissed,
            boolean fromAlarm,
            boolean postOnMain,
            Runnable onFinished
    ) {
        if (App.settings == null) {
            if (onFinished != null)
                onFinished.run();
            return;
        }
        final long generation = SCHEDULED_KILL_GENERATION.get();
        // If an alarm for a late-evening slot (e.g., 23:30) arrives after midnight (e.g., 00:05),
        // it belongs to yesterday's date so tonight's upcoming alarm is not skipped.
        final int targetDateKey = (fromAlarm && !hasScheduledTimePassed())
                ? getDateKeyWithDayOffset(-1)
                : getTodayDateKey();

        if (!App.settings.getBoolean(App.SCHEDULED_AUTO_KILL, false)
                || isScheduledKillExecutedFor(targetDateKey)
                || (onlyIfMissed && !hasScheduledTimePassed())) {
            if (onFinished != null)
                onFinished.run();
            return;
        }

        if (!SCHEDULED_KILL_IN_PROGRESS.compareAndSet(false, true)) {
            if (onFinished != null)
                onFinished.run();
            return;
        }

        try {
            executeKill(() -> generation == SCHEDULED_KILL_GENERATION.get()
                            && App.settings != null
                            && App.settings.getBoolean(App.SCHEDULED_AUTO_KILL, false)
                            && !isScheduledKillExecutedFor(targetDateKey),
                    succeeded -> {
                        if (succeeded) {
                            synchronized (STATE_LOCK) {
                                if (generation == SCHEDULED_KILL_GENERATION.get()) {
                                    markScheduledKillExecutedFor(targetDateKey);
                                }
                            }
                        }
                    },
                    () -> finishScheduledKill(onFinished),
                    postOnMain
            );
        } catch (RuntimeException e) {
            LogHelper.create(LogHelper.TAG_AUTO_KILL, e.getMessage());
            finishScheduledKill(onFinished);
        }
    }

    private static void finishScheduledKill(Runnable onFinished) {
        SCHEDULED_KILL_IN_PROGRESS.set(false);
        if (onFinished != null)
            onFinished.run();
    }

    private static boolean hasScheduledTimePassed() {
        Calendar targetTime = Calendar.getInstance();
        long nowMillis = targetTime.getTimeInMillis();
        targetTime.set(Calendar.HOUR_OF_DAY, App.settings.getInt(App.SCHEDULED_AUTO_KILL_HOUR, 3));
        targetTime.set(Calendar.MINUTE, App.settings.getInt(App.SCHEDULED_AUTO_KILL_MINUTE, 30));
        targetTime.set(Calendar.SECOND, 0);
        targetTime.set(Calendar.MILLISECOND, 0);
        return nowMillis >= targetTime.getTimeInMillis();
    }

    private static boolean isScheduledKillExecutedFor(int dateKey) {
        return App.autoKillState != null && App.autoKillState.getInt(App.SCHEDULED_AUTO_KILL_DATE, 0) == dateKey;
    }

    private static void markScheduledKillExecutedFor(int dateKey) {
        if (App.autoKillState != null) {
            App.autoKillState.edit().putInt(App.SCHEDULED_AUTO_KILL_DATE, dateKey).apply();
        }
    }

    private static void markScheduledKillExecutedToday() {
        markScheduledKillExecutedFor(getTodayDateKey());
    }

    public static void resetScheduledKillDate() {
        SCHEDULED_KILL_GENERATION.incrementAndGet();
        clearScheduledKillDateIfPresent();
    }

    public static void onScheduledSettingsChanged(boolean enabled) {
        synchronized (STATE_LOCK) {
            SCHEDULED_KILL_GENERATION.incrementAndGet();
            if (enabled && hasNotificationPermission()) {
                updateScheduledKillDateForCurrentSettings();
                AutoKillReceiver.scheduleDailyAlarm(App.context);
            } else {
                AutoKillReceiver.cancelDailyAlarm(App.context);
                clearScheduledKillDateIfPresent();
            }
            syncServiceState(AutoKillService.ACTION_SKIP_SCHEDULED_FALLBACK);
        }
    }

    private static void updateScheduledKillDateForCurrentSettings() {
        if (App.settings.getBoolean(App.SCHEDULED_AUTO_KILL, false) && hasScheduledTimePassed())
            markScheduledKillExecutedToday();
        else
            clearScheduledKillDateIfPresent();
    }

    private static void clearScheduledKillDateIfPresent() {
        if (App.autoKillState != null && App.autoKillState.contains(App.SCHEDULED_AUTO_KILL_DATE))
            App.autoKillState.edit().remove(App.SCHEDULED_AUTO_KILL_DATE).apply();
    }

    private static int getTodayDateKey() {
        return getDateKeyWithDayOffset(0);
    }

    private static int getDateKeyWithDayOffset(int dayOffset) {
        Calendar cal = Calendar.getInstance();
        if (dayOffset != 0) {
            cal.add(Calendar.DAY_OF_YEAR, dayOffset);
        }
        return cal.get(Calendar.YEAR) * 10000
                + (cal.get(Calendar.MONTH) + 1) * 100
                + cal.get(Calendar.DAY_OF_MONTH);
    }

    public static void enableScreenOffKill() {
        synchronized (STATE_LOCK) {
            syncServiceState(AutoKillService.ACTION_SKIP_SCHEDULED_FALLBACK);
        }
    }

    public static void disableScreenOffKill() {
        synchronized (STATE_LOCK) {
            invalidateScreenOffKill();
            AutoKillReceiver.cancelScreenOffAlarm(App.context);
            clearScreenOffStartTime();
            syncServiceState(AutoKillService.ACTION_CANCEL_SCREEN_OFF_KILL);
        }
    }

    public static void enableScheduledKill() {
        synchronized (STATE_LOCK) {
            AutoKillReceiver.scheduleDailyAlarm(App.context);
            syncServiceState(AutoKillService.ACTION_SKIP_SCHEDULED_FALLBACK);
        }
    }

    public static void initializeScheduledKill() {
        synchronized (STATE_LOCK) {
            AutoKillReceiver.scheduleDailyAlarm(App.context);
            syncServiceState();
        }
    }

    public static void disableScheduledKill() {
        synchronized (STATE_LOCK) {
            AutoKillReceiver.cancelDailyAlarm(App.context);
            resetScheduledKillDate();
            syncServiceState();
        }
    }
}