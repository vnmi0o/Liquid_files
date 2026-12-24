/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.text.TextUtils
import android.text.format.DateUtils
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import coil.load
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import java8.nio.file.Path
import java8.nio.file.attribute.BasicFileAttributes
import java8.nio.file.attribute.FileTime
import me.zhanghai.android.fastscroll.PopupTextProvider
import me.zhanghai.android.files.R
import me.zhanghai.android.files.coil.AppIconPackageName
import me.zhanghai.android.files.coil.MediaDurations
import me.zhanghai.android.files.coil.ThumbnailCache
import me.zhanghai.android.files.compat.getColorCompat
import me.zhanghai.android.files.compat.isSingleLineCompat
import me.zhanghai.android.files.databinding.FileItemGridBinding
import me.zhanghai.android.files.databinding.FileItemListBinding
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.fileSize
import me.zhanghai.android.files.file.formatShort
import me.zhanghai.android.files.file.iconRes
import me.zhanghai.android.files.home.CategoryColors
import me.zhanghai.android.files.navigation.NavigationRootMapLiveData
import me.zhanghai.android.files.file.isApk
import me.zhanghai.android.files.file.isAudio
import me.zhanghai.android.files.file.isPdf
import me.zhanghai.android.files.file.isVideo
import me.zhanghai.android.files.filelist.FileItemMenu.items
import me.zhanghai.android.files.provider.common.isEncrypted
import me.zhanghai.android.files.selection.SelectionChange
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.ui.AnimatedListAdapter
import me.zhanghai.android.files.ui.CheckableForegroundLinearLayout
import me.zhanghai.android.files.ui.CheckableItemBackground
import me.zhanghai.android.files.folderstyle.FolderStyles
import me.zhanghai.android.files.util.dpToDimensionPixelSize
import me.zhanghai.android.files.util.getDimensionPixelSize
import me.zhanghai.android.files.util.layoutInflater
import me.zhanghai.android.files.util.valueCompat
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

class FileListAdapter(
    private val listener: Listener
) : AnimatedListAdapter<FileItem, FileListAdapter.ViewHolder>(CALLBACK), PopupTextProvider {
    private var isSearching = false

    // The folder being searched; results say where they are relative to it.
    private var searchRoot: Path? = null

    /** Rows say which folder their file is in, as search results do. */
    var showsLocation = false

    /** For a list with an order of its own. */
    var createComparator: (FileSortOptions) -> Comparator<FileItem> = { it.createComparator() }

    private lateinit var _viewType: FileViewType
    var viewType: FileViewType
        get() = _viewType
        set(value) {
            _viewType = value
            preloader.clear()
            if (!isSearching) {
                super.replace(list, true)
            }
        }

    private lateinit var _sortOptions: FileSortOptions
    var sortOptions: FileSortOptions
        get() = _sortOptions
        set(value) {
            _sortOptions = value
            if (!isSearching) {
                val sortedList = list.sortedWith(createComparator(value))
                super.replace(sortedList, true)
                rebuildFilePositionMap()
            }
        }

    var pickOptions: PickOptions? = null
        set(value) {
            field = value
            notifyItemRangeChanged(0, itemCount, PAYLOAD_STATE_CHANGED)
        }

    private val selectedFiles = fileItemSetOf()

    private var accessibilityMenu: Menu? = null

    private val filePositionMap = mutableMapOf<Path, Int>()

    private var recyclerView: RecyclerView? = null
    private var gridColumns = 1
    private var gridTileWidth = 0
    private var gridThumbnailWidth = FileGridMath.thumbnailWidth(0)
    private val sharpenRunnable = Runnable { sharpenThumbnails() }
    private val preloader = ThumbnailPreloader(::createPreloadRequest)

    private lateinit var _nameEllipsize: TextUtils.TruncateAt
    var nameEllipsize: TextUtils.TruncateAt
        get() = _nameEllipsize
        set(value) {
            _nameEllipsize = value
            notifyItemRangeChanged(0, itemCount, PAYLOAD_STATE_CHANGED)
        }

    /** In pixels; null for two-line rows. Rows with columns have a view type of their own. */
    var columnWidths: FileColumnWidths? = null
        set(value) {
            if (field == value) {
                return
            }
            field = value
            notifyDataSetChanged()
        }

    /** The file shown in the preview pane, whose row is marked. */
    var previewedPath: Path? = null
        set(value) {
            if (field == value) {
                return
            }
            val previous = field
            field = value
            for (path in listOfNotNull(previous, value)) {
                filePositionMap[path]?.let { notifyItemChanged(it, PAYLOAD_STATE_CHANGED) }
            }
        }

    fun replaceSelectedFiles(files: FileItemSet) {
        val changedFiles = fileItemSetOf()
        val iterator = selectedFiles.iterator()
        while (iterator.hasNext()) {
            val file = iterator.next()
            if (file !in files) {
                iterator.remove()
                changedFiles.add(file)
            }
        }
        for (file in files) {
            if (file !in selectedFiles) {
                selectedFiles.add(file)
                changedFiles.add(file)
            }
        }
        for (file in changedFiles) {
            val position = filePositionMap[file.path]
            position?.let { notifyItemChanged(it, PAYLOAD_STATE_CHANGED) }
        }
    }

    fun isPositionSelected(position: Int): Boolean = getItem(position) in selectedFiles

    fun applyDragSelection(change: SelectionChange) {
        selectPositions(change.select, true)
        selectPositions(change.deselect, false)
    }

    private fun selectPositions(positions: List<Int>, selected: Boolean) {
        val files = fileItemSetOf()
        positions.map { getItem(it) }.filter { isFileSelectable(it) }.forEach { files.add(it) }
        if (files.isNotEmpty()) {
            listener.selectFiles(files, selected)
        }
    }

    fun selectFile(file: FileItem) {
        if (!isFileSelectable(file)) {
            return
        }
        val selected = file in selectedFiles
        val pickOptions = pickOptions
        if (!selected && pickOptions != null && !pickOptions.allowMultiple) {
            listener.clearSelectedFiles()
        }
        listener.selectFile(file, !selected)
    }

    fun selectAllFiles() {
        val files = fileItemSetOf()
        for (index in 0..<itemCount) {
            val file = getItem(index)
            if (isFileSelectable(file)) {
                files.add(file)
            }
        }
        listener.selectFiles(files, true)
    }

    fun areAllFilesSelected(selected: FileItemSet): Boolean =
        (0..<itemCount).map { getItem(it) }
            .filter { isFileSelectable(it) }
            .all { it in selected }

    fun isFileSelectable(file: FileItem): Boolean {
        val pickOptions = pickOptions ?: return true
        return when (pickOptions.mode) {
            PickOptions.Mode.OPEN_FILE, PickOptions.Mode.CREATE_FILE ->
                !file.attributes.isDirectory &&
                    pickOptions.mimeTypes.any { it.match(file.mimeType) }
            PickOptions.Mode.OPEN_DIRECTORY -> file.attributes.isDirectory
        }
    }

    override fun clear() {
        super.clear()

        rebuildFilePositionMap()
    }

    @Deprecated("", ReplaceWith("replaceListAndSearching(list, searching)"))
    override fun replace(list: List<FileItem>, clear: Boolean) {
        throw UnsupportedOperationException()
    }

    fun replaceListAndIsSearching(list: List<FileItem>, isSearching: Boolean) {
        val searchRoot = if (isSearching || showsLocation) {
            (listener as? FileListFragment)?.currentPath
        } else {
            null
        }
        val clear = this.isSearching != isSearching || this.searchRoot != searchRoot
        this.isSearching = isSearching
        this.searchRoot = searchRoot
        val sortedList = if (!isSearching) list.sortedWith(createComparator(sortOptions)) else list
        super.replace(sortedList, clear)
        rebuildFilePositionMap()
        prefetchThumbnails()
    }

    private fun prefetchThumbnails() {
        val recyclerView = recyclerView ?: return
        // Not for other storage, where each picture means reading the whole file over again.
        if (itemCount > 0 && getItem(0).path.isLinuxPath) {
            preloader.prefetch(recyclerView)
        }
    }

    private fun rebuildFilePositionMap() {
        preloader.clear()
        recyclerView?.let { preloader.stopPrefetch(it) }
        filePositionMap.clear()
        for (index in 0..<itemCount) {
            val file = getItem(index)
            filePositionMap[file.path] = index
        }
    }

    override fun getItemViewType(position: Int): Int =
        if (viewType == FileViewType.LIST && columnWidths != null) {
            VIEW_TYPE_COLUMNS
        } else {
            viewType.ordinal
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val hasColumns = viewType == VIEW_TYPE_COLUMNS
        val viewType = if (hasColumns) FileViewType.LIST else FileViewType.entries[viewType]
        val inflater = parent.context.layoutInflater
        val holder = when (viewType) {
            FileViewType.LIST -> ViewHolder(FileItemListBinding.inflate(inflater, parent, false))
            FileViewType.GRID -> ViewHolder(FileItemGridBinding.inflate(inflater, parent, false))
        }
        return holder.apply {
            if (hasColumns) {
                columnCells = FileColumnCells(itemLayout)
            }
            itemLayout.background = createItemBackground(viewType, parent.context)
            ViewCompat.setAccessibilityDelegate(itemLayout, AccessibilityDelegate(this))
            setListeners(this)
        }
    }

    // The file of the last binding may have been replaced by one that looks the same.
    private fun currentFile(holder: ViewHolder): FileItem =
        holder.bindingAdapterPosition.takeIf { it in 0..<itemCount }?.let { getItem(it) }
            ?: holder.file

    private fun setListeners(holder: ViewHolder) {
        holder.itemLayout.apply {
            setOnClickListener {
                val file = currentFile(holder)
                if (selectedFiles.isEmpty()) {
                    listener.tapFile(file)
                } else {
                    selectFile(file)
                }
            }
            setOnLongClickListener {
                val file = currentFile(holder)
                if (pickOptions?.allowMultiple != false && isFileSelectable(file)) {
                    if (file !in selectedFiles) {
                        selectFile(file)
                    }
                    listener.startDragSelect(holder.bindingAdapterPosition)
                } else if (selectedFiles.isEmpty()) {
                    selectFile(file)
                } else {
                    listener.openFile(file)
                }
                true
            }
            // A right click, where there is a mouse.
            setOnContextClickListener {
                val file = currentFile(holder)
                if (file !in selectedFiles) {
                    selectFile(file)
                }
                true
            }
        }
        // In the grid it only carries badges, so taps fall through to the card.
        if (!holder.isGrid) {
            holder.iconLayout.setOnClickListener { selectFile(currentFile(holder)) }
        }
    }

    /** Offers a file's menu as TalkBack actions, without going through the selection. */
    private inner class AccessibilityDelegate(
        private val holder: ViewHolder
    ) : AccessibilityDelegateCompat() {
        private val file: FileItem?
            get() = holder.bindingAdapterPosition.takeIf { it in 0..<itemCount }
                ?.let { getItem(it) }

        override fun onInitializeAccessibilityNodeInfo(
            host: View,
            info: AccessibilityNodeInfoCompat
        ) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            val file = file ?: return
            if (selectedFiles.isNotEmpty()) {
                info.isCheckable = true
                info.isChecked = file in selectedFiles
                return
            }
            if (!host.isEnabled) {
                return
            }
            if (isFileSelectable(file)) {
                info.addAction(
                    AccessibilityActionCompat(
                        AccessibilityNodeInfoCompat.ACTION_LONG_CLICK,
                        host.context.getString(R.string.select)
                    )
                )
            }
            val menu = accessibilityMenu
                ?: PopupMenu(host.context, host).apply { inflate(R.menu.file_item) }.menu
                    .also { accessibilityMenu = it }
            FileItemMenu.prepare(menu, file, pickOptions != null, listener.canSyncFolders)
            for (item in menu.items) {
                if (item.isVisible) {
                    info.addAction(AccessibilityActionCompat(item.itemId, item.title))
                }
            }
        }

        override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
            val file = file
            return (file != null && FileItemMenu.perform(action, file, listener)) ||
                super.performAccessibilityAction(host, action, args)
        }
    }

    private fun createItemBackground(viewType: FileViewType, context: Context): Drawable {
        val isGrid = viewType == FileViewType.GRID
        val previewed = StateListDrawable()
        previewed.addState(
            intArrayOf(android.R.attr.state_activated),
            GradientDrawable().apply {
                cornerRadius = context.dpToDimensionPixelSize(if (isGrid) 20 else 12).toFloat()
                setColor(context.getColorCompat(R.color.ios_fill))
            }
        )
        val checked = CheckableItemBackground.create(0f, if (isGrid) 20f else 12f, context)
        return LayerDrawable(arrayOf(previewed, checked)).apply {
            if (!isGrid) {
                val inset = context.getDimensionPixelSize(R.dimen.lf_file_row_highlight_inset)
                val gap = context.dpToDimensionPixelSize(1)
                for (index in 0..<numberOfLayers) {
                    setLayerInset(index, inset, gap, inset, gap)
                }
            }
        }
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        throw UnsupportedOperationException()
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: List<Any>) {
        val file = getItem(position)
        holder.file = file
        val isDirectory = file.attributes.isDirectory
        val isEnabled = isFileSelectable(file) || isDirectory
        holder.itemLayout.isEnabled = isEnabled
        val path = file.path
        holder.itemLayout.isActivated = path == previewedPath
        val checked = file in selectedFiles
        holder.itemLayout.isChecked = checked
        holder.nameText.apply {
            if (isSingleLineCompat) {
                val nameEllipsize = nameEllipsize
                ellipsize = nameEllipsize
                isSelected = nameEllipsize == TextUtils.TruncateAt.MARQUEE
            }
        }
        if (isDirectory) {
            FolderStyles.applyTo(holder.directoryThumbnailImage, path)
        }
        if (payloads.isNotEmpty()) {
            return
        }
        bindViewHolderAnimation(holder)
        holder.directoryThumbnailImage.isVisible = isDirectory
        bindThumbnail(holder, file)
        holder.appIconBadgeImage.apply {
            dispose()
            setImageDrawable(null)
            val appDirectoryPackageName = file.appDirectoryPackageName
            val hasAppIconBadge = appDirectoryPackageName != null
            isVisible = hasAppIconBadge
            if (hasAppIconBadge) {
                load(AppIconPackageName(appDirectoryPackageName!!))
            }
        }
        holder.badgeImage.apply {
            val badgeIconRes = if (file.attributesNoFollowLinks.isSymbolicLink) {
                if (file.isSymbolicLinkBroken) {
                    R.drawable.error_badge_icon_18dp
                } else {
                    R.drawable.symbolic_link_badge_icon_18dp
                }
            } else if (file.attributesNoFollowLinks.isEncrypted()) {
                R.drawable.encrypted_badge_icon_18dp
            } else {
                null
            }
            val hasBadge = badgeIconRes != null
            isVisible = hasBadge
            if (hasBadge) {
                setImageResource(badgeIconRes!!)
            } else {
                setImageDrawable(null)
            }
        }
        holder.nameText.text = file.name
        bindSearchLocation(holder, path)
        val columnCells = holder.columnCells
        val columnWidths = columnWidths
        if (columnCells != null && columnWidths != null) {
            columnCells.bind(file, columnWidths)
        }
        (holder.itemLayout as? FileGridCell)?.setFile(file)
        holder.descriptionText?.apply {
            text = if (columnCells != null) {
                null
            } else {
                val lastModificationTime = file.attributes.lastModifiedTime().toInstant()
                    .formatShort(context)
                if (isDirectory) {
                    lastModificationTime
                } else {
                    lastModificationTime +
                        context.getString(R.string.file_item_description_separator) +
                        file.attributes.fileSize.formatHumanReadable(context)
                }
            }
        }
    }

    /** The picture of a file, over the icon of its type until there is one. */
    private fun bindThumbnail(holder: ViewHolder, file: FileItem) {
        val path = file.path
        val attributes = file.attributes
        val thumbnailKey = path to attributes.lastModifiedTime()
        val isShown = holder.shownThumbnail == thumbnailKey
        val width = thumbnailWidth(holder.itemLayout.context)
        if (isShown && holder.thumbnailWidth >= width) {
            return
        }
        holder.thumbnailWidth = width
        val isDirectory = attributes.isDirectory
        val isAppIcon = file.mimeType.isApk
        val iconImage = holder.iconImage
        val hasThumbnail = file.hasThumbnail
        // Only grid tiles have room for an icon larger than that of a type.
        val isIconThumbnail = hasThumbnail && isAppIcon && holder.isGrid
        if (!isShown) {
            holder.shownThumbnail = null
            holder.thumbnailTile.isVisible = !isDirectory
            iconImage.dispose()
            iconImage.isVisible = !isDirectory
            if (!isDirectory) {
                val iconRes = file.mimeType.iconRes
                val iconColor =
                    CategoryColors.colorForMime(iconImage.context, file.mimeType.value)
                iconImage.setImageResource(iconRes)
                if (iconColor != null) {
                    iconImage.setColorFilter(iconColor)
                } else {
                    iconImage.clearColorFilter()
                }
                if (isIconThumbnail) {
                    iconImage.load(path to attributes) {
                        size(iconImage.context.getDimensionPixelSize(R.dimen.lf_large_app_icon_size))
                        precision(Precision.INEXACT)
                        placeholder(iconRes)
                        error(iconRes)
                        // The app's own icon keeps its own colours.
                        listener(onSuccess = { _, _ -> iconImage.clearColorFilter() })
                    }
                }
            }
            holder.durationText?.isVisible = false
            holder.extensionText?.apply {
                val extension = file.extension
                val hasLabel = !isDirectory && extension.length in 1..MAX_EXTENSION_LABEL_LENGTH
                isVisible = hasLabel
                text = if (hasLabel) extension.uppercase(Locale.ROOT) else ""
            }
        }
        holder.thumbnailImage.apply {
            // A larger picture replaces the one that is there.
            val shownDrawable = if (isShown) drawable else null
            dispose()
            val hasPicture = hasThumbnail && !isIconThumbnail
            isInvisible = !hasPicture
            if (!hasPicture) {
                setImageDrawable(null)
                return
            }
            if (holder.isGrid) {
                // A page is shown whole, as paper on the tile; its top half alone says little.
                val isPage = file.mimeType.isPdf
                scaleType =
                    if (isPage) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
                val padding = if (isPage) context.dpToDimensionPixelSize(6) else 0
                setPadding(padding, padding, padding, padding)
            }
            setImageDrawable(shownDrawable)
            load(path to attributes) {
                size(width, thumbnailHeight(width))
                precision(Precision.INEXACT)
                placeholder(shownDrawable)
                error(shownDrawable)
                // Coil starts over whenever a tile comes back to the screen, by clearing the image.
                val showIcon = {
                    if (shownDrawable == null) {
                        holder.shownThumbnail = null
                        holder.thumbnailTile.isInvisible = false
                        iconImage.isInvisible = false
                        holder.extensionText?.apply { isInvisible = text.isEmpty() }
                    }
                }
                listener(
                    onStart = { showIcon() },
                    onSuccess = { _, _ ->
                        holder.shownThumbnail = thumbnailKey
                        iconImage.isInvisible = true
                        holder.extensionText?.isInvisible = true
                        // An app's icon has a shape of its own.
                        holder.thumbnailTile.isInvisible = isAppIcon
                        bindDuration(holder, file)
                    },
                    onError = { _, _ -> showIcon() }
                )
            }
        }
    }

    private val FileItem.hasThumbnail: Boolean
        get() = supportsThumbnail &&
            !(mimeType.isAudio && ThumbnailCache.hasNoPicture(path, attributes))

    // In fixed sizes that do not need a layout to be known, and that are the same when a tile comes
    // back, so that its picture is found in the caches.
    private fun thumbnailWidth(context: Context): Int =
        if (viewType == FileViewType.GRID) {
            gridThumbnailWidth
        } else {
            context.getDimensionPixelSize(R.dimen.lf_file_row_thumbnail_size)
        }

    private fun thumbnailHeight(width: Int): Int =
        if (viewType == FileViewType.GRID) {
            (width / FileGridMath.TILE_ASPECT_RATIO).roundToInt()
        } else {
            width
        }

    private fun createPreloadRequest(position: Int): ImageRequest? {
        val context = recyclerView?.context ?: return null
        val file = getItem(position)
        val isGrid = viewType == FileViewType.GRID
        if (file.attributes.isDirectory || !file.hasThumbnail ||
            (isGrid && file.mimeType.isApk)) {
            return null
        }
        val width = thumbnailWidth(context)
        return ImageRequest.Builder(context)
            .data(file.path to file.attributes)
            .size(width, thumbnailHeight(width))
            // As for the scale type that the tile will have.
            .scale(if (isGrid && file.mimeType.isPdf) Scale.FIT else Scale.FILL)
            .precision(Precision.INEXACT)
            .build()
    }

    /** For a grid of [columns] tiles that are [tileWidth] pixels wide. */
    fun setGridSize(columns: Int, tileWidth: Int) {
        val oldWidth = gridThumbnailWidth
        gridThumbnailWidth = FileGridMath.thumbnailWidth(tileWidth)
        val columnsChanged = gridColumns != columns
        if (columnsChanged || gridTileWidth != tileWidth) {
            gridColumns = columns
            gridTileWidth = tileWidth
            updateViewCaches()
        }
        if (columnsChanged) {
            preloader.clear()
            // For the new size.
            recyclerView?.let { preloader.stopPrefetch(it) }
            prefetchThumbnails()
        }
        if (gridThumbnailWidth > oldWidth) {
            // After the pinch, which stretches the pictures that there are.
            recyclerView?.apply {
                removeCallbacks(sharpenRunnable)
                postDelayed(sharpenRunnable, SHARPEN_DELAY_MILLIS)
            }
        }
    }

    private fun sharpenThumbnails() {
        val recyclerView = recyclerView ?: return
        for (index in 0..<recyclerView.childCount) {
            sharpenThumbnail(
                recyclerView.getChildViewHolder(recyclerView.getChildAt(index)) as ViewHolder
            )
        }
    }

    private fun sharpenThumbnail(holder: ViewHolder) {
        if (holder.isGrid && viewType == FileViewType.GRID && holder.shownThumbnail != null &&
            holder.thumbnailWidth < gridThumbnailWidth) {
            bindThumbnail(holder, holder.file)
        }
    }

    override fun onViewAttachedToWindow(holder: ViewHolder) {
        super.onViewAttachedToWindow(holder)

        sharpenThumbnail(holder)
    }

    // A jump of the fast scroller replaces the whole screen at once, and the old views only reach
    // the pool after the new ones were needed. With room for less than a screen, the rest are
    // thrown away and inflated again on every move of the handle.
    private fun updateViewCaches() {
        val recyclerView = recyclerView ?: return
        val metrics = recyclerView.resources.displayMetrics
        // Counted with the shortest that a row or cell can be, so that it is never too few.
        fun rowsOnScreen(minRowHeight: Float): Int =
            ceil(metrics.heightPixels / minRowHeight).toInt() + 2
        val gridRows = if (gridTileWidth > 0) {
            rowsOnScreen(
                gridTileWidth / FileGridMath.TILE_ASPECT_RATIO +
                    MIN_GRID_TEXT_HEIGHT_DP * metrics.density
            )
        } else {
            4
        }
        recyclerView.recycledViewPool.setMaxRecycledViews(
            FileViewType.GRID.ordinal, (gridColumns * gridRows).coerceAtLeast(5)
        )
        val listRows = rowsOnScreen(MIN_LIST_ROW_HEIGHT_DP * metrics.density)
            .coerceAtLeast(MIN_RECYCLED_ROWS)
        for (viewType in intArrayOf(FileViewType.LIST.ordinal, VIEW_TYPE_COLUMNS)) {
            recyclerView.recycledViewPool.setMaxRecycledViews(viewType, listRows)
        }
        recyclerView.setItemViewCacheSize((gridColumns * 2).coerceAtLeast(2))
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)

        this.recyclerView = recyclerView
        recyclerView.addOnScrollListener(preloader)
        updateViewCaches()
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)

        recyclerView.removeOnScrollListener(preloader)
        recyclerView.removeCallbacks(sharpenRunnable)
        preloader.clear()
        preloader.stopPrefetch(recyclerView)
        this.recyclerView = null
    }

    private fun bindDuration(holder: ViewHolder, file: FileItem) {
        val durationText = holder.durationText ?: return
        if (!file.mimeType.isVideo) {
            return
        }
        val duration = MediaDurations.get(file.path, file.attributes) ?: return
        durationText.text = DateUtils.formatElapsedTime(duration / 1000)
        durationText.isVisible = true
    }

    private fun bindSearchLocation(holder: ViewHolder, path: Path) {
        val root = searchRoot.takeIf { isSearching || viewType == FileViewType.LIST }
        val parent = path.parent
        val context = holder.itemLayout.context
        val location = if (root != null && parent != null) {
            val roots = NavigationRootMapLiveData.valueCompat
            // A result outside of the searched folder is placed within its storage.
            val base = if (parent.startsWith(root)) {
                root
            } else {
                roots.keys.filter { parent.startsWith(it) }.maxByOrNull { it.nameCount } ?: root
            }
            val baseName = roots[base]?.getName(context) ?: base.name
            SearchLocation.label(parent.toString(), base.toString(), baseName)
        } else {
            null
        }
        holder.locationText.isVisible = location != null
        holder.locationText.text = location
    }

    override fun getPopupText(view: View, position: Int): CharSequence {
        val file = getItem(position)
        return when (sortOptions.by) {
            FileSortOptions.By.NAME -> file.name.take(1).uppercase(Locale.getDefault())
            FileSortOptions.By.TYPE -> file.extension.uppercase(Locale.getDefault())
            FileSortOptions.By.SIZE -> file.attributes.fileSize.formatHumanReadable(view.context)
            FileSortOptions.By.LAST_MODIFIED ->
                file.attributes.lastModifiedTime().toInstant().formatShort(view.context)
        }
    }

    override val isAnimationEnabled: Boolean
        get() = Settings.FILE_LIST_ANIMATION.valueCompat

    companion object {
        private const val MAX_EXTENSION_LABEL_LENGTH = 5
        private const val SHARPEN_DELAY_MILLIS = 400L
        private const val MIN_RECYCLED_ROWS = 24
        private const val MIN_LIST_ROW_HEIGHT_DP = 48
        private const val MIN_GRID_TEXT_HEIGHT_DP = 24

        private val VIEW_TYPE_COLUMNS = FileViewType.entries.size

        private val PAYLOAD_STATE_CHANGED = Any()

        private val CALLBACK = object : DiffUtil.ItemCallback<FileItem>() {
            override fun areItemsTheSame(oldItem: FileItem, newItem: FileItem): Boolean =
                oldItem.path == newItem.path

            override fun areContentsTheSame(oldItem: FileItem, newItem: FileItem): Boolean =
                oldItem === newItem || (oldItem.mimeType == newItem.mimeType &&
                    oldItem.isHidden == newItem.isHidden &&
                    oldItem.symbolicLinkTarget == newItem.symbolicLinkTarget &&
                    isSame(oldItem.attributes, newItem.attributes) &&
                    isSame(oldItem.attributesNoFollowLinks, newItem.attributesNoFollowLinks))
        }

        // Attributes of local files are only equal to themselves, so comparing the items would
        // rebind every row, and load its picture again, whenever the folder is read again.
        private fun isSame(old: BasicFileAttributes, new: BasicFileAttributes): Boolean =
            old === new || (old.lastModifiedTime() == new.lastModifiedTime() &&
                old.size() == new.size() && old.isDirectory == new.isDirectory &&
                old.isSymbolicLink == new.isSymbolicLink &&
                old.isEncrypted() == new.isEncrypted())
    }

    class ViewHolder private constructor(
        root: View,
        val isGrid: Boolean,
        val itemLayout: CheckableForegroundLinearLayout,
        val iconLayout: View,
        val thumbnailTile: View,
        val directoryThumbnailImage: ImageView,
        val iconImage: ImageView,
        val thumbnailImage: ImageView,
        val extensionText: TextView?,
        val durationText: TextView?,
        val appIconBadgeImage: ImageView,
        val badgeImage: ImageView,
        val nameText: TextView,
        val locationText: TextView,
        val descriptionText: TextView?
    ) : RecyclerView.ViewHolder(root) {
        constructor(binding: FileItemListBinding) : this(
            binding.root,
            false,
            binding.itemLayout,
            binding.iconLayout,
            binding.thumbnailTile,
            binding.directoryThumbnailImage,
            binding.iconImage,
            binding.thumbnailImage,
            null,
            null,
            binding.appIconBadgeImage,
            binding.badgeImage,
            binding.nameText,
            binding.locationText,
            binding.descriptionText
        )

        constructor(binding: FileItemGridBinding) : this(
            binding.root,
            true,
            binding.itemLayout,
            binding.iconLayout,
            binding.thumbnailTile,
            binding.directoryThumbnailImage,
            binding.thumbnailIconImage,
            binding.thumbnailImage,
            binding.extensionText,
            binding.durationText,
            binding.appIconBadgeImage,
            binding.badgeImage,
            binding.nameText,
            binding.locationText,
            null
        )

        lateinit var file: FileItem

        /** The path and time of the file whose picture has arrived, and how wide it was wanted. */
        var shownThumbnail: Pair<Path, FileTime>? = null
        var thumbnailWidth = 0

        var columnCells: FileColumnCells? = null
    }

    /** A folder was given another colour or icon. */
    fun refreshFolderColors() {
        notifyItemRangeChanged(0, itemCount, PAYLOAD_STATE_CHANGED)
    }

    interface Listener {
        fun showFolderColorDialog(file: FileItem)
        fun clearSelectedFiles()
        fun selectFile(file: FileItem, selected: Boolean)
        fun selectFiles(files: FileItemSet, selected: Boolean)
        fun startDragSelect(position: Int)
        /** A tap while nothing is selected. */
        fun tapFile(file: FileItem)
        fun previewFile(file: FileItem)
        fun openFile(file: FileItem)
        fun openFileWith(file: FileItem)
        fun cutFile(file: FileItem)
        fun copyFile(file: FileItem)
        fun confirmDeleteFile(file: FileItem)
        fun showRenameFileDialog(file: FileItem)
        fun extractFile(file: FileItem)
        fun showCreateArchiveDialog(file: FileItem)
        fun shareFile(file: FileItem)
        fun copyPath(file: FileItem)
        fun addBookmark(file: FileItem)
        fun addFavorite(file: FileItem)
        fun createShortcut(file: FileItem)
        fun showPropertiesDialog(file: FileItem)
        val canSyncFolders: Boolean
        fun syncFolder(file: FileItem)
        fun openFileTool(itemId: Int, file: FileItem)
        fun convertImage(file: FileItem)
        fun changePdfPassword(file: FileItem)
    }
}
