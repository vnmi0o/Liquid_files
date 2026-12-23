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
        assertEquals(
            FileKeyAction.NEW_WINDOW, FileKeys.actionFor(KeyEvent.KEYCODE_N, ctrl = true)
        )
        assertNull(FileKeys.actionFor(KeyEvent.KEYCODE_C))
        assertNull(FileKeys.actionFor(KeyEvent.KEYCODE_C, ctrl = true, meta = true))
        assertEquals(
            FileKeyAction.DELETE_PERMANENTLY,
            FileKeys.actionFor(KeyEvent.KEYCODE_FORWARD_DEL, shift = true)
        )
    }

    @Test
    fun backspaceGoesBackAndNeverDeletesAlone() {
        assertEquals(FileKeyAction.BACK, FileKeys.actionFor(KeyEvent.KEYCODE_DEL))
        assertNull(FileKeys.actionFor(KeyEvent.KEYCODE_DPAD_LEFT))
    }

    @Test
    fun navigationMatchesExplorer() {
        assertEquals(
            FileKeyAction.BACK, FileKeys.actionFor(KeyEvent.KEYCODE_DPAD_LEFT, alt = true)
        )
        assertEquals(
            FileKeyAction.FORWARD, FileKeys.actionFor(KeyEvent.KEYCODE_DPAD_RIGHT, alt = true)
        )
        assertEquals(FileKeyAction.UP, FileKeys.actionFor(KeyEvent.KEYCODE_DPAD_UP, alt = true))
        assertEquals(
            FileKeyAction.PROPERTIES, FileKeys.actionFor(KeyEvent.KEYCODE_ENTER, alt = true)
        )
        assertEquals(FileKeyAction.GO_TO, FileKeys.actionFor(KeyEvent.KEYCODE_L, ctrl = true))
        assertEquals(
            FileKeyAction.SHOW_HIDDEN, FileKeys.actionFor(KeyEvent.KEYCODE_H, ctrl = true)
        )
        assertEquals(
            FileKeyAction.CLOSE_WINDOW, FileKeys.actionFor(KeyEvent.KEYCODE_W, ctrl = true)
        )
        assertEquals(FileKeyAction.CANCEL, FileKeys.actionFor(KeyEvent.KEYCODE_ESCAPE))
    }

    @Test
    fun textFieldsKeepTheirKeys() {
        assertFalse(FileKeys.isAllowedInText(FileKeyAction.UP, true))
        assertFalse(FileKeys.isAllowedInText(FileKeyAction.BACK, true))
        assertTrue(FileKeys.isAllowedInText(FileKeyAction.CANCEL, false))
        assertFalse(FileKeys.isAllowedInText(FileKeyAction.OPEN, true))
        assertFalse(FileKeys.isAllowedInText(FileKeyAction.DELETE, false))
        assertTrue(FileKeys.isAllowedInText(FileKeyAction.COPY, true))
        assertTrue(FileKeys.isAllowedInText(FileKeyAction.REFRESH, false))
    }

    @Test
    fun aChosenKeyReplacesTheDefaults() {
        val f7 = KeyCombo(KeyEvent.KEYCODE_F7)
        val custom = FileKeys.withBinding(emptyMap(), KeyCommand.RENAME, f7)
        assertEquals(
            FileKeyAction.RENAME, FileKeys.actionFor(KeyEvent.KEYCODE_F7, custom = custom)
        )
        assertNull(FileKeys.actionFor(KeyEvent.KEYCODE_F2, custom = custom))
        assertEquals(listOf(f7), FileKeys.keysFor(KeyCommand.RENAME, custom))
    }

    @Test
    fun aKeyHasOneCommand() {
        val ctrlC = FileKeys.combo(KeyEvent.KEYCODE_C, ctrl = true)
        var custom = FileKeys.withBinding(emptyMap(), KeyCommand.CUT, ctrlC)
        assertEquals(KeyCommand.CUT, FileKeys.commandFor(ctrlC, custom))
        assertTrue(FileKeys.keysFor(KeyCommand.COPY, custom).isEmpty())
        custom = FileKeys.withBinding(custom, KeyCommand.PASTE, ctrlC)
        assertEquals(KeyCommand.PASTE, FileKeys.commandFor(ctrlC, custom))
        assertFalse(KeyCommand.CUT in custom)
        custom = FileKeys.withBinding(custom, KeyCommand.PASTE, null)
        assertEquals(KeyCommand.COPY, FileKeys.commandFor(ctrlC, custom))
    }

    @Test
    fun openingAndLeavingKeepTheirKeys() {
        assertFalse(FileKeys.isAssignable(KeyCombo(KeyEvent.KEYCODE_ENTER)))
        assertFalse(FileKeys.isAssignable(KeyCombo(KeyEvent.KEYCODE_ESCAPE)))
        assertFalse(FileKeys.isAssignable(KeyCombo(KeyEvent.KEYCODE_DPAD_DOWN)))
        assertFalse(FileKeys.isAssignable(KeyCombo(KeyEvent.KEYCODE_A)))
        assertTrue(FileKeys.isAssignable(FileKeys.combo(KeyEvent.KEYCODE_K, ctrl = true)))
        assertTrue(FileKeys.isAssignable(KeyCombo(KeyEvent.KEYCODE_F7)))
    }

    @Test
    fun theNumberPadMatches() {
        assertEquals(
            FileKeyAction.ZOOM_IN, FileKeys.actionFor(KeyEvent.KEYCODE_NUMPAD_ADD, ctrl = true)
        )
        assertEquals(
            FileKeyAction.ZOOM_RESET, FileKeys.actionFor(KeyEvent.KEYCODE_NUMPAD_0, ctrl = true)
        )
    }

    @Test
    fun choicesAreSavedAndRead() {
        val custom = mapOf(
            KeyCommand.HOME to FileKeys.combo(KeyEvent.KEYCODE_H, alt = true),
            KeyCommand.SEARCH to KeyCombo(KeyEvent.KEYCODE_F9)
        )
        assertEquals(custom, FileKeys.decode(FileKeys.encode(custom)))
        assertTrue(FileKeys.decode(null).isEmpty())
        assertTrue(FileKeys.decode("GONE=1:2;HOME=x").isEmpty())
    }
}
