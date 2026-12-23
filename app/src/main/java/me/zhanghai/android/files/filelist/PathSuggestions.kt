/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.app.Dialog
import android.os.Environment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.folderstyle.FolderStyles
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.valueCompat
import java.io.File

/**
 * Folder suggestions under the Go to field: the current folder's subfolders at first, then the
 * folders matching what is typed, by name anywhere in internal storage or by path.
 */
internal class PathSuggestions(
    private val scope: CoroutineScope,
    root: View,
    nameEdit: EditText,
    private val initialText: String?,
    private val currentFolder: String?,
    onPick: (String) -> Unit
) {
    @Suppress("DEPRECATION")
    private val storageRoot = Environment.getExternalStorageDirectory().path
    private val showHidden = Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat

    private val list: RecyclerView = root.findViewById(R.id.pathSuggestions)
    private val empty: TextView = root.findViewById(R.id.pathSuggestionsEmpty)
    private val adapter = SuggestionsAdapter(storageRoot, onPick)

    private val query = MutableStateFlow(nameEdit.text.toString().trim())
    private val folders = MutableStateFlow<List<String>>(emptyList())
    private val isSearching = MutableStateFlow(true)

    init {
        list.layoutManager = LinearLayoutManager(list.context)
        list.adapter = adapter
        nameEdit.doAfterTextChanged { query.value = it.toString().trim() }
        // Walking the whole storage only starts once a name is being typed.
        scope.launch(Dispatchers.IO) {
            query.first { isName(it) }
            FolderSearch.walk(storageRoot, showHidden, ::childFolders, { isActive }) {
                folders.value = it
            }
            isSearching.value = false
        }
        scope.launch {
            combine(query, folders, isSearching) { query, folders, isSearching ->
                Triple(query, folders, isSearching)
            }.collectLatest { (query, folders, isSearching) ->
                val result = withContext(Dispatchers.IO) { find(query, folders) }
                adapter.submitList(result) {
                    // Keeps the best match in view as the results change.
                    list.scrollToPosition(0)
                }
                empty.isVisible = result.isEmpty() && query.isNotEmpty() && query != initialText
                empty.setText(
                    if (isSearching && isName(query)) {
                        R.string.lf_go_to_searching
                    } else {
                        R.string.lf_go_to_no_matches
                    }
                )
            }
        }
    }

    /** The folder a typed name stands for, or null when [text] is a path or matches nothing. */
    fun resolve(text: String): String? =
        if (isName(text)) {
            FolderSearch.match(folders.value, storageRoot, text, 1).firstOrNull()
        } else {
            null
        }

    private fun isName(text: String): Boolean =
        text.isNotEmpty() && text != initialText && !text.startsWith('/') && "://" !in text

    private fun find(text: String, folders: List<String>): List<String> =
        when {
            text.isEmpty() || text == initialText ->
                currentFolder?.let { children(it, "") }.orEmpty()
            text.startsWith('/') -> {
                val (parent, prefix) = FolderSearch.splitPath(text)
                children(parent, prefix)
            }
            isName(text) -> FolderSearch.match(folders, storageRoot, text, LIMIT)
            else -> emptyList()
        }

    private fun children(parent: String, prefix: String): List<String> =
        FolderSearch.matchChildren(
            childFolders(parent).filter { FolderSearch.isSuggestible(it, showHidden) },
            prefix, LIMIT
        )

    private fun childFolders(path: String): List<String> =
        File(path).listFiles()?.filter { it.isDirectory }?.map { it.path }.orEmpty()

    companion object {
        private const val LIMIT = 50

        fun resizeWithKeyboard(dialog: Dialog) {
            @Suppress("DEPRECATION")
            dialog.window?.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
        }
    }
}

private class SuggestionsAdapter(
    private val storageRoot: String,
    private val onPick: (String) -> Unit
) : ListAdapter<String, SuggestionsAdapter.Holder>(PathDiff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(
            LayoutInflater.from(parent.context)
                .inflate(R.layout.lf_path_suggestion_item, parent, false)
        )

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val path = getItem(position)
        val label = holder.itemView.context.getString(R.string.shell_internal_storage)
        val parent = path.substringBeforeLast('/').ifEmpty { "/" }
        FolderStyles.applyGlyph(holder.icon, path)
        holder.name.text = path.substringAfterLast('/')
        holder.location.text = when {
            parent == storageRoot -> label
            parent.startsWith("$storageRoot/") -> label + parent.removePrefix(storageRoot)
            else -> parent
        }
        holder.itemView.setOnClickListener { onPick(path) }
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.pathSuggestionIcon)
        val name: TextView = view.findViewById(R.id.pathSuggestionName)
        val location: TextView = view.findViewById(R.id.pathSuggestionLocation)
    }

    private object PathDiff : DiffUtil.ItemCallback<String>() {
        override fun areItemsTheSame(old: String, new: String): Boolean = old == new

        override fun areContentsTheSame(old: String, new: String): Boolean = true
    }
}
