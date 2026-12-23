/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.valueCompat
import java.util.EnumMap

object StorageScanner {
    /** Blocking; call off the main thread. Sizes come from MediaStore, totals from StatFs. */
    fun scan(context: Context, nowMillis: Long = System.currentTimeMillis()): StorageSnapshot {
        @Suppress("DEPRECATION")
        val stat = StatFs(Environment.getExternalStorageDirectory().path)
        val total = stat.totalBytes
        val free = stat.availableBytes
        val measured = EnumMap<StorageCategory, Long>(StorageCategory::class.java)
        val counts = EnumMap<StorageCategory, Int>(StorageCategory::class.java)
        val showsHidden = Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Files.getContentUri("external")
        }
        try {
            val projection = arrayOf(
                MediaStore.Files.FileColumns.SIZE, MediaStore.Files.FileColumns.MIME_TYPE,
                MediaStore.Files.FileColumns.DATA
            )
            context.contentResolver.query(uri, projection, null, null, null)?.use {
                while (it.moveToNext()) {
                    val path = it.getString(2)
                    val category = CategoryClassifier.classify(it.getString(1), path) ?: continue
                    measured[category] = (measured[category] ?: 0L) + it.getLong(0)
                    // Counted by the rules of the category's screen; the sizes take everything.
                    if (path != null && !PrivatePaths.isPrivate(path) &&
                        (showsHidden || !HiddenPaths.isHidden(path))) {
                        counts[category] = (counts[category] ?: 0) + 1
                    }
                }
            }
        } catch (e: SecurityException) {
            measured.clear()
            counts.clear()
        } catch (e: IllegalArgumentException) {
            measured.clear()
            counts.clear()
        } catch (e: UnsupportedOperationException) {
            measured.clear()
            counts.clear()
        }
        val categories = StorageMath.categories(total, free, measured, appsMeasured = false)
        return StorageSnapshot(total, free, categories, nowMillis, counts)
    }
}
