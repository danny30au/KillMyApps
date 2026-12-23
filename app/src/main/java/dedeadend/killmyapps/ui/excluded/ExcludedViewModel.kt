package dedeadend.killmyapps.ui.excluded

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import dedeadend.killmyapps.App
import dedeadend.killmyapps.model.AppInfo
import dedeadend.killmyapps.model.PKGName
import dedeadend.killmyapps.util.AppListHelper
import dedeadend.killmyapps.util.LogHelper
import dedeadend.killmyapps.widget.BaseWidgetProvider
import java.util.concurrent.atomic.AtomicInteger

class ExcludedViewModel : ViewModel() {

    class SelectionState internal constructor(
        @JvmField val excludedApps: List<AppInfo>,
        @JvmField val includedApps: List<AppInfo>
    )

    private val selectionState = MutableLiveData<SelectionState>()
    private val refreshGeneration = AtomicInteger()

    fun getSelectionState(): LiveData<SelectionState> = selectionState

    @JvmOverloads
    fun refreshList(forceRefreshCache: Boolean = false) {
        val gen = refreshGeneration.incrementAndGet()
        val uiExecutor = App.uiLoadExecutorService
        val dbExecutor = App.dbExecutorService
        if (uiExecutor == null || dbExecutor == null) {
            selectionState.value = selectionState.value ?: SelectionState(emptyList(), emptyList())
            return
        }
        uiExecutor.execute {
            val allApps: List<AppInfo>? = try {
                val ctx = App.context
                if (ctx == null) null else AppListHelper.getAppsList(ctx, false, forceRefreshCache)
            } catch (e: Exception) {
                LogHelper.create(LogHelper.TAG_APP_LIST, e.message)
                null
            }
            if (allApps == null) {
                App.handler?.post {
                    if (gen == refreshGeneration.get()) {
                        selectionState.value = selectionState.value ?: SelectionState(emptyList(), emptyList())
                    }
                }
                return@execute
            }
            dbExecutor.execute {
                val state: SelectionState? = try {
                    val pkgs = App.database?.getAllBlocking() ?: emptyList()

                    val excludedSet = HashSet<String>(pkgs.size * 2 + 1)
                    for (pkg in pkgs) {
                        excludedSet.add(pkg.name)
                    }

                    // Single O(N) partition pass instead of O(N*M) ArrayList.remove calls.
                    val exApps = ArrayList<AppInfo>(excludedSet.size)
                    val incApps = ArrayList<AppInfo>(allApps.size)
                    for (app in allApps) {
                        if (excludedSet.contains(app.pkgName)) {
                            exApps.add(app)
                        } else {
                            incApps.add(app)
                        }
                    }

                    exApps.sort()
                    incApps.sort()

                    SelectionState(exApps, incApps)
                } catch (e: Exception) {
                    LogHelper.create(LogHelper.TAG_APP_LIST, e.message)
                    null
                }
                App.handler?.post {
                    if (gen == refreshGeneration.get()) {
                        selectionState.value = state ?: (selectionState.value ?: SelectionState(emptyList(), emptyList()))
                    }
                }
            }
        }
    }

    private fun moveInSelectionState(appInfo: AppInfo?, toExcluded: Boolean) {
        val current = selectionState.value
        if (current == null || appInfo == null) return
        refreshGeneration.incrementAndGet()
        val pkgName = appInfo.pkgName
        val newEx = ArrayList(current.excludedApps)
        val newInc = ArrayList(current.includedApps)
        newEx.removeAll { it.pkgName == pkgName }
        newInc.removeAll { it.pkgName == pkgName }
        if (toExcluded) {
            newEx.add(appInfo)
            newEx.sort()
        } else {
            newInc.add(appInfo)
            newInc.sort()
        }
        selectionState.value = SelectionState(newEx, newInc)
    }

    fun addExcluded(appInfo: AppInfo) {
        moveInSelectionState(appInfo, true)
        val pkgName = appInfo.pkgName
        App.dbExecutorService?.execute {
            try {
                App.database?.insertBlocking(PKGName(pkgName))
                BaseWidgetProvider.refreshAllMultiWidgets(App.context)
            } catch (e: Exception) {
                LogHelper.create(LogHelper.TAG_APP_LIST, e.message)
            }
        }
    }

    fun removeExcluded(appInfo: AppInfo) {
        moveInSelectionState(appInfo, false)
        val pkgName = appInfo.pkgName
        App.dbExecutorService?.execute {
            try {
                App.database?.deleteBlocking(PKGName(pkgName))
                BaseWidgetProvider.refreshAllMultiWidgets(App.context)
            } catch (e: Exception) {
                LogHelper.create(LogHelper.TAG_APP_LIST, e.message)
            }
        }
    }
}
