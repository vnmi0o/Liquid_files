/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.text.TextUtils
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.text.buildSpannedString
import androidx.core.text.color
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.MimeTypeIcon
import me.zhanghai.android.files.file.asFileSize
import me.zhanghai.android.files.file.guessFromPath
import me.zhanghai.android.files.file.iconRes
import me.zhanghai.android.files.file.loadFileItem
import me.zhanghai.android.files.home.AppsActivity
import me.zhanghai.android.files.home.CategoryBarView
import me.zhanghai.android.files.home.CategoryClassifier
import me.zhanghai.android.files.home.CategoryColors
import me.zhanghai.android.files.home.CategoryFilesActivity
import me.zhanghai.android.files.home.HomeViewModel
import me.zhanghai.android.files.home.SegmentedBarView
import me.zhanghai.android.files.home.StorageCategory
import me.zhanghai.android.files.home.StorageMath
import me.zhanghai.android.files.home.StorageRingView
import me.zhanghai.android.files.home.StorageSnapshot
import me.zhanghai.android.files.home.TileGridLayout
import me.zhanghai.android.files.home.loadMediaThumbnail
import me.zhanghai.android.files.navigation.NavigationFragment
import me.zhanghai.android.files.navigation.NavigationIconColors
import me.zhanghai.android.files.navigation.NavigationItem
import me.zhanghai.android.files.navigation.NavigationItemListLiveData
import me.zhanghai.android.files.trash.TrashActivity
import me.zhanghai.android.files.trash.TrashManager
import me.zhanghai.android.files.ui.IconTileDrawable
import me.zhanghai.android.files.util.createIntent
import me.zhanghai.android.files.util.startActivitySafe
import java8.nio.file.Path
import java8.nio.file.Paths

class HomeFragment : Fragment() {
    private val viewModel: HomeViewModel by viewModels()

    private lateinit var ring: StorageRingView
    private lateinit var freeText: TextView
    private lateinit var totalText: TextView
    private lateinit var updatedText: TextView
    private lateinit var categories: ViewGroup
    private lateinit var manage: LinearLayout
    private lateinit var legend: TextView
    private var segments: SegmentedBarView? = null
    private var locations: LinearLayout? = null
    private var largestList: LinearLayout? = null
    private var recentList: LinearLayout? = null
    private var shortcutsSection: View? = null
    private var shortcuts: TileGridLayout? = null

    // What is already on screen, so that coming back to Home does not inflate it all again.
    private val categoryRows = mutableMapOf<StorageCategory, View>()
    private var trashRow: View? = null
    private val locationSubtitles = mutableListOf<Pair<NavigationItem, TextView>>()
    private var boundLargest: List<LargeFile>? = null
    private var boundRecent: List<Pair<RecentEntry, String>>? = null

    private var snapshot: StorageSnapshot? = null
    private var refreshing = false

    private val host: NavigationFragment.Listener
        get() = requireActivity() as NavigationFragment.Listener

    private val itemListener = object : NavigationItem.Listener {
        override val currentPath: Path
            get() = host.currentPath

        override fun navigateTo(path: Path) = host.navigateTo(path)

        override fun navigateToRoot(path: Path) = host.navigateToRoot(path)

        override fun launchIntent(intent: Intent) = startActivitySafe(intent)

        override fun closeNavigationDrawer() = host.closeNavigationDrawer()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val content = inflater.inflate(R.layout.home_fragment, container, false)
        return TabSearch.addButton(
            this, ScrollEdgeBlur.wrapTop(content, content),
            ContextCompat.getColor(content.context, R.color.ios_background_grouped)
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        ring = view.findViewById(R.id.homeRing)
        freeText = view.findViewById(R.id.homeFree)
        totalText = view.findViewById(R.id.homeTotal)
        updatedText = view.findViewById(R.id.homeUpdated)
        categories = view.findViewById(R.id.homeCategories)
        manage = view.findViewById(R.id.homeManage)
        legend = view.findViewById(R.id.homeLegend)
        segments = view.findViewById(R.id.homeSegments)
        locations = view.findViewById(R.id.homeLocations)
        largestList = view.findViewById(R.id.homeLargest)
        recentList = view.findViewById(R.id.homeRecent)
        shortcutsSection = view.findViewById(R.id.homeShortcutsSection)
        shortcuts = view.findViewById<TileGridLayout>(R.id.homeShortcuts)?.apply {
            minCellWidthDp = SHORTCUT_MIN_WIDTH_DP
            fillsLastRow = false
        }
        categoryRows.clear()
        locationSubtitles.clear()
        boundLargest = null
        boundRecent = null
        view.findViewById<View>(R.id.homeRecentSeeAll)?.setOnClickListener {
            host.selectDestination(R.id.shellTabRecents)
        }
        view.findViewById<View>(R.id.homeRefresh).setOnClickListener { viewModel.refresh() }

        viewModel.snapshot.observe(viewLifecycleOwner) {
            snapshot = it
            bindStorage()
        }
        viewModel.refreshing.observe(viewLifecycleOwner) {
            refreshing = it
            bindUpdated()
        }
        buildManageStorage()
        TrashManager.setting.observe(viewLifecycleOwner) {
            if (it != (trashRow != null)) {
                buildManageStorage()
            }
            viewModel.refreshTrashSize()
        }
        TrashManager.changes.observe(viewLifecycleOwner) { viewModel.refreshTrashSize() }
        viewModel.trashSize.observe(viewLifecycleOwner) { bindTrashSize() }
        // Wide windows list the locations in the sidebar instead.
        if (locations != null) {
            NavigationItemListLiveData.observe(viewLifecycleOwner) { bindLocations(it) }
        }
        if (shortcuts != null) {
            NavigationItemListLiveData.observe(viewLifecycleOwner) { bindShortcuts(it) }
        }
        if (largestList != null) {
            viewModel.largest.observe(viewLifecycleOwner) { bindLargest(it) }
            viewModel.recent.observe(viewLifecycleOwner) { bindRecent(it) }
        }
    }

    override fun onStart() {
        super.onStart()

        // Built behind another tab: the lists are then there before the first visit.
        if (isHidden) {
            viewModel.preload()
        }
    }

    // Hidden tabs stay below RESUMED, so this runs again whenever Home is shown.
    override fun onResume() {
        super.onResume()

        // The new numbers should not arrive while the screen is still fading in.
        viewModel.refreshIfOutdated(ENTRANCE_MILLIS)
        viewModel.refreshTrashSize()
    }

    // Switching to this tab only shows the view again, so the storage fills up anew here.
    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)

        if (!hidden && view != null) {
            ring.replay()
            segments?.replay()
        }
    }

    private fun bindStorage() {
        val snapshot = snapshot
        if (snapshot == null) {
            bindUpdated()
            return
        }
        val context = requireContext()
        val free = snapshot.freeBytes.asFileSize().formatHumanReadable(context)
        val total = snapshot.totalBytes.asFileSize().formatHumanReadable(context)
        freeText.setTextIfChanged(getString(R.string.home_free, free))
        totalText.setTextIfChanged(getString(R.string.home_of_total, total))
        val order = StorageCategory.values()
        val bytes = order.map { snapshot.categoryBytes[it] ?: 0L }
        val fractions =
            bytes.map { if (snapshot.totalBytes > 0) it.toDouble() / snapshot.totalBytes else 0.0 }
        val colors = order.map { colorOf(it) }.toIntArray()
        ring.setData(fractions, colors, snapshot.freePercent, getString(R.string.home_ring_free))
        segments?.setData(fractions, colors)
        legend.setTextIfChanged(legendOf(order.filter { bytes[it.ordinal] > 0 }))
        ring.contentDescription =
            getString(R.string.home_ring_description, snapshot.freePercent, free, total)
        val largest = bytes.maxOrNull() ?: 0L
        val shown = order.filter { it != StorageCategory.OTHER || bytes[it.ordinal] != 0L }
        if (categoryRows.keys != shown.toSet()) {
            buildCategoryRows(shown)
        }
        for (category in shown) {
            val row = categoryRows.getValue(category)
            val size = bytes[category.ordinal]
            row.findViewById<TextView>(R.id.categorySize)
                .setTextIfChanged(size.asFileSize().formatHumanReadable(context))
            row.findViewById<CategoryBarView>(R.id.categoryBar)
                .setBar(StorageMath.relativeToLargest(size, largest), colorOf(category))
            // Only the wide tiles have room for it.
            row.findViewById<TextView>(R.id.categoryCount)?.apply {
                val count = snapshot.categoryCounts[category]
                isVisible = count != null
                if (count != null) {
                    setTextIfChanged(
                        resources.getQuantityString(R.plurals.lf_home_items, count, count)
                    )
                }
            }
        }
        // The free space under each location moves with these numbers.
        for ((item, view) in locationSubtitles) {
            bindSubtitle(view, item.getSubtitle(context))
        }
        bindUpdated()
    }

    /** A dot in each category's colour before its name, wrapping as ordinary text. */
    private fun legendOf(categories: List<StorageCategory>): CharSequence =
        buildSpannedString {
            for (category in categories) {
                if (isNotEmpty()) {
                    append("   ")
                }
                color(colorOf(category)) { append('\u25CF') }
                // Non-breaking, so that a dot and its name stay on one line.
                append('\u00A0').append(getString(nameOf(category)).replace(' ', '\u00A0'))
            }
        }

    private fun buildCategoryRows(shown: List<StorageCategory>) {
        categories.removeAllViews()
        categoryRows.clear()
        val inflater = LayoutInflater.from(requireContext())
        for (category in shown) {
            val row = inflater.inflate(R.layout.home_category_item, categories, false)
            row.findViewById<ImageView>(R.id.categoryIcon).apply {
                setImageResource(iconOf(category))
                setColorFilter(colorOf(category))
            }
            row.findViewById<TextView>(R.id.categoryName).setText(nameOf(category))
            if (category == StorageCategory.APPS) {
                row.setOnClickListener { AppsActivity.start(requireContext()) }
            } else if (CategoryClassifier.selection(category) != null) {
                row.setOnClickListener {
                    CategoryFilesActivity.start(
                        requireContext(), category, getString(nameOf(category))
                    )
                }
            }
            categories.addView(row)
            categoryRows[category] = row
        }
    }

    /** The ways to clear space: the biggest files and the Trash. */
    private fun buildManageStorage() {
        manage.removeAllViews()
        trashRow = null
        val context = requireContext()
        addManageRow(R.drawable.file_icon_white_24dp, R.string.home_largest_files) {
            CategoryFilesActivity.startLargest(context, getString(R.string.home_largest_files))
        }
        if (TrashManager.isEnabled) {
            trashRow = addManageRow(
                R.drawable.delete_icon_control_normal_24dp, R.string.lf_trash_title
            ) { startActivitySafe(TrashActivity::class.createIntent()) }
            bindTrashSize()
        }
    }

    private fun bindTrashSize() {
        val subtitle = trashRow?.findViewById<TextView>(R.id.locationSubtitle) ?: return
        bindSubtitle(
            subtitle, viewModel.trashSize.value?.asFileSize()?.formatHumanReadable(requireContext())
        )
    }

    private fun addManageRow(iconRes: Int, nameRes: Int, onClick: () -> Unit): View {
        val context = requireContext()
        val row = LayoutInflater.from(context).inflate(R.layout.home_location_item, manage, false)
        row.findViewById<ImageView>(R.id.locationIcon).setImageDrawable(
            IconTileDrawable(
                context, AppCompatResources.getDrawable(context, iconRes)!!,
                ContextCompat.getColor(context, NavigationIconColors.colorRes(iconRes))
            )
        )
        row.findViewById<TextView>(R.id.locationName).setText(nameRes)
        row.findViewById<TextView>(R.id.locationSubtitle).isVisible = false
        row.setOnClickListener { onClick() }
        manage.addView(row)
        return row
    }

    private fun bindSubtitle(view: TextView, subtitle: String?) {
        view.setTextIfChanged(subtitle.orEmpty())
        view.isVisible = !subtitle.isNullOrEmpty()
    }

    /** Setting the same text again lays the whole screen out, in the middle of its entrance. */
    private fun TextView.setTextIfChanged(newText: CharSequence) {
        if (!TextUtils.equals(text, newText)) {
            text = newText
        }
    }

    private fun bindUpdated() {
        val snapshot = snapshot
        updatedText.isVisible = snapshot != null || refreshing
        updatedText.text = if (refreshing) {
            getString(R.string.home_updating)
        } else if (snapshot != null) {
            val now = System.currentTimeMillis()
            if (now - snapshot.scannedAtMillis < DateUtils.MINUTE_IN_MILLIS) {
                getString(R.string.home_updated_just_now)
            } else {
                getString(
                    R.string.home_updated,
                    DateUtils.getRelativeTimeSpanString(
                        snapshot.scannedAtMillis, now, DateUtils.MINUTE_IN_MILLIS
                    )
                )
            }
        } else {
            ""
        }
    }

    private fun bindLocations(items: List<NavigationItem?>) {
        val locations = locations ?: return
        locations.removeAllViews()
        locationSubtitles.clear()
        val context = requireContext()
        val inflater = LayoutInflater.from(context)
        var card: LinearLayout? = null
        // Everything before the divider; the menu entries after it live in the sidebar and Settings.
        for (item in items) {
            if (item == null) {
                break
            }
            // Home has its own Trash row, with the size, while the Trash is on.
            if (item.id == R.string.lf_trash_title.toLong() && TrashManager.isEnabled) {
                continue
            }
            if (item.isHeader) {
                inflater.inflate(R.layout.home_section_label, locations, false)
                    .also { (it as TextView).text = item.getTitle(context) }
                    .also { locations.addView(it) }
                card = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundResource(R.drawable.home_card_background)
                    locations.addView(this)
                }
                continue
            }
            val row = inflater.inflate(R.layout.home_location_item, card ?: locations, false)
            row.findViewById<ImageView>(R.id.locationIcon).setImageDrawable(item.getIconOrNull(context)?.let { item.getTileIcon(context) })
            row.findViewById<TextView>(R.id.locationName).text = item.getTitle(context)
            val subtitleView = row.findViewById<TextView>(R.id.locationSubtitle)
            bindSubtitle(subtitleView, item.getSubtitle(context))
            locationSubtitles += item to subtitleView
            row.setOnClickListener { item.onClick(itemListener) }
            row.setOnLongClickListener { item.onLongClick(itemListener) }
            (card ?: locations).addView(row)
        }
    }

    private fun bindShortcuts(items: List<NavigationItem?>) {
        val shortcuts = shortcuts ?: return
        shortcuts.removeAllViews()
        val context = requireContext()
        val inflater = LayoutInflater.from(context)
        for (item in items) {
            if (item == null) {
                break
            }
            // Only the rows of Favorites and Pinned can be reordered, so only they have a key.
            if (item.orderKey == null) {
                continue
            }
            val tile = inflater.inflate(R.layout.lf_home_shortcut, shortcuts, false)
            tile.clipToOutline = true
            tile.findViewById<ImageView>(R.id.shortcutIcon)
                .setImageDrawable(item.getTileIcon(context))
            tile.findViewById<TextView>(R.id.shortcutName).text = item.getTitle(context)
            tile.setOnClickListener { item.onClick(itemListener) }
            tile.setOnLongClickListener { item.onLongClick(itemListener) }
            shortcuts.addView(tile)
        }
        shortcutsSection?.isVisible = shortcuts.childCount > 0
    }

    private fun bindLargest(files: List<LargeFile>) {
        val container = largestList ?: return
        if (files == boundLargest) {
            return
        }
        boundLargest = files
        val context = requireContext()
        fillRows(container, files.size) { index, row ->
            val file = files[index]
            bindFileRow(
                row, file.path, subtitle = parentOf(file.path),
                trailing = file.sizeBytes.asFileSize().formatHumanReadable(context)
            )
            row.setOnClickListener {
                host.navigateTo(Paths.get(file.path.substringBeforeLast('/')))
            }
        }
    }

    private fun bindRecent(entries: List<RecentEntry>) {
        val container = recentList ?: return
        val now = System.currentTimeMillis()
        val rows = entries.map {
            it to DateUtils.getRelativeTimeSpanString(
                it.lastActivityMillis, now, DateUtils.MINUTE_IN_MILLIS
            ).toString()
        }
        if (rows == boundRecent) {
            return
        }
        fun subtitleOf(index: Int): String {
            val (entry, ago) = rows[index]
            return getString(R.string.shell_recent_subtitle, parentOf(entry.path), ago)
        }
        val isSameFiles = boundRecent?.map { it.first } == entries
        boundRecent = rows
        if (isSameFiles) {
            // Only the times moved on, which they do on nearly every visit.
            for (index in rows.indices) {
                container.getChildAt(index).findViewById<TextView>(R.id.fileSubtitle)
                    .setTextIfChanged(subtitleOf(index))
            }
            return
        }
        fillRows(container, entries.size) { index, row ->
            val entry = entries[index]
            bindFileRow(row, entry.path, subtitle = subtitleOf(index), trailing = null)
            row.setOnClickListener { openFile(Paths.get(entry.path)) }
        }
    }

    private fun fillRows(container: LinearLayout, count: Int, bind: (Int, View) -> Unit) {
        container.removeAllViews()
        val inflater = LayoutInflater.from(container.context)
        if (count == 0) {
            container.addView(
                inflater.inflate(R.layout.home_file_row, container, false).also {
                    it.findViewById<TextView>(R.id.fileName).setText(R.string.home_empty)
                    it.findViewById<View>(R.id.fileIconFrame).isVisible = false
                    it.findViewById<View>(R.id.fileSubtitle).isVisible = false
                    it.isClickable = false
                    it.background = null
                }
            )
            return
        }
        for (index in 0 until count) {
            val row = inflater.inflate(R.layout.home_file_row, container, false)
            bind(index, row)
            container.addView(row)
        }
    }

    private fun bindFileRow(row: View, path: String, subtitle: String, trailing: String?) {
        val mimeType = MimeType.guessFromPath(path)
        val icon = row.findViewById<ImageView>(R.id.fileIcon)
        icon.setImageResource(mimeType.iconRes)
        row.findViewById<ImageView>(R.id.fileThumbnail).apply {
            clipToOutline = true
            loadMediaThumbnail(path, mimeType) { icon.isVisible = false }
        }
        row.findViewById<TextView>(R.id.fileName).text = RecentPaths.name(path)
        row.findViewById<TextView>(R.id.fileSubtitle).text = subtitle
        row.findViewById<TextView>(R.id.fileTrailing).apply {
            text = trailing
            isVisible = trailing != null
        }
    }

    private fun parentOf(path: String): String {
        @Suppress("DEPRECATION")
        val root = Environment.getExternalStorageDirectory().path
        return RecentPaths.parentLabel(path, root, getString(R.string.shell_internal_storage))
    }

    private fun openFile(path: Path) {
        viewLifecycleOwner.lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) { runCatching { path.loadFileItem() }.getOrNull() }
            if (file != null) {
                (requireActivity() as ShellHost).openFile(file)
            }
        }
    }

    private fun colorOf(category: StorageCategory): Int =
        ContextCompat.getColor(requireContext(), CategoryColors.colorRes(category))

    private fun iconOf(category: StorageCategory): Int =
        when (category) {
            StorageCategory.IMAGES -> MimeTypeIcon.IMAGE.resourceId
            StorageCategory.VIDEOS -> MimeTypeIcon.VIDEO.resourceId
            StorageCategory.AUDIO -> MimeTypeIcon.AUDIO.resourceId
            StorageCategory.DOCUMENTS -> MimeTypeIcon.DOCUMENT.resourceId
            StorageCategory.INSTALLERS -> R.drawable.lf_category_installers
            StorageCategory.ARCHIVES -> MimeTypeIcon.ARCHIVE.resourceId
            StorageCategory.APPS -> R.drawable.lf_category_apps
            StorageCategory.OTHER -> R.drawable.lf_category_apps
        }

    private fun nameOf(category: StorageCategory): Int =
        when (category) {
            StorageCategory.IMAGES -> R.string.home_category_images
            StorageCategory.VIDEOS -> R.string.home_category_videos
            StorageCategory.AUDIO -> R.string.home_category_audio
            StorageCategory.DOCUMENTS -> R.string.home_category_documents
            StorageCategory.INSTALLERS -> R.string.home_category_installers
            StorageCategory.ARCHIVES -> R.string.home_category_archives
            StorageCategory.APPS -> R.string.home_category_apps
            StorageCategory.OTHER -> R.string.home_category_other
        }

    private companion object {
        const val SHORTCUT_MIN_WIDTH_DP = 168f
        const val ENTRANCE_MILLIS = 300L
    }
}
