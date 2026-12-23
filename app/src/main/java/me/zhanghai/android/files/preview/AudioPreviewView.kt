/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import android.annotation.SuppressLint
import android.content.Context
import android.media.MediaMetadataRetriever
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.SeekBar
import androidx.core.view.ViewCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import java8.nio.file.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.compat.use
import me.zhanghai.android.files.databinding.LfAudioPlayerBinding
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.filelist.name
import me.zhanghai.android.files.home.CategoryGridMath
import me.zhanghai.android.files.util.activity
import me.zhanghai.android.files.util.layoutInflater
import me.zhanghai.android.files.util.setDataSource
import kotlin.math.max
import kotlin.math.roundToInt

/** The cover, the progress bar and the play button of an audio file. */
@SuppressLint("ViewConstructor")
internal class AudioPreviewView(
    context: Context,
    private val file: FileItem,
    private val artwork: View,
    private val showsFacts: Boolean,
    onTap: () -> Unit
) : FrameLayout(context), AudioPreviewPlayer.Client {
    private class Tags(val title: String?, val artist: String?, val durationMillis: Int)

    private val binding = LfAudioPlayerBinding.inflate(context.layoutInflater, this, true)
    private val density = resources.displayMetrics.density

    var isCurrent = false
        set(value) {
            if (field == value) {
                return
            }
            field = value
            AudioPreviewPlayer.checkClients()
        }

    /** What covers the end of this view. */
    var bottomRoom = 0
        set(value) {
            field = value
            binding.audioColumn.updatePadding(bottom = dp(PADDING_DP) + value)
            requestLayout()
        }

    private var taggedDurationMillis = 0
    private var isDragging = false

    private val tick = Runnable { render() }

    private val lifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            if (context.activity?.isChangingConfigurations == true) {
                AudioPreviewPlayer.onRelaunch()
            } else {
                AudioPreviewPlayer.standBy(file.path)
            }
        }
    }

    override val audioPath: Path
        get() = file.path

    override val isShowingAudio: Boolean
        get() = isCurrent && isAttachedToWindow && windowVisibility == VISIBLE && isShown

    init {
        binding.audioArtworkLayout.addView(
            artwork, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
        binding.audioColumn.setOnClickListener { onTap() }
        binding.audioTitleText.text = file.name
        binding.audioTitleText.isVisible = showsFacts
        if (!showsFacts) {
            binding.audioTitleText.maxLines = 1
        }
        binding.audioPlayButton.setOnClickListener { AudioPreviewPlayer.toggle(file.path) }
        setUpSeekBar()
        render()
    }

    /** Reads what the file says about itself. Only for files on this device. */
    suspend fun loadTags() {
        val tags = withContext(Dispatchers.IO) {
            try {
                MediaMetadataRetriever().use { retriever ->
                    retriever.setDataSource(file.path)
                    fun value(key: Int): String? =
                        retriever.extractMetadata(key)?.takeIf { it.isNotBlank() }
                    Tags(
                        value(MediaMetadataRetriever.METADATA_KEY_TITLE),
                        value(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                        value(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull() ?: 0
                    )
                }
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        } ?: return
        if (tags.title != null) {
            binding.audioTitleText.text = tags.title
            binding.audioTitleText.isVisible = true
        }
        binding.audioArtistText.text = tags.artist.orEmpty()
        // The pane lists the artist below.
        binding.audioArtistText.isVisible = showsFacts && tags.artist != null
        taggedDurationMillis = tags.durationMillis
        render()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setUpSeekBar() {
        val seekBar = binding.audioSeekBar
        seekBar.setOnTouchListener { view, event ->
            // Before the pager takes a sideways drag for a swipe to the next file.
            if (event.actionMasked == MotionEvent.ACTION_DOWN && view.isEnabled) {
                view.parent.requestDisallowInterceptTouchEvent(true)
            }
            false
        }
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(seekBar: SeekBar) {
                isDragging = true
            }

            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) {
                    return
                }
                if (isDragging) {
                    showTimes(progress, seekBar.max)
                } else {
                    // Keys and accessibility services.
                    AudioPreviewPlayer.seek(file.path, progress)
                }
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                isDragging = false
                AudioPreviewPlayer.seek(file.path, seekBar.progress)
            }
        })
    }

    private fun render() {
        removeCallbacks(tick)
        val state = AudioPreviewPlayer.state(file.path)
        val duration =
            if (state.durationMillis > 0) state.durationMillis else taggedDurationMillis
        val seekBar = binding.audioSeekBar
        seekBar.isEnabled = duration > 0
        if (!isDragging) {
            seekBar.max = duration
            seekBar.keyProgressIncrement = KEY_STEP_MILLIS
            seekBar.progress = state.positionMillis
            showTimes(state.positionMillis, duration)
        }
        val isStarted = state.isPlaying || state.isPreparing
        binding.audioPlayButton.setImageResource(
            if (isStarted) {
                R.drawable.lf_pause_icon_white_24dp
            } else {
                R.drawable.lf_play_icon_white_24dp
            }
        )
        binding.audioPlayButton.contentDescription = context.getString(
            if (isStarted) R.string.lf_audio_pause else R.string.lf_preview_play
        )
        binding.audioProgress.isInvisible = !state.isPreparing
        binding.audioErrorText.isVisible = state.hasError
        keepScreenOn = state.isPlaying
        if (state.isPlaying && isAttachedToWindow) {
            postDelayed(
                tick,
                PlaybackTimes.tickDelayMillis(state.positionMillis.toLong(), TICK_MILLIS)
            )
        }
    }

    private fun showTimes(position: Int, duration: Int) {
        val elapsed = PlaybackTimes.format(
            PlaybackTimes.elapsedSeconds(position.toLong(), duration.toLong())
        )
        val remaining = if (duration > 0) {
            PlaybackTimes.format(
                PlaybackTimes.remainingSeconds(position.toLong(), duration.toLong())
            )
        } else {
            null
        }
        binding.audioElapsedText.text = elapsed
        binding.audioElapsedText.contentDescription =
            context.getString(R.string.lf_audio_elapsed_format, elapsed)
        binding.audioRemainingText.text = remaining?.let { "-$it" }.orEmpty()
        binding.audioRemainingText.contentDescription =
            remaining?.let { context.getString(R.string.lf_audio_remaining_format, it) }
        ViewCompat.setStateDescription(
            binding.audioSeekBar,
            remaining?.let {
                context.getString(
                    R.string.lf_audio_position_format, elapsed,
                    PlaybackTimes.format(duration / 1000L)
                )
            }
        )
    }

    override fun onAudioChanged() {
        render()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()

        AudioPreviewPlayer.attach(this)
        (context.activity as? LifecycleOwner)?.lifecycle?.addObserver(lifecycleObserver)
        render()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()

        removeCallbacks(tick)
        (context.activity as? LifecycleOwner)?.lifecycle?.removeObserver(lifecycleObserver)
        if (context.activity?.isChangingConfigurations == true) {
            AudioPreviewPlayer.onRelaunch()
        }
        AudioPreviewPlayer.detach(this)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)

        if (context.activity?.isChangingConfigurations == true) {
            AudioPreviewPlayer.onRelaunch()
        }
        AudioPreviewPlayer.checkClients()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // The progress bar stays a comfortable width in the middle of a wide card.
        val side = max(
            dp(PADDING_DP),
            CategoryGridMath.sideInset(
                MeasureSpec.getSize(widthMeasureSpec), dp(MAX_WIDTH_DP)
            )
        )
        if (binding.audioColumn.paddingLeft != side) {
            binding.audioColumn.updatePadding(left = side, right = side)
        }
        // The cover gets the room that the controls leave, and gives way to them in a low view.
        val textDp = if (showsFacts) TEXT_DP else PANE_TEXT_DP
        val room = MeasureSpec.getSize(heightMeasureSpec) - bottomRoom - dp(CONTROLS_DP) -
            (textDp * density * resources.configuration.fontScale).roundToInt()
        val size = minOf(room, MeasureSpec.getSize(widthMeasureSpec) - dp(2 * PADDING_DP))
            .coerceAtMost(dp(MAX_ARTWORK_DP))
        val layout = binding.audioArtworkLayout
        val isShownNow = size >= dp(MIN_ARTWORK_DP)
        val newSize = if (isShownNow) size else 0
        if (layout.layoutParams.height != newSize) {
            layout.layoutParams.width = newSize
            layout.layoutParams.height = newSize
            layout.isVisible = isShownNow
            layout.requestLayout()
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()

    private companion object {
        const val PADDING_DP = 16
        /** The padding, margins, progress bar and play button. */
        const val CONTROLS_DP = 164
        const val TEXT_DP = 60
        const val PANE_TEXT_DP = 40
        const val MIN_ARTWORK_DP = 64
        const val MAX_ARTWORK_DP = 280
        const val MAX_WIDTH_DP = 480
        const val KEY_STEP_MILLIS = 5000
        const val TICK_MILLIS = 250L
    }
}
