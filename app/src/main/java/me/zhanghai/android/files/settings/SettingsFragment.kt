/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isInvisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePaddingRelative
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.SettingsFragmentBinding
import me.zhanghai.android.files.ui.GlassScreen
import me.zhanghai.android.files.ui.GroupedCardDecoration
import me.zhanghai.android.files.ui.LargeTitleHeader

class SettingsFragment : Fragment() {
    private lateinit var binding: SettingsFragmentBinding

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View =
        SettingsFragmentBinding.inflate(inflater, container, false)
            .also { binding = it }
            .root

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)

        val activity = requireActivity() as AppCompatActivity
        activity.setSupportActionBar(binding.toolbar)
        activity.supportActionBar!!.setDisplayHomeAsUpEnabled(true)
        // The large title replaces the toolbar's own title.
        activity.supportActionBar!!.setDisplayShowTitleEnabled(false)
        LargeTitleHeader(
            binding.appBarLayout, binding.toolbarFrame, binding.titleBlock, binding.largeTitle,
            binding.largeSubtitle, binding.searchField
        ).setTitle(getString(R.string.settings_title))
        val preferenceFragment = childFragmentManager.findFragmentById(R.id.preferenceFragment)
            as SettingsPreferenceFragment
        setUpSearch(preferenceFragment)
        GlassScreen.attach(
            binding.toolbar, binding.appBarLayout, binding.settingsContent,
            preferenceFragment.listView,
            ContextCompat.getColor(activity, R.color.ios_background_grouped)
        )
        // The title starts where the cards do, also when they are a centred column.
        val density = resources.displayMetrics.density
        alignTitle((resources.configuration.screenWidthDp * density).toInt())
        binding.root.addOnLayoutChangeListener { view, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) {
                view.post { alignTitle(right - left) }
            }
        }
    }

    private fun setUpSearch(preferenceFragment: SettingsPreferenceFragment) {
        // Also runs when the text is restored after a rotation or a theme change.
        binding.searchEdit.doAfterTextChanged {
            val query = it?.toString().orEmpty()
            binding.searchClearButton.isInvisible = query.isEmpty()
            preferenceFragment.applySearch(query)
        }
        binding.searchEdit.setOnEditorActionListener { view, _, _ ->
            view.context.getSystemService(InputMethodManager::class.java)
                .hideSoftInputFromWindow(view.windowToken, 0)
            view.clearFocus()
            true
        }
        binding.searchClearButton.setOnClickListener { binding.searchEdit.text.clear() }
    }

    private fun alignTitle(width: Int) {
        val title = binding.largeTitle
        val inset = GroupedCardDecoration.columnInset(width, title.resources.displayMetrics.density)
        if (title.paddingStart != inset) {
            title.updatePaddingRelative(start = inset, end = inset)
            binding.searchField.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                marginStart = inset
                marginEnd = inset
            }
        }
    }
}
