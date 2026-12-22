/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.graphics.createBitmap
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
import me.zhanghai.android.files.ui.AspectRatioImageView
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

    /** Null once closed. */
    suspend fun render(index: Int, width: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            mutex.withLock { if (isClosed) null else renderPage(index, width) }
        }

    private fun renderPage(index: Int, width: Int): Bitmap =
        renderer.openPage(index).use { page ->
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

internal class PdfPagesAdapter(
    private val document: PdfDocument,
    private val scope: CoroutineScope
) : RecyclerView.Adapter<PdfPagesAdapter.ViewHolder>() {
    class ViewHolder(val image: AspectRatioImageView) : RecyclerView.ViewHolder(image) {
        var job: Job? = null
    }

    override fun getItemCount(): Int = document.pageCount

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val gap = (12 * parent.resources.displayMetrics.density).roundToInt()
        return ViewHolder(
            AspectRatioImageView(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = gap }
                scaleType = ImageView.ScaleType.FIT_CENTER
                setBackgroundColor(Color.WHITE)
            }
        )
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val image = holder.image
        holder.job?.cancel()
        image.setImageDrawable(null)
        image.ratio = 1f / document.firstPageRatio.coerceAtLeast(MIN_RATIO)
        image.contentDescription = image.context.getString(
            R.string.lf_preview_page_format, position + 1, document.pageCount
        )
        // Not immediately: after this layout pass the page is as wide as it is going to be shown.
        holder.job = scope.launch(Dispatchers.Main) {
            val shownWidth =
                if (image.width > 0) image.width else image.resources.displayMetrics.widthPixels
            val bitmap = try {
                document.render(position, shownWidth.coerceAtMost(MAX_PAGE_WIDTH))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                null
            } ?: return@launch
            image.ratio = bitmap.width.toFloat() / bitmap.height
            image.setImageBitmap(bitmap)
        }
    }

    override fun onViewRecycled(holder: ViewHolder) {
        holder.job?.cancel()
        holder.job = null
        holder.image.setImageDrawable(null)
    }

    private companion object {
        const val MIN_RATIO = 0.05f
        const val MAX_PAGE_WIDTH = 1600
    }
}
