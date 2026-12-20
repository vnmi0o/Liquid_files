/*
 * Local-only crash diagnostics. Nothing here touches the network.
 *
 * Reports are plain text files in <external files dir>/crash-logs (falls back to the private files
 * dir), so they can be fetched with `adb pull` or a file manager.
 */

package me.zhanghai.android.files.app

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.os.Build
import me.zhanghai.android.files.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAX_REPORTS = 10
private const val MAX_REPORT_CHARS = 64 * 1024
private const val EXIT_MARKER = ".last-exit-timestamp"

private val crashLogDirectory: File
    get() = File(application.getExternalFilesDir(null) ?: application.filesDir, "crash-logs")
        .also { it.mkdirs() }

fun installCrashLog() {
    val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
        try {
            writeReport("crash", buildString {
                appendHeader()
                appendLine("thread: ${thread.name}")
                appendLine()
                append(throwable.stackTraceString())
            })
        } catch (ignored: Throwable) {
            // Never let logging mask the original crash.
        }
        defaultHandler?.uncaughtException(thread, throwable)
    }
    Thread { recordPreviousExits() }.start()
}

private fun recordPreviousExits() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
        return
    }
    try {
        val marker = File(crashLogDirectory, EXIT_MARKER)
        val lastSeen = marker.takeIf { it.exists() }?.readText()?.trim()?.toLongOrNull() ?: 0L
        val exits = activityManager.getHistoricalProcessExitReasons(application.packageName, 0, 0)
        var newest = lastSeen
        for (exit in exits.filter { it.timestamp > lastSeen }) {
            if (exit.reason !in INTERESTING_EXIT_REASONS) {
                continue
            }
            writeReport("exit", buildString {
                appendHeader()
                appendLine("exit time: ${formatTime(exit.timestamp)}")
                appendLine("reason: ${exit.reason} importance=${exit.importance}")
                appendLine("description: ${exit.description}")
            })
            newest = maxOf(newest, exit.timestamp)
        }
        newest = maxOf(newest, exits.maxOfOrNull { it.timestamp } ?: 0L)
        marker.writeText(newest.toString())
    } catch (ignored: Throwable) {
    }
}

private val INTERESTING_EXIT_REASONS = setOf(
    ApplicationExitInfo.REASON_ANR,
    ApplicationExitInfo.REASON_CRASH_NATIVE,
    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
    ApplicationExitInfo.REASON_LOW_MEMORY,
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE
)

private val activityManager: ActivityManager
    get() = application.getSystemService(ActivityManager::class.java)

private fun StringBuilder.appendHeader() {
    appendLine("time: ${formatTime(System.currentTimeMillis())}")
    appendLine("app: ${BuildConfig.APPLICATION_ID} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
    appendLine("device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
}

private fun Throwable.stackTraceString(): String =
    StringWriter().also { PrintWriter(it).use { writer -> printStackTrace(writer) } }.toString()

private fun formatTime(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date(millis))

private fun writeReport(kind: String, text: String) {
    val directory = crashLogDirectory
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date())
    File(directory, "$kind-$stamp.txt").writeText(text.take(MAX_REPORT_CHARS))
    directory.listFiles { file -> file.name.endsWith(".txt") }
        ?.sortedByDescending { it.name }
        ?.drop(MAX_REPORTS)
        ?.forEach { it.delete() }
}
