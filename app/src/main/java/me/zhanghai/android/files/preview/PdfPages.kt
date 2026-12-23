/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.graphics.createBitmap
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java8.nio.file.Path
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.provider.document.isDocumentPath
import me.zhanghai.android.files.provider.document.resolver.DocumentResolver
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.valueCompat
import java.io.IOException
import kotlin.math.min
import kotlin.math.roundToInt

/** An open PDF. Its renderer allows only one open page at a time, hence the lock. */
internal class PdfDocument private constructor(
    private val descriptor: ParcelFileDescriptor,
    private val renderer: PdfRenderer
) {
    private val mutex = Mutex()
    private var isClosed = false

    val pageCount: Int = renderer.pageCount

    /** Height over width of the first page, which stands in for pages not rendered yet. */
    val firstPageRatio: Float = if (pageCount > 0) {
        renderer.openPage(0).use { it.height.toFloat() / it.width.coerceAtLeast(1) }
    } else {
        1f
    }

    /** The page as it fits in [maxWidth] by [maxHeight]; null once closed. */
    suspend fun render(index: Int, maxWidth: Int, maxHeight: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (isClosed) null else renderPage(index, maxWidth, maxHeight)
            }
        }

    private fun renderPage(index: Int, maxWidth: Int, maxHeight: Int): Bitmap =
        renderer.openPage(index).use { page ->
            val width = PreviewLayoutMath.fitPageWidth(
                maxWidth, maxHeight, page.height.toFloat() / page.width.coerceAtLeast(1)
            ).coerceAtMost(MAX_PAGE_WIDTH)
            val scale = min(
                width.toFloat() / page.width.coerceAtLeast(1),
                MAX_PAGE_HEIGHT.toFloat() / page.height.coerceAtLeast(1)
            )
            val bitmap = createBitmap(
                (page.width * scale).roundToInt().coerceAtLeast(1),
                (page.height * scale).roundToInt().coerceAtLeast(1)
            )
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        }

    /**
     * Only [part] of a page that is [shownWidth] wide, [zoom] times as large, so a deep zoom takes
     * no more memory than what is on screen. Null once closed.
     */
    suspend fun renderPart(index: Int, shownWidth: Int, zoom: Float, part: Rect): Bitmap? =
        withContext(Dispatchers.IO) {
            mutex.withLock { if (isClosed) null else renderPagePart(index, shownWidth, zoom, part) }
        }

    private fun renderPagePart(index: Int, shownWidth: Int, zoom: Float, part: Rect): Bitmap =
        renderer.openPage(index).use { page ->
            val bitmap = createBitmap(
                (part.width() * zoom).roundToInt().coerceAtLeast(1),
                (part.height() * zoom).roundToInt().coerceAtLeast(1)
            )
            bitmap.eraseColor(Color.WHITE)
            val scale = shownWidth * zoom / page.width.coerceAtLeast(1)
            val matrix = Matrix()
            matrix.setScale(scale, scale)
            matrix.postTranslate(-part.left * zoom, -part.top * zoom)
            page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        }

    /** Returns at once; the file is closed after a page that is still being rendered. */
    fun close() {
        closeScope.launch {
            mutex.withLock {
                if (!isClosed) {
                    isClosed = true
                    renderer.close()
                    descriptor.close()
                }
            }
        }
    }

    companion object {
        private const val MAX_PAGE_WIDTH = 1600
        private const val MAX_PAGE_HEIGHT = 4096

        private val closeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        // The platform's renderer can crash the app before 9.0, so the thumbnail setting decides.
        val isSupported: Boolean
            get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                || Settings.SHOW_PDF_THUMBNAIL_PRE_28.valueCompat

        /** Blocking. Throws [SecurityException] when a password is needed. */
        fun open(path: Path): PdfDocument {
            val descriptor = when {
                path.isLinuxPath ->
                    ParcelFileDescriptor.open(path.toFile(), ParcelFileDescriptor.MODE_READ_ONLY)
                path.isDocumentPath ->
                    DocumentResolver.openParcelFileDescriptor(path as DocumentResolver.Path, "r")
                else -> throw IOException("$path cannot be read as a PDF")
            }
            var isOpened = false
            try {
                return PdfDocument(descriptor, PdfRenderer(descriptor)).also { isOpened = true }
            } finally {
                if (!isOpened) {
                    descriptor.close()
                }
            }
        }
    }
}

/** Pages narrower than the list lie in its middle. */
internal class PdfLayoutManager(context: Context) : LinearLayoutManager(context) {
    override fun layoutDecoratedWithMargins(
        child: View,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ) {
        val pageWidth = right - left
        val start = paddingLeft + (width - paddingLeft - paddingRight - pageWidth) / 2
        super.layoutDecoratedWithMargins(child, start, top, start + pageWidth, bottom)
    }
}

/**
 * A whole page on screen, or a very long one as wide as the list. Zoomed in, the part on screen
 * is drawn again in full detail.
 */
internal class PdfPageView(context: Context) : AppCompatImageView(context) {
    /** Height over width. */
    var ratio = 1f
        set(value) {
            if (field == value) {
                return
            }
            field = value
            requestLayout()
        }

    private var detail: Bitmap? = null
    private val detailPart = Rect()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    init {
        setBackgroundColor(Color.WHITE)
    }

    fun setDetail(bitmap: Bitmap?, part: Rect?) {
        if (bitmap == null && detail == null) {
            return
        }
        detail = bitmap
        part?.let { detailPart.set(it) }
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // The list offers its whole height, without its padding; see the layout params.
        val maxHeight = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            0
        } else {
            MeasureSpec.getSize(heightMeasureSpec)
        }
        val width = PreviewLayoutMath.fitPageWidth(
            MeasureSpec.getSize(widthMeasureSpec), maxHeight, ratio
        )
        setMeasuredDimension(width, (width * ratio).roundToInt().coerceAtLeast(1))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        detail?.let { canvas.drawBitmap(it, null, detailPart, paint) }
    }
}

internal class PdfPagesAdapter(
    private val document: PdfDocument,
    private val scope: CoroutineScope
) : RecyclerView.Adapter<PdfPagesAdapter.ViewHolder>() {
    var onPageRendered: (() -> Unit)? = null

    private var list: RecyclerView? = null

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        list = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        list = null
    }

    class ViewHolder(val page: PdfPageView) : RecyclerView.ViewHolder(page) {
        var job: Job? = null
        var detailJob: Job? = null

        fun clear() {
            job?.cancel()
            job = null
            detailJob?.cancel()
            detailJob = null
            page.setImageDrawable(null)
            page.setDetail(null, null)
        }
    }

    override fun getItemCount(): Int = document.pageCount

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val gap = (GAP_DP * parent.resources.displayMetrics.density).roundToInt()
        return ViewHolder(
            PdfPageView(parent.context).apply {
                // MATCH_PARENT tells the page how high the list is; it measures itself smaller.
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                ).apply { bottomMargin = gap }
            }
        )
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.clear()
        val page = holder.page
        page.ratio = document.firstPageRatio.coerceAtMost(MAX_RATIO)
        page.contentDescription = page.context.getString(
            R.string.lf_preview_page_format, position + 1, document.pageCount
        )
        // Not immediately: after this layout pass the list is as large as it is going to be.
        holder.job = scope.launch(Dispatchers.Main) {
            val list = list
            val maxWidth = list?.let { it.width - it.paddingLeft - it.paddingRight }
                ?.takeIf { it > 0 } ?: page.resources.displayMetrics.widthPixels
            val gap = (GAP_DP * page.resources.displayMetrics.density).roundToInt()
            val maxHeight =
                list?.let { it.height - it.paddingTop - it.paddingBottom - gap } ?: 0
            val bitmap = try {
                document.render(position, maxWidth, maxHeight)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                null
            } ?: return@launch
            page.ratio = bitmap.height.toFloat() / bitmap.width
            page.setImageBitmap(bitmap)
            onPageRendered?.invoke()
        }
    }

    override fun onViewRecycled(holder: ViewHolder) {
        holder.clear()
    }

    /** Sharpens what is on screen, once zooming and panning have come to rest. */
    fun updateDetails(layout: ZoomListLayout) {
        val list = layout.list
        for (index in 0 until list.childCount) {
            val holder = list.getChildViewHolder(list.getChildAt(index)) as ViewHolder
            holder.detailJob?.cancel()
            val page = holder.page
            val position = holder.bindingAdapterPosition
            val part = Rect()
            if (layout.zoom <= 1f || position == RecyclerView.NO_POSITION ||
                page.drawable == null || !layout.getVisiblePart(page, part)) {
                page.setDetail(null, null)
                continue
            }
            val zoom = layout.zoom
            val shownWidth = page.width
            holder.detailJob = scope.launch(Dispatchers.Main) {
                val bitmap = try {
                    document.renderPart(position, shownWidth, zoom, part)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.printStackTrace()
                    null
                }
                page.setDetail(bitmap, part)
            }
        }
    }

    private companion object {
        const val MAX_RATIO = 20f
        const val GAP_DP = 12
    }
}
