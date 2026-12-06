package com.poseby.poby.core.domain.livetemplate.extraction

import com.poseby.poby.core.domain.livetemplate.Confidence
import org.junit.Assert.*
import org.junit.Test

class CaptureBodyGeometryExtractorTest {
    @Test fun keepsConfidentOffscreenJointsButDoesNotInventMissingTorso() {
        val landmarks = MutableList(33) { joint(0.0, 0.0, 0.0) }
        landmarks[0] = joint(0.5, -0.1)
        landmarks[11] = joint(0.2, 0.4)
        landmarks[12] = joint(0.8, 0.4)
        landmarks[23] = joint(0.3, 0.9)
        val geometry = CaptureBodyGeometryExtractor.extract(listOf(PoseObservation(landmarks, emptyList())))!!
        assertFalse(geometry.points.getValue("nose").visible)
        assertEquals(-0.1, geometry.points.getValue("nose").y, 0.0)
        assertFalse(geometry.points.containsKey("right_hip"))
        assertNull(geometry.torso)
        landmarks[24] = joint(0.7, 0.9)
        val complete = CaptureBodyGeometryExtractor.extract(listOf(PoseObservation(landmarks, emptyList())))!!
        assertEquals(0.6, complete.torso!!.width, 0.000001)
        assertEquals(0.5, complete.torso!!.height, 0.000001)
    }

    @Test fun multiplePeopleDoNotProduceMixedAnchors() {
        val pose = PoseObservation(List(33) { joint(0.5, 0.5) }, emptyList())
        assertNull(CaptureBodyGeometryExtractor.extract(emptyList()))
        assertNull(CaptureBodyGeometryExtractor.extract(listOf(pose, pose)))
    }

    private fun joint(x: Double, y: Double, confidence: Double = 1.0) =
        NormalizedLandmarkObservation(x, y, 0.0, Confidence.of(confidence), Confidence.of(confidence))
}
