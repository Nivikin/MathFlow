package com.mathflow.app.ui

import com.mathflow.app.ui.components.resolveSliderTargetIndex
import com.mathflow.app.ui.components.resolveTapTargetIndex
import kotlin.test.Test
import kotlin.test.assertEquals

class LiquidSliderLogicTest {
    @Test fun staysOnSegmentWhenDraggingBelowMidpointSlowly() {
        val target = resolveSliderTargetIndex(
            positionFraction = 0.42f,
            velocityPxPerSec = 20f,
            segmentWidthPx = 90f,
            count = 4
        )
        assertEquals(0, target)
    }

    @Test fun crossesSegmentPastMidpoint() {
        val target = resolveSliderTargetIndex(
            positionFraction = 1.56f,
            velocityPxPerSec = 0f,
            segmentWidthPx = 90f,
            count = 4
        )
        assertEquals(2, target)
    }

    @Test fun fastFlingAdvancesOrRetreatsAcrossSegment() {
        val forward = resolveSliderTargetIndex(
            positionFraction = 0.2f,
            velocityPxPerSec = 450f,
            segmentWidthPx = 100f,
            count = 4
        )
        assertEquals(1, forward)

        val backward = resolveSliderTargetIndex(
            positionFraction = 2.85f,
            velocityPxPerSec = -450f,
            segmentWidthPx = 100f,
            count = 4
        )
        assertEquals(2, backward)
    }

    @Test fun clampsToValidRangeAndHandlesEdgeCounts() {
        assertEquals(3, resolveSliderTargetIndex(9f, 900f, 80f, 4))
        assertEquals(0, resolveSliderTargetIndex(-3f, -900f, 80f, 4))
        assertEquals(0, resolveSliderTargetIndex(0.5f, 100f, 80f, 1))
        assertEquals(0, resolveSliderTargetIndex(0.5f, 100f, 80f, 0))
    }

    @Test fun binaryToggleFlipsRegardlessOfWhichSideIsTappedWhileMultiSelectTargetsTapped() {
        // Binary toggles (count == 2): tapping already active segment flips 0 <-> 1
        assertEquals(1, resolveTapTargetIndex(tappedIndex = 0, currentSelectedIndex = 0, count = 2))
        assertEquals(0, resolveTapTargetIndex(tappedIndex = 1, currentSelectedIndex = 1, count = 2))
        assertEquals(1, resolveTapTargetIndex(tappedIndex = 1, currentSelectedIndex = 0, count = 2))
        assertEquals(0, resolveTapTargetIndex(tappedIndex = 0, currentSelectedIndex = 1, count = 2))

        // Multi-option sliders (count >= 3): always select exact tapped segment
        assertEquals(0, resolveTapTargetIndex(tappedIndex = 0, currentSelectedIndex = 0, count = 3))
        assertEquals(2, resolveTapTargetIndex(tappedIndex = 2, currentSelectedIndex = 0, count = 4))
        assertEquals(1, resolveTapTargetIndex(tappedIndex = 1, currentSelectedIndex = 3, count = 4))
    }
}
