/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import me.zhanghai.android.files.R
import me.zhanghai.android.files.navigation.NavigationIconColors
import me.zhanghai.android.files.ui.IconTileDrawable

class SyncRow(
    val key: String,
    val title: String,
    val subtitle: String = "",
    /** 0 for a row without an icon. */
    @DrawableRes val iconRes: Int = 0,
    val subtitleLines: Int = 1,
    val onClick: ((View) -> Unit)? = null
)

/** The rows of the cards on the Sync screens. */
class SyncRows {
    /** Where the finger is on a row, for its menu to open there. */
    var touchX: Int? = null

    /** Rows are kept across refreshes, so that a press is not interrupted. */
    fun bind(container: ViewGroup, rows: List<SyncRow>) {
        val old = container.children.associateByTo(mutableMapOf()) { it.tag as String }
        rows.forEachIndexed { index, row ->
            val view = old.remove(row.key) ?: create(container, row)
            if (container.getChildAt(index) !== view) {
                container.removeView(view)
                container.addView(view, index)
            }
            view.findViewById<TextView>(R.id.locationName).text = row.title
            val subtitle = view.findViewById<TextView>(R.id.locationSubtitle)
            subtitle.isVisible = row.subtitle.isNotEmpty()
            subtitle.maxLines = row.subtitleLines
            if (subtitle.text.toString() != row.subtitle) {
                subtitle.text = row.subtitle
            }
            val onClick = row.onClick
            if (onClick != null) {
                view.setOnClickListener {
                    onClick(it)
                    touchX = null
                }
            } else {
                view.setOnClickListener(null)
                view.isClickable = false
            }
        }
        old.values.forEach { container.removeView(it) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun create(container: ViewGroup, row: SyncRow): View {
        val context = container.context
        val view =
            LayoutInflater.from(context).inflate(R.layout.home_location_item, container, false)
        view.tag = row.key
        view.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                touchX = event.x.toInt()
            }
            false
        }
        val icon = view.findViewById<ImageView>(R.id.locationIcon)
        if (row.iconRes != 0) {
            icon.setImageDrawable(
                IconTileDrawable(
                    context, AppCompatResources.getDrawable(context, row.iconRes)!!,
                    ContextCompat.getColor(context, NavigationIconColors.colorRes(row.iconRes))
                )
            )
        } else {
            icon.isVisible = false
            val text = view.findViewById<View>(R.id.locationName).parent as View
            (text.layoutParams as ViewGroup.MarginLayoutParams).marginStart = 0
        }
        return view
    }
}
