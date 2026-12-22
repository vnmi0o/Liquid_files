/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.widget.Toolbar
import androidx.core.content.edit
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.color.MaterialColors
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.file.asFileSize
import me.zhanghai.android.files.ui.BounceOverscroll
import me.zhanghai.android.files.ui.CoordinatorScrollingFrameLayout
import me.zhanghai.android.files.ui.GlassScreen
import me.zhanghai.android.files.ui.LargeTitleHeader
import me.zhanghai.android.files.ui.ToolbarBubbles
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.startActivitySafe

/** The installed apps, biggest first. Tap opens Android's own page for the app. */
class AppsActivity : AppActivity() {
    private val viewModel: AppsViewModel by viewModels()

    private lateinit var adapter: AppsAdapter
    private lateinit var loading: View
    private lateinit var toolbar: Toolbar
    private lateinit var list: RecyclerView
    private lateinit var titleBlock: View
    private lateinit var layoutManager: GridLayoutManager
    private lateinit var dividers: CategoryDividerDecoration

    private val preferences: SharedPreferences
        get() = PreferenceManager.getDefaultSharedPreferences(this)

    private var isGrid: Boolean
        get() = preferences.getBoolean(getString(R.string.pref_key_lf_apps_grid), false)
        set(value) {
            preferences.edit { putBoolean(getString(R.string.pref_key_lf_apps_grid), value) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.lf_apps_activity)
        toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        val appBar = findViewById<AppBarLayout>(R.id.appBarLayout)
        val header = LargeTitleHeader(
            appBar, findViewById(R.id.toolbarFrame), findViewById(R.id.titleBlock),
            findViewById(R.id.largeTitle), findViewById(R.id.largeSubtitle),
            findViewById(R.id.breadcrumbPlaceholder)
        )
        header.setTitle(getString(R.string.lf_apps_title))
        val content = findViewById<CoordinatorScrollingFrameLayout>(R.id.lfAppsContent)
        list = findViewById(R.id.lfAppsList)
        GlassScreen.attach(
            toolbar, appBar, content, list,
            MaterialColors.getColor(content, com.google.android.material.R.attr.colorSurface)
        )
        adapter = AppsAdapter(
            this, { openAppInfo(it) }, { openUsageAccess() }, { openAppInfo(packageName) }
        )
        layoutManager = GridLayoutManager(this, 1)
        layoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int =
                if (adapter.currentList.getOrNull(position) == AppsRow.Access) {
                    layoutManager.spanCount
                } else {
                    1
                }
        }
        list.layoutManager = layoutManager
        dividers = CategoryDividerDecoration(this)
        list.adapter = adapter
        titleBlock = findViewById(R.id.titleBlock)
        list.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) {
                // Padding cannot change in the middle of a layout pass.
                list.post { fitToWidth() }
            }
        }
        applyViewType()
        BounceOverscroll.attach(list)
        appBar.addOnOffsetChangedListener { _, offset ->
            content.updatePadding(bottom = appBar.totalScrollRange + offset)
        }
        loading = findViewById(R.id.lfAppsLoading)
        viewModel.state.observe(this) { state ->
            loading.isVisible = false
            // Before Android 8 there is nothing more to ask for.
            val canAsk = !state.hasUsageAccess && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            val rows = mutableListOf<AppsRow>()
            if (canAsk) {
                rows += AppsRow.Access
            }
            state.apps.mapTo(rows) { AppsRow.App(it, state.hasUsageAccess) }
            adapter.submitList(rows)
            val count = getQuantityString(
                R.plurals.lf_apps_count, state.apps.size, state.apps.size
            )
            val total = state.apps.sumOf { it.entry.sizeBytes }.asFileSize()
                .formatHumanReadable(this)
            header.setSubtitle(
                getString(
                    if (state.hasUsageAccess) R.string.lf_apps_total else R.string.lf_apps_total_apk,
                    count, total
                )
            )
        }
    }

    // Coming back from Settings may have granted the access or removed an app.
    override fun onResume() {
        super.onResume()

        // Measuring every app takes a moment; the card asking for access must not wait for it.
        if (viewModel.state.value?.hasUsageAccess == false && InstalledApps.hasUsageAccess(this)) {
            adapter.submitList(emptyList())
            loading.isVisible = true
        }
        viewModel.refresh()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.lf_apps, menu)
        bindViewItem(menu.findItem(R.id.action_apps_view))
        toolbar.post { ToolbarBubbles.apply(toolbar, true) }
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId != R.id.action_apps_view) {
            return super.onOptionsItemSelected(item)
        }
        isGrid = !isGrid
        applyViewType()
        bindViewItem(item)
        return true
    }

    /** The button shows the view it switches to. */
    private fun bindViewItem(item: MenuItem) {
        val grid = isGrid
        item.setIcon(if (grid) R.drawable.lf_apps_list_24dp else R.drawable.lf_apps_grid_24dp)
        item.setTitle(if (grid) R.string.lf_apps_view_list else R.string.lf_apps_view_grid)
    }

    private fun applyViewType() {
        val grid = isGrid
        // Dividers belong to the rows only.
        list.removeItemDecoration(dividers)
        if (!grid) {
            list.addItemDecoration(dividers)
        }
        adapter.isGrid = grid
        fitToWidth()
    }

    /** A centred column of rows, or as many grid cells as fit across the whole width. */
    private fun fitToWidth() {
        val grid = isGrid
        val side = if (grid) {
            resources.getDimensionPixelSize(R.dimen.lf_app_grid_side)
        } else {
            CategoryGridMath.sideInset(
                list.width, resources.getDimensionPixelSize(R.dimen.category_list_max_width)
            )
        }
        list.updatePadding(left = side, right = side)
        val titleSide = if (grid) 0 else side
        titleBlock.updatePadding(left = titleSide, right = titleSide)
        val scale = resources.configuration.fontScale.coerceIn(1f, MAX_CELL_SCALE)
        val cellWidth = resources.getDimensionPixelSize(R.dimen.lf_app_grid_cell_width) * scale
        layoutManager.spanCount = if (grid && list.width > 0) {
            ((list.width - 2 * side) / cellWidth).toInt().coerceAtLeast(2)
        } else {
            1
        }
    }

    private fun openAppInfo(packageName: String) {
        startActivitySafe(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null)
            )
        )
    }

    private fun openUsageAccess() {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        // With our package Android opens our own switch; not every device accepts that.
        try {
            startActivity(Intent(intent).setData(Uri.fromParts("package", packageName, null)))
        } catch (e: ActivityNotFoundException) {
            startActivitySafe(intent)
        }
    }

    companion object {
        private const val MAX_CELL_SCALE = 1.6f

        fun start(context: Context) {
            context.startActivity(Intent(context, AppsActivity::class.java))
        }
    }
}
