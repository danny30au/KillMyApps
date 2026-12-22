package dedeadend.killmyapps.widget

import dedeadend.killmyapps.R
import dedeadend.killmyapps.util.QuickActionsHelper

class KillAppsWidgetProvider : BaseWidgetProvider() {
    override fun getLayoutResource(): Int = R.layout.widget_kill_apps

    override fun getIdleStatus(): String = "Ready to Kill"

    override fun getActionViewIds(): IntArray = intArrayOf(R.id.widget_action_kill)

    override fun getActions(): IntArray = intArrayOf(QuickActionsHelper.ACTION_KILL)

    override fun getStatusViewId(): Int = R.id.widget_status

    override fun getOpenAppViewId(): Int = R.id.widget_container

    override fun getIdleIconViewId(): Int = R.id.widget_icon_run

    override fun getSuccessIconViewId(): Int = R.id.widget_icon_success

    override fun getProgressViewId(): Int = R.id.widget_progress

    override fun getFailureIconViewId(): Int = R.id.widget_icon_fail
}
