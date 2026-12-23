/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Environment
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.filelist.FileItemSet
import me.zhanghai.android.files.filelist.FileListFragment
import me.zhanghai.android.files.filelist.fileItemSetOf
import me.zhanghai.android.files.filelist.name
import me.zhanghai.android.files.home.FileCategory
import me.zhanghai.android.files.ui.ListEnterMotion
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.putArgs

/**
 * The Files screen listing what was changed or visited last instead of a folder, so that files are
 * selected and handled in the same way.
 */
class RecentsFragment : FileListFragment() {
    private val recents: RecentsFileListLiveData
        get() = viewModel.recents!!

    override fun onAttach(context: Context) {
        // Also for a screen restored from before it listed files this way.
        if (arguments == null) {
            val category = FileCategory(null, context.getString(R.string.shell_tab_recents), true)
            putArgs(FileListFragment.Args(Intent(), category))
        }
        super.onAttach(context)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)

        adapter.createComparator = { recents.createComparator(it) }
        val view = requireView()
        val header = RecentsHeader(
            layoutInflater,
            view.findViewById(R.id.titleBlock),
            view.findViewById(R.id.appBarLayout),
            onMode = { mode -> switchMode(mode) },
            onSource = { source -> switchList { recents.setSource(source) } }
        )
        recents.state.observe(viewLifecycleOwner) { header.bind(it) }
        viewModel.selectedFilesLiveData.observe(viewLifecycleOwner) {
            recents.isHeld = it.isNotEmpty()
        }
        viewModel.fileListLiveData.observe(viewLifecycleOwner) {
            if (it.value != null) {
                deselectUnlisted()
            }
        }
    }

    override fun onResume() {
        // The Files screen, which the app starts with, asks for access.
        viewModel.isStorageAccessRequested = true
        viewModel.isNotificationPermissionRequested = true
        super.onResume()
    }

    /** The new list comes in from the side its segment is on. */
    private fun switchMode(mode: RecentsMode) {
        val current = recents.state.value?.mode ?: mode
        if (mode != current) {
            ListEnterMotion.setPending(
                requireView().findViewById(R.id.recyclerView),
                if (mode > current) ListEnterMotion.FORWARD else ListEnterMotion.BACK
            )
        }
        switchList { recents.setMode(mode) }
    }

    /** The new list swaps in at once, from its top, and with nothing selected out of sight. */
    private fun switchList(change: () -> Unit) {
        viewModel.clearSelectedFiles()
        adapter.clear()
        change()
        // Lets the rows on screen be used again right away instead of inflating new ones.
        adapter.notifyDataSetChanged()
        requireView().findViewById<RecyclerView>(R.id.recyclerView).scrollToPosition(0)
    }

    private fun deselectUnlisted() {
        val selected = viewModel.selectedFiles
        if (selected.isEmpty()) {
            return
        }
        val listed = adapter.list.mapTo(mutableSetOf()) { it.path }
        val unlisted = selected.filterTo(fileItemSetOf()) { it.path !in listed }
        if (unlisted.isNotEmpty()) {
            viewModel.selectFiles(unlisted, false)
        }
    }

    override fun openOtherSearch(): Boolean {
        TabSearch.open(this)
        return true
    }

    /** Deleting from a history could be taken for only clearing an entry of it. */
    override fun getDeleteNote(files: FileItemSet): String? {
        val folders = files.filter { it.attributesNoFollowLinks.isDirectory }
        if (folders.isEmpty()) {
            return null
        }
        val folder = folders.singleOrNull()
            ?: return getQuantityString(
                R.plurals.lf_recents_delete_note_multiple, folders.size, folders.size
            )
        @Suppress("DEPRECATION")
        val location = RecentPaths.parentLabel(
            folder.path.toString(), Environment.getExternalStorageDirectory().path,
            getString(R.string.shell_internal_storage)
        )
        return getString(R.string.lf_recents_delete_note, folder.name, location)
    }

    override fun renameFile(file: FileItem, newName: String) {
        if (file.attributesNoFollowLinks.isDirectory) {
            VisitedFolders.addRenamed(file.path, newName)
        }
        super.renameFile(file, newName)
    }
}
