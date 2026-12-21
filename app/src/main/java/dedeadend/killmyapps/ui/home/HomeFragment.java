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
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import java.lang.ref.WeakReference;
import java.util.List;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.MainActivity;
import dedeadend.killmyapps.R;
import dedeadend.killmyapps.databinding.FragmentHomeBinding;
import dedeadend.killmyapps.model.AppInfo;
import dedeadend.killmyapps.util.CapsuleToast;

public class HomeFragment extends Fragment {

    private FragmentHomeBinding binding;
    private HomeViewModel homeViewModel;
    private HomeRecyclerViewAdapter adapter;
    private EditText searchEditText;
    private CapsuleToast activeToast;
    private int activeToastSeq;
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
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Created before view inflation so the ViewModel's initial list prefetch starts ASAP.
        homeViewModel = new ViewModelProvider(this).get(HomeViewModel.class);
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container, Bundle savedInstanceState) {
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
                if (homeViewModel.isKillAllInProgress()) return;
                WeakReference<HomeFragment> fragmentRef = new WeakReference<>(HomeFragment.this);
                final int[] toastSeqHolder = new int[1];
                boolean started = homeViewModel.onKillSingleAppClicked(pkgName, new HomeViewModel.OnResultListener() {
                    @Override
                    public void onKillSuccessfully(int count) {
                        HomeFragment fragment = fragmentRef.get();
                        if (fragment == null || fragment.binding == null || !fragment.isAdded()) return;
                        if (toastSeqHolder[0] != 0 && fragment.activeToastSeq == toastSeqHolder[0] && fragment.activeToast != null) {
                            fragment.activeToast.updateSuccess("\"" + name + "\" is dead");
                        }
                        if (fragment.adapter != null && fragment.adapter.getTotalCount() == 0) {
                            fragment.updateEmptyState(true);
                            fragment.homeViewModel.checkForRefresh();
                        }
                    }

                    @Override
                    public void onKillFailed() {
                        HomeFragment fragment = fragmentRef.get();
                        if (fragment == null || fragment.binding == null || !fragment.isAdded()) return;
                        if (toastSeqHolder[0] != 0 && fragment.activeToastSeq == toastSeqHolder[0] && fragment.activeToast != null) {
                            fragment.activeToast.updateError("Failed");
                        }
                        fragment.showInfoDialog();
                    }
                });
                if (started) {
                    toastSeqHolder[0] = ++activeToastSeq;
                    activeToast = CapsuleToast.showLoading(getActivity(), "Killing...");
                }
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

        if (App.consumeFirstRun()) {
            showInfoDialog();
        }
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
        homeViewModel.onScreenResumed();
    }

    @Override
    public void onStop() {
        if (searchEditText != null) {
            searchEditText.removeTextChangedListener(searchWatcher);
            searchEditText = null;
        }
        if (binding != null) {
            binding.allDead.animate().cancel();
            binding.killAllBtn.animate().cancel();
            binding.killAllBtn.setScaleX(1f);
            binding.killAllBtn.setScaleY(1f);
        }
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        if (binding != null) {
            binding.homeRecyclerView.setAdapter(null);
        }
        activeToast = null;
        adapter = null;
        binding = null;
        searchEditText = null;
        super.onDestroyView();
    }

    private void onAppsListChanged(List<AppInfo> appInfos) {
        if (binding == null || adapter == null) return;
        binding.refreshLayout.setRefreshing(false);
        adapter.submitList(appInfos);
        updateEmptyState(appInfos == null || appInfos.isEmpty());
    }

    private void updateEmptyState(boolean isEmpty) {
        if (binding == null || !isAdded()) return;
        if (lastEmptyState != null && lastEmptyState == isEmpty) return;
        lastEmptyState = isEmpty;

        binding.allDead.animate().cancel();
        binding.killAllBtn.animate().cancel();

        MainActivity mainActivity = getActivity() instanceof MainActivity ? (MainActivity) getActivity() : null;
        if (mainActivity != null) {
            mainActivity.setSearchBarVisible(R.id.navigation_home, !isEmpty);
        }

        if (isEmpty) {
            if (binding.allDeadImage.getDrawable() == null) {
                binding.allDeadImage.setImageResource(R.drawable.luffy);
            }
            binding.killAllBtn.setVisibility(View.GONE);
            binding.allDead.setAlpha(0f);
            binding.allDead.setVisibility(View.VISIBLE);
            binding.allDead.animate().alpha(1f).setDuration(800L).setStartDelay(200L).withLayer().start();
        } else {
            binding.allDead.setVisibility(View.GONE);
            binding.killAllBtn.setAlpha(0f);
            binding.killAllBtn.setVisibility(View.VISIBLE);
            binding.killAllBtn.animate().alpha(1f).setDuration(250L).withLayer().start();
        }
    }

    private void setListeners() {
        binding.refreshLayout.setOnRefreshListener(() -> homeViewModel.refreshList(true));

        binding.killAllBtn.setOnClickListener(v -> {
            if (adapter == null || adapter.getTotalCount() == 0) return;
            WeakReference<HomeFragment> fragmentRef = new WeakReference<>(HomeFragment.this);
            final int[] toastSeqHolder = new int[1];
            boolean started = homeViewModel.onKillAllAppsClicked(new HomeViewModel.OnResultListener() {
                @Override
                public void onKillSuccessfully(int count) {
                    HomeFragment fragment = fragmentRef.get();
                    if (fragment == null || fragment.binding == null || !fragment.isAdded()) return;
                    if (toastSeqHolder[0] != 0 && fragment.activeToastSeq == toastSeqHolder[0] && fragment.activeToast != null) {
                        fragment.activeToast.updateSuccess(count == 1 ? "1 app is dead" : count + " apps are dead");
                    }
                }

                @Override
                public void onKillFailed() {
                    HomeFragment fragment = fragmentRef.get();
                    if (fragment == null || fragment.binding == null || !fragment.isAdded()) return;
                    if (toastSeqHolder[0] != 0 && fragment.activeToastSeq == toastSeqHolder[0] && fragment.activeToast != null) {
                        fragment.activeToast.updateError("Failed");
                    }
                    fragment.showInfoDialog();
                }
            });
            if (!started) return;
            v.animate().cancel();
            v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(120L).withEndAction(() ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
            ).start();
            toastSeqHolder[0] = ++activeToastSeq;
            activeToast = CapsuleToast.showLoading(getActivity(), "Killing...");
        });
    }

    private void showInfoDialog() {
        if (!isAdded() || getParentFragmentManager().isStateSaved()) return;
        if (getParentFragmentManager().findFragmentByTag("info_dialog") == null) {
            new InfoDialogFragment().show(getParentFragmentManager(), "info_dialog");
        }
    }
}