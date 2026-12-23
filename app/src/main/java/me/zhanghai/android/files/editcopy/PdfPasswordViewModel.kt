/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.editcopy

import androidx.annotation.StringRes
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import java8.nio.file.Path
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.application
import java.io.File

sealed class PdfPasswordState {
    object Checking : PdfPasswordState()
    class Form(val protection: PdfProtection, @StringRes val errorRes: Int? = null) :
        PdfPasswordState()
    class Running(val protection: PdfProtection) : PdfPasswordState()
    class Done(val name: String) : PdfPasswordState()
    class Failed(val message: String?) : PdfPasswordState()
}

/** Passwords only pass through; neither this nor the dialog keeps or logs them. */
class PdfPasswordViewModel : ViewModel() {
    private val _state = MutableLiveData<PdfPasswordState>(PdfPasswordState.Checking)
    val state: LiveData<PdfPasswordState>
        get() = _state

    private var job: Job? = null

    private var work: File? = null

    private var isInspected = false

    fun inspect(path: Path) {
        if (isInspected) {
            return
        }
        isInspected = true
        runInBackground { checkCancelled ->
            val directory = createWorkDirectory().also { work = it }
            val source = File(directory, SOURCE_NAME)
            path.copyToLocalFile(source, checkCancelled)
            PdfPasswordState.Form(PdfPasswords.inspect(source, directory))
        }
    }

    /** Adds [password] to a PDF without protection, or removes the protection with it. */
    fun save(path: Path, password: String) {
        val protection = (_state.value as? PdfPasswordState.Form)?.protection ?: return
        val work = work ?: return
        _state.value = PdfPasswordState.Running(protection)
        runInBackground { checkCancelled ->
            val source = File(work, SOURCE_NAME)
            val target = File(work, "target")
            val isProtecting = protection == PdfProtection.NONE
            try {
                if (isProtecting) {
                    PdfPasswords.protect(source, password, target, work, checkCancelled)
                } else if (!PdfPasswords.unlock(
                        source, password, protection == PdfProtection.RESTRICTED, target, work,
                        checkCancelled
                    )) {
                    return@runInBackground PdfPasswordState.Form(
                        protection, R.string.edit_copy_pdf_error_not_owner
                    )
                }
            } catch (e: InvalidPasswordException) {
                return@runInBackground PdfPasswordState.Form(
                    protection, R.string.edit_copy_pdf_error_wrong_password
                )
            } catch (e: CancellationException) {
                // It is an IllegalStateException, not to be taken for the case below.
                throw e
            } catch (e: IllegalArgumentException) {
                return@runInBackground PdfPasswordState.Form(
                    protection, R.string.edit_copy_pdf_error_characters
                )
            }
            val name = application.getString(
                if (isProtecting) {
                    R.string.edit_copy_pdf_protected_name_format
                } else {
                    R.string.edit_copy_pdf_unlocked_name_format
                }, EditCopyNames.withoutExtension(path.fileName.toString())
            )
            val result = target.saveAsNewFile(path.parent, name, checkCancelled)
            PdfPasswordState.Done(result.fileName.toString())
        }
    }

    private fun runInBackground(block: (checkCancelled: () -> Unit) -> PdfPasswordState) {
        job = viewModelScope.launch(Dispatchers.IO) {
            val context = coroutineContext
            val state = try {
                block { context.ensureActive() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                PdfPasswordState.Failed(e.localizedMessage)
            } catch (e: OutOfMemoryError) {
                e.printStackTrace()
                PdfPasswordState.Failed(e.localizedMessage)
            }
            context.ensureActive()
            _state.postValue(state)
        }
    }

    fun cancel() {
        job?.cancel()
    }

    override fun onCleared() {
        cancel()
        work?.deleteRecursively()
    }

    companion object {
        private const val SOURCE_NAME = "source"
    }
}
