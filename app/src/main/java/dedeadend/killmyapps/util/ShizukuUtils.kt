package dedeadend.killmyapps.util

import android.content.pm.PackageManager
import android.os.Looper
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

object ShizukuUtils {

    private const val TIMEOUT_SECONDS = 30L
    private const val SHIZUKU_REQ_CODE = 1001

    @JvmStatic
    @JvmOverloads
    fun checkShizuku(allowInteractivePrompt: Boolean = true): Boolean {
        return checkShizuku(LogHelper.TAG_SHIZUKU, allowInteractivePrompt)
    }

    internal fun checkShizuku(logTag: String, allowInteractivePrompt: Boolean): Boolean {
        return try {
            if (!Shizuku.pingBinder()) return false

            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return true

            if (!allowInteractivePrompt) return false

            if (Looper.myLooper() == Looper.getMainLooper()) {
                LogHelper.create(logTag, "checkShizuku called on main thread while awaiting permission")
                return false
            }

            val permissionLatch = CountDownLatch(1)
            val grantResult = AtomicInteger(PackageManager.PERMISSION_DENIED)

            val listener = Shizuku.OnRequestPermissionResultListener { requestCode, result ->
                if (requestCode == SHIZUKU_REQ_CODE) {
                    grantResult.set(result)
                    permissionLatch.countDown()
                }
            }

            Shizuku.addRequestPermissionResultListener(listener)
            try {
                if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return true

                Shizuku.requestPermission(SHIZUKU_REQ_CODE)
                if (!permissionLatch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) return false

                grantResult.get() == PackageManager.PERMISSION_GRANTED &&
                    Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            } finally {
                Shizuku.removeRequestPermissionResultListener(listener)
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            LogHelper.create(logTag, e.message)
            false
        } catch (e: Exception) {
            LogHelper.create(logTag, e.message)
            false
        }
    }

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
            val process = Shizuku.newProcess(arrayOf("sh"), null, null)
            KillCommandHelper.executeProcess(process, script, false)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            LogHelper.create(LogHelper.TAG_SHIZUKU, e.message)
            -1
        } catch (e: Exception) {
            LogHelper.create(LogHelper.TAG_SHIZUKU, e.message)
            -1
        }
    }
}
