package dedeadend.killmyapps.model

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import java.util.Locale

class AppInfo : Comparable<AppInfo> {
    val name: String
    val pkgName: String

    /** Precomputed lowercase name for allocation-free sorting and filtering. */
    val sortKey: String
    val icon: Drawable?

    constructor(name: String?, pkgName: String?, icon: Drawable?) {
        this.pkgName = pkgName ?: ""
        this.name = name ?: this.pkgName
        this.sortKey = this.name.lowercase(Locale.ROOT)
        this.icon = icon
    }

    internal constructor(pm: PackageManager, applicationInfo: ApplicationInfo) {
        val label = applicationInfo.loadLabel(pm)
        this.pkgName = applicationInfo.packageName ?: ""
        this.name = label.toString()
        this.sortKey = this.name.lowercase(Locale.ROOT)
        this.icon = applicationInfo.loadIcon(pm)
    }

    internal constructor(pm: PackageManager, resolveInfo: ResolveInfo) {
        val label = resolveInfo.loadLabel(pm)
        this.pkgName = resolveInfo.activityInfo?.packageName ?: ""
        this.name = label.toString()
        this.sortKey = this.name.lowercase(Locale.ROOT)
        this.icon = resolveInfo.loadIcon(pm)
    }

    override fun compareTo(other: AppInfo): Int {
        val cmp = this.sortKey.compareTo(other.sortKey)
        if (cmp != 0) return cmp
        return this.pkgName.compareTo(other.pkgName)
    }

    object utils {
        @JvmStatic
        fun applicationInfoList2AppInfoList(
            context: Context,
            applicationsInfo: List<ApplicationInfo>
        ): List<AppInfo> {
            val pm = context.packageManager
            return applicationsInfo.map { AppInfo(pm, it) }
        }

        @JvmStatic
        fun resolveInfoList2AppInfoList(
            context: Context,
            resolvesInfo: List<ResolveInfo>
        ): List<AppInfo> {
            val pm = context.packageManager
            return resolvesInfo.map { AppInfo(pm, it) }
        }
    }
}
