package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.*
import org.junit.Assert.*
import org.junit.Test

class BodyPoseGuidanceSessionTest {
    private val base = LiveTemplateTestFixtures.fullMetadata()
    private val goal = BodyPose(1, ArmPose(height = 1.0))
    private val low = goal.copy(screenLeft = ArmPose(height = 0.0))

    @Test fun liveBodyInferenceIsEnabledOnlyForCurrentUsableSinglePersonGuide() {
        val session = RealtimeGuidanceSession()
        assertFalse(session.needsBodyPoseAnalysis())
        session.selectTemplate(template(), 0)
        assertTrue(session.needsBodyPoseAnalysis())
        for (body in listOf(null, BodyPose(0), BodyPose(2), BodyPose(1), goal.copy(version = "old"),
            BodyPose(1, ArmPose(faceDistance = 2.0)))) {
            session.selectTemplate(LiveTemplateTestFixtures.template(base.copy(outline = base.outline.copy(bodyPose = body))), 0)
            assertFalse(session.needsBodyPoseAnalysis())
        }
        session.selectTemplate(null, 0)
        assertFalse(session.needsBodyPoseAnalysis())
    }

    @Test fun bodyMismatchDoesNotBlockMintAndResolutionAdvancesExactlyOnce() {
        val session = session()
        session.completeAnalysis(observation(low, 1_000))
        val mint = session.completeAnalysis(observation(low, 1_400))
        assertTrue(mint.isCaptureReady)
        assertEquals(GuidanceAction.RAISE_LEFT_ARM, mint.instruction?.action)
        assertEquals(0L, mint.guidanceCompletionSequence)
        session.completeAnalysis(observation(goal, 1_800))
        val held = session.completeAnalysis(observation(goal, 2_200))
        assertEquals(GuidanceFieldStatus.MATCHED, status(held))
        assertEquals(GuidanceAction.RAISE_LEFT_ARM, held.instruction?.action)
        val ready = session.completeAnalysis(observation(goal, 2_600))
        assertTrue(ready.isCaptureReady)
        assertNull(ready.instruction)
        assertEquals(1L, ready.guidanceCompletionSequence)
        assertEquals(1L, session.completeAnalysis(observation(goal, 3_000)).guidanceCompletionSequence)
    }

    @Test fun staleMissingAndFutureJointsStopDirectionalAdviceWithoutResolvingIt() {
        for (missing in listOf(observation(null, 1_800), observation(goal, 1_800).copy(bodyCapturedAtEpochMillis = 0),
            observation(goal, 1_800).copy(bodyCapturedAtEpochMillis = 3_000))) {
            val session = session()
            session.completeAnalysis(observation(low, 1_000))
            session.completeAnalysis(observation(low, 1_400))
            val result = session.completeAnalysis(missing)
            assertTrue(result.isCaptureReady)
            assertEquals(GuidanceFieldStatus.PENDING, status(result))
            assertEquals(GuidanceAction.ALIGN_BODY_POSE, result.instruction?.action)
            assertEquals(0L, result.guidanceCompletionSequence)
        }
    }

    @Test fun severalPeopleExcludeBodyAdviceWithoutPlayingResolution() {
        val session = session()
        session.completeAnalysis(observation(low, 1_000))
        val result = session.completeAnalysis(observation(BodyPose(2), 1_400))
        assertEquals(GuidanceFieldStatus.EXCLUDED, status(result))
        assertNull(result.instruction)
        assertEquals(0L, result.guidanceCompletionSequence)
    }

    @Test fun cachedFrameCannotAdvanceSuccessAndGuideCameraRotationResetHold() {
        val session = session()
        session.completeAnalysis(observation(goal, 1_000))
        assertEquals(GuidanceFieldStatus.MISMATCHED, status(session.completeAnalysis(
            observation(goal, 1_400).copy(bodyCapturedAtEpochMillis = 1_000))))
        assertEquals(GuidanceFieldStatus.MATCHED, status(session.completeAnalysis(observation(goal, 1_800))))
        val front = observation(goal, 2_200).copy(cameraFacing = CameraFacing.FRONT)
        assertEquals(GuidanceFieldStatus.MISMATCHED, status(session.completeAnalysis(front)))
        assertEquals(GuidanceFieldStatus.MATCHED, status(session.completeAnalysis(front.copy(
            observedAtEpochMillis = 2_600, bodyCapturedAtEpochMillis = 2_600))))
        val rotated = front.copy(observedAtEpochMillis = 3_000, bodyCapturedAtEpochMillis = 3_000,
            deviceOrientation = PhysicalDeviceOrientation.LANDSCAPE_LEFT)
        assertEquals(GuidanceFieldStatus.MISMATCHED, status(session.completeAnalysis(rotated)))
        session.selectTemplate(template(), 3_200)
        assertEquals(GuidanceFieldStatus.MISMATCHED, status(session.completeAnalysis(observation(goal, 3_400))))
    }

    @Test fun analyzerFailureResetsBodyHold() {
        val session = session()
        session.completeAnalysis(observation(goal, 1_000))
        session.completeAnalysis(observation(goal, 1_400))
        val failed = session.completeAnalysis(observation(goal, 1_800).copy(subjectBoundingBox = RealtimeObservation.Unavailable))
        assertEquals(GuidanceReadiness.UNAVAILABLE, failed.readiness)
        assertEquals(GuidanceFieldStatus.MISMATCHED, status(session.completeAnalysis(observation(goal, 2_200))))
    }

    @Test fun existingExpressionAdvicePrecedesBodyThenReadyNeverFlashesBetweenTargets() {
        val smile = FaceExpression(1, smile = 0.9)
        val neutral = FaceExpression(1, smile = 0.1)
        val session = RealtimeGuidanceSession().also { it.selectTemplate(template(smile), 0) }
        fun frame(body: BodyPose, expression: FaceExpression, at: Long) = observation(body, at)
            .copy(faceExpression = expression, faceCapturedAtEpochMillis = at)
        session.completeAnalysis(frame(low, neutral, 1_000))
        assertEquals(GuidanceAction.SMILE, session.completeAnalysis(frame(low, neutral, 1_400)).instruction?.action)
        session.completeAnalysis(frame(low, smile, 1_800))
        assertEquals(GuidanceAction.SMILE, session.completeAnalysis(frame(low, smile, 2_200)).instruction?.action)
        val next = session.completeAnalysis(frame(low, smile, 2_600))
        assertTrue(next.isCaptureReady)
        assertEquals(GuidanceAction.RAISE_LEFT_ARM, next.instruction?.action)
        assertEquals(1L, next.guidanceCompletionSequence)
        session.completeAnalysis(frame(goal, smile, 3_000))
        assertEquals(GuidanceAction.RAISE_LEFT_ARM, session.completeAnalysis(frame(goal, smile, 3_400)).instruction?.action)
        val done = session.completeAnalysis(frame(goal, smile, 3_800))
        assertTrue(done.isCaptureReady)
        assertNull(done.instruction)
        assertEquals(2L, done.guidanceCompletionSequence)
    }

    @Test fun rightScreenArmIsNotAcceptedForLeftScreenTarget() {
        val result = RealtimeGuidanceEvaluator().evaluate(template(), observation(goal.mirrored(), 1_000))
        assertEquals(GuidanceFieldStatus.PENDING, result.fieldAssessments.single { it.field == GuidanceField.BODY_LEFT_HEIGHT }.status)
        assertTrue(result.allRequiredFieldsMatched)
    }

    private fun template(expression: FaceExpression? = null) = LiveTemplateTestFixtures.template(base.copy(
        outline = base.outline.copy(bodyPose = goal, faceExpression = expression)))
    private fun session() = RealtimeGuidanceSession().also { it.selectTemplate(template(), 0) }
    private fun observation(body: BodyPose?, at: Long) = RealtimeGuidanceObservation(
        subjectBoundingBox = RealtimeObservation.Observed(base.outline.boundingBox),
        subjectSilhouette = RealtimeObservation.Observed(requireNotNull(base.outline.silhouette)),
        pitch = RealtimeObservation.Observed(base.pitch.value), roll = RealtimeObservation.Observed(base.roll.value),
        cameraFacing = CameraFacing.REAR, cameraAspectRatio = base.outline.sourceAspectRatio,
        observedAtEpochMillis = at, bodyCapturedAtEpochMillis = at, bodyPose = body,
    )
    private fun status(snapshot: GuidanceSnapshot) = snapshot.fieldAssessments.single {
        it.field == GuidanceField.BODY_LEFT_HEIGHT
    }.status
}
