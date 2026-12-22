/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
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
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.startActivitySafe

/** The installed apps, biggest first. Tap opens Android's own page for the app. */
class AppsActivity : AppActivity() {
    private val viewModel: AppsViewModel by viewModels()

    private lateinit var adapter: AppsAdapter
    private lateinit var loading: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.lf_apps_activity)
        val toolbar = findViewById<Toolbar>(R.id.toolbar)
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
        val list = findViewById<RecyclerView>(R.id.lfAppsList)
        GlassScreen.attach(
            toolbar, appBar, content, list,
            MaterialColors.getColor(content, com.google.android.material.R.attr.colorSurface)
        )
        adapter = AppsAdapter(
            this, { openAppInfo(it) }, { openUsageAccess() }, { openAppInfo(packageName) }
        )
        list.layoutManager = LinearLayoutManager(this)
        list.addItemDecoration(CategoryDividerDecoration(this))
        list.adapter = adapter
        val titleBlock = findViewById<View>(R.id.titleBlock)
        list.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) {
                // Padding cannot change in the middle of a layout pass.
                list.post { fitToWidth(list, titleBlock) }
            }
        }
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

    private fun fitToWidth(list: RecyclerView, titleBlock: View) {
        val side = CategoryGridMath.sideInset(
            list.width, resources.getDimensionPixelSize(R.dimen.category_list_max_width)
        )
        list.updatePadding(left = side, right = side)
        titleBlock.updatePadding(left = side, right = side)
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
        fun start(context: Context) {
            context.startActivity(Intent(context, AppsActivity::class.java))
        }
    }
}
