/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.shortcut

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import java8.nio.file.Path
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.asMimeTypeOrNull
import me.zhanghai.android.files.file.guessFromPath
import me.zhanghai.android.files.filelist.FileListActivity
import me.zhanghai.android.files.filelist.OpenFileActivity
import me.zhanghai.android.files.folderstyle.FolderStyles
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.util.showToast
import java.net.URI
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Folders and files on the launcher's home screen. A pinned shortcut is redrawn when the colour or
 * icon of its folder changes, and follows its target when that is renamed or moved in this app.
 * Changes made by other apps cannot be noticed.
 */
object FileShortcuts {
    /** [key] is that of [FolderStyles.key]. */
    private class Pin(val id: String, var key: String, var mimeType: MimeType, var label: String)

    private const val UPDATE_DELAY_MS = 500L

    private val executor by lazy { Executors.newSingleThreadScheduledExecutor() }

    // The next three are only touched on the executor.
    private var pins: MutableMap<String, Pin>? = null
    private val changedIds = mutableSetOf<String>()
    private var isUpdateScheduled = false

    /** Asks the launcher for a shortcut to [path]. */
    fun pin(context: Context, path: Path, mimeType: MimeType, label: String) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            context.showToast(R.string.lf_shortcut_unsupported)
            return
        }
        val key = FolderStyles.key(path)
        val pinned = queryPins(context)
        val existing = pinned.firstOrNull { it.key == key && it.mimeType == mimeType }
        val id = existing?.id
            ?: ShortcutKeys.unusedId(path.toString(), pinned.map { it.id })
        val pin = Pin(id, key, mimeType, label.ifEmpty { path.toString() })
        val info = createShortcutInfo(context, pin)
        // Asking again for a pinned id keeps what it had, so bring it up to date first.
        if (existing != null) {
            ShortcutManagerCompat.updateShortcuts(context, listOf(info))
        }
        ShortcutManagerCompat.requestPinShortcut(context, info, null)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            context.showToast(R.string.shortcut_created)
        }
        // Whether the user accepts it is not reported; updating a missing id does nothing.
        executor.execute { loadedPins()[id] = pin }
    }

    /** The folders with these [FolderStyles.key]s look different now. */
    fun restyled(keys: Collection<String>) {
        val changedKeys = keys.toSet()
        executor.execute {
            for (pin in loadedPins().values) {
                if (pin.mimeType == MimeType.DIRECTORY && pin.key in changedKeys) {
                    changedIds += pin.id
                }
            }
            scheduleUpdate()
        }
    }

    /** What was at [from] is now at [to]. Called for every file a job moves. */
    fun moved(from: String, to: String) {
        executor.execute {
            for (pin in loadedPins().values) {
                val key = ShortcutKeys.moved(pin.key, from, to) ?: continue
                // Only a rename of the target itself changes its name, and maybe its type.
                if (pin.key == from) {
                    pathOf(key)?.fileName?.let { pin.label = it.toString() }
                    if (pin.mimeType != MimeType.DIRECTORY && extension(from) != extension(key)) {
                        pin.mimeType = MimeType.guessFromPath(key)
                    }
                }
                pin.key = key
                changedIds += pin.id
            }
            scheduleUpdate()
        }
    }

    private fun extension(key: String): String =
        key.substringAfterLast('/').substringAfterLast('.', "").lowercase()

    private fun loadedPins(): MutableMap<String, Pin> =
        pins ?: queryPins(application).associateByTo(mutableMapOf()) { it.id }.also { pins = it }

    private fun queryPins(context: Context): List<Pin> =
        runCatching {
            ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED)
                .mapNotNull { toPin(it) }
        }.getOrElse {
            it.printStackTrace()
            emptyList()
        }

    /** Null for shortcuts that do not lead to a folder or file, such as those of the manifest. */
    private fun toPin(info: ShortcutInfoCompat): Pin? =
        runCatching {
            val intent = info.intent
            val path = intent.extraPath
            val mimeType = if (intent.action == Intent.ACTION_VIEW) {
                MimeType.DIRECTORY
            } else {
                intent.type?.asMimeTypeOrNull()
            }
            if (path != null && mimeType != null) {
                Pin(info.id, FolderStyles.key(path), mimeType, info.shortLabel.toString())
            } else {
                null
            }
        }.getOrNull()

    private fun pathOf(key: String): Path? =
        runCatching { if (key.startsWith("/")) Paths.get(key) else Paths.get(URI.create(key)) }
            .getOrNull()

    /** Gathers the changes of a moment, as a job may move many files one by one. */
    private fun scheduleUpdate() {
        if (changedIds.isEmpty() || isUpdateScheduled) {
            return
        }
        isUpdateScheduled = true
        executor.schedule(Runnable { update() }, UPDATE_DELAY_MS, TimeUnit.MILLISECONDS)
    }

    private fun update() {
        isUpdateScheduled = false
        val pins = loadedPins()
        val infos = changedIds.toList().mapNotNull { id ->
            val info = pins[id]?.let { pin ->
                runCatching { createShortcutInfo(application, pin) }
                    .onFailure { it.printStackTrace() }
                    .getOrNull()
            }
            // What cannot be drawn now never will be.
            if (info == null) {
                changedIds -= id
            }
            info
        }
        if (infos.isEmpty()) {
            return
        }
        val isUpdated = runCatching {
            ShortcutManagerCompat.updateShortcuts(application, infos)
        }.onFailure { it.printStackTrace() }.getOrDefault(false)
        // Otherwise they stay, and go along with the next change.
        if (isUpdated) {
            infos.forEach { changedIds -= it.id }
        }
    }

    private fun createShortcutInfo(context: Context, pin: Pin): ShortcutInfoCompat {
        val path = pathOf(pin.key)!!
        val intent = if (pin.mimeType == MimeType.DIRECTORY) {
            FileListActivity.createViewIntent(path)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        } else {
            OpenFileActivity.createIntent(path, pin.mimeType)
        }
        return ShortcutInfoCompat.Builder(context, pin.id)
            .setShortLabel(pin.label)
            .setIntent(intent)
            .setIcon(
                IconCompat.createWithAdaptiveBitmap(
                    ShortcutIcons.create(context, path, pin.mimeType)
                )
            )
            .build()
    }
}
