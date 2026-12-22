/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

import android.app.Dialog
import android.os.Bundle
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import me.zhanghai.android.files.R

/** The sidebar editor from Settings, for windows that have no sidebar (the phone). */
class SidebarEditDialogFragment : AppCompatDialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val builder = MaterialAlertDialogBuilder(requireContext(), theme)
        val list = RecyclerView(builder.context)
        list.layoutManager = LinearLayoutManager(builder.context)
        val editor = SidebarEditor(list, null)
        editor.attach()
        NavigationItemListLiveData.observe(this) { editor.submit(it) }
        return builder
            .setTitle(R.string.lf_sidebar_arrange_title)
            .setView(list)
            .setPositiveButton(R.string.lf_sidebar_done, null)
            .create()
    }
}
