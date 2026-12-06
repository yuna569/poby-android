package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.AngleDegrees
import com.poseby.poby.core.domain.livetemplate.CameraFacing
import com.poseby.poby.core.domain.livetemplate.GuidanceAction
import com.poseby.poby.core.domain.livetemplate.GuidanceField
import com.poseby.poby.core.domain.livetemplate.GuidanceFieldStatus
import com.poseby.poby.core.domain.livetemplate.GuidanceParticipation
import com.poseby.poby.core.domain.livetemplate.GuidanceReadiness
import com.poseby.poby.core.domain.livetemplate.LiveTemplateTestFixtures
import com.poseby.poby.core.domain.livetemplate.PitchDirection
import com.poseby.poby.core.domain.livetemplate.PitchDirectionClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PitchGuidanceEvaluatorTest {
    private val metadata = LiveTemplateTestFixtures.fullMetadata()
    private val evaluator = PitchGuidanceEvaluator()

    @Test
    fun directionBoundaryIncludesTenDegreesAndUsesDownwardPositiveSign() {
        val classifier = PitchDirectionClassifier()
        assertEquals(PitchDirection.UPWARD, classifier.classify(-10.01))
        assertEquals(PitchDirection.LEVEL, classifier.classify(-10.0))
        assertEquals(PitchDirection.LEVEL, classifier.classify(10.0))
        assertEquals(PitchDirection.DOWNWARD, classifier.classify(10.01))
    }

    @Test
    fun categoryComparisonAcceptsDifferentAnglesWithinSameDirection() {
        val upward = metadata.pitch.copy(
            value = AngleDegrees(-60.0),
            pitchEvidence = LiveTemplateTestFixtures.validatedPitchEvidence(PitchDirection.UPWARD),
        )
        assertEquals(GuidanceFieldStatus.MATCHED, evaluator.evaluate(upward, observation(-20.0)).assessment.status)
        assertEquals(GuidanceAction.TILT_UP, evaluator.evaluate(upward, observation(20.0)).instruction?.action)
        assertEquals(GuidanceAction.TILT_DOWN, evaluator.evaluate(metadata.pitch, observation(-20.0)).instruction?.action)
    }

    @Test
    fun measuredRequiresMatch_modelAndPriorAreExcluded() {
        val high = evaluator.evaluate(metadata.pitch, observation(20.0))
        assertEquals(GuidanceParticipation.READY_REQUIRED, high.assessment.participation)
        assertEquals(GuidanceFieldStatus.MISMATCHED, high.assessment.status)
        val medium = evaluator.evaluate(estimatedPitch(), observation(20.0))
        assertEquals(GuidanceParticipation.GUIDANCE_ONLY, medium.assessment.participation)
        assertEquals(GuidanceFieldStatus.EXCLUDED, medium.assessment.status)
        assertNull(medium.instruction)
        val low = evaluator.evaluate(metadata.pitch.copy(provenance = metadata.pitch.provenance.copy(primarySource = com.poseby.poby.core.domain.livetemplate.MetadataSource.STATISTICAL_PRIOR)), observation(20.0))
        assertEquals(GuidanceFieldStatus.EXCLUDED, low.assessment.status)
        assertNull(low.instruction)
        assertEquals(GuidanceFieldStatus.MISMATCHED, evaluator.evaluate(metadata.pitch.copy(pitchEvidence = null), observation(20.0)).assessment.status)
    }

    @Test
    fun highConfidenceTemporarySensorLossOrStaleDataIsPending() {
        listOf(PitchSensorStatus.TEMPORARILY_UNAVAILABLE, PitchSensorStatus.STALE).forEach { status ->
            val result = evaluator.evaluate(metadata.pitch, observation().copy(pitchSensorStatus = status))
            assertEquals(GuidanceFieldStatus.PENDING, result.assessment.status)
            assertEquals(GuidanceParticipation.READY_REQUIRED, result.assessment.participation)
            assertNull(result.instruction)
        }
        assertEquals(GuidanceFieldStatus.PENDING, evaluator.evaluate(metadata.pitch, observation().copy(pitchMeasuredAtEpochMillis = 0L)).assessment.status)
        assertEquals(GuidanceFieldStatus.PENDING, evaluator.evaluate(metadata.pitch, observation().copy(pitchMeasuredAtEpochMillis = OBSERVED_AT + 1L)).assessment.status)
        assertEquals(GuidanceFieldStatus.EXCLUDED, evaluator.evaluate(metadata.pitch, observation().copy(pitchSensorStatus = PitchSensorStatus.UNSUPPORTED)).assessment.status)
    }

    @Test
    fun hysteresisPreventsDirectionChangesUntilTwoDegreesPastBoundary() {
        val stabilizer = PitchDirectionStabilizer()
        assertEquals(PitchDirection.LEVEL, stabilizer.onDegrees(0.0))
        assertEquals(PitchDirection.LEVEL, stabilizer.onDegrees(12.0))
        assertEquals(PitchDirection.DOWNWARD, stabilizer.onDegrees(12.01))
        assertEquals(PitchDirection.DOWNWARD, stabilizer.onDegrees(8.01))
        assertEquals(PitchDirection.LEVEL, stabilizer.onDegrees(8.0))
        assertEquals(PitchDirection.LEVEL, stabilizer.onDegrees(-12.0))
        assertEquals(PitchDirection.UPWARD, stabilizer.onDegrees(-12.01))
        assertEquals(PitchDirection.UPWARD, stabilizer.onDegrees(-8.01))
        assertEquals(PitchDirection.LEVEL, stabilizer.onDegrees(-8.0))
    }

    @Test
    fun legacyModelMismatchHasNoGuidanceAndDoesNotBlockCaptureReady() {
        val session = RealtimeGuidanceSession()
        val medium = metadata.copy(pitch = estimatedPitch())
        session.selectTemplate(LiveTemplateTestFixtures.template(medium), 0L)
        session.completeAnalysis(observation(20.0))
        val result = session.completeAnalysis(observation(20.0).copy(observedAtEpochMillis = OBSERVED_AT + 1L))
        assertEquals(GuidanceReadiness.READY, result.readiness)
        assertNull(result.instruction)
        assertTrue(result.isCaptureReady)
    }

    @Test
    fun temporarySensorLossBlocksNewReadyAndCaptureUntilRecovered() {
        val session = RealtimeGuidanceSession()
        session.selectTemplate(LiveTemplateTestFixtures.template(), 0L)
        session.completeAnalysis(observation())
        session.completeAnalysis(observation())
        val pending = session.completeAnalysis(observation().copy(pitchSensorStatus = PitchSensorStatus.STALE))
        assertFalse(pending.isCaptureReady)
        val secondPending = session.completeAnalysis(observation().copy(pitchSensorStatus = PitchSensorStatus.STALE))
        assertEquals(GuidanceReadiness.NOT_READY, secondPending.readiness)
        session.completeAnalysis(observation())
        assertTrue(session.completeAnalysis(observation()).isCaptureReady)
    }

    @Test
    fun selectionAndInvalidSampleResetDirectionHistory() {
        val session = RealtimeGuidanceSession()
        val template = LiveTemplateTestFixtures.template()
        session.selectTemplate(template, 0L)
        session.completeAnalysis(observation(0.0))
        assertEquals(GuidanceFieldStatus.MATCHED, session.completeAnalysis(observation(11.0)).fieldAssessments.single { it.field == GuidanceField.PITCH }.status)
        session.selectTemplate(template, 0L)
        assertEquals(GuidanceFieldStatus.MISMATCHED, session.completeAnalysis(observation(11.0)).fieldAssessments.single { it.field == GuidanceField.PITCH }.status)
        session.completeAnalysis(observation().copy(pitchSensorStatus = PitchSensorStatus.STALE))
        assertEquals(GuidanceFieldStatus.MATCHED, session.completeAnalysis(observation(9.0)).fieldAssessments.single { it.field == GuidanceField.PITCH }.status)
    }

    @Test
    fun sensorLossImmediatelyRemovesPreviouslyDisplayedPitchInstruction() {
        val session = RealtimeGuidanceSession()
        session.selectTemplate(LiveTemplateTestFixtures.template(), 0L)
        assertEquals(GuidanceField.PITCH, session.completeAnalysis(observation(20.0)).instruction?.field)
        val pending = session.completeAnalysis(observation().copy(pitchSensorStatus = PitchSensorStatus.STALE))
        assertNull(pending.instruction)
        assertEquals(GuidanceFieldStatus.PENDING, pending.fieldAssessments.single { it.field == GuidanceField.PITCH }.status)
    }

    @Test
    fun cameraSwitchResetsDirectionHistory() {
        val session = RealtimeGuidanceSession()
        session.selectTemplate(LiveTemplateTestFixtures.template(), 0L)
        session.completeAnalysis(observation(0.0))
        assertEquals(GuidanceFieldStatus.MATCHED, session.completeAnalysis(observation(11.0)).fieldAssessments.single { it.field == GuidanceField.PITCH }.status)
        val switched = session.completeAnalysis(observation(11.0).copy(cameraFacing = CameraFacing.FRONT))
        assertEquals(GuidanceFieldStatus.MISMATCHED, switched.fieldAssessments.single { it.field == GuidanceField.PITCH }.status)
    }

    @Test
    fun legacyModelCannotReappearAfterDirectionChanges() {
        val session = mediumSession()
        session.completeAnalysis(observation(20.0))
        assertEquals(GuidanceReadiness.READY, session.completeAnalysis(observation(20.0)).readiness)

        assertNull(session.completeAnalysis(observation(-20.0)).instruction)
        assertNull(session.completeAnalysis(observation(-20.0)).instruction)
        val changed = session.completeAnalysis(observation(-20.0))
        assertNull(changed.instruction)
        assertTrue(changed.isCaptureReady)
    }

    @Test
    fun legacyModelHasNoGuidanceCompletionOrHistory() {
        val session = mediumSession()
        session.completeAnalysis(observation(20.0))
        session.completeAnalysis(observation(20.0))

        val resolving = session.completeAnalysis(observation(0.0))
        val resolved = session.completeAnalysis(observation(0.0))
        assertNull(resolving.instruction)
        assertNull(resolved.instruction)
        assertEquals(0L, resolving.guidanceCompletionSequence)
        assertEquals(0L, resolved.guidanceCompletionSequence)
        assertNull(session.completeAnalysis(observation(-20.0)).instruction)
    }

    @Test
    fun requiredPitchInstructionIsClearedWhenReadinessBecomesReady() {
        val session = RealtimeGuidanceSession()
        session.selectTemplate(LiveTemplateTestFixtures.template(), 0L)
        session.completeAnalysis(observation(20.0))
        assertEquals(GuidanceAction.TILT_UP, session.completeAnalysis(observation(20.0)).instruction?.action)
        session.completeAnalysis(observation(0.0))
        val ready = session.completeAnalysis(observation(0.0))
        assertEquals(GuidanceReadiness.READY, ready.readiness)
        assertNull(ready.instruction)
    }

    private fun estimatedPitch() = metadata.pitch.copy(
        provenance = metadata.pitch.provenance.copy(
            primarySource = com.poseby.poby.core.domain.livetemplate.MetadataSource.CAMERA_CALIBRATION_MODEL,
            analysisVersion = com.poseby.poby.core.domain.livetemplate.AnalysisVersion("geocalib-pinhole-onnx-fp16-v1")),
        pitchEvidence = null,
    )

    private fun mediumSession(): RealtimeGuidanceSession {
        val medium = metadata.copy(
            pitch = estimatedPitch(),
        )
        return RealtimeGuidanceSession().apply {
            selectTemplate(LiveTemplateTestFixtures.template(medium), 0L)
        }
    }

    private fun observation(pitch: Double = 0.0) = RealtimeGuidanceObservation(
        subjectBoundingBox = RealtimeObservation.Observed(metadata.outline.boundingBox),
        subjectSilhouette = RealtimeObservation.Observed(LiveTemplateTestFixtures.silhouette()),
        pitch = RealtimeObservation.Observed(AngleDegrees(pitch)),
        roll = RealtimeObservation.Observed(metadata.roll.value),
        cameraFacing = CameraFacing.REAR,
        cameraAspectRatio = LiveTemplateTestFixtures.SOURCE_ASPECT_RATIO,
        observedAtEpochMillis = OBSERVED_AT,
    )

    private companion object {
        const val OBSERVED_AT = 2_000L
    }
}
