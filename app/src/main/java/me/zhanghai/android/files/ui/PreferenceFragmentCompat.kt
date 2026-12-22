/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import androidx.appcompat.widget.PopupMenu
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceGroupAdapter
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R
import com.takisoft.preferencex.PreferenceFragmentCompat as TakisoftPreferenceFragmentCompat

abstract class PreferenceFragmentCompat : TakisoftPreferenceFragmentCompat() {
    // @see https://github.com/Gericop/Android-Support-Preference-V7-Fix/issues/201
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        if (preferenceScreen == null) {
            val preferenceScreen = preferenceManager.createPreferenceScreen(requireContext())
            setPreferenceScreen(preferenceScreen)
        }

        super.onViewCreated(view, savedInstanceState)

        listView.setBackgroundResource(R.color.ios_background_grouped)
        listView.addItemDecoration(GroupedCardDecoration(requireContext()))
        listView.addOnLayoutChangeListener { list, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (oldRight != oldLeft && right - left != oldRight - oldLeft) {
                // The column's margins depend on the width, and the list caches them per row.
                list.post { (list as RecyclerView).invalidateItemDecorations() }
            }
        }
    }

    override fun onDisplayPreferenceDialog(preference: Preference) {
        if (parentFragmentManager.findFragmentByTag(DIALOG_FRAGMENT_TAG) == null
            && preference is ListPreference) {
            if (!showChoiceMenu(preference)) {
                displayPreferenceDialog(
                    MaterialListPreferenceDialogFragmentCompat(), preference.key
                )
            }
        } else {
            super.onDisplayPreferenceDialog(preference)
        }
    }

    /** Short lists of choices open as the glass menu; long ones need the dialog's room. */
    @SuppressLint("RestrictedApi")
    private fun showChoiceMenu(preference: ListPreference): Boolean {
        val entries = preference.entries ?: return false
        val values = preference.entryValues ?: return false
        if (entries.size !in 1..MAX_MENU_CHOICES || entries.size != values.size) {
            return false
        }
        val position = (listView.adapter as? PreferenceGroupAdapter)
            ?.getPreferenceAdapterPosition(preference) ?: return false
        val row = listView.findViewHolderForAdapterPosition(position)?.itemView ?: return false
        val anchor = row.findViewById<View>(R.id.preference_choice_icon) ?: row
        val menu = PopupMenu(anchor.context, anchor).menu
        entries.forEachIndexed { index, entry -> menu.add(CHOICE_GROUP, index + 1, index, entry) }
        menu.setGroupCheckable(CHOICE_GROUP, true, true)
        menu.findItem(preference.findIndexOfValue(preference.value) + 1)?.isChecked = true
        GlassMenu.show(anchor, menu) { item ->
            val value = values[item.itemId - 1].toString()
            if (value != preference.value && preference.callChangeListener(value)) {
                preference.value = value
            }
        }
        return true
    }

    companion object {
        private const val MAX_MENU_CHOICES = 8
        private const val CHOICE_GROUP = 1

        // @see PreferenceFragmentCompat.DIALOG_FRAGMENT_TAG
        private const val DIALOG_FRAGMENT_TAG = "androidx.preference.PreferenceFragment.DIALOG"
    }
}
