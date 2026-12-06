package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.entities.BoundingBox
import com.poseby.poby.core.domain.livetemplate.LiveTemplateTestFixtures
import com.poseby.poby.core.domain.livetemplate.SubjectSilhouette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubjectSilhouetteMatcherTest {
    @Test
    fun identicalSilhouettes_havePerfectOverlap() {
        val outline = LiveTemplateTestFixtures.outline()

        val score = SubjectSilhouetteMatcher.intersectionOverUnion(
            templateOutline = outline,
            observedSilhouette = LiveTemplateTestFixtures.silhouette(),
            cameraAspectRatio = outline.sourceAspectRatio,
        )

        assertEquals(PERFECT_OVERLAP, requireNotNull(score), DOUBLE_DELTA)
    }

    @Test
    fun differentShapesWithSameBoundingBox_haveLowOverlap() {
        val outline = LiveTemplateTestFixtures.outline()
        val box = outline.boundingBox
        val sparseShape = silhouette(box) { x, y ->
            (x + y) % CHECKER_DIVISOR == 0
        }

        val score = SubjectSilhouetteMatcher.intersectionOverUnion(
            templateOutline = outline,
            observedSilhouette = sparseShape,
            cameraAspectRatio = outline.sourceAspectRatio,
        )

        assertTrue(requireNotNull(score) < RealtimeGuidanceConfig.BALANCED.outlineIouThreshold)
    }

    private fun silhouette(
        box: BoundingBox,
        shape: (x: Int, y: Int) -> Boolean,
    ): SubjectSilhouette = SubjectSilhouette.create(
        widthCells = GRID_SIZE,
        heightCells = GRID_SIZE,
    ) { x, y ->
        val normalizedX = (x + CELL_CENTER_OFFSET) / GRID_SIZE
        val normalizedY = (y + CELL_CENTER_OFFSET) / GRID_SIZE
        normalizedX >= box.left &&
            normalizedX <= box.right &&
            normalizedY >= box.top &&
            normalizedY <= box.bottom &&
            shape(x, y)
    }

    companion object {
        private const val GRID_SIZE = 20
        private const val CHECKER_DIVISOR = 2
        private const val CELL_CENTER_OFFSET = 0.5
        private const val PERFECT_OVERLAP = 1.0
        private const val DOUBLE_DELTA = 1e-9
    }
}
