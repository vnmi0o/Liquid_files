/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.os.Bundle
import android.view.View
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.view.updatePaddingRelative
import androidx.fragment.app.commit
import com.google.android.material.appbar.AppBarLayout
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.ui.CoordinatorScrollingFrameLayout
import me.zhanghai.android.files.ui.GlassScreen
import me.zhanghai.android.files.ui.GroupedCardDecoration
import me.zhanghai.android.files.ui.LargeTitleHeader
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.putArgs

/** The settings of a synced folder, of another device or of Syncthing itself. */
class SyncSettingsActivity : AppActivity() {
    private val args by args<Args>()

    private lateinit var toolbar: Toolbar
    private lateinit var appBar: AppBarLayout
    private lateinit var content: CoordinatorScrollingFrameLayout
    private lateinit var header: LargeTitleHeader

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (SyncStore(this).load() == null) {
            finish()
            return
        }
        setContentView(R.layout.sync_settings_activity)
        toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        appBar = findViewById(R.id.appBarLayout)
        content = findViewById(R.id.syncSettingsContent)
        header = LargeTitleHeader(
            appBar, findViewById(R.id.toolbarFrame), findViewById(R.id.titleBlock),
            findViewById(R.id.largeTitle), findViewById(R.id.largeSubtitle),
            findViewById(R.id.breadcrumbPlaceholder)
        )
        setTitles(args.title, null)
        alignTitle(resources.displayMetrics.widthPixels)
        findViewById<View>(R.id.syncSettingsScreen)
            .addOnLayoutChangeListener { view, left, _, right, _, oldLeft, _, oldRight, _ ->
                if (right - left != oldRight - oldLeft) {
                    view.post { alignTitle(right - left) }
                }
            }
        if (savedInstanceState == null) {
            val fragment = args.page?.createFragment()
                ?: SyncSettingsFragment().putArgs(SyncSettingsFragment.Args(args.target))
            supportFragmentManager.commit { add(R.id.syncSettingsContent, fragment) }
        }
    }

    /** The title starts where the cards do, also when they are a centred column. */
    private fun alignTitle(width: Int) {
        val inset = GroupedCardDecoration.columnInset(width, resources.displayMetrics.density)
        findViewById<View>(R.id.largeTitle).updatePaddingRelative(start = inset, end = inset)
        findViewById<View>(R.id.largeSubtitle).updatePaddingRelative(start = inset, end = inset)
    }

    /** Called once by the fragment, when its [list] is there. */
    fun attachList(list: View) {
        GlassScreen.attach(
            toolbar, appBar, content, list,
            ContextCompat.getColor(this, R.color.ios_background_grouped)
        )
    }

    fun setTitles(title: String, subtitle: String?) {
        header.setTitle(title)
        header.setSubtitle(subtitle)
        setTitle(title)
    }

    fun setSubtitle(subtitle: String?) {
        header.setSubtitle(subtitle)
    }

    @Parcelize
    class Args(
        val target: SyncSettingsTarget,
        val title: String,
        /** Set for a screen that shows something instead of changing settings. */
        val page: SyncPage? = null
    ) : ParcelableArgs
}
