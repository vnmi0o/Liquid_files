/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.annotation.SuppressLint
import org.json.JSONArray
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

class SyncException(val kind: Kind, message: String? = null, cause: Throwable? = null) :
    IOException(message, cause) {
    enum class Kind { UNREACHABLE, BAD_KEY, CERTIFICATE, FAILED }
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

    fun overview(): SyncOverview {
        val myId = myId()
        val folders = SyncParser.folders(get("config/folders"))
        val statuses = folders.filterNot { it.paused }.associate {
            it.id to SyncParser.folderStatus(get("db/status?folder=${encode(it.id)}"))
        }
        return SyncOverview(
            myId,
            folders,
            statuses,
            SyncParser.devices(get("config/devices"), get("system/connections"), myId),
            SyncParser.pendingDevices(get("cluster/pending/devices")),
            SyncParser.pendingFolders(get("cluster/pending/folders"))
        )
    }

    fun setFolderPaused(id: String, paused: Boolean) {
        send("PATCH", "config/folders/${encode(id)}", JSONObject().put("paused", paused))
    }

    fun setDevicePaused(id: String, paused: Boolean) {
        send("PATCH", "config/devices/${encode(id)}", JSONObject().put("paused", paused))
    }

    fun scan(folderId: String) {
        request("POST", "db/scan?folder=${encode(folderId)}")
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

    fun addDevice(id: String, name: String) {
        val device = JSONObject(get("config/defaults/device"))
            .put("deviceID", id)
            .put("name", name)
        send("POST", "config/devices", device)
    }

    fun addFolder(
        id: String,
        label: String,
        path: String,
        deviceIds: Collection<String>,
        receiveEncrypted: Boolean = false
    ) {
        val folder = JSONObject(get("config/defaults/folder"))
            .put("id", id)
            .put("label", label)
            .put("path", path)
        folder.put("devices", SyncParser.sharedDevices(folder.toString(), deviceIds))
        if (receiveEncrypted) {
            folder.put("type", "receiveencrypted")
        }
        send("POST", "config/folders", folder)
    }

    fun setFolderDevices(id: String, deviceIds: Collection<String>) {
        val path = "config/folders/${encode(id)}"
        val devices: JSONArray = SyncParser.sharedDevices(get(path), deviceIds)
        send("PATCH", path, JSONObject().put("devices", devices))
    }

    fun ignoreDevice(id: String) {
        request("DELETE", "cluster/pending/devices?device=${encode(id)}")
    }

    fun ignoreFolder(folderId: String, deviceId: String) {
        request(
            "DELETE",
            "cluster/pending/folders?folder=${encode(folderId)}&device=${encode(deviceId)}"
        )
    }

    internal fun get(path: String): String = request("GET", path)

    internal fun send(method: String, path: String, body: JSONObject) {
        request(method, path, body.toString())
    }

    private fun request(method: String, path: String, body: String? = null): String {
        val scheme = if (config.plain) "http" else "https"
        try {
            val url = URL("$scheme://${config.address}/rest/$path")
            val connection = url.openConnection(Proxy.NO_PROXY) as HttpURLConnection
            try {
                if (connection is HttpsURLConnection) {
                    connection.sslSocketFactory = socketFactory
                    // The certificate is pinned instead; it does not name localhost.
                    connection.setHostnameVerifier { _, _ -> true }
                }
                connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
                connection.readTimeout = READ_TIMEOUT_MILLIS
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
                return connection.inputStream.use { it.reader().readText() }
            } finally {
                // A kept-alive socket would skip the certificate check of a later client.
                if (connection is HttpsURLConnection) {
                    connection.disconnect()
                }
            }
        } catch (e: SyncException) {
            throw e
        } catch (e: IOException) {
            val changed = generateSequence<Throwable>(e) { it.cause }
                .any { it is CertificateChanged }
            throw SyncException(
                if (changed) SyncException.Kind.CERTIFICATE else SyncException.Kind.UNREACHABLE,
                e.message, e
            )
        }
    }

    internal fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private companion object {
        const val CONNECT_TIMEOUT_MILLIS = 4000
        const val READ_TIMEOUT_MILLIS = 10000
    }
}
