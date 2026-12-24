/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.editcopy

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java8.nio.file.Path
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

sealed class ImageConvertState {
    object Idle : ImageConvertState()
    class Running(val current: Int, val total: Int) : ImageConvertState()
    class Done(
        val saved: List<ConvertedImage>,
        val failed: List<String>,
        val maxSide: Int
    ) : ImageConvertState()
}

class ImageConvertViewModel : ViewModel() {
    private val _state = MutableLiveData<ImageConvertState>(ImageConvertState.Idle)
    val state: LiveData<ImageConvertState>
        get() = _state

    private var job: Job? = null

    fun convert(paths: List<Path>, options: ImageConvertOptions) {
        if (_state.value != ImageConvertState.Idle) {
            return
        }
        _state.value = ImageConvertState.Running(1, paths.size)
        job = viewModelScope.launch(Dispatchers.IO) {
            val context = coroutineContext
            val checkCancelled = { context.ensureActive() }
            val saved = mutableListOf<ConvertedImage>()
            val failed = mutableListOf<String>()
            val work = createWorkDirectory()
            try {
                paths.forEachIndexed { index, path ->
                    checkCancelled()
                    _state.postValue(ImageConvertState.Running(index + 1, paths.size))
                    try {
                        saved += ImageConverter.convert(path, options, work, checkCancelled)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        e.printStackTrace()
                        failed += path.fileName.toString()
                    } catch (e: OutOfMemoryError) {
                        e.printStackTrace()
                        failed += path.fileName.toString()
                    }
                }
            } finally {
                work.deleteRecursively()
            }
            checkCancelled()
            _state.postValue(ImageConvertState.Done(saved, failed, options.maxSide))
        }
    }

    fun cancel() {
        job?.cancel()
    }
}
