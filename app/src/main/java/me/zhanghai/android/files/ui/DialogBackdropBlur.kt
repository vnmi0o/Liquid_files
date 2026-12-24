/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.app.Dialog
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import me.zhanghai.android.files.adaptive.GlassStyle

/**
 * The dialog themes ask the system for a blur behind their window, which not every device's
 * compositor provides (seen on the Galaxy tablet). There the activity blurs its own content while
 * such a dialog is shown.
 */
@RequiresApi(Build.VERSION_CODES.S)
class DialogBackdropBlur(
    private val activity: FragmentActivity
) : FragmentManager.FragmentLifecycleCallbacks() {
    private val dialogs = mutableSetOf<Any>()

    override fun onFragmentStarted(fm: FragmentManager, f: Fragment) {
        add(f, (f as? DialogFragment)?.dialog?.window)
    }

    override fun onFragmentStopped(fm: FragmentManager, f: Fragment) {
        remove(f)
    }

    /** For a shown dialog that no fragment holds. Takes its dismiss listener. */
    fun blurFor(dialog: Dialog) {
        add(dialog, dialog.window)
        dialog.setOnDismissListener { remove(dialog) }
    }

    private fun add(owner: Any, window: Window?) {
        window ?: return
        val wantsBlur =
            window.attributes.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND != 0
        if (wantsBlur && needsOwnBlur()) {
            dialogs += owner
            update()
        }
    }

    private fun remove(owner: Any) {
        if (dialogs.remove(owner)) {
            update()
        }
    }

    private fun needsOwnBlur(): Boolean =
        !activity.windowManager.isCrossWindowBlurEnabled
            && !activity.getSystemService(PowerManager::class.java).isPowerSaveMode
            && !GlassStyle.isSolid(activity)

    private fun update() {
        val content = activity.findViewById<View>(android.R.id.content) ?: return
        content.setRenderEffect(
            if (dialogs.isEmpty()) {
                null
            } else {
                val radius = RADIUS_DP * activity.resources.displayMetrics.density
                RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
            }
        )
    }

    private companion object {
        const val RADIUS_DP = 20f
    }
}
