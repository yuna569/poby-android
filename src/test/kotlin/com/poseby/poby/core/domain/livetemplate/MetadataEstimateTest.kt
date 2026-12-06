package com.poseby.poby.core.domain.livetemplate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MetadataEstimateTest {
    @Test
    fun confidenceBreakdown_multipliesAllFactors() {
        val confidence = LiveTemplateTestFixtures.confidence()

        assertEquals(
            LiveTemplateTestFixtures.EXPECTED_COMBINED_CONFIDENCE,
            confidence.combined.value,
            DOUBLE_DELTA,
        )
    }

    @Test
    fun confidence_rejectsOutOfRangeAndNonFiniteValues() {
        INVALID_CONFIDENCE_VALUES.forEach { value ->
            assertThrows(IllegalArgumentException::class.java) {
                Confidence.of(value)
            }
        }
    }

    @Test
    fun provenance_rejectsDuplicatedPrimarySource() {
        assertThrows(IllegalArgumentException::class.java) {
            MetadataProvenance(
                primarySource = MetadataSource.STANDARD_EXIF,
                supportingSources = setOf(MetadataSource.STANDARD_EXIF),
                analysisVersion = AnalysisVersion(LiveTemplateTestFixtures.ANALYSIS_VERSION),
            )
        }
    }

    @Test
    fun calibration_rejectsNegativeError() {
        assertThrows(IllegalArgumentException::class.java) {
            EstimateCalibration.AbsoluteError(
                value = NEGATIVE_ERROR,
                unit = AbsoluteErrorUnit.DEGREES,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            EstimateCalibration.RelativeError(NEGATIVE_ERROR)
        }
    }

    companion object {
        private const val DOUBLE_DELTA = 1e-12
        private const val NEGATIVE_ERROR = -0.01
        private val INVALID_CONFIDENCE_VALUES = listOf(
            NEGATIVE_ERROR,
            1.01,
            Double.NaN,
            Double.POSITIVE_INFINITY,
        )
    }
}
