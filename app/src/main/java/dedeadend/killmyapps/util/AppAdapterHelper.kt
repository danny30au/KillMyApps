package dedeadend.killmyapps.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.Interpolator
import dedeadend.killmyapps.App

object AppAdapterHelper {
    private val SCROLL_INTERPOLATOR: Interpolator = DecelerateInterpolator()

    class DisplayPrefs {
        var appInfoEnabled: Boolean = true
        var longClickEnabled: Boolean = true
        var showPackageNameEnabled: Boolean = true
        var scrollAnimationEnabled: Boolean = false

        init {
            reload()
        }

        fun reload(): Boolean {
            val prevShowPkg = showPackageNameEnabled
            val prefs = App.settings
            if (prefs == null) {
                appInfoEnabled = true
                longClickEnabled = true
                showPackageNameEnabled = true
                scrollAnimationEnabled = false
                return prevShowPkg != showPackageNameEnabled
            }
            appInfoEnabled = prefs.getBoolean(App.CLICK_TO_APP_INFO, true)
            longClickEnabled = prefs.getBoolean(App.LONG_CLICK_TO_MENU, true)
            showPackageNameEnabled = prefs.getBoolean(App.SHOW_PKG_NAME, true)
            scrollAnimationEnabled = prefs.getBoolean(App.SHOW_SCROLL_ANIMATION, false)
            return prevShowPkg != showPackageNameEnabled
        }
    }

    @JvmStatic
    fun animateTap(v: View) {
        v.animate().cancel()
        v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(100L).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(100L).start()
        }.start()
    }

    @JvmStatic
    fun applyScrollAnimation(itemView: View, enabled: Boolean) {
        if (enabled) {
            itemView.animate().cancel()
            itemView.scaleX = 0.85f
            itemView.scaleY = 0.85f
            itemView.alpha = 0f
            itemView.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(220L)
                .setInterpolator(SCROLL_INTERPOLATOR)
                .start()
        } else {
            resetItemView(itemView)
        }
    }

    @JvmStatic
    fun resetItemView(itemView: View) {
        itemView.animate().cancel()
        itemView.scaleX = 1f
        itemView.scaleY = 1f
        itemView.alpha = 1f
    }

    @JvmStatic
    fun openAppDetails(context: Context?, pkgName: String?) {
        if (context == null || pkgName == null) return
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            data = Uri.fromParts("package", pkgName.trim(), null)
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) {
        }
    }
}
