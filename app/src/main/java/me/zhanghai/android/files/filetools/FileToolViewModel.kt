/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import android.graphics.Bitmap
import android.util.Log
import android.util.LruCache
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java8.nio.file.Path
import java8.nio.file.Paths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.loadFileItem
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.UUID

sealed class ToolItem {
    /** An image or a PDF. */
    class Source(val file: FileItem) : ToolItem()

    class Scan(val page: ScanPage) : ToolItem()
}

/** How many pixels of a picture go into a PDF; 0 is all of them. */
enum class PictureSize(val maxSide: Int, val quality: Int) {
    FULL(0, 92),
    MEDIUM(3000, 85),
    SMALL(1600, 75)
}

sealed class ToolStatus {
    object Idle : ToolStatus()

    class Running(val done: Int, val total: Int) : ToolStatus()

    class Done(val path: Path, val isReduced: Boolean) : ToolStatus()

    class NeedsPassword(val path: Path, val wasWrong: Boolean) : ToolStatus()

    class Failed(val error: Throwable) : ToolStatus()
}

/** What the screen of a tool works on, and the work itself. */
class FileToolViewModel(private val state: SavedStateHandle) : ViewModel() {
    private val _items = MutableLiveData<List<ToolItem>>()
    val items: LiveData<List<ToolItem>> get() = _items

    private val _status = MutableStateFlow<ToolStatus>(ToolStatus.Idle)
    val status: StateFlow<ToolStatus> get() = _status

    val isRunning: Boolean
        get() = _status.value is ToolStatus.Running

    var name: String?
        get() = state[KEY_NAME]
        set(value) {
            state[KEY_NAME] = value
        }

    var pageSize: PageSize
        get() = state[KEY_PAGE_SIZE] ?: PageSize.FIT
        set(value) {
            state[KEY_PAGE_SIZE] = value
        }

    var pictureSize: PictureSize
        get() = state[KEY_PICTURE_SIZE] ?: PictureSize.FULL
        set(value) {
            state[KEY_PICTURE_SIZE] = value
        }

    // Never saved.
    private val passwords = mutableMapOf<Path, String>()

    private var isStarted = false
    private var job: Job? = null
    private var edgesJob: Job? = null
    private var isReduced = false

    private val thumbnails = object : LruCache<ScanPage, Bitmap>(MAX_THUMBNAIL_BYTES) {
        override fun sizeOf(key: ScanPage, value: Bitmap): Int = value.allocationByteCount
    }

    fun start(paths: List<Path>) {
        if (isStarted) {
            return
        }
        isStarted = true
        val pages = state.get<ArrayList<ScanPage>>(KEY_PAGES)
        if (pages != null) {
            val found = pages.filter { File(it.file).isFile }
            if (found.size < pages.size) {
                Log.e(FILE_TOOLS_TAG, "${pages.size - found.size} scanned photos are gone")
            }
            _items.value = found.map { ToolItem.Scan(it) }
            findEdges()
            return
        }
        viewModelScope.launch(Dispatchers.IO) { ToolCache.deleteOld() }
        val saved = state.get<ArrayList<String>>(KEY_SOURCES)
        addSources(saved?.map { Paths.get(URI.create(it)) } ?: paths)
    }

    /** Leaves out those that are there already or cannot be read. */
    fun addSources(paths: List<Path>, isAllowed: (FileItem) -> Boolean = { true }) {
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) {
                paths.mapNotNull {
                    try {
                        it.loadFileItem()
                    } catch (e: IOException) {
                        e.printStackTrace()
                        null
                    }
                }
            }
            val current = _items.value.orEmpty()
            val known = current.mapNotNullTo(mutableSetOf()) {
                (it as? ToolItem.Source)?.file?.path
            }
            setItems(
                current + files.filter { isAllowed(it) && known.add(it.path) }
                    .map { ToolItem.Source(it) }
            )
        }
    }

    fun setItems(items: List<ToolItem>) {
        _items.value = items
        val sources = items.filterIsInstance<ToolItem.Source>()
        val pages = items.filterIsInstance<ToolItem.Scan>()
        if (sources.isNotEmpty()) {
            state[KEY_SOURCES] = sources.mapTo(ArrayList()) { it.file.path.toUri().toString() }
        }
        if (pages.isNotEmpty() || state.contains(KEY_PAGES)) {
            state[KEY_PAGES] = pages.mapTo(ArrayList()) { it.page }
        }
        findEdges()
    }

    fun remove(item: ToolItem) {
        val items = _items.value.orEmpty()
        if (item is ToolItem.Scan) {
            // The item is another one once its edges have been found.
            setItems(items.filterNot { it is ToolItem.Scan && it.page.file == item.page.file })
            File(item.page.file).delete()
        } else {
            setItems(items - item)
        }
    }

    /** Adds photos as pages, whose edges are then found one after the other. */
    fun addPhotos(files: List<String>) {
        setItems(
            _items.value.orEmpty() +
                files.map { ToolItem.Scan(ScanPage(it, emptyList(), ScanLook.ENHANCED)) }
        )
    }

    private fun findEdges() {
        if (edgesJob?.isActive == true) {
            return
        }
        edgesJob = viewModelScope.launch {
            while (true) {
                val file = _items.value.orEmpty().firstNotNullOfOrNull { item ->
                    (item as? ToolItem.Scan)?.page?.takeIf { it.corners.isEmpty() }?.file
                } ?: break
                val corners = withContext(Dispatchers.IO) { ImageTools.findPage(Paths.get(file)) }
                setItems(
                    _items.value.orEmpty().map {
                        if (it is ToolItem.Scan && it.page.file == file &&
                            it.page.corners.isEmpty()) {
                            ToolItem.Scan(it.page.copy(corners = corners))
                        } else {
                            it
                        }
                    }
                )
            }
        }
    }

    /** Replaces the page made of the same photo, or adds it as the last one. */
    fun putPage(page: ScanPage, useLookForAll: Boolean) {
        val items = _items.value.orEmpty().toMutableList()
        val index = items.indexOfFirst { (it as? ToolItem.Scan)?.page?.file == page.file }
        if (index >= 0) {
            items[index] = ToolItem.Scan(page)
        } else {
            items += ToolItem.Scan(page)
        }
        setItems(
            if (useLookForAll) {
                items.map {
                    if (it is ToolItem.Scan) ToolItem.Scan(it.page.copy(look = page.look)) else it
                }
            } else {
                items
            }
        )
    }

    /** Where the camera puts the photos of this scan. */
    @Throws(IOException::class)
    fun photoDirectory(): File {
        val session = state.get<String>(KEY_SESSION)
            ?: UUID.randomUUID().toString().also { state[KEY_SESSION] = it }
        return ToolCache.directory("scan-$session")
    }

    fun getThumbnail(page: ScanPage): Bitmap? = thumbnails[page]

    suspend fun loadThumbnail(page: ScanPage): Bitmap? =
        withContext(Dispatchers.IO) {
            try {
                if (page.corners.isEmpty()) {
                    ImageTools.load(Paths.get(page.file), THUMBNAIL_SIDE)
                } else {
                    ImageTools.renderPage(page, null, THUMBNAIL_SIDE)
                }
            } catch (e: Exception) {
                Log.e(FILE_TOOLS_TAG, "Showing a page failed", e)
                null
            } catch (e: OutOfMemoryError) {
                Log.e(FILE_TOOLS_TAG, "Showing a page failed", e)
                null
            }
        }?.also { thumbnails.put(page, it) }

    fun run(tool: FileTool, folder: Path, fileName: String) {
        val items = _items.value.orEmpty()
        if (isRunning || items.isEmpty()) {
            return
        }
        _status.value = ToolStatus.Running(0, items.size + 1)
        isReduced = false
        val pageSize = pageSize
        val pictureSize = pictureSize
        val passwords = passwords.toMap()
        job = viewModelScope.launch {
            _status.value = try {
                val path = withContext(Dispatchers.IO) {
                    val context = coroutineContext
                    val progress = object : ToolProgress {
                        override fun check() {
                            context.ensureActive()
                        }

                        override fun report(done: Int, total: Int) {
                            _status.value = ToolStatus.Running(done, total)
                        }
                    }
                    work(tool, items, folder, fileName, pageSize, pictureSize, passwords, progress)
                }
                ToolStatus.Done(path, isReduced)
            } catch (e: CancellationException) {
                _status.value = ToolStatus.Idle
                throw e
            } catch (e: PdfPasswordException) {
                ToolStatus.NeedsPassword(e.path, e.wasWrong)
            } catch (e: Exception) {
                // Damaged files make the PDF library throw all kinds.
                failed(tool, items.size, e)
            } catch (e: OutOfMemoryError) {
                failed(tool, items.size, e)
            } catch (e: StackOverflowError) {
                failed(tool, items.size, e)
            }
        }
    }

    private fun failed(tool: FileTool, count: Int, error: Throwable): ToolStatus {
        Log.e(FILE_TOOLS_TAG, "$tool failed with $count items, $pictureSize, $pageSize", error)
        return ToolStatus.Failed(error)
    }

    private fun work(
        tool: FileTool,
        items: List<ToolItem>,
        folder: Path,
        fileName: String,
        pageSize: PageSize,
        pictureSize: PictureSize,
        passwords: Map<Path, String>,
        progress: ToolProgress
    ): Path =
        when (tool) {
            FileTool.MERGE_PDFS -> PdfTools.merge(
                items.map { (it as ToolItem.Source).file.path }, passwords, folder, fileName,
                progress
            )
            FileTool.IMAGES_TO_PDF, FileTool.SCAN_TO_PDF ->
                PdfTools.create(items.size, pageSize, folder, fileName, progress) {
                    try {
                        render(items[it], pageSize, pictureSize)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        throw ToolPageException(it + 1, e)
                    }
                }
        }

    private fun render(item: ToolItem, pageSize: PageSize, size: PictureSize): PdfPicture =
        when (item) {
            is ToolItem.Source -> {
                val path = item.file.path
                ImageTools.withMemory(path, size.maxSide, { isReduced = true }) {
                    PdfPicture(ImageTools.flatten(ImageTools.load(path, it)), size.quality)
                }
            }
            is ToolItem.Scan -> {
                val page = item.page
                val path = Paths.get(page.file)
                ImageTools.withMemory(path, size.maxSide, { isReduced = true }) {
                    PdfPicture(
                        ImageTools.renderPage(page, pageSize.ratio, it), size.quality,
                        page.look == ScanLook.BLACK_AND_WHITE
                    )
                }
            }
        }

    fun cancel() {
        job?.cancel()
    }

    fun setPassword(path: Path, password: String) {
        passwords[path] = password
    }

    /** The outcome has been shown. */
    fun clearStatus() {
        if (!isRunning) {
            _status.value = ToolStatus.Idle
        }
    }

    /**
     * Only for when the screen is finished. The system may also end it while the camera is in front,
     * which clears this too, and then restores it with its pages.
     */
    fun deletePhotos() {
        val session = state.get<String>(KEY_SESSION) ?: return
        val directory = try {
            ToolCache.directory("scan-$session")
        } catch (e: IOException) {
            return
        }
        Thread { directory.deleteRecursively() }.start()
    }

    private companion object {
        const val KEY_NAME = "name"
        const val KEY_PAGE_SIZE = "page_size"
        const val KEY_PICTURE_SIZE = "picture_size"
        const val KEY_SESSION = "session"
        const val KEY_SOURCES = "sources"
        const val KEY_PAGES = "pages"

        const val THUMBNAIL_SIDE = 320
        const val MAX_THUMBNAIL_BYTES = 12 * 1024 * 1024
    }
}
