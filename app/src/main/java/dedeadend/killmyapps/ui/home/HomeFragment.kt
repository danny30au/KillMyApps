package dedeadend.killmyapps.ui.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import dedeadend.killmyapps.App
import dedeadend.killmyapps.MainActivity
import dedeadend.killmyapps.R
import dedeadend.killmyapps.databinding.FragmentHomeBinding
import dedeadend.killmyapps.model.AppInfo
import dedeadend.killmyapps.util.CapsuleToast

class HomeFragment : Fragment() {

    private var binding: FragmentHomeBinding? = null
    private lateinit var homeViewModel: HomeViewModel
    private var adapter: HomeRecyclerViewAdapter? = null
    private var searchEditText: EditText? = null
    private var killAllInProgress = false
    private val killingPackages = HashSet<String>()
    private var lastEmptyState: Boolean? = null

    private val searchWatcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            adapter?.filterList(s?.toString())
        }

        override fun afterTextChanged(s: Editable?) {}
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        homeViewModel = ViewModelProvider(this)[HomeViewModel::class.java]
        val inflated = FragmentHomeBinding.inflate(inflater, container, false)
        binding = inflated
        return inflated.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = binding ?: return
        b.homeRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        b.homeRecyclerView.setHasFixedSize(true)
        b.homeRecyclerView.setItemViewCacheSize(20)
        b.homeRecyclerView.itemAnimator = null

        val homeAdapter = HomeRecyclerViewAdapter(object : HomeRecyclerViewAdapter.OnItemClickListener {
            override fun onKillButtonClicked(pkgName: String, name: String) {
                if (killAllInProgress || !killingPackages.add(pkgName)) return
                val capsuleToast = CapsuleToast.showLoading(activity, "Killing...")
                homeViewModel.onKillSingleAppClicked(pkgName, object : HomeViewModel.OnResultListener {
                    override fun onKillSuccessfully(count: Int) {
                        killingPackages.remove(pkgName)
                        homeViewModel.removeApp(pkgName)
                        capsuleToast?.updateSuccess("\"$name\" is dead")
                        if (binding == null || !isAdded) return
                        if (adapter?.getTotalCount() == 0) {
                            updateEmptyState(true)
                            homeViewModel.checkForRefresh()
                        }
                    }

                    override fun onKillFailed(accessError: Boolean) {
                        killingPackages.remove(pkgName)
                        capsuleToast?.updateError("Failed")
                        if (binding == null || !isAdded) return
                        if (accessError) {
                            showInfoDialog()
                        }
                    }
                })
            }

            override fun onAppInfoLongClicked(v: View, pkgName: String) {
                val clipboardManager = App.context?.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                if (clipboardManager != null) {
                    clipboardManager.setPrimaryClip(ClipData.newPlainText("pkgName", pkgName))
                    CapsuleToast.showInfo(activity, "package name copied to clipboard")
                }
            }
        })
        adapter = homeAdapter
        b.homeRecyclerView.adapter = homeAdapter

        homeViewModel.getAppsList().observe(viewLifecycleOwner, ::onAppsListChanged)
        setListeners()

        if (App.consumeFirstRun()) {
            showInfoDialog()
        }
    }

    override fun onStart() {
        super.onStart()
        val mainActivity = requireActivity() as MainActivity
        val editText = mainActivity.getSearchEditText()
        searchEditText = editText
        editText.addTextChangedListener(searchWatcher)
        adapter?.refreshPreferences()
        lastEmptyState = null
        val current = homeViewModel.getAppsList().value
        if (current != null) {
            updateEmptyState(current.isEmpty())
        }
    }

    override fun onResume() {
        super.onResume()
        val editText = searchEditText
        if (editText != null && editText.length() > 0) {
            editText.setText("")
        }
        homeViewModel.refreshList(false)
    }

    override fun onStop() {
        searchEditText?.removeTextChangedListener(searchWatcher)
        searchEditText = null
        binding?.let { b ->
            b.allDead.animate().cancel()
            if (b.allDead.visibility == View.VISIBLE) {
                b.allDead.alpha = 1f
            }
            b.killAllBtn.animate().cancel()
            b.killAllBtn.scaleX = 1f
            b.killAllBtn.scaleY = 1f
            if (b.killAllBtn.visibility == View.VISIBLE) {
                b.killAllBtn.alpha = 1f
            }
        }
        super.onStop()
    }

    override fun onDestroyView() {
        searchEditText?.removeTextChangedListener(searchWatcher)
        searchEditText = null
        binding?.homeRecyclerView?.adapter = null
        adapter = null
        binding = null
        super.onDestroyView()
    }

    private fun onAppsListChanged(appInfos: List<AppInfo>?) {
        val b = binding ?: return
        val homeAdapter = adapter ?: return
        b.refreshLayout.isRefreshing = false
        homeAdapter.submitList(appInfos)
        updateEmptyState(appInfos.isNullOrEmpty())
    }

    private fun updateEmptyState(isEmpty: Boolean) {
        val b = binding ?: return
        if (!isAdded) return
        if (lastEmptyState == isEmpty) return
        lastEmptyState = isEmpty

        b.allDead.animate().cancel()
        b.killAllBtn.animate().cancel()

        val mainActivity = activity as? MainActivity
        mainActivity?.setSearchBarVisible(R.id.navigation_home, !isEmpty)

        if (isEmpty) {
            b.killAllBtn.visibility = View.GONE
            if (b.allDeadImage.drawable == null) {
                b.allDeadImage.setImageResource(R.drawable.luffy)
            }
            b.allDead.alpha = 0f
            b.allDead.visibility = View.VISIBLE
            b.allDead.animate().alpha(1f).setDuration(800L).setStartDelay(200L).withLayer().start()
        } else {
            b.allDead.visibility = View.GONE
            b.killAllBtn.alpha = 0f
            b.killAllBtn.visibility = View.VISIBLE
            b.killAllBtn.animate().alpha(1f).setDuration(250L).withLayer().start()
        }
    }

    private fun setListeners() {
        val b = binding ?: return
        b.refreshLayout.setOnRefreshListener { homeViewModel.refreshList(true) }

        b.killAllBtn.setOnClickListener { v ->
            if (killAllInProgress || killingPackages.isNotEmpty()) return@setOnClickListener
            killAllInProgress = true
            v.animate().cancel()
            v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(120L).withEndAction {
                v.animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
            }.start()
            val capsuleToast = CapsuleToast.showLoading(activity, "Killing...")
            homeViewModel.onKillAllAppsClicked(object : HomeViewModel.OnResultListener {
                override fun onKillSuccessfully(count: Int) {
                    killAllInProgress = false
                    capsuleToast?.updateSuccess(if (count == 1) "1 app is dead" else "$count apps are dead")
                }

                override fun onKillFailed(accessError: Boolean) {
                    killAllInProgress = false
                    capsuleToast?.updateError("Failed")
                    if (binding == null || !isAdded) return
                    if (accessError) {
                        showInfoDialog()
                    }
                }
            })
        }
    }

    private fun showInfoDialog() {
        if (!isAdded) return
        if (parentFragmentManager.findFragmentByTag("info_dialog") == null) {
            InfoDialogFragment().show(parentFragmentManager, "info_dialog")
        }
    }
}
