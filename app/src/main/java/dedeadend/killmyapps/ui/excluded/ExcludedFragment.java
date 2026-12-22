package dedeadend.killmyapps.ui.excluded;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.MainActivity;
import dedeadend.killmyapps.R;
import dedeadend.killmyapps.databinding.FragmentExcludedBinding;
import dedeadend.killmyapps.model.AppInfo;
import dedeadend.killmyapps.util.CapsuleToast;

public class ExcludedFragment extends Fragment implements ExcludedRecyclerViewAdapter.OnIconClickListener {

    private FragmentExcludedBinding binding;
    private ExcludedViewModel excludedViewModel;
    private EditText searchEditText;
    private ExcludedRecyclerViewAdapter adapter;
    private Boolean lastHasItems;

    private final TextWatcher searchWatcher = new TextWatcher() {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
            if (adapter != null) {
                adapter.filterList(s.toString());
            }
        }

        @Override
        public void afterTextChanged(Editable s) {
        }
    };

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container, Bundle savedInstanceState) {
        excludedViewModel = new ViewModelProvider(this).get(ExcludedViewModel.class);
        binding = FragmentExcludedBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        binding.excludedRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.excludedRecyclerView.setHasFixedSize(true);
        binding.excludedRecyclerView.setItemViewCacheSize(20);
        binding.excludedRecyclerView.setItemAnimator(null);

        adapter = new ExcludedRecyclerViewAdapter(this);
        binding.excludedRecyclerView.setAdapter(adapter);

        excludedViewModel.getSelectionState().observe(getViewLifecycleOwner(), state -> {
            if (binding == null || adapter == null || state == null) return;
            binding.refreshLayout.setRefreshing(false);
            adapter.submitLists(state.excludedApps, state.includedApps);
            updateSearchVisibility(!state.excludedApps.isEmpty() || !state.includedApps.isEmpty());
        });

        binding.refreshLayout.setOnRefreshListener(() -> excludedViewModel.refreshList(true));
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getActivity() instanceof MainActivity) {
            searchEditText = ((MainActivity) getActivity()).getSearchEditText();
            searchEditText.addTextChangedListener(searchWatcher);
        }
        if (adapter != null) {
            adapter.refreshPreferences();
        }
        lastHasItems = null;
        ExcludedViewModel.SelectionState current = excludedViewModel.getSelectionState().getValue();
        if (current != null) {
            updateSearchVisibility(!current.excludedApps.isEmpty() || !current.includedApps.isEmpty());
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (searchEditText != null && searchEditText.length() > 0) {
            searchEditText.setText("");
        }
        excludedViewModel.refreshList(false);
    }

    @Override
    public void onStop() {
        if (searchEditText != null) {
            searchEditText.removeTextChangedListener(searchWatcher);
            searchEditText = null;
        }
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        if (binding != null) {
            binding.excludedRecyclerView.setAdapter(null);
        }
        searchEditText = null;
        adapter = null;
        binding = null;
        super.onDestroyView();
    }

    private void updateSearchVisibility(boolean hasItems) {
        if (!isAdded()) return;
        if (lastHasItems != null && lastHasItems == hasItems) return;
        lastHasItems = hasItems;
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).setSearchBarVisible(R.id.navigation_excluded, hasItems);
        }
    }

    @Override
    public void onAddIconClick(AppInfo appInfo) {
        excludedViewModel.addExcluded(appInfo);
        CapsuleToast.showInfo(getActivity(), "\"" + appInfo.getName() + "\" added to selection list");
    }

    @Override
    public void onRemoveIconClick(AppInfo appInfo) {
        excludedViewModel.removeExcluded(appInfo);
        CapsuleToast.showInfo(getActivity(), "\"" + appInfo.getName() + "\" removed from selection list");
    }

    @Override
    public void onAppInfoLongClicked(View v, String pkgName) {
        ClipboardManager clipboardManager = (ClipboardManager) App.context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboardManager != null) {
            clipboardManager.setPrimaryClip(ClipData.newPlainText("pkgName", pkgName));
            CapsuleToast.showInfo(getActivity(), "package name copied to clipboard");
        }
    }
}