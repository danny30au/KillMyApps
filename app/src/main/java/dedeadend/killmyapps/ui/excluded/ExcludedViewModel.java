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
import dedeadend.killmyapps.widget.BaseWidgetProvider;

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
        App.uiLoadExecutorService.execute(() -> {
            List<AppInfo> allApps = AppListHelper.getAppsList(App.context, false, forceRefreshCache);
            App.dbExecutorService.execute(() -> {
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
        });
    }

    private void moveInSelectionState(AppInfo appInfo, boolean toExcluded) {
        SelectionState current = selectionState.getValue();
        if (current == null || appInfo == null) return;
        refreshGeneration.incrementAndGet();
        String pkgName = appInfo.getPkgName();
        List<AppInfo> newEx = new ArrayList<>(current.excludedApps);
        List<AppInfo> newInc = new ArrayList<>(current.includedApps);
        newEx.removeIf(item -> pkgName.equals(item.getPkgName()));
        newInc.removeIf(item -> pkgName.equals(item.getPkgName()));
        if (toExcluded) {
            newEx.add(appInfo);
            Collections.sort(newEx);
        } else {
            newInc.add(appInfo);
            Collections.sort(newInc);
        }
        selectionState.setValue(new SelectionState(newEx, newInc));
    }

    public void addExcluded(AppInfo appInfo) {
        moveInSelectionState(appInfo, true);
        String pkgName = appInfo.getPkgName();
        App.dbExecutorService.execute(() -> {
            PKGName newExcludedItem = new PKGName();
            newExcludedItem.name = pkgName;
            App.database.excludedPkgDao().insert(newExcludedItem);
            BaseWidgetProvider.refreshAllMultiWidgets(App.context);
        });
    }

    public void removeExcluded(AppInfo appInfo) {
        moveInSelectionState(appInfo, false);
        String pkgName = appInfo.getPkgName();
        App.dbExecutorService.execute(() -> {
            PKGName item = new PKGName();
            item.name = pkgName;
            App.database.excludedPkgDao().delete(item);
            BaseWidgetProvider.refreshAllMultiWidgets(App.context);
        });
    }
}
