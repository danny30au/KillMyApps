package dedeadend.killmyapps

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.NavigationUI
import dedeadend.killmyapps.databinding.ActivityMainBinding
import dedeadend.killmyapps.util.CapsuleToast

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var logoAnimator: ObjectAnimator
    private var currentDestinationId = R.id.navigation_home

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val window = window
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val isNightMode = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = !isNightMode
        }
        if (Build.VERSION.SDK_INT < 35) {
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.TRANSPARENT
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Defer service/alarm sync onto the main queue so it runs right after layout without racing UI toggles.
        binding.root.post { App.initAutoKillServices() }

        val navHostFragment = supportFragmentManager
            .findFragmentById(R.id.nav_host_fragment_activity_main) as? NavHostFragment
        if (navHostFragment != null) {
            val navController = navHostFragment.navController
            NavigationUI.setupWithNavController(binding.navView, navController)
            navController.addOnDestinationChangedListener { _, destination, _ ->
                currentDestinationId = destination.id
                hideSearchKeyboard()
                binding.searchLayout.animate().cancel()
                binding.searchLayout.visibility = View.GONE
                if (currentDestinationId == R.id.navigation_settings) {
                    binding.donateLayout.animate().cancel()
                    binding.donateLayout.scaleX = 1f
                    binding.donateLayout.scaleY = 1f
                    binding.donateLayout.alpha = 0f
                    binding.donateLayout.visibility = View.VISIBLE
                    binding.donateLayout.animate()
                        .alpha(1f)
                        .setDuration(250L)
                        .setStartDelay(100L)
                        .withLayer()
                        .start()
                } else {
                    binding.donateLayout.animate().cancel()
                    binding.donateLayout.scaleX = 1f
                    binding.donateLayout.scaleY = 1f
                    binding.donateLayout.visibility = View.GONE
                }
            }
        }

        val toolbarInitialLeft = binding.toolbar.paddingLeft
        val toolbarInitialRight = binding.toolbar.paddingRight
        val toolbarInitialBottom = binding.toolbar.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.toolbar) { v, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(
                toolbarInitialLeft + insets.left,
                insets.top,
                toolbarInitialRight + insets.right,
                toolbarInitialBottom
            )
            windowInsets
        }

        val navInitialLeft = binding.navView.paddingLeft
        val navInitialTop = binding.navView.paddingTop
        val navInitialRight = binding.navView.paddingRight
        ViewCompat.setOnApplyWindowInsetsListener(binding.navView) { v, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(
                navInitialLeft + insets.left,
                navInitialTop,
                navInitialRight + insets.right,
                insets.bottom
            )
            windowInsets
        }

        logoAnimator = ObjectAnimator.ofFloat(binding.logo, View.ROTATION, 0f, 360f).apply {
            duration = 6000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
        }

        binding.searchEditText.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.hideSoftInputFromWindow(v.windowToken, 0)
                v.clearFocus()
                true
            } else {
                false
            }
        }

        binding.searchLayout.setOnClickListener {
            binding.searchEditText.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(binding.searchEditText, 0)
        }

        binding.donateLayout.setOnClickListener { v ->
            v.animate().cancel()
            v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(120L).withEndAction {
                v.animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
            }.start()
            try {
                val urlIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://nowpayments.io/donation/dedeadend/"))
                startActivity(urlIntent)
                CapsuleToast.showInfo(this@MainActivity, getString(R.string.donate_thank_you))
            } catch (_: ActivityNotFoundException) {
                CapsuleToast.showInfo(this@MainActivity, getString(R.string.no_browser_found))
            }
        }
    }

    override fun onStart() {
        super.onStart()
        binding.logo.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        logoAnimator.start()
    }

    override fun onStop() {
        logoAnimator.cancel()
        binding.logo.setLayerType(View.LAYER_TYPE_NONE, null)
        binding.searchLayout.animate().cancel()
        if (binding.searchLayout.visibility == View.VISIBLE) {
            binding.searchLayout.alpha = 1f
        }
        binding.donateLayout.animate().cancel()
        binding.donateLayout.scaleX = 1f
        binding.donateLayout.scaleY = 1f
        if (binding.donateLayout.visibility == View.VISIBLE) {
            binding.donateLayout.alpha = 1f
        }
        super.onStop()
    }

    /**
     * Safely updates toolbar search visibility only if the caller is still the active destination,
     * avoiding cross-fragment lifecycle races during tab switches.
     */
    fun setSearchBarVisible(ownerDestinationId: Int, visible: Boolean) {
        if (!::binding.isInitialized || currentDestinationId != ownerDestinationId) return
        binding.searchLayout.animate().cancel()
        if (visible) {
            if (binding.searchLayout.visibility != View.VISIBLE) {
                binding.searchLayout.alpha = 0f
                binding.searchLayout.visibility = View.VISIBLE
                binding.searchLayout.animate().alpha(1f).setDuration(250L).withLayer().start()
            } else if (binding.searchLayout.alpha < 1f) {
                binding.searchLayout.animate().alpha(1f).setDuration(250L).withLayer().start()
            }
        } else {
            binding.searchLayout.visibility = View.GONE
        }
    }

    private fun hideSearchKeyboard() {
        if (!::binding.isInitialized) return
        if (binding.searchEditText.hasFocus()) {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(binding.searchEditText.windowToken, 0)
            binding.searchEditText.clearFocus()
        }
    }

    fun getSearchEditText(): EditText = binding.searchEditText
}
