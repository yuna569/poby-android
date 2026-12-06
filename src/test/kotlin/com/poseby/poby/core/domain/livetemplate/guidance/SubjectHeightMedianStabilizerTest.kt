package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.entities.BoundingBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubjectHeightMedianStabilizerTest {
    private val stabilizer = SubjectHeightMedianStabilizer(WINDOW_SIZE)

    @Test
    fun singleOutlier_doesNotReplaceMedianHeight() {
        stabilizer.onObservation(observed(REFERENCE_HEIGHT))
        stabilizer.onObservation(observed(OUTLIER_HEIGHT))

        val result = stabilizer.onObservation(observed(REFERENCE_HEIGHT))

        assertEquals(REFERENCE_HEIGHT, requireNotNull(result), DOUBLE_DELTA)
    }

    @Test
    fun missingSubject_clearsPreviousSamples() {
        stabilizer.onObservation(observed(REFERENCE_HEIGHT))
        assertNull(stabilizer.onObservation(RealtimeObservation.NotObserved))

        val result = stabilizer.onObservation(observed(NEW_HEIGHT))

        assertEquals(NEW_HEIGHT, requireNotNull(result), DOUBLE_DELTA)
    }

    private fun observed(height: Double): RealtimeObservation<BoundingBox> =
        RealtimeObservation.Observed(
            BoundingBox(
                left = BOX_LEFT,
                top = BOX_BOTTOM - height.toFloat(),
                right = BOX_RIGHT,
                bottom = BOX_BOTTOM,
            ),
        )

    companion object {
        private const val WINDOW_SIZE = 3
        private const val REFERENCE_HEIGHT = 0.6
        private const val OUTLIER_HEIGHT = 0.95
        private const val NEW_HEIGHT = 0.7
        private const val BOX_LEFT = 0.2f
        private const val BOX_RIGHT = 0.8f
        private const val BOX_BOTTOM = 1.0f
        private const val DOUBLE_DELTA = 1e-6
    }
}
