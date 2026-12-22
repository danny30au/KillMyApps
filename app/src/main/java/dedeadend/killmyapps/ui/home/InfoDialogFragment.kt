package dedeadend.killmyapps.ui.home

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.Button
import androidx.fragment.app.DialogFragment
import dedeadend.killmyapps.R

class InfoDialogFragment : DialogFragment() {

    private var objectAnimator: ObjectAnimator? = null

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val contentView = layoutInflater.inflate(R.layout.dialog_info, null)
        val dialog = Dialog(requireContext())
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(contentView)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        }
        isCancelable = true
        contentView.setOnClickListener { dismissAllowingStateLoss() }
        contentView.findViewById<View?>(R.id.dialog_info_card)?.setOnClickListener {
            // Consume taps inside the card so only outside taps dismiss.
        }

        contentView.findViewById<Button>(R.id.close_dialog_btn).setOnClickListener {
            dismissAllowingStateLoss()
        }

        val icon = contentView.findViewById<View>(R.id.dialog_icon)
        objectAnimator = ObjectAnimator.ofPropertyValuesHolder(
            icon,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 0.8f, 1.0f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.8f, 1.0f)
        ).apply {
            duration = 2000L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
        }
        return dialog
    }

    override fun onStart() {
        super.onStart()
        objectAnimator?.let { animator ->
            (animator.target as? View)?.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            animator.start()
        }
    }

    override fun onStop() {
        objectAnimator?.let { animator ->
            animator.cancel()
            (animator.target as? View)?.setLayerType(View.LAYER_TYPE_NONE, null)
        }
        super.onStop()
    }

    override fun onDestroyView() {
        objectAnimator = null
        super.onDestroyView()
    }
}
