package dedeadend.killmyapps.shortcut

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import dedeadend.killmyapps.App
import dedeadend.killmyapps.util.QuickActionsHelper
import dedeadend.killmyapps.widget.BaseWidgetProvider
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

class ShortcutActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setVisible(false)

        if (savedInstanceState != null) {
            finish()
            return
        }

        val action = when (intent?.action) {
            ACTION_KILL -> QuickActionsHelper.ACTION_KILL
            ACTION_SLEEP -> QuickActionsHelper.ACTION_SLEEP
            ACTION_COMBO -> QuickActionsHelper.ACTION_COMBO
            else -> {
                finish()
                return
            }
        }

        if (!isActionInProgress.compareAndSet(false, true)) {
            finish()
            return
        }

        val activityRef = WeakReference(this)
        try {
            QuickActionsHelper.runAsync(action, { result ->
                isActionInProgress.set(false)
                if (result.success && action != QuickActionsHelper.ACTION_SLEEP) {
                    BaseWidgetProvider.refreshAllMultiWidgets(App.context)
                }
                App.context?.let { ctx ->
                    Toast.makeText(ctx, result.status, Toast.LENGTH_SHORT).show()
                }
                val activity = activityRef.get()
                if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
                    activity.finish()
                }
            })
        } catch (_: RuntimeException) {
            isActionInProgress.set(false)
            finish()
        }
    }

    companion object {
        const val ACTION_KILL = "dedeadend.killmyapps.action.SHORTCUT_KILL"
        const val ACTION_SLEEP = "dedeadend.killmyapps.action.SHORTCUT_SLEEP"
        const val ACTION_COMBO = "dedeadend.killmyapps.action.SHORTCUT_COMBO"
        private val isActionInProgress = AtomicBoolean(false)
    }
}
