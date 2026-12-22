/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.annotation.SuppressLint
import android.view.View
import androidx.appcompat.view.menu.ActionMenuItemView
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.Toolbar
import me.zhanghai.android.files.R

/**
 * Opens a toolbar's overflow menu and its action buttons' submenus as a [GlassMenu] instead of
 * appcompat's popups. Clicks go through the toolbar's own menu, so the existing handlers and
 * checked states keep working.
 */
object GlassToolbarMenu {
    fun install(toolbar: Toolbar) {
        if (toolbar.getTag(R.id.glass_toolbar_menu_installed) != null) {
            return
        }
        toolbar.setTag(R.id.glass_toolbar_menu_installed, true)
        // The action buttons are re-created whenever the menu changes, which lays the toolbar out.
        toolbar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> hook(toolbar) }
        toolbar.post { hook(toolbar) }
    }

    @SuppressLint("RestrictedApi", "ClickableViewAccessibility")
    private fun hook(toolbar: Toolbar) {
        for (i in 0 until toolbar.childCount) {
            val menuView = toolbar.getChildAt(i) as? ActionMenuView ?: continue
            for (j in 0 until menuView.childCount) {
                val child = menuView.getChildAt(j)
                val isOverflow =
                    (child.layoutParams as? ActionMenuView.LayoutParams)?.isOverflowButton == true
                when {
                    isOverflow -> hookOnce(child) {
                        // OverflowMenuButton opens its popup only when no click listener handled
                        // the click; its touch listener would still open it on press and drag.
                        GlassMenu.enablePressAndSlide(child)
                        child.setOnClickListener { button ->
                            GlassMenu.show(button, toolbar.menu) {
                                toolbar.menu.performIdentifierAction(it.itemId, 0)
                            }
                        }
                    }
                    child is ActionMenuItemView && child.itemData?.hasSubMenu() == true -> {
                        // Its press-and-drag forwarding opens appcompat's popup through the
                        // invoker, which the presenter sets again on every menu update.
                        child.setItemInvoker(null)
                        hookOnce(child) {
                            GlassMenu.enablePressAndSlide(child) {
                                child.itemData?.hasSubMenu() == true
                            }
                            child.setOnClickListener { button ->
                                val itemView = button as ActionMenuItemView
                                val subMenu = itemView.itemData?.subMenu
                                if (subMenu == null) {
                                    // The view was reused for a plain item: its own handling.
                                    itemView.onClick(itemView)
                                    return@setOnClickListener
                                }
                                GlassMenu.show(button, subMenu) {
                                    toolbar.menu.performIdentifierAction(it.itemId, 0)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** Item views are reused for other items, so remember which item a view was hooked for. */
    @SuppressLint("RestrictedApi")
    private fun hookOnce(view: View, block: () -> Unit) {
        val key = (view as? ActionMenuItemView)?.itemData ?: OVERFLOW
        if (view.getTag(R.id.glass_toolbar_menu_installed) === key) {
            return
        }
        view.setTag(R.id.glass_toolbar_menu_installed, key)
        block()
    }

    private val OVERFLOW = Any()
}
