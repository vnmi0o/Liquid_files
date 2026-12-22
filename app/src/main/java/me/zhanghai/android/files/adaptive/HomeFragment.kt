/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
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
import me.zhanghai.android.files.home.CategoryBarView
import me.zhanghai.android.files.home.CategoryClassifier
import me.zhanghai.android.files.home.CategoryColors
import me.zhanghai.android.files.home.CategoryFilesActivity
import me.zhanghai.android.files.home.HomeViewModel
import me.zhanghai.android.files.home.SegmentedBarView
import me.zhanghai.android.files.home.SpringNumber
import me.zhanghai.android.files.home.StorageCategory
import me.zhanghai.android.files.home.StorageMath
import me.zhanghai.android.files.home.StorageRingView
import me.zhanghai.android.files.home.StorageSnapshot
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
    private var segments: SegmentedBarView? = null
    private var locations: LinearLayout? = null
    private var largestList: LinearLayout? = null
    private var recentList: LinearLayout? = null

    private var snapshot: StorageSnapshot? = null
    private var refreshing = false

    private val freeSpring = SpringNumber(stiffness = 90f) { bytes ->
        if (view != null) {
            freeText.text = getString(
                R.string.home_free, bytes.toLong().asFileSize().formatHumanReadable(requireContext())
            )
        }
    }
    private val percentSpring = SpringNumber(stiffness = 140f, damping = 0.8f) { percent ->
        if (view != null) {
            ring.setCenterText("${percent.toInt().coerceIn(0, 100)}%")
        }
    }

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
        segments = view.findViewById(R.id.homeSegments)
        locations = view.findViewById(R.id.homeLocations)
        largestList = view.findViewById(R.id.homeLargest)
        recentList = view.findViewById(R.id.homeRecent)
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
        bindManageStorage()
        TrashManager.setting.observe(viewLifecycleOwner) {
            bindManageStorage()
            viewModel.refreshTrashSize()
        }
        TrashManager.changes.observe(viewLifecycleOwner) { viewModel.refreshTrashSize() }
        viewModel.trashSize.observe(viewLifecycleOwner) { bindManageStorage() }
        // Wide windows list the locations in the sidebar instead.
        if (locations != null) {
            NavigationItemListLiveData.observe(viewLifecycleOwner) { bindLocations(it) }
        }
        if (largestList != null) {
            viewModel.largest.observe(viewLifecycleOwner) { bindLargest(it) }
            viewModel.recent.observe(viewLifecycleOwner) { bindRecent(it) }
        }
    }

    // Hidden tabs stay at CREATED, so this runs again whenever Home is shown.
    override fun onResume() {
        super.onResume()

        viewModel.refresh()
        viewModel.refreshTrashSize()
    }

    private fun bindStorage() {
        val snapshot = snapshot
        categories.removeAllViews()
        (categories as? GridLayout)?.let {
            // Large text needs wider tiles.
            it.columnCount = if (resources.configuration.fontScale >= LARGE_FONT_SCALE) {
                2
            } else {
                resources.getInteger(R.integer.home_category_columns)
            }
        }
        if (snapshot == null) {
            bindUpdated()
            return
        }
        val context = requireContext()
        val free = snapshot.freeBytes.asFileSize().formatHumanReadable(context)
        val total = snapshot.totalBytes.asFileSize().formatHumanReadable(context)
        // The headline numbers glide up to their values on a spring instead of just appearing.
        freeSpring.animateTo(snapshot.freeBytes.toFloat())
        percentSpring.animateTo(snapshot.freePercent.toFloat())
        totalText.text = getString(R.string.home_of_total, total)
        val order = StorageCategory.values()
        val bytes = order.map { snapshot.categoryBytes[it] ?: 0L }
        val fractions =
            bytes.map { if (snapshot.totalBytes > 0) it.toDouble() / snapshot.totalBytes else 0.0 }
        val colors = order.map { colorOf(it) }.toIntArray()
        ring.setData(fractions, colors, "${snapshot.freePercent}%", getString(R.string.home_ring_free))
        segments?.setData(fractions, colors)
        ring.contentDescription =
            getString(R.string.home_ring_description, snapshot.freePercent, free, total)
        val largest = bytes.maxOrNull() ?: 0L
        val inflater = LayoutInflater.from(context)
        order.forEachIndexed { index, category ->
            if (category == StorageCategory.OTHER && bytes[index] == 0L) {
                return@forEachIndexed
            }
            val row = inflater.inflate(R.layout.home_category_item, categories, false)
            val color = colorOf(category)
            row.findViewById<ImageView>(R.id.categoryIcon).apply {
                setImageResource(iconOf(category))
                setColorFilter(color)
            }
            row.findViewById<TextView>(R.id.categoryName).setText(nameOf(category))
            row.findViewById<TextView>(R.id.categorySize).text =
                bytes[index].asFileSize().formatHumanReadable(context)
            row.findViewById<CategoryBarView>(R.id.categoryBar)
                .setBar(StorageMath.relativeToLargest(bytes[index], largest), color)
            if (CategoryClassifier.selection(category) != null) {
                row.setOnClickListener {
                    CategoryFilesActivity.start(
                        requireContext(), category, getString(nameOf(category))
                    )
                }
            }
            categories.addView(row)
        }
        bindUpdated()
    }

    /** The ways to clear space: the biggest files, Android's own storage screen and the Trash. */
    private fun bindManageStorage() {
        manage.removeAllViews()
        val context = requireContext()
        addManageRow(R.drawable.file_icon_white_24dp, R.string.home_largest_files) {
            CategoryFilesActivity.startLargest(context, getString(R.string.home_largest_files))
        }
        // Apps and the system are not measured here; Android's screen has them.
        addManageRow(R.drawable.device_icon_white_24dp, R.string.home_system_storage) {
            openSystemStorage()
        }
        if (TrashManager.isEnabled) {
            val size = viewModel.trashSize.value
            addManageRow(
                R.drawable.delete_icon_control_normal_24dp, R.string.lf_trash_title,
                size?.asFileSize()?.formatHumanReadable(context)
            ) { startActivitySafe(TrashActivity::class.createIntent()) }
        }
    }

    private fun openSystemStorage() {
        val intent = Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        // Samsung's My Files answers this too, so ask for Android's own screen first.
        try {
            startActivity(Intent(intent).setPackage("com.android.settings"))
        } catch (e: ActivityNotFoundException) {
            startActivitySafe(intent)
        }
    }

    private fun addManageRow(
        iconRes: Int,
        nameRes: Int,
        subtitle: String? = null,
        onClick: () -> Unit
    ) {
        val context = requireContext()
        val row = LayoutInflater.from(context).inflate(R.layout.home_location_item, manage, false)
        row.findViewById<ImageView>(R.id.locationIcon).setImageDrawable(
            IconTileDrawable(
                context, AppCompatResources.getDrawable(context, iconRes)!!,
                ContextCompat.getColor(context, NavigationIconColors.colorRes(iconRes))
            )
        )
        row.findViewById<TextView>(R.id.locationName).setText(nameRes)
        row.findViewById<TextView>(R.id.locationSubtitle).apply {
            text = subtitle
            isVisible = subtitle != null
        }
        row.setOnClickListener { onClick() }
        manage.addView(row)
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
            row.findViewById<TextView>(R.id.locationSubtitle).apply {
                val subtitle = item.getSubtitle(context)
                text = subtitle
                isVisible = !subtitle.isNullOrEmpty()
            }
            row.setOnClickListener { item.onClick(itemListener) }
            row.setOnLongClickListener { item.onLongClick(itemListener) }
            (card ?: locations).addView(row)
        }
    }

    private fun bindLargest(files: List<LargeFile>) {
        val container = largestList ?: return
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
        fillRows(container, entries.size) { index, row ->
            val entry = entries[index]
            val ago = DateUtils.getRelativeTimeSpanString(
                entry.lastActivityMillis, now, DateUtils.MINUTE_IN_MILLIS
            )
            bindFileRow(
                row, entry.path,
                subtitle = getString(R.string.shell_recent_subtitle, parentOf(entry.path), ago),
                trailing = null
            )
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
        const val LARGE_FONT_SCALE = 1.3f
    }
}
