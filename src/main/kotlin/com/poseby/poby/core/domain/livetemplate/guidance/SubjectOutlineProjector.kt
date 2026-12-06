package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.entities.BoundingBox
import com.poseby.poby.core.domain.livetemplate.FaceJawContour
import com.poseby.poby.core.domain.livetemplate.NormalizedImagePoint
import com.poseby.poby.core.domain.livetemplate.SubjectOutline

internal object SubjectOutlineProjector {
    fun project(
        outline: SubjectOutline,
        cameraAspectRatio: Double,
    ): BoundingBox {
        val projection = centerCropProjection(
            sourceAspectRatio = outline.sourceAspectRatio,
            targetAspectRatio = cameraAspectRatio,
        )
        val box = outline.boundingBox
        return BoundingBox(
            left = projection.projectX(box.left.toDouble()).coerceIn(VIEWPORT_RANGE).toFloat(),
            top = projection.projectY(box.top.toDouble()).coerceIn(VIEWPORT_RANGE).toFloat(),
            right = projection.projectX(box.right.toDouble()).coerceIn(VIEWPORT_RANGE).toFloat(),
            bottom = projection.projectY(box.bottom.toDouble()).coerceIn(VIEWPORT_RANGE).toFloat(),
        )
    }

    fun centerCropProjection(
        sourceAspectRatio: Double,
        targetAspectRatio: Double,
    ): CenterCropProjection {
        val (scaleX, scaleY) = if (sourceAspectRatio > targetAspectRatio) {
            sourceAspectRatio / targetAspectRatio to UNIT_SCALE
        } else {
            UNIT_SCALE to targetAspectRatio / sourceAspectRatio
        }
        return CenterCropProjection(
            scaleX = scaleX,
            scaleY = scaleY,
            offsetX = (UNIT_SCALE - scaleX) / CENTER_DIVISOR,
            offsetY = (UNIT_SCALE - scaleY) / CENTER_DIVISOR,
        )
    }

    fun projectFaceJaw(
        outline: SubjectOutline,
        cameraAspectRatio: Double,
    ): FaceJawContour? {
        val sourceJaw = outline.faceJaw ?: return null
        val projection = centerCropProjection(
            sourceAspectRatio = outline.sourceAspectRatio,
            targetAspectRatio = cameraAspectRatio,
        )
        val projectedPoints = sourceJaw.points.map { point ->
            val x = projection.projectX(point.x)
            val y = projection.projectY(point.y)
            if (x !in VIEWPORT_RANGE || y !in VIEWPORT_RANGE) return null
            NormalizedImagePoint(x = x, y = y)
        }
        return FaceJawContour(projectedPoints)
    }

    private const val UNIT_SCALE = 1.0
    private const val CENTER_DIVISOR = 2.0
    private val VIEWPORT_RANGE = 0.0..1.0
}

internal data class CenterCropProjection(
    val scaleX: Double,
    val scaleY: Double,
    val offsetX: Double,
    val offsetY: Double,
) {
    fun projectX(sourceX: Double): Double = offsetX + sourceX * scaleX

    fun projectY(sourceY: Double): Double = offsetY + sourceY * scaleY

    fun sourceX(targetX: Double): Double = (targetX - offsetX) / scaleX

    fun sourceY(targetY: Double): Double = (targetY - offsetY) / scaleY
}

/** Shared viewport geometry for live guidance and still-frame recommendation. */
fun SubjectOutline.projectedBoundingBox(cameraAspectRatio: Double): BoundingBox =
    SubjectOutlineProjector.project(this, cameraAspectRatio)
