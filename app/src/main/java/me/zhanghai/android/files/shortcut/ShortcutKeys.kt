/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.shortcut

/** What a pinned shortcut is known by, without Android so that it can be tested. */
object ShortcutKeys {
    /**
     * The key (a path or URI) of [target] after [from] became [to], which also moves what is
     * inside it, or null when [target] stays where it is.
     */
    fun moved(target: String, from: String, to: String): String? {
        if (from == to) {
            return null
        }
        if (target == from) {
            return to
        }
        val prefix = from.trimEnd('/') + "/"
        return if (target.startsWith(prefix)) {
            to.trimEnd('/') + "/" + target.substring(prefix.length)
        } else {
            null
        }
    }

    /**
     * [base], or a variant of it that no shortcut in [used] has. A renamed folder's shortcut keeps
     * the id it was made with, so a new folder at the old path needs another one.
     */
    fun unusedId(base: String, used: Collection<String>): String {
        var id = base
        var number = 2
        while (id in used) {
            id = "$base#${number++}"
        }
        return id
    }
}
