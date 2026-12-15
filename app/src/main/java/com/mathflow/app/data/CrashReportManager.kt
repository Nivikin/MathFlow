package com.mathflow.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.mathflow.app.engine.EngineStrings
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/** Pure JVM-testable storage helper for offline crash diagnostics in internal filesDir. */
internal class CrashReportStore(private val reportFile: File) {
    fun saveReport(content: String) {
        if (content.isBlank()) return
        val parent = reportFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val capped = if (content.length > MAX_REPORT_CHARS) {
            content.take(MAX_REPORT_CHARS) + "\n... [truncated]"
        } else {
            content
        }
        reportFile.writeText(capped, Charsets.UTF_8)
    }

    fun readReport(): String? = try {
        if (reportFile.exists()) reportFile.readText(Charsets.UTF_8).trim().ifBlank { null } else null
    } catch (_: Throwable) {
        null
    }

    fun clearReport() {
        runCatching {
            if (reportFile.exists()) reportFile.delete()
        }
    }

    companion object {
        const val MAX_REPORT_CHARS = 24_000
    }
}

/**
 * Offline uncaught exception recorder requiring zero Android permissions.
 * Persists the last fatal exception stacktrace into filesDir/last_crash.txt and chains to the
 * previous default handler.
 */
object CrashReportManager {
    private const val CRASH_FILE_NAME = "last_crash.txt"

    private class MathFlowUncaughtHandler(
        private val store: CrashReportStore,
        private val versionName: String,
        private val versionCode: Long,
        private val previous: Thread.UncaughtExceptionHandler?
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, throwable: Throwable) {
            try {
                val report = formatReport(
                    versionName = versionName,
                    versionCode = versionCode,
                    androidRelease = Build.VERSION.RELEASE ?: "unknown",
                    apiLevel = Build.VERSION.SDK_INT,
                    deviceModel = listOfNotNull(Build.MANUFACTURER, Build.MODEL)
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                        .ifBlank { "Android Device" },
                    threadName = thread.name,
                    throwable = throwable
                )
                store.saveReport(report)
            } catch (_: Throwable) {
                // Never throw inside uncaught handler
            } finally {
                previous?.uncaughtException(thread, throwable)
            }
        }
    }

    fun install(context: Context) {
        val current = Thread.getDefaultUncaughtExceptionHandler()
        if (current is MathFlowUncaughtHandler) return

        val appCtx = context.applicationContext
        val (versionName, versionCode) = readVersionInfo(appCtx)
        val store = CrashReportStore(reportFile(appCtx))
        Thread.setDefaultUncaughtExceptionHandler(
            MathFlowUncaughtHandler(
                store = store,
                versionName = versionName,
                versionCode = versionCode,
                previous = current
            )
        )
    }

    fun readPendingReport(context: Context): String? =
        CrashReportStore(reportFile(context.applicationContext)).readReport()

    fun hasPendingReport(context: Context): Boolean =
        readPendingReport(context) != null

    fun clearPendingReport(context: Context) {
        CrashReportStore(reportFile(context.applicationContext)).clearReport()
    }

    fun buildShareIntent(reportText: String): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, EngineStrings.t("Отчёт о сбое MathFlow", "MathFlow Crash Report"))
            putExtra(Intent.EXTRA_TEXT, reportText)
        }
        return Intent.createChooser(sendIntent, EngineStrings.t("Отправить отчёт о сбое", "Send crash report"))
    }

    internal fun formatReport(
        versionName: String,
        versionCode: Long,
        androidRelease: String,
        apiLevel: Int,
        deviceModel: String,
        threadName: String,
        throwable: Throwable
    ): String {
        val sw = StringWriter()
        PrintWriter(sw).use { pw ->
            pw.println("MathFlow Offline Crash Report")
            pw.println("Version: $versionName ($versionCode)")
            pw.println("Android: $androidRelease (API $apiLevel)")
            pw.println("Device: $deviceModel")
            pw.println("Thread: $threadName")
            pw.println()
            throwable.printStackTrace(pw)
        }
        return sw.toString()
    }

    private fun reportFile(context: Context): File = File(context.filesDir, CRASH_FILE_NAME)

    @Suppress("DEPRECATION")
    private fun readVersionInfo(context: Context): Pair<String, Long> = try {
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            pkgInfo.versionCode.toLong()
        }
        (pkgInfo.versionName ?: "1.0.1") to code
    } catch (_: Throwable) {
        "1.0.1" to 10001L
    }
}
