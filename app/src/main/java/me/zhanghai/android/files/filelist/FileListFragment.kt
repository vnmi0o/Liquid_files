/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.core.view.updatePaddingRelative
import androidx.fragment.app.Fragment
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.leinardi.android.speeddial.SpeedDialView
import java.io.IOException
import java8.nio.file.Files
import java8.nio.file.Path
import java8.nio.file.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.adaptive.TouchedFiles
import me.zhanghai.android.files.folderstyle.FolderColorDialogFragment
import me.zhanghai.android.files.folderstyle.FolderStyles
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.ScrollEdgeBlur
import me.zhanghai.android.files.adaptive.FavoriteFolders
import me.zhanghai.android.files.adaptive.ShellActivity
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.app.clipboardManager
import me.zhanghai.android.files.compat.checkSelfPermissionCompat
import me.zhanghai.android.files.compat.setGroupDividerEnabledCompat
import me.zhanghai.android.files.databinding.FileListFragmentAppBarIncludeBinding
import me.zhanghai.android.files.databinding.FileListFragmentBinding
import me.zhanghai.android.files.databinding.FileListFragmentBottomBarIncludeBinding
import me.zhanghai.android.files.databinding.FileListFragmentContentIncludeBinding
import me.zhanghai.android.files.databinding.FileListFragmentIncludeBinding
import me.zhanghai.android.files.databinding.FileListFragmentSpeedDialIncludeBinding
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.asMimeTypeOrNull
import me.zhanghai.android.files.file.extension
import me.zhanghai.android.files.file.fileProviderUri
import me.zhanghai.android.files.file.isApk
import me.zhanghai.android.files.file.isImage
import me.zhanghai.android.files.filejob.FileJobService
import me.zhanghai.android.files.filelist.FileSortOptions.By
import me.zhanghai.android.files.filelist.FileSortOptions.Order
import me.zhanghai.android.files.fileproperties.LfPropertiesDialogFragment
import me.zhanghai.android.files.fileproperties.FolderProperties
import me.zhanghai.android.files.editcopy.ImageConvertDialogFragment
import me.zhanghai.android.files.editcopy.PdfPasswordDialogFragment
import me.zhanghai.android.files.filetools.FileTools
import me.zhanghai.android.files.home.CategoryMenu
import me.zhanghai.android.files.home.CategoryMonths
import me.zhanghai.android.files.home.CategoryFilesActivity
import me.zhanghai.android.files.home.FileCategory
import me.zhanghai.android.files.home.HiddenPaths
import me.zhanghai.android.files.navigation.BookmarkDirectories
import me.zhanghai.android.files.navigation.BookmarkDirectory
import me.zhanghai.android.files.navigation.NavigationFragment
import me.zhanghai.android.files.navigation.NavigationRootMapLiveData
import me.zhanghai.android.files.filelist.FileItemMenu.items
import me.zhanghai.android.files.preview.PreviewDialogFragment
import me.zhanghai.android.files.preview.PreviewPolicy
import me.zhanghai.android.files.preview.TapAction
import me.zhanghai.android.files.preview.PreviewPane
import me.zhanghai.android.files.preview.PreviewPaneViewModel
import me.zhanghai.android.files.provider.archive.createArchiveRootPath
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.selection.DragSelect
import me.zhanghai.android.files.selection.OutermostItems
import me.zhanghai.android.files.selection.PasteBubble
import me.zhanghai.android.files.settings.SettingLiveData
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.shortcut.FileShortcuts
import me.zhanghai.android.files.terminal.Terminal
import me.zhanghai.android.files.trash.TrashManager
import me.zhanghai.android.files.ui.CoordinatorAppBarLayout
import me.zhanghai.android.files.ui.FixQueryChangeSearchView
import me.zhanghai.android.files.ui.GlassFab
import me.zhanghai.android.files.ui.GlassMenu
import me.zhanghai.android.files.ui.GlassToolbarMenu
import me.zhanghai.android.files.ui.OverlayToolbarActionMode
import me.zhanghai.android.files.ui.PersistentBarLayout
import me.zhanghai.android.files.ui.PersistentBarLayoutToolbarActionMode
import me.zhanghai.android.files.ui.ScrollingViewOnApplyWindowInsetsListener
import me.zhanghai.android.files.ui.SpeedDialViewOnBackPressedCallback
import me.zhanghai.android.files.ui.ThemedFastScroller
import me.zhanghai.android.files.ui.ToolbarActionMode
import me.zhanghai.android.files.util.DebouncedRunnable
import me.zhanghai.android.files.util.Failure
import me.zhanghai.android.files.util.Loading
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.Stateful
import me.zhanghai.android.files.util.Success
import me.zhanghai.android.files.util.addOnBackPressedCallback
import me.zhanghai.android.files.util.getDimensionPixelSizeByAttr
import me.zhanghai.android.files.util.dpToDimensionPixelSize
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.asFileName
import me.zhanghai.android.files.util.asFileNameOrNull
import me.zhanghai.android.files.util.checkSelfPermission
import me.zhanghai.android.files.util.copyText
import me.zhanghai.android.files.util.create
import me.zhanghai.android.files.util.createInstallPackageIntent
import me.zhanghai.android.files.util.createIntent
import me.zhanghai.android.files.util.createManageAppAllFilesAccessPermissionIntent
import me.zhanghai.android.files.util.createSendStreamIntent
import me.zhanghai.android.files.util.createViewIntent
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.util.extraPathList
import me.zhanghai.android.files.util.fadeToVisibilityUnsafe
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.hasSw600Dp
import me.zhanghai.android.files.util.isOrientationLandscape
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.setOnEditorConfirmActionListener
import me.zhanghai.android.files.util.showToast
import me.zhanghai.android.files.util.startActivitySafe
import me.zhanghai.android.files.util.supportsExternalStorageManager
import me.zhanghai.android.files.util.takeIfNotEmpty
import me.zhanghai.android.files.util.valueCompat
import me.zhanghai.android.files.util.viewModels
import me.zhanghai.android.files.util.withChooser
import me.zhanghai.android.files.viewer.image.ImageViewerActivity

open class FileListFragment : Fragment(), BreadcrumbLayout.Listener, FileListAdapter.Listener,
    ConfirmReplaceFileDialogFragment.Listener, OpenApkDialogFragment.Listener,
    PreviewDialogFragment.Listener,
    ConfirmDeleteFilesDialogFragment.Listener, CreateArchiveDialogFragment.Listener,
    RenameFileDialogFragment.Listener, CreateFileDialogFragment.Listener,
    CreateDirectoryDialogFragment.Listener, NavigateToPathDialogFragment.Listener,
    ShowRequestAllFilesAccessRationaleDialogFragment.Listener,
    ShowRequestNotificationPermissionRationaleDialogFragment.Listener,
    ShowRequestNotificationPermissionInSettingsRationaleDialogFragment.Listener,
    ShowRequestStoragePermissionRationaleDialogFragment.Listener,
    ShowRequestStoragePermissionInSettingsRationaleDialogFragment.Listener {
    private val requestAllFilesAccessLauncher = registerForActivityResult(
        RequestAllFilesAccessContract(), this::onRequestAllFilesAccessResult
    )
    private val requestStoragePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(), this::onRequestStoragePermissionResult
    )
    private val requestStoragePermissionInSettingsLauncher = registerForActivityResult(
        RequestPermissionInSettingsContract(android.Manifest.permission.WRITE_EXTERNAL_STORAGE),
        this::onRequestStoragePermissionInSettingsResult
    )
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private val requestNotificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(), this::onRequestNotificationPermissionResult
    )
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private val requestNotificationPermissionInSettingsLauncher = registerForActivityResult(
        RequestPermissionInSettingsContract(android.Manifest.permission.POST_NOTIFICATIONS),
        this::onRequestNotificationPermissionInSettingsResult
    )

    private val args by args<Args>()
    private val argsPath by lazy { args.intent.extraPath }

    protected val viewModel by viewModels { { FileListViewModel(args.category) } }
    private val previewViewModel by viewModels { { PreviewPaneViewModel() } }
    private val cursor by viewModels { { FileCursor() } }

    /** Shown instead of a folder, so there is nowhere here to create or paste files. */
    private val category: FileCategory?
        get() = viewModel.category

    private val isSearchPage: Boolean
        get() = category?.isSearch == true

    private val gridZoom: SettingLiveData<Float>
        get() = if (category?.isMedia == true) FileGridSize.mediaZoom else FileGridSize.folderZoom

    private lateinit var binding: Binding

    private lateinit var previewPane: PreviewPane

    private lateinit var keyboard: FileListKeyboard

    private val shell = FileListShellDelegate(this, { viewModel }, { updateSpanCount() })

    // Kept across tab switches, which rebuild the view.
    private val backSlide = FolderBackSlide({ viewModel }, shell) {
        onFileListChanged(viewModel.fileListStateful)
    }

    private lateinit var menuBinding: MenuBinding

    private lateinit var overlayActionMode: ToolbarActionMode
    private lateinit var dragSelect: DragSelect
    private lateinit var columns: FileListColumns

    private lateinit var pinchGrid: PinchGrid

    private var pasteBubble: PasteBubble? = null

    private var searchPageRecents: SearchPageRecents? = null
    private var searchScopeSwitch: SearchScopeSwitch? = null

    private lateinit var bottomActionMode: ToolbarActionMode

    private lateinit var layoutManager: GridLayoutManager

    protected lateinit var adapter: FileListAdapter
        private set

    private val debouncedSearchRunnable = DebouncedRunnable(Handler(Looper.getMainLooper()), 300) {
        if (!isResumed || !viewModel.isSearchViewExpanded) {
            return@DebouncedRunnable
        }
        viewModel.search(viewModel.searchViewQuery)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setHasOptionsMenu(true)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View =
        Binding.inflate(inflater, container, false)
            .also { binding = it }
            .root

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)

        val activity = requireActivity() as AppCompatActivity
        activity.setTitle(R.string.file_list_title)
        activity.setSupportActionBar(binding.toolbar)
        GlassToolbarMenu.install(binding.toolbar)
        shell.attach(binding.root, activity)
        backSlide.attach(binding.root, viewLifecycleOwner)
        overlayActionMode = OverlayToolbarActionMode(binding.overlayToolbar, binding.toolbar)
        bottomActionMode = PersistentBarLayoutToolbarActionMode(
            binding.persistentBarLayout, binding.bottomBarLayout, binding.bottomToolbar
        )
        val contentLayoutInitialPaddingBottom = binding.contentLayout.paddingBottom
        binding.appBarLayout.addOnOffsetChangedListener { _, verticalOffset ->
            binding.contentLayout.updatePaddingRelative(
                bottom = contentLayoutInitialPaddingBottom +
                    binding.appBarLayout.totalScrollRange + verticalOffset
            )
        }
        binding.appBarLayout.syncBackgroundColorTo(binding.overlayToolbar)
        binding.breadcrumbLayout.setListener(this)
        // The list reaches up under the toolbar, so keep the refresh spinner below it.
        val toolbarHeight =
            activity.getDimensionPixelSizeByAttr(androidx.appcompat.R.attr.actionBarSize)
        binding.swipeRefreshLayout.setProgressViewOffset(
            true, toolbarHeight, toolbarHeight + activity.dpToDimensionPixelSize(24)
        )
        binding.swipeRefreshLayout.setOnRefreshListener { this.refresh() }
        layoutManager = GridLayoutManager(activity, 1)
        binding.recyclerView.layoutManager = layoutManager
        adapter = FileListAdapter(this)
        adapter.showsLocation = category != null
        binding.recyclerView.adapter = adapter
        binding.recyclerView.addItemDecoration(
            FileGridDecoration { viewModel.viewType == FileViewType.GRID }
        )
        previewPane = PreviewPane(
            binding.root as FrameLayout, binding.persistentBarLayout,
            viewLifecycleOwner.lifecycleScope, this, this, { previewFiles }, ::onPreviewSwiped
        ) { onPreviewPaneShownChanged() }
        keyboard = FileListKeyboard(
            binding.recyclerView, layoutManager, adapter, cursor, keyboardHost
        )
        keyboard.attach()
        dragSelect = DragSelect(
            binding.recyclerView, binding.swipeRefreshLayout, adapter::isPositionSelected,
            adapter::applyDragSelection
        )
        pinchGrid = PinchGrid(
            binding.recyclerView, layoutManager,
            { viewModel.viewType == FileViewType.GRID && !dragSelect.isActive },
            { FileGridSize.columnRange(shell.listWidthDp(), resources) }
        ) {
            FileGridSize.setColumns(it, shell.listWidthDp(), resources, gridZoom)
            updateSpanCount()
        }
        columns = FileListColumns(
            binding.recyclerView, adapter, binding.root.findViewById(R.id.titleBlock),
            binding.appBarLayout, { viewModel.sortOptions }
        ) { by, order ->
            backSlide.forgetStills()
            viewModel.setSort(by, order)
        }
        val fastScroller = if (category != null) {
            CategoryMonths.attach(binding.recyclerView, layoutManager, adapter) {
                category?.isMedia == true && viewModel.viewType == FileViewType.GRID &&
                    viewModel.sortOptions.by == By.LAST_MODIFIED &&
                    !viewModel.searchState.isSearching
            }
        } else {
            ThemedFastScroller.create(binding.recyclerView)
        }
        binding.recyclerView.setOnApplyWindowInsetsListener(
            ScrollingViewOnApplyWindowInsetsListener(
                binding.recyclerView, fastScroller, ScrollEdgeBlur::bandHeight
            ) { shell.topOverlap }
        )
        pasteBubble = null
        binding.speedDialView.inflate(R.menu.file_list_speed_dial)
        binding.speedDialView.setOnActionSelectedListener {
            when (it.id) {
                R.id.action_create_file -> showCreateFileDialog()
                R.id.action_create_directory -> showCreateDirectoryDialog()
                R.id.action_scan_to_pdf -> scanToPdf()
            }
            // Returning false causes the speed dial to close without animation.
            //return false
            binding.speedDialView.close()
            true
        }
        GlassFab.install(binding.speedDialView, binding.root) { fab ->
            val menu = PopupMenu(fab.context, fab).apply { inflate(R.menu.file_list_speed_dial) }.menu
            // Someone picking a file or folder is not there to scan.
            menu.findItem(R.id.action_scan_to_pdf).isVisible = viewModel.pickOptions == null
            GlassMenu.show(fab, menu) {
                when (it.itemId) {
                    R.id.action_create_file -> showCreateFileDialog()
                    R.id.action_create_directory -> showCreateDirectoryDialog()
                    R.id.action_scan_to_pdf -> scanToPdf()
                }
            }
        }

        searchPageRecents = if (isSearchPage) {
            SearchPageRecents(
                binding.contentLayout, binding.recyclerView, ::searchAgain
            ) { onFileListChanged(viewModel.fileListStateful) }
        } else {
            null
        }

        val viewLifecycleOwner = viewLifecycleOwner
        SearchKeyboardBackHandler(
            binding.root, requireActivity(), ::onBackFromSearch
        ) { viewModel.isSearchViewExpanded }.also { callback ->
            addOnBackPressedCallback(callback)
            viewModel.searchViewExpandedLiveData.observe(viewLifecycleOwner) { callback.update() }
            viewLifecycleOwner.lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
                override fun onDestroy(owner: androidx.lifecycle.LifecycleOwner) {
                    callback.detach()
                }
            })
        }
        addOnBackPressedCallback(
            object : OnBackPressedCallback(false) {
                override fun handleOnBackStarted(backEvent: BackEventCompat) {
                    backSlide.onStarted(backEvent)
                }

                override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                    backSlide.onProgressed(backEvent)
                }

                override fun handleOnBackCancelled() {
                    backSlide.onCancelled()
                }

                override fun handleOnBackPressed() {
                    backSlide.onPressed {
                        if (!shell.onBack()) {
                            viewModel.navigateUp()
                        }
                    }
                }
            }
                .also { callback ->
                    viewModel.breadcrumbLiveData.observe(viewLifecycleOwner) {
                        callback.isEnabled = viewModel.canNavigateUpBreadcrumb
                    }
                }
        )
        addOnBackPressedCallback(
            object : OnBackPressedCallback(false) {
                override fun handleOnBackPressed() {
                    setFileView(false)
                }
            }
                .also { callback ->
                    fun update() {
                        callback.isEnabled =
                            viewModel.isFileView && !viewModel.isSearchViewExpanded
                    }
                    viewModel.fileViewPathLiveData.observe(viewLifecycleOwner) {
                        update()
                        updateFileViewMenuItem()
                    }
                    viewModel.currentPathLiveData.observe(viewLifecycleOwner) {
                        update()
                        updateFileViewMenuItem()
                    }
                    viewModel.searchViewExpandedLiveData.observe(viewLifecycleOwner) { update() }
                }
        )
        addOnBackPressedCallback(overlayActionMode.onBackPressedCallback)
        addOnBackPressedCallback(SpeedDialViewOnBackPressedCallback(binding.speedDialView))

        if (!viewModel.hasTrail) {
            var path = argsPath
            val intent = args.intent
            var pickOptions: PickOptions? = null
            when (val action = intent.action) {
                Intent.ACTION_GET_CONTENT, Intent.ACTION_OPEN_DOCUMENT,
                Intent.ACTION_CREATE_DOCUMENT -> {
                    val mode = if (action == Intent.ACTION_CREATE_DOCUMENT) {
                        PickOptions.Mode.CREATE_FILE
                    } else {
                        PickOptions.Mode.OPEN_FILE
                    }
                    val mimeType = intent.type?.asMimeTypeOrNull() ?: MimeType.ANY
                    val fileName = if (mode == PickOptions.Mode.CREATE_FILE) {
                        intent.getStringExtra(Intent.EXTRA_TITLE)?.asFileNameOrNull()?.value
                            ?: mimeType.extension?.let { "file.$it" } ?: "file"
                    } else {
                        null
                    }
                    val readOnly = action == Intent.ACTION_GET_CONTENT
                    val extraMimeTypes = if (mode == PickOptions.Mode.OPEN_FILE) {
                        intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)
                            ?.mapNotNull { it.asMimeTypeOrNull() }?.takeIfNotEmpty()
                    } else {
                        null
                    }
                    val mimeTypes = extraMimeTypes ?: listOf(mimeType)
                    val localOnly = intent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false)
                    val allowMultiple = mode != PickOptions.Mode.CREATE_FILE &&
                        intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
                    pickOptions =
                        PickOptions(mode, fileName, readOnly, mimeTypes, localOnly, allowMultiple)
                }
                Intent.ACTION_OPEN_DOCUMENT_TREE -> {
                    val localOnly = intent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false)
                    pickOptions = PickOptions(
                        PickOptions.Mode.OPEN_DIRECTORY, null, false, emptyList(), localOnly, false
                    )
                }
                ACTION_VIEW_DOWNLOADS ->
                    path = Paths.get(
                        Environment.getExternalStoragePublicDirectory(
                            Environment.DIRECTORY_DOWNLOADS
                        ).path
                    )
                else ->
                    if (path != null) {
                        val mimeType = intent.type?.asMimeTypeOrNull()
                        if (mimeType != null && path.isArchiveFile(mimeType)) {
                            path = path.createArchiveRootPath()
                        }
                    }
            }
            if (path == null) {
                path = category?.rootPath ?: Settings.FILE_LIST_DEFAULT_DIRECTORY.valueCompat
            }
            viewModel.resetTo(path)
            if (pickOptions != null) {
                viewModel.pickOptions = pickOptions
            }
            if (isSearchPage) {
                viewModel.isSearchViewExpanded = true
            }
        }
        viewModel.currentPathLiveData.observe(viewLifecycleOwner) { onCurrentPathChanged(it) }
        searchScopeSwitch = if (category == null) {
            SearchScopeSwitch(
                layoutInflater, binding.root.findViewById(R.id.appBarLayout)
            ) { viewModel.isSearchFolderOnly = it }
        } else {
            null
        }
        viewModel.searchViewExpandedLiveData.observe(viewLifecycleOwner) {
            onSearchViewExpandedChanged(it)
            updateSearchScopeSwitch()
        }
        viewModel.searchStateLiveData.observe(viewLifecycleOwner) { updatePasteBubble() }
        viewModel.breadcrumbLiveData.observe(viewLifecycleOwner) {
            binding.breadcrumbLayout.setData(it)
        }
        viewModel.viewTypeLiveData.observe(viewLifecycleOwner) { onViewTypeChanged(it) }
        // Live data only calls observeForever() on its sources when it is active, so we have to
        // make view type live data active first (so that it can load its initial value) before we
        // register another observer that needs to get the view type.
        viewModel.sortOptionsLiveData.observe(viewLifecycleOwner) { onSortOptionsChanged(it) }
        viewModel.viewSortPathSpecificLiveData.observe(viewLifecycleOwner) {
            onViewSortPathSpecificChanged(it)
        }
        viewModel.pickOptionsLiveData.observe(viewLifecycleOwner) { onPickOptionsChanged(it) }
        PreviewPane.setting.observe(viewLifecycleOwner) { updatePreviewPane() }
        viewModel.selectedFilesLiveData.observe(viewLifecycleOwner) { onSelectedFilesChanged(it) }
        FolderStyles.liveData.observe(viewLifecycleOwner) { adapter.refreshFolderColors() }
        viewModel.pasteStateLiveData.observe(viewLifecycleOwner) { onPasteStateChanged(it) }
        Settings.FILE_NAME_ELLIPSIZE.observe(viewLifecycleOwner) { onFileNameEllipsizeChanged(it) }
        viewModel.fileListLiveData.observe(viewLifecycleOwner) {
            if (!backSlide.holdFileList(it)) {
                onFileListChanged(it)
            }
        }
        Settings.FILE_LIST_SHOW_HIDDEN_FILES.observe(viewLifecycleOwner) {
            onShowHiddenFilesChanged(it)
        }
    }

    override fun onResume() {
        super.onResume()

        if (!viewModel.isNotificationPermissionRequested) {
            ensureStorageAccess()
        }
        if (!viewModel.isStorageAccessRequested) {
            ensureNotificationPermission()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        super.onCreateOptionsMenu(menu, inflater)

        menuBinding = MenuBinding.inflate(menu, inflater)
        menuBinding.viewSortItem.subMenu!!.setGroupDividerEnabledCompat(true)
        setUpSearchView()
        shell.onMenuInflated()
    }

    private fun setUpSearchView() {
        val searchView = menuBinding.searchItem.actionView as FixQueryChangeSearchView
        // MenuItem.OnActionExpandListener.onMenuItemActionExpand() is called before SearchView
        // resets the query.
        searchView.setOnSearchClickListener {
            viewModel.isSearchViewExpanded = true
            if (viewModel.isSearchViewQueryForDestination != viewModel.isChoosingDestination) {
                viewModel.isSearchViewQueryForDestination = viewModel.isChoosingDestination
                viewModel.searchViewQuery = ""
            }
            searchView.setQuery(viewModel.searchViewQuery, false)
            debouncedSearchRunnable()
        }
        // SearchView.OnCloseListener.onClose() is not always called.
        menuBinding.searchItem.setOnActionExpandListener(object : MenuItem.OnActionExpandListener {
            override fun onMenuItemActionExpand(item: MenuItem): Boolean = !openOtherSearch()

            override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
                // The search page is nothing but its search.
                if (isSearchPage) {
                    requireActivity().finish()
                    return false
                }
                viewModel.isSearchViewExpanded = false
                viewModel.stopSearching()
                // The next search starts wide again.
                viewModel.isSearchFolderOnly = false
                updateSearchScopeSwitch()
                return true
            }
        })
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String): Boolean {
                debouncedSearchRunnable.cancel()
                viewModel.search(query)
                if (isSearchPage) {
                    rememberSearch()
                    // Puts the keyboard away from the results.
                    searchView.clearFocus()
                }
                return true
            }

            override fun onQueryTextChange(query: String): Boolean {
                if (searchView.shouldIgnoreQueryChange) {
                    return false
                }
                viewModel.searchViewQuery = query
                viewModel.isSearchViewQueryForDestination = viewModel.isChoosingDestination
                debouncedSearchRunnable()
                return false
            }
        })
        updateSearchHint()
        if (viewModel.isSearchViewExpanded) {
            menuBinding.searchItem.expandActionView()
        }
    }

    /** Returns true when another screen does the searching instead. */
    protected open fun openOtherSearch(): Boolean = false

    private fun updateSearchScopeSwitch() {
        searchScopeSwitch?.bind(
            viewModel.isSearchViewExpanded && !viewModel.isChoosingDestination,
            viewModel.isSearchFolderOnly
        )
    }

    private fun updateSearchHint() {
        updateSearchScopeSwitch()
        if (!this::menuBinding.isInitialized) {
            return
        }
        (menuBinding.searchItem.actionView as SearchView).queryHint =
            if (viewModel.isChoosingDestination) getString(R.string.lf_search_folders) else null
    }

    private fun collapseSearchView() {
        if (this::menuBinding.isInitialized && menuBinding.searchItem.isActionViewExpanded) {
            menuBinding.searchItem.collapseActionView()
        }
    }

    private fun searchAgain(query: String) {
        if (this::menuBinding.isInitialized) {
            (menuBinding.searchItem.actionView as SearchView).setQuery(query, true)
        }
    }

    /** A search that was sent or led to a file is offered again; what was typed on the way is not. */
    private fun rememberSearch() {
        if (isSearchPage && viewModel.searchState.isSearching) {
            RecentSearches.add(requireContext(), viewModel.searchState.query)
        }
    }

    private fun onBackFromSearch() {
        // The selection goes before the search does, or it would stay on files no longer shown.
        if (viewModel.selectedFiles.isNotEmpty()) {
            viewModel.clearSelectedFiles()
        } else {
            collapseSearchView()
        }
    }

    override fun onPrepareOptionsMenu(menu: Menu) {
        super.onPrepareOptionsMenu(menu)

        updateViewSortMenuItems()
        updateSelectAllMenuItem()
        updateShowHiddenFilesMenuItem()
        updateShowPreviewMenuItem()
        // Sharing a whole folder sends nothing useful, and there is no terminal to open.
        menu.findItem(R.id.action_share)?.isVisible = false
        menu.findItem(R.id.action_open_in_terminal)?.isVisible = false
        if (category != null) {
            CategoryMenu.prepare(menu)
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        // Most of these change how folders look.
        backSlide.forgetStills()
        return when (item.itemId) {
            android.R.id.home -> {
                shell.toggleSidebar()
                true
            }
            R.id.action_file_view -> {
                setFileView(!viewModel.isFileView)
                true
            }
            R.id.action_view_list -> {
                viewModel.viewType = FileViewType.LIST
                true
            }
            R.id.action_view_grid -> {
                viewModel.viewType = FileViewType.GRID
                true
            }
            R.id.action_reset_tile_size -> {
                FileGridSize.reset(gridZoom)
                updateSpanCount()
                true
            }
            R.id.action_sort_by_name -> {
                viewModel.setSortBy(By.NAME)
                true
            }
            R.id.action_sort_by_type -> {
                viewModel.setSortBy(By.TYPE)
                true
            }
            R.id.action_sort_by_size -> {
                viewModel.setSortBy(By.SIZE)
                true
            }
            R.id.action_sort_by_last_modified -> {
                viewModel.setSortBy(By.LAST_MODIFIED)
                true
            }
            R.id.action_sort_order_ascending -> {
                viewModel.setSortOrder(
                    if (!menuBinding.sortOrderAscendingItem.isChecked) {
                        Order.ASCENDING
                    } else {
                        Order.DESCENDING
                    }
                )
                true
            }
            R.id.action_sort_directories_first -> {
                viewModel.setSortDirectoriesFirst(!menuBinding.sortDirectoriesFirstItem.isChecked)
                true
            }
            R.id.action_view_sort_path_specific -> {
                viewModel.isViewSortPathSpecific = !menuBinding.viewSortPathSpecificItem.isChecked
                true
            }
            R.id.action_new_task -> {
                newTask()
                true
            }
            R.id.action_navigate_up -> {
                navigateUp()
                true
            }
            R.id.action_navigate_to -> {
                showNavigateToPathDialog()
                true
            }
            R.id.action_refresh -> {
                refresh()
                true
            }
            R.id.action_select_all -> {
                selectAllFiles()
                true
            }
            R.id.action_show_hidden_files -> {
                setShowHiddenFiles(!menuBinding.showHiddenFilesItem.isChecked)
                true
            }
            R.id.action_show_preview -> {
                PreviewPane.setting.putValue(!PreviewPane.setting.valueCompat)
                true
            }
            R.id.action_share -> {
                share()
                true
            }
            R.id.action_copy_path -> {
                copyPath()
                true
            }
            R.id.action_open_in_terminal -> {
                openInTerminal()
                true
            }
            R.id.action_add_bookmark -> {
                addBookmark()
                true
            }
            R.id.action_create_shortcut -> {
                createShortcut()
                true
            }
            R.id.action_properties -> {
                showProperties(currentPath)
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // Down from the search field goes into the results.
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && event.hasNoModifiers() && isInSearchField) {
            keyboard.takeFocus(true)
            keyboard.show()
            return true
        }
        // Keys with Ctrl come to onKeyShortcut(), once a focused text field has had its turn.
        return !event.isCtrlPressed && event.repeatCount == 0 && performKey(keyCode, event)
    }

    fun focusList() {
        keyboard.takeFocus(true)
        keyboard.show()
    }

    private val isInSearchField: Boolean
        get() = this::menuBinding.isInitialized && menuBinding.searchItem.isActionViewExpanded &&
            menuBinding.searchItem.actionView?.hasFocus() == true

    private val keyboardHost = object : FileListKeyboard.Host {
        override val isGrid: Boolean
            get() = viewModel.viewType == FileViewType.GRID

        override val selection: FileItemSet
            get() = viewModel.selectedFiles

        override fun replaceSelection(files: FileItemSet) {
            viewModel.replaceSelectedFiles(files)
        }

        override fun previewFile(file: FileItem) {
            this@FileListFragment.previewFile(file)
        }

        override fun onCursorMoved(file: FileItem) {
            if (previewPane.isShown) {
                // Not for every file passed while a key is held down.
                binding.recyclerView.removeCallbacks(previewCursorFile)
                binding.recyclerView.postDelayed(previewCursorFile, CURSOR_PREVIEW_DELAY_MS)
            }
        }

        override fun onCursorReachedTop() {
            if (!viewModel.isSearchViewExpanded) {
                binding.appBarLayout.setExpanded(true, true)
            }
        }
    }

    private val previewCursorFile: Runnable = Runnable {
        val file = if (view != null && previewPane.isShown) keyboard.file else null
        if (file != null) {
            setPreviewedFile(file.takeUnless { it.attributes.isDirectory })
        }
    }

    private fun getKeyAction(keyCode: Int, event: KeyEvent): FileKeyAction? =
        FileKeys.actionFor(
            keyCode, event.isCtrlPressed, event.isShiftPressed, event.isAltPressed,
            event.isMetaPressed, KeyBindings.custom
        )

    private val isInText: Boolean
        get() = requireActivity().currentFocus?.onCheckIsTextEditor() == true

    private fun performKey(keyCode: Int, event: KeyEvent): Boolean {
        val action = getKeyAction(keyCode, event) ?: return false
        if (isInText &&
            !FileKeys.isAllowedInText(action, viewModel.selectedFiles.isNotEmpty())) {
            return false
        }
        return performKeyAction(action)
    }

    /** What a key acts on: the selection, or else the focused file, or else the previewed one. */
    private fun getKeyTargets(): FileItemSet {
        val selectedFiles = viewModel.selectedFiles
        if (selectedFiles.isNotEmpty()) {
            return selectedFiles
        }
        val file = keyboard.file ?: previewViewModel.file?.takeIf { previewPane.isShown }
        return if (file != null) fileItemSetOf(file) else fileItemSetOf()
    }

    private fun performKeyAction(action: FileKeyAction): Boolean {
        if (GlassMenu.isOpen) {
            if (action != FileKeyAction.CANCEL) {
                return false
            }
            GlassMenu.dismiss()
            return true
        }
        val isPicking = viewModel.pickOptions != null
        val targets = getKeyTargets()
        val hasTargets = targets.isNotEmpty()
        val canChange = hasTargets && targets.none { it.path.fileSystem.isReadOnly }
        val canCreate = !viewModel.currentPath.fileSystem.isReadOnly
        when (action) {
            FileKeyAction.OPEN -> {
                val selectedFiles = viewModel.selectedFiles
                val pickMode = viewModel.pickOptions?.mode
                if (selectedFiles.size > 1 && pickMode != null &&
                    pickMode != PickOptions.Mode.CREATE_FILE) {
                    pickFiles(selectedFiles)
                    return true
                }
                val file = targets.singleOrNull()
                if (file == null) {
                    if (targets.isEmpty()) {
                        keyboard.show()
                    }
                    return false
                }
                if (!isPicking) {
                    viewModel.clearSelectedFiles()
                }
                openFile(file)
            }
            FileKeyAction.RENAME -> {
                val file = targets.singleOrNull()?.takeIf { canChange } ?: return false
                showRenameFileDialog(file)
            }
            FileKeyAction.CUT -> {
                if (!canChange || isPicking) {
                    return false
                }
                // A clipboard holds what was cut or copied last, not everything so far.
                viewModel.clearPasteState()
                cutFiles(targets)
            }
            FileKeyAction.COPY -> {
                if (!hasTargets || isPicking) {
                    return false
                }
                viewModel.clearPasteState()
                copyFiles(targets)
            }
            FileKeyAction.COPY_PATH ->
                if (hasTargets) {
                    copyPaths(targets)
                } else {
                    copyPath(currentPath)
                }
            FileKeyAction.PASTE -> {
                if (!viewModel.isChoosingDestination || !canCreate ||
                    viewModel.searchState.isSearching) {
                    return false
                }
                pasteFiles(currentPath)
            }
            FileKeyAction.SELECT_ALL -> {
                if (viewModel.pickOptions?.allowMultiple == false) {
                    return false
                }
                selectAllFiles()
            }
            FileKeyAction.DELETE, FileKeyAction.DELETE_PERMANENTLY -> {
                if (!canChange) {
                    return false
                }
                confirmDeleteFiles(targets, action == FileKeyAction.DELETE_PERMANENTLY)
            }
            FileKeyAction.SEARCH -> {
                if (!this::menuBinding.isInitialized) {
                    return false
                }
                // The selection's toolbar would cover the search field.
                viewModel.clearSelectedFiles()
                val searchItem = menuBinding.searchItem
                if (searchItem.isActionViewExpanded) {
                    searchItem.actionView?.requestFocus()
                } else {
                    searchItem.expandActionView()
                }
            }
            FileKeyAction.NEW_FOLDER -> {
                if (!canCreate) {
                    return false
                }
                showCreateDirectoryDialog()
            }
            FileKeyAction.REFRESH -> refresh()
            FileKeyAction.NEW_WINDOW -> {
                if (category != null || isPicking) {
                    return false
                }
                newTask()
            }
            FileKeyAction.CLOSE_WINDOW -> {
                val activity = requireActivity()
                if (activity.isTaskRoot) {
                    activity.finishAndRemoveTask()
                } else {
                    activity.finish()
                }
            }
            FileKeyAction.GO_TO -> {
                if (category != null) {
                    return false
                }
                showNavigateToPathDialog()
            }
            FileKeyAction.SHOW_HIDDEN ->
                setShowHiddenFiles(!Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat)
            FileKeyAction.PROPERTIES -> {
                val file = targets.singleOrNull()
                when {
                    file != null -> showPropertiesDialog(file)
                    targets.isEmpty() && category == null -> showProperties(currentPath)
                    else -> return false
                }
            }
            FileKeyAction.BACK ->
                // The same order as Back.
                when {
                    viewModel.selectedFiles.isNotEmpty() -> viewModel.clearSelectedFiles()
                    viewModel.isSearchViewExpanded -> collapseSearchView()
                    viewModel.isFileView -> setFileView(false)
                    category != null -> requireActivity().finish()
                    shell.onBack() -> {}
                    viewModel.canNavigateUpBreadcrumb -> navigateUp()
                    else -> return false
                }
            FileKeyAction.FORWARD -> {
                val path = viewModel.forwardPath
                if (category != null || path == null) {
                    return false
                }
                // Nothing in the folder left behind may stay selected, for Delete to act on.
                viewModel.clearSelectedFiles()
                navigateTo(path)
            }
            FileKeyAction.UP -> {
                if (!viewModel.canNavigateUpBreadcrumb) {
                    return false
                }
                viewModel.clearSelectedFiles()
                navigateUp()
            }
            FileKeyAction.CANCEL -> cancelByKey()
            FileKeyAction.ZOOM_IN -> return pinchGrid.stepBy(-1)
            FileKeyAction.ZOOM_OUT -> return pinchGrid.stepBy(1)
            FileKeyAction.ZOOM_RESET -> {
                val default = FileGridMath.columns(
                    shell.listWidthDp(), resources.configuration.fontScale
                )
                return pinchGrid.stepBy(default - layoutManager.spanCount)
            }
        }
        return true
    }

    /** Escape gives up one thing at a time, and never leaves the folder. */
    private fun cancelByKey() {
        when {
            binding.speedDialView.isOpen -> binding.speedDialView.close()
            keyboard.clearTypeAhead(SystemClock.uptimeMillis()) -> {}
            viewModel.selectedFiles.isNotEmpty() -> viewModel.clearSelectedFiles()
            viewModel.isSearchViewExpanded -> collapseSearchView()
            viewModel.pickOptions != null -> requireActivity().finish()
            viewModel.pasteState.files.isNotEmpty() -> viewModel.clearPasteState()
            // The search page and the categories are screens of their own.
            requireActivity() is CategoryFilesActivity ->
                requireActivity().onBackPressedDispatcher.onBackPressed()
        }
    }

    fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        if (event.repeatCount == 0 && performKey(keyCode, event)) {
            return true
        }
        // The menus below would carry out what was refused, as they ignore hidden items.
        // Also a default key that was taken from its command, which a menu may still name.
        if (!isInText && (getKeyAction(keyCode, event) != null ||
                FileKeys.isDefault(KeyBindings.comboOf(event)))) {
            return true
        }
        if (bottomActionMode.isActive) {
            val menu = bottomActionMode.menu
            menu.setQwertyMode(
                KeyCharacterMap.load(event.deviceId).keyboardType != KeyCharacterMap.NUMERIC
            )
            if (menu.performShortcut(keyCode, event, 0)) {
                return true
            }
        }
        if (overlayActionMode.isActive) {
            val menu = overlayActionMode.menu
            menu.setQwertyMode(
                KeyCharacterMap.load(event.deviceId).keyboardType != KeyCharacterMap.NUMERIC
            )
            if (menu.performShortcut(keyCode, event, 0)) {
                return true
            }
        }
        return false
    }

    private fun onCurrentPathChanged(path: Path) {
        backSlide.onPathChanged()
        keyboard.onFolderChanged(path)
        shell.onPathChanged(path)
        if (previewViewModel.file?.path?.parent != path && !listsManyFolders) {
            setPreviewedFile(null)
        }
        updateOverlayToolbar()
        updateBottomToolbar()
    }

    private fun onSearchViewExpandedChanged(expanded: Boolean) {
        updateViewSortMenuItems()
        columns.isSearching = expanded
        shell.onSearchExpandedChanged(expanded)
        // The add button would cover the results.
        if (category == null) {
            if (expanded) {
                binding.speedDialView.hide()
            } else if (viewModel.selectedFiles.isEmpty() && pasteBubble?.isShown != true) {
                binding.speedDialView.show()
            }
        }
        if (!expanded) {
            binding.recyclerView.post { keyboard.takeFocus() }
        }
    }

    private fun onFileListChanged(stateful: Stateful<List<FileItem>>) {
        val files = stateful.value
        val isSearching = viewModel.searchState.isSearching
        val isFileView = viewModel.isFileView && !isSearching
        when {
            stateful is Failure -> shell.setSubtitle(R.string.error)
            isSearchPage && !isSearching -> shell.setSubtitle(null)
            stateful is Loading && (!(isSearching || isFileView) || files.isNullOrEmpty()) ->
                shell.setSubtitle(R.string.loading)
            isSearching && shownFiles(files!!).isEmpty() ->
                shell.setSubtitle(R.string.file_list_no_results)
            else -> shell.setSubtitle(getSubtitle(shownFiles(files!!)))
        }
        // Hidden items are not listed, so they must not be counted or hold back the empty text.
        val hasFiles = !files.isNullOrEmpty() && shownFiles(files).isNotEmpty()
        // The rest of a category loads behind its first files; only a pull shows the spinner.
        binding.swipeRefreshLayout.isRefreshing = stateful is Loading && hasFiles &&
            (category == null || isSearchPage || binding.swipeRefreshLayout.isRefreshing)
        binding.progress.fadeToVisibilityUnsafe(
            stateful is Loading && !hasFiles && !backSlide.isSliding
        )
        binding.errorText.fadeToVisibilityUnsafe(stateful is Failure && !hasFiles)
        val throwable = (stateful as? Failure)?.throwable
        if (throwable != null) {
            throwable.printStackTrace()
            val error = if (throwable.message?.contains("root", ignoreCase = true) == true) {
                getString(R.string.lf_error_protected_folder)
            } else {
                throwable.localizedMessage ?: getString(R.string.error)
            }
            if (hasFiles) {
                showToast(error)
            } else {
                binding.errorText.text = error
            }
        }
        EmptyStateStyle.apply(binding.emptyView as TextView, isSearching || isSearchPage)
        if (category != null && !isSearching) {
            (binding.emptyView as TextView).setText(
                when {
                    !isSearchPage -> category!!.emptyTextRes
                    viewModel.isChoosingDestination -> R.string.lf_search_page_hint_folders
                    else -> R.string.lf_search_page_hint
                }
            )
        }
        // The recent searches stand in for the hint, except the one saying only folders are found.
        val hasRecents = searchPageRecents
            ?.show(!isSearching && !viewModel.isChoosingDestination) == true
        binding.emptyView.fadeToVisibilityUnsafe(stateful is Success && !hasFiles && !hasRecents)
        if (stateful is Success && !hasFiles) {
            shell.onListEmpty()
        }
        if (files != null) {
            // Files found later may belong above the first ones.
            val staysAtTop = (isFileView || category != null) && adapter.itemCount > 0 &&
                !binding.recyclerView.canScrollVertically(-1)
            updateAdapterFileList()
            if (staysAtTop) {
                layoutManager.scrollToPosition(0)
            }
        } else {
            // This resets animation as well.
            adapter.clear()
        }
        if (stateful is Success) {
            // The previewed file may have been changed, renamed or deleted.
            previewViewModel.file?.let { file ->
                setPreviewedFile(stateful.value.find { it.path == file.path })
            }
            viewModel.pendingState?.let { layoutManager.onRestoreInstanceState(it) }
        }
    }

    private fun getSubtitle(files: List<FileItem>): String {
        val counts = getCountsText(files)
        return when {
            !viewModel.isFileView || viewModel.searchState.isSearching || files.isEmpty() -> counts
            files.size >= FileViewRules.MAX_FILES ->
                getString(R.string.lf_file_view_subtitle_limited, counts)
            else -> getString(R.string.lf_file_view_subtitle, counts)
        }
    }

    private fun getCountsText(files: List<FileItem>): String {
        val directoryCount = files.count { it.attributes.isDirectory }
        val fileCount = files.size - directoryCount
        val directoryCountText = if (directoryCount > 0) {
            getQuantityString(
                R.plurals.file_list_subtitle_directory_count_format, directoryCount, directoryCount
            )
        } else {
            null
        }
        val fileCountText = if (fileCount > 0) {
            getQuantityString(
                R.plurals.file_list_subtitle_file_count_format, fileCount, fileCount
            )
        } else {
            null
        }
        return when {
            !directoryCountText.isNullOrEmpty() && !fileCountText.isNullOrEmpty() ->
                (directoryCountText + getString(R.string.file_list_subtitle_separator)
                    + fileCountText)
            !directoryCountText.isNullOrEmpty() -> directoryCountText
            !fileCountText.isNullOrEmpty() -> fileCountText
            else -> getString(R.string.empty)
        }
    }

    private fun onViewTypeChanged(viewType: FileViewType) {
        updateSpanCount()
        adapter.viewType = viewType
        columns.isList = viewType == FileViewType.LIST
        updateViewSortMenuItems()
    }

    private fun updateSpanCount() {
        layoutManager.spanCount = when (viewModel.viewType) {
            FileViewType.LIST -> 1
            FileViewType.GRID -> FileGridSize.columns(shell.listWidthDp(), resources, gridZoom)
        }
        if (viewModel.viewType == FileViewType.GRID) {
            val listWidth = requireContext().dpToDimensionPixelSize(shell.listWidthDp())
            adapter.setGridSize(
                layoutManager.spanCount, listWidth / layoutManager.spanCount -
                    resources.getDimensionPixelSize(R.dimen.lf_grid_gap)
            )
        }
        updateResetTileSizeMenuItem()
        if (!binding.recyclerView.isComputingLayout) {
            binding.recyclerView.invalidateItemDecorations()
        }
    }

    private fun updateResetTileSizeMenuItem() {
        if (this::menuBinding.isInitialized) {
            menuBinding.resetTileSizeItem.isVisible = viewModel.viewType == FileViewType.GRID &&
                !FileGridSize.isDefault(shell.listWidthDp(), resources, gridZoom)
        }
    }

    private fun onSortOptionsChanged(sortOptions: FileSortOptions) {
        adapter.sortOptions = sortOptions
        setPreviewedFile(previewViewModel.file)
        columns.onSortChanged()
        updateViewSortMenuItems()
    }

    private fun onViewSortPathSpecificChanged(pathSpecific: Boolean) {
        updateViewSortMenuItems()
    }

    private fun setFileView(isFileView: Boolean) {
        if (viewModel.isFileView == isFileView) {
            return
        }
        backSlide.forgetStills()
        viewModel.isFileView = isFileView
        // The list starts over at its top, where the title belongs.
        shell.onListEmpty()
    }

    private fun updateFileViewMenuItem() {
        if (!this::menuBinding.isInitialized) {
            return
        }
        val item = menuBinding.menu.findItem(R.id.action_file_view) ?: return
        // The other pickers are about the folder itself.
        val pickMode = viewModel.pickOptions?.mode
        item.isVisible = category == null && !viewModel.isSearchViewExpanded &&
            (pickMode == null || pickMode == PickOptions.Mode.OPEN_FILE)
        val isFileView = viewModel.isFileView
        item.setIcon(
            if (isFileView) R.drawable.lf_folder_view_24dp else R.drawable.lf_file_view_24dp
        )
        item.setTitle(if (isFileView) R.string.lf_file_view_hide else R.string.lf_file_view_show)
    }

    private fun updateViewSortMenuItems() {
        updateFileViewMenuItem()
        if (!this::menuBinding.isInitialized) {
            return
        }
        val searchViewExpanded = viewModel.isSearchViewExpanded
        menuBinding.viewSortItem.isVisible = !searchViewExpanded
        if (searchViewExpanded) {
            return
        }
        val viewType = viewModel.viewType
        val checkedViewTypeItem = when (viewType) {
            FileViewType.LIST -> menuBinding.viewListItem
            FileViewType.GRID -> menuBinding.viewGridItem
        }
        checkedViewTypeItem.isChecked = true
        updateResetTileSizeMenuItem()
        val sortOptions = viewModel.sortOptions
        val checkedSortByItem = when (sortOptions.by) {
            By.NAME -> menuBinding.sortByNameItem
            By.TYPE -> menuBinding.sortByTypeItem
            By.SIZE -> menuBinding.sortBySizeItem
            By.LAST_MODIFIED -> menuBinding.sortByLastModifiedItem
        }
        checkedSortByItem.isChecked = true
        menuBinding.sortOrderAscendingItem.isChecked = sortOptions.order == Order.ASCENDING
        menuBinding.sortDirectoriesFirstItem.isChecked = sortOptions.isDirectoriesFirst
        menuBinding.viewSortPathSpecificItem.isChecked = viewModel.isViewSortPathSpecific
    }

    private fun navigateUp() {
        collapseSearchView()
        viewModel.navigateUp()
    }

    private fun showNavigateToPathDialog() {
        NavigateToPathDialogFragment.show(currentPath, this)
    }

    private fun newTask() {
        openInNewTask(currentPath)
    }

    private fun refresh() {
        viewModel.reload()
    }

    private fun setShowHiddenFiles(showHiddenFiles: Boolean) {
        Settings.FILE_LIST_SHOW_HIDDEN_FILES.putValue(showHiddenFiles)
    }

    private fun onShowHiddenFilesChanged(showHiddenFiles: Boolean) {
        viewModel.onShowHiddenFilesChanged()
        updateAdapterFileList()
        val stateful = viewModel.fileListStateful
        // An idle search page lists nothing, and its hint and recent searches stay as they are.
        if (stateful is Success && (!isSearchPage || viewModel.searchState.isSearching)) {
            val shown = shownFiles(stateful.value)
            shell.setSubtitle(getSubtitle(shown))
            binding.emptyView.fadeToVisibilityUnsafe(shown.isEmpty())
        }
        updateShowHiddenFilesMenuItem()
    }

    private fun shownFiles(files: List<FileItem>): List<FileItem> {
        if (Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat) {
            return files
        }
        // A search also reaches into dot folders, which browsing would not show.
        val searchRoot =
            if (viewModel.searchState.isSearching) viewModel.currentPath.toString() else null
        return files.filterNot {
            it.isHidden || searchRoot != null &&
                HiddenPaths.isHiddenBelow(it.path.toString(), searchRoot)
        }
    }

    private fun updateAdapterFileList() {
        val files = viewModel.fileListStateful.value ?: return
        adapter.showsLocation = category != null || viewModel.isFileView
        adapter.replaceListAndIsSearching(shownFiles(files), viewModel.searchState.isSearching)
        // Grid spacing depends on the column, which changes for files that move.
        binding.recyclerView.invalidateItemDecorations()
        // Results still arriving must not move the cursor off a file that is yet to come.
        if (viewModel.fileListStateful is Success) {
            keyboard.onListLoaded()
        }
    }

    private fun updateShowHiddenFilesMenuItem() {
        if (!this::menuBinding.isInitialized) {
            return
        }
        val showHiddenFiles = Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat
        menuBinding.showHiddenFilesItem.isChecked = showHiddenFiles
    }

    private fun updatePreviewPane() {
        previewPane.isAllowed = viewModel.pickOptions == null
        updateShowPreviewMenuItem()
    }

    private fun updateShowPreviewMenuItem() {
        if (!this::menuBinding.isInitialized || !this::previewPane.isInitialized) {
            return
        }
        menuBinding.menu.findItem(R.id.action_show_preview)?.apply {
            isVisible = previewPane.isAvailable
            isChecked = PreviewPane.setting.valueCompat
        }
    }

    private fun onPreviewPaneShownChanged() {
        updateShowPreviewMenuItem()
        setPreviewedFile(previewViewModel.file)
    }

    private fun setPreviewedFile(file: FileItem?) {
        previewViewModel.file = file
        val shownFile = file.takeIf { previewPane.isShown }
        previewPane.file = shownFile
        adapter.previewedPath = shownFile?.path
    }

    private fun onPreviewSwiped(file: FileItem) {
        setPreviewedFile(file)
        keyboard.moveTo(file.path)
        val position = (0..<adapter.itemCount).indexOfFirst { adapter.getItem(it).path == file.path }
        if (position != -1) {
            layoutManager.scrollToPosition(position)
        }
    }

    private fun share() {
        shareFile(currentPath, MimeType.DIRECTORY)
    }

    private fun copyPath() {
        copyPath(currentPath)
    }

    private fun openInTerminal() {
        val path = currentPath
        if (path.isLinuxPath) {
            Terminal.open(path.toFile().path, requireContext())
        } else {
            // TODO
        }
    }

    override fun navigateTo(path: Path) {
        if (category != null) {
            // Folders and archives open in Files; Back returns here.
            val host = activity as? NavigationFragment.Listener
            if (host != null) {
                host.navigateTo(path)
            } else {
                startActivitySafe(FileListActivity.createViewIntent(path))
            }
            return
        }
        // Home can open a folder before this screen has ever been laid out.
        if (!this::layoutManager.isInitialized) {
            viewModel.resetTo(path)
            return
        }
        collapseSearchView()
        backSlide.onOpenFolder(path)
        val state = layoutManager.onSaveInstanceState()
        viewModel.navigateTo(state!!, path)
    }

    override fun copyPath(path: Path) {
        clipboardManager.copyText(path.toCopyablePath(), requireContext())
    }

    private fun copyPaths(files: FileItemSet): Boolean =
        try {
            clipboardManager.copyText(
                files.joinToString("\n") { it.path.toCopyablePath() }, requireContext()
            )
            true
        } catch (e: RuntimeException) {
            // The clipboard goes over Binder, which holds about 1 MB.
            e.printStackTrace()
            showToast(R.string.lf_copy_paths_too_many)
            false
        }

    override fun showProperties(path: Path) {
        FolderProperties.show(path, this)
    }

    override fun openInNewTask(path: Path) {
        val intent = FileListActivity.createViewIntent(path)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        startActivitySafe(intent)
    }

    private fun onPickOptionsChanged(pickOptions: PickOptions?) {
        shell.updateTitle()
        updateSelectAllMenuItem()
        updateOverlayToolbar()
        updateBottomToolbar()
        adapter.pickOptions = pickOptions
        if (pickOptions != null) {
            binding.speedDialView.removeActionItemById(R.id.action_scan_to_pdf)
        }
        updatePreviewPane()
    }

    private fun updateSelectAllMenuItem() {
        if (!this::menuBinding.isInitialized) {
            return
        }
        val pickOptions = viewModel.pickOptions
        menuBinding.selectAllItem.isVisible = pickOptions == null || pickOptions.allowMultiple
    }

    private fun pickFiles(files: FileItemSet) {
        pickPaths(files.mapTo(linkedSetOf()) { it.path })
    }

    private fun pickPaths(paths: LinkedHashSet<Path>) {
        val intent = Intent().apply {
            val pickOptions = viewModel.pickOptions!!
            if (paths.size == 1) {
                val path = paths.single()
                data = path.fileProviderUri
                extraPath = path
            } else {
                val mimeTypes = pickOptions.mimeTypes.map { it.value }
                val items = paths.map { ClipData.Item(it.fileProviderUri) }
                clipData = ClipData::class.create(null, mimeTypes, items)
                extraPathList = paths.toList()
            }
            var flags =
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            if (!pickOptions.readOnly) {
                flags = flags or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            }
            if (pickOptions.mode == PickOptions.Mode.OPEN_DIRECTORY) {
                flags = flags or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            }
            addFlags(flags)
        }
        requireActivity().run {
            setResult(Activity.RESULT_OK, intent)
            finish()
        }
    }

    private fun onSelectedFilesChanged(files: FileItemSet) {
        updateOverlayToolbar()
        adapter.replaceSelectedFiles(files)
    }

    private fun updateOverlayToolbar() {
        val files = viewModel.selectedFiles
        if (files.isEmpty()) {
            if (overlayActionMode.isActive) {
                overlayActionMode.finish()
            }
            shell.onSelectionEnded()
            updatePasteBubble()
            return
        }
        val pickOptions = viewModel.pickOptions
        shell.restoreSelectionMenu(overlayActionMode.menu)
        if (pickOptions != null) {
            overlayActionMode.title = getString(R.string.file_list_select_title_format, files.size)
            overlayActionMode.setMenuResource(R.menu.file_list_pick)
            val menu = overlayActionMode.menu
            val isOpen = when (pickOptions.mode) {
                PickOptions.Mode.OPEN_FILE, PickOptions.Mode.OPEN_DIRECTORY -> true
                PickOptions.Mode.CREATE_FILE -> false
            }
            menu.findItem(R.id.action_open).isVisible = isOpen
            menu.findItem(R.id.action_create).isVisible = !isOpen
            menu.findItem(R.id.action_select_all).isVisible = pickOptions.allowMultiple
            val fileIds = files.singleOrNull()?.let { FileItemMenu.ids(it, true) }.orEmpty()
            for (item in menu.items) {
                if (item.itemId !in PICK_IDS) {
                    item.isVisible = item.itemId in fileIds
                }
            }
        } else {
            overlayActionMode.title = getString(R.string.file_list_select_title_format, files.size)
            overlayActionMode.setMenuResource(R.menu.file_list_select)
            val menu = overlayActionMode.menu
            val isAnyFileReadOnly = files.any { it.path.fileSystem.isReadOnly }
            menu.findItem(R.id.action_cut).isVisible = !isAnyFileReadOnly
            val areAllFilesArchivePaths = files.all { it.path.isArchivePath }
            menu.findItem(R.id.action_copy)
                .setIcon(
                    if (areAllFilesArchivePaths) {
                        R.drawable.extract_icon_control_normal_24dp
                    } else {
                        R.drawable.copy_icon_control_normal_24dp
                    }
                )
                .setTitle(
                    if (areAllFilesArchivePaths) {
                        R.string.file_list_select_action_extract
                    } else {
                        R.string.copy
                    }
                )
            menu.findItem(R.id.action_delete).isVisible = !isAnyFileReadOnly
            menu.findItem(R.id.action_share).isVisible = files.none { it.attributes.isDirectory }
            val areAllFilesArchiveFiles = files.all { it.isArchiveFile }
            menu.findItem(R.id.action_extract).isVisible = areAllFilesArchiveFiles
            val isCurrentPathReadOnly = viewModel.currentPath.fileSystem.isReadOnly
            menu.findItem(R.id.action_archive).isVisible = !isCurrentPathReadOnly
            val areAllFilesDirectories = files.all { it.attributes.isDirectory }
            menu.findItem(R.id.action_pin_selected)
                .setTitle(
                    if (files.size == 1) {
                        R.string.lf_pin_folder
                    } else {
                        R.string.file_list_select_action_pin
                    }
                )
                .isVisible = areAllFilesDirectories
            menu.findItem(R.id.action_favorite_selected).isVisible = areAllFilesDirectories
            menu.findItem(R.id.action_folder_color_selected).isVisible = areAllFilesDirectories
            val toolIds = FileTools.ids(files)
            FileTools.ITEMS.keys.forEach { menu.findItem(it).isVisible = it in toolIds }
            menu.findItem(R.id.action_image_convert).isVisible =
                ImageConvertDialogFragment.isApplicable(files)
        }
        shell.onSelectionChanged(
            overlayActionMode, files.size, useBar = pickOptions == null && !bottomActionMode.isActive,
            allSelected = adapter.areAllFilesSelected(files),
            singleFile = files.singleOrNull()
        )
        if (!overlayActionMode.isActive) {
            overlayActionMode.start(object : ToolbarActionMode.Callback {
                override fun onToolbarActionModeMenuItemClicked(
                    toolbarActionMode: ToolbarActionMode,
                    item: MenuItem
                ): Boolean = onOverlayActionModeMenuItemClicked(item)

                override fun onToolbarActionModeFinished(toolbarActionMode: ToolbarActionMode) {
                    onOverlayActionModeFinished()
                }
            })
        }
    }

    private fun onOverlayActionModeMenuItemClicked(item: MenuItem): Boolean =
        when (item.itemId) {
            R.id.action_open -> {
                pickFiles(viewModel.selectedFiles)
                true
            }
            R.id.action_create -> {
                confirmReplaceFile(viewModel.selectedFiles.single())
                true
            }
            R.id.action_cut -> {
                cutFiles(viewModel.selectedFiles)
                true
            }
            R.id.action_copy -> {
                copyFiles(viewModel.selectedFiles)
                true
            }
            R.id.action_delete -> {
                confirmDeleteFiles(viewModel.selectedFiles)
                true
            }
            R.id.action_extract -> {
                extractFiles(viewModel.selectedFiles)
                true
            }
            R.id.action_archive -> {
                showCreateArchiveDialog(viewModel.selectedFiles)
                true
            }
            R.id.action_share -> {
                shareFiles(viewModel.selectedFiles)
                true
            }
            R.id.action_copy_path -> {
                if (copyPaths(viewModel.selectedFiles) && viewModel.pickOptions == null) {
                    viewModel.clearSelectedFiles()
                }
                true
            }
            R.id.action_pin_selected -> {
                viewModel.selectedFiles.forEach {
                    BookmarkDirectories.add(BookmarkDirectory(null, it.path))
                }
                showToast(R.string.file_add_bookmark_success)
                viewModel.clearSelectedFiles()
                true
            }
            R.id.action_folder_color_selected -> {
                FolderColorDialogFragment.show(viewModel.selectedFiles.map { it.path }, this)
                viewModel.clearSelectedFiles()
                true
            }
            R.id.action_favorite_selected -> {
                FavoriteFolders.add(viewModel.selectedFiles.map { it.path })
                showToast(R.string.file_add_favorite_success)
                viewModel.clearSelectedFiles()
                true
            }
            in FileTools.ITEMS -> {
                FileTools.open(item.itemId, viewModel.selectedFiles, requireContext())
                viewModel.clearSelectedFiles()
                true
            }
            R.id.action_image_convert -> {
                ImageConvertDialogFragment.show(viewModel.selectedFiles.map { it.path }, this)
                viewModel.clearSelectedFiles()
                true
            }
            R.id.action_select_all -> {
                if (adapter.areAllFilesSelected(viewModel.selectedFiles)) {
                    viewModel.clearSelectedFiles()
                } else {
                    selectAllFiles()
                }
                true
            }
            else -> viewModel.selectedFiles.singleOrNull()
                ?.let { performOnSelectedFile(item.itemId, it) } ?: false
        }

    /** An action from the file's own menu, chosen while it is the selection. */
    fun performOnSelectedFile(itemId: Int, file: FileItem): Boolean {
        if (itemId == R.id.lf_action_open_folder) {
            file.path.parent?.let { navigateTo(it) }
            viewModel.clearSelectedFiles()
            return true
        }
        val isPerformed = FileItemMenu.perform(itemId, file, this)
        // Someone picking a file only took a look at it.
        if (isPerformed && viewModel.pickOptions == null && FileItemMenu.endsSelection(itemId)) {
            viewModel.clearSelectedFiles()
        }
        return isPerformed
    }

    private fun onOverlayActionModeFinished() {
        viewModel.clearSelectedFiles()
    }

    private fun confirmReplaceFile(file: FileItem, setFileName: Boolean = true) {
        if (setFileName) {
            val fileName = file.name
            binding.bottomCreateFileNameEdit.setText(fileName)
            binding.bottomCreateFileNameEdit.setSelection(
                0, fileName.asFileName().baseName.length
            )
        }
        ConfirmReplaceFileDialogFragment.show(file, this)
    }

    override fun replaceFile(file: FileItem) {
        pickFiles(fileItemSetOf(file))
    }

    private fun cutFiles(files: FileItemSet) {
        dropWaitingFilesForCategory()
        viewModel.addToPasteState(false, files)
        viewModel.selectFiles(files, false)
        openDestinationForCategory()
    }

    private fun copyFiles(files: FileItemSet) {
        dropWaitingFilesForCategory()
        viewModel.addToPasteState(true, files)
        viewModel.selectFiles(files, false)
        openDestinationForCategory()
    }

    /** A category does not show what still waits to be pasted, so nothing may be added to it. */
    private fun dropWaitingFilesForCategory() {
        if (category != null) {
            viewModel.clearPasteState()
        }
    }

    /** The waiting files get their paste button in Files, where a folder can be chosen. */
    private fun openDestinationForCategory() {
        if (category != null) {
            navigateTo(Settings.FILE_LIST_DEFAULT_DIRECTORY.valueCompat)
        }
    }

    private fun confirmDeleteFiles(files: FileItemSet, permanently: Boolean = false) {
        ConfirmDeleteFilesDialogFragment.show(files, this, getDeleteNote(files), permanently)
    }

    /** Said in addition when asking whether to delete [files]. */
    protected open fun getDeleteNote(files: FileItemSet): String? = null

    override fun deleteFiles(files: FileItemSet) {
        FileJobService.delete(makeOutermostPathListForJob(files), requireContext())
        viewModel.selectFiles(files, false)
    }

    override fun trashFiles(files: FileItemSet) {
        TrashManager.moveToTrash(makePathListForJob(files))
        viewModel.selectFiles(files, false)
    }

    private fun extractFiles(files: FileItemSet) {
        copyFiles(files.mapTo(fileItemSetOf()) { it.createDummyArchiveRoot() })
        viewModel.selectFiles(files, false)
    }

    private fun showCreateArchiveDialog(files: FileItemSet) {
        CreateArchiveDialogFragment.show(files, this)
    }

    override fun archive(
        files: FileItemSet,
        name: String,
        format: Int,
        filter: Int,
        password: String?
    ) {
        val archiveFolder = getArchiveFolder(files)
        val archiveFile = archiveFolder.resolve(name)
        if (category != null) {
            // The archive will not show up in this list.
            val folderName = NavigationRootMapLiveData.valueCompat[archiveFolder]
                ?.getName(requireContext()) ?: archiveFolder.name
            showToast(getString(R.string.lf_category_archive_folder, folderName))
        }
        FileJobService.archive(
            makePathListForJob(files), archiveFile, format, filter, password, requireContext()
        )
        viewModel.selectFiles(files, false)
    }

    /** Beside the files; those from several folders go into the current one. */
    private fun getArchiveFolder(files: FileItemSet): Path =
        if (listsManyFolders) {
            SiblingNames.commonFolder(files.map { it.path }) { it.parent } ?: viewModel.currentPath
        } else {
            viewModel.currentPath
        }

    override fun isArchiveTaken(files: FileItemSet, name: String): Boolean {
        val folder = getArchiveFolder(files)
        return if (listsManyFolders && folder.isLinuxPath) {
            folder.resolve(name).toFile().exists()
        } else {
            hasFileWithName(name)
        }
    }

    private fun shareFiles(files: FileItemSet) {
        shareFiles(files.map { it.path }, files.map { it.mimeType })
        viewModel.selectFiles(files, false)
    }

    private fun selectAllFiles() {
        adapter.selectAllFiles()
    }

    private fun onPasteStateChanged(pasteState: PasteState) {
        updateSearchHint()
        val searchState = viewModel.searchState
        if (searchState.movedFolders != null && !viewModel.isChoosingDestination) {
            // Nothing waits any more, so the search is for files again.
            viewModel.search(searchState.query)
        }
        updateBottomToolbar()
    }

    private fun updateBottomToolbar() {
        val pickOptions = viewModel.pickOptions
        if (pickOptions != null) {
            bottomActionMode.setMenuResource(R.menu.file_list_pick_bottom)
            val menu = bottomActionMode.menu
            when (pickOptions.mode) {
                PickOptions.Mode.CREATE_FILE -> {
                    bottomActionMode.title = null
                    binding.bottomCreateFileNameEdit.isVisible = true
                    val createMenuItem = menu.findItem(R.id.action_create)
                    binding.bottomCreateFileNameEdit.setOnEditorConfirmActionListener {
                        onBottomActionModeMenuItemClicked(createMenuItem)
                    }
                    if (!viewModel.isCreateFileNameEditInitialized) {
                        val fileName = pickOptions.fileName!!
                        binding.bottomCreateFileNameEdit.setText(fileName)
                        binding.bottomCreateFileNameEdit.setSelection(
                            0, fileName.asFileName().baseName.length
                        )
                        binding.bottomCreateFileNameEdit.requestFocus()
                        viewModel.isCreateFileNameEditInitialized = true
                    }
                    menu.findItem(R.id.action_open).isVisible = false
                    createMenuItem.isVisible = true
                }
                PickOptions.Mode.OPEN_DIRECTORY -> {
                    val path = viewModel.currentPath
                    val navigationRoot = NavigationRootMapLiveData.valueCompat[path]
                    val name = navigationRoot?.getName(requireContext()) ?: path.name
                    bottomActionMode.title =
                        getString(R.string.file_list_open_current_directory_format, name)
                    binding.bottomCreateFileNameEdit.isVisible = false
                    menu.findItem(R.id.action_open).isVisible = true
                    menu.findItem(R.id.action_create).isVisible = false
                }
                else -> {
                    if (bottomActionMode.isActive) {
                        bottomActionMode.finish()
                    }
                    return
                }
            }
        } else {
            updatePasteBubble()
            return
        }
        if (!bottomActionMode.isActive) {
            shell.setPillVisible(false)
            bottomActionMode.start(object : ToolbarActionMode.Callback {
                override fun onToolbarNavigationIconClicked(toolbarActionMode: ToolbarActionMode) {
                    onBottomToolbarNavigationIconClicked()
                }

                override fun onToolbarActionModeMenuItemClicked(
                    toolbarActionMode: ToolbarActionMode,
                    item: MenuItem
                ): Boolean = onBottomActionModeMenuItemClicked(item)

                override fun onToolbarActionModeFinished(toolbarActionMode: ToolbarActionMode) {
                    onBottomActionModeFinished()
                }
            })
        }
    }

    /** Waiting files get a small bubble in the add button's place instead of a full bottom bar. */
    private fun updatePasteBubble() {
        if (viewModel.pickOptions != null || category != null) {
            return
        }
        val pasteState = viewModel.pasteState
        val files = pasteState.files
        if (viewModel.selectedFiles.isNotEmpty()) {
            pasteBubble?.hide()
            return
        }
        if (files.isEmpty()) {
            pasteBubble?.takeIf { it.isShown }?.let {
                it.hide()
                if (!viewModel.isSearchViewExpanded) {
                    binding.speedDialView.show()
                }
            }
            return
        }
        val bubble = pasteBubble ?: PasteBubble(
            binding.speedDialView.parent as FrameLayout, binding.root,
            onCancel = { viewModel.clearPasteState() },
            onNewFolder = { showCreateDirectoryDialog() },
            onPaste = { pasteFiles(currentPath) }
        ).also { pasteBubble = it }
        val label = when {
            files.all { it.path.isArchivePath } ->
                getString(R.string.file_list_paste_action_extract_here)
            pasteState.copy -> getString(R.string.lf_paste_count, files.size)
            else -> getString(R.string.lf_move_count, files.size)
        }
        // Results come from many folders, so one has to be opened before pasting into it.
        bubble.show(
            label,
            !viewModel.currentPath.fileSystem.isReadOnly && !viewModel.searchState.isSearching
        )
        binding.speedDialView.hide()
    }

    private fun onBottomToolbarNavigationIconClicked() {
        val pickOptions = viewModel.pickOptions
        if (pickOptions != null) {
            requireActivity().finish()
        } else {
            bottomActionMode.finish()
        }
    }

    private fun onBottomActionModeMenuItemClicked(item: MenuItem): Boolean =
        when (item.itemId) {
            R.id.action_open -> {
                pickPaths(linkedSetOf(viewModel.currentPath))
                true
            }
            R.id.action_create -> {
                val fileName = binding.bottomCreateFileNameEdit.text.toString()
                if (fileName.isEmpty()) {
                    showToast(R.string.file_list_create_file_name_error_empty)
                } else if (fileName.asFileNameOrNull() == null) {
                    showToast(R.string.file_list_create_file_name_error_invalid)
                } else {
                    val file = getFileWithName(fileName)
                    if (file != null) {
                        confirmReplaceFile(file, false)
                    } else {
                        val path = viewModel.currentPath.resolve(fileName)
                        pickPaths(linkedSetOf(path))
                    }
                }
                true
            }
            R.id.action_paste -> {
                pasteFiles(currentPath)
                true
            }
            else -> false
        }

    private fun onBottomActionModeFinished() {
        shell.setPillVisible(true)
        val pickOptions = viewModel.pickOptions
        if (pickOptions == null) {
            viewModel.clearPasteState()
        }
    }

    private fun pasteFiles(targetDirectory: Path) {
        if (category != null) {
            return
        }
        val pasteState = viewModel.pasteState
        if (viewModel.pasteState.copy) {
            FileJobService.copy(
                makePathListForJob(pasteState.files), targetDirectory, requireContext()
            )
        } else {
            val sources = makeOutermostPathListForJob(pasteState.files)
            // A moved file keeps both of its times. One that fails to move is not listed, as only
            // files that are there are.
            pasteState.files.filterNot { it.attributesNoFollowLinks.isDirectory }.forEach {
                TouchedFiles.record(targetDirectory.resolve(it.path.fileName))
            }
            FileJobService.move(sources, targetDirectory, requireContext())
        }
        viewModel.clearPasteState()
    }

    private fun makePathListForJob(files: FileItemSet): List<Path> =
        files.map { it.path }.sortedBy { it.toUri() }

    /** Files inside a folder that is there too go along with it, and are gone by their turn. */
    private fun makeOutermostPathListForJob(files: FileItemSet): List<Path> =
        OutermostItems.of(makePathListForJob(files)) { it.parent }

    private fun onFileNameEllipsizeChanged(fileNameEllipsize: TextUtils.TruncateAt) {
        adapter.nameEllipsize = fileNameEllipsize
    }

    override fun clearSelectedFiles() {
        viewModel.clearSelectedFiles()
    }

    override fun selectFile(file: FileItem, selected: Boolean) {
        viewModel.selectFile(file, selected)
    }

    override fun startDragSelect(position: Int) {
        dragSelect.start(position)
    }

    override fun selectFiles(files: FileItemSet, selected: Boolean) {
        viewModel.selectFiles(files, selected)
    }

    override fun tapFile(file: FileItem) {
        rememberSearch()
        val action = PreviewPolicy.tapAction(
            isDirectory = file.attributes.isDirectory,
            opensInApp = file.isListable && !file.mimeType.isApk,
            isPicking = viewModel.pickOptions != null,
            isPaneShown = previewPane.isShown,
            isPreviewed = previewViewModel.file?.path == file.path
        )
        when (action) {
            TapAction.OPEN -> openFile(file)
            TapAction.PREVIEW_IN_PANE -> setPreviewedFile(file)
            TapAction.PREVIEW_IN_SHEET -> {
                val sheet = childFragmentManager.fragments
                    .filterIsInstance<PreviewDialogFragment>().firstOrNull()
                if (sheet == null) {
                    PreviewDialogFragment.show(file, true, this, SystemClock.uptimeMillis())
                } else if (sheet.isShowing(file)) {
                    // The second tap of a double tap came before the sheet could take it.
                    sheet.openFile(file)
                }
            }
        }
    }

    override fun previewFile(file: FileItem) {
        PreviewDialogFragment.show(file, viewModel.pickOptions == null, this)
    }

    // From the adapter, which has them in the order they are shown.
    override val previewFiles: List<FileItem>
        get() = if (this::adapter.isInitialized) {
            (0..<adapter.itemCount).map { adapter.getItem(it) }
                .filterNot { it.attributes.isDirectory }
        } else {
            emptyList()
        }

    override fun showFolderColorDialog(file: FileItem) {
        FolderColorDialogFragment.show(listOf(file.path), this)
    }

    override fun openFile(file: FileItem) {
        rememberSearch()
        val pickOptions = viewModel.pickOptions
        if (pickOptions != null) {
            if (file.attributes.isDirectory) {
                navigateTo(file.path)
            } else {
                when (pickOptions.mode) {
                    PickOptions.Mode.OPEN_FILE -> pickFiles(fileItemSetOf(file))
                    PickOptions.Mode.CREATE_FILE -> confirmReplaceFile(file)
                    PickOptions.Mode.OPEN_DIRECTORY -> {}
                }
            }
            return
        }
        if (file.mimeType.isApk) {
            openApk(file)
            return
        }
        if (file.isListable) {
            navigateTo(file.listablePath)
            return
        }
        openFileWithIntent(file, false)
    }

    private fun openApk(file: FileItem) {
        if (file.isListable
            && Settings.OPEN_APK_DEFAULT_ACTION.valueCompat == OpenApkDefaultAction.VIEW) {
            viewApk(file)
        } else {
            // Shows what it is first, with a button to install it.
            PreviewDialogFragment.show(file, true, this)
        }
    }

    override fun installApk(file: FileItem) {
        val path = file.path
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            if (!path.isArchivePath) path.fileProviderUri else null
        } else {
            // PackageInstaller only supports file URI before N.
            if (path.isLinuxPath) Uri.fromFile(path.toFile()) else null
        }
        if (uri != null) {
            startActivitySafe(uri.createInstallPackageIntent())
        } else {
            FileJobService.installApk(path, requireContext())
        }
    }

    override fun viewApk(file: FileItem) {
        navigateTo(file.listablePath)
    }

    override fun openFileWith(file: FileItem) {
        openFileWithIntent(file, true)
    }

    private fun openFileWithIntent(file: FileItem, withChooser: Boolean) {
        val path = file.path
        val mimeType = file.mimeType
        TouchedFiles.record(path)
        if (path.isArchivePath) {
            FileJobService.open(path, mimeType, withChooser, requireContext())
        } else {
            val intent = path.fileProviderUri.createViewIntent(mimeType)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                .apply {
                    extraPath = path
                    maybeAddImageViewerActivityExtras(this, path, mimeType)
                }
                .let {
                    if (withChooser) {
                        it.withChooser(
                            EditFileActivity::class.createIntent()
                                .putArgs(EditFileActivity.Args(path, mimeType)),
                            OpenFileAsDialogActivity::class.createIntent()
                                .putArgs(OpenFileAsDialogFragment.Args(path))
                        )
                    } else {
                        it
                    }
                }
            startActivitySafe(intent)
        }
    }

    private fun maybeAddImageViewerActivityExtras(intent: Intent, path: Path, mimeType: MimeType) {
        if (!mimeType.isImage) {
            return
        }
        var paths = mutableListOf<Path>()
        // We need the ordered list from our adapter instead of the list from FileListLiveData.
        for (index in 0..<adapter.itemCount) {
            val file = adapter.getItem(index)
            val filePath = file.path
            if (file.mimeType.isImage || filePath == path) {
                paths.add(filePath)
            }
        }
        var position = paths.indexOf(path)
        if (position == -1) {
            return
        }
        // HACK: Don't send too many paths to avoid TransactionTooLargeException.
        if (paths.size > IMAGE_VIEWER_ACTIVITY_PATH_LIST_SIZE_MAX) {
            val start = (position - IMAGE_VIEWER_ACTIVITY_PATH_LIST_SIZE_MAX / 2)
                .coerceIn(0, paths.size - IMAGE_VIEWER_ACTIVITY_PATH_LIST_SIZE_MAX)
            paths = paths.subList(start, start + IMAGE_VIEWER_ACTIVITY_PATH_LIST_SIZE_MAX)
            position -= start
        }
        ImageViewerActivity.putExtras(intent, paths, position)
    }

    override fun cutFile(file: FileItem) {
        cutFiles(fileItemSetOf(file))
    }

    override fun copyFile(file: FileItem) {
        copyFiles(fileItemSetOf(file))
    }

    override fun confirmDeleteFile(file: FileItem) {
        confirmDeleteFiles(fileItemSetOf(file))
    }

    override fun showRenameFileDialog(file: FileItem) {
        RenameFileDialogFragment.show(file, this)
    }

    override fun hasFileWithName(name: String): Boolean =
        if (viewModel.isFileView && currentPath.isLinuxPath) {
            currentPath.resolve(name).toFile().exists()
        } else {
            getFileWithName(name) != null
        }

    /** The files shown come from many folders, so the list does not tell which names are taken. */
    private val listsManyFolders: Boolean
        get() = category != null || viewModel.searchState.isSearching || viewModel.isFileView

    override fun isRenameTaken(file: FileItem, newName: String): Boolean =
        if (listsManyFolders && file.path.isLinuxPath) {
            SiblingNames.isRenameTaken(file.path.toFile(), newName)
        } else {
            hasFileWithName(newName)
        }

    private fun getFileWithName(name: String): FileItem? {
        val fileListData = viewModel.fileListStateful
        if (fileListData !is Success) {
            return null
        }
        return fileListData.value.find { it.name == name }
    }

    override fun renameFile(file: FileItem, newName: String) {
        if (!file.attributesNoFollowLinks.isDirectory) {
            TouchedFiles.record(file.path.resolveSibling(newName))
        }
        FileJobService.rename(file.path, newName, requireContext())
        viewModel.selectFile(file, false)
        keyboard.follow(file.path, file.path.resolveSibling(newName))
    }

    override fun extractFile(file: FileItem) {
        copyFile(file.createDummyArchiveRoot())
    }

    override fun showCreateArchiveDialog(file: FileItem) {
        showCreateArchiveDialog(fileItemSetOf(file))
    }

    override fun shareFile(file: FileItem) {
        shareFile(file.path, file.mimeType)
    }

    private fun shareFile(path: Path, mimeType: MimeType) {
        shareFiles(listOf(path), listOf(mimeType))
    }

    private fun shareFiles(paths: List<Path>, mimeTypes: List<MimeType>) {
        val uris = paths.map { it.fileProviderUri }
        val intent = uris.createSendStreamIntent(mimeTypes)
            .withChooser()
        startActivitySafe(intent)
    }

    override fun copyPath(file: FileItem) {
        copyPath(file.path)
    }

    override fun addBookmark(file: FileItem) {
        addBookmark(file.path)
    }

    /** The search page is an activity of its own, without the Sync tab. */
    override val canSyncFolders: Boolean
        get() = activity is ShellActivity

    override fun syncFolder(file: FileItem) {
        // As in navigateTo: a search left open would keep the dock hidden on the other tab.
        collapseSearchView()
        (activity as? ShellActivity)?.syncFolder(file.path)
    }

    override fun openFileTool(itemId: Int, file: FileItem) {
        FileTools.open(itemId, listOf(file), requireContext())
    }

    override fun convertImage(file: FileItem) {
        ImageConvertDialogFragment.show(listOf(file.path), this)
    }

    override fun changePdfPassword(file: FileItem) {
        PdfPasswordDialogFragment.show(file.path, this)
    }

    private fun scanToPdf() {
        FileTools.scan(viewModel.currentPath, requireContext())
    }

    override fun addFavorite(file: FileItem) {
        FavoriteFolders.add(listOf(file.path))
        showToast(R.string.file_add_favorite_success)
    }

    private fun addBookmark() {
        addBookmark(currentPath)
    }

    private fun addBookmark(path: Path) {
        BookmarkDirectories.add(BookmarkDirectory(null, path))
        showToast(R.string.file_add_bookmark_success)
    }

    override fun createShortcut(file: FileItem) {
        createShortcut(file.path, file.mimeType)
    }

    private fun createShortcut() {
        createShortcut(currentPath, MimeType.DIRECTORY)
    }

    private fun createShortcut(path: Path, mimeType: MimeType) {
        // The storage root is named "0" on disk.
        val label = NavigationRootMapLiveData.valueCompat[path]?.getName(requireContext())
            ?: path.name
        FileShortcuts.pin(requireContext(), path, mimeType, label)
    }

    override fun showPropertiesDialog(file: FileItem) {
        LfPropertiesDialogFragment.show(file, this)
    }

    private fun showCreateFileDialog() {
        if (category != null) {
            return
        }
        CreateFileDialogFragment.show(this)
    }

    override fun createFile(name: String) {
        val path = currentPath.resolve(name)
        FileJobService.create(path, false, requireContext())
    }

    private fun showCreateDirectoryDialog() {
        if (category != null) {
            return
        }
        CreateDirectoryDialogFragment.show(this)
    }

    /** A folder made while choosing one is almost always the one wanted. */
    private fun createAndOpenDirectory(path: Path) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { Files.createDirectory(path) }
            } catch (e: IOException) {
                showToast(e.toString())
                return@launch
            }
            navigateTo(path)
        }
    }

    override fun createDirectory(name: String) {
        val path = currentPath.resolve(name)
        if (viewModel.pickOptions?.mode == PickOptions.Mode.OPEN_DIRECTORY) {
            createAndOpenDirectory(path)
            return
        }
        FileJobService.create(path, true, requireContext())
        // As in Explorer, the new folder is under the cursor when it appears.
        keyboard.follow(null, path)
        // The new folder would not show among files only.
        setFileView(false)
    }

    // These are also what the shell (sidebar / Home locations list) calls to navigate.
    val currentPath: Path
        get() = viewModel.currentPath

    fun navigateToRoot(path: Path) {
        collapseSearchView()
        viewModel.resetTo(path)
    }

    fun navigateToDefaultRoot() {
        navigateToRoot(Settings.FILE_LIST_DEFAULT_DIRECTORY.valueCompat)
    }

    fun observeCurrentPath(owner: LifecycleOwner, observer: (Path) -> Unit) {
        viewModel.currentPathLiveData.observe(owner, observer)
    }

    private fun ensureStorageAccess() {
        if (viewModel.isStorageAccessRequested) {
            return
        }
        if (Environment::class.supportsExternalStorageManager()) {
            if (!Environment.isExternalStorageManager()) {
                ShowRequestAllFilesAccessRationaleDialogFragment.show(this)
                viewModel.isStorageAccessRequested = true
            }
        } else if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            if (shouldShowRequestPermissionRationale(
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                )) {
                ShowRequestStoragePermissionRationaleDialogFragment.show(this)
            } else {
                requestStoragePermission()
            }
            viewModel.isStorageAccessRequested = true
        }
    }

    override fun onShowRequestAllFilesAccessRationaleResult(shouldRequest: Boolean) {
        if (shouldRequest) {
            requestAllFilesAccess()
        } else {
            viewModel.isStorageAccessRequested = false
            // This isn't an onActivityResult() callback so it's not delivered before calling
            // onResume(), and we need to do this manually.
            ensureNotificationPermission()
        }
    }

    private fun requestAllFilesAccess() {
        requestAllFilesAccessLauncher.launch(Unit)
    }

    private fun onRequestAllFilesAccessResult(isGranted: Boolean) {
        viewModel.isStorageAccessRequested = false
        if (isGranted) {
            refresh()
        }
    }

    override fun onShowRequestStoragePermissionRationaleResult(shouldRequest: Boolean) {
        if (shouldRequest) {
            requestStoragePermission()
        } else {
            viewModel.isStorageAccessRequested = false
        }
    }

    private fun requestStoragePermission() {
        requestStoragePermissionLauncher.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    private fun onRequestStoragePermissionResult(isGranted: Boolean) {
        if (isGranted) {
            viewModel.isStorageAccessRequested = false
            refresh()
        } else if (shouldShowRequestPermissionRationale(
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE
        )) {
            ShowRequestStoragePermissionRationaleDialogFragment.show(this)
        } else {
            ShowRequestStoragePermissionInSettingsRationaleDialogFragment.show(this)
        }
    }

    override fun onShowRequestStoragePermissionInSettingsRationaleResult(shouldRequest: Boolean) {
        if (shouldRequest) {
            requestStoragePermissionInSettings()
        } else {
            viewModel.isStorageAccessRequested = false
        }
    }

    private fun requestStoragePermissionInSettings() {
        requestStoragePermissionInSettingsLauncher.launch(Unit)
    }

    private fun onRequestStoragePermissionInSettingsResult(isGranted: Boolean) {
        viewModel.isStorageAccessRequested = false
        if (isGranted) {
            refresh()
        }
    }

    private fun ensureNotificationPermission() {
        if (viewModel.isNotificationPermissionRequested) {
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED) {
                if (shouldShowRequestPermissionRationale(
                        android.Manifest.permission.POST_NOTIFICATIONS
                    )) {
                    ShowRequestNotificationPermissionRationaleDialogFragment.show(this)
                } else {
                    requestNotificationPermission()
                }
                viewModel.isNotificationPermissionRequested = true
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun onShowRequestNotificationPermissionRationaleResult(shouldRequest: Boolean) {
        if (shouldRequest) {
            requestNotificationPermission()
        } else {
            viewModel.isNotificationPermissionRequested = false
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun requestNotificationPermission() {
        requestNotificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun onRequestNotificationPermissionResult(isGranted: Boolean) {
        if (isGranted) {
            viewModel.isNotificationPermissionRequested = false
        } else if (shouldShowRequestPermissionRationale(
            android.Manifest.permission.POST_NOTIFICATIONS
        )) {
            ShowRequestNotificationPermissionRationaleDialogFragment.show(this)
        } else {
            ShowRequestNotificationPermissionInSettingsRationaleDialogFragment.show(this)
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun onShowRequestNotificationPermissionInSettingsRationaleResult(
        shouldRequest: Boolean
    ) {
        if (shouldRequest) {
            requestNotificationPermissionInSettings()
        } else {
            viewModel.isNotificationPermissionRequested = false
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun requestNotificationPermissionInSettings() {
        requestNotificationPermissionInSettingsLauncher.launch(Unit)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun onRequestNotificationPermissionInSettingsResult(isGranted: Boolean) {
        if (isGranted) {
            viewModel.isNotificationPermissionRequested = false
        }
    }

    companion object {
        private const val ACTION_VIEW_DOWNLOADS =
            "me.zhanghai.android.files.intent.action.VIEW_DOWNLOADS"

        private const val IMAGE_VIEWER_ACTIVITY_PATH_LIST_SIZE_MAX = 1000

        private const val CURSOR_PREVIEW_DELAY_MS = 120L

        // The picker's own actions; the rest of its menu is about the one selected file.
        private val PICK_IDS =
            setOf(R.id.action_open, R.id.action_create, R.id.action_select_all)
    }

    private class RequestAllFilesAccessContract : ActivityResultContract<Unit, Boolean>() {
        @RequiresApi(Build.VERSION_CODES.R)
        override fun createIntent(context: Context, input: Unit): Intent =
            Environment::class.createManageAppAllFilesAccessPermissionIntent(context.packageName)

        @RequiresApi(Build.VERSION_CODES.R)
        override fun parseResult(resultCode: Int, intent: Intent?): Boolean =
            Environment.isExternalStorageManager()
    }

    private class RequestPermissionInSettingsContract(private val permissionName: String)
        : ActivityResultContract<Unit, Boolean>() {
        override fun createIntent(context: Context, input: Unit): Intent =
            Intent(
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )

        override fun parseResult(resultCode: Int, intent: Intent?): Boolean =
            application.checkSelfPermissionCompat(permissionName) ==
                PackageManager.PERMISSION_GRANTED
    }

    @Parcelize
    class Args(val intent: Intent, val category: FileCategory? = null) : ParcelableArgs

    private class Binding private constructor(
        val root: View,
        val persistentBarLayout: PersistentBarLayout,
        val appBarLayout: CoordinatorAppBarLayout,
        val toolbar: Toolbar,
        val overlayToolbar: Toolbar,
        val breadcrumbLayout: BreadcrumbLayout,
        val contentLayout: ViewGroup,
        val progress: ProgressBar,
        val errorText: TextView,
        val emptyView: View,
        val swipeRefreshLayout: SwipeRefreshLayout,
        val recyclerView: RecyclerView,
        val bottomBarLayout: ViewGroup,
        val bottomToolbar: Toolbar,
        val bottomCreateFileNameEdit: EditText,
        val speedDialView: SpeedDialView
    ) {
        companion object {
            fun inflate(
                inflater: LayoutInflater,
                root: ViewGroup?,
                attachToRoot: Boolean
            ): Binding {
                val binding = FileListFragmentBinding.inflate(inflater, root, attachToRoot)
                val bindingRoot = binding.root
                val includeBinding = FileListFragmentIncludeBinding.bind(bindingRoot)
                val appBarBinding = FileListFragmentAppBarIncludeBinding.bind(bindingRoot)
                val contentBinding = FileListFragmentContentIncludeBinding.bind(bindingRoot)
                val bottomBarBinding = FileListFragmentBottomBarIncludeBinding.bind(bindingRoot)
                val speedDialBinding = FileListFragmentSpeedDialIncludeBinding.bind(bindingRoot)
                return Binding(
                    bindingRoot, includeBinding.persistentBarLayout, appBarBinding.appBarLayout,
                    appBarBinding.toolbar, appBarBinding.overlayToolbar,
                    appBarBinding.breadcrumbLayout, contentBinding.contentLayout,
                    contentBinding.progress, contentBinding.errorText, contentBinding.emptyView,
                    contentBinding.swipeRefreshLayout, contentBinding.recyclerView,
                    bottomBarBinding.bottomBarLayout, bottomBarBinding.bottomToolbar,
                    bottomBarBinding.bottomCreateFileNameEdit, speedDialBinding.speedDialView
                )
            }
        }
    }

    private class MenuBinding private constructor(
        val menu: Menu,
        val searchItem: MenuItem,
        val viewSortItem: MenuItem,
        val viewListItem: MenuItem,
        val viewGridItem: MenuItem,
        val resetTileSizeItem: MenuItem,
        val sortByNameItem: MenuItem,
        val sortByTypeItem: MenuItem,
        val sortBySizeItem: MenuItem,
        val sortByLastModifiedItem: MenuItem,
        val sortOrderAscendingItem: MenuItem,
        val sortDirectoriesFirstItem: MenuItem,
        val viewSortPathSpecificItem: MenuItem,
        val selectAllItem: MenuItem,
        val showHiddenFilesItem: MenuItem
    ) {
        companion object {
            fun inflate(menu: Menu, inflater: MenuInflater): MenuBinding {
                inflater.inflate(R.menu.file_list, menu)
                return MenuBinding(
                    menu, menu.findItem(R.id.action_search), menu.findItem(R.id.action_view_sort),
                    menu.findItem(R.id.action_view_list), menu.findItem(R.id.action_view_grid),
                    menu.findItem(R.id.action_reset_tile_size),
                    menu.findItem(R.id.action_sort_by_name),
                    menu.findItem(R.id.action_sort_by_type),
                    menu.findItem(R.id.action_sort_by_size),
                    menu.findItem(R.id.action_sort_by_last_modified),
                    menu.findItem(R.id.action_sort_order_ascending),
                    menu.findItem(R.id.action_sort_directories_first),
                    menu.findItem(R.id.action_view_sort_path_specific),
                    menu.findItem(R.id.action_select_all),
                    menu.findItem(R.id.action_show_hidden_files)
                )
            }
        }
    }
}
