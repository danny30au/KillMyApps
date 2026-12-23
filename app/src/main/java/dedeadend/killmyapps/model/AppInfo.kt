package dedeadend.killmyapps.model

import android.graphics.drawable.Drawable
import java.util.Locale

class AppInfo(name: String?, pkgName: String?, val icon: Drawable?) : Comparable<AppInfo> {
    val pkgName: String = pkgName ?: ""
    val name: String = name ?: this.pkgName

    /** Precomputed lowercase name and package name for allocation-free sorting and filtering. */
    val sortKey: String = this.name.lowercase(Locale.ROOT)
    val pkgSortKey: String = this.pkgName.lowercase(Locale.ROOT)

    override fun compareTo(other: AppInfo): Int {
        val cmp = this.sortKey.compareTo(other.sortKey)
        if (cmp != 0) return cmp
        return this.pkgName.compareTo(other.pkgName)
    }
}
