package com.poseby.poby.core.domain.livetemplate.extraction

import com.poseby.poby.core.domain.livetemplate.AngleDegrees
import com.poseby.poby.core.domain.livetemplate.Confidence
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.hypot

data class GeometryPoint(
    val x: Double,
    val y: Double,
)

data class GeometryLineSegment(
    val start: GeometryPoint,
    val end: GeometryPoint,
)

data class VanishingPointCalibrationConfig(
    val inlierDistancePixels: Double,
    val minimumInlierLineCount: Int,
    val minimumLineLengthPixels: Double,
    val minimumLineIntersectionDeterminant: Double,
    val minimumHorizonSpanPixels: Double,
    val crossCheckConsistency: Confidence,
) {
    init {
        require(inlierDistancePixels.isFinite() && inlierDistancePixels > MIN_POSITIVE)
        require(minimumInlierLineCount >= MIN_LINES_FOR_INTERSECTION)
        require(minimumLineLengthPixels.isFinite() && minimumLineLengthPixels > MIN_POSITIVE)
        require(
            minimumLineIntersectionDeterminant.isFinite() &&
                minimumLineIntersectionDeterminant > MIN_POSITIVE,
        )
        require(
            minimumHorizonSpanPixels.isFinite() &&
                minimumHorizonSpanPixels > MIN_POSITIVE,
        )
    }

    companion object {
        private const val MIN_POSITIVE = 0.0
        private const val MIN_LINES_FOR_INTERSECTION = 2
    }
}

class VanishingPointCalibrationEstimator(
    private val config: VanishingPointCalibrationConfig,
) {
    fun estimate(
        imageWidthPixels: Int,
        imageHeightPixels: Int,
        focalLengthPixels: Double,
        lineSegments: List<GeometryLineSegment>,
    ): CameraCalibrationObservation? {
        if (
            imageWidthPixels <= MIN_IMAGE_DIMENSION ||
            imageHeightPixels <= MIN_IMAGE_DIMENSION ||
            !focalLengthPixels.isFinite() ||
            focalLengthPixels <= MIN_POSITIVE
        ) {
            return null
        }
        val lines = lineSegments.mapNotNull(::toLineEquation)
        val first = estimateVanishingPoint(lines) ?: return null
        val remaining = lines.filterIndexed { index, _ -> index !in first.inlierIndices }
        val second = estimateVanishingPoint(remaining) ?: return null
        val deltaX = second.point.x - first.point.x
        if (abs(deltaX) < config.minimumHorizonSpanPixels) return null

        val horizonSlope = (second.point.y - first.point.y) / deltaX
        val imageCenterX = imageWidthPixels / HALF
        val imageCenterY = imageHeightPixels / HALF
        val horizonYAtCenter =
            first.point.y + horizonSlope * (imageCenterX - first.point.x)
        val inlierLineCount = first.inlierIndices.size + second.inlierIndices.size
        val observability = Confidence.of(
            (inlierLineCount.toDouble() / lines.size)
                .coerceIn(Confidence.NONE.value, Confidence.CERTAIN.value),
        )

        return CameraCalibrationObservation(
            pitch = AngleDegrees(
                atan((imageCenterY - horizonYAtCenter) / focalLengthPixels).toDegrees(),
            ),
            roll = ImageAxisCameraRollConverter.fromImageSlope(horizonSlope),
            observability = observability,
            crossCheckConsistency = config.crossCheckConsistency,
        )
    }

    private fun estimateVanishingPoint(
        lines: List<LineEquation>,
    ): VanishingPointEstimate? {
        if (lines.size < config.minimumInlierLineCount) return null

        var bestPoint: GeometryPoint? = null
        var bestInliers: Set<Int> = emptySet()
        var bestResidual = Double.POSITIVE_INFINITY

        for (firstIndex in lines.indices) {
            for (secondIndex in firstIndex + 1 until lines.size) {
                val candidate = intersect(lines[firstIndex], lines[secondIndex]) ?: continue
                val residuals = lines.map { line -> pointLineDistance(candidate, line) }
                val inliers = residuals.indices.filterTo(mutableSetOf()) { index ->
                    residuals[index] <= config.inlierDistancePixels
                }
                if (inliers.size < config.minimumInlierLineCount) continue
                val residual = inliers.map(residuals::get).average()
                if (
                    inliers.size > bestInliers.size ||
                    inliers.size == bestInliers.size && residual < bestResidual
                ) {
                    bestPoint = candidate
                    bestInliers = inliers
                    bestResidual = residual
                }
            }
        }

        return bestPoint?.let { point ->
            VanishingPointEstimate(point = point, inlierIndices = bestInliers)
        }
    }

    private fun toLineEquation(segment: GeometryLineSegment): LineEquation? {
        val deltaX = segment.end.x - segment.start.x
        val deltaY = segment.end.y - segment.start.y
        val length = hypot(deltaX, deltaY)
        if (length < config.minimumLineLengthPixels) return null

        val a = -deltaY / length
        val b = deltaX / length
        return LineEquation(
            a = a,
            b = b,
            c = -(a * segment.start.x + b * segment.start.y),
        )
    }

    private fun intersect(
        first: LineEquation,
        second: LineEquation,
    ): GeometryPoint? {
        val determinant = first.a * second.b - second.a * first.b
        if (abs(determinant) < config.minimumLineIntersectionDeterminant) return null
        return GeometryPoint(
            x = (first.b * second.c - second.b * first.c) / determinant,
            y = (first.c * second.a - second.c * first.a) / determinant,
        )
    }

    private fun pointLineDistance(
        point: GeometryPoint,
        line: LineEquation,
    ): Double = abs(line.a * point.x + line.b * point.y + line.c)

    private fun Double.toDegrees(): Double = this * DEGREES_IN_HALF_TURN / PI

    private data class LineEquation(
        val a: Double,
        val b: Double,
        val c: Double,
    )

    private data class VanishingPointEstimate(
        val point: GeometryPoint,
        val inlierIndices: Set<Int>,
    )

    companion object {
        private const val MIN_IMAGE_DIMENSION = 0
        private const val MIN_POSITIVE = 0.0
        private const val HALF = 2.0
        private const val DEGREES_IN_HALF_TURN = 180.0
    }
}
