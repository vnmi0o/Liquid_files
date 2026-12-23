/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.text.InputType
import android.view.LayoutInflater
import android.view.Menu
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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputLayout
import java8.nio.file.Paths
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

    private lateinit var message: TextView
    private lateinit var setup: View
    private lateinit var content: View
    private lateinit var openApp: View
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
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        outState.putString(STATE_PICKING_FOR, pickingFor)
        outState.putString(STATE_PICKED_PATH, pickedPath)
        outState.putString(STATE_REQUESTED_PATH, requestedPath)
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

        val address = view.findViewById<EditText>(R.id.syncAddress)
        val addressLayout = view.findViewById<TextInputLayout>(R.id.syncAddressLayout)
        val key = view.findViewById<EditText>(R.id.syncKey)
        if (savedInstanceState == null) {
            address.setText(viewModel.address)
        }
        view.findViewById<View>(R.id.syncConnect).setOnClickListener {
            val normalized = SyncAddresses.normalize(address.text.toString())
            addressLayout.error =
                if (normalized == null) getString(R.string.sync_invalid_address) else null
            val apiKey = key.text.toString().trim()
            if (apiKey.isNotEmpty() && !SyncKeys.isValid(apiKey)) {
                showToast(R.string.sync_bad_key)
            } else if (normalized != null && apiKey.isNotEmpty()) {
                key.text = null
                WindowCompat.getInsetsController(requireActivity().window, key)
                    .hide(WindowInsetsCompat.Type.ime())
                viewModel.connect(normalized, apiKey)
            }
        }
        openApp.setOnClickListener { openSyncthing() }
        disconnect.setOnClickListener {
            confirm(R.string.sync_change_key, getString(R.string.sync_disconnect_message)) {
                viewModel.disconnect()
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
                while (true) {
                    viewModel.refresh()
                    offerRequestedFolder()
                    offerPickedFolder()
                    delay(REFRESH_MILLIS)
                }
            }
        }
    }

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
                getString(R.string.sync_device_wants, name), SyncParser.shortId(pending.id)
            ) { anchor ->
                showMenu(
                    anchor,
                    R.string.sync_accept to {
                        viewModel.perform { addDevice(pending.id, pending.name) }
                    },
                    R.string.sync_ignore to { viewModel.perform { ignoreDevice(pending.id) } }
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
            SyncParser.shortId(overview.myId)
        ) { anchor ->
            showMenu(
                anchor,
                R.string.sync_device_id to { showDeviceId(overview.myId) },
                R.string.sync_settings_options to { openOptions() }
            )
        }
        bindRows(devices, listOf(thisDevice) + overview.devices.map { deviceRow(it) })
    }

    private fun folderRow(overview: SyncOverview, folder: SyncFolder): Row {
        val status = overview.statuses[folder.id]
        val stateText = when (SyncParser.folderState(folder, status)) {
            SyncFolderState.PAUSED -> getString(R.string.sync_paused)
            SyncFolderState.UP_TO_DATE -> getString(R.string.sync_up_to_date)
            SyncFolderState.OUT_OF_SYNC -> getString(R.string.sync_out_of_sync)
            SyncFolderState.SCANNING -> getString(R.string.sync_scanning)
            SyncFolderState.SYNCING ->
                getString(R.string.sync_syncing, status?.let { SyncParser.percent(it) } ?: 0)
            SyncFolderState.FAILED -> getString(R.string.sync_folder_failed)
            SyncFolderState.UNKNOWN -> getString(R.string.sync_unknown)
        }
        return Row(
            "folder ${folder.id}", R.drawable.directory_icon_white_24dp, folder.name,
            getString(R.string.sync_folder_subtitle, stateText, shortPath(folder.path))
        ) { anchor ->
            val items = mutableListOf<Pair<Int, () -> Unit>>()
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

    /** Paths in the shared storage leave out its root, which would push the folder off the row. */
    private fun shortPath(path: String): String {
        @Suppress("DEPRECATION")
        val storage = Environment.getExternalStorageDirectory().path
        return path.removePrefix("$storage/")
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
        return Row(
            "offer ${offer.id} ${offer.deviceId}", R.drawable.directory_icon_white_24dp,
            getString(R.string.sync_folder_offered, label, deviceName),
            existing?.let { shortPath(it.path) } ?: offer.id
        ) { anchor ->
            val accept = if (existing != null) {
                R.string.sync_accept to {
                    viewModel.perform {
                        changeFolderDevices(existing.id, listOf(offer.deviceId), emptyList())
                    }
                }
            } else {
                R.string.sync_accept_choose to { startPicking(offer.id) }
            }
            showMenu(
                anchor, accept,
                R.string.sync_ignore to {
                    viewModel.perform { ignoreFolder(offer.id, offer.deviceId) }
                }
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
            view.setOnClickListener(row.onClick)
        }
        old.values.forEach { container.removeView(it) }
    }

    private fun createRow(container: ViewGroup, row: Row): View {
        val context = container.context
        val view =
            LayoutInflater.from(context).inflate(R.layout.home_location_item, container, false)
        view.tag = row.key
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
        GlassMenu.show(anchor, menu) { items[it.itemId].second() }
    }

    private fun showAddMenu(anchor: View) {
        showMenu(
            anchor,
            R.string.sync_add_folder to { startPicking(null) },
            R.string.sync_add_device to { askNewDevice() },
            R.string.sync_settings_options to { openOptions() },
            R.string.sync_open_app to { openSyncthing() }
        )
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
        if (overview.folders.any { it.path.trimEnd('/') == directory.path }) {
            showToast(R.string.sync_folder_taken)
            return
        }
        val offerId = pickingFor
        if (offerId == null) {
            askNewFolder(overview, directory.path, directory.name)
            return
        }
        val offers = overview.pendingFolders.filter { it.id == offerId }
        if (offers.isEmpty()) {
            return
        }
        val label = offers.first().label.ifEmpty { directory.name }
        val deviceIds = offers.map { it.deviceId }
        val encrypted = offers.any { it.receiveEncrypted }
        val taken = getString(R.string.sync_folder_id_taken)
        viewModel.perform {
            if (!addFolder(offerId, label, directory.path, deviceIds, encrypted)) {
                throw SyncException(SyncException.Kind.FAILED, taken)
            }
        }
    }

    private fun askNewFolder(overview: SyncOverview, path: String, directoryName: String) {
        val context = requireContext()
        val form = createForm(context)
        val name = form.addField(R.string.sync_folder_name, directoryName)
        val id = form.addField(R.string.sync_folder_id, randomFolderId())
        val checks = overview.devices.map { form.addCheck(it.displayName) to it.id }
        showDialog(
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.sync_add_folder)
                .setView(form.scrolling())
                .setPositiveButton(android.R.string.ok) { _, _ ->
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
        val name = form.addField(R.string.sync_device_name, "")
        val invalid = getString(R.string.sync_invalid_device_id)
        val taken = getString(R.string.sync_device_taken)
        showDialog(
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.sync_add_device)
                .setView(form.scrolling())
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    val typedId = id.text.toString().trim()
                    val typedName = name.text.toString().trim()
                    viewModel.perform {
                        val deviceId = checkDeviceId(typedId)
                            ?: throw SyncException(SyncException.Kind.FAILED, invalid)
                        if (!addDevice(deviceId, typedName)) {
                            throw SyncException(SyncException.Kind.FAILED, taken)
                        }
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
        )
    }

    private fun showDeviceId(id: String) {
        val context = requireContext()
        showDialog(
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.sync_device_id)
                .setMessage(id)
                .setPositiveButton(R.string.sync_copy) { _, _ ->
                    clipboardManager.copyText(id, context)
                }
                .setNegativeButton(android.R.string.cancel, null)
        )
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
        val label = TextView(context).apply { setText(labelRes) }
        val field = EditText(context).apply {
            id = View.generateViewId()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setText(value)
        }
        label.labelFor = field.id
        addView(label)
        addView(field)
        return field
    }

    private fun LinearLayout.addCheck(text: String): CheckBox {
        val check = CheckBox(context).apply {
            this.text = text
            minHeight = (48 * resources.displayMetrics.density).toInt()
        }
        addView(check)
        return check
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
            startActivitySafe(intent)
        } else {
            showToast(R.string.sync_app_missing)
        }
    }

    private companion object {
        const val STATE_PICKING_FOR = "picking_for"
        const val STATE_PICKED_PATH = "picked_path"
        const val STATE_REQUESTED_PATH = "requested_path"
        const val REFRESH_MILLIS = 4000L
        val APP_PACKAGES = listOf(
            "com.github.catfriend1.syncthingandroid", "com.github.catfriend1.syncthingfork",
            "com.nutomic.syncthingandroid"
        )
    }
}
