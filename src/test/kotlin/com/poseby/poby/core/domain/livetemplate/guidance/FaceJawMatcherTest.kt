package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.FaceJawContour
import com.poseby.poby.core.domain.livetemplate.NormalizedImagePoint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceJawMatcherTest {
    @Test
    fun sameChinWithDifferentPointDensities_matches() {
        val match = FaceJawMatcher.compare(
            templateJaw = jaw(MIDDLE_Y),
            observedJaw = FaceJawContour(
                listOf(
                    NormalizedImagePoint(LEFT_X, EDGE_Y),
                    NormalizedImagePoint(LEFT_MIDDLE_X, INNER_Y),
                    NormalizedImagePoint(CENTER_X, MIDDLE_Y),
                    NormalizedImagePoint(RIGHT_MIDDLE_X, INNER_Y),
                    NormalizedImagePoint(RIGHT_X, EDGE_Y),
                ),
            ),
            chinDistanceToleranceRatio = TOLERANCE_RATIO,
        )

        assertTrue(match.matched)
    }

    @Test
    fun jawShiftedBeyondFaceRelativeTolerance_doesNotMatch() {
        val match = FaceJawMatcher.compare(
            templateJaw = jaw(MIDDLE_Y),
            observedJaw = jaw(SHIFTED_MIDDLE_Y),
            chinDistanceToleranceRatio = TOLERANCE_RATIO,
        )

        assertFalse(match.matched)
    }

    @Test
    fun differentJawShapeWithSameChinPosition_stillMatches() {
        val asymmetricObservedJaw = FaceJawContour(
            listOf(
                NormalizedImagePoint(LEFT_X, ASYMMETRIC_LEFT_Y),
                NormalizedImagePoint(CENTER_X, MIDDLE_Y),
                NormalizedImagePoint(RIGHT_X, ASYMMETRIC_RIGHT_Y),
            ),
        )

        val match = FaceJawMatcher.compare(
            templateJaw = jaw(MIDDLE_Y),
            observedJaw = asymmetricObservedJaw,
            chinDistanceToleranceRatio = TOLERANCE_RATIO,
        )

        assertTrue(match.matched)
    }

    private fun jaw(middleY: Double): FaceJawContour = FaceJawContour(
        listOf(
            NormalizedImagePoint(LEFT_X, EDGE_Y),
            NormalizedImagePoint(CENTER_X, middleY),
            NormalizedImagePoint(RIGHT_X, EDGE_Y),
        ),
    )

    companion object {
        private const val LEFT_X = 0.3
        private const val LEFT_MIDDLE_X = 0.4
        private const val CENTER_X = 0.5
        private const val RIGHT_MIDDLE_X = 0.6
        private const val RIGHT_X = 0.7
        private const val EDGE_Y = 0.3
        private const val INNER_Y = 0.38
        private const val MIDDLE_Y = 0.4
        private const val SHIFTED_MIDDLE_Y = 0.6
        private const val ASYMMETRIC_LEFT_Y = 0.2
        private const val ASYMMETRIC_RIGHT_Y = 0.35
        private const val TOLERANCE_RATIO = 0.12
    }
}
