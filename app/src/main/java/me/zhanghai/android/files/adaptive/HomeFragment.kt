/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import java8.nio.file.Path
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.MimeTypeIcon
import me.zhanghai.android.files.file.asFileSize
import me.zhanghai.android.files.home.CategoryBarView
import me.zhanghai.android.files.home.HomeViewModel
import me.zhanghai.android.files.home.SegmentedBarView
import me.zhanghai.android.files.home.StorageCategory
import me.zhanghai.android.files.home.StorageMath
import me.zhanghai.android.files.home.StorageRingView
import me.zhanghai.android.files.home.StorageSnapshot
import me.zhanghai.android.files.navigation.NavigationFragment
import me.zhanghai.android.files.navigation.NavigationItem
import me.zhanghai.android.files.navigation.NavigationItemListLiveData
import me.zhanghai.android.files.util.startActivitySafe

class HomeFragment : Fragment() {
    private val viewModel: HomeViewModel by viewModels()

    private lateinit var ring: StorageRingView
    private lateinit var freeText: TextView
    private lateinit var totalText: TextView
    private lateinit var updatedText: TextView
    private lateinit var categories: ViewGroup
    private var segments: SegmentedBarView? = null
    private var locations: LinearLayout? = null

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
    ): View = inflater.inflate(R.layout.home_fragment, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        ring = view.findViewById(R.id.homeRing)
        freeText = view.findViewById(R.id.homeFree)
        totalText = view.findViewById(R.id.homeTotal)
        updatedText = view.findViewById(R.id.homeUpdated)
        categories = view.findViewById(R.id.homeCategories)
        segments = view.findViewById(R.id.homeSegments)
        locations = view.findViewById(R.id.homeLocations)
        view.findViewById<View>(R.id.homeRefresh).setOnClickListener { viewModel.refresh() }

        viewModel.snapshot.observe(viewLifecycleOwner) {
            snapshot = it
            bindStorage()
        }
        viewModel.refreshing.observe(viewLifecycleOwner) {
            refreshing = it
            bindUpdated()
        }
        // Wide windows list the locations in the sidebar instead.
        if (locations != null) {
            NavigationItemListLiveData.observe(viewLifecycleOwner) { bindLocations(it) }
        }
    }

    // Hidden tabs stay at CREATED, so this runs again whenever Home is shown.
    override fun onResume() {
        super.onResume()

        viewModel.refresh()
    }

    private fun bindStorage() {
        val snapshot = snapshot
        categories.removeAllViews()
        if (snapshot == null) {
            bindUpdated()
            return
        }
        val context = requireContext()
        val free = snapshot.freeBytes.asFileSize().formatHumanReadable(context)
        val total = snapshot.totalBytes.asFileSize().formatHumanReadable(context)
        freeText.text = getString(R.string.home_free, free)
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
            categories.addView(row)
        }
        bindUpdated()
    }

    private fun bindUpdated() {
        val snapshot = snapshot
        updatedText.isVisible = snapshot != null || refreshing
        updatedText.text = if (refreshing) {
            getString(R.string.home_updating)
        } else if (snapshot != null) {
            val ago = DateUtils.getRelativeTimeSpanString(
                snapshot.scannedAtMillis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
            )
            getString(R.string.home_updated, ago)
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
            row.findViewById<ImageView>(R.id.locationIcon).setImageDrawable(item.getIconOrNull(context))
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

    private fun colorOf(category: StorageCategory): Int =
        ContextCompat.getColor(
            requireContext(),
            when (category) {
                StorageCategory.IMAGES -> R.color.ios_accent_orange
                StorageCategory.VIDEOS -> R.color.ios_accent_purple
                StorageCategory.AUDIO -> R.color.ios_accent_pink
                StorageCategory.DOCUMENTS -> R.color.ios_accent_green
                StorageCategory.ARCHIVES -> R.color.ios_accent_teal
                StorageCategory.APPS -> R.color.ios_category_apps
                StorageCategory.OTHER -> R.color.ios_category_other
            }
        )

    private fun iconOf(category: StorageCategory): Int =
        when (category) {
            StorageCategory.IMAGES -> MimeTypeIcon.IMAGE
            StorageCategory.VIDEOS -> MimeTypeIcon.VIDEO
            StorageCategory.AUDIO -> MimeTypeIcon.AUDIO
            StorageCategory.DOCUMENTS -> MimeTypeIcon.DOCUMENT
            StorageCategory.ARCHIVES -> MimeTypeIcon.ARCHIVE
            StorageCategory.APPS -> MimeTypeIcon.APK
            StorageCategory.OTHER -> MimeTypeIcon.GENERIC
        }.resourceId

    private fun nameOf(category: StorageCategory): Int =
        when (category) {
            StorageCategory.IMAGES -> R.string.home_category_images
            StorageCategory.VIDEOS -> R.string.home_category_videos
            StorageCategory.AUDIO -> R.string.home_category_audio
            StorageCategory.DOCUMENTS -> R.string.home_category_documents
            StorageCategory.ARCHIVES -> R.string.home_category_archives
            StorageCategory.APPS -> R.string.home_category_apps
            StorageCategory.OTHER -> R.string.home_category_other
        }
}
