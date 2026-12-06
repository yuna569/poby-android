package com.poseby.poby.core.domain.livetemplate.guidance

import org.junit.Assert.assertEquals
import org.junit.Test

class SubjectOutlineProjectorTest {
    @Test
    fun widerTemplate_centerCropsHorizontalEdges() {
        val projection = SubjectOutlineProjector.centerCropProjection(
            sourceAspectRatio = WIDE_ASPECT_RATIO,
            targetAspectRatio = SQUARE_ASPECT_RATIO,
        )

        assertEquals(WIDE_HORIZONTAL_SCALE, projection.scaleX, DOUBLE_DELTA)
        assertEquals(UNIT_SCALE, projection.scaleY, DOUBLE_DELTA)
        assertEquals(WIDE_HORIZONTAL_OFFSET, projection.offsetX, DOUBLE_DELTA)
        assertEquals(NO_OFFSET, projection.offsetY, DOUBLE_DELTA)
    }

    @Test
    fun tallerTemplate_centerCropsVerticalEdges() {
        val projection = SubjectOutlineProjector.centerCropProjection(
            sourceAspectRatio = TALL_ASPECT_RATIO,
            targetAspectRatio = SQUARE_ASPECT_RATIO,
        )

        assertEquals(UNIT_SCALE, projection.scaleX, DOUBLE_DELTA)
        assertEquals(TALL_VERTICAL_SCALE, projection.scaleY, DOUBLE_DELTA)
        assertEquals(NO_OFFSET, projection.offsetX, DOUBLE_DELTA)
        assertEquals(TALL_VERTICAL_OFFSET, projection.offsetY, DOUBLE_DELTA)
    }

    companion object {
        private const val WIDE_ASPECT_RATIO = 2.0
        private const val TALL_ASPECT_RATIO = 0.5
        private const val SQUARE_ASPECT_RATIO = 1.0
        private const val UNIT_SCALE = 1.0
        private const val WIDE_HORIZONTAL_SCALE = 2.0
        private const val TALL_VERTICAL_SCALE = 2.0
        private const val NO_OFFSET = 0.0
        private const val WIDE_HORIZONTAL_OFFSET = -0.5
        private const val TALL_VERTICAL_OFFSET = -0.5
        private const val DOUBLE_DELTA = 1e-9
    }
}
