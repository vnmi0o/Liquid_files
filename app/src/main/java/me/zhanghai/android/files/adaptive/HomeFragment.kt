/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import me.zhanghai.android.files.R
import me.zhanghai.android.files.navigation.NavigationFragment

/**
 * Placeholder for the Home dashboard. For now it only hosts the locations list that the old
 * navigation drawer showed.
 */
class HomeFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.home_fragment, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (savedInstanceState == null) {
            childFragmentManager.commit {
                add(R.id.homeNavigationContainer, NavigationFragment())
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onAttachFragment(childFragment: Fragment) {
        super.onAttachFragment(childFragment)

        if (childFragment is NavigationFragment) {
            childFragment.listener = requireActivity() as NavigationFragment.Listener
        }
    }
}
