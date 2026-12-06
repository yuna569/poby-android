package com.poseby.poby.core.domain.livetemplate.guidance


/** Unclamped upright coordinates: off-screen evidence must survive until the crop check. */
data class CapturePoint(val x: Double, val y: Double) {
    init { require(x.isFinite() && y.isFinite()) }
    fun mirrored() = copy(x = 1.0 - x)
    val visible get() = x in 0.0..1.0 && y in 0.0..1.0
}

data class CaptureRegion(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    init { require(listOf(left, top, right, bottom).all(Double::isFinite) && right > left && bottom > top) }
    val width get() = right - left
    val height get() = bottom - top
    val center get() = CapturePoint((left + right) / 2, (top + bottom) / 2)
    fun mirrored() = copy(left = 1 - right, right = 1 - left)
}

data class CaptureGeometry(
    val face: CaptureRegion? = null,
    val torso: CaptureRegion? = null,
    val points: Map<String, CapturePoint> = emptyMap(),
) {
    /** A generic subject mask is not evidence of a person. Require a visible detected region. */
    val hasDetectedPerson: Boolean get() = listOfNotNull(face, torso).any {
        it.right > 0.0 && it.bottom > 0.0 && it.left < 1.0 && it.top < 1.0
    }

    fun mirrored() = copy(face = face?.mirrored(), torso = torso?.mirrored(), points = points.mapValues { it.value.mirrored() })
    fun project(sourceAspect: Double, targetAspect: Double): CaptureGeometry {
        val projection = SubjectOutlineProjector.centerCropProjection(sourceAspect, targetAspect)
        fun point(p: CapturePoint) = CapturePoint(projection.projectX(p.x), projection.projectY(p.y))
        fun region(r: CaptureRegion) = CaptureRegion(projection.projectX(r.left), projection.projectY(r.top), projection.projectX(r.right), projection.projectY(r.bottom))
        return copy(face = face?.let(::region), torso = torso?.let(::region), points = points.mapValues { point(it.value) })
    }
    companion object { const val VERSION = "capture-anchors-v1" }
}
