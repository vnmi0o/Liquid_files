/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileKeysTest {
    @Test
    fun everyActionWorksWithoutMediaKeys() {
        assertEquals(FileKeyAction.RENAME, FileKeys.actionFor(KeyEvent.KEYCODE_F2))
        assertEquals(FileKeyAction.RENAME, FileKeys.actionFor(KeyEvent.KEYCODE_ENTER, ctrl = true))
        assertEquals(FileKeyAction.REFRESH, FileKeys.actionFor(KeyEvent.KEYCODE_F5))
        assertEquals(FileKeyAction.REFRESH, FileKeys.actionFor(KeyEvent.KEYCODE_R, ctrl = true))
        assertEquals(FileKeyAction.DELETE, FileKeys.actionFor(KeyEvent.KEYCODE_FORWARD_DEL))
        assertEquals(FileKeyAction.DELETE, FileKeys.actionFor(KeyEvent.KEYCODE_D, ctrl = true))
    }

    @Test
    fun modifiersMatter() {
        assertEquals(FileKeyAction.COPY, FileKeys.actionFor(KeyEvent.KEYCODE_C, ctrl = true))
        assertEquals(
            FileKeyAction.COPY_PATH,
            FileKeys.actionFor(KeyEvent.KEYCODE_C, ctrl = true, shift = true)
        )
        assertEquals(
            FileKeyAction.NEW_FOLDER,
            FileKeys.actionFor(KeyEvent.KEYCODE_N, ctrl = true, shift = true)
        )
        assertNull(FileKeys.actionFor(KeyEvent.KEYCODE_N, ctrl = true))
        assertNull(FileKeys.actionFor(KeyEvent.KEYCODE_C))
        assertNull(FileKeys.actionFor(KeyEvent.KEYCODE_C, ctrl = true, meta = true))
        assertNull(FileKeys.actionFor(KeyEvent.KEYCODE_FORWARD_DEL, shift = true))
    }

    @Test
    fun backspaceGoesUpAndNeverDeletesAlone() {
        assertEquals(FileKeyAction.UP, FileKeys.actionFor(KeyEvent.KEYCODE_DEL))
        assertEquals(FileKeyAction.UP, FileKeys.actionFor(KeyEvent.KEYCODE_DPAD_LEFT, alt = true))
        assertNull(FileKeys.actionFor(KeyEvent.KEYCODE_DPAD_LEFT))
    }

    @Test
    fun textFieldsKeepTheirKeys() {
        assertFalse(FileKeys.isAllowedInText(FileKeyAction.UP, true))
        assertFalse(FileKeys.isAllowedInText(FileKeyAction.OPEN, true))
        assertFalse(FileKeys.isAllowedInText(FileKeyAction.DELETE, false))
        assertTrue(FileKeys.isAllowedInText(FileKeyAction.COPY, true))
        assertTrue(FileKeys.isAllowedInText(FileKeyAction.REFRESH, false))
    }
}
