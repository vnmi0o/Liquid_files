/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.format.DateUtils
import android.text.format.Formatter
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.children
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.util.showToast
import me.zhanghai.android.files.util.startActivitySafe
import org.json.JSONObject
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle

/** Syncthing's times carry their zone; this shows them in the reader's form. */
internal fun formatTime(time: String): String =
    try {
        OffsetDateTime.parse(time).atZoneSameInstant(java.time.ZoneId.systemDefault())
            .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
    } catch (e: DateTimeParseException) {
        time
    }

private fun SyncPageFragment.size(bytes: Long): String =
    Formatter.formatShortFileSize(requireContext(), bytes)

internal fun SyncPageFragment.stateText(state: SyncFolderState): String =
    getString(
        when (state) {
            SyncFolderState.PAUSED -> R.string.sync_paused
            SyncFolderState.UP_TO_DATE -> R.string.sync_up_to_date
            SyncFolderState.OUT_OF_SYNC -> R.string.sync_out_of_sync
            SyncFolderState.SCANNING -> R.string.sync_scanning
            SyncFolderState.SYNCING -> R.string.sync_syncing_now
            SyncFolderState.FAILED -> R.string.sync_has_errors
            SyncFolderState.UNKNOWN -> R.string.sync_unknown
        }
    )

class SyncFolderPageFragment : SyncPageFragment() {
    private class Data(
        val folder: SyncFolder,
        val status: SyncFolderStatus?,
        val versioned: Boolean,
        val errors: List<SyncItemError>,
        val needed: List<SyncNeededFile>
    )

    override fun createCards() {
        addCard("status")
        addCard("actions")
        addCard("errors", R.string.sync_errors)
        addCard("needed", R.string.sync_still_needed)
    }

    override suspend fun refresh() {
        val id = page.id
        val data = read {
            val json = get("config/folders/${SyncClient.encode(id)}")
            val folder = SyncParser.folders("[$json]").first()
            val status = if (folder.paused) null else folderStatus(id)
            val failed = status != null && (status.failedItems > 0 || status.error.isNotEmpty())
            val waiting = status != null && (status.needItems > 0 || status.needBytes > 0)
            Data(
                folder, status,
                SyncSettings.versionsType(JSONObject(json)).isNotEmpty(),
                if (failed) folderErrors(id) else emptyList(),
                if (waiting) needed(id) else emptyList()
            )
        }
        val folder = data.folder
        val status = data.status
        activityOfPage.setTitles(folder.name, null)

        val state = SyncParser.folderState(folder, status)
        val statusRows = mutableListOf(
            SyncRow(
                "state", stateText(state),
                status?.let { "${SyncParser.percent(it)}% · ${size(it.globalBytes)}" }.orEmpty()
            ),
            SyncRow("path", getString(R.string.sync_folder_path), shortPath(folder.path))
        )
        if (status != null && (status.needItems > 0 || status.needBytes > 0)) {
            statusRows += SyncRow(
                "need", getString(R.string.sync_still_needed),
                resources.getQuantityString(
                    R.plurals.sync_items_and_size, status.needItems.toInt(), status.needItems,
                    size(status.needBytes)
                )
            )
        }
        bindCard("status", statusRows)

        val actions = mutableListOf<SyncRow>()
        fun action(key: String, title: Int, onClick: () -> Unit) {
            actions += SyncRow(key, getString(title)) { onClick() }
        }
        if (!folder.paused) {
            action("rescan", R.string.sync_rescan) {
                lifecycleScope.launch {
                    try {
                        read { scan(folder.id) }
                    } catch (e: Exception) {
                        showToast(describe(e))
                    }
                }
            }
        }
        action("pause", if (folder.paused) R.string.sync_resume else R.string.sync_pause) {
            perform({ setFolderPaused(folder.id, !folder.paused) })
        }
        if (folder.type == "sendonly" && status != null &&
            (status.needItems > 0 || status.needBytes > 0)) {
            action("override", R.string.sync_override) {
                confirm(R.string.sync_override, getString(R.string.sync_override_message)) {
                    perform({ override(folder.id) })
                }
            }
        }
        if ((folder.type == "receiveonly" || folder.type == "receiveencrypted") &&
            status != null && status.localChanges > 0) {
            action("revert", R.string.sync_revert) {
                confirm(
                    R.string.sync_revert,
                    resources.getQuantityString(
                        R.plurals.sync_revert_message, status.localChanges.toInt(),
                        status.localChanges
                    )
                ) { perform({ revert(folder.id) }) }
            }
        }
        if (data.versioned) {
            action("versions", R.string.sync_restore_versions) {
                openPage(SyncPage.Kind.VERSIONS, folder.id, folder.name)
            }
        }
        action("settings", R.string.sync_settings) {
            openSettings(SyncSettingsTarget.Kind.FOLDER, folder.id, folder.name)
        }
        bindCard("actions", actions)

        val errors = listOfNotNull(
            status?.error?.ifEmpty { null }?.let {
                SyncRow("folder", folder.name, it, subtitleLines = 6)
            }
        ) + data.errors.map { SyncRow("e ${it.path}", it.path, it.error, subtitleLines = 4) }
        bindCard("errors", errors)
        bindCard("needed", data.needed.map { SyncRow("n ${it.name}", it.name, size(it.size)) })
    }
}

class SyncDevicePageFragment : SyncPageFragment() {
    private class Shared(
        val folder: SyncFolder,
        val completion: SyncCompletion,
        val needed: List<SyncNeededFile>
    )

    private class Data(
        val device: JSONObject,
        val connection: SyncConnection?,
        val lastSeen: String?,
        val completion: SyncCompletion,
        val shared: List<Shared>
    )

    private val sizes = mutableMapOf<String, Long>()
    private lateinit var tracker: SyncTransferTracker
    private lateinit var transferCard: ViewGroup

    /** Folders that are shared with this device. */
    private var folderIds = emptySet<String>()

    private var counters: SyncCounters? = null
    private var speed = 0L to 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tracker = SyncTransferTracker { device, folder, name ->
            sizes["$device\u0000$folder\u0000$name"]
        }
    }

    override fun createCards() {
        addCard("status")
        transferCard = addCard("transfers", R.string.sync_transfers)
        addCard("folders", R.string.sync_shared_folders)
        addCard("needed", R.string.sync_still_needed)
        addCard("actions")
    }

    override suspend fun follow() {
        coroutineScope {
            launch { followTransfers() }
            launch { followSpeed() }
            super.follow()
        }
    }

    private suspend fun followSpeed() {
        while (true) {
            try {
                val connections = read { connections() }
                val device = connections.devices[page.id]
                if (device != null) {
                    val now = SyncCounters(
                        device.inBytes, device.outBytes, connections.total.timeMillis
                    )
                    // Seen from this device: what it takes in is what that one sends.
                    speed = now.rates(counters)
                    counters = now
                    bindStatusSpeed(device.connected)
                }
            } catch (e: SyncException) {
                // The main loop says what is wrong.
            }
            delay(SPEED_MILLIS)
        }
    }

    private suspend fun followTransfers() {
        var since = -1L
        while (true) {
            try {
                if (since < 0) {
                    since = waiting { transferEvents(0, 0, 1) }.lastOrNull()?.id ?: 0L
                }
                val last = since
                val events = waiting { transferEvents(last, POLL_SECONDS, 0) }
                if (events.isEmpty()) {
                    continue
                }
                since = events.last().id
                readSizes(events)
                val finished = tracker.apply(events)
                bindTransfers(finished)
            } catch (e: SyncException) {
                since = -1
                delay(RETRY_MILLIS)
            }
        }
    }

    /** Uploads only name blocks; the size of a file comes from what the device still needs. */
    private suspend fun readSizes(events: List<SyncEvent>) {
        for (event in events) {
            val data = event.data ?: continue
            if (event.type != "RemoteDownloadProgress" || data.optString("device") != page.id) {
                continue
            }
            val folder = data.optString("folder")
            val state = data.optJSONObject("state") ?: continue
            val unknown = state.keys().asSequence()
                .any { "${page.id}\u0000$folder\u0000$it" !in sizes }
            if (unknown) {
                read { neededBy(folder, page.id) }.forEach {
                    sizes["${page.id}\u0000$folder\u0000${it.name}"] = it.size
                }
            }
        }
    }

    private fun bindTransfers(finished: List<SyncTransfer>) {
        if (view == null) {
            return
        }
        val views = transferCard.children.filterIsInstance<SyncTransferView>()
            .associateBy { it.tag as String }
        for (transfer in finished) {
            views[transfer.key]?.let { view ->
                view.finish {
                    transferCard.removeView(view)
                    showCard("transfers", transferCard.childCount > 0)
                }
            }
        }
        val done = finished.map { it.key }.toSet()
        val current = tracker.current.filter {
            if (it.device == null) it.folder in folderIds else it.device == page.id
        }
        val keys = current.map { it.key }.toSet()
        views.filter { (key, view) -> key !in keys && key !in done && !view.isFinishing }.values
            .forEach { transferCard.removeView(it) }
        for (transfer in current) {
            val view = views[transfer.key] ?: SyncTransferView(requireContext()).also {
                it.tag = transfer.key
                transferCard.addView(it)
            }
            view.update(
                transfer.name,
                getString(
                    if (transfer.device == null) R.string.sync_receiving else R.string.sync_sending
                ),
                transfer.fraction
            )
        }
        showCard("transfers", transferCard.childCount > 0)
    }

    private var statusRows = emptyList<SyncRow>()

    private fun bindStatusSpeed(connected: Boolean) {
        if (view == null || statusRows.isEmpty()) {
            return
        }
        val speedRow = if (connected) {
            SyncRow(
                "speed", getString(R.string.sync_speed),
                getString(R.string.sync_speed_value, size(speed.first), size(speed.second))
            )
        } else {
            null
        }
        // Speed goes below the state and, when there is one, the progress.
        val head = statusRows.count { it.key == "state" || it.key == "progress" }
        bindCard(
            "status", statusRows.take(head) + listOfNotNull(speedRow) + statusRows.drop(head)
        )
    }

    private fun left(completion: SyncCompletion): String =
        resources.getQuantityString(
            R.plurals.sync_percent_left, completion.needItems.toInt(), completion.percent,
            completion.needItems, size(completion.needBytes)
        )

    override suspend fun refresh() {
        val id = page.id
        val data = read {
            val folders = SyncParser.folders(get("config/folders"))
                .filter { id in it.deviceIds }
            val connection = connections().devices[id]
            val shared = folders.map { folder ->
                // Syncthing has no answer for a folder that is paused here.
                val completion = try {
                    completion(folder.id, id)
                } catch (e: SyncException) {
                    if (e.kind != SyncException.Kind.FAILED) {
                        throw e
                    }
                    SyncCompletion(0, 0, 0, "paused")
                }
                val waiting = connection?.connected == true && completion.needItems > 0
                Shared(
                    folder, completion,
                    if (waiting) neededBy(folder.id, id) else emptyList()
                )
            }
            Data(
                JSONObject(get("config/devices/${SyncClient.encode(id)}")), connection,
                lastSeen()[id], completion(device = id), shared
            )
        }
        folderIds = data.shared.map { it.folder.id }.toSet()
        for (shared in data.shared) {
            for (file in shared.needed) {
                sizes["$id\u0000${shared.folder.id}\u0000${file.name}"] = file.size
            }
        }
        val name = data.device.optString("name").ifEmpty { SyncParser.shortId(id) }
        activityOfPage.setTitles(name, null)
        val connected = data.connection?.connected == true
        val paused = data.device.optBoolean("paused")

        val status = mutableListOf(
            SyncRow(
                "state",
                getString(
                    when {
                        paused -> R.string.sync_paused
                        connected -> R.string.sync_connected
                        else -> R.string.sync_disconnected
                    }
                ),
                if (connected) {
                    data.connection?.type.orEmpty()
                } else {
                    data.lastSeen?.let { getString(R.string.sync_last_seen, formatTime(it)) }
                        ?: getString(R.string.sync_never_seen)
                }
            )
        )
        // With every shared folder paused or none at all, Syncthing reports a meaningless 0%.
        if (data.shared.any { it.completion.remoteState != "paused" }) {
            status += SyncRow(
                "progress", getString(R.string.sync_progress),
                if (data.completion.needBytes > 0 || data.completion.needItems > 0) {
                    left(data.completion)
                } else {
                    "${data.completion.percent}%"
                }
            )
        }
        val connection = data.connection
        if (connection != null && connected) {
            status += SyncRow("address", getString(R.string.sync_address), connection.address)
            status += SyncRow(
                "crypto", getString(R.string.sync_encryption), connection.crypto,
                subtitleLines = 2
            )
            status += SyncRow(
                "version", getString(R.string.sync_version), connection.version
            )
        }
        statusRows = status
        bindStatusSpeed(connected)
        if (!connected) {
            bindCard("status", status)
        }

        bindCard(
            "folders",
            data.shared.map {
                val percent = "${it.completion.percent}%"
                val text = when {
                    it.completion.remoteState == "notSharing" ->
                        getString(R.string.sync_not_accepted)
                    it.completion.remoteState == "paused" -> getString(R.string.sync_paused)
                    it.completion.needItems > 0 -> left(it.completion)
                    else -> percent
                }
                SyncRow(
                    "f ${it.folder.id}", it.folder.name, text,
                    R.drawable.directory_icon_white_24dp
                ) { _ -> openPage(SyncPage.Kind.FOLDER, it.folder.id, it.folder.name) }
            }
        )
        bindCard(
            "needed",
            data.shared.flatMap { shared ->
                shared.needed.map {
                    SyncRow(
                        "n ${shared.folder.id} ${it.name}", it.name,
                        "${shared.folder.name} · ${size(it.size)}"
                    )
                }
            }.take(MAX_NEEDED)
        )
        bindCard(
            "actions",
            listOf(
                SyncRow(
                    "pause",
                    getString(if (paused) R.string.sync_resume else R.string.sync_pause)
                ) { perform({ setDevicePaused(id, !paused) }) },
                SyncRow("settings", getString(R.string.sync_settings)) {
                    openSettings(SyncSettingsTarget.Kind.DEVICE, id, name)
                }
            )
        )
    }

    private companion object {
        const val SPEED_MILLIS = 2000L
        const val MAX_NEEDED = 100
    }
}

private fun SyncClient.transferEvents(since: Long, timeoutSeconds: Int, limit: Int) =
    events(since, timeoutSeconds, limit, SyncTransferTracker.TYPES)

class SyncActivityPageFragment : SyncPageFragment() {
    override fun createCards() {
        addCard("errors", R.string.sync_errors)
        addCard("more")
        addCard("changes", R.string.sync_recent_changes)
    }

    override suspend fun refresh() {
        val (errors, changes) = read { recentErrors() to recentChanges() }
        val errorRows = errors.mapIndexed { index, error ->
            SyncRow("e $index ${error.time}", formatTime(error.time), error.text, subtitleLines = 5)
        }
        bindCard(
            "errors",
            if (errorRows.isEmpty()) {
                emptyList()
            } else {
                listOf(
                    SyncRow("clear", getString(R.string.sync_clear_errors)) {
                        perform({ clearErrors() })
                    }
                ) + errorRows
            }
        )
        bindCard(
            "more",
            listOf(
                SyncRow("log", getString(R.string.sync_logs)) {
                    openPage(SyncPage.Kind.LOG, "", getString(R.string.sync_logs))
                },
                SyncRow("about", getString(R.string.sync_about)) {
                    openPage(SyncPage.Kind.ABOUT, "", getString(R.string.sync_about))
                }
            )
        )
        bindCard(
            "changes",
            changes.mapIndexed { index, change ->
                val where = getString(
                    if (change.remote) R.string.sync_change_remote else R.string.sync_change_local
                )
                SyncRow(
                    "c $index ${change.time} ${change.path}", change.path,
                    listOf(change.action, where, change.modifiedBy, formatTime(change.time))
                        .filter { it.isNotEmpty() }.joinToString(" · "),
                    subtitleLines = 2
                )
            }.ifEmpty { listOf(SyncRow("none", getString(R.string.sync_no_changes))) }
        )
    }
}

class SyncLogPageFragment : SyncPageFragment() {
    private lateinit var text: TextView

    override fun createCards() {
        addCard("levels")
        val card = addCard("log")
        text = TextView(card.context).apply {
            setTextColor(card.context.getColor(R.color.ios_label_primary))
            textSize = 12f
            setTextIsSelectable(true)
            val padding = dp(16)
            updatePadding(padding, padding, padding, padding)
        }
        card.addView(text)
    }

    override suspend fun follow() {
        while (true) {
            try {
                load()
            } catch (e: Exception) {
                showToast(describe(e))
            }
            delay(RETRY_MILLIS)
        }
    }

    override suspend fun refresh() {
        val lines = read { log() }
        bindCard(
            "levels",
            listOf(SyncRow("levels", getString(R.string.sync_log_levels)) { askFacility() })
        )
        val joined = lines.take(MAX_LINES)
            .joinToString("\n\n") { "${formatTime(it.time)}  ${it.text}" }
        // Unchanged text keeps the selection.
        if (text.text.toString() != joined) {
            text.text = joined
        }
        showCard("log", joined.isNotEmpty())
    }

    private fun askFacility() {
        viewLifecycleOwner.lifecycleScope.launch {
            val levels = try {
                read { logLevels() }
            } catch (e: Exception) {
                showToast(describe(e))
                return@launch
            }
            val names = levels.keys.toList()
            showDialog(
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.sync_log_levels)
                    .setItems(
                        names.map<String, CharSequence> { "$it: ${levels[it]}" }.toTypedArray()
                    ) { _, index -> askLevel(names[index], levels.getValue(names[index])) }
                    .setNegativeButton(android.R.string.cancel, null)
            )
        }
    }

    private fun askLevel(facility: String, level: String) {
        val choices = arrayOf("DEBUG", "INFO", "WARN", "ERROR")
        showDialog(
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(facility)
                .setSingleChoiceItems(
                    choices.map<String, CharSequence> { it }.toTypedArray(),
                    choices.indexOf(level)
                ) { dialog, index ->
                    dialog.dismiss()
                    perform({ setLogLevel(facility, choices[index]) })
                }
                .setNegativeButton(android.R.string.cancel, null)
        )
    }

    private companion object {
        const val MAX_LINES = 200
    }
}

class SyncAboutPageFragment : SyncPageFragment() {
    private val saveBundle =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) {
            if (it != null) {
                writeBundle(it)
            }
        }

    override fun createCards() {
        addCard("about")
        addCard("actions")
        addCard("discovery", R.string.sync_discovery)
        addCard("listeners", R.string.sync_listeners)
    }

    override suspend fun refresh() {
        val (version, system, paths) = read { Triple(version(), system(), paths()) }
        bindCard(
            "about",
            listOf(
                SyncRow(
                    "version", getString(R.string.sync_version),
                    "${version.optString("version")} · ${version.optString("os")} " +
                        version.optString("arch")
                ),
                SyncRow(
                    "uptime", getString(R.string.sync_uptime),
                    DateUtils.formatElapsedTime(system.uptimeSeconds)
                ),
                SyncRow(
                    "config", getString(R.string.sync_config_path), paths.optString("config"),
                    subtitleLines = 3
                ),
                SyncRow(
                    "database", getString(R.string.sync_database_path),
                    paths.optString("database"), subtitleLines = 3
                )
            )
        )
        bindCard(
            "actions",
            listOf(
                SyncRow("upgrade", getString(R.string.sync_upgrade)) { checkUpgrade() },
                SyncRow("bundle", getString(R.string.sync_support_bundle)) {
                    saveBundle.launch("syncthing-support.zip")
                },
                SyncRow("web", getString(R.string.sync_open_web)) { openWebPage() },
                SyncRow("restart", getString(R.string.sync_restart)) {
                    confirm(R.string.sync_restart, getString(R.string.sync_restart_message)) {
                        perform({ restart() })
                    }
                },
                SyncRow("shutdown", getString(R.string.sync_shutdown)) {
                    confirm(R.string.sync_shutdown, getString(R.string.sync_shutdown_message)) {
                        perform({ shutdown() })
                    }
                }
            )
        )
        bindCard("discovery", services("d", system.discovery))
        bindCard("listeners", services("l", system.listeners))
    }

    private fun services(prefix: String, services: List<SyncServiceState>) =
        services.map {
            SyncRow(
                "$prefix ${it.name}", it.name, it.error ?: getString(R.string.sync_working),
                subtitleLines = 3
            )
        }

    private fun checkUpgrade() {
        viewLifecycleOwner.lifecycleScope.launch {
            val latest = try {
                read { upgradeAvailable() }
            } catch (e: Exception) {
                // Versions that come with an app cannot upgrade themselves.
                showToast(describe(e))
                return@launch
            }
            if (latest == null) {
                showToast(R.string.sync_up_to_date)
            } else {
                confirm(
                    R.string.sync_upgrade, getString(R.string.sync_upgrade_message, latest)
                ) { perform({ upgrade() }) }
            }
        }
    }

    private fun writeBundle(uri: Uri) {
        val resolver = requireContext().applicationContext.contentResolver
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val bytes = read { supportBundle() }
                withContext(Dispatchers.IO) {
                    resolver.openOutputStream(uri)!!.use { it.write(bytes) }
                }
                showToast(R.string.sync_saved)
            } catch (e: Exception) {
                showToast(describe(e))
            }
        }
    }

    private fun openWebPage() {
        val scheme = if (client.config.plain) "http" else "https"
        startActivitySafe(
            Intent(Intent.ACTION_VIEW, Uri.parse("$scheme://${client.config.address}/"))
        )
    }
}

class SyncVersionsPageFragment : SyncPageFragment() {
    private var versions = emptyMap<String, List<SyncOldVersion>>()

    override fun createCards() {
        addCard("versions")
    }

    // Listing walks the whole versions folder, so it is not repeated with every event.
    override suspend fun follow() {
        try {
            load()
        } catch (e: Exception) {
            showToast(describe(e))
        }
    }

    override suspend fun refresh() {
        versions = read { oldVersions(page.id) }
        bindCard(
            "versions",
            versions.entries.take(MAX_FILES).map { (path, list) ->
                SyncRow(
                    path, path,
                    resources.getQuantityString(
                        R.plurals.sync_version_count, list.size, list.size
                    )
                ) { askVersion(path) }
            }.ifEmpty { listOf(SyncRow("none", getString(R.string.sync_no_versions))) }
        )
    }

    private fun askVersion(path: String) {
        val list = versions[path] ?: return
        val names = list.map<SyncOldVersion, CharSequence> {
            "${formatTime(it.versionTime)} · " +
                Formatter.formatShortFileSize(requireContext(), it.size)
        }
        showDialog(
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(path)
                .setItems(names.toTypedArray()) { _, index -> confirmRestore(list[index]) }
                .setNegativeButton(android.R.string.cancel, null)
        )
    }

    private fun confirmRestore(version: SyncOldVersion) {
        confirm(
            R.string.sync_restore,
            getString(R.string.sync_restore_message, version.path, formatTime(version.versionTime))
        ) {
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val failures = read { restore(page.id, listOf(version)) }
                    showToast(
                        failures.firstOrNull() ?: getString(R.string.sync_restored)
                    )
                    load()
                } catch (e: Exception) {
                    showToast(describe(e))
                }
            }
        }
    }

    private companion object {
        const val MAX_FILES = 500
    }
}
