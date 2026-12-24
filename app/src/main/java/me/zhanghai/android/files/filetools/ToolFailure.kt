/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import java8.nio.file.AccessDeniedException
import java8.nio.file.NoSuchFileException
import me.zhanghai.android.files.provider.common.ReadOnlyFileSystemException
import java.io.FileNotFoundException
import java.io.IOException

/** Making the page with this [number], from 1, failed. */
class ToolPageException(val number: Int, cause: Throwable) : IOException(cause.message, cause)

/** Why a tool failed, as far as the user can do something about it. */
enum class ToolFailure {
    NO_MEMORY, FILE_MISSING, NO_ACCESS, NO_SPACE, OTHER;

    companion object {
        fun of(error: Throwable): ToolFailure {
            // Not further, in case the causes go in circles.
            val causes = generateSequence(error) { it.cause }.take(10).toList()
            return when {
                causes.any { it is OutOfMemoryError || it is StackOverflowError } -> NO_MEMORY
                causes.any { it.message.orEmpty().contains("No space left") } -> NO_SPACE
                causes.any { it is AccessDeniedException || it is ReadOnlyFileSystemException } ->
                    NO_ACCESS
                causes.any { it is NoSuchFileException || it is FileNotFoundException } ->
                    FILE_MISSING
                else -> OTHER
            }
        }
    }
}
