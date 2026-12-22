package dedeadend.killmyapps.service

import dedeadend.killmyapps.util.QuickActionsHelper

class ComboTileService : BaseTileService() {
    override fun getAction(): Int = QuickActionsHelper.ACTION_COMBO

    override fun getIdleLabel(): String = "Kill + Sleep"

    override fun getWorkingLabel(): String = QuickActionsHelper.STATUS_KILLING
}
