package dedeadend.killmyapps.ui.excluded;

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
import dedeadend.killmyapps.model.AppInfo;
import dedeadend.killmyapps.model.PKGName;
import dedeadend.killmyapps.util.AppListHelper;

public class ExcludedViewModel extends ViewModel {

    public static final class SelectionState {
        public final List<AppInfo> excludedApps;
        public final List<AppInfo> includedApps;

        SelectionState(List<AppInfo> excludedApps, List<AppInfo> includedApps) {
            this.excludedApps = excludedApps;
            this.includedApps = includedApps;
        }
    }

    private final MutableLiveData<SelectionState> selectionState = new MutableLiveData<>();
    private final AtomicInteger refreshGeneration = new AtomicInteger();

    public LiveData<SelectionState> getSelectionState() {
        return selectionState;
    }

    public void refreshList() {
        refreshList(false);
    }

    public void refreshList(boolean forceRefreshCache) {
        int gen = refreshGeneration.incrementAndGet();
        App.dbExecutorService.execute(() -> {
            List<AppInfo> allApps = AppListHelper.getAppsList(App.context, false, forceRefreshCache);
            List<PKGName> pkgs = App.database.excludedPkgDao().getAll();

            Set<String> excludedSet = new HashSet<>(pkgs.size() * 2 + 1);
            for (int i = 0, size = pkgs.size(); i < size; i++) {
                excludedSet.add(pkgs.get(i).name);
            }

            // Single O(N) partition pass instead of O(N*M) ArrayList.remove calls.
            List<AppInfo> exApps = new ArrayList<>(excludedSet.size());
            List<AppInfo> incApps = new ArrayList<>(allApps.size());
            for (int i = 0, size = allApps.size(); i < size; i++) {
                AppInfo app = allApps.get(i);
                if (excludedSet.contains(app.getPkgName())) {
                    exApps.add(app);
                } else {
                    incApps.add(app);
                }
            }

            Collections.sort(exApps);
            Collections.sort(incApps);

            SelectionState state = new SelectionState(exApps, incApps);
            App.handler.post(() -> {
                if (gen == refreshGeneration.get()) {
                    selectionState.setValue(state);
                }
            });
        });
    }

    public void addExcluded(AppInfo appInfo) {
        String pkgName = appInfo.getPkgName();
        App.dbExecutorService.execute(() -> {
            PKGName newExcludedItem = new PKGName();
            newExcludedItem.name = pkgName;
            App.database.excludedPkgDao().insert(newExcludedItem);
        });
    }

    public void removeExcluded(AppInfo appInfo) {
        String pkgName = appInfo.getPkgName();
        App.dbExecutorService.execute(() -> {
            PKGName item = new PKGName();
            item.name = pkgName;
            App.database.excludedPkgDao().delete(item);
        });
    }
}
