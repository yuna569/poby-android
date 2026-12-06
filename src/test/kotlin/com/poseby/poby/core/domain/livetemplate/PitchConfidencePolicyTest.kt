package com.poseby.poby.core.domain.livetemplate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PitchConfidencePolicyTest {
    private val policy = PitchConfidencePolicy()
    private val pitch = LiveTemplateTestFixtures.fullMetadata().pitch.let { it.copy(provenance = it.provenance.copy(primarySource = MetadataSource.STANDARD_EXIF)) }

    @Test
    fun confidenceComesFromHeldOutGroupLowerBound_notRawImageScore() {
        assertEquals(PitchConfidence.HIGH, policy.evaluate(pitch).confidence)
        assertEquals(PitchConfidence.MEDIUM, policy.evaluate(withCorrectSamples(90)).confidence)
        assertEquals(PitchConfidence.LOW, policy.evaluate(withCorrectSamples(70)).confidence)
        val rawMaximumWithoutCalibration = pitch.copy(
            pitchEvidence = PitchEvidence(PitchDirection.LEVEL, rawScore = 1.0),
        )
        assertEquals(PitchConfidence.UNCALIBRATED, policy.evaluate(rawMaximumWithoutCalibration).confidence)
        val highWithRawZero = pitch.copy(pitchEvidence = pitch.pitchEvidence!!.copy(rawScore = 0.0))
        assertEquals(PitchConfidence.HIGH, policy.evaluate(highWithRawZero).confidence)
    }

    @Test
    fun rawNinetyFivePercentIsNotHighWithoutAdequateStatisticalSupport() {
        val result = policy.evaluate(withCorrectSamples(95))
        assertEquals(PitchConfidence.MEDIUM, result.confidence)
        assertTrue(result.validationLowerBound!! < 0.95)
    }

    @Test
    fun smallOrOverlappingValidationSetsCannotPromoteConfidence() {
        assertExcluded("INSUFFICIENT_VALIDATION_SAMPLES", calibration().copy(totalSamples = 1, correctDirectionSamples = 1))
        assertExcluded(
            "VALIDATION_DATA_OVERLAP",
            calibration().copy(validationDatasetId = calibration().calibrationDatasetId),
        )
    }

    @Test
    fun staleCalibrationVersionOrDifferentSourceCannotPromoteConfidence() {
        assertEquals("POLICY_VERSION_MISMATCH", policy.evaluate(
            pitch.copy(pitchEvidence = pitch.pitchEvidence!!.copy(policyVersion = "older-policy")),
        ).exclusionReason)
        assertExcluded("CALIBRATION_VERSION_MISMATCH", calibration().copy(calibrationVersion = "old-calibration"))
        assertExcluded("PROVENANCE_MISMATCH", calibration().copy(methodVersion = AnalysisVersion("different-method")))
        assertExcluded("PROVENANCE_MISMATCH", calibration().copy(source = MetadataSource.FACE_GEOMETRY))
    }

    @Test
    fun missingEvidenceAndStatisticalPriorRemainUncalibrated() {
        assertEquals(PitchConfidence.UNCALIBRATED, policy.evaluate(pitch.copy(pitchEvidence = null)).confidence)
        assertEquals(
            "STATISTICAL_PRIOR",
            policy.evaluate(pitch.copy(provenance = pitch.provenance.copy(primarySource = MetadataSource.STATISTICAL_PRIOR))).exclusionReason,
        )
    }

    @Test
    fun invalidAngleOrConflictingDirectionCannotReuseCalibratedLabel() {
        assertEquals("INVALID_ANGLE", policy.evaluate(pitch.copy(value = AngleDegrees(120.0))).exclusionReason)
        assertEquals("DIRECTION_MISMATCH", policy.evaluate(pitch.copy(value = AngleDegrees(-30.0))).exclusionReason)
    }

    private fun withCorrectSamples(correct: Int) = pitch.copy(
        pitchEvidence = pitch.pitchEvidence!!.copy(calibration = calibration().copy(correctDirectionSamples = correct)),
    )

    private fun calibration() = pitch.pitchEvidence!!.calibration!!

    private fun assertExcluded(reason: String, calibration: PitchCalibrationEvidence) {
        val result = policy.evaluate(pitch.copy(pitchEvidence = pitch.pitchEvidence!!.copy(calibration = calibration)))
        assertEquals(PitchConfidence.UNCALIBRATED, result.confidence)
        assertEquals(reason, result.exclusionReason)
    }
}
