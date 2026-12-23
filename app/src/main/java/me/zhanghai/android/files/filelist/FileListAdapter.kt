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
import android.view.KeyEvent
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
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePaddingRelative
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import coil.load
import coil.size.Dimension
import coil.size.Precision
import coil.size.Size
import coil.size.SizeResolver
import coil.size.ViewSizeResolver
import java8.nio.file.Path
import me.zhanghai.android.fastscroll.PopupTextProvider
import me.zhanghai.android.files.R
import me.zhanghai.android.files.coil.AppIconPackageName
import me.zhanghai.android.files.coil.MediaDurations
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
import me.zhanghai.android.files.file.isPdf
import me.zhanghai.android.files.file.isVideo
import me.zhanghai.android.files.filelist.FileItemMenu.items
import me.zhanghai.android.files.provider.common.isEncrypted
import me.zhanghai.android.files.selection.SelectionChange
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.ui.AnimatedListAdapter
import me.zhanghai.android.files.ui.CheckableForegroundLinearLayout
import me.zhanghai.android.files.ui.CheckableItemBackground
import me.zhanghai.android.files.folderstyle.FolderStyles
import me.zhanghai.android.files.util.dpToDimensionPixelSize
import me.zhanghai.android.files.util.layoutInflater
import me.zhanghai.android.files.util.valueCompat
import java.util.Locale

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

    private fun selectFile(file: FileItem) {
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

    private fun isFileSelectable(file: FileItem): Boolean {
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
    }

    private fun rebuildFilePositionMap() {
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
            FileItemMenu.prepare(menu, file, pickOptions != null)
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
        val checked = CheckableItemBackground.create(0f, if (isGrid) 20f else 0f, context)
        return LayerDrawable(arrayOf(previewed, checked)).apply {
            if (!isGrid) {
                val inset = context.dpToDimensionPixelSize(8)
                setLayerInset(0, inset, 0, inset, 0)
            }
        }
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        throw UnsupportedOperationException()
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: List<Any>) {
        val file = getItem(position)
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
        if (payloads.isNotEmpty()) {
            if (isDirectory) {
                val folderColor = FolderStyles.iconColor(holder.iconImage, path)
                holder.iconImage.setColorFilter(folderColor)
                holder.directoryThumbnailImage?.setColorFilter(folderColor)
            }
            return
        }
        bindViewHolderAnimation(holder)
        holder.itemLayout.apply {
            setOnClickListener {
                // Keys act on the focused row, which a mouse click would otherwise not change.
                requestFocus()
                if (selectedFiles.isEmpty()) {
                    listener.tapFile(file)
                } else {
                    selectFile(file)
                }
            }
            // As in Finder: a look at the focused file without opening it.
            setOnKeyListener { _, keyCode, event ->
                if (listener.onFileKey(file, keyCode, event)) {
                    return@setOnKeyListener true
                }
                if (keyCode != KeyEvent.KEYCODE_SPACE || isDirectory ||
                    selectedFiles.isNotEmpty()) {
                    return@setOnKeyListener false
                }
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                    listener.previewFile(file)
                }
                true
            }
            setOnLongClickListener {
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
        }
        // A right click, where there is a mouse.
        holder.itemLayout.setOnContextClickListener {
            if (file !in selectedFiles) {
                selectFile(file)
            }
            true
        }
        holder.iconLayout.setOnClickListener { selectFile(file) }
        // In the grid it only carries badges, so taps fall through to the card.
        if (holder.directoryThumbnailImage != null) {
            holder.iconLayout.isClickable = false
        }
        val iconRes = file.mimeType.iconRes
        val iconColor = if (isDirectory) {
            FolderStyles.iconColor(holder.iconImage, path)
        } else {
            CategoryColors.colorForMime(holder.iconImage.context, file.mimeType.value)
        }
        holder.iconImage.apply {
            // Grid tiles already show a large type icon in the card.
            isVisible = holder.directoryThumbnailImage == null
            setImageResource(iconRes)
            if (iconColor != null) setColorFilter(iconColor) else clearColorFilter()
        }
        holder.directoryThumbnailImage?.apply {
            isVisible = isDirectory
            if (iconColor != null) setColorFilter(iconColor) else clearColorFilter()
        }
        val supportsThumbnail = file.supportsThumbnail
        val shouldLoadThumbnailIcon = supportsThumbnail && holder.thumbnailIconImage != null &&
            file.mimeType.isApk
        val attributes = file.attributes
        holder.thumbnailTile?.isVisible = !isDirectory
        holder.thumbnailOutlineView?.isVisible = !isDirectory
        holder.durationText?.isVisible = false
        holder.extensionText?.apply {
            val extension = file.extension
            isVisible = !isDirectory && extension.length in 1..MAX_EXTENSION_LABEL_LENGTH
            text = extension.uppercase(Locale.ROOT)
        }
        holder.thumbnailIconImage?.apply {
            dispose()
            isVisible = !isDirectory
            setImageResource(iconRes)
            if (iconColor != null) setColorFilter(iconColor) else clearColorFilter()
            if (shouldLoadThumbnailIcon) {
                load(path to attributes) {
                    placeholder(iconRes)
                    error(iconRes)
                    // The app's own icon keeps its own colours.
                    listener(onSuccess = { _, _ -> clearColorFilter() })
                }
            }
        }
        holder.thumbnailImage.apply {
            dispose()
            setImageDrawable(null)
            val shouldLoadThumbnail = supportsThumbnail && !shouldLoadThumbnailIcon
            isVisible = shouldLoadThumbnail
            if (holder.thumbnailTile != null) {
                // A page is shown whole, as paper on the tile; its top half alone says little.
                val isPage = file.mimeType.isPdf
                scaleType =
                    if (isPage) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
                val padding = if (isPage) context.dpToDimensionPixelSize(6) else 0
                setPadding(padding, padding, padding, padding)
            }
            if (shouldLoadThumbnail) {
                load(path to attributes) {
                    if (holder.thumbnailTile != null) {
                        size(GridThumbnailSize(this@apply))
                        precision(Precision.INEXACT)
                    }
                    listener(
                        onSuccess = { _, _ ->
                            val iconImage = holder.thumbnailIconImage ?: holder.iconImage
                            iconImage.isVisible = false
                            holder.extensionText?.isVisible = false
                            bindDuration(holder, file)
                        }
                    )
                }
            }
        }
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
        val gridCell = holder.itemLayout as? FileGridCell
        if (isDirectory || columnCells != null) {
            holder.descriptionText?.text = null
            gridCell?.setDescription(null, null)
        } else {
            val context = holder.itemLayout.context
            val lastModificationTime = attributes.lastModifiedTime().toInstant()
                .formatShort(context)
            val size = attributes.fileSize.formatHumanReadable(context)
            val descriptionSeparator = context.getString(R.string.file_item_description_separator)
            val description =
                listOf(lastModificationTime, size).joinToString(descriptionSeparator)
            holder.descriptionText?.text = description
            gridCell?.setDescription(size, description)
        }
    }

    /**
     * Pinching enlarges tiles without loading their pictures again, so small ones get enough
     * pixels for that from the start.
     */
    private class GridThumbnailSize(view: ImageView) : SizeResolver {
        private val viewSize = ViewSizeResolver(view)
        private val minWidth = view.context.dpToDimensionPixelSize(MIN_THUMBNAIL_WIDTH_DP)

        override suspend fun size(): Size {
            val size = viewSize.size()
            val width = (size.width as? Dimension.Pixels)?.px ?: return size
            val height = (size.height as? Dimension.Pixels)?.px ?: return size
            return if (width >= minWidth) size else Size(minWidth, height * minWidth / width)
        }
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
        // Grid cards already wrap their content; a list row has to grow for the extra line.
        if (holder.descriptionText == null) {
            return
        }
        val resources = context.resources
        val rowHeight = if (location != null) {
            ViewGroup.LayoutParams.WRAP_CONTENT
        } else {
            resources.getDimensionPixelSize(R.dimen.two_line_list_item_height)
        }
        if (holder.itemLayout.layoutParams.height != rowHeight) {
            holder.itemLayout.updateLayoutParams { height = rowHeight }
            val padding = if (location != null) {
                resources.getDimensionPixelSize(R.dimen.lf_search_row_padding)
            } else {
                0
            }
            holder.itemLayout.updatePaddingRelative(top = padding, bottom = padding)
        }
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
        private const val MIN_THUMBNAIL_WIDTH_DP = 160

        private val VIEW_TYPE_COLUMNS = FileViewType.entries.size

        private val PAYLOAD_STATE_CHANGED = Any()

        private val CALLBACK = object : DiffUtil.ItemCallback<FileItem>() {
            override fun areItemsTheSame(oldItem: FileItem, newItem: FileItem): Boolean =
                oldItem.path == newItem.path

            override fun areContentsTheSame(oldItem: FileItem, newItem: FileItem): Boolean =
                oldItem == newItem
        }
    }

    class ViewHolder private constructor(
        root: View,
        val itemLayout: CheckableForegroundLinearLayout,
        val iconLayout: View,
        val iconImage: ImageView,
        val thumbnailTile: View?,
        val directoryThumbnailImage: ImageView?,
        val thumbnailOutlineView: View?,
        val thumbnailIconImage: ImageView?,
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
            binding.itemLayout,
            binding.iconLayout,
            binding.iconImage,
            null,
            null,
            null,
            null,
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
            binding.itemLayout,
            binding.iconLayout,
            binding.iconImage,
            binding.thumbnailTile,
            binding.directoryThumbnailImage,
            binding.thumbnailOutlineView,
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

        var columnCells: FileColumnCells? = null
    }

    /** A folder was given another colour. */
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
        /** A key pressed while the row of [file] has the focus. */
        fun onFileKey(file: FileItem, keyCode: Int, event: KeyEvent): Boolean = false
    }
}
