package com.poseby.poby.feature.camera.data


import com.poseby.poby.feature.camera.domain.CaptureCheck
import com.poseby.poby.feature.camera.domain.CaptureVerdict

/** Fallback remains possible until a fully eligible recommendation has completed quality work. */
internal class AutoCaptureQualityWorkGate {
    private var hasEligible = false
    fun observeEligible(eligible: Boolean) { hasEligible = hasEligible || eligible }
    fun shouldSkip(checks: List<CaptureCheck>): Boolean =
        hasEligible && checks.any { it.verdict == CaptureVerdict.FAIL }
}
