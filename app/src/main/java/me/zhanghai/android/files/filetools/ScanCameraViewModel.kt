/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import java.io.File

/** The photos taken so far. They outlive the process, as the files are listed in the saved state. */
class ScanCameraViewModel(private val state: SavedStateHandle) : ViewModel() {
    private val _photos = MutableLiveData<List<String>>(
        state.get<ArrayList<String>>(KEY_PHOTOS).orEmpty().filter { File(it).length() > 0 }
    )
    val photos: LiveData<List<String>> get() = _photos

    /** One photo at a time, and none is left behind by leaving while it is written. */
    private val _isSaving = MutableLiveData(false)
    val isSaving: LiveData<Boolean> get() = _isSaving

    fun onCaptureStarted() {
        _isSaving.value = true
    }

    fun onCaptureFinished(file: File?) {
        if (file != null) {
            val photos = _photos.value.orEmpty() + file.path
            _photos.value = photos
            state[KEY_PHOTOS] = ArrayList(photos)
        }
        _isSaving.value = false
    }

    private companion object {
        const val KEY_PHOTOS = "photos"
    }
}
