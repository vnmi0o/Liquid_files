/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.content.Context
import android.content.pm.ApplicationInfo
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DimenRes
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import me.zhanghai.android.files.R
import me.zhanghai.android.files.coil.AppIconFetcher
import me.zhanghai.android.files.file.asFileSize
import me.zhanghai.android.files.util.getDimensionPixelSize
import java.io.Closeable

sealed class AppsRow {
    /** The card asking for usage access. */
    object Access : AppsRow()

    class App(val item: AppItem, val showDetail: Boolean) : AppsRow()
}

class AppsAdapter(
    context: Context,
    private val onOpen: (String) -> Unit,
    private val onAllowAccess: () -> Unit,
    private val onOwnAppInfo: () -> Unit
) : ListAdapter<AppsRow, AppsAdapter.ViewHolder>(DIFF) {
    // The app's own icon loader is sized for small list icons, which would be blurry here.
    private val listIcons = LargeAppIconFactory(context.applicationContext, R.dimen.large_icon_size)
    private val gridIcons =
        LargeAppIconFactory(context.applicationContext, R.dimen.lf_app_grid_icon_size)

    var isGrid = false
        set(value) {
            if (field != value) {
                field = value
                // Every row changes its layout, which the diff of the rows cannot see.
                notifyDataSetChanged()
            }
        }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view)

    override fun getItemViewType(position: Int): Int =
        when (getItem(position)) {
            AppsRow.Access -> R.layout.lf_apps_access_item
            is AppsRow.App -> if (isGrid) R.layout.lf_app_grid_item else R.layout.lf_app_item
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(LayoutInflater.from(parent.context).inflate(viewType, parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            AppsRow.Access -> {
                holder.itemView.findViewById<View>(R.id.lfAppsAllow)
                    .setOnClickListener { onAllowAccess() }
                holder.itemView.findViewById<View>(R.id.lfAppsOwnInfo)
                    .setOnClickListener { onOwnAppInfo() }
            }
            is AppsRow.App -> if (isGrid) {
                bindCell(holder.itemView, row)
            } else {
                bindApp(holder.itemView, row)
            }
        }
    }

    private fun bindCell(view: View, row: AppsRow.App) {
        val context = view.context
        val entry = row.item.entry
        loadIcon(view, row.item.info, gridIcons, "grid")
        view.findViewById<TextView>(R.id.lfAppName).text = entry.label
        view.findViewById<TextView>(R.id.lfAppSize).text =
            entry.sizeBytes.asFileSize().formatHumanReadable(context)
        view.setOnClickListener { onOpen(entry.packageName) }
    }

    private fun loadIcon(
        view: View,
        info: ApplicationInfo,
        factory: LargeAppIconFactory,
        size: String
    ) {
        view.findViewById<ImageView>(R.id.lfAppIcon).load(info) {
            fetcherFactory(factory)
            memoryCacheKey("lf_app_icon:$size:${info.packageName}:${info.sourceDir}")
        }
    }

    private fun bindApp(view: View, row: AppsRow.App) {
        val context = view.context
        val info = row.item.info
        val entry = row.item.entry
        loadIcon(view, info, listIcons, "list")
        view.findViewById<TextView>(R.id.recentName).text = entry.label
        view.findViewById<TextView>(R.id.lfAppDetail).apply {
            isVisible = row.showDetail
            val usage = entry.usage
            text = if (usage != null) {
                context.getString(
                    R.string.lf_apps_detail,
                    usage.appBytes.asFileSize().formatHumanReadable(context),
                    usage.dataWithoutCacheBytes.asFileSize().formatHumanReadable(context),
                    usage.cacheBytes.asFileSize().formatHumanReadable(context)
                )
            } else {
                context.getString(R.string.lf_apps_apk_only)
            }
        }
        view.findViewById<TextView>(R.id.lfAppSize).text =
            entry.sizeBytes.asFileSize().formatHumanReadable(context)
        view.setOnClickListener { onOpen(entry.packageName) }
    }

    private class LargeAppIconFactory(context: Context, @DimenRes sizeRes: Int) :
        AppIconFetcher.Factory<ApplicationInfo>(context.getDimensionPixelSize(sizeRes), context) {
        override fun getApplicationInfo(data: ApplicationInfo): Pair<ApplicationInfo, Closeable?> =
            data to null
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<AppsRow>() {
            override fun areItemsTheSame(oldItem: AppsRow, newItem: AppsRow): Boolean =
                if (oldItem is AppsRow.App && newItem is AppsRow.App) {
                    oldItem.item.entry.packageName == newItem.item.entry.packageName
                } else {
                    oldItem === newItem
                }

            override fun areContentsTheSame(oldItem: AppsRow, newItem: AppsRow): Boolean =
                if (oldItem is AppsRow.App && newItem is AppsRow.App) {
                    oldItem.item.entry == newItem.item.entry &&
                        oldItem.showDetail == newItem.showDetail
                } else {
                    oldItem === newItem
                }
        }
    }
}
