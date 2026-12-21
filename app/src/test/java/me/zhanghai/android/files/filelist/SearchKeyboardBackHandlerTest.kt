package me.zhanghai.android.files.filelist

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchKeyboardBackHandlerTest {
    @Test
    fun hidesKeyboardFirstWhileSearching() {
        assertTrue(shouldBackOnlyHideKeyboard(isSearching = true, isKeyboardVisible = true))
    }

    @Test
    fun leavesSearchWhenKeyboardHidden() {
        assertFalse(shouldBackOnlyHideKeyboard(isSearching = true, isKeyboardVisible = false))
    }

    @Test
    fun ignoresKeyboardWhenNotSearching() {
        assertFalse(shouldBackOnlyHideKeyboard(isSearching = false, isKeyboardVisible = true))
    }
}
