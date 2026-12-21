package dedeadend.killmyapps.ui.home;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.Button;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import dedeadend.killmyapps.R;

public class InfoDialogFragment extends DialogFragment {

    private ObjectAnimator objectAnimator;

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        View contentView = getLayoutInflater().inflate(R.layout.dialog_info, null);
        Dialog dialog = new Dialog(requireContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(contentView);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
        setCancelable(true);
        contentView.setOnClickListener(v -> dismissAllowingStateLoss());
        View card = contentView.findViewById(R.id.dialog_info_card);
        if (card != null) {
            card.setOnClickListener(v -> {
                // Consume taps inside the card so only outside taps dismiss.
            });
        }

        Button close = contentView.findViewById(R.id.close_dialog_btn);
        close.setOnClickListener(v -> dismissAllowingStateLoss());

        View icon = contentView.findViewById(R.id.dialog_icon);
        objectAnimator = ObjectAnimator.ofPropertyValuesHolder(icon,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 0.8f, 1.0f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.8f, 1.0f)
        );
        objectAnimator.setDuration(2000L);
        objectAnimator.setRepeatCount(ValueAnimator.INFINITE);
        objectAnimator.setRepeatMode(ValueAnimator.REVERSE);
        objectAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        return dialog;
    }

    @Override
    public void onStart() {
        super.onStart();
        if (objectAnimator != null) {
            View target = (View) objectAnimator.getTarget();
            if (target != null) target.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            objectAnimator.start();
        }
    }

    @Override
    public void onStop() {
        if (objectAnimator != null) {
            objectAnimator.cancel();
            View target = (View) objectAnimator.getTarget();
            if (target != null) target.setLayerType(View.LAYER_TYPE_NONE, null);
        }
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        objectAnimator = null;
        super.onDestroyView();
    }
}
