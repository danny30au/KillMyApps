package dedeadend.killmyapps.data

import android.app.ActivityManager
import android.content.Context
import dedeadend.killmyapps.App
import dedeadend.killmyapps.util.ShizukuPlusUtils
import dedeadend.killmyapps.util.SuUtils

object Killer {

    class KillOutcome @JvmOverloads constructor(
        @JvmField val success: Boolean,
        @JvmField val killSelf: Boolean,
        @JvmField val accessError: Boolean = false
    )

    private fun normalizedKillerMode(rawMode: Int): Int = when (rawMode) {
        0 -> 1
        2 -> 3
        else -> rawMode
    }

    private fun ensureShizukuAccessIfNeeded(killerMode: Int, allowInteractivePrompt: Boolean): Boolean {
        if (killerMode == 3) return ShizukuPlusUtils.checkShizuku(allowInteractivePrompt)
        // Root mode (1) avoids spawning a redundant probe `su` process; failure is detected directly.
        return killerMode == 1
    }

    @JvmStatic
    @JvmOverloads
    fun killListOfPackages(packages: List<String>?, allowInteractivePrompt: Boolean = true): Boolean {
        val outcome = executeBatch(packages, false, allowInteractivePrompt)
        if (outcome.success && outcome.killSelf) {
            selfDestruct()
        }
        return outcome.success
    }

    /**
     * Executes a batch kill (and optional sleep) without immediately killing this process,
     * allowing callers to update UI/widgets/broadcasts before calling [selfDestruct].
     */
    @JvmStatic
    fun executeBatch(
        packages: List<String>?,
        includeSleep: Boolean,
        allowInteractivePrompt: Boolean
    ): KillOutcome {
        val settings = App.settings
        if (packages == null || settings == null) return KillOutcome(false, false)

        val killerMode = normalizedKillerMode(settings.getInt(App.KILLER_MODE, 1))
        val killLevel = settings.getInt(App.KILLER_LEVEL, 1)

        if (!ensureShizukuAccessIfNeeded(killerMode, allowInteractivePrompt)) {
            return KillOutcome(false, false, true)
        }

        val result = when (killerMode) {
            1 -> if (includeSleep) {
                SuUtils.killAndSleepPackages(packages, killLevel)
            } else {
                SuUtils.killListOfPackages(packages, killLevel)
            }
            3 -> if (includeSleep) {
                ShizukuPlusUtils.killAndSleepPackages(packages, killLevel)
            } else {
                ShizukuPlusUtils.killListOfPackages(packages, killLevel)
            }
            else -> return KillOutcome(false, false, true)
        }

        if (result == 0) return KillOutcome(true, false)
        if (result == 1) return KillOutcome(true, true)
        return KillOutcome(false, false, killerMode == 1)
    }

    @JvmStatic
    fun killAppOutcome(pkgName: String?): KillOutcome {
        val settings = App.settings
        if (pkgName.isNullOrEmpty() || settings == null) return KillOutcome(false, false)
        if (App.PACKAGE_NAME == pkgName) {
            return KillOutcome(true, true)
        }

        val killerMode = normalizedKillerMode(settings.getInt(App.KILLER_MODE, 1))
        val killLevel = settings.getInt(App.KILLER_LEVEL, 1)

        if (!ensureShizukuAccessIfNeeded(killerMode, true)) {
            return KillOutcome(false, false, true)
        }

        val ok = when (killerMode) {
            1 -> SuUtils.killApp(pkgName, killLevel)
            3 -> ShizukuPlusUtils.killApp(pkgName, killLevel)
            else -> return KillOutcome(false, false, true)
        }
        return KillOutcome(ok, false, killerMode == 1 && !ok)
    }

    @JvmStatic
    @JvmOverloads
    fun sleep(allowInteractivePrompt: Boolean = true): Boolean {
        val settings = App.settings ?: return false
        val killerMode = normalizedKillerMode(settings.getInt(App.KILLER_MODE, 1))
        if (!ensureShizukuAccessIfNeeded(killerMode, allowInteractivePrompt)) return false

        return when (killerMode) {
            1 -> SuUtils.sleep()
            3 -> ShizukuPlusUtils.sleep()
            else -> false
        }
    }

    @JvmStatic
    fun selfDestruct() {
        try {
            val activityManager = App.context?.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val appTasks = activityManager?.appTasks
            if (appTasks != null) {
                for (task in appTasks) {
                    if (task == null) continue
                    try {
                        task.finishAndRemoveTask()
                    } catch (_: RuntimeException) {
                    }
                }
            }
        } finally {
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }
}
