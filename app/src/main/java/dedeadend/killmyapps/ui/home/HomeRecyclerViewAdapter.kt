package dedeadend.killmyapps.ui.home

import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import dedeadend.killmyapps.App
import dedeadend.killmyapps.R
import dedeadend.killmyapps.model.AppInfo
import dedeadend.killmyapps.util.AppAdapterHelper
import dedeadend.killmyapps.util.AppListHelper
import dedeadend.killmyapps.util.KillCommandHelper
import java.util.Locale

class HomeRecyclerViewAdapter(
    private val listener: OnItemClickListener
) : RecyclerView.Adapter<HomeRecyclerViewAdapter.ViewHolder>() {

    private val displayList = ArrayList<AppInfo>()
    private val fullList = ArrayList<AppInfo>()
    private val appMap = HashMap<String, AppInfo>()
    private var currentFilter = ""

    private val prefs = AppAdapterHelper.DisplayPrefs()
    private val iconPause: Drawable? = App.context?.let {
        AppCompatResources.getDrawable(it, R.drawable.ic_pause)
    }
    private var diffGeneration = 0

    init {
        setHasStableIds(true)
    }

    fun refreshPreferences() {
        val showPkgChanged = prefs.reload()
        if (showPkgChanged && displayList.isNotEmpty()) {
            notifyItemRangeChanged(0, displayList.size)
        }
    }

    fun submitList(newList: List<AppInfo>?) {
        fullList.clear()
        appMap.clear()
        if (newList != null) {
            fullList.addAll(newList)
            for (info in newList) {
                appMap[info.pkgName] = info
            }
        }
        applyFilterInternal(currentFilter)
    }

    fun filterList(filter: String?) {
        val normalized = filter?.lowercase(Locale.ROOT) ?: ""
        if (normalized == currentFilter) return
        currentFilter = normalized
        applyFilterInternal(normalized)
    }

    private fun applyFilterInternal(normalizedFilter: String) {
        val filtered = if (normalizedFilter.isEmpty()) {
            ArrayList(fullList)
        } else {
            ArrayList<AppInfo>().apply {
                for (info in fullList) {
                    if (info.sortKey.contains(normalizedFilter)) {
                        add(info)
                    }
                }
            }
        }

        if (displayList.isEmpty()) {
            diffGeneration++
            if (filtered.isNotEmpty()) {
                displayList.addAll(filtered)
                notifyItemRangeInserted(0, displayList.size)
            }
            return
        }
        if (filtered.isEmpty()) {
            diffGeneration++
            val oldSize = displayList.size
            displayList.clear()
            notifyItemRangeRemoved(0, oldSize)
            return
        }

        val generation = ++diffGeneration
        val oldSnapshot = ArrayList(displayList)
        val newSnapshot = filtered

        val executor = App.executorService
        if (executor == null) {
            displayList.clear()
            displayList.addAll(newSnapshot)
            notifyDataSetChanged()
            return
        }

        executor.execute {
            val diffResult = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                override fun getOldListSize(): Int = oldSnapshot.size

                override fun getNewListSize(): Int = newSnapshot.size

                override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                    return oldSnapshot[oldItemPosition].pkgName == newSnapshot[newItemPosition].pkgName
                }

                override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                    val oldItem = oldSnapshot[oldItemPosition]
                    val newItem = newSnapshot[newItemPosition]
                    return oldItem.name == newItem.name &&
                        AppListHelper.hasSameIcon(oldItem.icon, newItem.icon)
                }
            })

            App.handler?.post {
                if (generation != diffGeneration) return@post
                displayList.clear()
                displayList.addAll(newSnapshot)
                diffResult.dispatchUpdatesTo(this)
            }
        }
    }

    fun itemKilled(pkgName: String) {
        val removed = appMap.remove(pkgName) ?: return
        diffGeneration++
        fullList.remove(removed)
        val displayIndex = displayList.indexOfFirst { it.pkgName == pkgName }
        if (displayIndex >= 0) {
            displayList.removeAt(displayIndex)
            notifyItemRemoved(displayIndex)
        }
    }

    fun getTotalCount(): Int = fullList.size

    override fun getItemId(position: Int): Long {
        return KillCommandHelper.fnv1a64(displayList[position].pkgName)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.recycler_app, parent, false)
        val holder = ViewHolder(view, iconPause)

        holder.pause.setOnClickListener { v ->
            val pos = holder.bindingAdapterPosition
            if (pos == RecyclerView.NO_POSITION || pos >= displayList.size) return@setOnClickListener
            AppAdapterHelper.animateTap(v)
            val item = displayList[pos]
            listener.onKillButtonClicked(item.pkgName, item.name)
        }

        holder.itemView.setOnClickListener { v ->
            if (!prefs.appInfoEnabled) return@setOnClickListener
            val pos = holder.bindingAdapterPosition
            if (pos == RecyclerView.NO_POSITION || pos >= displayList.size) return@setOnClickListener
            AppAdapterHelper.animateTap(v)
            AppAdapterHelper.openAppDetails(v.context, displayList[pos].pkgName)
        }

        holder.itemView.setOnLongClickListener { v ->
            if (!prefs.longClickEnabled) return@setOnLongClickListener false
            val pos = holder.bindingAdapterPosition
            if (pos == RecyclerView.NO_POSITION || pos >= displayList.size) return@setOnLongClickListener false
            AppAdapterHelper.animateTap(v)
            val pkg = displayList[pos].pkgName
            listener.onAppInfoLongClicked(holder.pkgName, pkg)
            true
        }

        return holder
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = displayList[position]
        holder.name.text = item.name
        holder.pkgName.visibility = if (prefs.showPackageNameEnabled) View.VISIBLE else View.GONE
        if (prefs.showPackageNameEnabled) {
            holder.pkgName.text = item.pkgName
        }
        holder.icon.setImageDrawable(item.icon)
        holder.pause.contentDescription = "Kill ${item.name}"
        AppAdapterHelper.applyScrollAnimation(holder.itemView, prefs.scrollAnimationEnabled)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        AppAdapterHelper.resetItemView(holder.itemView)
        AppAdapterHelper.resetItemView(holder.pause)
        super.onViewRecycled(holder)
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        diffGeneration++
        super.onDetachedFromRecyclerView(recyclerView)
    }

    override fun getItemCount(): Int = displayList.size

    interface OnItemClickListener {
        fun onKillButtonClicked(pkgName: String, name: String)
        fun onAppInfoLongClicked(v: View, pkgName: String)
    }

    class ViewHolder(itemView: View, pauseDrawable: Drawable?) : RecyclerView.ViewHolder(itemView) {
        val icon: ImageView = itemView.findViewById(R.id.app_icon)
        val pause: ImageView = itemView.findViewById(R.id.kill_icon)
        val name: TextView = itemView.findViewById(R.id.app_name)
        val pkgName: TextView = itemView.findViewById(R.id.package_name)

        init {
            pause.setImageDrawable(pauseDrawable)
        }
    }
}
