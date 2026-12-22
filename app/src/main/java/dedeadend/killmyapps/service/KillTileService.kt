package dedeadend.killmyapps.service

import dedeadend.killmyapps.util.QuickActionsHelper

class KillTileService : BaseTileService() {
    override fun getAction(): Int = QuickActionsHelper.ACTION_KILL

    override fun getIdleLabel(): String = "Kill Apps"

    override fun getWorkingLabel(): String = QuickActionsHelper.STATUS_KILLING
}
