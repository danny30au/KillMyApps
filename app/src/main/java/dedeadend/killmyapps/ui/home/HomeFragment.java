package dedeadend.killmyapps.ui.home;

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
import androidx.cardview.widget.CardView;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import java.util.List;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.MainActivity;
import dedeadend.killmyapps.databinding.FragmentHomeBinding;
import dedeadend.killmyapps.model.AppInfo;
import dedeadend.killmyapps.util.CapsuleToast;

public class HomeFragment extends Fragment {

    private FragmentHomeBinding binding;
    private HomeViewModel homeViewModel;
    private HomeRecyclerViewAdapter adapter;
    private CardView searchLayout;
    private EditText searchEditText;
    private boolean killAllInProgress;
    private Boolean lastEmptyState;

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
        homeViewModel = new ViewModelProvider(this).get(HomeViewModel.class);
        binding = FragmentHomeBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        binding.homeRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.homeRecyclerView.setHasFixedSize(true);
        binding.homeRecyclerView.setItemViewCacheSize(12);

        adapter = new HomeRecyclerViewAdapter(new HomeRecyclerViewAdapter.OnItemClickListener() {
            @Override
            public void onKillButtonClicked(String pkgName, String name) {
                CapsuleToast capsuleToast = CapsuleToast.showLoading(getActivity(), "Killing...");
                homeViewModel.onKillSingleAppClicked(pkgName, new HomeViewModel.OnResultListener() {
                    @Override
                    public void onKillSuccessfully(int count) {
                        if (binding == null || !isAdded()) return;
                        adapter.itemKilled(pkgName);
                        if (capsuleToast != null) {
                            capsuleToast.updateSuccess("\"" + name + "\" is dead");
                        }
                        if (adapter.getTotalCount() == 0) {
                            updateEmptyState(true);
                            homeViewModel.checkForRefresh();
                        }
                    }

                    @Override
                    public void onKillFailed() {
                        if (binding == null || !isAdded()) return;
                        if (capsuleToast != null) {
                            capsuleToast.updateError("Failed");
                        }
                        new InfoDialog(requireContext()).show();
                    }
                });
            }

            @Override
            public void onAppInfoLongClicked(View v, String pkgName) {
                ClipboardManager clipboardManager = (ClipboardManager) App.context.getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboardManager != null) {
                    clipboardManager.setPrimaryClip(ClipData.newPlainText("pkgName", pkgName));
                    CapsuleToast.showInfo(getActivity(), "package name copied to clipboard");
                }
            }
        });
        binding.homeRecyclerView.setAdapter(adapter);

        homeViewModel.getAppsList().observe(getViewLifecycleOwner(), this::onAppsListChanged);
        setListeners();

        if (App.isFirstRun) {
            App.isFirstRun = false;
            new InfoDialog(requireContext()).show();
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        MainActivity mainActivity = (MainActivity) requireActivity();
        searchLayout = mainActivity.getSearchLayout();
        searchEditText = mainActivity.getSearchEditText();
        searchEditText.addTextChangedListener(searchWatcher);
        lastEmptyState = null;
        List<AppInfo> current = homeViewModel.getAppsList().getValue();
        if (current != null) {
            updateEmptyState(current.isEmpty());
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (searchEditText != null && searchEditText.length() > 0) {
            searchEditText.setText("");
        }
        homeViewModel.refreshList(false);
    }

    @Override
    public void onStop() {
        if (searchEditText != null) {
            searchEditText.removeTextChangedListener(searchWatcher);
        }
        if (searchLayout != null) {
            searchLayout.animate().cancel();
            searchLayout.setVisibility(View.GONE);
        }
        if (binding != null) {
            binding.allDead.animate().cancel();
            binding.killAllBtn.animate().cancel();
        }
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        adapter = null;
        binding = null;
        super.onDestroyView();
    }

    private void onAppsListChanged(List<AppInfo> appInfos) {
        if (binding == null || adapter == null) return;
        adapter.submitList(appInfos);
        updateEmptyState(appInfos == null || appInfos.isEmpty());
    }

    private void updateEmptyState(boolean isEmpty) {
        if (binding == null || searchLayout == null) return;
        if (lastEmptyState != null && lastEmptyState == isEmpty) return;
        lastEmptyState = isEmpty;

        binding.allDead.animate().cancel();
        binding.killAllBtn.animate().cancel();
        searchLayout.animate().cancel();

        if (isEmpty) {
            binding.killAllBtn.setVisibility(View.GONE);
            searchLayout.setVisibility(View.GONE);
            binding.allDead.setAlpha(0f);
            binding.allDead.setVisibility(View.VISIBLE);
            binding.allDead.animate().alpha(1f).setDuration(800L).setStartDelay(200L).start();
        } else {
            binding.allDead.setVisibility(View.GONE);
            binding.killAllBtn.setAlpha(0f);
            searchLayout.setAlpha(0f);
            binding.killAllBtn.setVisibility(View.VISIBLE);
            searchLayout.setVisibility(View.VISIBLE);
            binding.killAllBtn.animate().alpha(1f).setDuration(250L).start();
            searchLayout.animate().alpha(1f).setDuration(250L).start();
        }
    }

    private void setListeners() {
        binding.refreshLayout.setOnRefreshListener(() -> {
            homeViewModel.refreshList(true);
            binding.refreshLayout.setRefreshing(false);
        });

        binding.killAllBtn.setOnClickListener(v -> {
            if (killAllInProgress) return;
            killAllInProgress = true;
            v.animate().cancel();
            v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(120L).withEndAction(() ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
            ).start();
            CapsuleToast capsuleToast = CapsuleToast.showLoading(getActivity(), "Killing...");
            homeViewModel.onKillAllAppsClicked(new HomeViewModel.OnResultListener() {
                @Override
                public void onKillSuccessfully(int count) {
                    killAllInProgress = false;
                    if (binding == null || !isAdded()) return;
                    if (capsuleToast != null) {
                        capsuleToast.updateSuccess(count == 1 ? "1 app is dead" : count + " apps are dead");
                    }
                }

                @Override
                public void onKillFailed() {
                    killAllInProgress = false;
                    if (binding == null || !isAdded()) return;
                    if (capsuleToast != null) {
                        capsuleToast.updateError("Failed");
                    }
                    new InfoDialog(requireContext()).show();
                }
            });
        });
    }
}