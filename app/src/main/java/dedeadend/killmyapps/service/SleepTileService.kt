package dedeadend.killmyapps.service

import dedeadend.killmyapps.util.QuickActionsHelper

class SleepTileService : BaseTileService() {
    override fun getAction(): Int = QuickActionsHelper.ACTION_SLEEP

    override fun getIdleLabel(): String = "Sleep"

    override fun getWorkingLabel(): String = QuickActionsHelper.STATUS_SLEEPING
}
