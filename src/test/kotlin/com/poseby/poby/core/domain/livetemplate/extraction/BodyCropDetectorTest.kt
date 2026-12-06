package com.poseby.poby.core.domain.livetemplate.extraction

import com.poseby.poby.core.domain.livetemplate.BodyRegion
import com.poseby.poby.core.domain.livetemplate.Confidence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyCropDetectorTest {
    private val detector = BodyCropDetector(
        BodyCropDetectionConfig(
            borderMargin = BORDER_MARGIN,
            minimumLandmarkObservability = Confidence.of(MINIMUM_OBSERVABILITY),
        ),
    )

    @Test
    fun fullyVisiblePose_hasNoCroppedRegions() {
        assertTrue(detector.detect(visiblePose()).isEmpty())
    }

    @Test
    fun headAtTopBorder_marksHeadAndFaceAsCropped() {
        val landmarks = visibleLandmarks().toMutableList()
        for (index in HEAD_LANDMARK_INDICES) {
            landmarks[index] = landmarks[index].copy(y = CROPPED_TOP_Y)
        }

        val cropped = detector.detect(
            PoseObservation(landmarks = landmarks, worldLandmarks = emptyList()),
        )

        assertEquals(setOf(BodyRegion.HEAD, BodyRegion.FACE), cropped)
    }

    @Test
    fun unobservableFootLandmarks_markOnlyThatFootAsCropped() {
        val landmarks = visibleLandmarks().toMutableList()
        for (index in LEFT_FOOT_LANDMARK_INDICES) {
            landmarks[index] = landmarks[index].copy(
                visibility = Confidence.NONE,
                presence = Confidence.NONE,
            )
        }

        val cropped = detector.detect(
            PoseObservation(landmarks = landmarks, worldLandmarks = emptyList()),
        )

        assertEquals(setOf(BodyRegion.LEFT_FOOT), cropped)
    }

    private fun visiblePose(): PoseObservation = PoseObservation(
        landmarks = visibleLandmarks(),
        worldLandmarks = emptyList(),
    )

    private fun visibleLandmarks(): List<NormalizedLandmarkObservation> =
        List(EXPECTED_POSE_LANDMARK_COUNT) {
            NormalizedLandmarkObservation(
                x = CENTER_COORDINATE,
                y = CENTER_COORDINATE,
                z = CENTER_COORDINATE,
                visibility = Confidence.CERTAIN,
                presence = Confidence.CERTAIN,
            )
        }

    companion object {
        private const val BORDER_MARGIN = 0.03
        private const val MINIMUM_OBSERVABILITY = 0.5
        private const val CENTER_COORDINATE = 0.5
        private const val CROPPED_TOP_Y = 0.01
        private const val EXPECTED_POSE_LANDMARK_COUNT = 33
        private val HEAD_LANDMARK_INDICES = 0..10
        private val LEFT_FOOT_LANDMARK_INDICES = listOf(27, 29, 31)
    }
}
