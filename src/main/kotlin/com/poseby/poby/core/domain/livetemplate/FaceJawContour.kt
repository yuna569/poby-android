package com.poseby.poby.core.domain.livetemplate

data class NormalizedImagePoint(
    val x: Double,
    val y: Double,
) {
    init {
        require(x.isFinite() && x in NORMALIZED_RANGE) {
            "Normalized x must be between 0 and 1."
        }
        require(y.isFinite() && y in NORMALIZED_RANGE) {
            "Normalized y must be between 0 and 1."
        }
    }

    companion object {
        private val NORMALIZED_RANGE = 0.0..1.0
    }
}

/**
 * A left-to-right jaw polyline expressed in normalized image coordinates.
 *
 * This semantic contour is stored separately from the rendered outline PNG so realtime matching
 * never has to recover landmarks from rasterized guide pixels.
 */
class FaceJawContour(
    points: List<NormalizedImagePoint>,
) {
    val points: List<NormalizedImagePoint> = points.toList()

    init {
        require(this.points.size >= MINIMUM_POINT_COUNT) {
            "A face jaw contour requires at least three points."
        }
        require(width > MINIMUM_CONTOUR_WIDTH) {
            "A face jaw contour must have a positive width."
        }
    }

    val width: Double
        get() = points.maxOf(NormalizedImagePoint::x) -
            points.minOf(NormalizedImagePoint::x)

    fun mirroredHorizontally(): FaceJawContour = FaceJawContour(
        points = points
            .asReversed()
            .map { point ->
                NormalizedImagePoint(
                    x = NORMALIZED_MAX - point.x,
                    y = point.y,
                )
            },
    )

    override fun equals(other: Any?): Boolean =
        other is FaceJawContour && points == other.points

    override fun hashCode(): Int = points.hashCode()

    override fun toString(): String = "FaceJawContour(pointCount=${points.size})"

    companion object {
        private const val MINIMUM_POINT_COUNT = 3
        private const val MINIMUM_CONTOUR_WIDTH = 0.0
        private const val NORMALIZED_MAX = 1.0
    }
}
