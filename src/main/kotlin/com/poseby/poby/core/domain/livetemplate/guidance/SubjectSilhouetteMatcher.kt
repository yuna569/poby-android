package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.SubjectOutline
import com.poseby.poby.core.domain.livetemplate.SubjectSilhouette

internal object SubjectSilhouetteMatcher {
    fun intersectionOverUnion(
        templateOutline: SubjectOutline,
        observedSilhouette: SubjectSilhouette,
        cameraAspectRatio: Double,
    ): Double? {
        val templateSilhouette = templateOutline.silhouette ?: return null
        val projection = SubjectOutlineProjector.centerCropProjection(
            sourceAspectRatio = templateOutline.sourceAspectRatio,
            targetAspectRatio = cameraAspectRatio,
        )
        var intersectionCount = 0
        var unionCount = 0
        for (y in 0 until observedSilhouette.heightCells) {
            val targetY = (y + CELL_CENTER_OFFSET) / observedSilhouette.heightCells
            val sourceY = projection.sourceY(targetY)
            for (x in 0 until observedSilhouette.widthCells) {
                val targetX = (x + CELL_CENTER_OFFSET) / observedSilhouette.widthCells
                val templateForeground = templateSilhouette.sampleNormalized(
                    x = projection.sourceX(targetX),
                    y = sourceY,
                )
                val observedForeground = observedSilhouette.isForeground(x, y)
                if (templateForeground && observedForeground) intersectionCount += 1
                if (templateForeground || observedForeground) unionCount += 1
            }
        }
        return if (unionCount == NO_FOREGROUND_CELL_COUNT) {
            null
        } else {
            intersectionCount.toDouble() / unionCount
        }
    }

    private const val CELL_CENTER_OFFSET = 0.5
    private const val NO_FOREGROUND_CELL_COUNT = 0
}
