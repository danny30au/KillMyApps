package dedeadend.killmyapps.ui.excluded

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
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.Locale

class ExcludedRecyclerViewAdapter(
    private val listener: OnIconClickListener
) : RecyclerView.Adapter<ExcludedRecyclerViewAdapter.ViewHolder>() {

    private val backupAppList = ArrayList<AppInfo>()
    private val backupExcludedList = ArrayList<AppInfo>()
    private val displayList = ArrayList<AppInfo>()
    private val excludedSet = HashSet<String>()
    private var currentFilter = ""
    private var displayedExcludedCount = 0

    private val prefs = AppAdapterHelper.DisplayPrefs()
    private val addIcon: Drawable? = App.context?.let {
        AppCompatResources.getDrawable(it, R.drawable.ic_add)
    }
    private val removeIcon: Drawable? = App.context?.let {
        AppCompatResources.getDrawable(it, R.drawable.ic_remove)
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

    fun submitLists(excluded: List<AppInfo>?, included: List<AppInfo>?) {
        backupExcludedList.clear()
        excludedSet.clear()
        if (excluded != null) {
            backupExcludedList.addAll(excluded)
            for (info in excluded) {
                excludedSet.add(info.pkgName)
            }
        }
        backupAppList.clear()
        if (included != null) {
            backupAppList.addAll(included)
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
        val filtered = ArrayList<AppInfo>(backupExcludedList.size + backupAppList.size)
        var excludedCount = 0

        if (normalizedFilter.isEmpty()) {
            filtered.addAll(backupExcludedList)
            excludedCount = backupExcludedList.size
            filtered.addAll(backupAppList)
        } else {
            for (info in backupExcludedList) {
                if (info.sortKey.contains(normalizedFilter) ||
                    info.pkgSortKey.contains(normalizedFilter)
                ) {
                    filtered.add(info)
                    excludedCount++
                }
            }
            for (info in backupAppList) {
                if (info.sortKey.contains(normalizedFilter) ||
                    info.pkgSortKey.contains(normalizedFilter)
                ) {
                    filtered.add(info)
                }
            }
        }

        if (displayList.isEmpty()) {
            diffGeneration++
            displayedExcludedCount = excludedCount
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
            displayedExcludedCount = 0
            notifyItemRangeRemoved(0, oldSize)
            return
        }

        if (displayedExcludedCount == excludedCount && isContentIdentical(displayList, filtered)) {
            diffGeneration++
            return
        }

        val generation = ++diffGeneration
        val oldSnapshot = ArrayList(displayList)
        val newSnapshot = filtered
        val newExcludedCount = excludedCount
        val prevExcludedSnapshot = HashSet<String>(displayedExcludedCount * 2 + 1)
        val prevBound = minOf(displayedExcludedCount, displayList.size)
        for (i in 0 until prevBound) {
            prevExcludedSnapshot.add(displayList[i].pkgName)
        }
        val nextExcludedSnapshot = HashSet(excludedSet)

        val executor = App.executorService
        if (executor == null) {
            displayList.clear()
            displayList.addAll(newSnapshot)
            displayedExcludedCount = newExcludedCount
            notifyDataSetChanged()
            return
        }

        val adapterRef = WeakReference(this)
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
                    val wasEx = prevExcludedSnapshot.contains(oldItem.pkgName)
                    val isEx = nextExcludedSnapshot.contains(newItem.pkgName)
                    return wasEx == isEx &&
                        oldItem.name == newItem.name &&
                        AppListHelper.hasSameIcon(oldItem.icon, newItem.icon)
                }
            })

            App.handler?.post {
                val adapter = adapterRef.get() ?: return@post
                if (generation != adapter.diffGeneration) return@post
                adapter.displayList.clear()
                adapter.displayList.addAll(newSnapshot)
                adapter.displayedExcludedCount = newExcludedCount
                diffResult.dispatchUpdatesTo(adapter)
            }
        }
    }

    override fun getItemId(position: Int): Long {
        return KillCommandHelper.fnv1a64(displayList[position].pkgName)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.recycler_app, parent, false)
        val holder = ViewHolder(view)

        holder.add.setOnClickListener { v ->
            val pos = holder.bindingAdapterPosition
            if (pos == RecyclerView.NO_POSITION || pos >= displayList.size) return@setOnClickListener
            AppAdapterHelper.animateTap(v)
            val clickedApp = displayList[pos]
            val pkg = clickedApp.pkgName
            diffGeneration++

            if (excludedSet.contains(pkg)) {
                excludedSet.remove(pkg)
                backupExcludedList.remove(clickedApp)
                insertSorted(backupAppList, clickedApp)

                displayList.removeAt(pos)
                displayedExcludedCount = maxOf(0, displayedExcludedCount - 1)
                val incStart = minOf(displayedExcludedCount, displayList.size)
                var relTarget = Collections.binarySearch(
                    displayList.subList(incStart, displayList.size),
                    clickedApp
                )
                if (relTarget < 0) relTarget = -relTarget - 1
                val targetPos = incStart + relTarget
                displayList.add(targetPos, clickedApp)
                if (pos != targetPos) {
                    notifyItemMoved(pos, targetPos)
                }
                notifyItemChanged(targetPos, PAYLOAD_TOGGLE)
                listener.onRemoveIconClick(clickedApp)
            } else {
                excludedSet.add(pkg)
                backupAppList.remove(clickedApp)
                insertSorted(backupExcludedList, clickedApp)

                displayList.removeAt(pos)
                val exBound = minOf(displayedExcludedCount, displayList.size)
                var targetPos = Collections.binarySearch(displayList.subList(0, exBound), clickedApp)
                if (targetPos < 0) targetPos = -targetPos - 1
                displayList.add(targetPos, clickedApp)
                displayedExcludedCount++
                if (pos != targetPos) {
                    notifyItemMoved(pos, targetPos)
                }
                notifyItemChanged(targetPos, PAYLOAD_TOGGLE)
                listener.onAddIconClick(clickedApp)
            }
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

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.contains(PAYLOAD_TOGGLE)) {
            bindToggleIcon(holder, displayList[position])
            return
        }
        onBindViewHolder(holder, position)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = displayList[position]
        holder.name.text = item.name
        holder.pkgName.visibility = if (prefs.showPackageNameEnabled) View.VISIBLE else View.GONE
        if (prefs.showPackageNameEnabled) {
            holder.pkgName.text = item.pkgName
        }
        holder.icon.setImageDrawable(item.icon)
        bindToggleIcon(holder, item)
        AppAdapterHelper.applyScrollAnimation(holder.itemView, prefs.scrollAnimationEnabled)
    }

    private fun bindToggleIcon(holder: ViewHolder, item: AppInfo) {
        if (excludedSet.contains(item.pkgName)) {
            holder.add.setImageDrawable(removeIcon)
            holder.add.rotation = 0f
            holder.add.contentDescription = "Remove ${item.name} from selection"
        } else {
            holder.add.setImageDrawable(addIcon)
            holder.add.rotation = 45f
            holder.add.contentDescription = "Add ${item.name} to selection"
        }
    }

    override fun onViewRecycled(holder: ViewHolder) {
        AppAdapterHelper.resetItemView(holder.itemView)
        AppAdapterHelper.resetItemView(holder.add)
        super.onViewRecycled(holder)
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        diffGeneration++
        super.onDetachedFromRecyclerView(recyclerView)
    }

    override fun getItemCount(): Int = displayList.size

    interface OnIconClickListener {
        fun onAddIconClick(appInfo: AppInfo)
        fun onRemoveIconClick(appInfo: AppInfo)
        fun onAppInfoLongClicked(v: View, pkgName: String)
    }

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val icon: ImageView = itemView.findViewById(R.id.app_icon)
        val add: ImageView = itemView.findViewById(R.id.kill_icon)
        val name: TextView = itemView.findViewById(R.id.app_name)
        val pkgName: TextView = itemView.findViewById(R.id.package_name)
    }

    companion object {
        private val PAYLOAD_TOGGLE = Any()

        private fun isContentIdentical(oldList: List<AppInfo>, newList: List<AppInfo>): Boolean {
            val size = oldList.size
            if (size != newList.size) return false
            for (i in 0 until size) {
                val a = oldList[i]
                val b = newList[i]
                if (a.pkgName != b.pkgName ||
                    a.name != b.name ||
                    !AppListHelper.hasSameIcon(a.icon, b.icon)
                ) {
                    return false
                }
            }
            return true
        }

        private fun insertSorted(list: MutableList<AppInfo>, item: AppInfo) {
            var index = Collections.binarySearch(list, item)
            if (index < 0) index = -index - 1
            list.add(index, item)
        }
    }
}
