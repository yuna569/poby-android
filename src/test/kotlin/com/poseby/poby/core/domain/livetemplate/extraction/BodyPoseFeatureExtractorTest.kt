package com.poseby.poby.core.domain.livetemplate.extraction

import com.poseby.poby.core.domain.livetemplate.*
import org.junit.Assert.*
import org.junit.Test

class BodyPoseFeatureExtractorTest {
    @Test fun shouldersAndElbowsUsePixelsNotUncorrectedNormalizedCoordinates() {
        val square = extract(1.0)
        val wide = extract(2.0)
        assertEquals(square, wide)
        assertEquals(90.0, square.screenLeft!!.elbowAngle!!, 0.0001)
        assertEquals(0.5, square.screenLeft!!.spread!!, 0.0001)
        assertEquals(0.5, square.screenLeft!!.height!!, 0.0001)
    }

    @Test fun lowVisibilityMissingOrCroppedWristCannotProduceHeightBendOrHandGoal() {
        listOf(joint(0.1, 0.4, 0.1), joint(-0.1, 0.4), joint(0.1, 1.1)).forEach { wrist ->
            val result = BodyPoseFeatureExtractor.extract(listOf(pose().let {
                it.copy(landmarks = it.landmarks.toMutableList().apply { set(15, wrist) })
            }), 1, 1.0)
            assertNull(result.screenLeft?.height)
            assertNull(result.screenLeft?.elbowAngle)
            assertNull(result.screenLeft?.faceDistance)
            assertNotNull(result.screenLeft?.spread)
        }
    }

    @Test fun multiplePeopleAndNoPoseNeverInventUsableArms() {
        for (result in listOf(
            BodyPoseFeatureExtractor.extract(listOf(pose(), pose()), 1, 1.0),
            BodyPoseFeatureExtractor.extract(listOf(pose()), 2, 1.0),
            BodyPoseFeatureExtractor.extract(emptyList(), 1, 1.0),
            BodyPoseFeatureExtractor.extract(emptyList(), 0, 1.0),
        )) {
            assertNull(result.screenLeft)
            assertNull(result.screenRight)
        }
    }

    @Test fun horizontalReflectionSwapsDisplayedArmsExactlyOnce() {
        val original = extract(1.0)
        val mirrored = BodyPoseFeatureExtractor.extract(listOf(pose().let {
            it.copy(landmarks = it.landmarks.map { p -> p.copy(x = 1 - p.x) })
        }), 1, 1.0)
        assertEquals(original.screenLeft!!.height!!, mirrored.screenRight!!.height!!, 0.0001)
        assertEquals(original, original.mirrored().mirrored())
    }

    @Test fun malformedFeaturesAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { ArmPose(height = Double.NaN) }
        assertThrows(IllegalArgumentException::class.java) { ArmPose(elbowAngle = 181.0) }
        assertThrows(IllegalArgumentException::class.java) { ArmPose(faceDistance = -1.0) }
        assertThrows(IllegalArgumentException::class.java) { BodyPose(2, ArmPose()) }
    }
    private fun extract(aspect: Double) = BodyPoseFeatureExtractor.extract(listOf(pose(aspect)), 1, aspect)
    private fun pose(aspect: Double = 1.0): PoseObservation {
        val joints = MutableList(33) { joint(0.0, 0.0, 0.0) }
        joints[0] = joint(0.3 / aspect, 0.2)
        joints[11] = joint(0.2 / aspect, 0.5)
        joints[12] = joint(0.4 / aspect, 0.5)
        joints[13] = joint(0.1 / aspect, 0.5)
        joints[15] = joint(0.1 / aspect, 0.4)
        joints[14] = joint(0.5 / aspect, 0.5)
        joints[16] = joint(0.5 / aspect, 0.7)
        joints[23] = joint(0.2 / aspect, 0.8)
        joints[24] = joint(0.4 / aspect, 0.8)
        return PoseObservation(joints, emptyList())
    }
    private fun joint(x: Double, y: Double, confidence: Double = 1.0) = NormalizedLandmarkObservation(
        x, y, 0.0, Confidence.of(confidence), Confidence.of(confidence),
    )
}
