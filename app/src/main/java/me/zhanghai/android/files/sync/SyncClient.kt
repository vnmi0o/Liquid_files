/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.annotation.SuppressLint
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.time.Instant
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.X509TrustManager

/**
 * How to reach the Syncthing on this device. [certificate] is the fingerprint seen on the first
 * connection; [plain] means that it serves HTTP without TLS.
 */
data class SyncConfig(
    val address: String,
    val apiKey: String,
    val certificate: String? = null,
    val plain: Boolean = false
)

open class SyncException(val kind: Kind, message: String? = null, cause: Throwable? = null) :
    IOException(message, cause) {
    enum class Kind { UNREACHABLE, BAD_KEY, CERTIFICATE, FAILED }
}

object SyncNewFolders {
    /** A folder as Syncthing's defaults make it, at [path] on this device. */
    fun create(defaults: String, id: String, label: String, path: String): JSONObject {
        val folder = JSONObject(defaults).put("id", id).put("label", label).put("path", path)
        // Android's shared storage keeps no permissions, and trying to set them only fails.
        if (listOf("/storage/", "/sdcard/", "/mnt/").any { path.startsWith(it) }) {
            folder.put("ignorePerms", true)
        }
        return folder
    }
}

object SyncKeys {
    /** Anything else cannot go into a header. */
    fun isValid(key: String): Boolean = key.isNotEmpty() && key.all { it in '!'..'~' }
}

object SyncAddresses {
    const val DEFAULT = "127.0.0.1:8384"

    private val PATTERN = Regex("""^(127\.0\.0\.1|localhost|\[::1]):(\d{1,5})$""")

    /**
     * Only this device is accepted: the key is not to be sent over a network, and the certificate
     * is trusted as first seen, which is only reasonable for a local server.
     */
    fun normalize(text: String): String? {
        var address = text.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')
        if (address.isEmpty()) {
            return DEFAULT
        }
        if (address.all { it.isDigit() }) {
            address = "127.0.0.1:$address"
        }
        val port = PATTERN.matchEntire(address)?.groupValues?.get(2)?.toInt() ?: return null
        return address.takeIf { port in 1..65535 }
    }
}

/** The parts of Syncthing's REST API that the Sync screen uses. All calls block. */
class SyncClient(config: SyncConfig) {
    var config = config
        private set

    private var seenCertificate: String? = null

    private val socketFactory by lazy {
        val trustManager = @SuppressLint("CustomX509TrustManager")
        object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
                throw CertificateException()
            }

            // Runs during the handshake, so the key is never sent to a certificate that changed.
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                val fingerprint = MessageDigest.getInstance("SHA-256")
                    .digest(chain[0].encoded)
                    .joinToString("") { "%02x".format(it) }
                val expected = this@SyncClient.config.certificate
                if (expected != null && expected != fingerprint) {
                    throw CertificateChanged()
                }
                seenCertificate = fingerprint
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }
        SSLContext.getInstance("TLS")
            .apply { init(null, arrayOf(trustManager), SecureRandom()) }
            .socketFactory
    }

    private class CertificateChanged : CertificateException()

    /** Finds out how the server answers, and remembers it in [config]. */
    fun connect(): String {
        val myId = try {
            myId()
        } catch (e: SyncException) {
            val spokeNoTls = generateSequence<Throwable>(e) { it.cause }.any { it is SSLException }
            if (!spokeNoTls || e.kind != SyncException.Kind.UNREACHABLE ||
                config.certificate != null) {
                throw e
            }
            config = config.copy(plain = true)
            myId()
        }
        if (!config.plain) {
            config = config.copy(certificate = seenCertificate ?: config.certificate)
        }
        return myId
    }

    private fun myId(): String = JSONObject(get("system/status")).getString("myID")

    /**
     * Reads what [update] asks for and takes the rest from [previous]; everything without them.
     * db/status is costly, so a folder is only asked for if nothing is known about it.
     */
    fun overview(previous: SyncOverview? = null, update: SyncUpdate? = null): SyncOverview {
        val old = if (update != null) previous else null
        val myId = old?.myId ?: myId()
        val config = old == null || update!!.config
        val folders = if (config) SyncParser.folders(get("config/folders")) else old!!.folders
        val statuses = folders.filterNot { it.paused }.mapNotNull { folder ->
            val known = if (old == null) null else update!!.statuses[folder.id]
                ?.takeIf { folder.id !in update.stale }
            (known ?: folderStatus(folder.id))?.let { folder.id to it }
        }.toMap()
        val devices = if (config || update!!.connections) {
            SyncParser.devices(get("config/devices"), get("system/connections"), myId)
        } else {
            old!!.devices
        }
        val pending = config || update!!.pending
        return SyncOverview(
            myId,
            folders,
            statuses,
            devices,
            if (pending) pendingDevices() else old!!.pendingDevices,
            if (pending) pendingFolders() else old!!.pendingFolders
        )
    }

    internal fun folderStatus(id: String): SyncFolderStatus? =
        try {
            SyncParser.folderStatus(get("db/status?folder=${encode(id)}"))
        } catch (e: SyncException) {
            // The folder may have just gone; the rest can still be shown.
            if (e.kind != SyncException.Kind.FAILED) {
                throw e
            }
            null
        }

    private fun pendingDevices() = SyncParser.pendingDevices(get("cluster/pending/devices"))

    private fun pendingFolders() = SyncParser.pendingFolders(get("cluster/pending/folders"))

    fun pendingCount(): Int = pendingDevices().size + pendingFolders().size

    /** Changes when Syncthing restarts, and with it the numbering of its events. */
    fun startTime(): String = JSONObject(get("system/status")).optString("startTime")

    /** Blocks until something happens after [since], for [timeoutSeconds] at the most. */
    fun events(
        since: Long,
        timeoutSeconds: Int,
        limit: Int = 0,
        types: String = SyncEvents.TYPES
    ): List<SyncEvent> =
        SyncEvents.read(
            request(
                "GET",
                "events?events=$types&since=$since&timeout=$timeoutSeconds" +
                    if (limit > 0) "&limit=$limit" else "",
                readTimeout = timeoutSeconds * 1000 + READ_TIMEOUT_MILLIS
            )
        )

    fun folderErrors(id: String): List<SyncItemError> {
        val errors = JSONObject(get("folder/errors?folder=${encode(id)}&page=1&perpage=20"))
            .optJSONArray("errors") ?: return emptyList()
        return List(errors.length()) {
            val error = errors.getJSONObject(it)
            SyncItemError(error.optString("path"), error.optString("error"))
        }
    }

    fun setFolderPaused(id: String, paused: Boolean) {
        send("PATCH", "config/folders/${encode(id)}", JSONObject().put("paused", paused))
    }

    fun setDevicePaused(id: String, paused: Boolean) {
        send("PATCH", "config/devices/${encode(id)}", JSONObject().put("paused", paused))
    }

    /** Syncthing answers only once the scan is over. */
    fun scan(folderId: String) {
        request("POST", "db/scan?folder=${encode(folderId)}", readTimeout = SCAN_TIMEOUT_MILLIS)
    }

    fun removeFolder(id: String) {
        request("DELETE", "config/folders/${encode(id)}")
    }

    fun removeDevice(id: String) {
        request("DELETE", "config/devices/${encode(id)}")
    }

    /** Returns the ID in its usual form, or null if it is not a device ID. */
    fun checkDeviceId(id: String): String? =
        JSONObject(get("svc/deviceid?id=${encode(id)}")).optString("id").ifEmpty { null }

    /** False if it is there already, as adding would reset all of its settings. */
    fun addDevice(id: String, name: String): Boolean {
        if (get("config/devices").let { JSONArray(it) }.let { devices ->
                (0 until devices.length()).any { devices.getJSONObject(it).getString("deviceID") == id }
            }) {
            return false
        }
        val device = JSONObject(get("config/defaults/device"))
            .put("deviceID", id)
            .put("name", name)
        send("POST", "config/devices", device)
        return true
    }

    /** False if the ID is taken, as adding would replace that folder. */
    fun addFolder(
        id: String,
        label: String,
        path: String,
        deviceIds: Collection<String>,
        receiveEncrypted: Boolean = false,
        passwords: Map<String, String> = emptyMap()
    ): Boolean {
        if (SyncParser.folders(get("config/folders")).any { it.id == id }) {
            return false
        }
        val folder = SyncNewFolders.create(get("config/defaults/folder"), id, label, path)
        folder.put("devices", SyncParser.sharedDevices(folder.toString(), deviceIds, passwords))
        if (receiveEncrypted) {
            folder.put("type", "receiveencrypted")
        }
        send("POST", "config/folders", folder)
        return true
    }

    /** Only the named devices change, as others may have been added since the screen was read. */
    fun changeFolderDevices(
        id: String,
        add: Collection<String>,
        remove: Collection<String>,
        passwords: Map<String, String> = emptyMap()
    ) {
        val path = "config/folders/${encode(id)}"
        val folder = get(path)
        val deviceIds = (SyncParser.deviceIds(folder) - remove.toSet() + add).distinct()
        val shared = SyncParser.sharedDevices(folder, deviceIds, passwords)
        send("PATCH", path, JSONObject().put("devices", shared))
    }

    /**
     * Adds to Syncthing's ignored devices, which only the whole configuration can change. It holds
     * secrets, so an answer about it is not passed on: [failure] is said instead.
     */
    fun ignoreDevice(id: String, name: String, failure: String) {
        changeConfig(failure) {
            SyncIgnoreLists.addDevice(it, id, name, Instant.now().toString())
        }
        forgetPending("devices?device=${encode(id)}")
    }

    fun ignoreFolder(folderId: String, label: String, deviceId: String) {
        val path = "config/devices/${encode(deviceId)}"
        val folders = SyncIgnoreLists.addFolder(
            get(path), folderId, label, Instant.now().toString()
        )
        if (folders != null) {
            send("PATCH", path, JSONObject().put("ignoredFolders", folders))
        }
        forgetPending("folders?folder=${encode(folderId)}&device=${encode(deviceId)}")
    }

    /** The configuration holds secrets, and a parser's message can quote all of its input. */
    private fun <T> parseConfig(failure: String, parse: () -> T): T =
        try {
            parse()
        } catch (e: JSONException) {
            throw SyncException(SyncException.Kind.FAILED, failure)
        }

    fun ignored(failure: String): List<SyncIgnoredRequest> {
        val config = get("config")
        return parseConfig(failure) { parseIgnored(config) }
    }

    private fun parseIgnored(config: String): List<SyncIgnoredRequest> {
        val devices = SyncIgnoreLists.devices(config).map {
            val id = it.getString("deviceID")
            SyncIgnoredRequest(id, null, it.optString("name").ifEmpty { SyncParser.shortId(id) })
        }
        val peers = JSONObject(config).getJSONArray("devices")
        return devices + (0 until peers.length()).flatMap { index ->
            val device = peers.getJSONObject(index)
            SyncIgnoreLists.folders(device.toString()).map {
                SyncIgnoredRequest(
                    device.getString("deviceID"), it.getString("id"),
                    it.optString("label").ifEmpty { it.getString("id") }
                )
            }
        }
    }

    fun stopIgnoring(ignored: SyncIgnoredRequest, failure: String) {
        val folderId = ignored.folderId
        if (folderId == null) {
            changeConfig(failure) { SyncIgnoreLists.removeDevice(it, ignored.deviceId) }
        } else {
            val path = "config/devices/${encode(ignored.deviceId)}"
            val folders = SyncIgnoreLists.removeFolder(get(path), folderId)
            send("PATCH", path, JSONObject().put("ignoredFolders", folders))
        }
    }

    private fun changeConfig(failure: String, change: (JSONObject) -> Boolean) {
        val text = get("config")
        val config = parseConfig(failure) { JSONObject(text) }
        if (!parseConfig(failure) { change(config) }) {
            return
        }
        try {
            send("PUT", "config", config)
        } catch (e: SyncException) {
            if (e.kind != SyncException.Kind.FAILED) {
                throw e
            }
            throw SyncException(SyncException.Kind.FAILED, failure)
        }
    }

    /** It is ignored by now, so a request that stays listed for a while does no harm. */
    private fun forgetPending(query: String) {
        try {
            request("DELETE", "cluster/pending/$query")
        } catch (e: SyncException) {
            if (e.kind != SyncException.Kind.FAILED) {
                throw e
            }
        }
    }

    internal fun get(path: String): String = request("GET", path)

    internal fun send(method: String, path: String, body: JSONObject) {
        request(method, path, body.toString())
    }

    internal fun request(
        method: String,
        path: String,
        body: String? = null,
        readTimeout: Int = READ_TIMEOUT_MILLIS
    ): String = transfer(method, "rest/$path", body, readTimeout).toString(Charsets.UTF_8)

    /** For answers that are not text. [path] is from the root of the server. */
    internal fun bytes(path: String, readTimeout: Int = READ_TIMEOUT_MILLIS): ByteArray =
        transfer("GET", path, null, readTimeout)

    private fun transfer(
        method: String,
        path: String,
        body: String?,
        readTimeout: Int
    ): ByteArray {
        val scheme = if (config.plain) "http" else "https"
        try {
            val url = URL("$scheme://${config.address}/$path")
            val connection = url.openConnection(Proxy.NO_PROXY) as HttpURLConnection
            try {
                if (connection is HttpsURLConnection) {
                    connection.sslSocketFactory = socketFactory
                    // The certificate is pinned instead; it does not name localhost.
                    connection.setHostnameVerifier { _, _ -> true }
                }
                connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
                connection.readTimeout = readTimeout
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.requestMethod = method
                connection.setRequestProperty("X-API-Key", config.apiKey)
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.use { it.write(body.toByteArray()) }
                }
                val code = connection.responseCode
                if (code == HttpURLConnection.HTTP_FORBIDDEN ||
                    code == HttpURLConnection.HTTP_UNAUTHORIZED) {
                    throw SyncException(SyncException.Kind.BAD_KEY)
                }
                if (code !in 200..299) {
                    val message = connection.errorStream?.use { it.reader().readText() }
                    throw SyncException(
                        SyncException.Kind.FAILED, message?.trim()?.ifEmpty { null } ?: "$code"
                    )
                }
                return connection.inputStream.use { it.readBytes() }
            } finally {
                // A kept-alive socket would skip the certificate check of a later client.
                if (connection is HttpsURLConnection) {
                    connection.disconnect()
                }
            }
        } catch (e: SyncException) {
            throw e
        } catch (e: IllegalArgumentException) {
            // Its message can hold the header it refused, so it is not passed on.
            throw SyncException(SyncException.Kind.BAD_KEY)
        } catch (e: IOException) {
            val changed = generateSequence<Throwable>(e) { it.cause }
                .any { it is CertificateChanged }
            throw SyncException(
                if (changed) SyncException.Kind.CERTIFICATE else SyncException.Kind.UNREACHABLE,
                e.message, e
            )
        }
    }

    internal companion object {
        private const val CONNECT_TIMEOUT_MILLIS = 4000
        private const val READ_TIMEOUT_MILLIS = 10000
        private const val SCAN_TIMEOUT_MILLIS = 30 * 60 * 1000

        fun encode(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}
