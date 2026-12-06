package com.poseby.poby.core.domain.livetemplate

import org.junit.Assert.assertEquals
import org.junit.Test

class GuidanceAccuracyConfigTest {
    private val config = GuidanceAccuracyConfig.BALANCED

    @Test
    fun balancedPolicy_includesConfiguredBoundaryValues() {
        assertEquals(
            GuidanceEligibility.Eligible,
            config.eligibility(
                GuidanceAccuracyField.PITCH,
                angleEstimate(PITCH_ROLL_BOUNDARY_DEGREES),
            ),
        )
    }

    @Test
    fun balancedPolicy_excludesValuesOutsideConfiguredBoundary() {
        assertExcluded(
            expectedReason = GuidanceExclusionReason.EXPECTED_ERROR_TOO_HIGH,
            actual = config.eligibility(
                GuidanceAccuracyField.ROLL,
                angleEstimate(PITCH_ROLL_OUTSIDE_DEGREES),
            ),
        )
    }

    @Test
    fun balancedPolicy_excludesStatisticalPriorEvenWhenErrorIsSmall() {
        val estimate = LiveTemplateTestFixtures.estimate(
            value = AngleDegrees(LiveTemplateTestFixtures.PITCH_DEGREES),
            calibration = EstimateCalibration.AbsoluteError(
                SMALL_ERROR_DEGREES,
                AbsoluteErrorUnit.DEGREES,
            ),
            source = MetadataSource.STATISTICAL_PRIOR,
        )

        assertExcluded(
            GuidanceExclusionReason.SOURCE_NOT_ALLOWED,
            config.eligibility(GuidanceAccuracyField.PITCH, estimate),
        )
    }

    @Test
    fun balancedPolicy_excludesUncalibratedAndUnconfiguredFields() {
        val uncalibrated = LiveTemplateTestFixtures.estimate(
            value = AngleDegrees(LiveTemplateTestFixtures.PITCH_DEGREES),
            calibration = EstimateCalibration.Uncalibrated,
        )
        val facing = LiveTemplateTestFixtures.estimate(
            value = CameraFacing.REAR,
            calibration = EstimateCalibration.CategoricalError(
                Confidence.of(CATEGORICAL_ERROR_PROBABILITY),
            ),
        )

        assertExcluded(
            GuidanceExclusionReason.UNCALIBRATED,
            config.eligibility(GuidanceAccuracyField.PITCH, uncalibrated),
        )
        assertExcluded(
            GuidanceExclusionReason.NO_THRESHOLD_CONFIGURED,
            config.eligibility(GuidanceAccuracyField.CAMERA_FACING, facing),
        )
    }

    @Test
    fun balancedPolicy_rejectsMismatchedErrorUnit() {
        val estimate = LiveTemplateTestFixtures.estimate(
            value = AngleDegrees(LiveTemplateTestFixtures.PITCH_DEGREES),
            calibration = EstimateCalibration.AbsoluteError(
                SMALL_ERROR_DEGREES,
                AbsoluteErrorUnit.METERS,
            ),
        )

        assertExcluded(
            GuidanceExclusionReason.ERROR_UNIT_MISMATCH,
            config.eligibility(GuidanceAccuracyField.PITCH, estimate),
        )
    }

    private fun angleEstimate(errorDegrees: Double): MetadataEstimate<AngleDegrees> =
        LiveTemplateTestFixtures.estimate(
            value = AngleDegrees(LiveTemplateTestFixtures.PITCH_DEGREES),
            calibration = EstimateCalibration.AbsoluteError(
                errorDegrees,
                AbsoluteErrorUnit.DEGREES,
            ),
        )

    private fun assertExcluded(
        expectedReason: GuidanceExclusionReason,
        actual: GuidanceEligibility,
    ) {
        assertEquals(GuidanceEligibility.Excluded(expectedReason), actual)
    }

    companion object {
        private const val PITCH_ROLL_BOUNDARY_DEGREES = 8.0
        private const val PITCH_ROLL_OUTSIDE_DEGREES = 8.01
        private const val SMALL_ERROR_DEGREES = 1.0
        private const val CATEGORICAL_ERROR_PROBABILITY = 0.1
    }
}
