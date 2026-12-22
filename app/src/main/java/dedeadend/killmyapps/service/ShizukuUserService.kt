package dedeadend.killmyapps.service

import android.util.Log
import dedeadend.killmyapps.IKillAppService
import dedeadend.killmyapps.util.KillCommandHelper
import dedeadend.killmyapps.util.LogHelper
import kotlin.system.exitProcess

class ShizukuUserService : IKillAppService.Stub() {

    override fun killApp(pkgName: String?, level: Int): Boolean {
        val script = KillCommandHelper.buildSingleKillScript(pkgName, level) ?: return false
        return runScript(script) == 0
    }

    override fun killListOfApps(packages: List<String>?, level: Int): Int {
        return KillCommandHelper.runBatch(packages, level, false) { runScript(it) }
    }

    override fun killAndSleep(packages: List<String>?, level: Int): Int {
        return KillCommandHelper.runBatch(packages, level, true) { runScript(it) }
    }

    override fun sleep(): Boolean {
        return runScript(KillCommandHelper.buildSleepScript()) == 0
    }

    override fun destroy() {
        exitProcess(0)
    }

    companion object {
        private fun runScript(script: String): Int {
            return try {
                val process = ProcessBuilder("sh").redirectErrorStream(true).start()
                KillCommandHelper.executeProcess(process, script, true)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                e.message?.let { Log.w(LogHelper.TAG_SHIZUKU_PLUS, it) }
                -1
            } catch (e: Exception) {
                e.message?.let { Log.w(LogHelper.TAG_SHIZUKU_PLUS, it) }
                -1
            }
        }
    }
}
