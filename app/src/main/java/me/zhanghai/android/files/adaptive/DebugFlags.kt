/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import me.zhanghai.android.files.BuildConfig

/** Debug builds only: `adb shell setprop debug.lf.<name> 1` switches a feature off to measure it. */
object DebugFlags {
    fun on(name: String): Boolean =
        BuildConfig.DEBUG && try {
            val properties = Class.forName("android.os.SystemProperties")
            properties.getMethod("get", String::class.java, String::class.java)
                .invoke(null, "debug.lf.$name", "") == "1"
        } catch (ignored: Throwable) {
            false
        }
}
