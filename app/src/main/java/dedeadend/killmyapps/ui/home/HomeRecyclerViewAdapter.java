package dedeadend.killmyapps.ui.home;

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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.R;
import dedeadend.killmyapps.model.AppInfo;
import dedeadend.killmyapps.util.AppAdapterHelper;
import dedeadend.killmyapps.util.AppListHelper;
import dedeadend.killmyapps.util.KillCommandHelper;

public class HomeRecyclerViewAdapter extends RecyclerView.Adapter<HomeRecyclerViewAdapter.ViewHolder> {

    private final List<AppInfo> displayList = new ArrayList<>();
    private final List<AppInfo> fullList = new ArrayList<>();
    private final Map<String, AppInfo> appMap = new HashMap<>();
    private final OnItemClickListener listener;
    private String currentFilter = "";

    private final AppAdapterHelper.DisplayPrefs prefs = new AppAdapterHelper.DisplayPrefs();
    private final Drawable iconPause;
    private int diffGeneration;

    public HomeRecyclerViewAdapter(OnItemClickListener listener) {
        this.listener = listener;
        this.iconPause = AppCompatResources.getDrawable(App.context, R.drawable.ic_pause);
        setHasStableIds(true);
    }

    public void refreshPreferences() {
        boolean showPkgChanged = prefs.reload();
        if (showPkgChanged && !displayList.isEmpty()) {
            notifyItemRangeChanged(0, displayList.size());
        }
    }

    public void submitList(List<AppInfo> newList) {
        fullList.clear();
        appMap.clear();
        if (newList != null) {
            fullList.addAll(newList);
            for (int i = 0, size = newList.size(); i < size; i++) {
                AppInfo info = newList.get(i);
                appMap.put(info.getPkgName(), info);
            }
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
        List<AppInfo> filtered;
        if (normalizedFilter.isEmpty()) {
            filtered = new ArrayList<>(fullList);
        } else {
            filtered = new ArrayList<>();
            for (int i = 0, size = fullList.size(); i < size; i++) {
                AppInfo info = fullList.get(i);
                if (info.getSortKey().contains(normalizedFilter)) {
                    filtered.add(info);
                }
            }
        }

        if (displayList.isEmpty()) {
            diffGeneration++;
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
            notifyItemRangeRemoved(0, oldSize);
            return;
        }

        final int generation = ++diffGeneration;
        final List<AppInfo> oldSnapshot = new ArrayList<>(displayList);
        final List<AppInfo> newSnapshot = filtered;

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
                    return oldItem.getName().equals(newItem.getName())
                            && AppListHelper.hasSameIcon(oldItem.getIcon(), newItem.getIcon());
                }
            });

            App.handler.post(() -> {
                if (generation != diffGeneration) return;
                displayList.clear();
                displayList.addAll(newSnapshot);
                diffResult.dispatchUpdatesTo(this);
            });
        });
    }

    public void itemKilled(String pkgName) {
        AppInfo removed = appMap.remove(pkgName);
        if (removed == null) return;
        diffGeneration++;
        fullList.remove(removed);
        int displayIndex = -1;
        for (int i = 0, size = displayList.size(); i < size; i++) {
            if (displayList.get(i).getPkgName().equals(pkgName)) {
                displayIndex = i;
                break;
            }
        }
        if (displayIndex >= 0) {
            displayList.remove(displayIndex);
            notifyItemRemoved(displayIndex);
        }
    }

    public int getTotalCount() {
        return fullList.size();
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
        ViewHolder holder = new ViewHolder(view, iconPause);

        holder.pause.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= displayList.size()) return;
            AppAdapterHelper.animateTap(v);
            AppInfo item = displayList.get(pos);
            listener.onKillButtonClicked(item.getPkgName(), item.getName());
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
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AppInfo item = displayList.get(position);
        holder.name.setText(item.getName());
        holder.pkgName.setVisibility(prefs.showPackageNameEnabled ? View.VISIBLE : View.GONE);
        if (prefs.showPackageNameEnabled) {
            holder.pkgName.setText(item.getPkgName());
        }
        holder.icon.setImageDrawable(item.getIcon());
        holder.pause.setContentDescription("Kill " + item.getName());
        AppAdapterHelper.applyScrollAnimation(holder.itemView, prefs.scrollAnimationEnabled);
    }

    @Override
    public void onViewRecycled(@NonNull ViewHolder holder) {
        AppAdapterHelper.resetItemView(holder.itemView);
        AppAdapterHelper.resetItemView(holder.pause);
        super.onViewRecycled(holder);
    }

    @Override
    public int getItemCount() {
        return displayList.size();
    }

    public interface OnItemClickListener {
        void onKillButtonClicked(String pkgName, String name);

        void onAppInfoLongClicked(View v, String pkgName);
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final ImageView pause;
        final TextView name;
        final TextView pkgName;

        public ViewHolder(@NonNull View itemView, Drawable pauseDrawable) {
            super(itemView);
            icon = itemView.findViewById(R.id.app_icon);
            pause = itemView.findViewById(R.id.kill_icon);
            name = itemView.findViewById(R.id.app_name);
            pkgName = itemView.findViewById(R.id.package_name);
            pause.setImageDrawable(pauseDrawable);
        }
    }
}
