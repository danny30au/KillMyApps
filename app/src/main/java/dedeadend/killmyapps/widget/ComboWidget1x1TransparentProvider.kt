package dedeadend.killmyapps.widget

import dedeadend.killmyapps.R
import dedeadend.killmyapps.util.QuickActionsHelper

class ComboWidget1x1TransparentProvider : BaseWidgetProvider() {
    override fun getLayoutResource(): Int = R.layout.widget_combo_1x1_transparent

    override fun getIdleStatus(): String = "Kill + Sleep"

    override fun getStatusViewId(): Int = R.id.widget_status

    override fun getActionViewIds(): IntArray = intArrayOf(R.id.widget_kill_sleep_button)

    override fun getActions(): IntArray = intArrayOf(QuickActionsHelper.ACTION_COMBO)

    override fun getProgressViewId(): Int = R.id.widget_progress

    override fun getIdleIconViewId(): Int = R.id.widget_icon_idle

    override fun getSuccessIconViewId(): Int = R.id.widget_icon_success

    override fun getFailureIconViewId(): Int = R.id.widget_icon_fail
}
