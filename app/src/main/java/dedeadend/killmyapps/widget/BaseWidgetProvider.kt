package dedeadend.killmyapps.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import dedeadend.killmyapps.App
import dedeadend.killmyapps.MainActivity
import dedeadend.killmyapps.R
import dedeadend.killmyapps.util.AppListHelper
import dedeadend.killmyapps.util.LogHelper
import dedeadend.killmyapps.util.QuickActionsHelper
import java.util.Objects
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

abstract class BaseWidgetProvider : AppWidgetProvider() {

    protected enum class WidgetState {
        IDLE, PROCESSING, SUCCESS, FAILED
    }

    protected abstract fun getLayoutResource(): Int

    protected abstract fun getIdleStatus(): String

    protected abstract fun getActionViewIds(): IntArray

    protected abstract fun getActions(): IntArray

    protected open fun getTargetCountViewId(): Int = 0

    protected open fun getRefreshViewId(): Int = 0

    protected open fun getEngineViewId(): Int = 0

    protected open fun getOpenAppViewId(): Int = 0

    protected open fun getStatusViewId(): Int = 0

    protected open fun getProgressViewId(): Int = 0

    protected open fun getIdleIconViewId(): Int = 0

    protected open fun getSuccessIconViewId(): Int = 0

    protected open fun getFailureIconViewId(): Int = 0

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        for (widgetId in appWidgetIds) {
            updateWidget(context, manager, widgetId, getIdleStatus(), WidgetState.IDLE)
        }
        if (getTargetCountViewId() != 0 && appWidgetIds.isNotEmpty()) {
            val appContext = context.applicationContext
            val finishOnce = createGuardedFinisher(goAsync())
            try {
                val executor = App.executorService
                if (executor == null) {
                    finishOnce?.run()
                    return
                }
                executor.execute {
                    try {
                        val countText = try {
                            AppListHelper.getFilteredPackageNames(appContext, true).size.toString()
                        } catch (e: RuntimeException) {
                            LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, e.message)
                            "—"
                        }
                        val countId = getTargetCountViewId()
                        val engineId = getEngineViewId()
                        val engineLabel = getEngineLabel(appContext)
                        for (widgetId in appWidgetIds) {
                            if (manager.getAppWidgetInfo(widgetId) != null) {
                                lastTargetCounts[widgetId] = countText
                                val views = RemoteViews(appContext.packageName, getLayoutResource())
                                views.setTextViewText(countId, countText)
                                if (engineId != 0) {
                                    views.setTextViewText(engineId, engineLabel)
                                }
                                manager.partiallyUpdateAppWidget(widgetId, views)
                            }
                        }
                    } finally {
                        finishOnce?.run()
                    }
                }
            } catch (e: RuntimeException) {
                LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, e.message)
                finishOnce?.run()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        for (widgetId in appWidgetIds) {
            lastTargetCounts.remove(widgetId)
            cancelPendingReset(context, widgetId)
        }
        super.onDeleted(context, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return

        val intentAction = intent.action
        if (ACTION_RESET == intentAction) {
            val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                cancelPendingReset(context, widgetId)
                val manager = AppWidgetManager.getInstance(context)
                updateWidget(context.applicationContext, manager, widgetId, getIdleStatus(), WidgetState.IDLE)
                refreshCount(
                    context,
                    widgetId,
                    if (getTargetCountViewId() != 0) createGuardedFinisher(goAsync()) else null
                )
            }
            return
        }

        if (ACTION_REFRESH == intentAction && getRefreshViewId() != 0) {
            val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                refreshCount(context, widgetId, createGuardedFinisher(goAsync()))
            }
            return
        }

        if (ACTION_WIDGET == intentAction) {
            val action = intent.getIntExtra(EXTRA_ACTION, -1)
            if (!supports(action)) return
            val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
            if (!isActionInProgress.compareAndSet(false, true)) return

            val manager = AppWidgetManager.getInstance(context)
            val appContext = context.applicationContext
            cancelPendingReset(appContext, widgetId)
            val finishOnce = createGuardedFinisher(goAsync())
            try {
                updateWidget(
                    appContext,
                    manager,
                    widgetId,
                    if (action == QuickActionsHelper.ACTION_SLEEP) {
                        QuickActionsHelper.STATUS_SLEEPING
                    } else {
                        QuickActionsHelper.STATUS_KILLING
                    },
                    WidgetState.PROCESSING
                )
                QuickActionsHelper.runAsync(action, { result ->
                    var refreshStarted = false
                    try {
                        updateWidget(
                            appContext,
                            manager,
                            widgetId,
                            result.status,
                            if (result.success) WidgetState.SUCCESS else WidgetState.FAILED
                        )
                        scheduleReset(appContext, manager, widgetId)
                        refreshCount(appContext, widgetId, finishOnce)
                        refreshStarted = true
                        if (action != QuickActionsHelper.ACTION_SLEEP) {
                            refreshMultiWidgets(appContext, widgetId)
                        }
                    } catch (exception: RuntimeException) {
                        LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, exception.message)
                    } finally {
                        isActionInProgress.set(false)
                        if (!refreshStarted) {
                            finishOnce?.run()
                        }
                    }
                }, false)
            } catch (exception: RuntimeException) {
                LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, exception.message)
                try {
                    updateWidget(appContext, manager, widgetId, QuickActionsHelper.STATUS_FAILED, WidgetState.FAILED)
                    scheduleReset(appContext, manager, widgetId)
                } catch (recoveryException: RuntimeException) {
                    LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, recoveryException.message)
                } finally {
                    isActionInProgress.set(false)
                    finishOnce?.run()
                }
            }
            return
        }

        super.onReceive(context, intent)
    }

    private fun cancelPendingReset(context: Context, widgetId: Int) {
        val existing = pendingResetRunnables.remove(widgetId)
        if (existing != null) {
            App.handler?.removeCallbacks(existing)
        }
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            cancelResetAlarm(context, widgetId)
        }
    }

    private fun scheduleReset(appContext: Context, manager: AppWidgetManager, widgetId: Int) {
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID || manager.getAppWidgetInfo(widgetId) == null) {
            return
        }
        cancelPendingReset(appContext, widgetId)

        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val resetPi = getResetPendingIntent(
            appContext,
            widgetId,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (alarmManager != null && resetPi != null) {
            alarmManager.set(
                AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + RESET_DELAY_MS + 1000L,
                resetPi
            )
        }

        val resetRunnable = object : Runnable {
            override fun run() {
                pendingResetRunnables.remove(widgetId, this)
                cancelResetAlarm(appContext, widgetId)
                updateWidget(appContext, manager, widgetId, getIdleStatus(), WidgetState.IDLE)
                refreshCount(appContext, widgetId, null)
            }
        }
        pendingResetRunnables[widgetId] = resetRunnable
        App.handler?.postDelayed(resetRunnable, RESET_DELAY_MS)
    }

    private fun cancelResetAlarm(context: Context, widgetId: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val pi = getResetPendingIntent(
            context,
            widgetId,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            alarmManager?.cancel(pi)
            pi.cancel()
        }
    }

    private fun getResetPendingIntent(context: Context, widgetId: Int, flags: Int): PendingIntent? {
        val simpleName = javaClass.simpleName
        val resetIntent = Intent(context, javaClass).apply {
            action = ACTION_RESET
            putExtra(EXTRA_WIDGET_ID, widgetId)
            data = Uri.parse("killmyapps://widget/reset/$simpleName/$widgetId")
        }
        return PendingIntent.getBroadcast(
            context,
            Objects.hash(javaClass.name, ACTION_RESET, widgetId),
            resetIntent,
            flags
        )
    }

    private fun supports(action: Int): Boolean {
        for (supported in getActions()) {
            if (supported == action) return true
        }
        return false
    }

    private fun updateWidget(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        status: String,
        state: WidgetState
    ) {
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        if (manager.getAppWidgetInfo(widgetId) == null) return
        val views = RemoteViews(context.packageName, getLayoutResource())

        val statusId = getStatusViewId()
        if (statusId != 0) views.setTextViewText(statusId, status)

        val engineId = getEngineViewId()
        if (engineId != 0) views.setTextViewText(engineId, getEngineLabel(context))

        val countId = getTargetCountViewId()
        if (countId != 0) {
            val cachedCount = lastTargetCounts[widgetId]
            if (cachedCount != null) {
                views.setTextViewText(countId, cachedCount)
            }
        }

        setVisibility(views, getProgressViewId(), state == WidgetState.PROCESSING)
        setVisibility(views, getIdleIconViewId(), state == WidgetState.IDLE)
        setVisibility(views, getSuccessIconViewId(), state == WidgetState.SUCCESS)
        setVisibility(views, getFailureIconViewId(), state == WidgetState.FAILED)

        val className = javaClass.name
        val simpleName = javaClass.simpleName

        val openAppId = getOpenAppViewId()
        if (openAppId != 0) {
            val launchIntent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            val openPendingIntent = PendingIntent.getActivity(
                context,
                Objects.hash(className, "open"),
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(openAppId, openPendingIntent)
        }

        val refreshId = getRefreshViewId()
        if (refreshId != 0) {
            val refreshIntent = Intent(context, javaClass).apply {
                action = ACTION_REFRESH
                putExtra(EXTRA_WIDGET_ID, widgetId)
                data = Uri.parse("killmyapps://widget/refresh/$simpleName/$widgetId")
            }
            val refreshPendingIntent = PendingIntent.getBroadcast(
                context,
                Objects.hash(className, ACTION_REFRESH, widgetId),
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(refreshId, refreshPendingIntent)
        }

        val viewIds = getActionViewIds()
        val actions = getActions()
        val count = minOf(viewIds.size, actions.size)
        for (i in 0 until count) {
            val actionIntent = Intent(context, javaClass).apply {
                action = ACTION_WIDGET
                putExtra(EXTRA_ACTION, actions[i])
                putExtra(EXTRA_WIDGET_ID, widgetId)
                data = Uri.parse("killmyapps://widget/$simpleName/$widgetId/${actions[i]}")
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                Objects.hash(className, ACTION_WIDGET, widgetId, actions[i]),
                actionIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(viewIds[i], pendingIntent)
        }

        manager.updateAppWidget(widgetId, views)
    }

    private fun refreshCount(context: Context, widgetId: Int, finishOnce: Runnable?) {
        val countId = getTargetCountViewId()
        if (countId == 0) {
            finishOnce?.run()
            return
        }

        val manager = AppWidgetManager.getInstance(context)
        if (manager.getAppWidgetInfo(widgetId) == null) {
            finishOnce?.run()
            return
        }

        val views = RemoteViews(context.packageName, getLayoutResource())
        val appContext = context.applicationContext
        val engineId = getEngineViewId()
        try {
            val executor = App.executorService
            if (executor == null) {
                finishOnce?.run()
                return
            }
            executor.execute {
                try {
                    val result = try {
                        AppListHelper.getFilteredPackageNames(appContext, true).size.toString()
                    } catch (exception: RuntimeException) {
                        LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, exception.message)
                        "—"
                    }
                    if (manager.getAppWidgetInfo(widgetId) != null) {
                        lastTargetCounts[widgetId] = result
                        views.setTextViewText(countId, result)
                        if (engineId != 0) {
                            views.setTextViewText(engineId, getEngineLabel(appContext))
                        }
                        manager.partiallyUpdateAppWidget(widgetId, views)
                    }
                } finally {
                    finishOnce?.run()
                }
            }
        } catch (exception: RuntimeException) {
            LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, exception.message)
            finishOnce?.run()
        }
    }

    private fun setVisibility(views: RemoteViews, viewId: Int, visible: Boolean) {
        if (viewId != 0) {
            views.setViewVisibility(viewId, if (visible) View.VISIBLE else View.GONE)
        }
    }

    private fun getEngineLabel(context: Context): String = resolveEngineLabel(context)

    companion object {
        private const val ACTION_WIDGET = "dedeadend.killmyapps.action.WIDGET_ACTION"
        private const val ACTION_REFRESH = "dedeadend.killmyapps.action.WIDGET_REFRESH_COUNT"
        private const val ACTION_RESET = "dedeadend.killmyapps.action.WIDGET_RESET_IDLE"
        private const val EXTRA_ACTION = "widget_action"
        private const val EXTRA_WIDGET_ID = AppWidgetManager.EXTRA_APPWIDGET_ID
        private const val RESET_DELAY_MS = 3000L
        private const val BROADCAST_GUARD_MS = 45_000L

        private val isActionInProgress = AtomicBoolean(false)
        private val multiRefreshGeneration = AtomicLong(0L)
        private val pendingResetRunnables = ConcurrentHashMap<Int, Runnable>()
        private val lastTargetCounts = ConcurrentHashMap<Int, String>()

        private fun resolveEngineLabel(context: Context): String {
            val settings = App.settings ?: return context.getString(R.string.widget_engine_not_set)
            return when (settings.getInt(App.KILLER_MODE, 1)) {
                0, 1 -> context.getString(R.string.widget_engine_root)
                2, 3 -> context.getString(R.string.widget_engine_shizuku_plus)
                else -> context.getString(R.string.widget_engine_not_set)
            }
        }

        @JvmStatic
        fun refreshAllMultiWidgets(context: Context?) {
            refreshMultiWidgets(context, AppWidgetManager.INVALID_APPWIDGET_ID)
        }

        private fun refreshMultiWidgets(context: Context?, excludeWidgetId: Int) {
            if (context == null) return
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext) ?: return
            val ids1 = manager.getAppWidgetIds(ComponentName(appContext, MultiWidget1Provider::class.java))
                ?.filter { it != excludeWidgetId }
                .orEmpty()
            val ids2 = manager.getAppWidgetIds(ComponentName(appContext, MultiWidget2Provider::class.java))
                ?.filter { it != excludeWidgetId }
                .orEmpty()
            if (ids1.isEmpty() && ids2.isEmpty()) return

            val executor = App.executorService ?: return
            val gen = multiRefreshGeneration.incrementAndGet()
            executor.execute {
                if (gen != multiRefreshGeneration.get()) return@execute
                val countText = try {
                    AppListHelper.getFilteredPackageNames(appContext, true).size.toString()
                } catch (e: RuntimeException) {
                    LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, e.message)
                    "—"
                }
                if (gen != multiRefreshGeneration.get()) return@execute
                val engineLabel = resolveEngineLabel(appContext)
                applyMultiWidgetPartialUpdate(appContext, manager, ids1, R.layout.widget_multi_1, countText, engineLabel)
                applyMultiWidgetPartialUpdate(appContext, manager, ids2, R.layout.widget_multi_2, countText, engineLabel)
            }
        }

        private fun applyMultiWidgetPartialUpdate(
            appContext: Context,
            manager: AppWidgetManager,
            widgetIds: List<Int>,
            layoutRes: Int,
            countText: String,
            engineLabel: String
        ) {
            for (widgetId in widgetIds) {
                try {
                    if (manager.getAppWidgetInfo(widgetId) != null) {
                        lastTargetCounts[widgetId] = countText
                        val views = RemoteViews(appContext.packageName, layoutRes)
                        views.setTextViewText(R.id.widget_target_count, countText)
                        views.setTextViewText(R.id.widget_engine, engineLabel)
                        manager.partiallyUpdateAppWidget(widgetId, views)
                    }
                } catch (e: RuntimeException) {
                    LogHelper.create(LogHelper.TAG_WIDGET_PROVIDER, e.message)
                }
            }
        }

        private fun createGuardedFinisher(pendingResult: PendingResult?): Runnable? {
            if (pendingResult == null) return null
            val finished = AtomicBoolean(false)
            val timeoutRef = arrayOfNulls<Runnable>(1)
            val finishOnce = Runnable {
                if (!finished.compareAndSet(false, true)) return@Runnable
                val timeout = timeoutRef[0]
                if (timeout != null) {
                    App.handler?.removeCallbacks(timeout)
                }
                pendingResult.finish()
            }
            App.handler?.let { handler ->
                timeoutRef[0] = finishOnce
                handler.postDelayed(finishOnce, BROADCAST_GUARD_MS)
            }
            return finishOnce
        }
    }
}
