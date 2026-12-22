package dedeadend.killmyapps.util

object SuUtils {
    @JvmStatic
    fun killApp(pkgName: String?, level: Int): Boolean {
        val script = KillCommandHelper.buildSingleKillScript(pkgName, level) ?: return false
        return runScript(script) == 0
    }

    @JvmStatic
    fun killListOfPackages(packages: List<String>?, level: Int): Int {
        return KillCommandHelper.runBatch(packages, level, false, ::runScript)
    }

    @JvmStatic
    fun killAndSleepPackages(packages: List<String>?, level: Int): Int {
        return KillCommandHelper.runBatch(packages, level, true, ::runScript)
    }

    @JvmStatic
    fun sleep(): Boolean {
        return runScript(KillCommandHelper.buildSleepScript()) == 0
    }

    private fun runScript(script: String): Int {
        return try {
            val process = ProcessBuilder("su").redirectErrorStream(true).start()
            KillCommandHelper.executeProcess(process, script, true)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            LogHelper.create(LogHelper.TAG_SU, e.message)
            -1
        } catch (e: Exception) {
            LogHelper.create(LogHelper.TAG_SU, e.message)
            -1
        }
    }
}
