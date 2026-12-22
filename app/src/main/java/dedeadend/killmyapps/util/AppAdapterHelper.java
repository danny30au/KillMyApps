package dedeadend.killmyapps.util;

import static android.content.Intent.FLAG_ACTIVITY_NEW_TASK;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;

import dedeadend.killmyapps.App;

public final class AppAdapterHelper {

    private static final Interpolator SCROLL_INTERPOLATOR = new DecelerateInterpolator();

    private AppAdapterHelper() {
    }

    public static final class DisplayPrefs {
        public boolean appInfoEnabled;
        public boolean longClickEnabled;
        public boolean showPackageNameEnabled;
        public boolean scrollAnimationEnabled;

        public DisplayPrefs() {
            reload();
        }

        public boolean reload() {
            boolean prevShowPkg = this.showPackageNameEnabled;
            if (App.settings == null) {
                appInfoEnabled = true;
                longClickEnabled = true;
                showPackageNameEnabled = true;
                scrollAnimationEnabled = false;
                return prevShowPkg != showPackageNameEnabled;
            }
            appInfoEnabled = App.settings.getBoolean(App.CLICK_TO_APP_INFO, true);
            longClickEnabled = App.settings.getBoolean(App.LONG_CLICK_TO_MENU, true);
            showPackageNameEnabled = App.settings.getBoolean(App.SHOW_PKG_NAME, true);
            scrollAnimationEnabled = App.settings.getBoolean(App.SHOW_SCROLL_ANIMATION, false);
            return prevShowPkg != showPackageNameEnabled;
        }
    }

    public static void animateTap(View v) {
        v.animate().cancel();
        v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(100L).withEndAction(() ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(100L).start()
        ).start();
    }

    public static void applyScrollAnimation(View itemView, boolean enabled) {
        if (enabled) {
            itemView.animate().cancel();
            itemView.setScaleX(0.85f);
            itemView.setScaleY(0.85f);
            itemView.setAlpha(0f);
            itemView.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(220L)
                    .setInterpolator(SCROLL_INTERPOLATOR)
                    .start();
        } else {
            resetItemView(itemView);
        }
    }

    public static void resetItemView(View itemView) {
        itemView.animate().cancel();
        itemView.setScaleX(1f);
        itemView.setScaleY(1f);
        itemView.setAlpha(1f);
    }

    public static void openAppDetails(Context context, String pkgName) {
        if (context == null || pkgName == null) return;
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setFlags(FLAG_ACTIVITY_NEW_TASK);
        intent.setData(Uri.fromParts("package", pkgName.trim(), null));
        try {
            context.startActivity(intent);
        } catch (ActivityNotFoundException ignored) {
        }
    }
}
