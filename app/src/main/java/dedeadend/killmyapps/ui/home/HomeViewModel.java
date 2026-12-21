package dedeadend.killmyapps.ui.home;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.data.Killer;
import dedeadend.killmyapps.model.AppInfo;
import dedeadend.killmyapps.util.AppListHelper;
import dedeadend.killmyapps.widget.BaseWidgetProvider;

public class HomeViewModel extends ViewModel {

    private final MutableLiveData<List<AppInfo>> appsList = new MutableLiveData<>();
    private final AtomicInteger refreshGeneration = new AtomicInteger();
    private final Set<String> inFlightPackages = new HashSet<>();
    private boolean killAllInProgress;
    /** True until the first onResume, so it doesn't duplicate the constructor's prefetch. */
    private boolean initialLoadInFlight;

    public HomeViewModel() {
        // Kick off the first load immediately instead of waiting for onResume, so the
        // PackageManager/icon work overlaps with fragment view inflation on cold start.
        initialLoadInFlight = true;
        refreshList(false);
    }

    public LiveData<List<AppInfo>> getAppsList() {
        return appsList;
    }

    /** Called from the fragment's onResume. Skips the very first call (prefetch already running). */
    public void onScreenResumed() {
        if (initialLoadInFlight) {
            initialLoadInFlight = false;
            return;
        }
        refreshList(false);
    }

    public void refreshList() {
        refreshList(false);
    }

    public void refreshList(boolean forceRefreshCache) {
        int gen = refreshGeneration.incrementAndGet();
        App.uiLoadExecutorService.execute(() -> {
            List<AppInfo> apps = AppListHelper.getFilteredAppsList(App.context, false, forceRefreshCache);
            Collections.sort(apps);

            App.handler.post(() -> {
                if (gen == refreshGeneration.get()) {
                    appsList.setValue(apps);
                }
            });
        });
    }

    public void checkForRefresh() {
        List<AppInfo> current = appsList.getValue();
        if (current == null || current.isEmpty())
            refreshList();
    }

    public int clearList() {
        List<AppInfo> current = appsList.getValue();
        int size = current == null ? 0 : current.size();
        refreshGeneration.incrementAndGet();
        appsList.setValue(new ArrayList<>());
        return size;
    }

    private void removePackage(String pkgName) {
        List<AppInfo> current = appsList.getValue();
        if (current == null || current.isEmpty()) {
            return;
        }
        refreshGeneration.incrementAndGet();
        List<AppInfo> updated = new ArrayList<>(current.size());
        for (AppInfo app : current) {
            if (!pkgName.equals(app.getPkgName())) {
                updated.add(app);
            }
        }
        appsList.setValue(updated);
    }

    public boolean isKillAllInProgress() {
        return killAllInProgress;
    }

    public boolean onKillAllAppsClicked(OnResultListener onResultListener) {
        if (killAllInProgress || !inFlightPackages.isEmpty()) {
            return false;
        }
        List<AppInfo> current = appsList.getValue();
        if (current == null || current.isEmpty()) {
            return false;
        }
        killAllInProgress = true;
        // Snapshot package names on caller thread to avoid races with LiveData mutations.
        List<String> packages = new ArrayList<>(current.size());
        for (int i = 0, size = current.size(); i < size; i++) {
            packages.add(current.get(i).getPkgName());
        }

        App.killExecutorService.execute(() -> {
            Killer.KillOutcome outcome = Killer.executeBatch(packages, false, true);
            App.handler.post(() -> {
                killAllInProgress = false;
                if (outcome.success) {
                    clearList();
                    BaseWidgetProvider.refreshAllMultiWidgets(App.context);
                    onResultListener.onKillSuccessfully(packages.size());
                    if (outcome.killSelf) {
                        App.handler.postDelayed(Killer::selfDestruct, 300L);
                    }
                } else {
                    refreshList(false);
                    onResultListener.onKillFailed();
                }
            });
        });
        return true;
    }

    public boolean onKillSingleAppClicked(String pkgName, OnResultListener onResultListener) {
        if (killAllInProgress || !inFlightPackages.add(pkgName)) {
            return false;
        }
        App.killExecutorService.execute(() -> {
            Killer.KillOutcome outcome = Killer.killAppOutcome(pkgName);
            App.handler.post(() -> {
                inFlightPackages.remove(pkgName);
                if (outcome.success) {
                    removePackage(pkgName);
                    BaseWidgetProvider.refreshAllMultiWidgets(App.context);
                    onResultListener.onKillSuccessfully(1);
                    if (outcome.killSelf) {
                        App.handler.postDelayed(Killer::selfDestruct, 300L);
                    }
                } else {
                    onResultListener.onKillFailed();
                }
            });
        });
        return true;
    }

    public interface OnResultListener {
        void onKillSuccessfully(int count);

        void onKillFailed();
    }
}