package com.poseby.poby.core.domain.livetemplate

import com.poseby.poby.core.domain.entities.RecommendedCameraFacing
import org.junit.Assert.assertEquals
import org.junit.Test

class CameraFacingRecommendationTest {
    @Test
    fun `statistical prior is represented as unknown`() {
        val estimate = LiveTemplateTestFixtures.estimate(
            value = CameraFacing.REAR,
            calibration = EstimateCalibration.Uncalibrated,
            source = MetadataSource.STATISTICAL_PRIOR,
        )

        assertEquals(
            RecommendedCameraFacing.UNKNOWN,
            estimate.toRecommendedCameraFacing(),
        )
    }

    @Test
    fun `low confidence evidence remains actionable`() {
        val estimate = MetadataEstimate(
            value = CameraFacing.FRONT,
            confidence = ConfidenceBreakdown(
                sourceReliability = Confidence.NONE,
                calibratedEstimatorConfidence = Confidence.NONE,
                observability = Confidence.NONE,
                crossCheckConsistency = Confidence.NONE,
            ),
            provenance = MetadataProvenance(
                primarySource = MetadataSource.STANDARD_EXIF,
                analysisVersion = AnalysisVersion("test"),
            ),
            calibration = EstimateCalibration.Uncalibrated,
        )

        assertEquals(
            RecommendedCameraFacing.FRONT,
            estimate.toRecommendedCameraFacing(),
        )
    }
}
