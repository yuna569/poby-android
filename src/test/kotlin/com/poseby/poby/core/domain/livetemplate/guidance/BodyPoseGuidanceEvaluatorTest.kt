package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.*
import org.junit.Assert.*
import org.junit.Test

class BodyPoseGuidanceEvaluatorTest {
    private val base = LiveTemplateTestFixtures.fullMetadata()
    private val arm = ArmPose(height = 1.0, spread = 0.6, elbowAngle = 90.0, faceDistance = 0.4)
    private val goal = BodyPose(1, arm)

    @Test fun directionalAdviceUsesCurrentErrorAndIsOptional() {
        val result = evaluate(goal, BodyPose(1, ArmPose(height = 0.0, spread = 0.0, elbowAngle = 160.0, faceDistance = 1.4)))
        assertEquals(listOf(GuidanceAction.RAISE_LEFT_ARM, GuidanceAction.SPREAD_LEFT_ARM,
            GuidanceAction.BEND_LEFT_ARM, GuidanceAction.HAND_TO_FACE_LEFT_ARM), result.take(4).map { it.action })
        assertTrue(result.all { it.assessment.participation == GuidanceParticipation.GUIDANCE_ONLY })
    }

    @Test fun reverseDirectionAndToleranceBoundaries() {
        val result = evaluate(goal, BodyPose(1, arm.copy(height = 1.6, spread = 1.0, elbowAngle = 50.0)))
        assertEquals(listOf(GuidanceAction.LOWER_LEFT_ARM, GuidanceAction.BRING_IN_LEFT_ARM,
            GuidanceAction.STRAIGHTEN_LEFT_ARM), result.take(3).map { it.action })
        assertTrue(evaluate(goal, BodyPose(1, arm.copy(elbowAngle = 110.0))).take(4)
            .all { it.status == GuidanceFieldStatus.MATCHED })
    }

    @Test fun missingAndStaleOrFutureObservationsArePendingNotSuccess() {
        for ((current, captured) in listOf(null to 1_000L, goal to 0L, goal to 3_000L)) {
            val result = BodyPoseGuidanceEvaluator.evaluate(template(goal), observation(current).copy(
                observedAtEpochMillis = 2_000L, bodyCapturedAtEpochMillis = captured))
            assertTrue(result.take(4).all { it.status == GuidanceFieldStatus.PENDING })
            assertTrue(result.take(4).all { it.assessment.matchScore == null })
        }
    }

    @Test fun unsupportedGuideAndMultiplePeopleAreExcluded() {
        listOf(null, BodyPose(0), BodyPose(2), goal.copy(version = "old")).forEach { target ->
            assertTrue(evaluate(target, goal).all { it.status == GuidanceFieldStatus.EXCLUDED })
        }
        assertTrue(evaluate(goal, BodyPose(2)).all { it.status == GuidanceFieldStatus.EXCLUDED })
        val partial = evaluate(BodyPose(1, ArmPose(height = 1.0)), goal)
        assertEquals(1, partial.count { it.status == GuidanceFieldStatus.MATCHED })
    }

    @Test fun oppositeScreenArmNeverSatisfiesTheGuide() {
        val two = BodyPose(1, arm, arm.copy(height = -1.0))
        val result = evaluate(two, two.mirrored())
        assertEquals(GuidanceFieldStatus.MISMATCHED, result.single { it.field == GuidanceField.BODY_LEFT_HEIGHT }.status)
        assertEquals(GuidanceFieldStatus.MISMATCHED, result.single { it.field == GuidanceField.BODY_RIGHT_HEIGHT }.status)
        assertTrue(evaluate(two, two).all { it.status == GuidanceFieldStatus.MATCHED })
    }

    @Test fun advisoryHoldRequiresDistinctFreshFramesAndResetsOnMissing() {
        val hold = AdvisoryMatchStabilizer(1_500, 300, 2)
        val matched = evaluate(goal, goal)
        assertEquals(GuidanceFieldStatus.MISMATCHED, hold.stabilize(matched, 1_000L).first().status)
        assertEquals(GuidanceFieldStatus.MISMATCHED, hold.stabilize(matched, 1_000L).first().status)
        assertEquals(GuidanceFieldStatus.MATCHED, hold.stabilize(matched, 1_300L).first().status)
        hold.stabilize(evaluate(goal, null), 1_400L)
        assertEquals(GuidanceFieldStatus.MISMATCHED, hold.stabilize(matched, 1_700L).first().status)
        hold.reset()
        assertEquals(GuidanceFieldStatus.MISMATCHED, hold.stabilize(matched, 2_000L).first().status)
    }

    private fun template(body: BodyPose?) = LiveTemplateTestFixtures.template(base.copy(outline = base.outline.copy(bodyPose = body)))
    private fun observation(body: BodyPose?) = RealtimeGuidanceObservation(
        subjectBoundingBox = RealtimeObservation.Observed(base.outline.boundingBox),
        pitch = RealtimeObservation.Observed(base.pitch.value), roll = RealtimeObservation.Observed(base.roll.value),
        cameraFacing = CameraFacing.REAR, cameraAspectRatio = base.outline.sourceAspectRatio,
        observedAtEpochMillis = 1_000L, bodyCapturedAtEpochMillis = 1_000L, bodyPose = body,
    )
    private fun evaluate(target: BodyPose?, current: BodyPose?) = BodyPoseGuidanceEvaluator.evaluate(
        template(target), observation(current),
    )
}
