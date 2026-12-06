package com.poseby.poby.core.domain.livetemplate

import org.junit.Assert.assertEquals
import org.junit.Test

class PitchSourcePolicyTest {
    private val policy = PitchSourcePolicy()
    private val measured = LiveTemplateTestFixtures.fullMetadata().pitch.copy(pitchEvidence = null)

    @Test fun sensorMeasurementNeedsNoCalibrationDataset() {
        assertEquals(PitchInformationSource.MEASURED, policy.evaluate(measured).informationSource)
    }

    @Test fun legacyModelVariantsCannotProvideCameraGuidanceOrReusableAngles() {
        for (variant in listOf("v1", "fp16-v1", "int8-weights-v1", "fp16-weights-fp32-compute-v1+pinhole-rp-lm-v1", "future")) {
            val model = measured.copy(provenance = measured.provenance.copy(
                primarySource = MetadataSource.CAMERA_CALIBRATION_MODEL,
                analysisVersion = AnalysisVersion("geocalib-pinhole-onnx-$variant")))
            assertEquals(PitchInformationSource.UNAVAILABLE, policy.evaluate(model).informationSource)
            assertEquals(false, PitchEstimateReuse.canReuse(model))
            assertEquals(false, RollEstimateReuse.canReuse(model))
        }
    }

    @Test fun exifContainerPriorAndGeometryCannotBecomeMeasurements() {
        for (source in listOf(MetadataSource.STANDARD_EXIF, MetadataSource.POBY_METADATA,
            MetadataSource.STATISTICAL_PRIOR, MetadataSource.VANISHING_POINT_GEOMETRY)) {
            assertEquals(PitchInformationSource.UNAVAILABLE, policy.evaluate(measured.copy(
                provenance = measured.provenance.copy(primarySource = source))).informationSource)
        }
    }

    @Test fun invalidMeasuredAngleIsExcluded() {
        assertEquals(PitchInformationSource.UNAVAILABLE, policy.evaluate(measured.copy(value = AngleDegrees(100.0))).informationSource)
    }
}
