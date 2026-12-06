package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

import org.junit.Assert.*
import org.junit.Test

class AutoCaptureRecommendationQualityTest {
    // Synthetic test boundaries; these are not product calibration values.
    private val profile = CaptureQualityProfile("face", "test", .1, .6, 12.0, 96, 12, setOf("train"), setOf("held-out"))
    private val sample = CaptureRegionQuality("face", 200, 200, 30.0, .2,
        AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(100, 20, 20))), CaptureVerdict.PASS, "test")
    private val policy = AutoCaptureRecommendationQuality(listOf(profile))

    @Test fun requiresPositiveEvidenceRatherThanAbsenceOfSevereBlur() {
        assertEquals(CaptureVerdict.PASS, policy.assess(sample))
        assertEquals(CaptureVerdict.FAIL, policy.assess(sample.copy(sharpness = .09)))
        assertEquals(CaptureVerdict.FAIL, policy.assess(sample.copy(blur = AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(100, 61, 61))))))
    }
    @Test fun absentCalibrationAndInsufficientEvidenceRemainUnknown() {
        assertEquals(CaptureVerdict.UNKNOWN, AutoCaptureRecommendationQuality(emptyList()).assess(sample))
        assertEquals(CaptureVerdict.UNKNOWN, policy.assess(sample.copy(profileVersion = "different-measurement")))
        assertEquals(CaptureVerdict.UNKNOWN, policy.assess(sample.copy(contrast = 1.0)))
        assertEquals(CaptureVerdict.UNKNOWN, policy.assess(sample.copy(width = 20)))
        assertEquals(CaptureVerdict.UNKNOWN, policy.assess(sample.copy(blur = AutoCaptureBlurEvidence(emptyList()))))
    }
    @Test(expected = IllegalArgumentException::class) fun validationCannotReuseCalibrationSession() {
        profile.copy(validationSessions = setOf("train"))
    }

    @Test fun calibratedProfileDoesNotInheritLegacyBroadEdgeFalseRejection() {
        val calibrated = AutoCaptureRecommendationQuality(listOf(profile.copy(maximumBroadFraction = 1.0)))
        val clearButBroad = sample.copy(verdict = CaptureVerdict.FAIL,
            blur = AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(100, 100, 100))))
        assertEquals(CaptureVerdict.PASS, calibrated.assess(clearButBroad))
        assertEquals(CaptureVerdict.FAIL, calibrated.assess(clearButBroad.copy(sharpness = .01)))
    }

    @Test fun explicitFrontThresholdAppliesToBothMeasurementVersions() {
        listOf("test", "test-native-v1").forEach { version ->
            val calibrated = AutoCaptureRecommendationQuality(listOf(profile.copy(measurementVersion = version, minimumSharpness = .005)))
            val face = sample.copy(profileVersion = version, sharpness = .019)
            assertEquals(CaptureVerdict.PASS, calibrated.evaluate(face).first)
            assertEquals(CaptureVerdict.FAIL, calibrated.evaluate(face, .02).first)
            assertEquals(CaptureVerdict.PASS, calibrated.evaluate(face.copy(sharpness = .02), .02).first)
            assertEquals(CaptureVerdict.UNKNOWN, calibrated.evaluate(face.copy(contrast = 1.0), .02).first)
        }
    }
}
