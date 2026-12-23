/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import java8.nio.file.Path

/**
 * [movedFolders] is null for an ordinary search. While files wait to be pasted only folders are
 * found, leaving out these and what is in them, which can't be pasted into themselves.
 */
data class SearchState(
    val isSearching: Boolean,
    val query: String,
    val movedFolders: List<Path>? = null,
    val folderOnly: Boolean = false
)
