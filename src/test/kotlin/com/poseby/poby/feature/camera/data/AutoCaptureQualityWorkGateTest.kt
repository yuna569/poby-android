package com.poseby.poby.feature.camera.data

import com.poseby.poby.feature.camera.domain.*

import com.poseby.poby.core.domain.livetemplate.guidance.*
import org.junit.Assert.*
import org.junit.Test

class AutoCaptureQualityWorkGateTest {
    private fun checks(verdict: CaptureVerdict) = listOf(CaptureCheck("face_position", verdict, null))
    @Test fun fallbackFramesAreKeptUntilNormalCandidateIsConfirmed() {
        val gate = AutoCaptureQualityWorkGate()
        assertFalse(gate.shouldSkip(checks(CaptureVerdict.FAIL)))
        gate.observeEligible(false)
        assertFalse(gate.shouldSkip(checks(CaptureVerdict.FAIL)))
        gate.observeEligible(true)
        assertTrue(gate.shouldSkip(checks(CaptureVerdict.FAIL)))
        gate.observeEligible(false)
        assertTrue(gate.shouldSkip(checks(CaptureVerdict.FAIL)))
    }
    @Test fun passedUnknownAndMissingChecksStillReceiveQualityAnalysis() {
        val gate = AutoCaptureQualityWorkGate()
        gate.observeEligible(true)
        assertFalse(gate.shouldSkip(checks(CaptureVerdict.PASS)))
        assertFalse(gate.shouldSkip(checks(CaptureVerdict.UNKNOWN)))
        assertFalse(gate.shouldSkip(emptyList()))
    }
}
