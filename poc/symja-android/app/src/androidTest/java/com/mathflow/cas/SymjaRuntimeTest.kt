package com.mathflow.cas

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.app.ActivityManager
import android.os.Build
import android.os.Debug
import android.util.Log
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import com.mathflow.core.Rational
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class SymjaRuntimeTest {
    private lateinit var client: RemoteCasClient

    @Before fun connectWorker() {
        client = RemoteCasClient(InstrumentationRegistry.getInstrumentation().targetContext)
        assertTrue("remote CAS process did not bind", client.awaitReady(20_000))
    }

    @After fun closeWorker() { if (::client.isInitialized) client.close() }

    @Test fun typedMathOperationsAndOfflinePolicy() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue("POC must not request INTERNET", context.packageManager.getPackageInfo(context.packageName, 0).requestedPermissions.orEmpty().none { it == "android.permission.INTERNET" })

        val cases = listOf(
            CasRequestParser.simplify("x+x") to "2*x",
            CasRequestParser.simplify("20+10%") to "22",
            CasRequestParser.differentiate("x^2*sin(x)") to "x^2*Cos(x)+2*x*Sin(x)",
            CasRequestParser.integrate("2*x") to "x^2",
            CasRequestParser.solve("x^2-1=0", "x") to "{{x->-1},{x->1}}",
            CasRequestParser.solve(listOf("x+y=3", "x-y=1"), listOf("x", "y")) to "{{x->2,y->1}}",
            CasRequestParser.limit("sin(x)/x", "x", Rational.ZERO) to "1",
            CasRequestParser.limit("1/x", "x", Rational.ZERO, CasLimitDirection.LEFT) to "-Infinity",
            CasRequestParser.limit("1/x", "x", Rational.ZERO, CasLimitDirection.RIGHT) to "Infinity",
            CasRequestParser.polynomial("x^2-1", PolynomialOperationKind.FACTOR) to "(-1+x)*(1+x)",
            CasRequestParser.polynomial("(x+1)^2", PolynomialOperationKind.EXPAND) to "1+2*x+x^2",
            CasRequest.Matrix(CasMatrix(listOf(listOf(Rational.of(1), Rational.of(2)), listOf(Rational.of(3), Rational.of(4)))), MatrixOperationKind.DETERMINANT) to "-2",
            CasRequest.Matrix(CasMatrix(listOf(listOf(Rational.of(1), Rational.of(2)), listOf(Rational.of(3), Rational.of(4)))), MatrixOperationKind.TRANSPOSE) to "{{1,3},{2,4}}",
            CasRequest.Complex(ExactComplex(Rational.ONE, Rational.ZERO), ComplexOperationKind.ADD, ExactComplex(Rational.ZERO, Rational.ONE)) to "1+I"
        )
        cases.forEach { (request, expected) ->
            val result = execute(request)
            assertTrue("$request -> $result", result is CasResult.Success)
            val value = (result as CasResult.Success).expression.replace(Regex("\\s+"), "")
            assertTrue("$request -> $value expected $expected", value == expected.replace(Regex("\\s+"), "") || equivalent(value, expected))
        }
        val invalidFunction = execute(CasRequestParser.simplify("cot(x)"))
        assertTrue("unsupported functions must fail explicitly", invalidFunction is CasResult.Unsupported)
        assertTrue("ragged matrices must be rejected", runCatching { CasMatrix(listOf(listOf(Rational.ONE), listOf(Rational.ONE, Rational.ZERO))) }.isFailure)
    }

    @Test fun deadlineKillsWorkerAndTwoRequestsRecover() {
        assumeTrue("worker kill test uses debug-only deterministic blocker", isDebug())
        val oldPid = client.workerPid()
        val slow = client.submitDebugBlockForTest(15_000, 300)
        slow.started.get(5, TimeUnit.SECONDS)
        assertTrue("deadline result", slow.result.get(5, TimeUnit.SECONDS) is CasResult.Timeout)
        assertTrue("worker process was not replaced", awaitNewProcess(oldPid))
        assertEquals("2*x", success(CasRequestParser.simplify("x+x")))
        assertEquals("3*x", success(CasRequestParser.simplify("x+x+x")))
    }

    @Test fun userCancellationKillsWorkerAndTwoRequestsRecover() {
        assumeTrue("worker kill test uses debug-only deterministic blocker", isDebug())
        val oldPid = client.workerPid()
        val slow = client.submitDebugBlockForTest(15_000, 20_000)
        slow.started.get(5, TimeUnit.SECONDS)
        assertTrue(client.cancel(slow))
        assertTrue(slow.result.get(2, TimeUnit.SECONDS) is CasResult.Cancelled)
        assertTrue("worker process was not replaced", awaitNewProcess(oldPid))
        assertEquals("2*x", success(CasRequestParser.simplify("x+x")))
        assertEquals("6", success(CasRequestParser.simplify("2*3")))
    }

    @Test fun queueHasHardAdmissionLimit() {
        assumeTrue("worker queue test uses debug-only deterministic blocker", isDebug())
        val calls = (1..4).map { client.submitDebugBlockForTest(10_000, 20_000) }
        val overLimit = client.submitDebugBlockForTest(10_000, 20_000)
        assertTrue(overLimit.result.get(1, TimeUnit.SECONDS) is CasResult.Busy)
        val oldPid = client.workerPid()
        calls.first().started.get(5, TimeUnit.SECONDS)
        client.cancel(calls.first())
        assertTrue(awaitNewProcess(oldPid))
        assertEquals("2*x", success(CasRequestParser.simplify("x+x")))
    }

    @Test fun repeatedLatencyAndMemorySnapshot() {
        val firstStart = System.nanoTime()
        assertEquals("2*x", success(CasRequestParser.simplify("x+x")))
        val firstMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - firstStart)
        repeat(3) { assertEquals("2*x", success(CasRequestParser.simplify("x+x"))) }

        val pssSamplesKb = mutableListOf<Int>()
        val heapSamplesBytes = mutableListOf<Long>()
        val gcCountBefore = Debug.getRuntimeStat("art.gc.gc-count")?.toLongOrNull() ?: -1
        val durations = (1..15).map {
            val startedAt = System.nanoTime()
            assertEquals("2*x", success(CasRequestParser.simplify("x+x")))
            val elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
            heapSamplesBytes += Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val activityManager = context.getSystemService(ActivityManager::class.java)
            val processPids = activityManager.runningAppProcesses.orEmpty()
                .filter { it.processName == context.packageName || it.processName == "${context.packageName}:casworker" }
                .map { it.pid }.toIntArray()
            if (processPids.isNotEmpty()) {
                pssSamplesKb += activityManager.getProcessMemoryInfo(processPids).sumOf { it.totalPss }
            }
            elapsed
        }.sorted()
        val median = if (durations.size % 2 == 0) (durations[durations.size / 2 - 1] + durations[durations.size / 2]) / 2 else durations[durations.size / 2]
        val p95 = durations[kotlin.math.ceil(durations.size * 0.95).toInt() - 1]
        val gcCountAfter = Debug.getRuntimeStat("art.gc.gc-count")?.toLongOrNull() ?: -1
        Log.i("MathFlowBenchmark", "api=${Build.VERSION.SDK_INT} coldFirstMs=$firstMillis repeatN=${durations.size} medianMs=$median p95Ms=$p95 peakSampledPssKb=${pssSamplesKb.maxOrNull() ?: -1} peakHarnessHeapBytes=${heapSamplesBytes.maxOrNull() ?: -1} gcCountDelta=${if (gcCountBefore >= 0 && gcCountAfter >= 0) gcCountAfter - gcCountBefore else -1}")
    }

    // A brand-new, isolated worker must load the large CAS runtime before its first request.
    // Keep that cold-start budget separate from the deliberately short timeout tests above.
    private fun execute(request: CasRequest): CasResult = client.submit(request, 30_000).result.get(32, TimeUnit.SECONDS)
    private fun success(request: CasRequest): String = (execute(request) as CasResult.Success).expression
    private fun equivalent(actual: String, expected: String): Boolean = actual.replace(" ", "") == expected.replace(" ", "")
    private fun isDebug(): Boolean = InstrumentationRegistry.getInstrumentation().targetContext.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0

    private fun awaitNewProcess(previousPid: Int): Boolean {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (System.nanoTime() < deadline) {
            if (client.awaitReady(1_000) && client.workerPid() != previousPid) return true
            Thread.sleep(100)
        }
        return false
    }
}
