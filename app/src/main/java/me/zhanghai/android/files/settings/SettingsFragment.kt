/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.core.content.ContextCompat
import androidx.core.view.updatePaddingRelative
import androidx.fragment.app.Fragment
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.ScrollEdgeBlur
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setHasOptionsMenu(true)
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.settings, menu)
        val searchView = menu.findItem(R.id.action_search).actionView as SearchView
        searchView.queryHint = getString(R.string.settings_search_hint)
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String): Boolean = true

            override fun onQueryTextChange(newText: String): Boolean {
                (childFragmentManager.findFragmentById(R.id.preferenceFragment)
                    as? SettingsPreferenceFragment)?.applySearch(newText)
                return true
            }
        })
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)

        val activity = requireActivity() as AppCompatActivity
        activity.setSupportActionBar(binding.toolbar)
        activity.supportActionBar!!.setDisplayHomeAsUpEnabled(true)
        // The large title replaces the toolbar's own title.
        activity.supportActionBar!!.setDisplayShowTitleEnabled(false)
        LargeTitleHeader(
            binding.appBarLayout, binding.toolbarFrame, binding.titleBlock, binding.largeTitle,
            binding.largeSubtitle, binding.breadcrumbPlaceholder
        ).setTitle(getString(R.string.settings_title))
        GlassScreen.attach(
            binding.toolbar, binding.appBarLayout, binding.settingsContent,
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
        // The same progressive blur as the Files screen where rows pass under the buttons.
        val list = (childFragmentManager.findFragmentById(R.id.preferenceFragment)
            as? SettingsPreferenceFragment)?.listView ?: return
        val band = ScrollEdgeBlur.attachTop(binding.settingsContent, list)
        list.post { band.refreshFromRootInsets() }
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> band.refreshFromRootInsets() }
    }

    private fun alignTitle(width: Int) {
        val title = binding.largeTitle
        val inset = GroupedCardDecoration.columnInset(width, title.resources.displayMetrics.density)
        if (title.paddingStart != inset) {
            title.updatePaddingRelative(start = inset, end = inset)
        }
    }
}
