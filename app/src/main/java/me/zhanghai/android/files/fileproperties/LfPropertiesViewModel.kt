/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.fileproperties

import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java8.nio.file.FileVisitResult
import java8.nio.file.Files
import java8.nio.file.Path
import java8.nio.file.SimpleFileVisitor
import java8.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.fileproperties.apk.ApkInfoLiveData
import me.zhanghai.android.files.fileproperties.apk.FilePropertiesApkTabFragment
import me.zhanghai.android.files.fileproperties.audio.AudioInfoLiveData
import me.zhanghai.android.files.fileproperties.audio.FilePropertiesAudioTabFragment
import me.zhanghai.android.files.fileproperties.image.FilePropertiesImageTabFragment
import me.zhanghai.android.files.fileproperties.image.ImageInfoLiveData
import me.zhanghai.android.files.fileproperties.video.FilePropertiesVideoTabFragment
import me.zhanghai.android.files.fileproperties.video.VideoInfoLiveData
import java.io.IOException

/** What the one-page properties show, read with the same code as the tabs behind it. */
class LfPropertiesViewModel(file: FileItem) : ViewModel() {
    class Contents(val contents: FolderContents, val isComplete: Boolean)

    val image = if (FilePropertiesImageTabFragment.isAvailable(file)) {
        ImageInfoLiveData(file.path, file.mimeType)
    } else {
        null
    }
    val video = if (FilePropertiesVideoTabFragment.isAvailable(file)) {
        VideoInfoLiveData(file.path)
    } else {
        null
    }
    val audio = if (FilePropertiesAudioTabFragment.isAvailable(file)) {
        AudioInfoLiveData(file.path)
    } else {
        null
    }
    val apk = if (FilePropertiesApkTabFragment.isAvailable(file)) {
        ApkInfoLiveData(file.path)
    } else {
        null
    }

    /** For a folder: what is in it, growing while it is counted. */
    val contents = MutableLiveData<Contents>()

    init {
        if (file.attributes.isDirectory) {
            count(file.path)
        }
    }

    private fun count(directory: Path) {
        val counted = FolderContents()
        contents.value = Contents(counted, false)
        viewModelScope.launch(Dispatchers.IO) {
            var lastMillis = System.currentTimeMillis()
            try {
                Files.walkFileTree(directory, object : SimpleFileVisitor<Path>() {
                    override fun preVisitDirectory(
                        folder: Path,
                        attributes: BasicFileAttributes
                    ): FileVisitResult =
                        if (folder == directory) FileVisitResult.CONTINUE else add(attributes)

                    override fun visitFile(
                        file: Path,
                        attributes: BasicFileAttributes
                    ): FileVisitResult = add(attributes)

                    override fun visitFileFailed(
                        file: Path,
                        exception: IOException
                    ): FileVisitResult = FileVisitResult.CONTINUE

                    override fun postVisitDirectory(
                        folder: Path,
                        exception: IOException?
                    ): FileVisitResult = FileVisitResult.CONTINUE

                    private fun add(attributes: BasicFileAttributes): FileVisitResult {
                        ensureActive()
                        counted.add(attributes.isDirectory, attributes.size())
                        val now = System.currentTimeMillis()
                        if (now - lastMillis >= UPDATE_MILLIS) {
                            lastMillis = now
                            contents.postValue(Contents(counted, false))
                        }
                        return FileVisitResult.CONTINUE
                    }
                })
            } catch (e: IOException) {
                e.printStackTrace()
            }
            contents.postValue(Contents(counted, true))
        }
    }

    override fun onCleared() {
        image?.close()
        video?.close()
        audio?.close()
        apk?.close()
    }

    private companion object {
        const val UPDATE_MILLIS = 200L
    }
}
