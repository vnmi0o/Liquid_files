/*
 * Copyright (c) 2024 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.viewer.saveas

import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import java8.nio.file.Path
import java8.nio.file.Paths
import java.io.File
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.asMimeTypeOrNull
import me.zhanghai.android.files.filejob.FileJobService
import me.zhanghai.android.files.filelist.FileListActivity
import me.zhanghai.android.files.util.saveAsPath
import me.zhanghai.android.files.util.showToast

/**
 * Saves what another app sends straight into Downloads under its own name, numbered if that is
 * taken, and says so with a check. Without access to all files, the folder is picked by hand.
 */
class SaveAsActivity : AppActivity() {
    private val createFileLauncher =
        registerForActivityResult(FileListActivity.CreateFileContract(), ::onCreateFileResult)

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val intent = intent
        val path = intent.saveAsPath
        if (path == null) {
            showToast(R.string.save_as_error)
            finish()
            return
        }
        val name = path.fileName.toString()
        @Suppress("DEPRECATION")
        val downloads =
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            !Environment.isExternalStorageManager()) {
            val mimeType = intent.type?.asMimeTypeOrNull() ?: MimeType.ANY
            // A recreated instance still has the picker above it and gets its result.
            if (savedInstanceState == null) {
                createFileLauncher.launch(Triple(mimeType, name, Paths.get(downloads.path)))
            }
            return
        }
        // A recreated instance must not save again.
        if (savedInstanceState != null) {
            finish()
            return
        }
        val target = SaveNames.free(name) { File(downloads, it).exists() }
        val card = SavedCardView(this)
        // The save goes on in the background if this is dismissed early.
        card.setOnClickListener { finish() }
        setContentView(card)
        val showSaving = Runnable { card.showSaving(target) }
        handler.postDelayed(showSaving, SAVING_DELAY_MILLIS)
        FileJobService.save(path, Paths.get(downloads.path, target), this, replace = false) {
            handler.post {
                handler.removeCallbacks(showSaving)
                if (!it) {
                    // A failure is reported by the job itself.
                    finish()
                    return@post
                }
                if (isFinishing || isDestroyed) {
                    // Dismissed early, so say it where it can still be seen.
                    applicationContext.showToast(
                        applicationContext.getString(
                            R.string.save_as_success_format, target, downloads.name
                        )
                    )
                    return@post
                }
                card.showSaved(target, downloads.name)
                handler.postDelayed(::finish, SHOWN_MILLIS)
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun onCreateFileResult(result: Path?) {
        if (result == null) {
            finish()
            return
        }
        FileJobService.save(intent.saveAsPath!!, result, this)
        finish()
    }

    private companion object {
        const val SAVING_DELAY_MILLIS = 300L
        const val SHOWN_MILLIS = 1600L
    }
}
