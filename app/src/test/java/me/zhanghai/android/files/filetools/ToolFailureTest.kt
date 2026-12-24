/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import java8.nio.file.AccessDeniedException
import java8.nio.file.FileSystemException
import java8.nio.file.NoSuchFileException
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class ToolFailureTest {
    @Test
    fun theCauseCountsNotTheWrapper() {
        val error = ToolPageException(2, IOException("Not enough memory", OutOfMemoryError()))
        assertEquals(ToolFailure.NO_MEMORY, ToolFailure.of(error))
        assertEquals(
            ToolFailure.FILE_MISSING, ToolFailure.of(ToolPageException(1, NoSuchFileException("a")))
        )
    }

    @Test
    fun failuresOfTheFolderAreToldApart() {
        assertEquals(ToolFailure.NO_ACCESS, ToolFailure.of(AccessDeniedException("a")))
        assertEquals(
            ToolFailure.NO_SPACE,
            ToolFailure.of(FileSystemException("a", null, "write: No space left on device"))
        )
        assertEquals(ToolFailure.OTHER, ToolFailure.of(IOException()))
    }
}
