/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.view.inspector.WindowInspector
import me.zhanghai.android.files.R

/**
 * Makes a popup menu grow out of its anchor and shrink back into it. Call right after `show()`.
 * Below API 29 the popup keeps the theme's fixed top-end animation.
 */
object AnchoredPopupMotion {
    private const val ENTER_DURATION = 220L
    private const val START_SCALE = 0.4f

    // Indexed by [top, bottom][left, centre, right].
    private val STYLES = arrayOf(
        intArrayOf(
            R.style.Animation_IosPopup_Anchored_TopLeft,
            R.style.Animation_IosPopup_Anchored_TopCenter,
            R.style.Animation_IosPopup_Anchored_TopRight
        ),
        intArrayOf(
            R.style.Animation_IosPopup_Anchored_BottomLeft,
            R.style.Animation_IosPopup_Anchored_BottomCenter,
            R.style.Animation_IosPopup_Anchored_BottomRight
        )
    )

    fun animate(anchor: View) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return
        }
        // The popup window was just added, so it is the last sub-window in the list.
        val root = WindowInspector.getGlobalWindowViews().lastOrNull {
            val params = it.layoutParams as? WindowManager.LayoutParams
            params != null && params.type >= WindowManager.LayoutParams.FIRST_SUB_WINDOW &&
                params.type <= WindowManager.LayoutParams.LAST_SUB_WINDOW
        } as? ViewGroup ?: return
        val content = root.getChildAt(0) ?: return
        // Replace the theme's enter animation before the first frame.
        setWindowAnimations(root, R.style.Animation_IosPopup_Anchored_TopRight)
        root.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                root.viewTreeObserver.removeOnPreDrawListener(this)
                grow(anchor, root, content)
                return true
            }
        })
    }

    private fun grow(anchor: View, root: View, content: View) {
        val anchorLocation = IntArray(2).also { anchor.getLocationOnScreen(it) }
        val location = IntArray(2).also { content.getLocationOnScreen(it) }
        val isRtl = anchor.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val pivotX = PopupPivot.pivot(
            anchorLocation[0], anchor.width, location[0], content.width,
            if (isRtl) content.width.toFloat() else 0f
        )
        val pivotY = PopupPivot.pivot(
            anchorLocation[1], anchor.height, location[1], content.height, 0f
        )
        val row = if (pivotY > content.height / 2f) 1 else 0
        setWindowAnimations(root, STYLES[row][PopupPivot.third(pivotX, content.width)])
        content.pivotX = pivotX
        content.pivotY = pivotY
        content.scaleX = START_SCALE
        content.scaleY = START_SCALE
        content.alpha = 0f
        content.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setInterpolator(OvershootInterpolator(0.8f))
            .setDuration(ENTER_DURATION)
    }

    private fun setWindowAnimations(root: View, style: Int) {
        val params = root.layoutParams as WindowManager.LayoutParams
        params.windowAnimations = style
        try {
            root.context.getSystemService(WindowManager::class.java).updateViewLayout(root, params)
        } catch (e: IllegalArgumentException) {
            e.printStackTrace()
        }
    }
}
