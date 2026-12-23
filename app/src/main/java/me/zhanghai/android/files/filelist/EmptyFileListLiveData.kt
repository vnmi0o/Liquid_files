/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.util.CloseableLiveData
import me.zhanghai.android.files.util.Stateful
import me.zhanghai.android.files.util.Success

/** What the search page lists while nothing is typed. */
class EmptyFileListLiveData : CloseableLiveData<Stateful<List<FileItem>>>() {
    init {
        loadValue()
    }

    fun loadValue() {
        value = Success(emptyList())
    }

    override fun close() {}
}
