package io.github.temenossavant.lattice.data

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Keeps the last few crash reports on the device so they can be copied from Settings and sent
 * with a bug report. Nothing leaves the phone on its own (the app has no internet access).
 *
 * Reports hold the error and where in the code it happened, never vault contents. As a safety
 * net, any run of 6+ digits (which could be part of a card number) is blanked out.
 */
object CrashLog {
    private const val KEEP = 5
    private const val TAG = "Lattice"
    private lateinit var dir: File
    private var version = "?"

    fun install(context: Context) {
        dir = File(context.filesDir, "crash").apply { mkdirs() }
        version = runCatching {
            val p = context.packageManager.getPackageInfo(context.packageName, 0)
            "${p.versionName} (${p.longVersionCode})"
        }.getOrDefault("?")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write("Crash", thread.name, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    /** An error that was caught and handled (the app kept running), recorded for diagnosis. */
    fun record(where: String, error: Throwable) {
        Log.w(TAG, "Handled error in $where", error)
        if (::dir.isInitialized) runCatching { write("Handled error in $where", Thread.currentThread().name, error) }
    }

    private fun write(kind: String, thread: String, error: Throwable) {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val now = LocalDateTime.now()
        val text = buildString {
            appendLine("$kind at ${now.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)}")
            appendLine("Lattice Wallet $version, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Thread: $thread")
            append(redact(trace))
        }
        File(dir, "crash-${System.currentTimeMillis()}.txt").writeText(text)
        files().drop(KEEP).forEach { it.delete() }
    }

    private val longNumber = Regex("\\d{6,}")
    fun redact(s: String) = s.replace(longNumber) { "#".repeat(it.value.length) }

    private fun files(): List<File> =
        if (!::dir.isInitialized) emptyList()
        else dir.listFiles { f -> f.name.startsWith("crash-") }.orEmpty().sortedByDescending { it.name }

    fun count(): Int = files().size

    /** All saved reports, newest first, ready to paste into a bug report. */
    fun all(): String = files().joinToString("\n\n----------\n\n") { runCatching { it.readText() }.getOrDefault("") }

    fun clear() = files().forEach { it.delete() }
}
