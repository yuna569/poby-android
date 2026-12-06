package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.*
import org.junit.Assert.*
import org.junit.Test

class FacePoseGuidanceTest {
    private val base = LiveTemplateTestFixtures.fullMetadata()
    private fun pose(yaw: Double = 0.0, pitch: Double = 0.0, roll: Double = 0.0) =
        FacePose(1, AngleDegrees(yaw), AngleDegrees(pitch), AngleDegrees(roll))
    private fun observation(pose: FacePose?, captured: Long = 1_000L) = RealtimeGuidanceObservation(
        subjectBoundingBox = RealtimeObservation.Observed(base.outline.boundingBox),
        subjectSilhouette = RealtimeObservation.Observed(requireNotNull(base.outline.silhouette)),
        pitch = RealtimeObservation.Observed(base.pitch.value),
        roll = RealtimeObservation.Observed(base.roll.value),
        cameraFacing = CameraFacing.REAR,
        cameraAspectRatio = base.outline.sourceAspectRatio,
        observedAtEpochMillis = 1_000L,
        facePose = pose,
        faceCapturedAtEpochMillis = captured,
    )
    private fun template(pose: FacePose) = LiveTemplateTestFixtures.template(
        base.copy(outline = base.outline.copy(facePose = pose)),
    )
    private fun evaluate(target: FacePose, current: FacePose?, captured: Long = 1_000L) =
        RealtimeGuidanceEvaluator().evaluate(template(target), observation(current, captured))

    @Test fun independentAxesAreRequiredAndLargestErrorGuides() {
        val result = evaluate(pose(15.0, 30.0, 20.0), pose())
        assertFalse(result.allRequiredFieldsMatched)
        assertEquals(GuidanceAction.RAISE_FACE, result.instruction?.action)
        assertEquals(3, result.fieldAssessments.count { it.field in faceFields && it.status == GuidanceFieldStatus.MISMATCHED })
    }
    @Test fun eachAxisHasItsOwnCorrectiveAction() {
        listOf(
            pose(20.0) to GuidanceAction.TURN_FACE_RIGHT,
            pose(-20.0) to GuidanceAction.TURN_FACE_LEFT,
            pose(pitch = 20.0) to GuidanceAction.RAISE_FACE,
            pose(pitch = -20.0) to GuidanceAction.LOWER_FACE,
            pose(roll = 20.0) to GuidanceAction.TILT_FACE_LEFT,
            pose(roll = -20.0) to GuidanceAction.TILT_FACE_RIGHT,
        ).forEach { (target, action) -> assertEquals(action, evaluate(target, pose()).instruction?.action) }
    }
    @Test fun equalErrorsPreferYawThenPitchThenRoll() {
        assertEquals(GuidanceField.FACE_YAW, evaluate(pose(20.0,20.0,20.0), pose()).instruction?.field)
        assertEquals(GuidanceField.FACE_PITCH, evaluate(pose(0.0,30.0,20.0), pose()).instruction?.field)
    }
    @Test fun shortestAngleDifferenceAndInclusiveTolerance() {
        val result = evaluate(pose(179.0, 12.0, -8.0), pose(-179.0))
        assertTrue(result.allRequiredFieldsMatched)
        assertNull(result.instruction)
    }
    @Test fun pitchAllowsTwelveDegreesButOtherAxesKeepEightDegrees() {
        for (pitch in listOf(-12.0, 12.0)) assertTrue(evaluate(pose(pitch = pitch), pose()).allRequiredFieldsMatched)
        for (pitch in listOf(-12.1, 12.1)) assertFalse(evaluate(pose(pitch = pitch), pose()).allRequiredFieldsMatched)
        assertFalse(evaluate(pose(yaw = 8.1), pose()).allRequiredFieldsMatched)
        assertFalse(evaluate(pose(roll = 8.1), pose()).allRequiredFieldsMatched)
    }
    @Test fun missingOrStaleObservationIsPendingNotMatched() {
        listOf(null, FacePose(0)).forEach { current ->
            val result = evaluate(pose(), current)
            assertFalse(result.allRequiredFieldsMatched)
            assertTrue(result.fieldAssessments.filter { it.field in faceFields }.all { it.status == GuidanceFieldStatus.PENDING })
            assertNull(result.instruction)
        }
        val stale = RealtimeGuidanceEvaluator().evaluate(template(pose()), observation(pose()).copy(observedAtEpochMillis = 5_000L))
        assertFalse(stale.allRequiredFieldsMatched)
        assertNull(stale.instruction)
    }
    @Test fun multipleFacesOnEitherSideExcludeOnlyFaceFields() {
        listOf(FacePose(2) to pose(), pose() to FacePose(2)).forEach { (target, current) ->
            val result = evaluate(target, current)
            assertTrue(result.allRequiredFieldsMatched)
            assertTrue(result.fieldAssessments.filter { it.field in faceFields }.all { it.status == GuidanceFieldStatus.EXCLUDED })
            assertTrue(result.fieldAssessments.any { it.field == GuidanceField.OUTLINE })
        }
    }
    @Test fun unsupportedGuideAxisIsExcludedAndDetectedAxisStillCompared() {
        val result = evaluate(FacePose(1, yaw = AngleDegrees(25.0)), pose())
        assertEquals(GuidanceAction.TURN_FACE_RIGHT, result.instruction?.action)
        assertEquals(GuidanceFieldStatus.EXCLUDED, result.fieldAssessments.single { it.field == GuidanceField.FACE_PITCH }.status)
    }
    @Test fun previewMirrorFlipsYawAndRollExactlyOnceButNotPitch() {
        val input = pose(20.0, 30.0, 40.0)
        assertEquals(input, input.forPreview(CameraFacing.REAR))
        assertEquals(pose(-20.0,30.0,-40.0), input.forPreview(CameraFacing.FRONT))
        assertEquals(input, input.forPreview(CameraFacing.FRONT).forPreview(CameraFacing.FRONT))
    }
    @Test fun sessionClearsFaceAdviceImmediatelyWhenFacesBecomeAmbiguous() {
        val session = RealtimeGuidanceSession()
        session.selectTemplate(template(pose(pitch = 30.0)), 0L)
        assertEquals(GuidanceAction.RAISE_FACE, session.completeAnalysis(observation(pose())).instruction?.action)
        assertNull(session.completeAnalysis(observation(FacePose(2)).copy(observedAtEpochMillis = 2_000L)).instruction)
    }
    private val faceFields = setOf(GuidanceField.FACE_YAW, GuidanceField.FACE_PITCH, GuidanceField.FACE_ROLL)
}
