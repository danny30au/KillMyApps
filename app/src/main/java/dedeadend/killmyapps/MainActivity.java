package dedeadend.killmyapps;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.animation.LinearInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import dedeadend.killmyapps.databinding.ActivityMainBinding;
import dedeadend.killmyapps.util.CapsuleToast;

public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding binding;
    private ObjectAnimator logoAnimator;
    private int currentDestinationId = R.id.navigation_home;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window window = getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        if (android.os.Build.VERSION.SDK_INT < 35) {
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);
        }

        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        // Defer service/alarm sync onto the main queue so it runs right after layout without racing UI toggles.
        binding.getRoot().post(App::initAutoKillServices);

        NavHostFragment navHostFragment = (NavHostFragment) getSupportFragmentManager()
                .findFragmentById(R.id.nav_host_fragment_activity_main);
        if (navHostFragment != null) {
            NavController navController = navHostFragment.getNavController();
            NavigationUI.setupWithNavController(binding.navView, navController);
            navController.addOnDestinationChangedListener((controller, destination, arguments) -> {
                currentDestinationId = destination.getId();
                binding.searchLayout.animate().cancel();
                binding.searchLayout.setVisibility(View.GONE);
                if (currentDestinationId == R.id.navigation_settings) {
                    binding.donateLayout.animate().cancel();
                    binding.donateLayout.setScaleX(1f);
                    binding.donateLayout.setScaleY(1f);
                    binding.donateLayout.setAlpha(0f);
                    binding.donateLayout.setVisibility(View.VISIBLE);
                    binding.donateLayout.animate().alpha(1f).setDuration(250L).setStartDelay(100L).withLayer().start();
                } else {
                    binding.donateLayout.animate().cancel();
                    binding.donateLayout.setScaleX(1f);
                    binding.donateLayout.setScaleY(1f);
                    binding.donateLayout.setVisibility(View.GONE);
                }
            });
        }

        int toolbarInitialLeft = binding.toolbar.getPaddingLeft();
        int toolbarInitialRight = binding.toolbar.getPaddingRight();
        int toolbarInitialBottom = binding.toolbar.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(binding.toolbar, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout()
            );
            v.setPadding(
                    toolbarInitialLeft + insets.left,
                    insets.top,
                    toolbarInitialRight + insets.right,
                    toolbarInitialBottom
            );
            return windowInsets;
        });

        int navInitialLeft = binding.navView.getPaddingLeft();
        int navInitialTop = binding.navView.getPaddingTop();
        int navInitialRight = binding.navView.getPaddingRight();
        ViewCompat.setOnApplyWindowInsetsListener(binding.navView, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout()
            );
            v.setPadding(
                    navInitialLeft + insets.left,
                    navInitialTop,
                    navInitialRight + insets.right,
                    insets.bottom
            );
            return windowInsets;
        });

        logoAnimator = ObjectAnimator.ofFloat(binding.logo, View.ROTATION, 0f, 360f);
        logoAnimator.setDuration(6000);
        logoAnimator.setRepeatCount(ValueAnimator.INFINITE);
        logoAnimator.setInterpolator(new LinearInterpolator());

        binding.searchEditText.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null)
                    imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
                v.clearFocus();
                return true;
            }
            return false;
        });

        binding.searchLayout.setOnClickListener(v -> {
            binding.searchEditText.requestFocus();
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null)
                imm.showSoftInput(binding.searchEditText, InputMethodManager.SHOW_IMPLICIT);
        });

        binding.donateLayout.setOnClickListener(v -> {
            v.animate().cancel();
            v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(120L).withEndAction(() ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
            ).start();
            try {
                Intent urlIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://nowpayments.io/donation/dedeadend/"));
                startActivity(urlIntent);
                CapsuleToast.showInfo(MainActivity.this, getString(R.string.donate_thank_you));
            } catch (ActivityNotFoundException e) {
                CapsuleToast.showInfo(MainActivity.this, getString(R.string.no_browser_found));
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        binding.logo.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        logoAnimator.start();
    }

    @Override
    protected void onStop() {
        logoAnimator.cancel();
        binding.logo.setLayerType(View.LAYER_TYPE_NONE, null);
        super.onStop();
    }

    /**
     * Safely updates toolbar search visibility only if the caller is still the active destination,
     * avoiding cross-fragment lifecycle races during tab switches.
     */
    public void setSearchBarVisible(int ownerDestinationId, boolean visible) {
        if (binding == null || currentDestinationId != ownerDestinationId) return;
        binding.searchLayout.animate().cancel();
        if (visible) {
            if (binding.searchLayout.getVisibility() != View.VISIBLE) {
                binding.searchLayout.setAlpha(0f);
                binding.searchLayout.setVisibility(View.VISIBLE);
                binding.searchLayout.animate().alpha(1f).setDuration(250L).withLayer().start();
            }
        } else {
            binding.searchLayout.setVisibility(View.GONE);
        }
    }

    public CardView getSearchLayout() {
        return binding.searchLayout;
    }

    public EditText getSearchEditText() {
        return binding.searchEditText;
    }

    public CardView getDonateLayout() {
        return binding.donateLayout;
    }
}