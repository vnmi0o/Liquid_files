/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.Fragment
import androidx.lifecycle.LifecycleOwner
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.LinearLayoutManager
import java8.nio.file.Path
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.NavigationFragmentBinding
import me.zhanghai.android.files.sync.SyncRequests
import me.zhanghai.android.files.ui.BounceOverscroll
import me.zhanghai.android.files.util.startActivitySafe
import me.zhanghai.android.files.util.valueCompat

class NavigationFragment : Fragment(), NavigationItem.Listener {
    private lateinit var binding: NavigationFragmentBinding

    private lateinit var adapter: NavigationListAdapter

    private var items: List<NavigationItem?> = emptyList()

    lateinit var listener: Listener

    private var editor: SidebarEditor? = null

    private val editBackCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            stopEditing()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View =
        NavigationFragmentBinding.inflate(inflater, container, false)
            .also { binding = it }
            .root

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)

        binding.recyclerView.setHasFixedSize(true)
        // TODO: Needed?
        //binding.recyclerView.setItemAnimator(new NoChangeAnimationItemAnimator())
        val context = requireContext()
        binding.recyclerView.layoutManager = LinearLayoutManager(context)
        adapter = NavigationListAdapter(this, ::toggleSection, ::startEditing)
        binding.recyclerView.adapter = adapter
        BounceOverscroll.attach(binding.recyclerView)

        val viewLifecycleOwner = viewLifecycleOwner
        NavigationItemListLiveData.observe(viewLifecycleOwner) { onNavigationItemsChanged(it) }
        listener.observeCurrentPath(viewLifecycleOwner) { onCurrentPathChanged(it) }
        // The request count is in the subtitle of a destination, which are the first rows.
        SyncRequests.count.observe(viewLifecycleOwner) {
            val destinations = destinationItems.size
            if (destinations > 0) {
                adapter.notifyItemRangeChanged(0, minOf(adapter.itemCount, destinations + 1))
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()

        editor?.detach()
        editor = null
    }

    private fun onNavigationItemsChanged(navigationItems: List<NavigationItem?>) {
        items = listOf(SidebarEditItem()) + destinationItems + navigationItems
        editor?.submit(navigationItems)
        showItems()
    }

    private fun startEditing() {
        if (editor != null) {
            return
        }
        val editor = SidebarEditor(binding.recyclerView, ::stopEditing).also { this.editor = it }
        binding.recyclerView.isEditing = true
        editor.attach()
        editor.submit(NavigationItemListLiveData.valueCompat)
        // Added now so that it comes before the callbacks of the screens beside the sidebar.
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, editBackCallback)
    }

    private fun stopEditing() {
        val editor = editor ?: return
        this.editor = null
        editor.detach()
        editBackCallback.remove()
        binding.recyclerView.isEditing = false
        binding.recyclerView.adapter = adapter
        // Reset unfolds the sections, which no live data reports.
        showItems()
    }

    private fun showItems() {
        val folded = foldedSections
        adapter.show(
            SidebarLayout.foldSections(items, { it.isHeader }, { it.sectionKey in folded }), folded
        )
    }

    private fun toggleSection(header: NavigationItem) {
        val key = header.sectionKey ?: return
        val folded = foldedSections
        foldedSections = if (key in folded) folded - key else folded + key
        showItems()
    }

    private var foldedSections: Set<String>
        get() = preferences.getStringSet(foldedSectionsKey, null)?.toSet() ?: emptySet()
        set(value) {
            preferences.edit().putStringSet(foldedSectionsKey, value).apply()
        }

    private val preferences: SharedPreferences
        get() = PreferenceManager.getDefaultSharedPreferences(requireContext())

    private val foldedSectionsKey: String
        get() = getString(R.string.pref_key_sidebar_collapsed_sections)

    private val destinationItems: List<NavigationItem>
        get() =
            if (arguments?.getBoolean(ARG_DESTINATIONS) == true) {
                listOf(
                    DestinationItem(
                        R.id.shellTabHome, R.string.shell_tab_home, R.drawable.home_icon_white_24dp
                    ),
                    DestinationItem(
                        R.id.shellTabFiles, R.string.shell_tab_files,
                        R.drawable.directory_icon_white_24dp
                    ),
                    DestinationItem(
                        R.id.shellTabRecents, R.string.shell_tab_recents,
                        R.drawable.recents_icon_white_24dp
                    ),
                    DestinationItem(
                        R.id.shellTabSync, R.string.shell_tab_sync,
                        R.drawable.sync_icon_white_24dp
                    )
                )
            } else {
                emptyList()
            }

    fun notifyDestinationChanged() {
        if (::adapter.isInitialized) {
            adapter.notifyCheckedChanged()
        }
    }

    override val selectedDestinationId: Int
        get() = listener.selectedDestinationId

    override fun selectDestination(id: Int) {
        listener.selectDestination(id)
    }

    private fun onCurrentPathChanged(path: Path) {
        adapter.notifyCheckedChanged()
    }

    override val currentPath: Path
        get() = listener.currentPath

    override fun navigateTo(path: Path) {
        listener.navigateTo(path)
    }

    override fun navigateToRoot(path: Path) {
        listener.navigateToRoot(path)
    }

    override fun launchIntent(intent: Intent) {
        startActivitySafe(intent)
    }

    override fun closeNavigationDrawer() {
        listener.closeNavigationDrawer()
    }

    interface Listener {
        val currentPath: Path
        fun navigateTo(path: Path)
        fun navigateToRoot(path: Path)
        fun navigateToDefaultRoot()
        fun observeCurrentPath(owner: LifecycleOwner, observer: (Path) -> Unit)
        fun closeNavigationDrawer()
        val selectedDestinationId: Int
        fun selectDestination(id: Int)
    }

    companion object {
        const val ARG_DESTINATIONS = "destinations"
    }
}
