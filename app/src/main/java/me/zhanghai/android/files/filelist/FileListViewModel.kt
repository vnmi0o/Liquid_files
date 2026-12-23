/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.os.Parcelable
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.map
import java8.nio.file.Path
import me.zhanghai.android.files.adaptive.RecentsFileListLiveData
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.filelist.FileSortOptions.By
import me.zhanghai.android.files.filelist.FileSortOptions.Order
import me.zhanghai.android.files.home.CategoryFileListLiveData
import me.zhanghai.android.files.home.FileCategory
import me.zhanghai.android.files.provider.archive.archiveRefresh
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.util.CloseableLiveData
import me.zhanghai.android.files.util.Stateful
import me.zhanghai.android.files.util.valueCompat
import java.io.Closeable

// TODO: Use SavedStateHandle to save state.
class FileListViewModel(
    /** Listed instead of a folder; the current path then only stands in for one. */
    val category: FileCategory? = null
) : ViewModel() {
    private val trailLiveData = TrailLiveData()
    val hasTrail: Boolean
        get() = trailLiveData.value != null
    val pendingState: Parcelable?
        get() = trailLiveData.valueCompat.pendingState

    fun navigateTo(lastState: Parcelable, path: Path) {
        trailLiveData.navigateTo(lastState, path)
        // Back from an archive opened in the file view, that view is still wanted.
        if (!path.isArchivePath) {
            isFileView = false
        }
    }

    fun resetTo(path: Path) {
        trailLiveData.resetTo(path)
        isFileView = false
    }

    fun navigateUp(): Boolean {
        val isNavigated = trailLiveData.navigateUp()
        val path = trailLiveData.valueCompat.currentPath
        if (path != fileViewPathLiveData.value && !path.isArchivePath) {
            isFileView = false
        }
        return isNavigated
    }

    /** The folder whose files are all listed without its subfolders; see [FileViewLiveData]. */
    val fileViewPathLiveData = MutableLiveData<Path?>(null)
    var isFileView: Boolean
        get() = category == null &&
            fileViewPathLiveData.value.let { it != null && it == currentPath }
        set(value) {
            val path = if (value) currentPath else null
            if (fileViewPathLiveData.value != path) {
                fileViewPathLiveData.value = path
            }
        }

    val currentPathLiveData = trailLiveData.map { it.currentPath }
    val currentPath: Path
        get() = currentPathLiveData.valueCompat

    /** Where [navigateUp] goes. */
    val parentPath: Path?
        get() = trailLiveData.valueCompat.let { it.trail.getOrNull(it.currentIndex - 1) }

    /** The folder last left upwards, which the trail still holds. */
    val forwardPath: Path?
        get() = trailLiveData.valueCompat.let { it.trail.getOrNull(it.currentIndex + 1) }

    private val _searchStateLiveData = MutableLiveData(SearchState(false, ""))
    val searchStateLiveData: LiveData<SearchState> = _searchStateLiveData
    val searchState: SearchState
        get() = _searchStateLiveData.valueCompat

    fun search(query: String) {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) {
            // The search page empties with its field.
            if (category?.isSearch == true) {
                stopSearching()
            }
            return
        }
        val movedFolders = if (isChoosingDestination) {
            pasteState.files.filter { it.attributes.isDirectory }.map { it.path }
        } else {
            null
        }
        // A destination is looked for everywhere.
        val searchState = SearchState(
            true, trimmedQuery, movedFolders, isSearchFolderOnly && movedFolders == null
        )
        if (_searchStateLiveData.valueCompat == searchState) {
            return
        }
        _searchStateLiveData.value = searchState
    }

    /** Whether searches of this screen stay inside the current folder. */
    var isSearchFolderOnly = false
        set(value) {
            field = value
            if (searchState.isSearching) {
                search(searchState.query)
            }
        }

    fun stopSearching() {
        val searchState = _searchStateLiveData.valueCompat
        if (!searchState.isSearching) {
            return
        }
        _searchStateLiveData.value = SearchState(false, "")
    }

    /** The list of the Recents screen; null on the others. */
    val recents: RecentsFileListLiveData? =
        if (category?.isRecents == true) RecentsFileListLiveData() else null

    private val _fileListLiveData =
        FileListSwitchMapLiveData(
            currentPathLiveData, _searchStateLiveData, fileViewPathLiveData, category, recents
        ) { sortOptions }
    val fileListLiveData: LiveData<Stateful<List<FileItem>>>
        get() = _fileListLiveData
    val fileListStateful: Stateful<List<FileItem>>
        get() = _fileListLiveData.valueCompat

    fun reload() {
        val path = currentPath
        if (path.isArchivePath) {
            path.archiveRefresh()
        }
        _fileListLiveData.reload()
    }

    fun onShowHiddenFilesChanged() {
        _fileListLiveData.onShowHiddenFilesChanged()
    }

    val searchViewExpandedLiveData = MutableLiveData(false)
    var isSearchViewExpanded: Boolean
        get() = searchViewExpandedLiveData.valueCompat
        set(value) {
            if (searchViewExpandedLiveData.valueCompat == value) {
                return
            }
            searchViewExpandedLiveData.value = value
        }

    private val _searchViewQueryLiveData = MutableLiveData("")
    var searchViewQuery: String
        get() = _searchViewQueryLiveData.valueCompat
        set(value) {
            if (_searchViewQueryLiveData.valueCompat == value) {
                return
            }
            _searchViewQueryLiveData.value = value
        }

    /** What was typed to find files is no use for finding a folder, and the other way around. */
    var isSearchViewQueryForDestination = false

    val breadcrumbLiveData: LiveData<BreadcrumbData> = BreadcrumbLiveData(trailLiveData)
    val canNavigateUpBreadcrumb: Boolean
        get() = category == null && breadcrumbLiveData.valueCompat.selectedIndex > 0

    private val settingsPathLiveData: LiveData<Path> =
        if (category != null) {
            MutableLiveData(category.prepareSettingsPath())
        } else {
            currentPathLiveData
        }

    private val _viewTypeLiveData = FileViewTypeLiveData(settingsPathLiveData)
    val viewTypeLiveData: LiveData<FileViewType> = _viewTypeLiveData
    var viewType: FileViewType
        get() = _viewTypeLiveData.valueCompat
        set(value) {
            _viewTypeLiveData.putValue(value)
        }

    private val _sortOptionsLiveData = FileSortOptionsLiveData(settingsPathLiveData)
    val sortOptionsLiveData: LiveData<FileSortOptions> = _sortOptionsLiveData
    val sortOptions: FileSortOptions
        get() = _sortOptionsLiveData.valueCompat

    fun setSortBy(by: By) = _sortOptionsLiveData.putBy(by)

    fun setSort(by: By, order: Order) = _sortOptionsLiveData.putByAndOrder(by, order)

    fun setSortOrder(order: Order) = _sortOptionsLiveData.putOrder(order)

    fun setSortDirectoriesFirst(isDirectoriesFirst: Boolean) =
        _sortOptionsLiveData.putIsDirectoriesFirst(isDirectoriesFirst)

    private val _viewSortPathSpecificLiveData =
        FileViewSortPathSpecificLiveData(settingsPathLiveData)
    val viewSortPathSpecificLiveData: LiveData<Boolean>
        get() = _viewSortPathSpecificLiveData
    var isViewSortPathSpecific: Boolean
        get() = _viewSortPathSpecificLiveData.valueCompat
        set(value) {
            _viewSortPathSpecificLiveData.putValue(value)
        }

    private val _pickOptionsLiveData = MutableLiveData<PickOptions?>()
    val pickOptionsLiveData: LiveData<PickOptions?>
        get() = _pickOptionsLiveData
    var pickOptions: PickOptions?
        get() = _pickOptionsLiveData.value
        set(value) {
            _pickOptionsLiveData.value = value
        }

    var isCreateFileNameEditInitialized: Boolean = false

    private val _selectedFilesLiveData = MutableLiveData(fileItemSetOf())
    val selectedFilesLiveData: LiveData<FileItemSet>
        get() = _selectedFilesLiveData
    val selectedFiles: FileItemSet
        get() = _selectedFilesLiveData.valueCompat

    fun selectFile(file: FileItem, selected: Boolean) {
        selectFiles(fileItemSetOf(file), selected)
    }

    fun selectFiles(files: FileItemSet, selected: Boolean) {
        val selectedFiles = _selectedFilesLiveData.valueCompat
        if (selectedFiles === files) {
            if (!selected && selectedFiles.isNotEmpty()) {
                selectedFiles.clear()
                _selectedFilesLiveData.value = selectedFiles
            }
            return
        }
        var changed = false
        for (file in files) {
            changed = changed or if (selected) {
                selectedFiles.add(file)
            } else {
                selectedFiles.remove(file)
            }
        }
        if (changed) {
            _selectedFilesLiveData.value = selectedFiles
        }
    }

    fun replaceSelectedFiles(files: FileItemSet) {
        val selectedFiles = _selectedFilesLiveData.valueCompat
        if (selectedFiles == files) {
            return
        }
        selectedFiles.clear()
        selectedFiles.addAll(files)
        _selectedFilesLiveData.value = selectedFiles
    }

    fun clearSelectedFiles() {
        val selectedFiles = _selectedFilesLiveData.valueCompat
        if (selectedFiles.isEmpty()) {
            return
        }
        selectedFiles.clear()
        _selectedFilesLiveData.value = selectedFiles
    }

    val pasteStateLiveData: LiveData<PasteState> = _pasteStateLiveData
    val pasteState: PasteState
        get() = _pasteStateLiveData.valueCompat

    /** Files wait to be pasted, so a search is for the folder to paste them into. */
    val isChoosingDestination: Boolean
        get() = (category == null || category.isSearch) && pickOptions == null &&
            pasteState.files.isNotEmpty()

    fun addToPasteState(copy: Boolean, files: FileItemSet) {
        val pasteState = _pasteStateLiveData.valueCompat
        var changed = false
        if (pasteState.copy != copy) {
            changed = pasteState.files.isNotEmpty()
            pasteState.files.clear()
            pasteState.copy = copy
        }
        changed = changed or pasteState.files.addAll(files)
        if (changed) {
            _pasteStateLiveData.value = pasteState
        }
    }

    fun clearPasteState() {
        val pasteState = _pasteStateLiveData.valueCompat
        if (pasteState.files.isEmpty()) {
            return
        }
        pasteState.files.clear()
        _pasteStateLiveData.value = pasteState
    }

    private val _isRequestingStorageAccessLiveData = MutableLiveData(false)
    var isStorageAccessRequested: Boolean
        get() = _isRequestingStorageAccessLiveData.valueCompat
        set(value) {
            _isRequestingStorageAccessLiveData.value = value
        }

    private val _isRequestingNotificationPermissionLiveData = MutableLiveData(false)
    var isNotificationPermissionRequested: Boolean
        get() = _isRequestingNotificationPermissionLiveData.valueCompat
        set(value) {
            _isRequestingNotificationPermissionLiveData.value = value
        }

    override fun onCleared() {
        _fileListLiveData.close()
        recents?.close()
    }

    companion object {
        private val _pasteStateLiveData = MutableLiveData(PasteState())
    }

    private class FileListSwitchMapLiveData(
        private val pathLiveData: LiveData<Path>,
        private val searchStateLiveData: LiveData<SearchState>,
        private val fileViewPathLiveData: LiveData<Path?>,
        private val category: FileCategory?,
        private val recents: RecentsFileListLiveData?,
        private val sortOptions: () -> FileSortOptions
    ) : MediatorLiveData<Stateful<List<FileItem>>>(), Closeable {
        private var liveData: CloseableLiveData<Stateful<List<FileItem>>>? = null

        init {
            addSource(pathLiveData) { updateSource() }
            addSource(searchStateLiveData) { updateSource() }
            addSource(fileViewPathLiveData) {
                val isFileView = it != null && it == pathLiveData.valueCompat
                val isSearching = searchStateLiveData.valueCompat.isSearching
                if (!isSearching && isFileView != liveData is FileViewLiveData) {
                    updateSource()
                }
            }
        }

        private fun updateSource() {
            if (recents != null) {
                if (liveData == null) {
                    liveData = recents
                    addSource(recents) { value = it }
                }
                return
            }
            if (category != null && !category.isSearch) {
                updateCategorySource(category)
                return
            }
            liveData?.let {
                removeSource(it)
                it.close()
            }
            val path = pathLiveData.valueCompat
            val searchState = searchStateLiveData.valueCompat
            val liveData = if (searchState.isSearching) {
                SearchFileListLiveData(
                    path, searchState.query, searchState.movedFolders, searchState.folderOnly
                )
            } else if (category != null) {
                EmptyFileListLiveData()
            } else if (path == fileViewPathLiveData.value) {
                FileViewLiveData(path, sortOptions)
            } else {
                FileListLiveData(path)
            }
            this.liveData = liveData
            addSource(liveData) { value = it }
        }

        private fun updateCategorySource(category: FileCategory) {
            val query = searchStateLiveData.valueCompat.query
            // Kept for as long as the screen: a search only filters what is loaded.
            (liveData as? CategoryFileListLiveData)?.let {
                it.query = query
                return
            }
            val liveData = CategoryFileListLiveData(category).also { it.query = query }
            this.liveData = liveData
            addSource(liveData) { value = it }
        }

        fun reload() {
            when (val liveData = liveData) {
                is FileListLiveData -> liveData.loadValue()
                is SearchFileListLiveData -> liveData.loadValue()
                is FileViewLiveData -> liveData.loadValue()
                is CategoryFileListLiveData -> liveData.loadValue()
                is RecentsFileListLiveData -> liveData.loadValue()
                is EmptyFileListLiveData -> liveData.loadValue()
            }
        }

        fun onShowHiddenFilesChanged() {
            (liveData as? FileViewLiveData)?.onShowHiddenFilesChanged()
        }

        override fun close() {
            liveData?.let {
                removeSource(it)
                it.close()
                this.liveData = null
            }
        }
    }
}
