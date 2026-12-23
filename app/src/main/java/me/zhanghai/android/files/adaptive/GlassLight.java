/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive;

import android.view.View;

import androidx.annotation.NonNull;

import com.example.liquidglass.LightSourceController;

/**
 * The highlight on the glass follows the device's tilt, and every small change rebuilds the shader
 * of each piece of glass: up to 50 times a second in the hand, never on a table. Holding it still
 * keeps the highlight where it is while something moves. In Java because the class is internal to
 * the library's Kotlin code.
 */
final class GlassLight {
    private static final boolean IS_FREE = DebugFlags.INSTANCE.on("freelight");

    private GlassLight() {}

    static void hold(@NonNull View glass) {
        if (IS_FREE) {
            return;
        }
        LightSourceController.INSTANCE.unregister(glass);
    }
}
