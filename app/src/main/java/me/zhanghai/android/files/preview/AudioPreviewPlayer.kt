/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java8.nio.file.Path
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.file.fileProviderUri
import java.io.FileNotFoundException

/**
 * The one audio file being previewed, shared by all the views that show it, so that it carries on
 * when the pane is expanded or the screen is rotated. It is released when no view shows it any
 * more. Only used on the main thread.
 */
internal object AudioPreviewPlayer {
    interface Client {
        val audioPath: Path?

        /** Whether this is on screen as the file being looked at. */
        val isShowingAudio: Boolean

        fun onAudioChanged()
    }

    class State(
        val isPlaying: Boolean,
        val isPreparing: Boolean,
        val hasError: Boolean,
        val positionMillis: Int,
        val durationMillis: Int
    )

    private class Session(val path: Path) {
        var player: MediaPlayer? = null
        var job: Job? = null
        var isPrepared = false
        var isSeeking = false
        var playWhenReady = false
        var hasError = false
        var position = 0
        var duration = 0

        val currentPosition: Int
            get() {
                val player = player
                return if (player != null && isPrepared && !isSeeking) {
                    player.currentPosition
                } else {
                    position
                }
            }
    }

    private const val RELAUNCH_MILLIS = 1500L

    private val clients = mutableSetOf<Client>()
    private var session: Session? = null

    private val scope = MainScope()
    private val handler = Handler(Looper.getMainLooper())
    private var isRelaunching = false
    private val endRelaunch = Runnable {
        isRelaunching = false
        releaseIfNotShown()
    }
    private val check = Runnable { releaseIfNotShown() }

    private val audioManager by lazy { application.getSystemService(AudioManager::class.java)!! }
    private val audioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }
    private val focusListener = AudioManager.OnAudioFocusChangeListener {
        if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            pause()
        }
    }
    // An AudioFocusRequest, which older versions do not have.
    private var focusRequest: Any? = null

    /** Headphones were unplugged. */
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            pause()
        }
    }
    private var isNoisyReceiverRegistered = false

    fun attach(client: Client) {
        clients += client
    }

    fun detach(client: Client) {
        clients -= client
        checkClients()
    }

    /** Looks again, once the views have settled, at whether anything still shows the file. */
    fun checkClients() {
        handler.removeCallbacks(check)
        handler.post(check)
    }

    /** The activity is being recreated; its new views get a moment to take over. */
    fun onRelaunch() {
        isRelaunching = true
        handler.removeCallbacks(endRelaunch)
        handler.postDelayed(endRelaunch, RELAUNCH_MILLIS)
    }

    private fun releaseIfNotShown() {
        val session = session ?: return
        if (isRelaunching) {
            return
        }
        val showing = clients.filter { it.audioPath == session.path }
        when {
            showing.any { it.isShowingAudio } -> {}
            // Swiped past or hidden: it may be come back to.
            showing.isNotEmpty() -> standBy(session.path)
            else -> release()
        }
    }

    /** Another file is now the one being looked at. */
    fun onFileShown(path: Path) {
        val session = session ?: return
        if (session.path != path) {
            standBy(session.path)
        }
    }

    fun state(path: Path): State {
        val session = session?.takeIf { it.path == path }
            ?: return State(false, false, false, 0, 0)
        return State(
            session.playWhenReady && session.isPrepared,
            session.playWhenReady && !session.isPrepared, session.hasError,
            session.currentPosition, session.duration
        )
    }

    fun toggle(path: Path) {
        val session = sessionFor(path)
        if (session.playWhenReady) {
            pause()
            return
        }
        session.playWhenReady = true
        session.hasError = false
        when {
            session.isPrepared -> start(session)
            // Else it starts once the file that is being opened is ready.
            session.player == null && session.job?.isActive != true -> open(session)
        }
        notifyClients()
    }

    fun seek(path: Path, positionMillis: Int) {
        val session = sessionFor(path)
        session.position = positionMillis
        val player = session.player
        if (player != null && session.isPrepared) {
            seekPlayer(session, player, positionMillis)
        }
        notifyClients()
    }

    fun pause() {
        val session = session ?: return
        session.playWhenReady = false
        val player = session.player
        if (player != null && session.isPrepared && player.isPlaying) {
            player.pause()
        }
        stopListening()
        notifyClients()
    }

    /** Gives back the player but remembers where it was. */
    fun standBy(path: Path) {
        val session = session?.takeIf { it.path == path } ?: return
        if (session.player == null && session.job == null) {
            return
        }
        session.position = session.currentPosition
        session.playWhenReady = false
        releasePlayer(session)
        stopListening()
        notifyClients()
    }

    private fun release() {
        val session = session ?: return
        releasePlayer(session)
        stopListening()
        this.session = null
        notifyClients()
    }

    private fun sessionFor(path: Path): Session {
        session?.let {
            if (it.path == path) {
                return it
            }
            release()
        }
        return Session(path).also { session = it }
    }

    private fun open(session: Session) {
        session.job = scope.launch {
            // Made here so that it calls back on the main thread.
            val player = MediaPlayer()
            var isHandedOver = false
            try {
                player.setAudioAttributes(audioAttributes)
                // Through the provider also reaches files which the system cannot open itself.
                withContext(Dispatchers.IO) {
                    val descriptor = application.contentResolver
                        .openAssetFileDescriptor(session.path.fileProviderUri, "r")
                        ?: throw FileNotFoundException(session.path.toString())
                    descriptor.use { player.setDataSource(it) }
                }
                setListeners(session, player)
                session.player = player
                isHandedOver = true
                player.prepareAsync()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A file given up on must not disturb whatever came after it.
                ensureActive()
                e.printStackTrace()
                fail(session)
            } finally {
                if (!isHandedOver) {
                    player.release()
                }
            }
        }
    }

    private fun setListeners(session: Session, player: MediaPlayer) {
        player.setOnPreparedListener {
            session.isPrepared = true
            session.duration = player.duration.coerceAtLeast(0)
            if (session.position > 0) {
                seekPlayer(session, player, session.position)
            }
            if (session.playWhenReady) {
                start(session)
            }
            notifyClients()
        }
        player.setOnSeekCompleteListener {
            session.isSeeking = false
            notifyClients()
        }
        player.setOnCompletionListener {
            session.playWhenReady = false
            session.position = 0
            seekPlayer(session, player, 0)
            stopListening()
            notifyClients()
        }
        player.setOnErrorListener { _, _, _ ->
            fail(session)
            true
        }
    }

    private fun seekPlayer(session: Session, player: MediaPlayer, positionMillis: Int) {
        session.position = positionMillis
        session.isSeeking = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            player.seekTo(positionMillis.toLong(), MediaPlayer.SEEK_CLOSEST)
        } else {
            player.seekTo(positionMillis)
        }
    }

    private fun start(session: Session) {
        val player = session.player ?: return
        if (!requestFocus()) {
            session.playWhenReady = false
            return
        }
        player.start()
        if (!isNoisyReceiverRegistered) {
            ContextCompat.registerReceiver(
                application, noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            isNoisyReceiverRegistered = true
        }
    }

    private fun fail(session: Session) {
        releasePlayer(session)
        session.playWhenReady = false
        session.hasError = true
        stopListening()
        notifyClients()
    }

    private fun releasePlayer(session: Session) {
        session.job?.cancel()
        session.job = null
        session.player?.release()
        session.player = null
        session.isPrepared = false
        session.isSeeking = false
    }

    /** For a short listen; other music comes back afterwards. */
    private fun requestFocus(): Boolean {
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = focusRequest as AudioFocusRequest?
                ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(audioAttributes)
                    .setOnAudioFocusChangeListener(focusListener)
                    .build()
                    .also { focusRequest = it }
            audioManager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
            )
        }
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun stopListening() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            (focusRequest as AudioFocusRequest?)?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusListener)
        }
        if (isNoisyReceiverRegistered) {
            application.unregisterReceiver(noisyReceiver)
            isNoisyReceiverRegistered = false
        }
    }

    private fun notifyClients() {
        for (client in clients.toList()) {
            client.onAudioChanged()
        }
    }
}
