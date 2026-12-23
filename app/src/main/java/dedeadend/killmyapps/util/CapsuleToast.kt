package dedeadend.killmyapps.util

import android.app.Activity
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import dedeadend.killmyapps.App
import dedeadend.killmyapps.R
import java.lang.ref.WeakReference

class CapsuleToast private constructor(activity: Activity) {

    private var capsuleView: View? = null
    private var progressBar: ProgressBar? = null
    private var iconView: ImageView? = null
    private var textView: TextView? = null
    private val showTextRunnable = Runnable { animateSecond() }
    private val dismissRunnable = Runnable { dismiss() }
    private var dismissed = false

    init {
        dismissActiveToast()
        val rootView = activity.findViewById<ViewGroup>(android.R.id.content)
        if (rootView == null) {
            dismissed = true
        } else {
            val view = LayoutInflater.from(activity).inflate(R.layout.capsule_toast, rootView, false)
            capsuleView = view
            val toolbar = activity.findViewById<View>(R.id.toolbar)
            if (toolbar != null) {
                val toolbarBottom = toolbar.bottom
                val marginInPx = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    16f,
                    activity.resources.displayMetrics
                ).toInt()
                val params = view.layoutParams as ViewGroup.MarginLayoutParams
                if (toolbarBottom > 0) {
                    params.topMargin = toolbarBottom + marginInPx
                    view.layoutParams = params
                } else {
                    toolbar.post {
                        if (!dismissed && capsuleView != null) {
                            val lp = view.layoutParams as ViewGroup.MarginLayoutParams
                            lp.topMargin = toolbar.bottom + marginInPx
                            view.layoutParams = lp
                        }
                    }
                }
            }
            progressBar = view.findViewById(R.id.capsule_progress)
            iconView = view.findViewById(R.id.capsule_icon)
            textView = view.findViewById(R.id.capsule_text)

            view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}

                override fun onViewDetachedFromWindow(v: View) {
                    dismissed = true
                    cancelPending()
                    view.animate().cancel()
                    clearIfActive()
                    clearViewRefs()
                }
            })

            rootView.addView(view)
            activeToastRef = WeakReference(this)
        }
    }

    private fun clearViewRefs() {
        capsuleView = null
        progressBar = null
        iconView = null
        textView = null
    }

    private fun clearIfActive() {
        if (activeToastRef?.get() === this) {
            activeToastRef = null
        }
    }

    private fun showProgress(message: String) {
        iconView?.visibility = View.GONE
        progressBar?.visibility = View.VISIBLE
        textView?.text = message
        animateIn()
    }

    fun updateSuccess(message: String) {
        if (dismissed) return
        progressBar?.visibility = View.GONE
        iconView?.setImageResource(R.drawable.ic_success)
        iconView?.visibility = View.VISIBLE
        textView?.text = message
        dismissWithDelay()
    }

    fun updateError(message: String) {
        if (dismissed) return
        progressBar?.visibility = View.GONE
        iconView?.setImageResource(R.drawable.ic_fail)
        iconView?.visibility = View.VISIBLE
        textView?.text = message
        dismissWithDelay()
    }

    private fun showStatic(message: String) {
        progressBar?.visibility = View.GONE
        iconView?.setImageResource(R.drawable.ic_info)
        iconView?.visibility = View.VISIBLE
        textView?.text = message
        animateIn()
        dismissWithDelay()
    }

    private fun animateIn() {
        val view = capsuleView ?: return
        textView?.visibility = View.GONE
        view.alpha = 0f
        view.scaleX = 0f
        view.scaleY = 0f
        view.visibility = View.VISIBLE
        view.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(260L)
            .withLayer()
            .start()
        App.handler?.postDelayed(showTextRunnable, 340L)
    }

    private fun animateSecond() {
        if (!dismissed) {
            textView?.visibility = View.VISIBLE
        }
    }

    fun dismiss() {
        if (dismissed) return
        dismissed = true
        cancelPending()
        textView?.visibility = View.GONE
        val view = capsuleView
        if (view == null) {
            clearIfActive()
            return
        }
        view.animate().cancel()
        view.animate()
            .scaleX(0f)
            .scaleY(0f)
            .alpha(0f)
            .setDuration(260L)
            .setStartDelay(250L)
            .withLayer()
            .withEndAction {
                (view.parent as? ViewGroup)?.removeView(view)
                clearIfActive()
                clearViewRefs()
            }
            .start()
    }

    private fun dismissImmediate() {
        dismissed = true
        cancelPending()
        clearIfActive()
        capsuleView?.let { view ->
            view.animate().cancel()
            (view.parent as? ViewGroup)?.removeView(view)
        }
        clearViewRefs()
    }

    private fun dismissWithDelay() {
        App.handler?.removeCallbacks(dismissRunnable)
        App.handler?.postDelayed(dismissRunnable, 2800L)
    }

    private fun cancelPending() {
        App.handler?.removeCallbacks(showTextRunnable)
        App.handler?.removeCallbacks(dismissRunnable)
    }

    companion object {
        private var activeToastRef: WeakReference<CapsuleToast>? = null

        private fun dismissActiveToast() {
            activeToastRef?.get()?.dismissImmediate()
            activeToastRef = null
        }

        private fun isActivityUsable(activity: Activity?): Boolean {
            return activity != null && !activity.isFinishing && !activity.isDestroyed
        }

        @JvmStatic
        fun showInfo(activity: Activity?, message: String) {
            if (!isActivityUsable(activity) || activity == null) return
            val toast = CapsuleToast(activity)
            if (!toast.dismissed) {
                toast.showStatic(message)
            }
        }

        @JvmStatic
        fun showLoading(activity: Activity?, message: String): CapsuleToast? {
            if (!isActivityUsable(activity) || activity == null) return null
            val toast = CapsuleToast(activity)
            if (toast.dismissed) return null
            toast.showProgress(message)
            return toast
        }
    }
}
