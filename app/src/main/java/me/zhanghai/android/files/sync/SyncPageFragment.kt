/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.os.Bundle
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.view.updatePaddingRelative
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.ui.BounceScrollView
import me.zhanghai.android.files.ui.GlassMenu
import me.zhanghai.android.files.ui.GroupedCardDecoration
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.createIntent
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.showToast
import me.zhanghai.android.files.util.startActivitySafe
import org.json.JSONException

/** A screen about a folder, a device or Syncthing itself, as opposed to its settings. */
@Parcelize
data class SyncPage(val kind: Kind, val id: String = "") : Parcelable {
    enum class Kind { FOLDER, DEVICE, ACTIVITY, LOG, ABOUT, VERSIONS }

    fun createFragment(): Fragment {
        val fragment = when (kind) {
            Kind.FOLDER -> SyncFolderPageFragment()
            Kind.DEVICE -> SyncDevicePageFragment()
            Kind.ACTIVITY -> SyncActivityPageFragment()
            Kind.LOG -> SyncLogPageFragment()
            Kind.ABOUT -> SyncAboutPageFragment()
            Kind.VERSIONS -> SyncVersionsPageFragment()
        }
        return fragment.putArgs(SyncPageFragment.Args(this))
    }
}

/** Cards of rows that are read again as Syncthing reports changes, while the screen is shown. */
abstract class SyncPageFragment : Fragment() {
    private val args by args<Args>()

    protected val page: SyncPage
        get() = args.page

    protected lateinit var client: SyncClient
    protected val rows = SyncRows()

    private lateinit var container: LinearLayout
    private lateinit var message: TextView
    private val cards = mutableMapOf<String, Pair<TextView?, LinearLayout>>()
    private var dialog: AlertDialog? = null

    protected val activityOfPage: SyncSettingsActivity
        get() = requireActivity() as SyncSettingsActivity

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // The activity finishes itself if there is no connection to use.
        client = SyncClient(SyncStore(requireContext()).load()!!)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        parent: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = inflater.context
        cards.clear()
        val scroller = BounceScrollView(context).apply {
            clipToPadding = false
            isNestedScrollingEnabled = true
            isVerticalScrollBarEnabled = false
        }
        container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipToPadding = false
        }
        message = TextView(context).apply {
            setTextColor(context.getColor(R.color.ios_label_secondary))
            textSize = 14f
            isVisible = false
            updatePadding(top = dp(12))
        }
        container.addView(message)
        scroller.addView(container)
        scroller.addOnLayoutChangeListener { view, left, _, right, _, _, _, _, _ ->
            val inset = GroupedCardDecoration.columnInset(
                right - left, view.resources.displayMetrics.density
            )
            if (container.paddingStart != inset) {
                view.post { container.updatePaddingRelative(start = inset, end = inset) }
            }
        }
        container.updatePadding(bottom = dp(32))
        return scroller
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        activityOfPage.attachList(view)
        createCards()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) { follow() }
        }
    }

    override fun onDestroyView() {
        dialog?.dismiss()
        dialog = null
        super.onDestroyView()
    }

    /** Adds the cards, in the order they are shown in. */
    protected abstract fun createCards()

    /** Reads what the screen shows and binds it. Called again after each change. */
    protected abstract suspend fun refresh()

    /** Until cancelled. Waits for Syncthing to report something, then reads again. */
    protected open suspend fun follow() {
        var since = 0L
        while (true) {
            try {
                since = read { events(0, 0, 1) }.lastOrNull()?.id ?: 0L
                load()
                while (true) {
                    val last = since
                    val events = waiting { events(last, POLL_SECONDS) }
                    if (events.isNotEmpty()) {
                        since = events.last().id
                        load()
                        delay(BATCH_MILLIS)
                    }
                }
            } catch (e: Exception) {
                showMessage(describe(e))
                delay(RETRY_MILLIS)
            }
        }
    }

    protected suspend fun load() {
        refresh()
        showMessage(null)
    }

    protected fun reload() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                load()
            } catch (e: Exception) {
                showMessage(describe(e))
            }
        }
    }

    protected suspend fun <T> read(action: SyncClient.() -> T): T =
        withContext(Dispatchers.IO) { client.action() }

    /** For long polls: leaving the screen does not wait for the answer. */
    protected suspend fun <T> waiting(action: SyncClient.() -> T): T =
        pollScope.async { client.action() }.await()

    /** Does what was asked for, says if it failed and reads again. */
    protected fun perform(action: SyncClient.() -> Unit, onDone: () -> Unit = {}) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                read(action)
                onDone()
                load()
            } catch (e: Exception) {
                showToast(describe(e))
            }
        }
    }

    protected fun describe(e: Exception): String =
        when (e) {
            is SyncException -> when (e.kind) {
                SyncException.Kind.UNREACHABLE -> getString(R.string.sync_unreachable)
                SyncException.Kind.BAD_KEY -> getString(R.string.sync_bad_key)
                SyncException.Kind.CERTIFICATE -> getString(R.string.sync_certificate_changed)
                SyncException.Kind.FAILED -> getString(R.string.sync_failed, e.message.orEmpty())
            }
            is JSONException, is java.io.IOException, is SecurityException ->
                getString(R.string.sync_failed, e.message.orEmpty())
            else -> throw e
        }

    private fun showMessage(text: String?) {
        if (view == null) {
            return
        }
        message.text = text
        message.isVisible = text != null
    }

    protected fun addCard(key: String, @StringRes labelRes: Int = 0): LinearLayout {
        val context = container.context
        val label = if (labelRes != 0) {
            TextView(context, null, 0, R.style.HomeSectionLabel).apply {
                setText(labelRes)
                isAccessibilityHeading(this)
                container.addView(
                    this, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = dp(LABEL_TOP)
                        bottomMargin = dp(LABEL_BOTTOM)
                    }
                )
            }
        } else {
            null
        }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.home_card_background)
            clipToOutline = true
        }
        container.addView(
            card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = if (label == null) dp(12) else 0 }
        )
        label?.isVisible = false
        card.isVisible = false
        cards[key] = label to card
        return card
    }

    /** A card with nothing in it is left out. */
    protected fun showCard(key: String, visible: Boolean) {
        val (label, card) = cards[key] ?: return
        label?.isVisible = visible
        card.isVisible = visible
    }

    /** Closes a card's heading, from 1 for open to 0 for gone. */
    protected fun foldCardLabel(key: String, left: Float) {
        val label = cards[key]?.first ?: return
        label.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            height = if (left < 1) {
                label.measure(
                    View.MeasureSpec.makeMeasureSpec(label.width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                )
                (label.measuredHeight * left).toInt()
            } else {
                ViewGroup.LayoutParams.WRAP_CONTENT
            }
            topMargin = (dp(LABEL_TOP) * left).toInt()
            bottomMargin = (dp(LABEL_BOTTOM) * left).toInt()
        }
        label.alpha = left
    }

    protected fun bindCard(key: String, list: List<SyncRow>) {
        val card = cards[key]?.second ?: return
        rows.bind(card, list)
        showCard(key, list.isNotEmpty())
    }

    private fun isAccessibilityHeading(view: View) {
        androidx.core.view.ViewCompat.setAccessibilityHeading(view, true)
    }

    protected fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    protected fun openPage(kind: SyncPage.Kind, id: String, title: String) {
        startActivitySafe(
            SyncSettingsActivity::class.createIntent().putArgs(
                SyncSettingsActivity.Args(
                    SyncSettingsTarget(SyncSettingsTarget.Kind.OPTIONS), title, SyncPage(kind, id)
                )
            )
        )
    }

    protected fun openSettings(kind: SyncSettingsTarget.Kind, id: String, title: String) {
        startActivitySafe(
            SyncSettingsActivity::class.createIntent()
                .putArgs(SyncSettingsActivity.Args(SyncSettingsTarget(kind, id), title))
        )
    }

    protected fun showMenu(anchor: View, vararg items: Pair<CharSequence, () -> Unit>) {
        // Only for its menu; GlassMenu draws it.
        val menu = PopupMenu(anchor.context, anchor).menu
        items.forEachIndexed { index, (title, _) -> menu.add(Menu.NONE, index, index, title) }
        GlassMenu.show(anchor, menu, rows.touchX) { items[it.itemId].second() }
    }

    protected fun confirm(
        @StringRes titleRes: Int,
        text: String,
        @StringRes positiveRes: Int = titleRes,
        action: () -> Unit
    ) {
        showDialog(
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(titleRes)
                .setMessage(text)
                .setPositiveButton(positiveRes) { _, _ -> action() }
                .setNegativeButton(android.R.string.cancel, null)
        )
    }

    protected fun showDialog(builder: MaterialAlertDialogBuilder) {
        dialog?.dismiss()
        dialog = builder.show()
    }

    @Parcelize
    class Args(val page: SyncPage) : ParcelableArgs

    protected companion object {
        const val POLL_SECONDS = 20
        const val BATCH_MILLIS = 1000L
        const val RETRY_MILLIS = 5000L
        private const val LABEL_TOP = 20
        private const val LABEL_BOTTOM = 6

        private val pollScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
