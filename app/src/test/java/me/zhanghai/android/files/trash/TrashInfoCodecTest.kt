/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.trash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrashInfoCodecTest {
    @Test
    fun roundTrip_keepsAwkwardNames() {
        val paths = listOf(
            "a.txt", "x/a b+c%20.txt", "x/line\nend\n", "\u0645\u0644\u0641/\uD83D\uDE00=&"
        )
        for (path in paths) {
            val info = TrashInfo(path, 1_700_000_000_000L)
            assertEquals(info, TrashInfoCodec.decode(TrashInfoCodec.encode(info)))
        }
    }

    @Test
    fun cutOffText_isNotAccepted() {
        val text = TrashInfoCodec.encode(TrashInfo("folder/a.txt", 5))
        for (length in text.indices) {
            assertNull(TrashInfoCodec.decode(text.substring(0, length)))
        }
    }

    @Test
    fun tamperedPaths_areNotAccepted() {
        for (path in listOf("..%2Fa", "%2Fdata%2Fa", "", "%zz", ".LiquidFilesTrash%2Fa")) {
            assertNull(TrashInfoCodec.decode("LiquidFilesTrash 1\ndeleted=5\npath=$path\nend\n"))
        }
    }
}
