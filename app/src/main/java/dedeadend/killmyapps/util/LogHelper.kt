package dedeadend.killmyapps.util

import android.content.pm.ApplicationInfo
import android.util.Log
import dedeadend.killmyapps.App

object LogHelper {
    private const val BASE_TAG = "LogHelper/"
    const val TAG_SU = BASE_TAG + "SU"
    const val TAG_SHIZUKU = BASE_TAG + "Shizuku"
    const val TAG_SHIZUKU_PLUS = BASE_TAG + "ShizukuPlus"
    const val TAG_AUTO_KILL = BASE_TAG + "AutoKill"
    const val TAG_QUICK_ACTIONS = BASE_TAG + "QuickActions"
    const val TAG_WIDGET_PROVIDER = BASE_TAG + "WidgetProvider"
    const val TAG_APP_LIST = BASE_TAG + "AppList"

    @Volatile
    private var debuggableCache: Boolean? = null

    private fun isDebuggable(): Boolean {
        debuggableCache?.let { return it }
        val ctx = App.context ?: return false
        val info = ctx.applicationInfo
        val debuggable = info != null && (info.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        debuggableCache = debuggable
        return debuggable
    }

    @JvmStatic
    fun create(tag: String, message: String?) {
        if (isDebuggable() && message != null) {
            Log.w(tag, message)
        }
    }
}
