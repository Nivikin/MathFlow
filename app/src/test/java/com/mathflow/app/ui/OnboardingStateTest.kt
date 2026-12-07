package com.mathflow.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OnboardingStateTest {
    @Test fun advancesThroughAllFourStepsSequentiallyAndTerminatesCleanly() {
        val s1 = OnboardingStep.LIVE_SCRUB
        val s2 = OnboardingDemo.advanceStep(s1)
        val s3 = OnboardingDemo.advanceStep(s2!!)
        val s4 = OnboardingDemo.advanceStep(s3!!)
        val end = OnboardingDemo.advanceStep(s4!!)

        assertEquals(OnboardingStep.PULL_HISTORY, s2)
        assertEquals(OnboardingStep.MODE_SLIDER, s3)
        assertEquals(OnboardingStep.SOLVE_AND_CHIPS, s4)
        assertNull(end)

        assertTrue(OnboardingDemo.isSpotlightOnTopHalf(s1))
        assertTrue(OnboardingDemo.isSpotlightOnTopHalf(s2))
        assertFalse(OnboardingDemo.isSpotlightOnTopHalf(s3))
        assertFalse(OnboardingDemo.isSpotlightOnTopHalf(s4))
    }

    @Test fun demoExpressionIsIsolatedFromHistoryAndClearedOnExit() {
        val vm = CalculatorViewModel()
        vm.loadOnboardingDemo()
        assertTrue(vm.suppressHistorySave)
        assertEquals("2*15+sin(60)", vm.serializedExpression)
        assertEquals(CalculatorKeyboardMode.BASIC, vm.keyboardMode)

        vm.clearOnboardingDemo()
        assertFalse(vm.suppressHistorySave)
        assertEquals("", vm.serializedExpression)
    }
}
