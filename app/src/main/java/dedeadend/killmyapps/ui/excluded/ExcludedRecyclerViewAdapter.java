package dedeadend.killmyapps.ui.excluded;

import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.R;
import dedeadend.killmyapps.model.AppInfo;
import dedeadend.killmyapps.util.AppAdapterHelper;
import dedeadend.killmyapps.util.AppListHelper;
import dedeadend.killmyapps.util.KillCommandHelper;

public class ExcludedRecyclerViewAdapter extends RecyclerView.Adapter<ExcludedRecyclerViewAdapter.ViewHolder> {

    private static final Object PAYLOAD_TOGGLE = new Object();

    private final List<AppInfo> backupAppList = new ArrayList<>();
    private final List<AppInfo> backupExcludedList = new ArrayList<>();
    private final List<AppInfo> displayList = new ArrayList<>();
    private final Set<String> excludedSet = new HashSet<>();
    private final OnIconClickListener listener;
    private String currentFilter = "";
    private int displayedExcludedCount;

    private final AppAdapterHelper.DisplayPrefs prefs = new AppAdapterHelper.DisplayPrefs();
    private final Drawable addIcon;
    private final Drawable removeIcon;
    private int diffGeneration;

    public ExcludedRecyclerViewAdapter(OnIconClickListener listener) {
        this.listener = listener;
        this.addIcon = AppCompatResources.getDrawable(App.context, R.drawable.ic_add);
        this.removeIcon = AppCompatResources.getDrawable(App.context, R.drawable.ic_remove);
        setHasStableIds(true);
    }

    public void refreshPreferences() {
        boolean showPkgChanged = prefs.reload();
        if (showPkgChanged && !displayList.isEmpty()) {
            notifyItemRangeChanged(0, displayList.size());
        }
    }

    public void submitLists(List<AppInfo> excluded, List<AppInfo> included) {
        backupExcludedList.clear();
        excludedSet.clear();
        if (excluded != null) {
            backupExcludedList.addAll(excluded);
            for (int i = 0, size = excluded.size(); i < size; i++) {
                excludedSet.add(excluded.get(i).getPkgName());
            }
        }
        backupAppList.clear();
        if (included != null) {
            backupAppList.addAll(included);
        }
        applyFilterInternal(currentFilter);
    }

    public void filterList(String filter) {
        String normalized = filter == null ? "" : filter.toLowerCase(Locale.ROOT);
        if (normalized.equals(currentFilter)) return;
        currentFilter = normalized;
        applyFilterInternal(normalized);
    }

    private void applyFilterInternal(String normalizedFilter) {
        List<AppInfo> filtered = new ArrayList<>(backupExcludedList.size() + backupAppList.size());
        int excludedCount = 0;

        if (normalizedFilter.isEmpty()) {
            filtered.addAll(backupExcludedList);
            excludedCount = backupExcludedList.size();
            filtered.addAll(backupAppList);
        } else {
            for (int i = 0, size = backupExcludedList.size(); i < size; i++) {
                AppInfo info = backupExcludedList.get(i);
                if (info.getSortKey().contains(normalizedFilter)) {
                    filtered.add(info);
                    excludedCount++;
                }
            }
            for (int i = 0, size = backupAppList.size(); i < size; i++) {
                AppInfo info = backupAppList.get(i);
                if (info.getSortKey().contains(normalizedFilter)) {
                    filtered.add(info);
                }
            }
        }

        if (displayList.isEmpty()) {
            diffGeneration++;
            displayedExcludedCount = excludedCount;
            if (!filtered.isEmpty()) {
                displayList.addAll(filtered);
                notifyItemRangeInserted(0, displayList.size());
            }
            return;
        }
        if (filtered.isEmpty()) {
            diffGeneration++;
            int oldSize = displayList.size();
            displayList.clear();
            displayedExcludedCount = 0;
            notifyItemRangeRemoved(0, oldSize);
            return;
        }

        if (displayedExcludedCount == excludedCount && isContentIdentical(displayList, filtered)) {
            diffGeneration++;
            return;
        }

        final int generation = ++diffGeneration;
        final List<AppInfo> oldSnapshot = new ArrayList<>(displayList);
        final List<AppInfo> newSnapshot = filtered;
        final int newExcludedCount = excludedCount;
        final Set<String> prevExcludedSnapshot = new HashSet<>(displayedExcludedCount * 2 + 1);
        for (int i = 0; i < displayedExcludedCount && i < displayList.size(); i++) {
            prevExcludedSnapshot.add(displayList.get(i).getPkgName());
        }
        final Set<String> nextExcludedSnapshot = new HashSet<>(excludedSet);

        App.executorService.execute(() -> {
            DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override
                public int getOldListSize() {
                    return oldSnapshot.size();
                }

                @Override
                public int getNewListSize() {
                    return newSnapshot.size();
                }

                @Override
                public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                    return oldSnapshot.get(oldItemPosition).getPkgName()
                            .equals(newSnapshot.get(newItemPosition).getPkgName());
                }

                @Override
                public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                    AppInfo oldItem = oldSnapshot.get(oldItemPosition);
                    AppInfo newItem = newSnapshot.get(newItemPosition);
                    boolean wasEx = prevExcludedSnapshot.contains(oldItem.getPkgName());
                    boolean isEx = nextExcludedSnapshot.contains(newItem.getPkgName());
                    return wasEx == isEx
                            && oldItem.getName().equals(newItem.getName())
                            && AppListHelper.hasSameIcon(oldItem.getIcon(), newItem.getIcon());
                }
            });

            App.handler.post(() -> {
                if (generation != diffGeneration) return;
                displayList.clear();
                displayList.addAll(newSnapshot);
                displayedExcludedCount = newExcludedCount;
                diffResult.dispatchUpdatesTo(this);
            });
        });
    }

    private static boolean isContentIdentical(List<AppInfo> oldList, List<AppInfo> newList) {
        int size = oldList.size();
        if (size != newList.size()) return false;
        for (int i = 0; i < size; i++) {
            AppInfo a = oldList.get(i);
            AppInfo b = newList.get(i);
            if (!a.getPkgName().equals(b.getPkgName())
                    || !a.getName().equals(b.getName())
                    || !AppListHelper.hasSameIcon(a.getIcon(), b.getIcon())) {
                return false;
            }
        }
        return true;
    }

    private static void insertSorted(List<AppInfo> list, AppInfo item) {
        int index = Collections.binarySearch(list, item);
        if (index < 0) index = -index - 1;
        list.add(index, item);
    }

    @Override
    public long getItemId(int position) {
        return KillCommandHelper.fnv1a64(displayList.get(position).getPkgName());
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.recycler_app, parent, false);
        ViewHolder holder = new ViewHolder(view);

        holder.add.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= displayList.size()) return;
            AppAdapterHelper.animateTap(v);
            AppInfo clickedApp = displayList.get(pos);
            String pkg = clickedApp.getPkgName();
            diffGeneration++;

            if (excludedSet.contains(pkg)) {
                excludedSet.remove(pkg);
                backupExcludedList.remove(clickedApp);
                insertSorted(backupAppList, clickedApp);

                displayList.remove(pos);
                displayedExcludedCount = Math.max(0, displayedExcludedCount - 1);
                int incStart = Math.min(displayedExcludedCount, displayList.size());
                int relTarget = Collections.binarySearch(
                        displayList.subList(incStart, displayList.size()),
                        clickedApp
                );
                if (relTarget < 0) relTarget = -relTarget - 1;
                int targetPos = incStart + relTarget;
                displayList.add(targetPos, clickedApp);
                if (pos != targetPos) {
                    notifyItemMoved(pos, targetPos);
                }
                notifyItemChanged(targetPos, PAYLOAD_TOGGLE);
                listener.onRemoveIconClick(clickedApp);
            } else {
                excludedSet.add(pkg);
                backupAppList.remove(clickedApp);
                insertSorted(backupExcludedList, clickedApp);

                displayList.remove(pos);
                int exBound = Math.min(displayedExcludedCount, displayList.size());
                int targetPos = Collections.binarySearch(displayList.subList(0, exBound), clickedApp);
                if (targetPos < 0) targetPos = -targetPos - 1;
                displayList.add(targetPos, clickedApp);
                displayedExcludedCount++;
                if (pos != targetPos) {
                    notifyItemMoved(pos, targetPos);
                }
                notifyItemChanged(targetPos, PAYLOAD_TOGGLE);
                listener.onAddIconClick(clickedApp);
            }
        });

        holder.itemView.setOnClickListener(v -> {
            if (!prefs.appInfoEnabled) return;
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= displayList.size()) return;
            AppAdapterHelper.animateTap(v);
            AppAdapterHelper.openAppDetails(v.getContext(), displayList.get(pos).getPkgName());
        });

        holder.itemView.setOnLongClickListener(v -> {
            if (!prefs.longClickEnabled) return false;
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= displayList.size()) return false;
            AppAdapterHelper.animateTap(v);
            String pkg = displayList.get(pos).getPkgName();
            listener.onAppInfoLongClicked(holder.pkgName, pkg);
            return true;
        });

        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && payloads.contains(PAYLOAD_TOGGLE)) {
            bindToggleIcon(holder, displayList.get(position));
            return;
        }
        onBindViewHolder(holder, position);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AppInfo item = displayList.get(position);
        holder.name.setText(item.getName());
        holder.pkgName.setVisibility(prefs.showPackageNameEnabled ? View.VISIBLE : View.GONE);
        if (prefs.showPackageNameEnabled) {
            holder.pkgName.setText(item.getPkgName());
        }
        holder.icon.setImageDrawable(item.getIcon());
        bindToggleIcon(holder, item);
        AppAdapterHelper.applyScrollAnimation(holder.itemView, prefs.scrollAnimationEnabled);
    }

    private void bindToggleIcon(@NonNull ViewHolder holder, AppInfo item) {
        if (excludedSet.contains(item.getPkgName())) {
            holder.add.setImageDrawable(removeIcon);
            holder.add.setRotation(0f);
            holder.add.setContentDescription("Remove " + item.getName() + " from selection");
        } else {
            holder.add.setImageDrawable(addIcon);
            holder.add.setRotation(45f);
            holder.add.setContentDescription("Add " + item.getName() + " to selection");
        }
    }

    @Override
    public void onViewRecycled(@NonNull ViewHolder holder) {
        AppAdapterHelper.resetItemView(holder.itemView);
        AppAdapterHelper.resetItemView(holder.add);
        super.onViewRecycled(holder);
    }

    @Override
    public int getItemCount() {
        return displayList.size();
    }

    public interface OnIconClickListener {
        void onAddIconClick(AppInfo appInfo);

        void onRemoveIconClick(AppInfo appInfo);

        void onAppInfoLongClicked(View v, String pkgName);
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final ImageView add;
        final TextView name;
        final TextView pkgName;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            icon = itemView.findViewById(R.id.app_icon);
            add = itemView.findViewById(R.id.kill_icon);
            name = itemView.findViewById(R.id.app_name);
            pkgName = itemView.findViewById(R.id.package_name);
        }
    }
}
