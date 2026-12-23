package dedeadend.killmyapps.ui.excluded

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
import dedeadend.killmyapps.databinding.FragmentExcludedBinding
import dedeadend.killmyapps.model.AppInfo
import dedeadend.killmyapps.util.CapsuleToast

class ExcludedFragment : Fragment(), ExcludedRecyclerViewAdapter.OnIconClickListener {

    private var binding: FragmentExcludedBinding? = null
    private lateinit var excludedViewModel: ExcludedViewModel
    private var searchEditText: EditText? = null
    private var adapter: ExcludedRecyclerViewAdapter? = null
    private var lastHasItems: Boolean? = null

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
        excludedViewModel = ViewModelProvider(this)[ExcludedViewModel::class.java]
        val inflated = FragmentExcludedBinding.inflate(inflater, container, false)
        binding = inflated
        return inflated.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = binding ?: return
        b.excludedRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        b.excludedRecyclerView.setHasFixedSize(true)
        b.excludedRecyclerView.setItemViewCacheSize(20)
        b.excludedRecyclerView.itemAnimator = null

        val excludedAdapter = ExcludedRecyclerViewAdapter(this)
        adapter = excludedAdapter
        b.excludedRecyclerView.adapter = excludedAdapter

        excludedViewModel.getSelectionState().observe(viewLifecycleOwner) { state ->
            val currentBinding = binding ?: return@observe
            val currentAdapter = adapter ?: return@observe
            if (state == null) return@observe
            currentBinding.refreshLayout.isRefreshing = false
            currentAdapter.submitLists(state.excludedApps, state.includedApps)
            updateSearchVisibility(state.excludedApps.isNotEmpty() || state.includedApps.isNotEmpty())
        }

        b.refreshLayout.setOnRefreshListener { excludedViewModel.refreshList(true) }
    }

    override fun onStart() {
        super.onStart()
        val mainActivity = activity as? MainActivity
        if (mainActivity != null) {
            val editText = mainActivity.getSearchEditText()
            searchEditText = editText
            editText.addTextChangedListener(searchWatcher)
        }
        adapter?.refreshPreferences()
        lastHasItems = null
        val current = excludedViewModel.getSelectionState().value
        if (current != null) {
            updateSearchVisibility(current.excludedApps.isNotEmpty() || current.includedApps.isNotEmpty())
        }
    }

    override fun onResume() {
        super.onResume()
        val editText = searchEditText
        if (editText != null && editText.length() > 0) {
            editText.setText("")
        }
        excludedViewModel.refreshList(false)
    }

    override fun onStop() {
        searchEditText?.removeTextChangedListener(searchWatcher)
        searchEditText = null
        super.onStop()
    }

    override fun onDestroyView() {
        searchEditText?.removeTextChangedListener(searchWatcher)
        searchEditText = null
        binding?.excludedRecyclerView?.adapter = null
        adapter = null
        binding = null
        super.onDestroyView()
    }

    private fun updateSearchVisibility(hasItems: Boolean) {
        if (!isAdded) return
        if (lastHasItems == hasItems) return
        lastHasItems = hasItems
        (activity as? MainActivity)?.setSearchBarVisible(R.id.navigation_excluded, hasItems)
    }

    override fun onAddIconClick(appInfo: AppInfo) {
        excludedViewModel.addExcluded(appInfo)
        CapsuleToast.showInfo(activity, "\"${appInfo.name}\" added to selection list")
    }

    override fun onRemoveIconClick(appInfo: AppInfo) {
        excludedViewModel.removeExcluded(appInfo)
        CapsuleToast.showInfo(activity, "\"${appInfo.name}\" removed from selection list")
    }

    override fun onAppInfoLongClicked(v: View, pkgName: String) {
        val clipboardManager = App.context?.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboardManager != null) {
            clipboardManager.setPrimaryClip(ClipData.newPlainText("pkgName", pkgName))
            CapsuleToast.showInfo(activity, "package name copied to clipboard")
        }
    }
}
