package com.mathflow.app.data

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CrashReportManagerTest {

    @Test
    fun saveReadAndClearCrashReportWorksOffline() {
        val dir = createTempDirectory("mathflow_crash_test").toFile()
        try {
            val file = File(dir, "last_crash.txt")
            val store = CrashReportStore(file)

            assertNull(store.readReport())
            val report = CrashReportManager.formatReport(
                versionName = "1.0.1",
                versionCode = 10001L,
                androidRelease = "8.0.0",
                apiLevel = 26,
                deviceModel = "Samsung Galaxy",
                threadName = "main",
                throwable = IllegalStateException("Test failure")
            )
            store.saveReport(report)

            val loaded = store.readReport()
            assertNotNull(loaded)
            assertTrue(loaded.contains("Version: 1.0.1 (10001)"))
            assertTrue(loaded.contains("API 26"))
            assertTrue(loaded.contains("IllegalStateException: Test failure"))

            store.clearReport()
            assertNull(store.readReport())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun oversizedCrashReportIsSafelyTruncated() {
        val dir = createTempDirectory("mathflow_crash_truncate").toFile()
        try {
            val store = CrashReportStore(File(dir, "last_crash.txt"))
            val huge = "X".repeat(CrashReportStore.MAX_REPORT_CHARS + 500)
            store.saveReport(huge)
            val saved = assertNotNull(store.readReport())
            assertTrue(saved.endsWith("... [truncated]"))
            assertEquals(CrashReportStore.MAX_REPORT_CHARS + "\n... [truncated]".length, saved.length)
        } finally {
            dir.deleteRecursively()
        }
    }
}
