/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.app

import androidx.core.content.edit

/**
 * Settings migrations that only this fork needs. They are kept out of AppUpgrader.kt, which
 * upstream extends with a new step on every release, so the two never touch the same lines.
 */
object ForkMigrations {
    private const val VERSION_CODE_LIQUIDFILES_1 = 41

    fun upgradeFrom(lastVersionCode: Int) {
        if (lastVersionCode < VERSION_CODE_LIQUIDFILES_1) {
            upgradeToLiquidFiles1()
        }
        // Continue with new `if`s on lastVersionCode instead of `else if`.
    }

    private fun upgradeToLiquidFiles1() {
        // Android 12+ used to default to the wallpaper-coloured Material 3 theme, which written-out
        // defaults kept alive; the monochrome theme replaces it.
        defaultSharedPreferences.edit { putBoolean("key_material_design_3", false) }
    }
}
