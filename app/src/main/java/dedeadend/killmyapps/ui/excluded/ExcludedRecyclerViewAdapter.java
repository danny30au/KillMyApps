package dedeadend.killmyapps.ui.excluded;

import static android.content.Intent.FLAG_ACTIVITY_NEW_TASK;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.R;
import dedeadend.killmyapps.model.AppInfo;
import dedeadend.killmyapps.util.KillCommandHelper;

public class ExcludedRecyclerViewAdapter extends RecyclerView.Adapter<ExcludedRecyclerViewAdapter.ViewHolder> {

    private static final Interpolator SCROLL_INTERPOLATOR = new DecelerateInterpolator();
    private static final Object PAYLOAD_TOGGLE = new Object();

    private final List<AppInfo> backupAppList = new ArrayList<>();
    private final List<AppInfo> backupExcludedList = new ArrayList<>();
    private final List<AppInfo> displayList = new ArrayList<>();
    private final Set<String> excludedSet = new HashSet<>();
    private final OnIconClickListener listener;
    private String currentFilter = "";
    private int displayedExcludedCount;

    private final boolean isAppInfoEnabled;
    private final boolean isLongClickEnabled;
    private final boolean isShowPackageNameEnabled;
    private final boolean isScrollAnimationEnabled;
    private final Drawable addIcon;
    private final Drawable removeIcon;

    public ExcludedRecyclerViewAdapter(OnIconClickListener listener) {
        this.listener = listener;
        this.isAppInfoEnabled = App.settings.getBoolean(App.CLICK_TO_APP_INFO, true);
        this.isLongClickEnabled = App.settings.getBoolean(App.LONG_CLICK_TO_MENU, true);
        this.isShowPackageNameEnabled = App.settings.getBoolean(App.SHOW_PKG_NAME, true);
        this.isScrollAnimationEnabled = App.settings.getBoolean(App.SHOW_SCROLL_ANIMATION, true);
        this.addIcon = AppCompatResources.getDrawable(App.context, R.drawable.ic_add);
        this.removeIcon = AppCompatResources.getDrawable(App.context, R.drawable.ic_remove);
        setHasStableIds(true);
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
            displayedExcludedCount = excludedCount;
            if (!filtered.isEmpty()) {
                displayList.addAll(filtered);
                notifyItemRangeInserted(0, displayList.size());
            }
            return;
        }
        if (filtered.isEmpty()) {
            int oldSize = displayList.size();
            displayList.clear();
            displayedExcludedCount = 0;
            notifyItemRangeRemoved(0, oldSize);
            return;
        }

        final Set<String> prevExcludedSnapshot = new HashSet<>(displayedExcludedCount * 2 + 1);
        for (int i = 0; i < displayedExcludedCount && i < displayList.size(); i++) {
            prevExcludedSnapshot.add(displayList.get(i).getPkgName());
        }

        DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return displayList.size();
            }

            @Override
            public int getNewListSize() {
                return filtered.size();
            }

            @Override
            public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                return displayList.get(oldItemPosition).getPkgName()
                        .equals(filtered.get(newItemPosition).getPkgName());
            }

            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                AppInfo oldItem = displayList.get(oldItemPosition);
                AppInfo newItem = filtered.get(newItemPosition);
                boolean wasEx = prevExcludedSnapshot.contains(oldItem.getPkgName());
                boolean isEx = excludedSet.contains(newItem.getPkgName());
                return wasEx == isEx && oldItem.getName().equals(newItem.getName());
            }
        });

        displayList.clear();
        displayList.addAll(filtered);
        displayedExcludedCount = excludedCount;
        diffResult.dispatchUpdatesTo(this);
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
        ViewHolder holder = new ViewHolder(view, isShowPackageNameEnabled);

        holder.add.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= displayList.size()) return;
            animateTap(v);
            AppInfo clickedApp = displayList.get(pos);
            String pkg = clickedApp.getPkgName();

            if (excludedSet.contains(pkg)) {
                listener.onRemoveIconClick(clickedApp);
                excludedSet.remove(pkg);
                backupExcludedList.remove(clickedApp);
                backupAppList.add(clickedApp);

                int targetPos = displayList.size() - 1;
                displayList.remove(pos);
                displayedExcludedCount = Math.max(0, displayedExcludedCount - 1);
                displayList.add(clickedApp);
                if (pos != targetPos) {
                    notifyItemMoved(pos, targetPos);
                }
                notifyItemChanged(targetPos, PAYLOAD_TOGGLE);
            } else {
                listener.onAddIconClick(clickedApp);
                excludedSet.add(pkg);
                backupAppList.remove(clickedApp);
                backupExcludedList.add(clickedApp);

                int targetPos = Math.min(displayedExcludedCount, displayList.size() - 1);
                displayList.remove(pos);
                displayList.add(targetPos, clickedApp);
                displayedExcludedCount++;
                if (pos != targetPos) {
                    notifyItemMoved(pos, targetPos);
                }
                notifyItemChanged(targetPos, PAYLOAD_TOGGLE);
            }
        });

        if (isAppInfoEnabled) {
            holder.itemView.setOnClickListener(v -> {
                int pos = holder.getBindingAdapterPosition();
                if (pos == RecyclerView.NO_POSITION || pos >= displayList.size()) return;
                animateTap(v);
                String pkg = displayList.get(pos).getPkgName();
                Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                intent.setFlags(FLAG_ACTIVITY_NEW_TASK);
                intent.setData(Uri.parse("package:" + pkg.trim()));
                try {
                    v.getContext().startActivity(intent);
                } catch (ActivityNotFoundException ignored) {
                }
            });
        }

        if (isLongClickEnabled) {
            holder.itemView.setOnLongClickListener(v -> {
                int pos = holder.getBindingAdapterPosition();
                if (pos == RecyclerView.NO_POSITION || pos >= displayList.size()) return false;
                animateTap(v);
                String pkg = displayList.get(pos).getPkgName();
                listener.onAppInfoLongClicked(holder.pkgName, pkg);
                return true;
            });
        }

        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && payloads.contains(PAYLOAD_TOGGLE)) {
            bindToggleIcon(holder, displayList.get(position).getPkgName());
            return;
        }
        onBindViewHolder(holder, position);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AppInfo item = displayList.get(position);
        holder.name.setText(item.getName());
        if (isShowPackageNameEnabled) {
            holder.pkgName.setText(item.getPkgName());
        }
        holder.icon.setImageDrawable(item.getIcon());
        bindToggleIcon(holder, item.getPkgName());

        if (isScrollAnimationEnabled) {
            holder.itemView.animate().cancel();
            holder.itemView.setScaleX(0.85f);
            holder.itemView.setScaleY(0.85f);
            holder.itemView.setAlpha(0f);
            holder.itemView.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(220L)
                    .setInterpolator(SCROLL_INTERPOLATOR)
                    .start();
        } else {
            holder.itemView.setScaleX(1f);
            holder.itemView.setScaleY(1f);
            holder.itemView.setAlpha(1f);
        }
    }

    private void bindToggleIcon(@NonNull ViewHolder holder, String pkgName) {
        if (excludedSet.contains(pkgName)) {
            holder.add.setImageDrawable(removeIcon);
            holder.add.setRotation(0f);
        } else {
            holder.add.setImageDrawable(addIcon);
            holder.add.setRotation(45f);
        }
    }

    @Override
    public void onViewRecycled(@NonNull ViewHolder holder) {
        holder.itemView.animate().cancel();
        holder.itemView.setScaleX(1f);
        holder.itemView.setScaleY(1f);
        holder.itemView.setAlpha(1f);
        super.onViewRecycled(holder);
    }

    @Override
    public int getItemCount() {
        return displayList.size();
    }

    private static void animateTap(View v) {
        v.animate().cancel();
        v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(100L).withEndAction(() ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(100L).start()
        ).start();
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

        public ViewHolder(@NonNull View itemView, boolean showPackageName) {
            super(itemView);
            icon = itemView.findViewById(R.id.app_icon);
            add = itemView.findViewById(R.id.kill_icon);
            name = itemView.findViewById(R.id.app_name);
            pkgName = itemView.findViewById(R.id.package_name);
            pkgName.setVisibility(showPackageName ? View.VISIBLE : View.GONE);
        }
    }
}
