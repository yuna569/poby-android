package com.poseby.poby.core.domain.livetemplate.extraction

import com.poseby.poby.core.domain.livetemplate.AngleDegrees
import com.poseby.poby.core.domain.livetemplate.Confidence
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Experimental finite-vanishing-point estimator. Line lengths must describe observed support,
 * not image-boundary extensions. Consensus is refined with support-weighted least squares.
 * A horizontal-world interpretation is still an assumption, never calibrated confidence.
 */
class ImprovedVanishingPointCalibrationEstimator(
    private val config: VanishingPointCalibrationConfig,
) {
    fun estimate(
        intrinsics: GeometryCameraIntrinsics,
        lineSegments: List<GeometryLineSegment>,
        assumptions: Set<GeometryCalibrationAssumption> = emptySet(),
    ): GeometryCalibrationEstimate {
        val base = GeometryCalibrationDiagnostics(
            mode = GeometryCalibrationMode.IMPROVED,
            detectedLineCount = lineSegments.size,
            assumptions = assumptions + setOf(
                GeometryCalibrationAssumption.TWO_LINE_FAMILIES_ARE_HORIZONTAL,
                GeometryCalibrationAssumption.UNCALIBRATED_ERROR,
            ),
        )
        val lines = lineSegments.mapNotNull(::toLine)
        val first = estimateVanishingPoint(lines)
            ?: return failure(base, GeometryCalibrationFailureReason.INSUFFICIENT_LINE_FAMILIES)
        val remaining = lines.filterIndexed { index, _ -> index !in first.inliers }
        val second = estimateVanishingPoint(remaining)
            ?: return failure(base, GeometryCalibrationFailureReason.INSUFFICIENT_LINE_FAMILIES)
        val dx = second.point.x - first.point.x
        val dy = second.point.y - first.point.y
        if (abs(dx) < config.minimumHorizonSpanPixels) {
            return failure(base, GeometryCalibrationFailureReason.DEGENERATE_HORIZON)
        }
        val normalLength = hypot(dx, dy)
        val sign = if (dx < ZERO) -UNIT else UNIT
        val a = -dy / normalLength * sign
        val b = dx / normalLength * sign
        val c = -(a * first.point.x + b * first.point.y)
        if (!a.isFinite() || !b.isFinite() || !c.isFinite()) {
            return failure(base, GeometryCalibrationFailureReason.INVALID_RESULT)
        }
        val horizon = GeometryHorizon(a, b, c)
        val orientation = HorizonCameraOrientationEstimator.estimate(horizon, intrinsics)
        val inlierCount = first.inliers.size + second.inliers.size
        val diagnostics = base.copy(
            inlierLineCount = inlierCount,
            meanResidualPixels = (
                first.residual * first.inliers.size + second.residual * second.inliers.size
                ) / inlierCount,
            inlierRatio = inlierCount.toDouble() / lines.size,
            orthogonalityError = orthogonalityError(first.point, second.point, intrinsics),
            vanishingPoints = listOf(first.point, second.point),
            horizon = horizon,
        )
        return GeometryCalibrationEstimate(
            observation = CameraCalibrationObservation(
                pitch = orientation.pitch,
                roll = orientation.roll,
                observability = Confidence.of(requireNotNull(diagnostics.inlierRatio)),
                // This is not independently checked against gravity or measured ground truth.
                crossCheckConsistency = Confidence.NONE,
                geometryDiagnostics = diagnostics,
            ),
            diagnostics = diagnostics,
        )
    }

    private fun failure(
        diagnostics: GeometryCalibrationDiagnostics,
        reason: GeometryCalibrationFailureReason,
    ) = GeometryCalibrationEstimate(null, diagnostics.copy(failureReason = reason))

    private fun toLine(segment: GeometryLineSegment): Line? {
        val dx = segment.end.x - segment.start.x
        val dy = segment.end.y - segment.start.y
        val length = hypot(dx, dy)
        if (!length.isFinite() || length < config.minimumLineLengthPixels) return null
        val a = -dy / length
        val b = dx / length
        val c = -(a * segment.start.x + b * segment.start.y)
        return Line(a, b, c, length).takeIf { c.isFinite() }
    }

    private fun estimateVanishingPoint(lines: List<Line>): VanishingPoint? {
        if (lines.size < config.minimumInlierLineCount) return null
        var best: VanishingPoint? = null
        for (first in lines.indices) {
            for (second in first + ONE until lines.size) {
                val candidate = intersection(lines[first], lines[second]) ?: continue
                val initialInliers = inliers(candidate, lines)
                if (initialInliers.size < config.minimumInlierLineCount) continue
                val refined = refine(lines, initialInliers) ?: continue
                val refinedInliers = inliers(refined, lines)
                if (refinedInliers.size < config.minimumInlierLineCount) continue
                val residual = refinedInliers.map { lines[it].distance(refined) }.average()
                val weight = refinedInliers.sumOf { lines[it].supportLength }
                val estimate = VanishingPoint(refined, refinedInliers, residual, weight)
                val previous = best
                if (previous == null || weight > previous.weight ||
                    weight == previous.weight && residual < previous.residual
                ) {
                    best = estimate
                }
            }
        }
        return best
    }

    private fun inliers(point: GeometryPoint, lines: List<Line>): Set<Int> =
        lines.indices.filterTo(mutableSetOf()) {
            lines[it].distance(point) <= config.inlierDistancePixels
        }

    private fun intersection(first: Line, second: Line): GeometryPoint? {
        val determinant = first.a * second.b - second.a * first.b
        if (abs(determinant) < config.minimumLineIntersectionDeterminant) return null
        return GeometryPoint(
            (first.b * second.c - second.b * first.c) / determinant,
            (first.c * second.a - second.c * first.a) / determinant,
        ).takeIf { it.x.isFinite() && it.y.isFinite() }
    }

    private fun refine(lines: List<Line>, inliers: Set<Int>): GeometryPoint? {
        val totalWeight = inliers.sumOf { lines[it].supportLength }
        var aa = ZERO
        var ab = ZERO
        var bb = ZERO
        var ac = ZERO
        var bc = ZERO
        for (index in inliers) {
            val line = lines[index]
            val weight = line.supportLength / totalWeight
            aa += weight * line.a * line.a
            ab += weight * line.a * line.b
            bb += weight * line.b * line.b
            ac += weight * line.a * line.c
            bc += weight * line.b * line.c
        }
        val determinant = aa * bb - ab * ab
        if (abs(determinant) < config.minimumLineIntersectionDeterminant) return null
        return GeometryPoint(
            (ab * bc - bb * ac) / determinant,
            (ab * ac - aa * bc) / determinant,
        ).takeIf { it.x.isFinite() && it.y.isFinite() }
    }

    private fun orthogonalityError(
        first: GeometryPoint,
        second: GeometryPoint,
        intrinsics: GeometryCameraIntrinsics,
    ): Double {
        val firstX = (first.x - intrinsics.principalPointXPixels) / intrinsics.focalLengthXPixels
        val firstY = (first.y - intrinsics.principalPointYPixels) / intrinsics.focalLengthYPixels
        val secondX = (second.x - intrinsics.principalPointXPixels) / intrinsics.focalLengthXPixels
        val secondY = (second.y - intrinsics.principalPointYPixels) / intrinsics.focalLengthYPixels
        return (abs(firstX * secondX + firstY * secondY + UNIT) /
            (hypot(hypot(firstX, firstY), UNIT) * hypot(hypot(secondX, secondY), UNIT)))
            .coerceIn(ZERO, UNIT)
    }

    private data class Line(val a: Double, val b: Double, val c: Double, val supportLength: Double) {
        fun distance(point: GeometryPoint): Double = abs(a * point.x + b * point.y + c)
    }

    private data class VanishingPoint(
        val point: GeometryPoint,
        val inliers: Set<Int>,
        val residual: Double,
        val weight: Double,
    )

    companion object {
        private const val ZERO = 0.0
        private const val UNIT = 1.0
        private const val ONE = 1
    }
}

data class GeometryHorizonOrientation(val pitch: AngleDegrees, val roll: AngleDegrees)

/** Recover the camera gravity direction K^T h, including simultaneous pitch and roll. */
object HorizonCameraOrientationEstimator {
    fun estimate(
        horizon: GeometryHorizon,
        intrinsics: GeometryCameraIntrinsics,
    ): GeometryHorizonOrientation {
        val sign = if (horizon.b < ZERO) -UNIT else UNIT
        val x = intrinsics.focalLengthXPixels * horizon.a * sign
        val y = intrinsics.focalLengthYPixels * horizon.b * sign
        val z = (
            intrinsics.principalPointXPixels * horizon.a +
                intrinsics.principalPointYPixels * horizon.b + horizon.c
            ) * sign
        return GeometryHorizonOrientation(
            pitch = AngleDegrees(atan2(z, hypot(x, y)) * DEGREES_PER_RADIAN),
            roll = AngleDegrees(atan2(x, y) * DEGREES_PER_RADIAN),
        )
    }

    private const val ZERO = 0.0
    private const val UNIT = 1.0
    private const val DEGREES_PER_RADIAN = 180.0 / Math.PI
}
