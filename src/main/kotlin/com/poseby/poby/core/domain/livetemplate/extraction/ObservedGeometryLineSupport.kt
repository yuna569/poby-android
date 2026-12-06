package com.poseby.poby.core.domain.livetemplate.extraction

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class ObservedGeometryLineSupportConfig(
    val maximumPerpendicularDistancePixels: Double,
    val maximumSupportGapPixels: Double,
    val minimumSupportPointCount: Int,
    val minimumSupportLengthPixels: Double,
) {
    init {
        require(maximumPerpendicularDistancePixels.isFinite() && maximumPerpendicularDistancePixels > 0.0)
        require(maximumSupportGapPixels.isFinite() && maximumSupportGapPixels > 0.0)
        require(minimumSupportPointCount >= MINIMUM_POINT_COUNT)
        require(minimumSupportLengthPixels.isFinite() && minimumSupportLengthPixels > 0.0)
    }

    companion object {
        private const val MINIMUM_POINT_COUNT = 2
    }
}

/** Selects actual contiguous support along a Hough line, without extending to image borders. */
class ObservedGeometryLineSupportExtractor(private val config: ObservedGeometryLineSupportConfig) {
    fun extract(
        normalAngleRadians: Double,
        distanceFromOriginPixels: Double,
        edgePoints: List<GeometryPoint>,
    ): GeometryLineSegment? {
        if (!normalAngleRadians.isFinite() || !distanceFromOriginPixels.isFinite()) return null
        val normalX = cos(normalAngleRadians)
        val normalY = sin(normalAngleRadians)
        val directionX = -normalY
        val directionY = normalX
        val projections = edgePoints.mapNotNull { point ->
            val distance = abs(normalX * point.x + normalY * point.y - distanceFromOriginPixels)
            if (distance <= config.maximumPerpendicularDistancePixels) {
                directionX * point.x + directionY * point.y
            } else {
                null
            }
        }.sorted()
        if (projections.size < config.minimumSupportPointCount) return null
        var runStart = ZERO_INDEX
        var bestStart = ZERO_INDEX
        var bestEnd = ZERO_INDEX
        fun consider(end: Int) {
            val count = end - runStart + ONE
            val length = projections[end] - projections[runStart]
            if (count >= config.minimumSupportPointCount &&
                length >= config.minimumSupportLengthPixels &&
                length > projections[bestEnd] - projections[bestStart]
            ) {
                bestStart = runStart
                bestEnd = end
            }
        }
        for (index in ONE until projections.size) {
            if (projections[index] - projections[index - ONE] > config.maximumSupportGapPixels) {
                consider(index - ONE)
                runStart = index
            }
        }
        consider(projections.lastIndex)
        if (bestStart == bestEnd) return null
        fun pointAt(projection: Double) = GeometryPoint(
            x = normalX * distanceFromOriginPixels + directionX * projection,
            y = normalY * distanceFromOriginPixels + directionY * projection,
        )
        return GeometryLineSegment(pointAt(projections[bestStart]), pointAt(projections[bestEnd]))
    }

    companion object {
        private const val ZERO_INDEX = 0
        private const val ONE = 1
    }
}
