/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.settings

import android.animation.AnimatorInflater
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.annotation.ColorRes
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import me.zhanghai.android.files.R
import me.zhanghai.android.files.about.AboutActivity
import me.zhanghai.android.files.adaptive.GlassStyle
import me.zhanghai.android.files.compat.getColorCompat
import me.zhanghai.android.files.filelist.FileKeys
import me.zhanghai.android.files.navigation.SidebarEditDialogFragment
import me.zhanghai.android.files.openwith.DefaultAppPreference
import me.zhanghai.android.files.theme.custom.CustomThemeHelper
import me.zhanghai.android.files.theme.custom.ThemeColor
import me.zhanghai.android.files.theme.custom.ThemeColorPreference
import me.zhanghai.android.files.theme.night.NightMode
import me.zhanghai.android.files.theme.night.NightModeHelper
import me.zhanghai.android.files.trash.TrashActivity
import me.zhanghai.android.files.ui.BounceOverscroll
import me.zhanghai.android.files.ui.IconTileDrawable
import me.zhanghai.android.files.ui.PreferenceFragmentCompat
import me.zhanghai.android.files.util.createIntent

class SettingsPreferenceFragment : PreferenceFragmentCompat() {
    private lateinit var localePreference: LocalePreference

    // Hidden on this device or Android version; a search must never bring these back.
    private val unavailable = mutableSetOf<Preference>()

    private val glassEnabled by lazy { GlassStyle.isEnabled }

    override fun onCreatePreferencesFix(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.settings)
        styleRows(preferenceScreen)

        preferenceScreen.findPreference<Preference>(getString(R.string.pref_key_material_design_3))
            ?.isVisible = false
        preferenceScreen.findPreference<Preference>(getString(R.string.pref_key_trash_open))
            ?.intent = TrashActivity::class.createIntent()
        preferenceScreen.findPreference<Preference>(getString(R.string.pref_key_about))
            ?.intent = AboutActivity::class.createIntent()
        preferenceScreen.findPreference<Preference>(getString(R.string.pref_key_sidebar_arrange))
            ?.setOnPreferenceClickListener {
                SidebarEditDialogFragment().show(childFragmentManager, null)
                true
            }
        preferenceScreen
            .findPreference<Preference>(getString(R.string.pref_key_keyboard_shortcuts))
            ?.setOnPreferenceClickListener {
                showKeyboardShortcuts()
                true
            }
        localePreference = preferenceScreen.findPreference(getString(R.string.pref_key_locale))!!
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            localePreference.setApplicationLocalesPre33 = { locales ->
                val activity = requireActivity() as SettingsActivity
                activity.setApplicationLocalesPre33(locales)
            }
        }
        rememberUnavailable(preferenceScreen)
    }

    private fun showKeyboardShortcuts() {
        val context = requireContext()
        val text = FileKeys.helpGroup(context).items.joinToString("\n") {
            "${FileKeys.describe(it)}  \u2014  ${it.label}"
        }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.lf_key_shortcuts_title)
            .setMessage(text)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun styleRows(group: PreferenceGroup) {
        val context = requireContext()
        for (index in 0 until group.preferenceCount) {
            val preference = group.getPreference(index)
            preference.isSingleLineTitle = false
            if (preference is PreferenceGroup) {
                styleRows(preference)
                continue
            }
            preference.icon?.let {
                preference.icon =
                    IconTileDrawable(context, it, context.getColorCompat(iconColorRes(preference)))
            }
            if (preference.widgetLayoutResource == 0) {
                preference.widgetLayoutResource =
                    if (preference is ListPreference && preference.intent == null) {
                        R.layout.preference_widget_choice
                    } else {
                        R.layout.preference_widget_chevron
                    }
            }
        }
    }

    @ColorRes
    private fun iconColorRes(preference: Preference): Int =
        when (preference) {
            is LocalePreference -> R.color.tile_blue
            is ThemeColorPreference -> R.color.tile_pink
            is DefaultDirectoryPreference -> R.color.tile_blue
            is StoragesPreference -> R.color.tile_indigo
            is StandardDirectoriesPreference -> R.color.tile_teal
            is BookmarkDirectoriesPreference -> R.color.tile_red
            is CharsetPreference -> R.color.tile_teal
            is DefaultAppPreference -> R.color.tile_purple
            else -> when (preference.key) {
                getString(R.string.pref_key_night_mode) -> R.color.tile_indigo
                getString(R.string.pref_key_liquid_glass) -> R.color.tile_blue
                getString(R.string.pref_key_sidebar_arrange) -> R.color.tile_teal
                getString(R.string.pref_key_trash) -> R.color.tile_red
                getString(R.string.pref_key_file_list_animation) -> R.color.tile_green
                getString(R.string.pref_key_file_name_ellipsize) -> R.color.tile_orange
                getString(R.string.pref_key_read_remote_files_for_thumbnail) -> R.color.tile_purple
                getString(R.string.pref_key_show_pdf_thumbnail_pre_28) -> R.color.tile_red
                getString(R.string.pref_key_open_apk_default_action) -> R.color.tile_green
                else -> R.color.tile_grey
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        BounceOverscroll.attach(listView)
        // The list reaches up under the app bar and the status bar; GlassScreen pads its top.
        listView.clipToPadding = false
        // No fading edges: drawn at the padding line they cut a dark band through the rows; the
        // blur band from GlassScreen softens the top edge instead.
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
        val preferences = mutableListOf<Preference>()
        fun collect(group: PreferenceGroup) {
            for (index in 0 until group.preferenceCount) {
                val preference = group.getPreference(index)
                if (preference in unavailable) {
                    continue
                }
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
            preference.isVisible = ids.getValue(preference) in visible
        }
    }

    private fun rememberUnavailable(group: PreferenceGroup) {
        for (index in 0 until group.preferenceCount) {
            val preference = group.getPreference(index)
            if (!preference.isVisible) {
                unavailable += preference
            } else if (preference is PreferenceGroup) {
                rememberUnavailable(preference)
            }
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
        GlassStyle.setting.observe(viewLifecycleOwner, this::onLiquidGlassChanged)
    }

    private fun onLiquidGlassChanged(isLiquidGlass: Boolean) {
        if (GlassStyle.isEnabled != glassEnabled) {
            (requireActivity() as SettingsActivity).onGlassChanged()
        }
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

    override fun onResume() {
        super.onResume()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Refresh locale preference summary because we aren't notified for an external change
            // between system default and the locale that's the current system default.
            localePreference.notifyChanged()
        }
    }
}
