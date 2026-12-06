package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

import org.junit.Assert.*
import org.junit.Test

class AutoCaptureLayoutTest {
    private val face = CaptureRegion(0.3, 0.1, 0.7, 0.5)
    private val guide = CaptureGeometry(face = face, points = mapOf("left_eye" to CapturePoint(0.4, 0.2), "right_eye" to CapturePoint(0.6, 0.2)))
    private val evaluator = AutoCaptureLayoutEvaluator()
    @Test fun faceClippingFailsEvenWhenPersonBoxWouldFillTheScreen() {
        val frame = guide.copy(face = CaptureRegion(0.3, -0.1, 0.7, 0.3), points = guide.points.mapValues { it.value.copy(y = -0.02) })
        val checks = evaluator.evaluate(guide, frame, 1.0)
        assertTrue(checks.any { it.reason == "face_crop_top" && it.verdict == CaptureVerdict.FAIL })
        assertTrue(checks.any { it.reason == "visible_left_eye" && it.verdict == CaptureVerdict.FAIL })
    }
    @Test fun missingEyeIsUnknownNotClippedAndIntentionalGuideCropIsAllowed() {
        assertEquals(CaptureVerdict.UNKNOWN, evaluator.evaluate(guide, guide.copy(points = emptyMap()), 1.0).first { it.reason == "visible_left_eye" }.verdict)
        val croppedGuide = guide.copy(face = CaptureRegion(0.3, -0.1, 0.7, 0.3), points = emptyMap())
        assertFalse(evaluator.evaluate(croppedGuide, croppedGuide, 1.0).any { it.verdict == CaptureVerdict.FAIL })
    }
    @Test fun torsoAndShouldersAreIndependentOfArmsAndFace() {
        val torso = CaptureRegion(0.3, 0.5, 0.7, 0.9)
        val body = CaptureGeometry(torso = torso, points = mapOf("left_shoulder" to CapturePoint(.3,.5), "right_shoulder" to CapturePoint(.7,.5),
            "left_hip" to CapturePoint(.3,.9), "right_hip" to CapturePoint(.7,.9)))
        assertTrue(evaluator.evaluate(body, body, 1.0).all { it.verdict == CaptureVerdict.PASS })
        assertTrue(evaluator.evaluate(body, body.copy(torso = CaptureRegion(.3,.3,.7,.7)), 1.0).any { it.reason == "torso_position" && it.verdict == CaptureVerdict.FAIL })
    }
    @Test fun projectionDoesNotClampAwayOffscreenEvidence() {
        val result = guide.project(1.0, .5)
        assertEquals(.1, result.face!!.left, .000001)
        val edge = CaptureGeometry(face = CaptureRegion(0.0, 0.1, .4, .5)).project(1.0, .5)
        assertTrue(edge.face!!.left < 0)
    }
    @Test fun recommendationExclusionThresholdsDoNotChangeScoreTolerance() {
        val policy=AutoCaptureLayoutEvaluator(AutoCaptureLayoutConfig.recommendation())
        val shifted=guide.copy(face=CaptureRegion(.44,.1,.84,.5))
        val soft=evaluator.evaluate(guide,shifted,1.0).first { it.reason=="face_position" }
        val hard=policy.evaluate(guide,shifted,1.0).first { it.reason=="face_position" }
        assertEquals(CaptureVerdict.FAIL,soft.verdict)
        assertEquals(CaptureVerdict.PASS,hard.verdict)
        assertEquals(soft.score,hard.score)
        assertEquals(CaptureVerdict.FAIL,policy.evaluate(guide,guide.copy(face=CaptureRegion(.47,.1,.87,.5)),1.0).first { it.reason=="face_position" }.verdict)
        assertEquals(CaptureVerdict.FAIL,policy.evaluate(guide,guide.copy(face=CaptureRegion(.236,.036,.764,.564)),1.0).first { it.reason=="face_scale" }.verdict)
        assertEquals(CaptureVerdict.PASS,policy.cameraRoll(0.0,16.0)!!.verdict)
        assertEquals(CaptureVerdict.FAIL,policy.cameraRoll(0.0,16.01)!!.verdict)
        assertEquals(CaptureVerdict.UNKNOWN,policy.cameraRoll(0.0,null)!!.verdict)
        assertEquals(CaptureVerdict.PASS,policy.cameraRoll(179.0,-179.0)!!.verdict)
        assertNull(policy.cameraRoll(null,0.0))
    }
    @Test fun reflectionRoundTripPreservesCoordinates() {
        val result = guide.mirrored().mirrored()
        assertEquals(guide.face!!.left, result.face!!.left, .000001)
        assertEquals(guide.points.getValue("left_eye").x, result.points.getValue("left_eye").x, .000001)
    }
}
