package dedeadend.killmyapps.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.RemoteViews;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.MainActivity;
import dedeadend.killmyapps.util.AppListHelper;
import dedeadend.killmyapps.util.LogHelper;
import dedeadend.killmyapps.util.QuickActionsHelper;

public abstract class BaseWidgetProvider extends AppWidgetProvider {

    private static final String ACTION_WIDGET = "dedeadend.killmyapps.action.WIDGET_ACTION";
    private static final String ACTION_REFRESH = "dedeadend.killmyapps.action.WIDGET_REFRESH_COUNT";
    private static final String EXTRA_ACTION = "widget_action";
    private static final String EXTRA_WIDGET_ID = AppWidgetManager.EXTRA_APPWIDGET_ID;
    private static final long RESET_DELAY_MS = 3000L;

    private static final AtomicBoolean isActionInProgress = new AtomicBoolean(false);
    private static final Map<Integer, Runnable> pendingResetRunnables = new ConcurrentHashMap<>();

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
            final PendingResult pendingResult = goAsync();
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
                    String engineLabel = getEngineLabel();
                    for (int widgetId : appWidgetIds) {
                        if (manager.getAppWidgetInfo(widgetId) != null) {
                            RemoteViews views = new RemoteViews(appContext.getPackageName(), getLayoutResource());
                            views.setTextViewText(countId, countText);
                            if (engineId != 0)
                                views.setTextViewText(engineId, engineLabel);
                            manager.partiallyUpdateAppWidget(widgetId, views);
                        }
                    }
                } finally {
                    pendingResult.finish();
                }
            });
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }

        String intentAction = intent.getAction();
        if (ACTION_REFRESH.equals(intentAction) && getRefreshViewId() != 0) {
            int widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                refreshCount(context, widgetId, goAsync());
            }
            return;
        }

        if (ACTION_WIDGET.equals(intentAction)) {
            int action = intent.getIntExtra(EXTRA_ACTION, -1);
            if (!supports(action)) {
                return;
            }
            if (!isActionInProgress.compareAndSet(false, true)) {
                return;
            }

            final AppWidgetManager manager = AppWidgetManager.getInstance(context);
            final Context appContext = context.getApplicationContext();
            final int widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            cancelPendingReset(widgetId);
            final PendingResult pendingResult = goAsync();
            try {
                updateWidget(appContext, manager, widgetId,
                        action == QuickActionsHelper.ACTION_SLEEP
                                ? QuickActionsHelper.STATUS_SLEEPING
                                : QuickActionsHelper.STATUS_KILLING,
                        WidgetState.PROCESSING);
                QuickActionsHelper.runAsync(action, result -> {
                    updateWidget(appContext, manager, widgetId, result.status,
                            result.success ? WidgetState.SUCCESS : WidgetState.FAILED);
                    scheduleReset(appContext, manager, widgetId);
                    isActionInProgress.set(false);
                    refreshCount(appContext, widgetId, pendingResult);
                });
            } catch (RuntimeException exception) {
                LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, exception.getMessage());
                updateWidget(appContext, manager, widgetId, QuickActionsHelper.STATUS_FAILED, WidgetState.FAILED);
                scheduleReset(appContext, manager, widgetId);
                isActionInProgress.set(false);
                pendingResult.finish();
            }
            return;
        }

        super.onReceive(context, intent);
    }

    private void cancelPendingReset(int widgetId) {
        Runnable existing = pendingResetRunnables.remove(widgetId);
        if (existing != null) {
            App.handler.removeCallbacks(existing);
        }
    }

    private void scheduleReset(Context appContext, AppWidgetManager manager, int widgetId) {
        cancelPendingReset(widgetId);
        Runnable resetRunnable = new Runnable() {
            @Override
            public void run() {
                pendingResetRunnables.remove(widgetId, this);
                updateWidget(appContext, manager, widgetId, getIdleStatus(), WidgetState.IDLE);
            }
        };
        pendingResetRunnables.put(widgetId, resetRunnable);
        App.handler.postDelayed(resetRunnable, RESET_DELAY_MS);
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
            views.setTextViewText(engineId, getEngineLabel());

        setVisibility(views, getProgressViewId(), state == WidgetState.PROCESSING);
        setVisibility(views, getIdleIconViewId(), state == WidgetState.IDLE);
        setVisibility(views, getSuccessIconViewId(), state == WidgetState.SUCCESS);
        setVisibility(views, getFailureIconViewId(), state == WidgetState.FAILED);

        int[] viewIds = getActionViewIds();
        int[] actions = getActions();
        int classHash = getClass().getName().hashCode();
        String simpleName = getClass().getSimpleName();
        if (viewIds != null && actions != null) {
            for (int i = 0; i < viewIds.length && i < actions.length; i++) {
                Intent actionIntent = new Intent(context, getClass());
                actionIntent.setAction(ACTION_WIDGET);
                actionIntent.putExtra(EXTRA_ACTION, actions[i]);
                actionIntent.putExtra(EXTRA_WIDGET_ID, widgetId);
                actionIntent.setData(Uri.parse("killmyapps://widget/" + simpleName + "/" + widgetId + "/" + actions[i]));
                PendingIntent pendingIntent = PendingIntent.getBroadcast(context,
                        classHash * 100 + widgetId * 10 + actions[i],
                        actionIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                views.setOnClickPendingIntent(viewIds[i], pendingIntent);
            }

            int refreshId = getRefreshViewId();
            if (refreshId != 0) {
                Intent refreshIntent = new Intent(context, getClass());
                refreshIntent.setAction(ACTION_REFRESH);
                refreshIntent.putExtra(EXTRA_WIDGET_ID, widgetId);
                refreshIntent.setData(Uri.parse("killmyapps://widget/refresh/" + simpleName + "/" + widgetId));
                PendingIntent refreshPendingIntent = PendingIntent.getBroadcast(context,
                        classHash * 31 + widgetId * 7,
                        refreshIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                views.setOnClickPendingIntent(refreshId, refreshPendingIntent);
            }

            int openAppId = getOpenAppViewId();
            if (openAppId != 0) {
                Intent launchIntent = new Intent(context, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                PendingIntent openPendingIntent = PendingIntent.getActivity(context,
                        classHash * 11,
                        launchIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                views.setOnClickPendingIntent(openAppId, openPendingIntent);
            }
        }

        manager.updateAppWidget(widgetId, views);
    }

    private void refreshCount(Context context, int widgetId, PendingResult pendingResult) {
        final int countId = getTargetCountViewId();
        if (countId == 0) {
            if (pendingResult != null) pendingResult.finish();
            return;
        }

        final AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager.getAppWidgetInfo(widgetId) == null) {
            if (pendingResult != null) pendingResult.finish();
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
                        views.setTextViewText(countId, result);
                        if (engineId != 0)
                            views.setTextViewText(engineId, getEngineLabel());
                        manager.partiallyUpdateAppWidget(widgetId, views);
                    }
                } finally {
                    if (pendingResult != null) pendingResult.finish();
                }
            });
        } catch (RuntimeException exception) {
            LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, exception.getMessage());
            if (pendingResult != null) pendingResult.finish();
        }
    }

    private void setVisibility(RemoteViews views, int viewId, boolean visible) {
        if (viewId != 0)
            views.setViewVisibility(viewId, visible ? View.VISIBLE : View.GONE);
    }

    private String getEngineLabel() {
        if (App.settings == null)
            return "ENGINE NOT SET";

        switch (App.settings.getInt(App.KILLER_MODE, 1)) {
            case 1:
                return "ROOT ENGINE";
            case 2:
                return "SHIZUKU ENGINE";
            case 3:
                return "SHIZUKU+ ENGINE";
            default:
                return "ENGINE NOT SET";
        }
    }
}
