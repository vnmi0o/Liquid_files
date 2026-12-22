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
import java.util.EnumMap

object StorageScanner {
    /** Blocking; call off the main thread. Sizes come from MediaStore, totals from StatFs. */
    fun scan(context: Context, nowMillis: Long = System.currentTimeMillis()): StorageSnapshot {
        @Suppress("DEPRECATION")
        val stat = StatFs(Environment.getExternalStorageDirectory().path)
        val total = stat.totalBytes
        val free = stat.availableBytes
        val measured = EnumMap<StorageCategory, Long>(StorageCategory::class.java)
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
                    val category = CategoryClassifier.classify(it.getString(1), it.getString(2))
                        ?: continue
                    measured[category] = (measured[category] ?: 0L) + it.getLong(0)
                }
            }
        } catch (e: SecurityException) {
            measured.clear()
        } catch (e: IllegalArgumentException) {
            measured.clear()
        } catch (e: UnsupportedOperationException) {
            measured.clear()
        }
        val categories = StorageMath.categories(total, free, measured, appsMeasured = false)
        return StorageSnapshot(total, free, categories, nowMillis)
    }
}
