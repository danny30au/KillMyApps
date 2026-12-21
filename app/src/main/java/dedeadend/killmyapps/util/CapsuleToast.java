package dedeadend.killmyapps.util;

import android.app.Activity;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.lang.ref.WeakReference;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.R;

public class CapsuleToast {

    private static WeakReference<CapsuleToast> activeToastRef;

    private final View capsuleView;
    private final ProgressBar progressBar;
    private final ImageView iconView;
    private final TextView textView;
    private final Runnable showTextRunnable = this::animateSecond;
    private final Runnable dismissRunnable = this::dismiss;
    private boolean dismissed;

    private CapsuleToast(Activity activity) {
        dismissActiveToast();
        ViewGroup rootView = activity.findViewById(android.R.id.content);
        if (rootView == null) {
            capsuleView = null;
            progressBar = null;
            iconView = null;
            textView = null;
            dismissed = true;
            return;
        }
        capsuleView = LayoutInflater.from(activity).inflate(R.layout.capsule_toast, rootView, false);
        View toolbar = activity.findViewById(R.id.toolbar);
        if (toolbar != null) {
            int toolbarBottom = toolbar.getBottom();
            int marginInPx = (int) TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    16,
                    activity.getResources().getDisplayMetrics()
            );
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) capsuleView.getLayoutParams();
            if (toolbarBottom > 0) {
                params.topMargin = toolbarBottom + marginInPx;
                capsuleView.setLayoutParams(params);
            } else {
                toolbar.post(() -> {
                    if (!dismissed && capsuleView != null) {
                        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) capsuleView.getLayoutParams();
                        lp.topMargin = toolbar.getBottom() + marginInPx;
                        capsuleView.setLayoutParams(lp);
                    }
                });
            }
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
                dismissed = true;
                cancelPending();
                capsuleView.animate().cancel();
                clearIfActive();
            }
        });

        rootView.addView(capsuleView);
        activeToastRef = new WeakReference<>(this);
    }

    private static void dismissActiveToast() {
        if (activeToastRef == null) return;
        CapsuleToast previous = activeToastRef.get();
        if (previous != null) {
            previous.dismissImmediate();
        }
        activeToastRef = null;
    }

    private void clearIfActive() {
        if (activeToastRef != null && activeToastRef.get() == this) {
            activeToastRef = null;
        }
    }

    private static boolean isActivityUsable(Activity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }

    public static void showInfo(Activity activity, String message) {
        if (!isActivityUsable(activity)) return;
        CapsuleToast toast = new CapsuleToast(activity);
        if (!toast.dismissed) {
            toast.showStatic(message);
        }
    }

    public static CapsuleToast showLoading(Activity activity, String message) {
        if (!isActivityUsable(activity)) return null;
        CapsuleToast toast = new CapsuleToast(activity);
        if (toast.dismissed) return null;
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
                .setDuration(260L)
                .withLayer()
                .start();
        App.handler.postDelayed(showTextRunnable, 340L);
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
        clearIfActive();
        textView.setVisibility(View.GONE);
        capsuleView.animate().cancel();
        capsuleView.animate()
                .scaleX(0f)
                .scaleY(0f)
                .alpha(0f)
                .setDuration(260L)
                .setStartDelay(250L)
                .withLayer()
                .withEndAction(() -> {
                    ViewGroup parent = (ViewGroup) capsuleView.getParent();
                    if (parent != null)
                        parent.removeView(capsuleView);
                })
                .start();
    }

    private void dismissImmediate() {
        if (dismissed) return;
        dismissed = true;
        cancelPending();
        clearIfActive();
        if (capsuleView != null) {
            capsuleView.animate().cancel();
            ViewGroup parent = (ViewGroup) capsuleView.getParent();
            if (parent != null) {
                parent.removeView(capsuleView);
            }
        }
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