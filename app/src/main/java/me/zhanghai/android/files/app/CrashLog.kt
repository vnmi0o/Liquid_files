/*
 * Local-only crash diagnostics. Nothing here touches the network.
 *
 * Reports are plain text files in <external files dir>/crash-logs (falls back to the private files
 * dir), so they can be fetched with `adb pull` or a file manager. The directory is excluded from
 * backups (see res/xml/backup_rules.xml and data_extraction_rules.xml).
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
private const val EXIT_MARKER = ".last-exit"

private val crashLogDirectory: File
    get() = File(application.getExternalFilesDir(null) ?: application.filesDir, "crash-logs")
        .also { it.mkdirs() }

fun installCrashLog() {
    val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
    val handler = object : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, throwable: Throwable) {
            try {
                writeReport("crash", buildString {
                    appendHeader()
                    appendLine("thread: ${thread.name}")
                    appendLine()
                    append(throwable.stackTraceString())
                })
            } catch (ignored: Throwable) {
                // Logging must never replace the original crash.
            } finally {
                if (previousHandler != null && previousHandler !== this) {
                    previousHandler.uncaughtException(thread, throwable)
                }
            }
        }
    }
    Thread.setDefaultUncaughtExceptionHandler(handler)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Thread { recordPreviousExits() }.start()
    }
}

// Java crashes (REASON_CRASH) are already written by the handler; low-memory and resource kills are
// normal system behavior and would only add noise.
private val EXIT_REASONS = setOf(
    ApplicationExitInfo.REASON_ANR,
    ApplicationExitInfo.REASON_CRASH_NATIVE,
    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
    ApplicationExitInfo.REASON_DEPENDENCY_DIED
)

private fun recordPreviousExits() {
    try {
        val marker = File(crashLogDirectory, EXIT_MARKER)
        // Marker is "<timestamp>:<pid>" of the newest exit already processed.
        val (seenTime, seenPid) = marker.takeIf { it.exists() }?.readText()?.trim()?.split(':')
            ?.let { (it.getOrNull(0)?.toLongOrNull() ?: 0L) to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
            ?: (0L to 0)
        val exits = application.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(application.packageName, 0, 0)
            .sortedWith(compareBy({ it.timestamp }, { it.pid }))
            .filter { it.timestamp > seenTime || (it.timestamp == seenTime && it.pid > seenPid) }
        for (exit in exits) {
            if (exit.reason in EXIT_REASONS) {
                writeReport("exit", buildString {
                    appendHeader()
                    appendLine("exit time: ${formatTime(exit.timestamp)}")
                    appendLine("pid: ${exit.pid}")
                    appendLine("reason: ${exit.reason} importance=${exit.importance}")
                    appendLine("description: ${exit.description}")
                })
            }
            // Persist progress after each record so a failure doesn't re-report or skip.
            marker.writeText("${exit.timestamp}:${exit.pid}")
        }
    } catch (ignored: Throwable) {
    }
}

private fun StringBuilder.appendHeader() {
    appendLine("time: ${formatTime(System.currentTimeMillis())}")
    appendLine(
        "app: ${BuildConfig.APPLICATION_ID} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    )
    appendLine(
        "device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} " +
            "(API ${Build.VERSION.SDK_INT})"
    )
}

private fun Throwable.stackTraceString(): String =
    StringWriter().also { PrintWriter(it).use { writer -> printStackTrace(writer) } }.toString()

private fun formatTime(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date(millis))

private fun writeReport(kind: String, text: String) {
    val directory = crashLogDirectory
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date())
    val pid = android.os.Process.myPid()
    // Write to a temp file, then rename, so a dying process never leaves a truncated report.
    val temp = File(directory, "$kind-$stamp-$pid.tmp")
    temp.writeText(text.take(MAX_REPORT_CHARS))
    if (!temp.renameTo(File(directory, "$kind-$stamp-$pid.txt"))) {
        temp.delete()
    }
    try {
        directory.listFiles { file -> file.name.endsWith(".txt") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(MAX_REPORTS)
            ?.forEach { it.delete() }
    } catch (ignored: Throwable) {
        // Cleanup is best-effort and must not affect the report that was just written.
    }
}
