package dedeadend.killmyapps.widget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.MainActivity;
import dedeadend.killmyapps.R;
import dedeadend.killmyapps.util.AppListHelper;
import dedeadend.killmyapps.util.LogHelper;
import dedeadend.killmyapps.util.QuickActionsHelper;

public abstract class BaseWidgetProvider extends AppWidgetProvider {

    private static final String ACTION_WIDGET = "dedeadend.killmyapps.action.WIDGET_ACTION";
    private static final String ACTION_REFRESH = "dedeadend.killmyapps.action.WIDGET_REFRESH_COUNT";
    private static final String ACTION_RESET = "dedeadend.killmyapps.action.WIDGET_RESET_IDLE";
    private static final String EXTRA_ACTION = "widget_action";
    private static final String EXTRA_WIDGET_ID = AppWidgetManager.EXTRA_APPWIDGET_ID;
    private static final long RESET_DELAY_MS = 3000L;
    private static final long BROADCAST_GUARD_MS = 45_000L;

    private static final AtomicBoolean isActionInProgress = new AtomicBoolean(false);
    private static final Map<Integer, Runnable> pendingResetRunnables = new ConcurrentHashMap<>();
    private static final Map<Integer, String> lastTargetCounts = new ConcurrentHashMap<>();

    public static void refreshAllMultiWidgets(Context context) {
        refreshMultiWidgets(context, AppWidgetManager.INVALID_APPWIDGET_ID);
    }

    private static void refreshMultiWidgets(Context context, int excludeWidgetId) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        AppWidgetManager manager = AppWidgetManager.getInstance(appContext);
        if (manager == null) return;
        Class<?>[] providers = new Class<?>[]{MultiWidget1Provider.class, MultiWidget2Provider.class};
        for (Class<?> provider : providers) {
            int[] ids = manager.getAppWidgetIds(new ComponentName(appContext, provider));
            if (ids == null) continue;
            for (int id : ids) {
                if (id == excludeWidgetId) continue;
                Intent refreshIntent = new Intent(appContext, provider);
                refreshIntent.setAction(ACTION_REFRESH);
                refreshIntent.putExtra(EXTRA_WIDGET_ID, id);
                refreshIntent.setData(Uri.parse("killmyapps://widget/refresh/" + provider.getSimpleName() + "/" + id));
                appContext.sendBroadcast(refreshIntent);
            }
        }
    }

    private static Runnable createGuardedFinisher(PendingResult pendingResult) {
        if (pendingResult == null) return null;
        final AtomicBoolean finished = new AtomicBoolean(false);
        final Runnable[] timeoutRef = new Runnable[1];
        final Runnable finishOnce = () -> {
            if (!finished.compareAndSet(false, true))
                return;
            if (timeoutRef[0] != null && App.handler != null) {
                App.handler.removeCallbacks(timeoutRef[0]);
            }
            pendingResult.finish();
        };
        if (App.handler != null) {
            timeoutRef[0] = finishOnce;
            App.handler.postDelayed(finishOnce, BROADCAST_GUARD_MS);
        }
        return finishOnce;
    }

    protected enum WidgetState {
        IDLE, PROCESSING, SUCCESS, FAILED
    }

    protected abstract int getLayoutResource();

    protected abstract String getIdleStatus();

    protected abstract int[] getActionViewIds();

    protected abstract int[] getActions();

    protected int getTargetCountViewId() {
        return 0;
    }

    protected int getRefreshViewId() {
        return 0;
    }

    protected int getEngineViewId() {
        return 0;
    }

    protected int getOpenAppViewId() {
        return 0;
    }

    protected int getStatusViewId() {
        return 0;
    }

    protected int getProgressViewId() {
        return 0;
    }

    protected int getIdleIconViewId() {
        return 0;
    }

    protected int getSuccessIconViewId() {
        return 0;
    }

    protected int getFailureIconViewId() {
        return 0;
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        for (int widgetId : appWidgetIds) {
            updateWidget(context, manager, widgetId, getIdleStatus(), WidgetState.IDLE);
        }
        if (getTargetCountViewId() != 0 && appWidgetIds.length > 0) {
            final Context appContext = context.getApplicationContext();
            final Runnable finishOnce = createGuardedFinisher(goAsync());
            try {
                App.executorService.execute(() -> {
                    try {
                        String countText;
                        try {
                            countText = String.valueOf(AppListHelper.getFilteredPackageNames(appContext, true).size());
                        } catch (RuntimeException e) {
                            LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, e.getMessage());
                            countText = "—";
                        }
                        int countId = getTargetCountViewId();
                        int engineId = getEngineViewId();
                        String engineLabel = getEngineLabel(appContext);
                        for (int widgetId : appWidgetIds) {
                            if (manager.getAppWidgetInfo(widgetId) != null) {
                                lastTargetCounts.put(widgetId, countText);
                                RemoteViews views = new RemoteViews(appContext.getPackageName(), getLayoutResource());
                                views.setTextViewText(countId, countText);
                                if (engineId != 0)
                                    views.setTextViewText(engineId, engineLabel);
                                manager.partiallyUpdateAppWidget(widgetId, views);
                            }
                        }
                    } finally {
                        if (finishOnce != null) finishOnce.run();
                    }
                });
            } catch (RuntimeException e) {
                LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, e.getMessage());
                if (finishOnce != null) finishOnce.run();
            }
        }
    }

    @Override
    public void onDeleted(Context context, int[] appWidgetIds) {
        for (int widgetId : appWidgetIds) {
            lastTargetCounts.remove(widgetId);
            cancelPendingReset(context, widgetId);
        }
        super.onDeleted(context, appWidgetIds);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }

        String intentAction = intent.getAction();
        if (ACTION_RESET.equals(intentAction)) {
            int widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                cancelPendingReset(context, widgetId);
                AppWidgetManager manager = AppWidgetManager.getInstance(context);
                updateWidget(context.getApplicationContext(), manager, widgetId, getIdleStatus(), WidgetState.IDLE);
                refreshCount(context, widgetId, getTargetCountViewId() != 0 ? createGuardedFinisher(goAsync()) : null);
            }
            return;
        }

        if (ACTION_REFRESH.equals(intentAction) && getRefreshViewId() != 0) {
            int widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                refreshCount(context, widgetId, createGuardedFinisher(goAsync()));
            }
            return;
        }

        if (ACTION_WIDGET.equals(intentAction)) {
            int action = intent.getIntExtra(EXTRA_ACTION, -1);
            if (!supports(action)) {
                return;
            }
            final int widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
                return;
            }
            if (!isActionInProgress.compareAndSet(false, true)) {
                return;
            }

            final AppWidgetManager manager = AppWidgetManager.getInstance(context);
            final Context appContext = context.getApplicationContext();
            cancelPendingReset(appContext, widgetId);
            final Runnable finishOnce = createGuardedFinisher(goAsync());
            try {
                updateWidget(appContext, manager, widgetId,
                        action == QuickActionsHelper.ACTION_SLEEP
                                ? QuickActionsHelper.STATUS_SLEEPING
                                : QuickActionsHelper.STATUS_KILLING,
                        WidgetState.PROCESSING);
                QuickActionsHelper.runAsync(action, result -> {
                    boolean refreshStarted = false;
                    try {
                        updateWidget(appContext, manager, widgetId, result.status,
                                result.success ? WidgetState.SUCCESS : WidgetState.FAILED);
                        scheduleReset(appContext, manager, widgetId);
                        refreshCount(appContext, widgetId, finishOnce);
                        refreshStarted = true;
                        if (action != QuickActionsHelper.ACTION_SLEEP) {
                            refreshMultiWidgets(appContext, widgetId);
                        }
                    } catch (RuntimeException exception) {
                        LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, exception.getMessage());
                    } finally {
                        isActionInProgress.set(false);
                        if (!refreshStarted && finishOnce != null) {
                            finishOnce.run();
                        }
                    }
                }, false);
            } catch (RuntimeException exception) {
                LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, exception.getMessage());
                try {
                    updateWidget(appContext, manager, widgetId, QuickActionsHelper.STATUS_FAILED, WidgetState.FAILED);
                    scheduleReset(appContext, manager, widgetId);
                } catch (RuntimeException recoveryException) {
                    LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, recoveryException.getMessage());
                } finally {
                    isActionInProgress.set(false);
                    if (finishOnce != null) finishOnce.run();
                }
            }
            return;
        }

        super.onReceive(context, intent);
    }

    private void cancelPendingReset(Context context, int widgetId) {
        Runnable existing = pendingResetRunnables.remove(widgetId);
        if (existing != null) {
            App.handler.removeCallbacks(existing);
        }
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            cancelResetAlarm(context, widgetId);
        }
    }

    private void scheduleReset(Context appContext, AppWidgetManager manager, int widgetId) {
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID || manager.getAppWidgetInfo(widgetId) == null)
            return;
        cancelPendingReset(appContext, widgetId);

        AlarmManager alarmManager = (AlarmManager) appContext.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager != null) {
            alarmManager.set(
                    AlarmManager.ELAPSED_REALTIME,
                    SystemClock.elapsedRealtime() + RESET_DELAY_MS + 1000L,
                    getResetPendingIntent(appContext, widgetId, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
            );
        }

        Runnable resetRunnable = new Runnable() {
            @Override
            public void run() {
                pendingResetRunnables.remove(widgetId, this);
                cancelResetAlarm(appContext, widgetId);
                updateWidget(appContext, manager, widgetId, getIdleStatus(), WidgetState.IDLE);
                refreshCount(appContext, widgetId, null);
            }
        };
        pendingResetRunnables.put(widgetId, resetRunnable);
        App.handler.postDelayed(resetRunnable, RESET_DELAY_MS);
    }

    private void cancelResetAlarm(Context context, int widgetId) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = getResetPendingIntent(context, widgetId, PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pi != null) {
            if (alarmManager != null) {
                alarmManager.cancel(pi);
            }
            pi.cancel();
        }
    }

    private PendingIntent getResetPendingIntent(Context context, int widgetId, int flags) {
        String simpleName = getClass().getSimpleName();
        Intent resetIntent = new Intent(context, getClass());
        resetIntent.setAction(ACTION_RESET);
        resetIntent.putExtra(EXTRA_WIDGET_ID, widgetId);
        resetIntent.setData(Uri.parse("killmyapps://widget/reset/" + simpleName + "/" + widgetId));
        return PendingIntent.getBroadcast(
                context,
                Objects.hash(getClass().getName(), ACTION_RESET, widgetId),
                resetIntent,
                flags
        );
    }

    private boolean supports(int action) {
        int[] actions = getActions();
        if (actions == null)
            return false;
        for (int supported : actions) {
            if (supported == action)
                return true;
        }
        return false;
    }

    private void updateWidget(Context context, AppWidgetManager manager, int widgetId, String status, WidgetState state) {
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID)
            return;
        if (manager.getAppWidgetInfo(widgetId) == null)
            return;
        RemoteViews views = new RemoteViews(context.getPackageName(), getLayoutResource());

        int statusId = getStatusViewId();
        if (statusId != 0)
            views.setTextViewText(statusId, status);

        int engineId = getEngineViewId();
        if (engineId != 0)
            views.setTextViewText(engineId, getEngineLabel(context));

        int countId = getTargetCountViewId();
        if (countId != 0) {
            String cachedCount = lastTargetCounts.get(widgetId);
            if (cachedCount != null) {
                views.setTextViewText(countId, cachedCount);
            }
        }

        setVisibility(views, getProgressViewId(), state == WidgetState.PROCESSING);
        setVisibility(views, getIdleIconViewId(), state == WidgetState.IDLE);
        setVisibility(views, getSuccessIconViewId(), state == WidgetState.SUCCESS);
        setVisibility(views, getFailureIconViewId(), state == WidgetState.FAILED);

        String className = getClass().getName();
        String simpleName = getClass().getSimpleName();

        int openAppId = getOpenAppViewId();
        if (openAppId != 0) {
            Intent launchIntent = new Intent(context, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            PendingIntent openPendingIntent = PendingIntent.getActivity(context,
                    Objects.hash(className, "open"),
                    launchIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            views.setOnClickPendingIntent(openAppId, openPendingIntent);
        }

        int refreshId = getRefreshViewId();
        if (refreshId != 0) {
            Intent refreshIntent = new Intent(context, getClass());
            refreshIntent.setAction(ACTION_REFRESH);
            refreshIntent.putExtra(EXTRA_WIDGET_ID, widgetId);
            refreshIntent.setData(Uri.parse("killmyapps://widget/refresh/" + simpleName + "/" + widgetId));
            PendingIntent refreshPendingIntent = PendingIntent.getBroadcast(context,
                    Objects.hash(className, ACTION_REFRESH, widgetId),
                    refreshIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            views.setOnClickPendingIntent(refreshId, refreshPendingIntent);
        }

        int[] viewIds = getActionViewIds();
        int[] actions = getActions();
        if (viewIds != null && actions != null) {
            for (int i = 0; i < viewIds.length && i < actions.length; i++) {
                Intent actionIntent = new Intent(context, getClass());
                actionIntent.setAction(ACTION_WIDGET);
                actionIntent.putExtra(EXTRA_ACTION, actions[i]);
                actionIntent.putExtra(EXTRA_WIDGET_ID, widgetId);
                actionIntent.setData(Uri.parse("killmyapps://widget/" + simpleName + "/" + widgetId + "/" + actions[i]));
                PendingIntent pendingIntent = PendingIntent.getBroadcast(context,
                        Objects.hash(className, ACTION_WIDGET, widgetId, actions[i]),
                        actionIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                views.setOnClickPendingIntent(viewIds[i], pendingIntent);
            }
        }

        manager.updateAppWidget(widgetId, views);
    }

    private void refreshCount(Context context, int widgetId, Runnable finishOnce) {
        final int countId = getTargetCountViewId();
        if (countId == 0) {
            if (finishOnce != null) finishOnce.run();
            return;
        }

        final AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager.getAppWidgetInfo(widgetId) == null) {
            if (finishOnce != null) finishOnce.run();
            return;
        }

        final RemoteViews views = new RemoteViews(context.getPackageName(), getLayoutResource());
        final Context appContext = context.getApplicationContext();
        final int engineId = getEngineViewId();
        try {
            App.executorService.execute(() -> {
                try {
                    String result;
                    try {
                        result = String.valueOf(AppListHelper.getFilteredPackageNames(appContext, true).size());
                    } catch (RuntimeException exception) {
                        LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, exception.getMessage());
                        result = "—";
                    }
                    if (manager.getAppWidgetInfo(widgetId) != null) {
                        lastTargetCounts.put(widgetId, result);
                        views.setTextViewText(countId, result);
                        if (engineId != 0)
                            views.setTextViewText(engineId, getEngineLabel(appContext));
                        manager.partiallyUpdateAppWidget(widgetId, views);
                    }
                } finally {
                    if (finishOnce != null) finishOnce.run();
                }
            });
        } catch (RuntimeException exception) {
            LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, exception.getMessage());
            if (finishOnce != null) finishOnce.run();
        }
    }

    private void setVisibility(RemoteViews views, int viewId, boolean visible) {
        if (viewId != 0)
            views.setViewVisibility(viewId, visible ? View.VISIBLE : View.GONE);
    }

    private String getEngineLabel(Context context) {
        if (App.settings == null)
            return context.getString(R.string.widget_engine_not_set);

        switch (App.settings.getInt(App.KILLER_MODE, 1)) {
            case 1:
                return context.getString(R.string.widget_engine_root);
            case 2:
                return context.getString(R.string.widget_engine_shizuku);
            case 3:
                return context.getString(R.string.widget_engine_shizuku_plus);
            default:
                return context.getString(R.string.widget_engine_not_set);
        }
    }
}
