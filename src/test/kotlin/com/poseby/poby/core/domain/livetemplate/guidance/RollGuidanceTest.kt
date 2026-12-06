package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.*
import org.junit.Assert.*
import org.junit.Test

class RollGuidanceTest {
    private val base = LiveTemplateTestFixtures.fullMetadata()
    private val measured = base.roll.copy(value = AngleDegrees(-23.0))
    private val template = LiveTemplateTestFixtures.template(base.copy(roll = measured))
    private fun observation(roll: Double) = RealtimeGuidanceObservation(
        subjectBoundingBox = RealtimeObservation.Observed(base.outline.boundingBox),
        subjectSilhouette = RealtimeObservation.Observed(requireNotNull(base.outline.silhouette)),
        pitch = RealtimeObservation.Observed(base.pitch.value),
        roll = RealtimeObservation.Observed(AngleDegrees(roll)),
        cameraFacing = CameraFacing.REAR, cameraAspectRatio = base.outline.sourceAspectRatio,
        observedAtEpochMillis = 2_000L, pitchMeasuredAtEpochMillis = 2_000L,
    )
    @Test fun measuredRollBlocksCompletionAndOffersCorrectionInBothDirections() {
        for ((current, action) in listOf(0.0 to GuidanceAction.ROTATE_COUNTER_CLOCKWISE,
            -40.0 to GuidanceAction.ROTATE_CLOCKWISE)) {
            val result = RealtimeGuidanceEvaluator().evaluate(template, observation(current))
            assertFalse(result.allRequiredFieldsMatched)
            assertEquals(action, result.instruction?.action)
            assertEquals(GuidanceParticipation.READY_REQUIRED,
                result.fieldAssessments.single { it.field == GuidanceField.ROLL }.participation)
        }
        assertTrue(RealtimeGuidanceEvaluator().evaluate(template, observation(-23.0)).allRequiredFieldsMatched)
    }
    @Test fun missingAndStaleSensorsWaitWithoutDirectionalInstruction() {
        listOf(observation(-23.0).copy(pitchSensorStatus = PitchSensorStatus.STALE),
            observation(-23.0).copy(pitchMeasuredAtEpochMillis = 0L),
            observation(-23.0).copy(roll = RealtimeObservation.NotObserved)).forEach { obs ->
            val result = RealtimeGuidanceEvaluator().evaluate(template, obs)
            assertFalse(result.allRequiredFieldsMatched)
            assertEquals(GuidanceFieldStatus.PENDING, result.fieldAssessments.single { it.field == GuidanceField.ROLL }.status)
            assertNull(result.instruction)
        }
    }
    @Test fun oldModelBodyAndDefaultRollAreExcluded() {
        for (source in listOf(MetadataSource.POSE_GEOMETRY, MetadataSource.FACE_GEOMETRY,
            MetadataSource.STATISTICAL_PRIOR, MetadataSource.CAMERA_CALIBRATION_MODEL)) {
            val old = measured.copy(provenance = measured.provenance.copy(primarySource = source, analysisVersion = AnalysisVersion("old")))
            val result = RealtimeGuidanceEvaluator().evaluate(LiveTemplateTestFixtures.template(base.copy(roll = old)), observation(0.0))
            assertEquals(GuidanceFieldStatus.EXCLUDED, result.fieldAssessments.single { it.field == GuidanceField.ROLL }.status)
        }
    }
    @Test fun matchedRollHasReentryMarginAndGuideSelectionResetsIt() {
        val session = RealtimeGuidanceSession()
        session.selectTemplate(template, 0L)
        repeat(RealtimeGuidanceConfig.BALANCED.readyConsecutiveMatches) { session.completeAnalysis(observation(-23.0)) }
        fun status(current: Double) = session.completeAnalysis(observation(current)).fieldAssessments.single { it.field == GuidanceField.ROLL }.status
        assertEquals(GuidanceFieldStatus.MATCHED, status(-14.0))
        assertEquals(GuidanceFieldStatus.MISMATCHED, status(-12.0))
        session.selectTemplate(template, 0L)
        assertEquals(GuidanceFieldStatus.MISMATCHED, status(-14.0))
    }
}
