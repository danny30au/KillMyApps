package dedeadend.killmyapps.widget

import dedeadend.killmyapps.R
import dedeadend.killmyapps.util.QuickActionsHelper

class MultiWidget1Provider : BaseWidgetProvider() {
    override fun getLayoutResource(): Int = R.layout.widget_multi_1

    override fun getIdleStatus(): String = "TARGETS"

    override fun getStatusViewId(): Int = R.id.widget_status

    override fun getActionViewIds(): IntArray =
        intArrayOf(R.id.widget_action_kill, R.id.widget_action_sleep, R.id.widget_action_combo)

    override fun getActions(): IntArray =
        intArrayOf(QuickActionsHelper.ACTION_KILL, QuickActionsHelper.ACTION_SLEEP, QuickActionsHelper.ACTION_COMBO)

    override fun getTargetCountViewId(): Int = R.id.widget_target_count

    override fun getRefreshViewId(): Int = R.id.widget_refresh

    override fun getEngineViewId(): Int = R.id.widget_engine

    override fun getOpenAppViewId(): Int = R.id.widget_container

    override fun getProgressViewId(): Int = R.id.widget_progress
}
