package dedeadend.killmyapps.ui.home;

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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.R;
import dedeadend.killmyapps.model.AppInfo;
import dedeadend.killmyapps.util.KillCommandHelper;

public class HomeRecyclerViewAdapter extends RecyclerView.Adapter<HomeRecyclerViewAdapter.ViewHolder> {

    private static final Interpolator SCROLL_INTERPOLATOR = new DecelerateInterpolator();

    private final List<AppInfo> displayList = new ArrayList<>();
    private final List<AppInfo> fullList = new ArrayList<>();
    private final Map<String, AppInfo> appMap = new HashMap<>();
    private final OnItemClickListener listener;
    private String currentFilter = "";

    private final boolean isAppInfoEnabled;
    private final boolean isLongClickEnabled;
    private final boolean isShowPackageNameEnabled;
    private final boolean isScrollAnimationEnabled;
    private final Drawable iconPause;

    public HomeRecyclerViewAdapter(OnItemClickListener listener) {
        this.listener = listener;
        this.isAppInfoEnabled = App.settings.getBoolean(App.CLICK_TO_APP_INFO, true);
        this.isLongClickEnabled = App.settings.getBoolean(App.LONG_CLICK_TO_MENU, true);
        this.isShowPackageNameEnabled = App.settings.getBoolean(App.SHOW_PKG_NAME, true);
        this.isScrollAnimationEnabled = App.settings.getBoolean(App.SHOW_SCROLL_ANIMATION, true);
        this.iconPause = AppCompatResources.getDrawable(App.context, R.drawable.ic_pause);
        setHasStableIds(true);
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
            filtered = fullList;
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
            if (!filtered.isEmpty()) {
                displayList.addAll(filtered);
                notifyItemRangeInserted(0, displayList.size());
            }
            return;
        }
        if (filtered.isEmpty()) {
            int oldSize = displayList.size();
            displayList.clear();
            notifyItemRangeRemoved(0, oldSize);
            return;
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
                return oldItem.getName().equals(newItem.getName());
            }
        });

        displayList.clear();
        displayList.addAll(filtered);
        diffResult.dispatchUpdatesTo(this);
    }

    public void itemKilled(String pkgName) {
        AppInfo removed = appMap.remove(pkgName);
        if (removed == null) return;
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
        ViewHolder holder = new ViewHolder(view, iconPause, isShowPackageNameEnabled);

        holder.pause.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= displayList.size()) return;
            animateTap(v);
            AppInfo item = displayList.get(pos);
            listener.onKillButtonClicked(item.getPkgName(), item.getName());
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
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AppInfo item = displayList.get(position);
        holder.name.setText(item.getName());
        if (isShowPackageNameEnabled) {
            holder.pkgName.setText(item.getPkgName());
        }
        holder.icon.setImageDrawable(item.getIcon());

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

    public interface OnItemClickListener {
        void onKillButtonClicked(String pkgName, String name);

        void onAppInfoLongClicked(View v, String pkgName);
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final ImageView pause;
        final TextView name;
        final TextView pkgName;

        public ViewHolder(@NonNull View itemView, Drawable pauseDrawable, boolean showPackageName) {
            super(itemView);
            icon = itemView.findViewById(R.id.app_icon);
            pause = itemView.findViewById(R.id.kill_icon);
            name = itemView.findViewById(R.id.app_name);
            pkgName = itemView.findViewById(R.id.package_name);
            pause.setImageDrawable(pauseDrawable);
            pkgName.setVisibility(showPackageName ? View.VISIBLE : View.GONE);
        }
    }
}
