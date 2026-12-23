/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PointF
import android.graphics.Typeface
import android.graphics.drawable.Animatable
import android.text.format.DateUtils
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.Coil
import coil.dispose
import coil.load
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.github.chrisbanes.photoview.PhotoView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.zhanghai.android.files.R
import me.zhanghai.android.files.coil.MediaDurations
import me.zhanghai.android.files.coil.readRemoteFile
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.MimeTypeIcon
import me.zhanghai.android.files.file.fileProviderUri
import me.zhanghai.android.files.file.fileSize
import me.zhanghai.android.files.file.icon
import me.zhanghai.android.files.file.iconRes
import me.zhanghai.android.files.file.isApk
import me.zhanghai.android.files.filelist.getMimeTypeName
import me.zhanghai.android.files.filelist.isLocalPath
import me.zhanghai.android.files.filelist.name
import me.zhanghai.android.files.filelist.supportsThumbnail
import me.zhanghai.android.files.home.CategoryColors
import me.zhanghai.android.files.home.CategoryGridMath
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.provider.common.newInputStream
import me.zhanghai.android.files.ui.BounceOverscroll
import me.zhanghai.android.files.ui.BounceScrollView
import me.zhanghai.android.files.util.getColorStateListByAttr
import me.zhanghai.android.files.util.getResourceIdByAttr
import java.nio.charset.Charset
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Shows the contents of one file; used by the pages of the preview card and by the pane. */
class PreviewContentView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {
    /** Without it a video has no play button. */
    var onPlay: ((FileItem) -> Unit)? = null

    var onTap: (() -> Unit)? = null

    /** Whether a file without contents to show gets its name and type under its icon. */
    var showsFacts = true

    /** Room at the end of scrolling contents for whatever covers the bottom of this view. */
    var scrollPaddingBottom = 0
        set(value) {
            if (field == value) {
                return
            }
            field = value
            photo?.let { keepClear(it) }
            audio?.bottomRoom = value
            requestLayout()
        }

    /** False for the pages beside the one being looked at. */
    var isCurrent: Boolean
        get() = current.value
        set(value) {
            if (current.value == value) {
                return
            }
            current.value = value
            audio?.isCurrent = value
            if (!value) {
                photo?.let { it.setScale(it.minimumScale, false) }
                zoomLayout?.reset()
            }
        }

    private val density = resources.displayMetrics.density

    private var job: Job? = null
    private var progressJob: Job? = null
    private var photo: PhotoView? = null
    private var list: RecyclerView? = null
    private var zoomLayout: ZoomListLayout? = null
    private var audio: AudioPreviewView? = null
    private var boundFile: FileItem? = null
    private var scope: CoroutineScope? = null
    private var packageDetails: List<Pair<Int, String>>? = null
    private val current = MutableStateFlow(true)
    private var isStill = false

    /** Whether nothing here wants a vertical drag, so that one may move the whole card. */
    val canDragAway: Boolean
        get() = photo?.let { !isZoomedIn(it) } ?: isStill

    fun bind(file: FileItem, scope: CoroutineScope) {
        if (boundFile?.let { PreviewPolicy.isSameContents(it, file) } == true) {
            return
        }
        clear()
        boundFile = file
        this.scope = scope
        val attributes = file.attributes
        // Reading a pipe or a device could block forever.
        val kind = if (attributes.isRegularFile) {
            PreviewPolicy.kind(file.mimeType)
        } else {
            PreviewKind.INFO
        }
        val load = PreviewPolicy.load(kind, file.path.isLocalPath, attributes.size())
        when {
            kind == PreviewKind.INFO -> {
                showInfo(file)
                if (showsFacts && file.mimeType.isApk && file.path.isLocalPath) {
                    job = scope.launch { showPackage(file) }
                }
            }
            kind == PreviewKind.VIDEO -> showVideo(file, load)
            // Elsewhere nothing is read until the play button asks for it; an archive cannot
            // be read at any position.
            kind == PreviewKind.AUDIO && !file.path.isArchivePath -> {
                val player = showAudio(file)
                if (load == PreviewLoad.NOW) {
                    job = scope.launch { player.loadTags() }
                }
            }
            kind == PreviewKind.PDF && !PdfDocument.isSupported -> showInfo(file)
            load == PreviewLoad.NEVER -> showInfo(
                file, if (file.path.isArchivePath) {
                    R.string.lf_preview_in_archive
                } else {
                    R.string.lf_preview_not_local
                }
            )
            else -> {
                progressJob = scope.launch {
                    delay(PROGRESS_DELAY_MILLIS)
                    showProgress()
                }
                job = scope.launch {
                    if (load == PreviewLoad.WHEN_SETTLED) {
                        // Pages only swiped past, or next to this one, do not read anything.
                        do {
                            current.first { it }
                            delay(SETTLE_MILLIS)
                        } while (!isCurrent)
                        remoteReads.withPermit { showContents(file, kind) }
                    } else {
                        if (!isCurrent) {
                            // The file being looked at goes first.
                            withTimeoutOrNull(SETTLE_MILLIS) { current.first { it } }
                        }
                        showContents(file, kind)
                    }
                }
            }
        }
    }

    fun clear() {
        job?.cancel()
        job = null
        boundFile = null
        packageDetails = null
        removeContents()
    }

    private fun removeContents() {
        progressJob?.cancel()
        progressJob = null
        (photo?.drawable as? Animatable)?.stop()
        photo = null
        list?.adapter = null
        list = null
        zoomLayout = null
        audio = null
        isStill = false
        disposeImages(this)
        removeAllViews()
    }

    private fun disposeImages(parent: ViewGroup) {
        for (index in 0 until parent.childCount) {
            when (val child = parent.getChildAt(index)) {
                is SubsamplingScaleImageView -> child.recycle()
                is ImageView -> child.dispose()
                is ViewGroup -> disposeImages(child)
            }
        }
    }

    private suspend fun showContents(file: FileItem, kind: PreviewKind) {
        try {
            when (kind) {
                PreviewKind.IMAGE -> showImage(file)
                PreviewKind.PDF -> showPdf(file)
                PreviewKind.TEXT -> showText(file)
                PreviewKind.VIDEO, PreviewKind.AUDIO, PreviewKind.INFO -> showInfo(file)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            val needsPassword = kind == PreviewKind.PDF && e is SecurityException
            showInfo(
                file,
                if (needsPassword) R.string.lf_preview_protected else R.string.lf_preview_failed
            )
        }
    }

    private suspend fun showImage(file: FileItem) {
        val path = file.path
        if (path.isLocalPath) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            withContext(Dispatchers.IO) {
                path.newInputStream().use { BitmapFactory.decodeStream(it, null, bounds) }
            }
            if (PreviewPolicy.isLongImage(bounds.outWidth, bounds.outHeight)) {
                showLongImage(file)
                return
            }
        }
        val metrics = resources.displayMetrics
        // Half again as many pixels as the screen has, which leaves something to zoom into.
        val request = ImageRequest.Builder(context)
            .data(path to file.attributes)
            .size(
                (metrics.widthPixels * 1.5f).roundToInt().coerceAtMost(MAX_IMAGE_SIZE),
                (metrics.heightPixels * 1.5f).roundToInt().coerceAtMost(MAX_IMAGE_SIZE)
            )
            .precision(Precision.INEXACT)
            .readRemoteFile()
            .build()
        val result = Coil.imageLoader(context).execute(request)
        if (result !is SuccessResult) {
            showInfo(file, R.string.lf_preview_failed)
            return
        }
        val drawable = result.drawable
        removeContents()
        val newPhoto = PhotoView(context)
        newPhoto.contentDescription = file.name
        // A small icon blown up to the whole card is only a blur.
        if (drawable.intrinsicWidth * 2 < width && drawable.intrinsicHeight * 2 < height) {
            newPhoto.scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        newPhoto.setImageDrawable(drawable)
        setUpZoom(newPhoto)
        keepClear(newPhoto)
        photo = newPhoto
        addView(newPhoto, matchParent())
        (drawable as? Animatable)?.start()
    }

    /** A double tap goes between the whole picture and a closer look. */
    private fun setUpZoom(photo: PhotoView) {
        photo.maximumScale = MAX_PHOTO_SCALE
        photo.mediumScale = DOUBLE_TAP_PHOTO_SCALE
        // Takes the place of the listener that also reports taps.
        photo.setOnDoubleTapListener(
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    onTap?.invoke()
                    return true
                }

                override fun onDoubleTap(e: MotionEvent): Boolean {
                    val target =
                        if (isZoomedIn(photo)) photo.minimumScale else photo.mediumScale
                    photo.setScale(target, e.x, e.y, true)
                    return true
                }
            }
        )
        // Only a whole picture can be swiped on to the next file.
        photo.setOnMatrixChangeListener {
            photo.setAllowParentInterceptOnEdge(!isZoomedIn(photo))
        }
    }

    private fun isZoomedIn(photo: PhotoView): Boolean =
        photo.scale > photo.minimumScale * 1.01f

    /** Fits the whole picture above what covers the end of this view. */
    private fun keepClear(photo: PhotoView) {
        if (photo.paddingBottom != scrollPaddingBottom) {
            photo.setPadding(0, 0, 0, scrollPaddingBottom)
            // Padding alone does not have the picture fitted again.
            photo.attacher.update()
        }
    }

    private fun showLongImage(file: FileItem) {
        removeContents()
        val image = SubsamplingScaleImageView(context)
        image.contentDescription = file.name
        image.orientation = SubsamplingScaleImageView.ORIENTATION_USE_EXIF
        image.setMinimumScaleType(SubsamplingScaleImageView.SCALE_TYPE_START)
        image.setOnClickListener { onTap?.invoke() }
        image.setOnImageEventListener(
            object : SubsamplingScaleImageView.DefaultOnImageEventListener() {
                override fun onReady() {
                    val fill = image.width.toFloat() / image.sWidth.coerceAtLeast(1)
                    image.setMaxScale(max(2f, fill * 2))
                    image.setDoubleTapZoomScale(fill * 2)
                    image.setScaleAndCenter(fill, PointF(image.sWidth / 2f, 0f))
                }

                override fun onImageLoadError(e: Exception) {
                    e.printStackTrace()
                    // Not from within the view's own callback, as this removes the view.
                    image.post {
                        if (image.parent === this@PreviewContentView) {
                            showInfo(file, R.string.lf_preview_failed)
                        }
                    }
                }
            }
        )
        addView(image, matchParent())
        image.setImage(ImageSource.uri(file.path.fileProviderUri))
    }

    private suspend fun showPdf(file: FileItem) {
        var document: PdfDocument? = null
        try {
            val opened = withContext(Dispatchers.IO) {
                PdfDocument.open(file.path).also { document = it }
            }
            if (opened.pageCount == 0) {
                showInfo(file, R.string.lf_preview_failed)
                return
            }
            coroutineScope {
                showPages(PdfPagesAdapter(opened, this))
                // Keeps the document open for as long as this file is shown.
                awaitCancellation()
            }
        } finally {
            document?.close()
        }
    }

    private suspend fun showText(file: FileItem) {
        val head = runInterruptible(Dispatchers.IO) {
            file.path.newInputStream().use { TextPreview.readHead(it) }
        }
        if (head.isEmpty()) {
            showInfo(file, R.string.lf_preview_empty_file)
            return
        }
        val preview = withContext(Dispatchers.Default) {
            TextPreview.create(head, fallbackCharset())
        }
        if (preview == null) {
            showInfo(file, R.string.lf_preview_failed)
            return
        }
        showList(TextChunksAdapter(preview, file.mimeType.icon == MimeTypeIcon.CODE))
    }

    private fun fallbackCharset(): Charset {
        val name = if (Locale.getDefault().language == "ar") "windows-1256" else "windows-1252"
        return if (Charset.isSupported(name)) Charset.forName(name) else Charsets.ISO_8859_1
    }

    private fun showPages(adapter: PdfPagesAdapter) {
        removeContents()
        val zoomable = ZoomListLayout(context, newList(adapter, PdfLayoutManager(context)))
        zoomLayout = zoomable
        addView(zoomable, matchParent())
        val count = adapter.itemCount
        val badge = newText(com.google.android.material.R.attr.textAppearanceCaption, false)
        badge.setBackgroundResource(R.drawable.category_media_badge)
        badge.setTextColor(Color.WHITE)
        badge.setPadding(dp(10), dp(4), dp(10), dp(4))
        badge.textDirection = View.TEXT_DIRECTION_LTR
        var page = RecyclerView.NO_POSITION
        fun showPage(position: Int) {
            if (position == RecyclerView.NO_POSITION || position == page) {
                return
            }
            page = position
            badge.text =
                context.getString(R.string.lf_preview_page_count_format, position + 1, count)
            badge.contentDescription =
                context.getString(R.string.lf_preview_page_format, position + 1, count)
        }
        showPage(0)
        addView(
            badge, LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply { setMargins(dp(12), dp(12), dp(12), dp(12)) }
        )
        zoomable.onTap = { onTap?.invoke() }
        zoomable.onMoved = { showPage(zoomable.findCurrentPosition()) }
        adapter.onPageRendered = { zoomable.settleIfIdle() }
        zoomable.onSettled = { adapter.updateDetails(zoomable) }
    }

    private fun showList(adapter: RecyclerView.Adapter<*>) {
        removeContents()
        addView(newList(adapter, LinearLayoutManager(context)), matchParent())
    }

    private fun newList(
        adapter: RecyclerView.Adapter<*>,
        layoutManager: LinearLayoutManager
    ): RecyclerView {
        val newList = RecyclerView(context)
        newList.layoutManager = layoutManager
        newList.clipToPadding = false
        newList.adapter = adapter
        BounceOverscroll.attach(newList)
        list = newList
        return newList
    }

    private fun showVideo(file: FileItem, load: PreviewLoad) {
        removeContents()
        isStill = true
        val frame = FrameLayout(context)
        val icon = newIcon(file)
        frame.addView(icon, LayoutParams(dp(72), dp(72), Gravity.CENTER))
        val duration = newText(com.google.android.material.R.attr.textAppearanceCaption, false)
        duration.setBackgroundResource(R.drawable.category_media_badge)
        duration.setTextColor(Color.WHITE)
        duration.setPadding(dp(8), dp(2), dp(8), dp(2))
        duration.isVisible = false
        if (load == PreviewLoad.NOW && file.supportsThumbnail) {
            val poster = ImageView(context)
            poster.contentDescription = file.name
            frame.addView(poster, matchParent())
            poster.load(file.path to file.attributes) {
                listener(
                    onSuccess = { _, _ ->
                        icon.isVisible = false
                        MediaDurations.get(file.path, file.attributes)?.let {
                            duration.text = DateUtils.formatElapsedTime(it / 1000)
                            duration.isVisible = true
                        }
                    }
                )
            }
        }
        if (onPlay != null) {
            icon.isVisible = false
            val play = ImageView(context)
            play.setBackgroundResource(R.drawable.lf_play_button)
            play.setImageResource(R.drawable.lf_play_icon_white_24dp)
            play.setPadding(dp(16), dp(16), dp(16), dp(16))
            play.contentDescription = context.getString(R.string.lf_preview_play)
            play.isFocusable = true
            play.setOnClickListener { onPlay?.invoke(file) }
            frame.addView(play, LayoutParams(dp(72), dp(72), Gravity.CENTER))
        }
        frame.addView(
            duration, LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
                // Just under the play button.
            ).apply { topMargin = dp(120) }
        )
        frame.setOnClickListener { onTap?.invoke() }
        addView(frame, matchParent())
    }

    /** Back from the installer, the app may be another version than before. */
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)

        val file = boundFile ?: return
        if (hasWindowFocus && packageDetails != null && job?.isActive != true) {
            job = scope?.launch { showPackage(file) }
        }
    }

    private suspend fun showPackage(file: FileItem) {
        val details = withContext(Dispatchers.IO) { PreviewDetails.fromContents(file, context) }
        if (details == packageDetails) {
            return
        }
        packageDetails = details
        if (details.isEmpty()) {
            showInfo(file, R.string.lf_preview_apk_unreadable)
            return
        }
        val size = R.string.file_properties_basic_size to
            file.attributes.fileSize.formatHumanReadable(context)
        showInfo(file, null, details + size)
    }

    private fun showInfo(
        file: FileItem,
        @StringRes note: Int? = null,
        details: List<Pair<Int, String>> = emptyList()
    ) {
        removeContents()
        val column = LinearLayout(context)
        column.orientation = LinearLayout.VERTICAL
        column.gravity = Gravity.CENTER
        column.setPadding(dp(24), dp(24), dp(24), dp(24) + scrollPaddingBottom)
        val artwork = newArtwork(file)
        column.addView(artwork, LinearLayout.LayoutParams(dp(152), dp(152)))
        if (showsFacts) {
            val name = newText(com.google.android.material.R.attr.textAppearanceHeadline6, true)
            name.text = file.name
            column.addView(name, belowPrevious(16))
            val type = newText(com.google.android.material.R.attr.textAppearanceBody2, false)
            type.text = file.getMimeTypeName(context)
            column.addView(type, belowPrevious(4))
        }
        if (note != null) {
            val text = newText(com.google.android.material.R.attr.textAppearanceBody2, false)
            text.setText(note)
            column.addView(text, belowPrevious(16))
        }
        if (details.isNotEmpty()) {
            val facts = LinearLayout(context)
            facts.orientation = LinearLayout.VERTICAL
            PreviewFacts.show(facts, details)
            val factsWidth = min(width - dp(48), dp(MAX_FACTS_WIDTH_DP))
            column.addView(
                facts, LinearLayout.LayoutParams(
                    if (factsWidth > 0) factsWidth else ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(16) }
            )
        }
        val scroll = BounceScrollView(context)
        scroll.isFillViewport = true
        scroll.isVerticalScrollBarEnabled = false
        scroll.addView(
            column, LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        addView(scroll, matchParent())
    }

    private fun showAudio(file: FileItem): AudioPreviewView {
        removeContents()
        val player = AudioPreviewView(context, file, newArtwork(file), showsFacts) {
            onTap?.invoke()
        }
        player.bottomRoom = scrollPaddingBottom
        player.isCurrent = isCurrent
        audio = player
        addView(player, matchParent())
        return player
    }

    private fun newArtwork(file: FileItem): FrameLayout {
        val artwork = FrameLayout(context)
        artwork.setBackgroundResource(R.drawable.lf_grid_tile)
        artwork.clipToOutline = true
        val icon = newIcon(file)
        artwork.addView(icon, LayoutParams(dp(72), dp(72), Gravity.CENTER))
        // Pictures and PDFs that end up with their facts have already failed to load.
        val kind = PreviewPolicy.kind(file.mimeType)
        val hasArtwork = (kind == PreviewKind.INFO || kind == PreviewKind.AUDIO) &&
            file.path.isLocalPath && file.supportsThumbnail
        if (hasArtwork) {
            val isApk = file.mimeType.isApk
            val image = ImageView(context)
            image.scaleType =
                if (isApk) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
            image.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            val size = if (isApk) dp(96) else ViewGroup.LayoutParams.MATCH_PARENT
            artwork.addView(image, LayoutParams(size, size, Gravity.CENTER))
            image.load(file.path to file.attributes) {
                listener(onSuccess = { _, _ -> icon.isVisible = false })
            }
        }
        return artwork
    }

    private fun showProgress() {
        addView(
            ProgressBar(context), LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        list?.let {
            // Lines of text and pages stay a comfortable width in the middle of a wide card.
            val width = MeasureSpec.getSize(widthMeasureSpec)
            val side = max(dp(16), CategoryGridMath.sideInset(width, dp(MAX_LIST_WIDTH_DP)))
            val top = dp(12)
            val bottom = top + scrollPaddingBottom
            if (it.paddingLeft != side || it.paddingTop != top || it.paddingBottom != bottom) {
                it.setPadding(side, top, side, bottom)
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun newIcon(file: FileItem): ImageView {
        val icon = ImageView(context)
        icon.setImageResource(file.mimeType.iconRes)
        CategoryColors.colorForMime(context, file.mimeType.value)?.let { icon.setColorFilter(it) }
        icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        return icon
    }

    private fun newText(@AttrRes appearance: Int, isPrimary: Boolean): TextView {
        val text = TextView(context)
        TextViewCompat.setTextAppearance(text, context.getResourceIdByAttr(appearance))
        text.setTextColor(textColor(context, isPrimary))
        text.gravity = Gravity.CENTER_HORIZONTAL
        return text
    }

    private fun belowPrevious(marginDp: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(marginDp) }

    private fun matchParent(): LayoutParams =
        LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

    private fun dp(value: Int): Int = (value * density).roundToInt()

    private class TextChunksAdapter(
        private val preview: TextPreview,
        private val isCode: Boolean
    ) : RecyclerView.Adapter<TextChunksAdapter.ViewHolder>() {
        class ViewHolder(val text: TextView) : RecyclerView.ViewHolder(text) {
            val typeface: Typeface? = text.typeface
        }

        override fun getItemCount(): Int =
            preview.chunks.size + if (preview.isTruncated) 1 else 0

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val context = parent.context
            val text = TextView(context)
            text.layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            TextViewCompat.setTextAppearance(
                text,
                context.getResourceIdByAttr(com.google.android.material.R.attr.textAppearanceBody2)
            )
            return ViewHolder(text)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val text = holder.text
            val isNote = position == preview.chunks.size
            text.typeface = if (isCode && !isNote) Typeface.MONOSPACE else holder.typeface
            text.setTextColor(textColor(text.context, !isNote))
            if (isNote) {
                text.setText(R.string.lf_preview_text_truncated)
            } else {
                text.text = preview.chunks[position]
            }
            val top = if (isNote) (16 * text.resources.displayMetrics.density).roundToInt() else 0
            text.setPadding(0, top, 0, 0)
        }
    }

    private companion object {
        const val PROGRESS_DELAY_MILLIS = 250L
        const val SETTLE_MILLIS = 400L
        const val MAX_IMAGE_SIZE = 2560
        const val MAX_PHOTO_SCALE = 5f
        const val DOUBLE_TAP_PHOTO_SCALE = 2.5f
        const val MAX_LIST_WIDTH_DP = 760
        const val MAX_FACTS_WIDTH_DP = 480

        /** One read at a time from archives and the network, however fast pages are swiped. */
        val remoteReads = Semaphore(1)

        fun textColor(context: Context, isPrimary: Boolean) =
            context.getColorStateListByAttr(
                if (isPrimary) {
                    android.R.attr.textColorPrimary
                } else {
                    android.R.attr.textColorSecondary
                }
            )
    }
}
