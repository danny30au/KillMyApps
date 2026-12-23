package dedeadend.killmyapps.util

import dedeadend.killmyapps.App
import dedeadend.killmyapps.data.Killer

object QuickActionsHelper {

    const val ACTION_KILL = 1
    const val ACTION_SLEEP = 2
    const val ACTION_COMBO = 3

    const val STATUS_ALL_DEAD = "All Dead"
    const val STATUS_FAILED = "Failed"
    const val STATUS_SLEPT = "Slept"
    const val STATUS_KILLING = "Killing..."
    const val STATUS_SLEEPING = "Sleeping..."

    fun interface Callback {
        fun onComplete(result: Result)
    }

    open class Result @JvmOverloads constructor(
        @JvmField val success: Boolean,
        @JvmField val status: String,
        @JvmField val killSelf: Boolean = false
    )

    @JvmStatic
    @JvmOverloads
    fun runAsync(action: Int, callback: Callback?, allowInteractivePrompt: Boolean = true) {
        val executor = App.killExecutorService
        if (executor == null) {
            val failed = Result(false, STATUS_FAILED)
            val mainHandler = App.handler
            if (mainHandler != null) {
                mainHandler.post { callback?.onComplete(failed) }
            } else {
                callback?.onComplete(failed)
            }
            return
        }
        executor.execute {
            var result: Result? = null
            try {
                result = execute(action, allowInteractivePrompt)
            } catch (e: Exception) {
                LogHelper.create(LogHelper.TAG_QUICK_ACTIONS, e.message)
                result = Result(false, STATUS_FAILED)
            } finally {
                val finalResult = result ?: Result(false, STATUS_FAILED)
                App.handler?.post {
                    callback?.onComplete(finalResult)
                    if (finalResult.killSelf) {
                        App.handler?.postDelayed({ Killer.selfDestruct() }, 300L)
                    }
                }
            }
        }
    }

    private fun execute(action: Int, allowInteractivePrompt: Boolean): Result {
        if (action == ACTION_KILL) {
            val ctx = App.context ?: return Result(false, STATUS_FAILED)
            val packages = AppListHelper.getFilteredPackageNames(ctx, true)
            var targetCount = 0
            for (pkg in packages) {
                if (App.PACKAGE_NAME == pkg || KillCommandHelper.isSafePackageName(pkg)) {
                    targetCount++
                }
            }
            if (targetCount == 0) return Result(true, STATUS_ALL_DEAD)
            val outcome = Killer.executeBatch(packages, false, allowInteractivePrompt)
            if (!outcome.success) return Result(false, STATUS_FAILED)
            return Result(true, "$targetCount Dead", outcome.killSelf)
        }
        if (action == ACTION_COMBO) {
            val ctx = App.context ?: return Result(false, STATUS_FAILED)
            val packages = AppListHelper.getFilteredPackageNames(ctx, true)
            val outcome = Killer.executeBatch(packages, true, allowInteractivePrompt)
            return if (outcome.success) {
                Result(true, STATUS_SLEPT, outcome.killSelf)
            } else {
                Result(false, STATUS_FAILED)
            }
        }
        if (action == ACTION_SLEEP) {
            return if (Killer.sleep(allowInteractivePrompt)) {
                Result(true, STATUS_SLEPT)
            } else {
                Result(false, STATUS_FAILED)
            }
        }
        return Result(false, STATUS_FAILED)
    }
}
