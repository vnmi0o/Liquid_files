/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.animation.AnimatorInflater
import android.os.Bundle
import android.view.View
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.SwitchPreferenceCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java8.nio.file.Path
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.filelist.FileListActivity
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.ui.BounceOverscroll
import me.zhanghai.android.files.ui.PreferenceFragmentCompat
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.createIntent
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.showToast
import me.zhanghai.android.files.util.startActivitySafe
import me.zhanghai.android.files.util.viewModels
import org.json.JSONArray
import org.json.JSONObject

/**
 * The rows are made once, before anything is loaded, and only shown and filled in afterwards. None
 * of them is kept in this app's own settings.
 */
class SyncSettingsFragment : PreferenceFragmentCompat() {
    private val args by args<Args>()

    private val viewModel by viewModels {
        { SyncSettingsViewModel(SyncClient(SyncStore(requireContext()).load()!!), args.target) }
    }

    private val sections = mutableListOf<PreferenceCategory>()
    private val binders = mutableListOf<(SyncSettingsData) -> Unit>()
    private val savers = mutableMapOf<String, (String) -> Unit>()
    private lateinit var retryRow: Preference
    private var dialog: AlertDialog? = null

    private val pickPlace =
        registerForActivityResult(FileListActivity.OpenDirectoryContract()) { path ->
            if (path != null) {
                onPlacePicked(path)
            }
        }

    /** A place picked while the settings were not loaded yet. */
    private var pickedPlace: String? = null

    private val data: SyncSettingsData?
        get() = (viewModel.state.value as? SyncSettingsState.Loaded)?.data

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        pickedPlace = savedInstanceState?.getString(STATE_PICKED_PLACE)
        childFragmentManager.setFragmentResultListener(
            SyncInputDialogFragment.RESULT, this
        ) { _, result ->
            val key = result.getString(SyncInputDialogFragment.RESULT_KEY)
            val text = result.getString(SyncInputDialogFragment.RESULT_TEXT)
            if (key != null && text != null) {
                savers[key]?.invoke(text)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        outState.putString(STATE_PICKED_PLACE, pickedPlace)
    }

    override fun onDestroyView() {
        dialog?.dismiss()
        dialog = null
        super.onDestroyView()
    }

    override fun onCreatePreferencesFix(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceScreen = preferenceManager.createPreferenceScreen(requireContext())
        retryRow = preferenceScreen.addRow(
            Preference(requireContext()), "retry", R.string.sync_settings_retry
        )
        retryRow.isVisible = false
        retryRow.setOnPreferenceClickListener {
            viewModel.load()
            true
        }
        when (args.target.kind) {
            SyncSettingsTarget.Kind.FOLDER, SyncSettingsTarget.Kind.DEFAULT_FOLDER ->
                addFolderRows()
            SyncSettingsTarget.Kind.DEVICE, SyncSettingsTarget.Kind.DEFAULT_DEVICE ->
                addDeviceRows()
            SyncSettingsTarget.Kind.OPTIONS -> addOptionRows()
        }
        sections.forEach { it.isVisible = false }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        BounceOverscroll.attach(listView)
        listView.clipToPadding = false
        listView.isVerticalFadingEdgeEnabled = false
        listView.addOnChildAttachStateChangeListener(
            object : RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(row: View) {
                    if (row.stateListAnimator == null) {
                        row.stateListAnimator = AnimatorInflater.loadStateListAnimator(
                            row.context, R.animator.press_scale
                        )
                    }
                }

                override fun onChildViewDetachedFromWindow(row: View) {}
            }
        )
        (requireActivity() as SyncSettingsActivity).attachList(listView)

        viewModel.state.observe(viewLifecycleOwner) { bind(it) }
        viewModel.error.observe(viewLifecycleOwner) {
            if (it != null) {
                if (it is SyncMoveException) {
                    // Too long for a toast.
                    showDialog(
                        MaterialAlertDialogBuilder(requireContext())
                            .setMessage(errorText(it))
                            .setPositiveButton(android.R.string.ok, null)
                    )
                } else {
                    showToast(errorText(it))
                }
                viewModel.error.value = null
            }
        }
    }

    private fun bind(state: SyncSettingsState) {
        val failed = state as? SyncSettingsState.Failed
        retryRow.isVisible = failed != null
        retryRow.summary = failed?.let { errorText(it.error) }
        val activity = requireActivity() as SyncSettingsActivity
        val data = (state as? SyncSettingsState.Loaded)?.data
        if (data == null) {
            activity.setSubtitle(if (failed == null) getString(R.string.sync_connecting) else null)
            sections.forEach { it.isVisible = false }
            return
        }
        sections.forEach { it.isVisible = true }
        binders.forEach { it(data) }
        val values = data.values
        when (args.target.kind) {
            SyncSettingsTarget.Kind.FOLDER -> activity.setTitles(
                values.optString("label").ifEmpty { args.target.id },
                shortPath(values.optString("path"))
            )
            SyncSettingsTarget.Kind.DEVICE -> {
                val shortId = SyncParser.shortId(args.target.id)
                activity.setTitles(values.optString("name").ifEmpty { shortId }, shortId)
            }
            SyncSettingsTarget.Kind.OPTIONS, SyncSettingsTarget.Kind.DEFAULT_FOLDER,
            SyncSettingsTarget.Kind.DEFAULT_DEVICE -> activity.setSubtitle(null)
        }
    }

    private fun errorText(error: SyncException): String =
        if (error is SyncMoveException) {
            moveErrorText(error)
        } else when (error.kind) {
            SyncException.Kind.UNREACHABLE -> getString(R.string.sync_unreachable)
            SyncException.Kind.BAD_KEY -> getString(R.string.sync_bad_key)
            SyncException.Kind.CERTIFICATE -> getString(R.string.sync_certificate_changed)
            SyncException.Kind.FAILED ->
                getString(R.string.sync_failed, error.message.orEmpty())
        }

    private fun moveErrorText(error: SyncMoveException): String {
        val detail = error.message.orEmpty()
        return when (error.reason) {
            SyncMoveException.Reason.ENCRYPTED -> getString(R.string.sync_move_encrypted)
            SyncMoveException.Reason.OVERLAPS -> getString(R.string.sync_move_overlaps, detail)
            SyncMoveException.Reason.ROOT -> getString(R.string.sync_folder_root)
            SyncMoveException.Reason.CONFLICT -> getString(R.string.sync_move_conflict, detail)
            SyncMoveException.Reason.NO_SPACE -> getString(R.string.sync_move_no_space)
            SyncMoveException.Reason.NO_DIRECTORY -> getString(R.string.sync_move_no_directory)
            SyncMoveException.Reason.BAD_IGNORES ->
                getString(R.string.sync_move_bad_ignores, detail)
            SyncMoveException.Reason.RESTORED -> getString(R.string.sync_move_restored, detail)
            SyncMoveException.Reason.STILL_PAUSED -> getString(R.string.sync_move_still_paused)
            SyncMoveException.Reason.LOST -> getString(R.string.sync_move_lost)
        }
    }

    private fun addFolderRows() {
        val isDefault = args.target.kind == SyncSettingsTarget.Kind.DEFAULT_FOLDER
        val general = addSection(R.string.sync_settings_general)
        if (!isDefault) {
            general.addText(
                "label", R.string.sync_folder_name,
                read = { it.values.optString("label") },
                summary = { it.values.optString("label").ifEmpty { args.target.id } }
            ) { text -> changeField("label", text.trim()) }
            addLocationRow(general)
        }
        general.addChoice(
            "type", R.string.sync_settings_type,
            choices = {
                // As on the web page: a folder is encrypted from the start, or never.
                if (SyncSettings.isEncrypted(it.values)) {
                    listOf(
                        SyncSettings.TYPE_ENCRYPTED to
                            getString(R.string.sync_settings_type_encrypted)
                    )
                } else {
                    listOf(
                        "sendreceive" to getString(R.string.sync_settings_type_both),
                        "sendonly" to getString(R.string.sync_settings_type_send),
                        "receiveonly" to getString(R.string.sync_settings_type_receive)
                    )
                }
            },
            read = { it.optString("type") },
            isEnabled = { !SyncSettings.isEncrypted(it) }
        ) { changeField("type", it) }
        addIgnoresRow(general)

        val scanning = addSection(R.string.sync_settings_scanning)
        scanning.addSwitch(
            "fsWatcherEnabled", R.string.sync_settings_watch, R.string.sync_settings_watch_summary
        )
        scanning.addInterval(
            "rescanIntervalS", R.string.sync_settings_rescan,
            listOf(0, 60, 600, 3600, 43200, 86400),
            read = { it.optLong("rescanIntervalS") }
        ) { seconds -> changeField("rescanIntervalS", seconds) }

        addVersionRows()

        val advanced = addSection(R.string.sync_settings_advanced)
        advanced.addChoice(
            "order", R.string.sync_settings_order,
            choices = {
                listOf(
                    "random" to getString(R.string.sync_settings_order_random),
                    "alphabetic" to getString(R.string.sync_settings_order_alphabetic),
                    "smallestFirst" to getString(R.string.sync_settings_order_smallest),
                    "largestFirst" to getString(R.string.sync_settings_order_largest),
                    "oldestFirst" to getString(R.string.sync_settings_order_oldest),
                    "newestFirst" to getString(R.string.sync_settings_order_newest)
                )
            },
            read = { it.optString("order") },
            isVisible = { it.optString("type") != "sendonly" }
        ) { changeField("order", it) }
        advanced.addSize("minDiskFree", R.string.sync_settings_min_free)
        advanced.addSwitch(
            "ignorePerms", R.string.sync_settings_ignore_permissions,
            R.string.sync_settings_ignore_permissions_summary,
            isEnabled = { !SyncSettings.isEncrypted(it) }
        )
        advanced.addSwitch(
            "syncOwnership", R.string.sync_settings_sync_ownership,
            R.string.sync_settings_sync_ownership_summary
        )
        advanced.addSwitch(
            "sendOwnership", R.string.sync_settings_send_ownership,
            R.string.sync_settings_send_ownership_summary
        )
        advanced.addSwitch(
            "syncXattrs", R.string.sync_settings_sync_xattrs,
            R.string.sync_settings_sync_xattrs_summary
        )
        advanced.addSwitch(
            "sendXattrs", R.string.sync_settings_send_xattrs,
            R.string.sync_settings_send_xattrs_summary
        )
    }

    private fun addLocationRow(section: PreferenceGroup) {
        val row = section.addRow(
            Preference(requireContext()), "location", R.string.sync_settings_location
        )
        row.widgetLayoutResource = R.layout.preference_widget_chevron
        row.setOnPreferenceClickListener {
            pickPlace.launch(null)
            true
        }
        onLoaded {
            row.isVisible = !SyncSettings.isEncrypted(it.values)
            row.summary = shortPath(it.values.optString("path"))
            checkPickedPlace()
        }
    }

    private fun onPlacePicked(path: Path) {
        if (!path.isLinuxPath) {
            showToast(R.string.sync_folder_unsupported)
            return
        }
        pickedPlace = path.toFile().path
        checkPickedPlace()
    }

    private fun checkPickedPlace() {
        val folder = data?.values ?: return
        val path = pickedPlace ?: return
        pickedPlace = null
        val folderId = args.target.id
        viewLifecycleOwner.lifecycleScope.launch {
            val check = viewModel.query { checkPlace(folderId, path) } ?: return@launch
            val home = viewModel.query { system().home } ?: return@launch
            if (SyncPaths.isRoot(check.path, home)) {
                showToast(R.string.sync_folder_root)
            } else if (check.overlapping != null) {
                showToast(getString(R.string.sync_move_overlaps, check.overlapping.name))
            } else {
                confirmMove(folder, check)
            }
        }
    }

    private fun confirmMove(folder: JSONObject, check: SyncPlaceCheck) {
        val type = folder.optString("type")
        val texts = listOfNotNull(
            check.path,
            getString(R.string.sync_move_message, folder.optString("path")),
            getString(
                if (type == "sendonly") {
                    R.string.sync_move_sends_only
                } else {
                    R.string.sync_move_downloads
                }
            ),
            when {
                !check.hasContent -> null
                type == "receiveonly" -> getString(R.string.sync_move_not_empty_receive)
                else -> getString(R.string.sync_move_not_empty)
            },
            when {
                check.isOldPlaceMissing -> getString(R.string.sync_move_old_missing)
                !check.isUpToDate -> getString(R.string.sync_move_not_up_to_date)
                else -> null
            }
        )
        val folderId = args.target.id
        val journal = SyncMoveJournal(requireContext().applicationContext)
        showDialog(
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.sync_move_title)
                .setMessage(texts.joinToString("\n\n"))
                .setPositiveButton(R.string.sync_move_copy) { _, _ ->
                    viewModel.change { moveFolder(folderId, check.path, true, journal) }
                }
                .setNeutralButton(R.string.sync_move_confirm) { _, _ ->
                    viewModel.change { moveFolder(folderId, check.path, false, journal) }
                }
                .setNegativeButton(android.R.string.cancel, null)
        )
    }

    private fun showDialog(builder: MaterialAlertDialogBuilder) {
        dialog?.dismiss()
        dialog = builder.show()
    }

    private fun addIgnoresRow(section: PreferenceGroup) {
        val key = "ignores"
        val row = section.addRow(
            Preference(requireContext()), key, R.string.sync_settings_ignores
        )
        row.widgetLayoutResource = R.layout.preference_widget_chevron
        row.setOnPreferenceClickListener {
            val ignores = data?.ignores
            // Saving over patterns that could not be read would lose them.
            if (ignores != null && (ignores.error == null || ignores.lines.isNotEmpty())) {
                showInput(
                    key, R.string.sync_settings_ignores, R.string.sync_settings_ignores_message,
                    SyncInput.PATTERNS, ignores.lines.joinToString("\n")
                )
            }
            true
        }
        savers[key] = { text ->
            val folderId = args.target.id
            val lines = SyncSettings.patternLines(text)
            if (args.target.kind == SyncSettingsTarget.Kind.DEFAULT_FOLDER) {
                viewModel.change { setDefaultIgnores(lines) }
            } else {
                viewModel.change { setIgnores(folderId, lines) }
            }
        }
        onLoaded { data ->
            val ignores = data.ignores
            row.isVisible = ignores != null
            val count = SyncSettings.patternCount(ignores?.lines.orEmpty())
            row.summary = when {
                ignores?.error != null -> getString(R.string.sync_failed, ignores.error)
                count == 0 -> getString(R.string.sync_settings_ignores_none)
                else -> getQuantityString(R.plurals.sync_settings_patterns, count, count)
            }
        }
    }

    private fun addVersionRows() {
        val versions = addSection(R.string.sync_settings_versions)
        onLoaded { versions.isVisible = !SyncSettings.isEncrypted(it.values) }
        versions.addChoice(
            "versions_type", R.string.sync_settings_versions_type,
            choices = {
                val choices = listOf(
                    SyncSettings.VERSIONS_OFF to getString(R.string.sync_settings_versions_off),
                    SyncSettings.VERSIONS_TRASH to
                        getString(R.string.sync_settings_versions_trash),
                    SyncSettings.VERSIONS_SIMPLE to
                        getString(R.string.sync_settings_versions_simple),
                    SyncSettings.VERSIONS_STAGGERED to
                        getString(R.string.sync_settings_versions_staggered)
                )
                // A command set up on the web page is kept, but not offered here.
                if (SyncSettings.versionsType(it.values) == SyncSettings.VERSIONS_EXTERNAL) {
                    choices + (SyncSettings.VERSIONS_EXTERNAL to
                        getString(R.string.sync_settings_versions_external))
                } else {
                    choices
                }
            },
            read = { SyncSettings.versionsType(it) }
        ) { type -> change { SyncSettings.withVersionsType(it, type) } }
        versions.addVersionsNumber(
            "keep", R.string.sync_settings_versions_keep, 1..1000L,
            listOf(SyncSettings.VERSIONS_SIMPLE)
        ) { getQuantityString(R.plurals.sync_settings_versions_count, it.toInt(), it.toInt()) }
        versions.addVersionsNumber(
            "cleanoutDays", R.string.sync_settings_versions_days, 0..MAX_DAYS,
            listOf(SyncSettings.VERSIONS_TRASH, SyncSettings.VERSIONS_SIMPLE),
            R.string.sync_settings_versions_days_message
        ) { daysText(it) }
        versions.addVersionsNumber(
            "maxAge", R.string.sync_settings_versions_days, 0..MAX_DAYS,
            listOf(SyncSettings.VERSIONS_STAGGERED),
            R.string.sync_settings_versions_days_message, SyncSettings.SECONDS_PER_DAY
        ) { daysText(it) }
        val hasVersionsFolder = { folder: JSONObject ->
            SyncSettings.versionsType(folder) !in
                listOf(SyncSettings.VERSIONS_OFF, SyncSettings.VERSIONS_EXTERNAL)
        }
        versions.addInterval(
            "cleanupIntervalS", R.string.sync_settings_versions_cleanup,
            listOf(0, 3600, 43200, 86400),
            read = { it.optJSONObject("versioning")?.optLong("cleanupIntervalS") ?: 0L },
            isVisible = hasVersionsFolder
        ) { seconds ->
            change { SyncSettings.withVersionsValue(it, "cleanupIntervalS", seconds) }
        }
        versions.addText(
            "fsPath", R.string.sync_settings_versions_path,
            R.string.sync_settings_versions_path_message,
            read = { SyncSettings.versionsValue(it.values, "fsPath") },
            summary = {
                SyncSettings.versionsValue(it.values, "fsPath").ifEmpty { ".stversions" }
            },
            isVisible = { hasVersionsFolder(it.values) }
        ) { text -> change { SyncSettings.withVersionsValue(it, "fsPath", text.trim()) } }
    }

    private fun PreferenceGroup.addVersionsNumber(
        param: String,
        @StringRes titleRes: Int,
        range: LongRange,
        types: List<String>,
        @StringRes messageRes: Int = 0,
        unit: Long = 1,
        describe: (Long) -> String
    ) {
        val read = { data: SyncSettingsData ->
            (SyncSettings.versionsParam(data.values, param).toLongOrNull() ?: 0L) / unit
        }
        addText(
            param, titleRes, messageRes, SyncInput.NUMBER, range,
            read = { read(it).toString() },
            summary = { describe(read(it)) },
            isVisible = { SyncSettings.versionsType(it.values) in types }
        ) { text ->
            val value = (text.trim().toLong() * unit).toString()
            change { SyncSettings.withVersionsParam(it, param, value) }
        }
    }

    private fun daysText(days: Long): String =
        if (days == 0L) {
            getString(R.string.sync_settings_versions_forever)
        } else {
            getQuantityString(R.plurals.sync_settings_days, days.toInt(), days.toInt())
        }

    private fun addDeviceRows() {
        val general = addSection(R.string.sync_settings_general)
        general.addText(
            "name", R.string.sync_device_name,
            read = { it.values.optString("name") },
            summary = {
                it.values.optString("name").ifEmpty { SyncParser.shortId(args.target.id) }
            }
        ) { text -> changeField("name", text.trim()) }
        general.addList(
            "addresses", R.string.sync_settings_addresses,
            R.string.sync_settings_addresses_message, SyncInput.DEVICE_ADDRESSES, "dynamic"
        )

        val sharing = addSection(R.string.sync_settings_sharing)
        val isTrusted = { device: JSONObject -> !device.optBoolean("untrusted") }
        sharing.addSwitch(
            "introducer", R.string.sync_settings_introducer,
            R.string.sync_settings_introducer_summary, isTrusted
        )
        sharing.addSwitch(
            "autoAcceptFolders", R.string.sync_settings_auto_accept,
            R.string.sync_settings_auto_accept_summary, isTrusted
        )
        sharing.addSwitch(
            "untrusted", R.string.sync_settings_untrusted,
            R.string.sync_settings_untrusted_summary
        )

        val connection = addSection(R.string.sync_settings_connection)
        connection.addChoice(
            "compression", R.string.sync_settings_compression,
            choices = {
                listOf(
                    "always" to getString(R.string.sync_settings_compression_always),
                    "metadata" to getString(R.string.sync_settings_compression_metadata),
                    "never" to getString(R.string.sync_settings_compression_never)
                )
            },
            read = { it.optString("compression") }
        ) { changeField("compression", it) }
        connection.addRate("maxRecvKbps", R.string.sync_settings_max_receive)
        connection.addRate("maxSendKbps", R.string.sync_settings_max_send)
        connection.addText(
            "numConnections", R.string.sync_settings_connections,
            R.string.sync_settings_connections_message, SyncInput.NUMBER, 0..MAX_CONNECTIONS,
            read = { it.values.optLong("numConnections").coerceAtLeast(0).toString() },
            summary = {
                val count = it.values.optLong("numConnections")
                if (count <= 0) {
                    getString(R.string.sync_settings_connections_auto)
                } else {
                    count.toString()
                }
            },
            isVisible = { it.values.has("numConnections") }
        ) { text -> changeField("numConnections", text.trim().toLong()) }
        connection.addText(
            "allowedNetworks", R.string.sync_settings_networks,
            R.string.sync_settings_networks_message, SyncInput.NETWORKS,
            read = { SyncSettings.strings(it.values, "allowedNetworks").joinToString("\n") },
            summary = {
                SyncSettings.strings(it.values, "allowedNetworks").joinToString("\n")
                    .ifEmpty { getString(R.string.sync_settings_networks_any) }
            }
        ) { text ->
            changeField("allowedNetworks", JSONArray(SyncSettings.splitList(text)))
        }
    }

    private fun addOptionRows() {
        val general = addSection(R.string.sync_this_device)
        val restart = general.addRow(
            Preference(requireContext()), "restart", R.string.sync_settings_restart
        )
        restart.setSummary(R.string.sync_settings_restart_summary)
        restart.isSelectable = false
        onLoaded { restart.isVisible = it.needsRestart }
        general.addText(
            "self_name", R.string.sync_device_name,
            read = { it.self?.optString("name").orEmpty() },
            summary = { data ->
                data.self?.optString("name").orEmpty().ifEmpty {
                    SyncParser.shortId(data.self?.optString("deviceID").orEmpty())
                }
            }
        ) { text -> viewModel.change { renameSelf(text.trim()) } }

        val finding = addSection(R.string.sync_settings_finding)
        finding.addSwitch(
            "localAnnounceEnabled", R.string.sync_settings_local_discovery,
            R.string.sync_settings_local_discovery_summary
        )
        finding.addSwitch(
            "globalAnnounceEnabled", R.string.sync_settings_global_discovery,
            R.string.sync_settings_global_discovery_summary
        )
        finding.addSwitch(
            "relaysEnabled", R.string.sync_settings_relays, R.string.sync_settings_relays_summary
        )
        finding.addSwitch(
            "natEnabled", R.string.sync_settings_nat, R.string.sync_settings_nat_summary
        )

        val speed = addSection(R.string.sync_settings_speed)
        speed.addRate("maxRecvKbps", R.string.sync_settings_max_receive)
        speed.addRate("maxSendKbps", R.string.sync_settings_max_send)
        speed.addSwitch(
            "limitBandwidthInLan", R.string.sync_settings_limit_lan,
            R.string.sync_settings_limit_lan_summary
        )

        val advanced = addSection(R.string.sync_settings_advanced)
        advanced.addList(
            "listenAddresses", R.string.sync_settings_listen,
            R.string.sync_settings_listen_message, SyncInput.LISTEN_ADDRESSES, "default"
        )
        advanced.addList(
            "globalAnnounceServers", R.string.sync_settings_servers,
            R.string.sync_settings_servers_message, SyncInput.DISCOVERY_SERVERS, "default"
        )
        advanced.addSize("minHomeDiskFree", R.string.sync_settings_min_free_home)
        addUsageRow(advanced)

        addGuiRows()
        addLdapRows()
        addDefaultRows()
        addEditorRows()
    }

    /** 3 is the version of the report that is agreed to; -1 is a no. */
    private fun addUsageRow(section: PreferenceGroup) {
        val row = section.addRow(
            SwitchPreferenceCompat(requireContext()), "urAccepted", R.string.sync_settings_usage
        )
        row.setSummary(R.string.sync_settings_usage_summary)
        row.setOnPreferenceChangeListener { _, value ->
            changeField("urAccepted", if (value == true) 3 else -1)
            true
        }
        onLoaded { row.isChecked = it.values.optInt("urAccepted") > 0 }
    }

    private fun changeSection(section: String, name: String, value: Any) {
        viewModel.change { changeSection(section, JSONObject().put(name, value)) }
    }

    private fun PreferenceGroup.addSectionText(
        section: String,
        name: String,
        @StringRes titleRes: Int,
        @StringRes messageRes: Int = 0,
        read: (SyncSettingsData) -> String,
        confirmRes: Int = 0
    ) {
        addText(
            "${section}_$name", titleRes, messageRes,
            read = read,
            summary = { read(it).ifEmpty { getString(R.string.sync_settings_not_set) } }
        ) { text ->
            val save = { changeSection(section, name, text.trim()) }
            if (confirmRes == 0) {
                save()
            } else {
                showDialog(
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(titleRes)
                        .setMessage(confirmRes)
                        .setPositiveButton(android.R.string.ok) { _, _ -> save() }
                        .setNegativeButton(android.R.string.cancel, null)
                )
            }
        }
    }

    private fun addGuiRows() {
        val gui = addSection(R.string.sync_settings_gui)
        gui.addSectionText(
            "gui", "address", R.string.sync_address,
            read = { it.gui?.optString("address").orEmpty() },
            confirmRes = R.string.sync_settings_gui_address_warning
        )
        gui.addSectionText(
            "gui", "user", R.string.sync_settings_gui_user,
            read = { it.gui?.optString("user").orEmpty() }
        )
        // Only ever written: what is set is not read back.
        gui.addText(
            "gui_password", R.string.sync_settings_gui_password,
            R.string.sync_settings_gui_password_message, SyncInput.PASSWORD,
            read = { "" },
            summary = { getString(R.string.sync_settings_gui_password_summary) }
        ) { text ->
            if (text.isNotEmpty()) {
                changeSection("gui", "password", text)
            }
        }
    }

    private fun addLdapRows() {
        val ldap = addSection(R.string.sync_settings_ldap)
        ldap.addSectionText(
            "ldap", "address", R.string.sync_settings_ldap_address,
            read = { it.ldap?.optString("address").orEmpty() }
        )
        ldap.addSectionText(
            "ldap", "bindDN", R.string.sync_settings_ldap_bind,
            R.string.sync_settings_ldap_bind_message,
            read = { it.ldap?.optString("bindDN").orEmpty() }
        )
        ldap.addSectionText(
            "ldap", "searchBaseDN", R.string.sync_settings_ldap_base,
            read = { it.ldap?.optString("searchBaseDN").orEmpty() }
        )
        ldap.addSectionText(
            "ldap", "searchFilter", R.string.sync_settings_ldap_filter,
            read = { it.ldap?.optString("searchFilter").orEmpty() }
        )
    }

    private fun addDefaultRows() {
        val defaults = addSection(R.string.sync_settings_defaults)
        listOf(
            SyncSettingsTarget.Kind.DEFAULT_FOLDER to R.string.sync_settings_default_folder,
            SyncSettingsTarget.Kind.DEFAULT_DEVICE to R.string.sync_settings_default_device
        ).forEach { (kind, titleRes) ->
            val row = defaults.addRow(Preference(requireContext()), kind.name, titleRes)
            row.widgetLayoutResource = R.layout.preference_widget_chevron
            row.setOnPreferenceClickListener {
                startActivitySafe(
                    SyncSettingsActivity::class.createIntent().putArgs(
                        SyncSettingsActivity.Args(SyncSettingsTarget(kind), getString(titleRes))
                    )
                )
                true
            }
        }
    }

    /** For every setting that has no row of its own. */
    private fun addEditorRows() {
        val editor = addSection(R.string.sync_settings_editor)
        listOf(
            Triple("options", R.string.sync_settings_editor_options) { data: SyncSettingsData ->
                data.values
            },
            Triple("gui", R.string.sync_settings_gui) { data: SyncSettingsData -> data.gui },
            Triple("ldap", R.string.sync_settings_ldap) { data: SyncSettingsData -> data.ldap }
        ).forEach { (section, titleRes, read) ->
            editor.addText(
                "editor_$section", titleRes, R.string.sync_settings_editor_message,
                SyncInput.JSON,
                read = { read(it)?.toString(2)?.replace("\\/", "/").orEmpty() },
                summary = { "" }
            ) { text -> viewModel.change { changeSection(section, JSONObject(text)) } }
        }
    }

    private fun change(build: (JSONObject) -> JSONObject) {
        val target = args.target
        viewModel.change { changeSettings(target, build) }
    }

    private fun changeField(name: String, value: Any) {
        change { JSONObject().put(name, value) }
    }

    private fun onLoaded(binder: (SyncSettingsData) -> Unit) {
        binders.add(binder)
    }

    private fun addSection(@StringRes titleRes: Int): PreferenceCategory {
        val section = PreferenceCategory(requireContext())
        section.isPersistent = false
        section.isIconSpaceReserved = false
        section.layoutResource = R.layout.preference_category_ios
        section.setTitle(titleRes)
        preferenceScreen.addPreference(section)
        sections.add(section)
        return section
    }

    private fun <T : Preference> PreferenceGroup.addRow(
        row: T,
        key: String,
        @StringRes titleRes: Int
    ): T {
        row.key = key
        row.isPersistent = false
        row.isIconSpaceReserved = false
        row.isSingleLineTitle = false
        row.setTitle(titleRes)
        addPreference(row)
        return row
    }

    private fun PreferenceGroup.addSwitch(
        name: String,
        @StringRes titleRes: Int,
        @StringRes summaryRes: Int,
        isEnabled: (JSONObject) -> Boolean = { true }
    ) {
        val row = addRow(SwitchPreferenceCompat(requireContext()), name, titleRes)
        row.setSummary(summaryRes)
        row.setOnPreferenceChangeListener { _, value ->
            changeField(name, value)
            true
        }
        onLoaded {
            row.isVisible = it.values.has(name)
            row.isEnabled = isEnabled(it.values)
            row.isChecked = it.values.optBoolean(name)
        }
    }

    private fun PreferenceGroup.addChoice(
        key: String,
        @StringRes titleRes: Int,
        choices: (SyncSettingsData) -> List<Pair<String, String>>,
        read: (JSONObject) -> String,
        isEnabled: (JSONObject) -> Boolean = { true },
        isVisible: (JSONObject) -> Boolean = { true },
        save: (String) -> Unit
    ) {
        val row = addRow(ListPreference(requireContext()), key, titleRes)
        row.setDialogTitle(titleRes)
        row.widgetLayoutResource = R.layout.preference_widget_choice
        row.summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
        row.setOnPreferenceChangeListener { _, value ->
            if (value == OTHER) {
                // Asks for the value first.
                save(OTHER)
                false
            } else {
                save(value as String)
                true
            }
        }
        onLoaded { data ->
            val entries = choices(data)
            row.entries = entries.map { it.second }.toTypedArray<CharSequence>()
            row.entryValues = entries.map { it.first }.toTypedArray<CharSequence>()
            row.value = read(data.values)
            row.isEnabled = isEnabled(data.values)
            row.isVisible = isVisible(data.values)
        }
    }

    /** A choice of intervals in seconds, with room for any number of minutes. */
    private fun PreferenceGroup.addInterval(
        key: String,
        @StringRes titleRes: Int,
        presets: List<Long>,
        read: (JSONObject) -> Long,
        isVisible: (JSONObject) -> Boolean = { true },
        save: (Long) -> Unit
    ) {
        savers[key] = { text -> save(text.trim().toLong() * 60) }
        addChoice(
            key, titleRes,
            choices = { data ->
                (presets + read(data.values)).distinct().sorted()
                    .map { it.toString() to intervalText(it) } +
                    (OTHER to getString(R.string.sync_settings_other))
            },
            read = { read(it).toString() },
            isVisible = isVisible
        ) { value ->
            if (value == OTHER) {
                val seconds = data?.let { read(it.values) } ?: 0L
                val minutes = if (seconds % 60 == 0L) (seconds / 60).toString() else ""
                showInput(
                    key, titleRes, R.string.sync_settings_minutes_message, SyncInput.NUMBER,
                    minutes, 0..MAX_MINUTES
                )
            } else {
                save(value.toLong())
            }
        }
    }

    private fun intervalText(seconds: Long): String {
        if (seconds <= 0) {
            return getString(R.string.sync_settings_never)
        }
        val unit = SyncSettings.timeUnit(seconds)
        val count = (seconds / unit.seconds).toInt()
        val textRes = when (unit) {
            SyncSettings.TimeUnit.DAYS -> R.plurals.sync_settings_every_days
            SyncSettings.TimeUnit.HOURS -> R.plurals.sync_settings_every_hours
            SyncSettings.TimeUnit.MINUTES -> R.plurals.sync_settings_every_minutes
            SyncSettings.TimeUnit.SECONDS -> R.plurals.sync_settings_every_seconds
        }
        return getQuantityString(textRes, count, count)
    }

    private fun PreferenceGroup.addText(
        key: String,
        @StringRes titleRes: Int,
        @StringRes messageRes: Int = 0,
        input: SyncInput = SyncInput.TEXT,
        range: LongRange = 0..Long.MAX_VALUE,
        read: (SyncSettingsData) -> String,
        summary: (SyncSettingsData) -> String,
        isVisible: (SyncSettingsData) -> Boolean = { true },
        save: (String) -> Unit
    ) {
        val row = addRow(Preference(requireContext()), key, titleRes)
        row.widgetLayoutResource = R.layout.preference_widget_chevron
        row.setOnPreferenceClickListener {
            data?.let { showInput(key, titleRes, messageRes, input, read(it), range) }
            true
        }
        savers[key] = save
        onLoaded {
            row.summary = summary(it).ifEmpty { null }
            row.isVisible = isVisible(it)
        }
    }

    private fun PreferenceGroup.addRate(name: String, @StringRes titleRes: Int) {
        addText(
            name, titleRes, R.string.sync_settings_rate_message, SyncInput.NUMBER, 0..MAX_RATE,
            read = { it.values.optLong(name).toString() },
            summary = {
                val rate = it.values.optLong(name)
                if (rate <= 0) {
                    getString(R.string.sync_settings_no_limit)
                } else {
                    getString(R.string.sync_settings_rate, rate)
                }
            }
        ) { text -> changeField(name, text.trim().toLong()) }
    }

    private fun PreferenceGroup.addSize(name: String, @StringRes titleRes: Int) {
        val read = { data: SyncSettingsData ->
            SyncSettings.formatSize(data.values.optJSONObject(name))
        }
        addText(
            name, titleRes, R.string.sync_settings_min_free_message, SyncInput.SIZE,
            read = read, summary = read
        ) { text -> SyncSettings.parseSize(text)?.let { changeField(name, it) } }
    }

    private fun PreferenceGroup.addList(
        name: String,
        @StringRes titleRes: Int,
        @StringRes messageRes: Int,
        input: SyncInput,
        automatic: String
    ) {
        addText(
            name, titleRes, messageRes, input,
            read = { SyncSettings.strings(it.values, name).joinToString("\n") },
            summary = {
                val items = SyncSettings.strings(it.values, name)
                if (items.isEmpty() || items == listOf(automatic)) {
                    getString(R.string.sync_settings_automatic)
                } else {
                    items.joinToString("\n")
                }
            }
        ) { text ->
            val items = SyncSettings.splitList(text).ifEmpty { listOf(automatic) }
            changeField(name, JSONArray(items))
        }
    }

    private fun showInput(
        key: String,
        @StringRes titleRes: Int,
        @StringRes messageRes: Int,
        input: SyncInput,
        text: String,
        range: LongRange = 0..Long.MAX_VALUE
    ) {
        val fragmentManager = childFragmentManager
        if (fragmentManager.isStateSaved ||
            fragmentManager.findFragmentByTag(DIALOG_TAG) != null) {
            return
        }
        SyncInputDialogFragment()
            .putArgs(
                SyncInputDialogFragment.Args(
                    key, titleRes, messageRes, input, text, range.first, range.last
                )
            )
            .showNow(fragmentManager, DIALOG_TAG)
    }

    @Parcelize
    class Args(val target: SyncSettingsTarget) : ParcelableArgs

    private companion object {
        const val DIALOG_TAG = "sync_input"
        const val STATE_PICKED_PLACE = "picked_place"
        const val OTHER = "other"

        // Syncthing cuts longer intervals to a year.
        const val MAX_MINUTES = 525600L
        const val MAX_DAYS = 20000L
        const val MAX_CONNECTIONS = 128L

        // In KiB/s. Syncthing multiplies it by 1024, in 32 bits on older phones.
        const val MAX_RATE = 2000000L
    }
}
