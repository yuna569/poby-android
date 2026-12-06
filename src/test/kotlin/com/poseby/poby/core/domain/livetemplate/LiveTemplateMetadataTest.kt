package com.poseby.poby.core.domain.livetemplate

import com.poseby.poby.core.domain.entities.BoundingBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class LiveTemplateMetadataTest {
    @Test
    fun fullGuidance_requiresActiveMetadataAndAllowsDeferredOpticsToBeAbsent() {
        val metadata = LiveTemplateTestFixtures.fullMetadata()
        val template = LiveTemplateTestFixtures.template(metadata)

        assertEquals(TemplateGuidanceMode.FULL_GUIDANCE, template.guidanceMode)
        assertEquals(SINGLE_PERSON_COUNT, metadata.personCount)
        assertEquals(
            LiveTemplateTestFixtures.PITCH_DEGREES,
            metadata.pitch.value.value,
            DOUBLE_DELTA,
        )
        assertEquals(CameraFacing.REAR, metadata.cameraFacing.value)
        assertEquals(CameraFacing.REAR, metadata.cameraSettings.cameraFacing)
        assertEquals(
            LiveTemplateTestFixtures.ZOOM_RATIO,
            metadata.cameraSettings.zoomRatio.value,
            DOUBLE_DELTA,
        )
        assertNull(metadata.horizontalFieldOfView)
        assertNull(metadata.verticalFieldOfView)
        assertNull(metadata.lensClass)
        assertEquals(
            LiveTemplateTestFixtures.DISTANCE_METERS,
            metadata.subjectDistance.value.value,
            DOUBLE_DELTA,
        )
    }

    @Test
    fun fullGuidance_preservesDeferredOpticsWhenTheyAreAlreadyKnown() {
        val metadata = LiveTemplateTestFixtures.fullMetadata(
            horizontalFieldOfView = LiveTemplateTestFixtures.horizontalFieldOfViewEstimate(),
            verticalFieldOfView = LiveTemplateTestFixtures.verticalFieldOfViewEstimate(),
            lensClass = LiveTemplateTestFixtures.lensClassEstimate(),
        )

        assertEquals(
            LiveTemplateTestFixtures.HORIZONTAL_FOV_DEGREES,
            requireNotNull(metadata.horizontalFieldOfView).value.value,
            DOUBLE_DELTA,
        )
        assertEquals(
            LiveTemplateTestFixtures.VERTICAL_FOV_DEGREES,
            requireNotNull(metadata.verticalFieldOfView).value.value,
            DOUBLE_DELTA,
        )
        assertEquals(LensClass.WIDE, metadata.lensClass?.value)
    }

    @Test
    fun cameraSettings_useStoredFacingAndZoomEvenWhenConfidenceIsLow() {
        val metadata = LiveTemplateTestFixtures.fullMetadata().copy(
            zoomRatio = lowConfidenceEstimate(ZoomRatio(LOW_CONFIDENCE_ZOOM_RATIO)),
            cameraFacing = lowConfidenceEstimate(CameraFacing.FRONT),
        )

        assertEquals(CameraFacing.FRONT, metadata.cameraSettings.cameraFacing)
        assertEquals(
            LOW_CONFIDENCE_ZOOM_RATIO,
            metadata.cameraSettings.zoomRatio.value,
            DOUBLE_DELTA,
        )
    }

    @Test
    fun outlineOnly_preservesReasonWithoutCameraMetadata() {
        val metadata = TemplateMetadata.OutlineOnly(
            outline = LiveTemplateTestFixtures.outline(),
            personCount = MULTIPLE_PERSON_COUNT,
            reason = OutlineOnlyReason.MULTIPLE_PEOPLE,
        )

        assertEquals(TemplateGuidanceMode.OUTLINE_ONLY, metadata.guidanceMode)
        assertEquals(MULTIPLE_PERSON_COUNT, metadata.personCount)
        assertEquals(OutlineOnlyReason.MULTIPLE_PEOPLE, metadata.reason)
        assertNull(metadata.cameraSettings)
    }

    @Test
    fun outlineOnly_rejectsPersonCountThatContradictsReason() {
        assertThrows(IllegalArgumentException::class.java) {
            TemplateMetadata.OutlineOnly(
                outline = LiveTemplateTestFixtures.outline(),
                personCount = SINGLE_PERSON_COUNT,
                reason = OutlineOnlyReason.NO_PERSON,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            TemplateMetadata.OutlineOnly(
                outline = LiveTemplateTestFixtures.outline(),
                personCount = SINGLE_PERSON_COUNT,
                reason = OutlineOnlyReason.MULTIPLE_PEOPLE,
            )
        }
    }

    @Test
    fun subjectOutline_rejectsNonNormalizedOrEmptyBounds() {
        INVALID_BOUNDING_BOXES.forEach { boundingBox ->
            assertThrows(IllegalArgumentException::class.java) {
                LiveTemplateTestFixtures.outline(boundingBox)
            }
        }
    }

    private fun <T> lowConfidenceEstimate(value: T): MetadataEstimate<T> = MetadataEstimate(
        value = value,
        confidence = ConfidenceBreakdown(
            sourceReliability = Confidence.NONE,
            calibratedEstimatorConfidence = Confidence.NONE,
            observability = Confidence.NONE,
            crossCheckConsistency = Confidence.NONE,
        ),
        provenance = LiveTemplateTestFixtures.provenance(MetadataSource.STATISTICAL_PRIOR),
        calibration = EstimateCalibration.Uncalibrated,
    )

    companion object {
        private const val DOUBLE_DELTA = 0.0
        private const val LOW_CONFIDENCE_ZOOM_RATIO = 2.0
        private const val SINGLE_PERSON_COUNT = 1
        private const val MULTIPLE_PERSON_COUNT = 2
        private val INVALID_BOUNDING_BOXES = listOf(
            BoundingBox(left = -0.1f, top = 0f, right = 0.5f, bottom = 0.5f),
            BoundingBox(left = 0.5f, top = 0f, right = 0.5f, bottom = 0.5f),
            BoundingBox(left = 0f, top = 0.7f, right = 0.5f, bottom = 0.6f),
            BoundingBox(left = 0f, top = 0f, right = 1.1f, bottom = 1f),
        )
    }
}
