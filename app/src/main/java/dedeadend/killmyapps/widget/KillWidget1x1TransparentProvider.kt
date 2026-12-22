package dedeadend.killmyapps.widget

import dedeadend.killmyapps.R
import dedeadend.killmyapps.util.QuickActionsHelper

class KillWidget1x1TransparentProvider : BaseWidgetProvider() {
    override fun getLayoutResource(): Int = R.layout.widget_kill_1x1_transparent

    override fun getIdleStatus(): String = "KILL"

    override fun getStatusViewId(): Int = R.id.widget_status

    override fun getActionViewIds(): IntArray = intArrayOf(R.id.widget_container)

    override fun getActions(): IntArray = intArrayOf(QuickActionsHelper.ACTION_KILL)

    override fun getProgressViewId(): Int = R.id.widget_progress

    override fun getIdleIconViewId(): Int = R.id.widget_icon_idle

    override fun getSuccessIconViewId(): Int = R.id.widget_icon_success

    override fun getFailureIconViewId(): Int = R.id.widget_icon_fail
}
