/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.text.InputType
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java8.nio.file.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.ScrollEdgeBlur
import me.zhanghai.android.files.adaptive.TabSearch
import me.zhanghai.android.files.app.clipboardManager
import me.zhanghai.android.files.filelist.FileListActivity
import me.zhanghai.android.files.navigation.NavigationFragment
import me.zhanghai.android.files.navigation.NavigationIconColors
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.ui.GlassMenu
import me.zhanghai.android.files.ui.IconTileDrawable
import me.zhanghai.android.files.util.copyText
import me.zhanghai.android.files.util.createIntent
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.showToast
import me.zhanghai.android.files.util.startActivitySafe
import java.io.File
import kotlin.random.Random

/** Folders and devices of the Syncthing that runs on this device. */
class SyncFragment : Fragment() {
    private val viewModel: SyncViewModel by viewModels()

    private val pickFolder =
        registerForActivityResult(FileListActivity.OpenDirectoryContract()) { path ->
            if (path != null) {
                onFolderPicked(path)
            }
        }

    /** The offered folder that a place is being picked for, or null for a new folder. */
    private var pickingFor: String? = null

    /** A folder picked while there was nothing to check it against yet. */
    private var pickedPath: String? = null

    /** A folder that Files asked to sync, kept until Syncthing has answered. */
    private var requestedPath: String? = null

    /** Sent to Syncthing for the key, so it is taken from the clipboard on the way back. */
    private var awaitingKey = false

    private lateinit var message: TextView
    private lateinit var setup: View
    private lateinit var content: View
    private lateinit var openApp: View
    private lateinit var addressField: EditText
    private lateinit var addressLayout: TextInputLayout
    private lateinit var keyField: EditText
    private lateinit var disconnect: View
    private lateinit var requestsLabel: View
    private lateinit var requests: ViewGroup
    private lateinit var folders: ViewGroup
    private lateinit var devices: ViewGroup
    private var toolbar: Toolbar? = null
    private var dialog: AlertDialog? = null

    private val overview: SyncOverview?
        get() = (viewModel.state.value as? SyncState.Connected)?.overview

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        pickingFor = savedInstanceState?.getString(STATE_PICKING_FOR)
        pickedPath = savedInstanceState?.getString(STATE_PICKED_PATH)
        requestedPath = savedInstanceState?.getString(STATE_REQUESTED_PATH)
        awaitingKey = savedInstanceState?.getBoolean(STATE_AWAITING_KEY) == true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        outState.putString(STATE_PICKING_FOR, pickingFor)
        outState.putString(STATE_PICKED_PATH, pickedPath)
        outState.putString(STATE_REQUESTED_PATH, requestedPath)
        outState.putBoolean(STATE_AWAITING_KEY, awaitingKey)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val screen = inflater.inflate(R.layout.sync_fragment, container, false)
        return TabSearch.addButton(
            this, ScrollEdgeBlur.wrapTop(screen, screen),
            ContextCompat.getColor(screen.context, R.color.ios_background_grouped),
            R.menu.sync_tab
        ) { toolbar, item -> showAddMenu(toolbar.findViewById(item.itemId) ?: toolbar) }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        message = view.findViewById(R.id.syncMessage)
        setup = view.findViewById(R.id.syncSetup)
        content = view.findViewById(R.id.syncContent)
        openApp = view.findViewById(R.id.syncOpenApp)
        disconnect = view.findViewById(R.id.syncDisconnect)
        requestsLabel = view.findViewById(R.id.syncRequestsLabel)
        requests = view.findViewById(R.id.syncRequests)
        folders = view.findViewById(R.id.syncFolders)
        devices = view.findViewById(R.id.syncDevices)
        toolbar = view.findViewById(R.id.tabToolbar)

        addressField = view.findViewById(R.id.syncAddress)
        addressLayout = view.findViewById(R.id.syncAddressLayout)
        keyField = view.findViewById(R.id.syncKey)
        if (savedInstanceState == null) {
            addressField.setText(viewModel.address)
        }
        view.findViewById<View>(R.id.syncConnect).setOnClickListener {
            val apiKey = keyField.text.toString().trim()
            if (apiKey.isNotEmpty() && !SyncKeys.isValid(apiKey)) {
                showToast(R.string.sync_bad_key)
            } else if (apiKey.isNotEmpty()) {
                connect(apiKey)
            }
        }
        view.findViewById<View>(R.id.syncPaste).setOnClickListener {
            val apiKey = clipboardText()?.trim().orEmpty()
            // A device ID is the other thing that gets copied from Syncthing.
            if (SyncKeys.isValid(apiKey) && SyncDeviceIds.find(apiKey) == null) {
                connect(apiKey)
            } else {
                showToast(R.string.sync_no_key)
            }
        }
        openApp.setOnClickListener { openSyncthing() }
        // The clipboard can only be read once the window has the focus again.
        view.viewTreeObserver.addOnWindowFocusChangeListener { if (it) connectWithCopiedKey() }
        disconnect.setOnClickListener {
            confirm(R.string.sync_change_key, getString(R.string.sync_disconnect_message)) {
                viewModel.disconnect()
                // Not the address of the connection that was just forgotten.
                addressField.setText(viewModel.address)
            }
        }

        viewModel.state.observe(viewLifecycleOwner) { bind(it) }
        viewModel.error.observe(viewLifecycleOwner) {
            if (it != null) {
                showToast(describe(it))
                viewModel.error.value = null
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            // Only while the tab is shown.
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.monitor {
                    offerRequestedFolder()
                    offerPickedFolder()
                }
            }
        }
    }

    private fun connect(apiKey: String) {
        val address = SyncAddresses.normalize(addressField.text.toString())
        addressLayout.error =
            if (address == null) getString(R.string.sync_invalid_address) else null
        if (address == null) {
            return
        }
        keyField.text = null
        WindowCompat.getInsetsController(requireActivity().window, keyField)
            .hide(WindowInsetsCompat.Type.ime())
        viewModel.connect(address, apiKey)
    }

    /** Whoever left to copy the key and came back with it need not tap anything. */
    private fun connectWithCopiedKey() {
        if (!awaitingKey || view == null || !isResumed || !setup.isVisible) {
            return
        }
        val apiKey = clipboardText()?.trim().orEmpty()
        if (SyncKeys.isValid(apiKey) && SyncDeviceIds.find(apiKey) == null) {
            awaitingKey = false
            connect(apiKey)
        }
    }

    /** Only read when a Paste button is tapped, or on the way back from getting the key. */
    private fun clipboardText(): String? =
        clipboardManager.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(requireContext())
            ?.toString()

    override fun onDestroyView() {
        super.onDestroyView()

        dialog?.dismiss()
        dialog = null
        toolbar = null
        // Leaving the tab gives up on it.
        requestedPath = null
    }

    fun requestFolder(path: String) {
        requestedPath = path
    }

    /** Called right after a refresh, so the folders it is compared with are current. */
    private fun offerRequestedFolder() {
        val path = requestedPath ?: return
        if (overview == null) {
            return
        }
        requestedPath = null
        pickingFor = null
        onFolderPicked(Paths.get(path))
    }

    private fun bind(state: SyncState) {
        val failure = state as? SyncState.Failed
        val text = when {
            state is SyncState.Connecting -> getString(R.string.sync_connecting)
            failure == null -> null
            else -> describe(failure)
        }
        // Set only when it changes, or a screen reader would repeat it with every refresh.
        if (message.text.toString() != text.orEmpty()) {
            message.text = text
        }
        message.isVisible = text != null
        val needsSetup = state is SyncState.NotSetUp || (failure != null &&
            (!viewModel.isSetUp || failure.kind == SyncException.Kind.BAD_KEY ||
                failure.kind == SyncException.Kind.CERTIFICATE))
        setup.isVisible = needsSetup
        openApp.isVisible = needsSetup || failure != null
        disconnect.isVisible = viewModel.isSetUp && (failure != null || state is SyncState.Connected)
        val overview = (state as? SyncState.Connected)?.overview
        content.isVisible = overview != null
        toolbar?.isVisible = overview != null
        if (overview != null) {
            bindOverview(overview)
        }
    }

    private fun describe(failure: SyncState.Failed): String =
        when (failure.kind) {
            SyncException.Kind.UNREACHABLE -> getString(R.string.sync_unreachable)
            SyncException.Kind.BAD_KEY -> getString(R.string.sync_bad_key)
            SyncException.Kind.CERTIFICATE -> getString(R.string.sync_certificate_changed)
            SyncException.Kind.FAILED -> getString(R.string.sync_failed, failure.message)
        }

    private class Row(
        val key: String,
        @DrawableRes val iconRes: Int,
        val title: String,
        val subtitle: String,
        val onClick: (View) -> Unit
    )

    private fun bindOverview(overview: SyncOverview) {
        val requestRows = overview.pendingDevices.map { pending ->
            val name = pending.name.ifEmpty { SyncParser.shortId(pending.id) }
            Row(
                "device ${pending.id}", R.drawable.computer_icon_white_24dp,
                getString(R.string.sync_device_wants, name),
                getString(R.string.sync_device_wants_subtitle, SyncParser.shortId(pending.id))
            ) { anchor ->
                showMenu(
                    anchor,
                    R.string.sync_accept to {
                        viewModel.perform { addDevice(pending.id, pending.name) }
                    },
                    R.string.sync_ignore to { confirmIgnoreDevice(pending.id, name) }
                )
            }
        } + overview.pendingFolders.map { offer -> offerRow(overview, offer) }
        bindRows(requests, requestRows)
        requestsLabel.isVisible = requestRows.isNotEmpty()
        requests.isVisible = requestRows.isNotEmpty()

        val folderRows = overview.folders.map { folderRow(overview, it) }
        bindRows(
            folders,
            folderRows.ifEmpty {
                listOf(
                    Row(
                        "empty", R.drawable.directory_icon_white_24dp,
                        getString(R.string.sync_add_folder), getString(R.string.sync_no_folders)
                    ) { startPicking(null) }
                )
            }
        )

        val thisDevice = Row(
            "self", R.drawable.device_icon_white_24dp, getString(R.string.sync_this_device),
            getString(R.string.sync_this_device_subtitle, SyncParser.shortId(overview.myId))
        ) { anchor ->
            showMenu(
                anchor,
                R.string.sync_share_id to { shareText(overview.myId) },
                R.string.sync_copy_id to { copyText(overview.myId) },
                R.string.sync_device_id to { showDeviceId(overview.myId) },
                R.string.sync_settings_options to { openOptions() }
            )
        }
        bindRows(devices, listOf(thisDevice) + overview.devices.map { deviceRow(it) })
    }

    private fun folderStateText(
        overview: SyncOverview,
        folder: SyncFolder,
        status: SyncFolderStatus?
    ): String =
        when (SyncParser.folderState(folder, status)) {
            SyncFolderState.PAUSED -> getString(R.string.sync_paused)
            SyncFolderState.UP_TO_DATE -> {
                val peers = overview.devices.filter { it.id in folder.deviceIds }
                getString(
                    when {
                        peers.isEmpty() -> R.string.sync_not_shared
                        peers.none { it.connected } -> R.string.sync_waiting_for_devices
                        else -> R.string.sync_up_to_date
                    }
                )
            }
            SyncFolderState.OUT_OF_SYNC -> getString(R.string.sync_out_of_sync)
            SyncFolderState.SCANNING -> getString(R.string.sync_scanning)
            SyncFolderState.SYNCING -> {
                val percent = status?.let { SyncParser.percent(it) } ?: 0
                val left = status?.needBytes ?: 0L
                if (left > 0) {
                    getString(
                        R.string.sync_syncing_left, percent,
                        Formatter.formatShortFileSize(requireContext(), left)
                    )
                } else {
                    getString(R.string.sync_syncing, percent)
                }
            }
            SyncFolderState.FAILED -> getString(R.string.sync_folder_failed)
            SyncFolderState.UNKNOWN -> getString(R.string.sync_unknown)
        }

    private fun folderRow(overview: SyncOverview, folder: SyncFolder): Row {
        val status = overview.statuses[folder.id]
        val stateText = folderStateText(overview, folder, status)
        val failed = SyncParser.folderState(folder, status) == SyncFolderState.FAILED
        return Row(
            "folder ${folder.id}", R.drawable.directory_icon_white_24dp, folder.name,
            getString(R.string.sync_folder_subtitle, stateText, shortPath(folder.path))
        ) { anchor ->
            val items = mutableListOf<Pair<Int, () -> Unit>>()
            if (failed) {
                items += R.string.sync_show_errors to { showErrors(folder, status?.error.orEmpty()) }
            }
            if (folder.path.startsWith("/")) {
                items += R.string.sync_open_folder to {
                    (requireActivity() as NavigationFragment.Listener)
                        .navigateTo(Paths.get(folder.path))
                }
            }
            items += R.string.sync_share_with to { askShare(folder) }
            if (folder.paused) {
                items += R.string.sync_resume to {
                    viewModel.perform { setFolderPaused(folder.id, false) }
                }
            } else {
                items += R.string.sync_rescan to { viewModel.scan(folder.id) }
                items += R.string.sync_pause to {
                    viewModel.perform { setFolderPaused(folder.id, true) }
                }
            }
            items += R.string.sync_settings to {
                openSettings(SyncSettingsTarget.Kind.FOLDER, folder.id, folder.name)
            }
            items += R.string.sync_remove to {
                confirm(
                    R.string.sync_remove,
                    getString(R.string.sync_remove_folder_message, folder.name)
                ) { viewModel.perform { removeFolder(folder.id) } }
            }
            showMenu(anchor, *items.toTypedArray())
        }
    }

    private fun showErrors(folder: SyncFolder, folderError: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            val errors = viewModel.query { folderErrors(folder.id) } ?: return@launch
            val lines = listOfNotNull(folderError.ifEmpty { null }) +
                errors.map { "${it.path}: ${it.error}" } +
                getString(R.string.sync_errors_advice)
            showDialog(
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(folder.name)
                    .setMessage(lines.joinToString("\n\n"))
                    .setPositiveButton(R.string.sync_rescan) { _, _ -> viewModel.scan(folder.id) }
                    .setNegativeButton(android.R.string.cancel, null)
            )
        }
    }

    private fun deviceRow(device: SyncDevice): Row {
        val stateText = getString(
            when {
                device.paused -> R.string.sync_paused
                device.connected -> R.string.sync_connected
                else -> R.string.sync_disconnected
            }
        )
        return Row(
            "peer ${device.id}", R.drawable.computer_icon_white_24dp, device.displayName, stateText
        ) { anchor ->
            showMenu(
                anchor,
                (if (device.paused) R.string.sync_resume else R.string.sync_pause) to {
                    viewModel.perform { setDevicePaused(device.id, !device.paused) }
                },
                R.string.sync_device_id to { showDeviceId(device.id) },
                R.string.sync_settings to {
                    openSettings(SyncSettingsTarget.Kind.DEVICE, device.id, device.displayName)
                },
                R.string.sync_remove to {
                    confirm(
                        R.string.sync_remove,
                        getString(R.string.sync_remove_device_message, device.displayName)
                    ) { viewModel.perform { removeDevice(device.id) } }
                }
            )
        }
    }

    private fun offerRow(overview: SyncOverview, offer: SyncPendingFolder): Row {
        val deviceName = overview.devices.find { it.id == offer.deviceId }?.displayName
            ?: SyncParser.shortId(offer.deviceId)
        val label = offer.label.ifEmpty { offer.id }
        val existing = overview.folders.find { it.id == offer.id }
        val title = getString(R.string.sync_folder_offered, label, deviceName)
        return Row(
            "offer ${offer.id} ${offer.deviceId}", R.drawable.directory_icon_white_24dp, title,
            existing?.let { shortPath(it.path) } ?: getString(R.string.sync_tap_to_accept)
        ) { anchor ->
            if (existing != null) {
                showMenu(
                    anchor,
                    R.string.sync_accept to {
                        viewModel.perform {
                            changeFolderDevices(existing.id, listOf(offer.deviceId), emptyList())
                        }
                    },
                    R.string.sync_ignore to { confirmIgnoreFolder(offer, label) }
                )
            } else {
                askAccept(offer, label, title)
            }
        }
    }

    /** Offers a place for a folder that is new here, so that accepting takes one tap. */
    private fun askAccept(offer: SyncPendingFolder, label: String, title: String) {
        val synced = overview?.folders ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val path = withContext(Dispatchers.IO) { suggestPath(synced, label, offer.id) }
            val builder = MaterialAlertDialogBuilder(requireContext())
                .setTitle(title)
                .setNegativeButton(R.string.sync_ignore) { _, _ ->
                    confirmIgnoreFolder(offer, label)
                }
            if (path != null) {
                builder.setMessage(getString(R.string.sync_accept_into, shortPath(path)))
                    .setPositiveButton(R.string.sync_accept) { _, _ ->
                        pickingFor = offer.id
                        onFolderPicked(Paths.get(path))
                    }
                    .setNeutralButton(R.string.sync_accept_choose) { _, _ ->
                        startPicking(offer.id)
                    }
            } else {
                builder.setPositiveButton(R.string.sync_accept_choose) { _, _ ->
                    startPicking(offer.id)
                }
            }
            showDialog(builder)
        }
    }

    /** A directory in the shared storage that nothing is in yet. */
    private fun suggestPath(synced: List<SyncFolder>, label: String, id: String): String? {
        @Suppress("DEPRECATION")
        val storage = Environment.getExternalStorageDirectory().path
        val name = SyncPaths.folderName(label, id)
        return listOf("Sync", "Syncthing").firstNotNullOfOrNull { parent ->
            SyncPaths.suggest("$storage/$parent", name) { path ->
                synced.none { SyncPaths.overlaps(path, it.path) } && !SyncPlaces.hasContent(path)
            }
        }
    }

    private fun confirmIgnoreDevice(id: String, name: String) {
        val failure = getString(R.string.sync_config_not_saved)
        confirm(R.string.sync_ignore, getString(R.string.sync_ignore_message, name)) {
            viewModel.perform { ignoreDevice(id, name, failure) }
        }
    }

    private fun confirmIgnoreFolder(offer: SyncPendingFolder, label: String) {
        confirm(R.string.sync_ignore, getString(R.string.sync_ignore_message, label)) {
            viewModel.perform { ignoreFolder(offer.id, label, offer.deviceId) }
        }
    }

    private fun showIgnored() {
        val unreadable = getString(R.string.sync_config_not_read)
        viewLifecycleOwner.lifecycleScope.launch {
            val ignored = viewModel.query { ignored(unreadable) } ?: return@launch
            if (ignored.isEmpty()) {
                showToast(R.string.sync_nothing_ignored)
                return@launch
            }
            val names = ignored.map {
                getString(
                    if (it.folderId == null) {
                        R.string.sync_ignored_device
                    } else {
                        R.string.sync_ignored_folder
                    },
                    it.name
                )
            }
            val failure = getString(R.string.sync_config_not_saved)
            showDialog(
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.sync_ignored_title)
                    .setItems(names.toTypedArray<CharSequence>()) { _, index ->
                        viewModel.perform { stopIgnoring(ignored[index], failure) }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
            )
        }
    }

    /** Rows are kept across refreshes, so that a press is not interrupted. */
    private fun bindRows(container: ViewGroup, rows: List<Row>) {
        val old = container.children.associateByTo(mutableMapOf()) { it.tag as String }
        rows.forEachIndexed { index, row ->
            val view = old.remove(row.key) ?: createRow(container, row)
            if (container.getChildAt(index) !== view) {
                container.removeView(view)
                container.addView(view, index)
            }
            view.findViewById<TextView>(R.id.locationName).text = row.title
            val subtitle = view.findViewById<TextView>(R.id.locationSubtitle)
            if (subtitle.text.toString() != row.subtitle) {
                subtitle.text = row.subtitle
            }
            view.setOnClickListener {
                row.onClick(it)
                touchX = null
            }
        }
        old.values.forEach { container.removeView(it) }
    }

    /** Where the finger is on a row, for its menu to open there. */
    private var touchX: Int? = null

    @SuppressLint("ClickableViewAccessibility")
    private fun createRow(container: ViewGroup, row: Row): View {
        val context = container.context
        val view =
            LayoutInflater.from(context).inflate(R.layout.home_location_item, container, false)
        view.tag = row.key
        view.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                touchX = event.x.toInt()
            }
            false
        }
        view.findViewById<ImageView>(R.id.locationIcon).setImageDrawable(
            IconTileDrawable(
                context, AppCompatResources.getDrawable(context, row.iconRes)!!,
                ContextCompat.getColor(context, NavigationIconColors.colorRes(row.iconRes))
            )
        )
        return view
    }

    private fun showMenu(anchor: View, vararg items: Pair<Int, () -> Unit>) {
        // Only for its menu; GlassMenu draws it.
        val menu = PopupMenu(anchor.context, anchor).menu
        items.forEachIndexed { index, (title, _) -> menu.add(Menu.NONE, index, index, title) }
        GlassMenu.show(anchor, menu, touchX) { items[it.itemId].second() }
    }

    private fun showAddMenu(anchor: View) {
        // A finger that only scrolled over a row is not where this menu belongs.
        touchX = null
        showMenu(
            anchor,
            R.string.sync_add_folder to { startPicking(null) },
            R.string.sync_add_device to { askNewDevice() },
            R.string.sync_share_id to { shareMyId() },
            R.string.sync_ignored to { showIgnored() },
            R.string.sync_settings_options to { openOptions() },
            R.string.sync_open_app to { openSyncthing() }
        )
    }

    private fun shareMyId() {
        val myId = overview?.myId ?: return
        shareText(myId)
    }

    private fun offerPickedFolder() {
        val path = pickedPath ?: return
        if (overview != null) {
            pickedPath = null
            onFolderPicked(Paths.get(path))
        }
    }

    private fun startPicking(offerId: String?) {
        pickingFor = offerId
        pickFolder.launch(null)
    }

    private fun onFolderPicked(path: java8.nio.file.Path) {
        if (!path.isLinuxPath) {
            showToast(R.string.sync_folder_unsupported)
            return
        }
        val directory = path.toFile()
        val overview = overview
        if (overview == null) {
            // Back from the picker before Syncthing has answered again.
            pickedPath = directory.path
            return
        }
        checkPlace(overview, directory.path, pickingFor)
    }

    /** Asks before using a directory that could mix files up; refuses one already synced. */
    private fun checkPlace(overview: SyncOverview, path: String, offerId: String?) {
        if (overview.folders.any { SyncPaths.isSame(it.path, path) }) {
            showToast(R.string.sync_folder_taken)
            return
        }
        val overlapping = overview.folders.find { SyncPaths.overlaps(it.path, path) }
        viewLifecycleOwner.lifecycleScope.launch {
            // Files of one's own are what a new folder is for; an offered one would mix with them.
            val hasFiles = offerId != null &&
                withContext(Dispatchers.IO) { SyncPlaces.hasContent(path) }
            val warnings = listOfNotNull(
                overlapping?.let { getString(R.string.sync_folder_overlaps, it.name) },
                if (hasFiles) getString(R.string.sync_folder_not_empty) else null
            )
            if (warnings.isEmpty()) {
                usePlace(path, offerId)
            } else {
                confirm(
                    R.string.sync_use_folder,
                    (listOf(shortPath(path)) + warnings).joinToString("\n\n")
                ) { usePlace(path, offerId) }
            }
        }
    }

    private fun usePlace(path: String, offerId: String?) {
        val overview = overview ?: return
        if (offerId == null) {
            askNewFolder(overview, path, File(path).name)
            return
        }
        val offers = overview.pendingFolders.filter { it.id == offerId }
        if (offers.isEmpty()) {
            showToast(R.string.sync_offer_gone)
            return
        }
        val label = offers.first().label.ifEmpty { File(path).name }
        val deviceIds = offers.map { it.deviceId }
        val encrypted = offers.any { it.receiveEncrypted }
        val taken = getString(R.string.sync_folder_id_taken)
        viewModel.perform {
            if (!addFolder(offerId, label, path, deviceIds, encrypted)) {
                throw SyncException(SyncException.Kind.FAILED, taken)
            }
        }
    }

    private fun askNewFolder(overview: SyncOverview, path: String, directoryName: String) {
        val context = requireContext()
        val form = createForm(context)
        val name = form.addField(R.string.sync_folder_name, directoryName)
        val id = form.addField(R.string.sync_folder_id, randomFolderId())
        // With a single other device there is no question whom it is meant for.
        val checks = overview.devices.map { device ->
            val check = form.addCheck(device.displayName)
            check.isChecked = overview.devices.size == 1
            check to device.id
        }
        showDialog(
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.sync_add_folder)
                .setView(form.scrolling())
                .setPositiveButton(R.string.sync_add) { _, _ ->
                    val folderId = id.text.toString().trim()
                    if (overview.folders.any { it.id == folderId }) {
                        showToast(R.string.sync_folder_id_taken)
                    } else if (folderId.isNotEmpty()) {
                        val label = name.text.toString().trim()
                        val deviceIds = checks.filter { it.first.isChecked }.map { it.second }
                        val taken = getString(R.string.sync_folder_id_taken)
                        viewModel.perform {
                            if (!addFolder(folderId, label, path, deviceIds)) {
                                throw SyncException(SyncException.Kind.FAILED, taken)
                            }
                        }
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
        )
    }

    private fun askShare(folder: SyncFolder) {
        val context = requireContext()
        val devices = overview?.devices ?: return
        val form = createForm(context)
        val checks = devices.map { device ->
            val check = form.addCheck(device.displayName)
            check.isChecked = device.id in folder.deviceIds
            check to device.id
        }
        showDialog(
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.sync_share_with)
                .setView(form.scrolling())
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    val add = checks.filter {
                        it.first.isChecked && it.second !in folder.deviceIds
                    }.map { it.second }
                    val remove = checks.filter {
                        !it.first.isChecked && it.second in folder.deviceIds
                    }.map { it.second }
                    if (add.isNotEmpty() || remove.isNotEmpty()) {
                        viewModel.perform { changeFolderDevices(folder.id, add, remove) }
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
        )
    }

    private fun askNewDevice() {
        val context = requireContext()
        val form = createForm(context)
        val id = form.addField(R.string.sync_device_id, "")
        form.addButton(R.string.sync_paste) {
            val pasted = clipboardText()?.let { SyncDeviceIds.find(it) }
            if (pasted != null) {
                id.setText(pasted)
            } else {
                showToast(R.string.sync_no_device_id)
            }
        }
        val name = form.addField(R.string.sync_device_name, "")
        val invalid = getString(R.string.sync_invalid_device_id)
        val taken = getString(R.string.sync_device_taken)
        showDialog(
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.sync_add_device)
                .setView(form.scrolling())
                .setPositiveButton(R.string.sync_add) { _, _ ->
                    val typedId = id.text.toString().trim()
                    val typedName = name.text.toString().trim()
                    val added = viewModel.change {
                        val deviceId = checkDeviceId(SyncDeviceIds.find(typedId) ?: typedId)
                            ?: throw SyncException(SyncException.Kind.FAILED, invalid)
                        if (!addDevice(deviceId, typedName)) {
                            throw SyncException(SyncException.Kind.FAILED, taken)
                        }
                    }
                    // Both sides have to know each other.
                    viewLifecycleOwner.lifecycleScope.launch {
                        val myId = overview?.myId
                        if (added.await() && myId != null) {
                            showDeviceId(myId, R.string.sync_add_on_other)
                        }
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
        )
    }

    private fun showDeviceId(id: String, titleRes: Int = R.string.sync_device_id) {
        showDialog(
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(titleRes)
                .setMessage(id)
                .setPositiveButton(R.string.sync_share) { _, _ -> shareText(id) }
                .setNeutralButton(R.string.sync_copy) { _, _ -> copyText(id) }
                .setNegativeButton(android.R.string.cancel, null)
        )
        dialog?.findViewById<TextView>(android.R.id.message)?.setTextIsSelectable(true)
    }

    private fun copyText(text: String) {
        clipboardManager.copyText(text, requireContext())
    }

    private fun shareText(text: String) {
        val intent = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, text)
        startActivitySafe(Intent.createChooser(intent, null))
    }

    private fun confirm(titleRes: Int, text: String, action: () -> Unit) {
        showDialog(
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(titleRes)
                .setMessage(text)
                .setPositiveButton(android.R.string.ok) { _, _ -> action() }
                .setNegativeButton(android.R.string.cancel, null)
        )
    }

    private fun showDialog(builder: MaterialAlertDialogBuilder) {
        dialog?.dismiss()
        dialog = builder.show()
    }

    private fun createForm(context: Context): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (24 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding / 3, padding, 0)
        }

    private fun LinearLayout.addField(labelRes: Int, value: String): EditText {
        val layout = TextInputLayout(context).apply { setHint(labelRes) }
        val field = TextInputEditText(layout.context).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setText(value)
        }
        layout.addView(field)
        addView(
            layout,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * resources.displayMetrics.density).toInt() }
        )
        return field
    }

    private fun LinearLayout.addCheck(text: String): CheckBox {
        val check = MaterialCheckBox(context).apply {
            this.text = text
            minHeight = (48 * resources.displayMetrics.density).toInt()
        }
        addView(check)
        return check
    }

    private fun LinearLayout.addButton(textRes: Int, onClick: () -> Unit) {
        val button = MaterialButton(
            context, null, androidx.appcompat.R.attr.borderlessButtonStyle
        ).apply {
            setText(textRes)
            minHeight = (48 * resources.displayMetrics.density).toInt()
            setOnClickListener { onClick() }
        }
        addView(
            button,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
    }

    private fun LinearLayout.scrolling(): View = ScrollView(context).also { it.addView(this) }

    /** Syncthing's own form: two groups of five. */
    private fun randomFolderId(): String {
        val characters = "abcdefghijkmnpqrstuvwxyz23456789"
        fun group() = String(CharArray(5) { characters[Random.nextInt(characters.length)] })
        return "${group()}-${group()}"
    }

    private fun openOptions() {
        openSettings(
            SyncSettingsTarget.Kind.OPTIONS, "", getString(R.string.sync_settings_options)
        )
    }

    private fun openSettings(kind: SyncSettingsTarget.Kind, id: String, title: String) {
        startActivitySafe(
            SyncSettingsActivity::class.createIntent()
                .putArgs(SyncSettingsActivity.Args(SyncSettingsTarget(kind, id), title))
        )
    }

    private fun openSyncthing() {
        val packageManager = requireContext().packageManager
        val intent: Intent? = APP_PACKAGES.firstNotNullOfOrNull {
            packageManager.getLaunchIntentForPackage(it)
        }
        if (intent != null) {
            // Coming back starts to connect again by itself.
            awaitingKey = setup.isVisible
            startActivitySafe(intent)
        } else {
            showToast(R.string.sync_app_missing)
        }
    }

    private companion object {
        const val STATE_PICKING_FOR = "picking_for"
        const val STATE_AWAITING_KEY = "awaiting_key"
        const val STATE_PICKED_PATH = "picked_path"
        const val STATE_REQUESTED_PATH = "requested_path"
        val APP_PACKAGES = listOf(
            "com.github.catfriend1.syncthingandroid", "com.github.catfriend1.syncthingfork",
            "com.nutomic.syncthingandroid"
        )
    }
}
