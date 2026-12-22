/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.settings

import android.animation.AnimatorInflater
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.core.view.updatePadding
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.theme.custom.CustomThemeHelper
import me.zhanghai.android.files.theme.custom.ThemeColor
import me.zhanghai.android.files.theme.night.NightMode
import me.zhanghai.android.files.theme.night.NightModeHelper
import me.zhanghai.android.files.ui.GlassScreen
import me.zhanghai.android.files.ui.BounceOverscroll
import me.zhanghai.android.files.ui.PreferenceFragmentCompat

class SettingsPreferenceFragment : PreferenceFragmentCompat() {
    private lateinit var localePreference: LocalePreference

    override fun onCreatePreferencesFix(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.settings)
        wrapTitles(preferenceScreen)

        preferenceScreen.findPreference<Preference>(getString(R.string.pref_key_material_design_3))
            ?.isVisible = false
        localePreference = preferenceScreen.findPreference(getString(R.string.pref_key_locale))!!
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            localePreference.setApplicationLocalesPre33 = { locales ->
                val activity = requireActivity() as SettingsActivity
                activity.setApplicationLocalesPre33(locales)
            }
        }
    }

    private fun wrapTitles(group: PreferenceGroup) {
        for (index in 0 until group.preferenceCount) {
            val preference = group.getPreference(index)
            preference.isSingleLineTitle = false
            if (preference is PreferenceGroup) {
                wrapTitles(preference)
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        BounceOverscroll.attach(listView)
        // The list reaches up under the transparent app bar, where the glass buttons sample it.
        listView.clipToPadding = false
        listView.updatePadding(top = GlassScreen.actionBarSize(listView))
        // No fading edges: drawn at the padding line they cut a dark band through the rows; the
        // blur band from SettingsFragment softens the top edge instead.
        listView.isVerticalFadingEdgeEnabled = false
        listView.addOnChildAttachStateChangeListener(
            object : RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(row: View) {
                    if (row.stateListAnimator == null) {
                        row.stateListAnimator =
                            AnimatorInflater.loadStateListAnimator(row.context, R.animator.press_scale)
                    }
                }

                override fun onChildViewDetachedFromWindow(row: View) {}
            }
        )
    }

    /** Hides the settings that do not match [query]; a blank query brings everything back. */
    fun applySearch(query: String) {
        val hiddenKey = getString(R.string.pref_key_material_design_3)
        val preferences = mutableListOf<Preference>()
        fun collect(group: PreferenceGroup) {
            for (index in 0 until group.preferenceCount) {
                val preference = group.getPreference(index)
                preferences += preference
                if (preference is PreferenceGroup) {
                    collect(preference)
                }
            }
        }
        collect(preferenceScreen)
        val ids = preferences.withIndex().associate { it.value to it.index }
        val entries = preferences.map { preference ->
            val parent = preference.parent?.takeIf { it !== preferenceScreen }
            SettingsSearch.Entry(
                id = ids.getValue(preference),
                parentId = parent?.let { ids[it] },
                isGroup = preference is PreferenceGroup,
                text = "${preference.title ?: ""} ${preference.summary ?: ""}"
            )
        }
        val visible = SettingsSearch.visibleIds(query, entries)
        for (preference in preferences) {
            preference.isVisible = preference.key != hiddenKey && ids.getValue(preference) in visible
        }
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)

        val viewLifecycleOwner = viewLifecycleOwner
        // The following may end up passing the same lambda instance to the observer because it has
        // no capture, and result in an IllegalArgumentException "Cannot add the same observer with
        // different lifecycles" if activity is finished and instantly started again. To work around
        // this, always use an instance method reference.
        // https://stackoverflow.com/a/27524543
        //Settings.THEME_COLOR.observe(viewLifecycleOwner) { CustomThemeHelper.sync() }
        //Settings.MATERIAL_DESIGN_3.observe(viewLifecycleOwner) { CustomThemeHelper.sync() }
        //Settings.NIGHT_MODE.observe(viewLifecycleOwner) { NightModeHelper.sync() }
        //Settings.BLACK_NIGHT_MODE.observe(viewLifecycleOwner) { CustomThemeHelper.sync() }
        Settings.THEME_COLOR.observe(viewLifecycleOwner, this::onThemeColorChanged)
        Settings.MATERIAL_DESIGN_3.observe(viewLifecycleOwner, this::onMaterialDesign3Changed)
        Settings.NIGHT_MODE.observe(viewLifecycleOwner, this::onNightModeChanged)
        Settings.BLACK_NIGHT_MODE.observe(viewLifecycleOwner, this::onBlackNightModeChanged)
    }

    private fun onThemeColorChanged(themeColor: ThemeColor) {
        CustomThemeHelper.sync()
    }

    private fun onMaterialDesign3Changed(isMaterialDesign3: Boolean) {
        CustomThemeHelper.sync()
    }

    private fun onNightModeChanged(nightMode: NightMode) {
        NightModeHelper.sync()
    }

    private fun onBlackNightModeChanged(blackNightMode: Boolean) {
        CustomThemeHelper.sync()
    }

    override fun onResume() {
        super.onResume()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Refresh locale preference summary because we aren't notified for an external change
            // between system default and the locale that's the current system default.
            localePreference.notifyChanged()
        }
    }
}
