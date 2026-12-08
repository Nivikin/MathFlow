package com.mathflow.app.engine

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class StatisticalInferenceEngineTest {

    @Test
    fun normalDistributionMatchesReferenceValues() {
        assertEquals(0.5, StatisticalInferenceEngine.normalCdf(0.0), 1e-9)
        assertEquals(0.9750021048517795, StatisticalInferenceEngine.normalCdf(1.96), 1e-6)
        assertEquals(0.0013498980316300933, StatisticalInferenceEngine.normalCdf(-3.0), 1e-6)
        assertEquals(1.959963984540054, StatisticalInferenceEngine.normalInverseCdf(0.975), 1e-6)
        assertEquals(0.0, StatisticalInferenceEngine.normalInverseCdf(0.5), 1e-9)
        assertEquals(0.3989422804014327, StatisticalInferenceEngine.normalPdf(0.0), 1e-9)
    }

    @Test
    fun studentTNumericValuesAndInverseAgree() {
        assertEquals(0.5, StatisticalInferenceEngine.studentTCdf(0.0, 10.0), 1e-12)
        assertEquals(0.975, StatisticalInferenceEngine.studentTCdf(2.228138852, 10.0), 1e-5)
        assertEquals(0.025, StatisticalInferenceEngine.studentTCdf(-2.228138852, 10.0), 1e-5)
        assertEquals(2.228138852, StatisticalInferenceEngine.studentTInverseCdf(0.975, 10.0), 1e-4)
        assertEquals(12.7062047, StatisticalInferenceEngine.studentTInverseCdf(0.975, 1.0), 1e-3)
        assertEquals(-2.228138852, StatisticalInferenceEngine.studentTInverseCdf(0.025, 10.0), 1e-4)
    }

    @Test
    fun chiSquaredAndFDistributionsMatchKnownCriticalValues() {
        assertEquals(0.95, StatisticalInferenceEngine.chiSquaredCdf(3.841458821, 1.0), 1e-5)
        assertEquals(0.95, StatisticalInferenceEngine.chiSquaredCdf(18.30703805, 10.0), 1e-5)
        assertEquals(0.05, StatisticalInferenceEngine.chiSquaredCdf(3.940299136, 10.0), 1e-4)

        // For df1 = 1, F(1, nu) is the square of a t(nu) variable.
        val x = 3.0
        val expectedF = 2.0 * StatisticalInferenceEngine.studentTCdf(kotlin.math.sqrt(x), 10.0) - 1.0
        assertEquals(expectedF, StatisticalInferenceEngine.fCdf(x, 1.0, 10.0), 1e-9)
        assertTrue(StatisticalInferenceEngine.fPdf(x, 1.0, 10.0) > 0.0)
    }

    @Test
    fun allCdfsAreMonotonic() {
        fun checkIncreasing(cdf: (Double) -> Double) {
            var previous = -1.0
            var x = -10.0
            while (x <= 10.0) {
                val value = cdf(x)
                assertTrue(value >= previous - 1e-12, "CDF decreased at x=$x")
                assertTrue(value in 0.0..1.0, "CDF out of bounds at x=$x: $value")
                previous = value
                x += 0.05
            }
        }
        checkIncreasing { StatisticalInferenceEngine.normalCdf(it) }
        for (df in listOf(1.0, 2.0, 5.0, 30.0)) {
            checkIncreasing { StatisticalInferenceEngine.studentTCdf(it, df) }
        }
        for (df in listOf(1.0, 3.0, 10.0)) {
            checkIncreasing { StatisticalInferenceEngine.chiSquaredCdf(it, df) }
        }
        checkIncreasing { StatisticalInferenceEngine.fCdf(it, 5.0, 10.0) }
    }

    @Test
    fun oneSampleTTestComputesExpectedDecisionAndConfidenceInterval() {
        val sample = doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.0)
        val result = StatisticalInferenceEngine.oneSampleTTest(sample, 2.5)
        assertEquals(0.7071067811865476, result.statistic, 1e-9)
        assertEquals(4.0, result.degreesOfFreedom, 1e-12)
        assertTrue(result.pValue in 0.5..0.54, "p=${result.pValue}")
        assertTrue(!result.rejectNull)

        val ci = StatisticalInferenceEngine.confidenceIntervalMean(
            doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0, 9.0, 10.0)
        )
        assertEquals(5.5, ci.estimate, 1e-12)
        assertEquals(3.334, ci.lower, 0.01)
        assertEquals(7.666, ci.upper, 0.01)
        assertEquals(0.95, ci.confidenceLevel, 1e-12)

        val shifted = StatisticalInferenceEngine.oneSampleTTest(
            doubleArrayOf(10.0, 11.0, 12.0, 10.5, 11.5),
            0.0
        )
        assertTrue(shifted.rejectNull)
        assertTrue(shifted.pValue in 0.0..0.001)
    }

    @Test
    fun welchAndPairedTestsHandleSeparatedAndMatchedSamples() {
        val welch = StatisticalInferenceEngine.welchTTest(
            doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.0),
            doubleArrayOf(10.0, 11.0, 12.0, 13.0, 14.0)
        )
        assertEquals(-9.0, welch.statistic, 1e-9)
        assertEquals(8.0, welch.degreesOfFreedom, 1e-9)
        assertTrue(welch.rejectNull)
        assertTrue(welch.pValue < 1e-4)

        val paired = StatisticalInferenceEngine.pairedTTest(
            doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.0),
            doubleArrayOf(3.0, 5.0, 7.0, 9.0, 11.0)
        )
        assertEquals(-5.656854249492381, paired.statistic, 1e-9)
        assertTrue(paired.rejectNull)
        assertTrue(paired.pValue in 0.0..0.01)
    }

    @Test
    fun chiSquaredTestIsOneWhenObservedMatchesExpectedAndRejectsLargeGaps() {
        val agreeing = StatisticalInferenceEngine.chiSquaredTest(
            doubleArrayOf(20.0, 20.0, 20.0, 20.0),
            doubleArrayOf(20.0, 20.0, 20.0, 20.0)
        )
        assertEquals(0.0, agreeing.statistic, 1e-12)
        assertEquals(1.0, agreeing.pValue, 1e-12)
        assertTrue(!agreeing.rejectNull)

        val close = StatisticalInferenceEngine.chiSquaredTest(
            doubleArrayOf(18.0, 22.0, 20.0, 20.0),
            doubleArrayOf(20.0, 20.0, 20.0, 20.0)
        )
        assertTrue(close.pValue > 0.05, "p=${close.pValue}")
        assertTrue(!close.rejectNull)

        val different = StatisticalInferenceEngine.chiSquaredTest(
            doubleArrayOf(40.0, 10.0, 10.0, 10.0),
            doubleArrayOf(20.0, 20.0, 20.0, 20.0)
        )
        assertTrue(different.rejectNull)
        assertTrue(different.pValue < 1e-5)
    }

    @Test
    fun confidenceIntervalForDifferenceUsesWelchDegreesOfFreedom() {
        val ci = StatisticalInferenceEngine.confidenceIntervalDifference(
            doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.0),
            doubleArrayOf(3.0, 4.0, 5.0, 6.0, 7.0)
        )
        assertEquals(-2.0, ci.estimate, 1e-12)
        assertEquals(8.0, ci.degreesOfFreedom, 1e-9)
        assertEquals(-4.306, ci.lower, 0.01)
        assertEquals(0.306, ci.upper, 0.01)
    }

    @Test
    fun pValuesAlwaysStayInsideUnitIntervalForGeneratedSamples() {
        val alpha = 0.05
        for (offset in 0..20) {
            val sample1 = DoubleArray(30) { (it * 7 % 23).toDouble() + offset * 0.1 }
            val sample2 = DoubleArray(30) { (it * 11 % 19).toDouble() + 0.5 + offset * 0.1 }
            val results = listOf(
                StatisticalInferenceEngine.oneSampleTTest(sample1, 10.0, alpha),
                StatisticalInferenceEngine.welchTTest(sample1, sample2, alpha),
                StatisticalInferenceEngine.pairedTTest(sample1, sample2, alpha)
            )
            for (result in results) {
                assertTrue(result.pValue in 0.0..1.0, "p=${result.pValue} for ${result.testName}")
                assertEquals(result.pValue < alpha, result.rejectNull)
            }
        }
    }

    @Test
    fun largeSampleTTestConvergesToZTest() {
        val n = 20_000
        // Deterministic, non-normal sample with a small positive shift.
        val sample = DoubleArray(n) { i ->
            ((i * 37) % 1000).toDouble() / 500.0 - 1.0 + 0.02
        }
        val result = StatisticalInferenceEngine.oneSampleTTest(sample, 0.0)
        val mean = sample.average()
        val s = kotlin.math.sqrt(sample.sumOf { (it - mean) * (it - mean) } / (n - 1))
        val z = mean / (s / kotlin.math.sqrt(n.toDouble()))
        val zPValue = 2.0 * (1.0 - StatisticalInferenceEngine.normalCdf(abs(z)))
        assertEquals(zPValue, result.pValue, 1e-3)
    }

    @Test
    fun invalidInputsAreRejected() {
        assertFailsWith<IllegalArgumentException> {
            StatisticalInferenceEngine.oneSampleTTest(doubleArrayOf(1.0), 0.0)
        }
        assertFailsWith<IllegalArgumentException> {
            StatisticalInferenceEngine.pairedTTest(doubleArrayOf(1.0, 2.0), doubleArrayOf(1.0))
        }
        assertFailsWith<IllegalArgumentException> {
            StatisticalInferenceEngine.chiSquaredTest(doubleArrayOf(1.0, 2.0), doubleArrayOf(1.0, 0.0))
        }
        assertFailsWith<IllegalArgumentException> {
            StatisticalInferenceEngine.confidenceIntervalMean(doubleArrayOf(1.0, 2.0), 1.0)
        }
        assertFailsWith<IllegalArgumentException> {
            StatisticalInferenceEngine.normalInverseCdf(1.0)
        }
    }
}
