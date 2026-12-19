package dedeadend.killmyapps.util;

import android.app.Activity;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.R;

public class CapsuleToast {

    private final View capsuleView;
    private final ProgressBar progressBar;
    private final ImageView iconView;
    private final TextView textView;
    private final Runnable showTextRunnable = this::animateSecond;
    private final Runnable dismissRunnable = this::dismiss;
    private boolean dismissed;

    private CapsuleToast(Activity activity) {
        ViewGroup rootView = activity.findViewById(android.R.id.content);
        capsuleView = LayoutInflater.from(activity).inflate(R.layout.capsule_toast, rootView, false);
        View toolbar = activity.findViewById(R.id.toolbar);
        if (toolbar != null) {
            int statusBarBottom = toolbar.getBottom();
            int marginInPx = (int) TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    16,
                    activity.getResources().getDisplayMetrics()
            );
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) capsuleView.getLayoutParams();
            params.topMargin = statusBarBottom + marginInPx;
            capsuleView.setLayoutParams(params);
        }
        progressBar = capsuleView.findViewById(R.id.capsule_progress);
        iconView = capsuleView.findViewById(R.id.capsule_icon);
        textView = capsuleView.findViewById(R.id.capsule_text);

        capsuleView.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                cancelPending();
                capsuleView.animate().cancel();
            }
        });

        rootView.addView(capsuleView);
    }

    private static boolean isActivityUsable(Activity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }

    public static void showInfo(Activity activity, String message) {
        if (!isActivityUsable(activity)) return;
        CapsuleToast toast = new CapsuleToast(activity);
        toast.showStatic(message);
    }

    public static CapsuleToast showLoading(Activity activity, String message) {
        if (!isActivityUsable(activity)) return null;
        CapsuleToast toast = new CapsuleToast(activity);
        toast.showProgress(message);
        return toast;
    }

    private void showProgress(String message) {
        iconView.setVisibility(View.GONE);
        progressBar.setVisibility(View.VISIBLE);
        textView.setText(message);
        animateIn();
    }

    public void updateSuccess(String message) {
        if (dismissed) return;
        progressBar.setVisibility(View.GONE);
        iconView.setImageResource(R.drawable.ic_success);
        iconView.setVisibility(View.VISIBLE);
        textView.setText(message);
        dismissWithDelay();
    }

    public void updateError(String message) {
        if (dismissed) return;
        progressBar.setVisibility(View.GONE);
        iconView.setImageResource(R.drawable.ic_fail);
        iconView.setVisibility(View.VISIBLE);
        textView.setText(message);
        dismissWithDelay();
    }

    private void showStatic(String message) {
        progressBar.setVisibility(View.GONE);
        iconView.setImageResource(R.drawable.ic_info);
        iconView.setVisibility(View.VISIBLE);
        textView.setText(message);
        animateIn();
        dismissWithDelay();
    }

    private void animateIn() {
        textView.setVisibility(View.GONE);
        capsuleView.setAlpha(0f);
        capsuleView.setScaleX(0f);
        capsuleView.setScaleY(0f);
        capsuleView.setVisibility(View.VISIBLE);
        capsuleView.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(300L)
                .start();
        App.handler.postDelayed(showTextRunnable, 400L);
    }

    private void animateSecond() {
        if (!dismissed) {
            textView.setVisibility(View.VISIBLE);
        }
    }

    public void dismiss() {
        if (dismissed) return;
        dismissed = true;
        cancelPending();
        textView.setVisibility(View.GONE);
        capsuleView.animate().cancel();
        capsuleView.animate()
                .scaleX(0f)
                .scaleY(0f)
                .alpha(0f)
                .setDuration(300L)
                .setStartDelay(300L)
                .withEndAction(() -> {
                    ViewGroup parent = (ViewGroup) capsuleView.getParent();
                    if (parent != null)
                        parent.removeView(capsuleView);
                })
                .start();
    }

    private void dismissWithDelay() {
        App.handler.removeCallbacks(dismissRunnable);
        App.handler.postDelayed(dismissRunnable, 2800L);
    }

    private void cancelPending() {
        App.handler.removeCallbacks(showTextRunnable);
        App.handler.removeCallbacks(dismissRunnable);
    }
}