package dedeadend.killmyapps.ui.home

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import dedeadend.killmyapps.App
import dedeadend.killmyapps.data.Killer
import dedeadend.killmyapps.model.AppInfo
import dedeadend.killmyapps.util.AppListHelper
import dedeadend.killmyapps.util.LogHelper
import dedeadend.killmyapps.widget.BaseWidgetProvider
import java.util.concurrent.atomic.AtomicInteger

class HomeViewModel : ViewModel() {

    private val appsList = MutableLiveData<List<AppInfo>>()
    private val refreshGeneration = AtomicInteger()

    fun getAppsList(): LiveData<List<AppInfo>> = appsList

    @JvmOverloads
    fun refreshList(forceRefreshCache: Boolean = false) {
        val gen = refreshGeneration.incrementAndGet()
        val executor = App.uiLoadExecutorService
        if (executor == null) {
            appsList.value = appsList.value ?: emptyList()
            return
        }
        executor.execute {
            val apps: List<AppInfo>? = try {
                val ctx = App.context
                if (ctx == null) {
                    null
                } else {
                    ArrayList(AppListHelper.getFilteredAppsList(ctx, false, forceRefreshCache)).apply {
                        sort()
                    }
                }
            } catch (e: Exception) {
                LogHelper.create(LogHelper.TAG_APP_LIST, e.message)
                null
            }

            App.handler?.post {
                if (gen == refreshGeneration.get()) {
                    appsList.value = apps ?: (appsList.value ?: emptyList())
                }
            }
        }
    }

    fun checkForRefresh() {
        val current = appsList.value
        if (current.isNullOrEmpty()) {
            refreshList()
        }
    }

    fun clearList(): Int {
        val current = appsList.value
        val size = current?.size ?: 0
        refreshGeneration.incrementAndGet()
        appsList.value = ArrayList()
        return size
    }

    fun removeApp(pkgName: String?) {
        if (pkgName == null) return
        val current = appsList.value
        if (current.isNullOrEmpty()) return
        val updated = ArrayList<AppInfo>(current.size)
        var removed = false
        for (info in current) {
            if (!removed && info.pkgName == pkgName) {
                removed = true
                continue
            }
            updated.add(info)
        }
        if (removed) {
            refreshGeneration.incrementAndGet()
            appsList.value = updated
        }
    }

    fun onKillAllAppsClicked(onResultListener: OnResultListener) {
        val current = appsList.value
        if (current.isNullOrEmpty()) {
            onResultListener.onKillSuccessfully(0)
            return
        }
        // Snapshot package names on caller thread to avoid races with LiveData mutations.
        val packages = ArrayList<String>(current.size)
        for (info in current) {
            packages.add(info.pkgName)
        }

        val executor = App.killExecutorService
        if (executor == null) {
            onResultListener.onKillFailed(false)
            return
        }
        executor.execute {
            val outcome = Killer.executeBatch(packages, false, true)
            App.handler?.post {
                if (outcome.success) {
                    clearList()
                    BaseWidgetProvider.refreshAllMultiWidgets(App.context)
                    onResultListener.onKillSuccessfully(packages.size)
                    if (outcome.killSelf) {
                        App.handler?.postDelayed({ Killer.selfDestruct() }, 300L)
                    }
                } else {
                    refreshList(false)
                    onResultListener.onKillFailed(outcome.accessError)
                }
            }
        }
    }

    fun onKillSingleAppClicked(pkgName: String?, onResultListener: OnResultListener) {
        val executor = App.killExecutorService
        if (executor == null) {
            onResultListener.onKillFailed(false)
            return
        }
        executor.execute {
            val outcome = Killer.killAppOutcome(pkgName)
            App.handler?.post {
                if (outcome.success) {
                    BaseWidgetProvider.refreshAllMultiWidgets(App.context)
                    onResultListener.onKillSuccessfully(1)
                    if (outcome.killSelf) {
                        App.handler?.postDelayed({ Killer.selfDestruct() }, 300L)
                    }
                } else {
                    onResultListener.onKillFailed(outcome.accessError)
                }
            }
        }
    }

    interface OnResultListener {
        fun onKillSuccessfully(count: Int)
        fun onKillFailed(accessError: Boolean)
    }
}
