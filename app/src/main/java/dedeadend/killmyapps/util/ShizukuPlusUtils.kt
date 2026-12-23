package dedeadend.killmyapps.util

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.Looper
import dedeadend.killmyapps.App
import dedeadend.killmyapps.IKillAppService
import dedeadend.killmyapps.service.ShizukuUserService
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

object ShizukuPlusUtils {

    private const val TIMEOUT_SECONDS = 10L
    private const val PERMISSION_TIMEOUT_SECONDS = 30L
    private const val SHIZUKU_REQ_CODE = 1001
    private val BIND_LOCK = Any()

    @Volatile
    private var killAppService: IKillAppService? = null

    @Volatile
    private var bindLatch: CountDownLatch? = null

    private var activeConnection: ServiceConnection? = null

    private fun createUserServiceArgs(): Shizuku.UserServiceArgs {
        val pkgName = App.context?.packageName ?: App.PACKAGE_NAME
        return Shizuku.UserServiceArgs(
            ComponentName(pkgName, ShizukuUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shizuku")
            .debuggable(false)
            .version(3)
    }

    private fun createServiceConnection(): ServiceConnection {
        return object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                synchronized(BIND_LOCK) {
                    if (activeConnection !== this) return
                    killAppService = IKillAppService.Stub.asInterface(binder)
                    val latch = bindLatch
                    bindLatch = null
                    latch?.countDown()
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                synchronized(BIND_LOCK) {
                    if (activeConnection !== this) return
                    killAppService = null
                    val latch = bindLatch
                    bindLatch = null
                    latch?.countDown()
                }
            }
        }
    }

    @JvmStatic
    @JvmOverloads
    fun checkShizuku(allowInteractivePrompt: Boolean = true): Boolean {
        return try {
            if (!Shizuku.pingBinder()) return false

            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return true

            if (!allowInteractivePrompt) return false

            if (Looper.myLooper() == Looper.getMainLooper()) {
                LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, "checkShizuku called on main thread while awaiting permission")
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
                if (!permissionLatch.await(PERMISSION_TIMEOUT_SECONDS, TimeUnit.SECONDS)) return false

                grantResult.get() == PackageManager.PERMISSION_GRANTED &&
                    Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            } finally {
                Shizuku.removeRequestPermissionResultListener(listener)
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.message)
            false
        } catch (e: Exception) {
            LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.message)
            false
        }
    }

    private fun isServiceAlive(): Boolean {
        val service = killAppService ?: return false
        val binder = service.asBinder()
        return binder != null && binder.isBinderAlive
    }

    private fun ensureServiceBound(): Boolean {
        if (isServiceAlive()) return true

        if (Looper.myLooper() == Looper.getMainLooper()) {
            LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, "ensureServiceBound called on main thread")
            return false
        }

        var latch: CountDownLatch? = null
        var staleConnection: ServiceConnection? = null
        var bindFailed = false
        synchronized(BIND_LOCK) {
            if (isServiceAlive()) return true

            latch = bindLatch
            if (latch == null || latch.count == 0L) {
                if (!checkShizuku(false)) return false

                staleConnection = activeConnection
                val newLatch = CountDownLatch(1)
                latch = newLatch
                bindLatch = newLatch
                val connection = createServiceConnection()
                activeConnection = connection
                try {
                    Shizuku.bindUserService(createUserServiceArgs(), connection)
                } catch (e: Exception) {
                    LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.message)
                    if (activeConnection === connection) {
                        activeConnection = null
                    }
                    if (bindLatch === newLatch) {
                        bindLatch = null
                    }
                    bindFailed = true
                }
            }
        }
        staleConnection?.let { unbindQuietly(it, false) }
        if (bindFailed) return isServiceAlive()

        val currentLatch = latch ?: return isServiceAlive()
        return try {
            val connected = currentLatch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!connected) {
                clearPendingBind(currentLatch)
                return isServiceAlive()
            }
            isServiceAlive()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            clearPendingBind(currentLatch)
            LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.message)
            false
        } catch (e: Exception) {
            clearPendingBind(currentLatch)
            LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.message)
            false
        }
    }

    @JvmStatic
    fun unbindService() {
        val connectionToUnbind: ServiceConnection? = synchronized(BIND_LOCK) {
            val current = activeConnection
            activeConnection = null
            killAppService = null
            val latch = bindLatch
            bindLatch = null
            latch?.countDown()
            current
        }
        connectionToUnbind?.let { unbindQuietly(it, true) }
    }

    private fun unbindQuietly(connection: ServiceConnection, remove: Boolean) {
        try {
            Shizuku.unbindUserService(createUserServiceArgs(), connection, remove)
        } catch (_: Exception) {
        }
    }

    private fun clearPendingBind(latch: CountDownLatch) {
        val staleConnection: ServiceConnection? = synchronized(BIND_LOCK) {
            if (bindLatch === latch) {
                bindLatch = null
                val current = activeConnection
                activeConnection = null
                current
            } else {
                null
            }
        }
        staleConnection?.let { unbindQuietly(it, false) }
    }

    private fun invalidateService(service: IKillAppService) {
        val staleConnection: ServiceConnection? = synchronized(BIND_LOCK) {
            if (killAppService === service) {
                killAppService = null
                bindLatch = null
                val current = activeConnection
                activeConnection = null
                current
            } else {
                null
            }
        }
        staleConnection?.let { unbindQuietly(it, false) }
    }

    @JvmStatic
    fun killApp(pkgName: String?, level: Int): Boolean {
        for (attempt in 0 until 2) {
            if (!ensureServiceBound()) return false
            val service = killAppService ?: continue
            try {
                return service.killApp(pkgName, level)
            } catch (e: Exception) {
                LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.message)
                invalidateService(service)
            }
        }
        return false
    }

    @JvmStatic
    fun killListOfPackages(packages: List<String>?, level: Int): Int {
        return runBatch(packages, level, false)
    }

    @JvmStatic
    fun killAndSleepPackages(packages: List<String>?, level: Int): Int {
        return runBatch(packages, level, true)
    }

    private fun runBatch(packages: List<String>?, level: Int, includeSleep: Boolean): Int {
        if (packages == null) return -1
        if (packages.isEmpty() && !includeSleep) return 0

        for (attempt in 0 until 2) {
            if (!ensureServiceBound()) return -1
            val service = killAppService ?: continue
            try {
                return if (includeSleep) {
                    service.killAndSleep(packages, level)
                } else {
                    service.killListOfApps(packages, level)
                }
            } catch (e: Exception) {
                LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.message)
                invalidateService(service)
            }
        }
        return -1
    }

    @JvmStatic
    fun sleep(): Boolean {
        for (attempt in 0 until 2) {
            if (!ensureServiceBound()) return false
            val service = killAppService ?: continue
            try {
                return service.sleep()
            } catch (e: Exception) {
                LogHelper.create(LogHelper.TAG_SHIZUKU_PLUS, e.message)
                invalidateService(service)
            }
        }
        return false
    }
}
