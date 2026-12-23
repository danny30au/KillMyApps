package dedeadend.killmyapps.util

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.provider.AlarmClock
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.util.LruCache
import dedeadend.killmyapps.App
import dedeadend.killmyapps.model.AppInfo
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object AppListHelper {
    private const val ICON_SIZE_DP = 50
    private const val LABEL_CACHE_MAX_ENTRIES = 1024
    private val ICON_CACHE_MAX_KB = min(
        16 * 1024,
        max(4 * 1024, (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt())
    )
    private val ICON_CACHE = object : LruCache<String, Bitmap>(ICON_CACHE_MAX_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return max(1, value.byteCount / 1024)
        }
    }

    @Volatile
    private var lastIconSizePx = 0
    private val LABEL_CACHE = LruCache<String, String>(LABEL_CACHE_MAX_ENTRIES)

    @JvmStatic
    fun clearCaches() {
        ICON_CACHE.evictAll()
        LABEL_CACHE.evictAll()
    }

    /** Compares two drawables by reference or backing Bitmap so cached BitmapDrawable wrappers match. */
    @JvmStatic
    fun hasSameIcon(a: Drawable?, b: Drawable?): Boolean {
        if (a === b) return true
        if (a is BitmapDrawable && b is BitmapDrawable) {
            val ba = a.bitmap
            val bb = b.bitmap
            return ba != null && ba === bb
        }
        return false
    }

    @JvmStatic
    @JvmOverloads
    fun getAppsList(
        context: Context,
        forceHideKillMyApps: Boolean,
        forceRefreshCache: Boolean = false
    ): List<AppInfo> {
        if (forceRefreshCache) clearCaches()
        val applications = queryFilteredApplications(context, forceHideKillMyApps, false, false)
        return buildAppInfoList(context, applications)
    }

    @JvmStatic
    @JvmOverloads
    fun getFilteredAppsList(
        context: Context,
        forceHideKillMyApps: Boolean,
        forceRefreshCache: Boolean = false
    ): List<AppInfo> {
        if (forceRefreshCache) clearCaches()
        val applications = queryFilteredApplications(context, forceHideKillMyApps, true, true)
        return buildAppInfoList(context, applications)
    }

    /**
     * Fast path for kill engine, widgets, QS tiles, and auto-kill services:
     * returns only target package names without loading labels or icon drawables.
     */
    @JvmStatic
    fun getFilteredPackageNames(context: Context, forceHideKillMyApps: Boolean): List<String> {
        val applications = queryFilteredApplications(context, forceHideKillMyApps, true, true)
        return applications.map { it.packageName }
    }

    private fun queryFilteredApplications(
        context: Context,
        forceHideKillMyApps: Boolean,
        runningOnly: Boolean,
        applySelection: Boolean
    ): List<ApplicationInfo> {
        val prefs = App.settings ?: return emptyList()
        var selectionListHash: Set<String> = emptySet()
        var selectionMode = 0
        if (applySelection) {
            selectionMode = prefs.getInt(App.SELECTION_MODE, 0)
            val excludedList = App.database?.getAllBlocking().orEmpty()
            if (excludedList.isNotEmpty()) {
                val set = HashSet<String>(excludedList.size * 2)
                for (pkgName in excludedList) {
                    set.add(pkgName.name)
                }
                selectionListHash = set
            } else if (selectionMode == 1) {
                // Include mode with no selected packages can never match anything.
                return emptyList()
            }
        }

        val listMode = prefs.getInt(App.LIST_MODE, 0)
        val hideKillMyApps = forceHideKillMyApps || prefs.getBoolean(App.HIDE_KILL_MY_APPS, true)
        val hideDefaultLauncher = prefs.getBoolean(App.HIDE_DEFAULT_LAUNCHER, true)
        val hideDefaultAlarm = prefs.getBoolean(App.HIDE_DEFAULT_ALARM, true)
        val hideDefaultKeyboard = prefs.getBoolean(App.HIDE_DEFAULT_KEYBOARD, true)
        val hideDefaultDialer = prefs.getBoolean(App.HIDE_DEFAULT_DIALER, true)
        val hideDefaultSms = prefs.getBoolean(App.HIDE_DEFAULT_SMS, true)
        val hideCriticalPackages = prefs.getBoolean(App.HIDE_CRITICAL_SYSTEM_APPS, true)

        val pm = context.packageManager
        // Flags = 0 avoids deserializing every app's manifest <meta-data> Bundle over Binder IPC.
        val applications = try {
            pm.getInstalledApplications(0)
        } catch (_: Exception) {
            return emptyList()
        }

        val launcherPkg = if (hideDefaultLauncher) getLauncherPkgName(pm) else ""
        val alarmPkg = if (hideDefaultAlarm) getAlarmPkgName(pm) else ""
        val keyboardPkg = if (hideDefaultKeyboard) getDefaultKeyboardPkgName(context) else ""
        val dialerPkg = if (hideDefaultDialer) getDefaultDialerPkgName(context) else ""
        val smsPkg = if (hideDefaultSms) getDefaultSmsPkgName(context) else ""

        var launcherPkgNames: Set<String> = emptySet()
        if (listMode == 1) {
            val intent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val launcherApps = try {
                pm.queryIntentActivities(intent, 0)
            } catch (_: Exception) {
                emptyList()
            }
            val set = HashSet<String>(launcherApps.size * 2)
            for (resolveInfo in launcherApps) {
                resolveInfo.activityInfo?.packageName?.let { set.add(it) }
            }
            launcherPkgNames = set
        }

        val result = ArrayList<ApplicationInfo>(applications.size)
        for (app in applications) {
            if (runningOnly && (app.flags and ApplicationInfo.FLAG_STOPPED) != 0) {
                continue
            }

            val pkgName = app.packageName
            if (listMode == 0) {
                if ((app.flags and ApplicationInfo.FLAG_SYSTEM) != 0) continue
            } else if (listMode == 1) {
                if (pkgName !in launcherPkgNames) continue
            }

            if (applySelection) {
                if (selectionMode == 0 && pkgName in selectionListHash) continue
                if (selectionMode == 1 && pkgName !in selectionListHash) continue
            }

            if (hideKillMyApps && App.PACKAGE_NAME == pkgName) continue
            if (hideCriticalPackages && pkgName in CRITICAL_PACKAGES) continue
            if (hideDefaultLauncher && pkgName == launcherPkg) continue
            if (hideDefaultAlarm && pkgName == alarmPkg) continue
            if (hideDefaultKeyboard && pkgName == keyboardPkg) continue
            if (hideDefaultDialer && pkgName == dialerPkg) continue
            if (hideDefaultSms && pkgName == smsPkg) continue

            result.add(app)
        }
        return result
    }

    private fun buildAppInfoList(
        context: Context,
        applications: List<ApplicationInfo>
    ): List<AppInfo> {
        val pm = context.packageManager
        val res = context.resources
        val iconSizePx = max(1, (ICON_SIZE_DP * res.displayMetrics.density).roundToInt())
        if (lastIconSizePx != iconSizePx) {
            ICON_CACHE.evictAll()
            lastIconSizePx = iconSizePx
        }
        val appsList = ArrayList<AppInfo>(applications.size)

        for (app in applications) {
            val pkg = app.packageName
            var label = LABEL_CACHE.get(pkg)
            if (label == null) {
                label = try {
                    app.loadLabel(pm).toString()
                } catch (_: Exception) {
                    pkg
                }
                LABEL_CACHE.put(pkg, label)
            }

            val cachedBitmap = ICON_CACHE.get(pkg)
            val icon: Drawable? = if (cachedBitmap != null && !cachedBitmap.isRecycled) {
                BitmapDrawable(res, cachedBitmap)
            } else {
                val loadedIcon = try {
                    app.loadIcon(pm)
                } catch (_: Exception) {
                    try {
                        pm.defaultActivityIcon
                    } catch (_: Exception) {
                        null
                    }
                } catch (_: OutOfMemoryError) {
                    null
                }
                val scaled = toScaledBitmap(loadedIcon, iconSizePx)
                if (scaled != null) {
                    ICON_CACHE.put(pkg, scaled)
                    BitmapDrawable(res, scaled)
                } else {
                    loadedIcon
                }
            }

            appsList.add(AppInfo(label, pkg, icon))
        }
        return appsList
    }

    private fun toScaledBitmap(drawable: Drawable?, sizePx: Int): Bitmap? {
        if (drawable == null || sizePx <= 0) return null
        if (drawable is BitmapDrawable) {
            val src = drawable.bitmap
            if (src != null &&
                !src.isRecycled &&
                src.config != Bitmap.Config.HARDWARE &&
                src.width == sizePx &&
                src.height == sizePx
            ) {
                return src
            }
        }
        return try {
            val intrinsicW = drawable.intrinsicWidth
            val intrinsicH = drawable.intrinsicHeight
            var left = 0
            var top = 0
            var right = sizePx
            var bottom = sizePx
            if (intrinsicW > 0 && intrinsicH > 0 && intrinsicW != intrinsicH) {
                val scale = min(sizePx.toFloat() / intrinsicW, sizePx.toFloat() / intrinsicH)
                val drawW = max(1, (intrinsicW * scale).roundToInt())
                val drawH = max(1, (intrinsicH * scale).roundToInt())
                left = (sizePx - drawW) / 2
                top = (sizePx - drawH) / 2
                right = left + drawW
                bottom = top + drawH
            }
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(left, top, right, bottom)
            drawable.draw(canvas)
            bitmap
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    @JvmStatic
    fun getLauncherPkgName(context: Context): String {
        return getLauncherPkgName(context.packageManager)
    }

    private fun getLauncherPkgName(pm: PackageManager): String {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME) }
            val resolveInfo = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            resolveInfo?.activityInfo?.packageName ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    @JvmStatic
    fun getAlarmPkgName(context: Context): String {
        return getAlarmPkgName(context.packageManager)
    }

    private fun getAlarmPkgName(pm: PackageManager): String {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            val resolveInfo = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            resolveInfo?.activityInfo?.packageName ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    @JvmStatic
    fun getDefaultKeyboardPkgName(context: Context): String {
        return try {
            val defaultIme = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            )
            if (defaultIme != null) {
                val slash = defaultIme.indexOf('/')
                if (slash > 0) {
                    return defaultIme.substring(0, slash)
                }
            }
            ""
        } catch (_: Exception) {
            ""
        }
    }

    @JvmStatic
    fun getDefaultDialerPkgName(context: Context): String {
        return try {
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            telecomManager?.defaultDialerPackage ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    @JvmStatic
    fun getDefaultSmsPkgName(context: Context): String {
        return try {
            Telephony.Sms.getDefaultSmsPackage(context) ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    @JvmField
    val CRITICAL_PACKAGES: Set<String> = setOf(
        // === AOSP Core ===
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.providers.downloads",
        "com.android.providers.media",
        "com.android.bluetooth",
        "com.android.nfc",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.providers.settings",

        // === Google Service / MicroG ===
        "com.google.android.gms",
        "com.google.android.gsf",
        "org.microg.gms.droidguard",
        "com.google.android.packageinstaller",

        // === MIUI / HyperOS ===
        "com.miui.securitycenter",
        "com.miui.powerkeeper",
        "com.miui.guardprovider",
        "com.xiaomi.finddevice",
        "com.miui.core",
        "com.miui.home",

        // === One UI ===
        "com.samsung.android.lool",
        "com.samsung.android.securitylogagent",
        "com.samsung.android.biometrics.app.setting",
        "com.samsung.android.incallui",
        "com.samsung.android.sm_cn",

        // === ColorOS / OxygenOS ===
        "com.coloros.safecenter",
        "com.oplus.battery",
        "com.oplus.safe",

        // === EMUI ===
        "com.huawei.systemmanager"
    )
}
