package me.zhanghai.android.files.viewer.saveas

import org.junit.Assert.assertEquals
import org.junit.Test

class SaveNamesTest {
    private fun free(name: String, vararg taken: String) = SaveNames.free(name) { it in taken }

    @Test
    fun keepsAFreeName() {
        assertEquals("notes.pdf", free("notes.pdf"))
    }

    @Test
    fun numbersATakenNameBeforeTheExtension() {
        assertEquals("notes (1).pdf", free("notes.pdf", "notes.pdf"))
        assertEquals("notes (3).pdf", free("notes.pdf", "notes.pdf", "notes (1).pdf", "notes (2).pdf"))
    }

    @Test
    fun handlesNamesWithoutAnExtension() {
        assertEquals("README (1)", free("README", "README"))
        assertEquals(".env (1)", free(".env", ".env"))
    }
}
