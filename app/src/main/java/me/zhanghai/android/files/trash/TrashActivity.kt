/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.trash

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.color.MaterialColors
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.home.CategoryDividerDecoration
import me.zhanghai.android.files.home.CategoryGridMath
import me.zhanghai.android.files.storage.StorageVolumeListLiveData
import me.zhanghai.android.files.ui.BounceOverscroll
import me.zhanghai.android.files.ui.CoordinatorScrollingFrameLayout
import me.zhanghai.android.files.ui.GlassMenu
import me.zhanghai.android.files.ui.GlassScreen
import me.zhanghai.android.files.ui.GlassToolbarMenu
import me.zhanghai.android.files.ui.LargeTitleHeader
import me.zhanghai.android.files.ui.ToolbarBubbles
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.valueCompat

/**
 * Everything in the Trash of the mounted volumes, newest first. A tap offers what can be done, and
 * a long press starts selecting, to restore or delete several at once.
 */
class TrashActivity : AppActivity() {
    private val viewModel: TrashViewModel by viewModels()

    private lateinit var toolbar: Toolbar
    private lateinit var header: LargeTitleHeader
    private lateinit var emptyText: TextView
    private val adapter = TrashAdapter(
        { view, entry -> if (isSelecting) toggle(entry) else showEntryMenu(view, entry) },
        { entry -> toggle(entry) }
    )
    private lateinit var clearSelectionOnBack: OnBackPressedCallback

    private val selection: Set<String>
        get() = viewModel.selection.value.orEmpty()

    private val isSelecting: Boolean
        get() = selection.isNotEmpty()

    private val selectedEntries: List<TrashEntry>
        get() = viewModel.entries.value.orEmpty().filter { it.key in selection }

    private val isBusy: Boolean
        get() = TrashManager.running.valueCompat > 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.trash_activity)
        toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        GlassToolbarMenu.install(toolbar)
        val appBar = findViewById<AppBarLayout>(R.id.appBarLayout)
        val titleBlock = findViewById<View>(R.id.titleBlock)
        header = LargeTitleHeader(
            appBar, findViewById(R.id.toolbarFrame), titleBlock, findViewById(R.id.largeTitle),
            findViewById(R.id.largeSubtitle), findViewById(R.id.breadcrumbPlaceholder)
        )
        header.setTitle(getString(R.string.lf_trash_title))
        val content = findViewById<CoordinatorScrollingFrameLayout>(R.id.trashContent)
        val list = findViewById<RecyclerView>(R.id.trashList)
        GlassScreen.attach(
            toolbar, appBar, content, list,
            MaterialColors.getColor(content, com.google.android.material.R.attr.colorSurface)
        )
        emptyText = findViewById(R.id.trashEmpty)
        list.layoutManager = LinearLayoutManager(this)
        list.addItemDecoration(CategoryDividerDecoration(this))
        list.adapter = adapter
        list.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) {
                // Padding cannot change in the middle of a layout pass.
                list.post {
                    val side = CategoryGridMath.sideInset(
                        list.width, resources.getDimensionPixelSize(R.dimen.category_list_max_width)
                    )
                    list.updatePadding(left = side, right = side)
                    titleBlock.updatePadding(left = side, right = side)
                }
            }
        }
        BounceOverscroll.attach(list, followers = listOf(emptyText))
        // The content hangs below the screen by the height of the title while that is showing.
        appBar.addOnOffsetChangedListener { _, offset ->
            content.updatePadding(bottom = appBar.totalScrollRange + offset)
        }

        clearSelectionOnBack = onBackPressedDispatcher.addCallback(this, false) {
            clearSelection()
        }
        viewModel.selection.observe(this) {
            adapter.selection = it
            clearSelectionOnBack.isEnabled = it.isNotEmpty()
            supportActionBar?.setHomeAsUpIndicator(
                if (it.isNotEmpty()) R.drawable.close_icon_control_normal_24dp else 0
            )
            updateState()
        }
        viewModel.entries.observe(this) {
            adapter.submitList(it)
            updateState()
        }
        TrashManager.running.observe(this) { updateState() }
        TrashManager.setting.observe(this) { updateState() }
        TrashManager.changes.observe(this) { viewModel.load() }
        StorageVolumeListLiveData.observe(this) { viewModel.load() }
    }

    override fun onStart() {
        super.onStart()

        viewModel.load()
    }

    private fun updateState() {
        val entries = viewModel.entries.value
        invalidateOptionsMenu()
        emptyText.isVisible = entries != null && entries.isEmpty()
        emptyText.setText(
            if (TrashManager.isEnabled) R.string.lf_trash_empty else R.string.lf_trash_empty_off
        )
        header.setTitle(
            if (isSelecting) {
                getString(R.string.lf_selected_count, selection.size)
            } else {
                getString(R.string.lf_trash_title)
            }
        )
        header.setSubtitle(
            when {
                isBusy -> getString(R.string.lf_trash_working)
                entries.isNullOrEmpty() -> null
                else ->
                    getQuantityString(R.plurals.lf_trash_count_format, entries.size, entries.size)
            }
        )
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.trash, menu)
        // The action menu view only exists once there is a menu.
        toolbar.post { ToolbarBubbles.apply(toolbar, true) }
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        val canAct = !isBusy && !viewModel.entries.value.isNullOrEmpty()
        val selecting = isSelecting
        for (id in listOf(R.id.trash_select, R.id.trash_restore_all, R.id.trash_empty)) {
            menu.findItem(id).apply {
                isVisible = !selecting
                isEnabled = canAct
            }
        }
        for (id in listOf(
            R.id.trash_restore_selected, R.id.trash_delete_selected, R.id.trash_select_all
        )) {
            menu.findItem(id).apply {
                isVisible = selecting
                isEnabled = canAct
            }
        }
        toolbar.post { ToolbarBubbles.apply(toolbar, true) }
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val entries = viewModel.entries.value.orEmpty()
        return when (item.itemId) {
            android.R.id.home -> {
                if (isSelecting) clearSelection() else finish()
                true
            }
            R.id.trash_select -> {
                // Nothing is picked yet, so start with the first; a tap adds or removes.
                entries.firstOrNull()?.let { toggle(it) }
                true
            }
            R.id.trash_select_all -> {
                viewModel.selection.value = entries.mapTo(HashSet()) { it.key }
                true
            }
            R.id.trash_restore_selected -> {
                restore(selectedEntries)
                clearSelection()
                true
            }
            R.id.trash_delete_selected -> {
                confirmDelete(selectedEntries)
                true
            }
            R.id.trash_restore_all -> {
                restore(entries)
                true
            }
            R.id.trash_empty -> {
                confirmDelete(entries)
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun showEntryMenu(anchor: View, entry: TrashEntry) {
        if (isBusy) {
            return
        }
        val menu = PopupMenu(this, anchor).menu
        menu.add(Menu.NONE, R.id.trash_restore, 0, R.string.lf_trash_restore)
        menu.add(Menu.NONE, R.id.trash_select, 1, R.string.select)
        menu.add(Menu.NONE, R.id.trash_delete, 2, R.string.lf_trash_delete_permanently)
        GlassMenu.show(anchor, menu) {
            when (it.itemId) {
                R.id.trash_restore -> restore(listOf(entry))
                R.id.trash_select -> toggle(entry)
                R.id.trash_delete -> confirmDelete(listOf(entry))
            }
        }
    }

    private fun toggle(entry: TrashEntry) {
        if (isBusy) {
            return
        }
        val key = entry.key
        viewModel.selection.value = if (key in selection) selection - key else selection + key
    }

    private fun clearSelection() {
        viewModel.selection.value = emptySet()
    }

    private fun restore(entries: List<TrashEntry>) {
        if (!isBusy && entries.isNotEmpty()) {
            TrashManager.restore(entries)
        }
    }

    private fun confirmDelete(entries: List<TrashEntry>) {
        if (!isBusy && entries.isNotEmpty() && !supportFragmentManager.isStateSaved) {
            viewModel.entriesToDelete = entries
            ConfirmDeleteTrashDialogFragment.show(supportFragmentManager)
        }
    }
}
