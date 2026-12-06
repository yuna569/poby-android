package com.poseby.poby.core.domain.livetemplate.extraction

import com.poseby.poby.core.domain.livetemplate.Confidence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.tan

class VanishingPointCalibrationEstimatorTest {
    @Test
    fun twoParallelLineFamilies_recoverPitchAndRoll() {
        val vanishingPoints = syntheticHorizonVanishingPoints()
        val segments = syntheticParallelFamily(vanishingPoints.first) +
            syntheticParallelFamily(vanishingPoints.second)
        val estimator = VanishingPointCalibrationEstimator(
            VanishingPointCalibrationConfig(
                inlierDistancePixels = INLIER_DISTANCE_PIXELS,
                minimumInlierLineCount = MINIMUM_INLIER_LINE_COUNT,
                minimumLineLengthPixels = MINIMUM_LINE_LENGTH_PIXELS,
                minimumLineIntersectionDeterminant = MINIMUM_DETERMINANT,
                minimumHorizonSpanPixels = MINIMUM_HORIZON_SPAN_PIXELS,
                crossCheckConsistency = Confidence.of(CROSS_CHECK_CONSISTENCY),
            ),
        )

        val estimate = estimator.estimate(
            imageWidthPixels = IMAGE_WIDTH_PIXELS,
            imageHeightPixels = IMAGE_HEIGHT_PIXELS,
            focalLengthPixels = FOCAL_LENGTH_PIXELS,
            lineSegments = segments,
        )

        assertNotNull(estimate)
        requireNotNull(estimate)
        assertTrue(abs(estimate.pitch!!.value - PITCH_DEGREES) <= MAX_ERROR_DEGREES)
        assertTrue(
            abs(estimate.roll!!.value - USER_CAMERA_ROLL_DEGREES) <=
                MAX_ERROR_DEGREES,
        )
        assertEquals(FULL_OBSERVABILITY, estimate.observability.value, DOUBLE_DELTA)
    }

    @Test
    fun insufficientSecondFamily_returnsNoEstimate() {
        val estimator = VanishingPointCalibrationEstimator(
            VanishingPointCalibrationConfig(
                inlierDistancePixels = INLIER_DISTANCE_PIXELS,
                minimumInlierLineCount = MINIMUM_INLIER_LINE_COUNT,
                minimumLineLengthPixels = MINIMUM_LINE_LENGTH_PIXELS,
                minimumLineIntersectionDeterminant = MINIMUM_DETERMINANT,
                minimumHorizonSpanPixels = MINIMUM_HORIZON_SPAN_PIXELS,
                crossCheckConsistency = Confidence.of(CROSS_CHECK_CONSISTENCY),
            ),
        )

        val estimate = estimator.estimate(
            imageWidthPixels = IMAGE_WIDTH_PIXELS,
            imageHeightPixels = IMAGE_HEIGHT_PIXELS,
            focalLengthPixels = FOCAL_LENGTH_PIXELS,
            lineSegments = syntheticParallelFamily(syntheticHorizonVanishingPoints().first),
        )

        assertEquals(null, estimate)
    }

    private fun syntheticHorizonVanishingPoints(): Pair<GeometryPoint, GeometryPoint> {
        val centerX = IMAGE_WIDTH_PIXELS / HALF
        val centerY = IMAGE_HEIGHT_PIXELS / HALF
        val rollRadians = IMAGE_HORIZON_ANGLE_DEGREES / DEGREES_IN_HALF_TURN * PI
        val pitchRadians = PITCH_DEGREES / DEGREES_IN_HALF_TURN * PI
        val horizonYAtCenter = centerY - FOCAL_LENGTH_PIXELS * tan(pitchRadians)
        val horizonSlope = tan(rollRadians)
        val firstX = centerX - VANISHING_POINT_X_OFFSET_PIXELS
        val secondX = centerX + VANISHING_POINT_X_OFFSET_PIXELS
        return GeometryPoint(
            x = firstX,
            y = horizonYAtCenter + horizonSlope * (firstX - centerX),
        ) to GeometryPoint(
            x = secondX,
            y = horizonYAtCenter + horizonSlope * (secondX - centerX),
        )
    }

    private fun syntheticParallelFamily(
        vanishingPoint: GeometryPoint,
    ): List<GeometryLineSegment> = ANCHORS.map { anchor ->
        val directionX = vanishingPoint.x - anchor.x
        val directionY = vanishingPoint.y - anchor.y
        val directionLength = hypot(directionX, directionY)
        val unitX = directionX / directionLength
        val unitY = directionY / directionLength
        GeometryLineSegment(
            start = GeometryPoint(
                x = anchor.x - unitX * LINE_HALF_LENGTH_PIXELS,
                y = anchor.y - unitY * LINE_HALF_LENGTH_PIXELS,
            ),
            end = GeometryPoint(
                x = anchor.x + unitX * LINE_HALF_LENGTH_PIXELS,
                y = anchor.y + unitY * LINE_HALF_LENGTH_PIXELS,
            ),
        )
    }

    companion object {
        private const val IMAGE_WIDTH_PIXELS = 1000
        private const val IMAGE_HEIGHT_PIXELS = 800
        private const val FOCAL_LENGTH_PIXELS = 900.0
        private const val IMAGE_HORIZON_ANGLE_DEGREES = 7.0
        private const val USER_CAMERA_ROLL_DEGREES = -IMAGE_HORIZON_ANGLE_DEGREES
        private const val PITCH_DEGREES = -6.0
        private const val VANISHING_POINT_X_OFFSET_PIXELS = 1400.0
        private const val LINE_HALF_LENGTH_PIXELS = 280.0
        private const val INLIER_DISTANCE_PIXELS = 2.0
        private const val MINIMUM_INLIER_LINE_COUNT = 3
        private const val MINIMUM_LINE_LENGTH_PIXELS = 1.0
        private const val MINIMUM_DETERMINANT = 1e-9
        private const val MINIMUM_HORIZON_SPAN_PIXELS = 1.0
        private const val CROSS_CHECK_CONSISTENCY = 1.0
        private const val MAX_ERROR_DEGREES = 0.5
        private const val FULL_OBSERVABILITY = 1.0
        private const val DOUBLE_DELTA = 1e-9
        private const val HALF = 2.0
        private const val DEGREES_IN_HALF_TURN = 180.0
        private val ANCHORS = listOf(
            GeometryPoint(200.0, 160.0),
            GeometryPoint(500.0, 400.0),
            GeometryPoint(800.0, 640.0),
        )
    }
}
