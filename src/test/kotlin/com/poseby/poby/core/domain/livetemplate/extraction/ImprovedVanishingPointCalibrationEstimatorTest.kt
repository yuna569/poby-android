package com.poseby.poby.core.domain.livetemplate.extraction

import com.poseby.poby.core.domain.livetemplate.Confidence
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImprovedVanishingPointCalibrationEstimatorTest {
    @Test
    fun independentProjectedGroundLines_recoverCombinedCameraRotations() {
        for ((pitch, roll) in listOf(-18.0 to 37.0, 24.0 to -32.0, 0.0 to 0.0, 40.0 to 25.0)) {
            val intrinsics = GeometryCameraIntrinsics(950.0, 870.0, 700.0, 500.0)
            val result = estimator().estimate(intrinsics, projectedGroundLines(pitch, roll, intrinsics))
            val observation = requireNotNull(result.observation)
            assertEquals(pitch, requireNotNull(observation.pitch).value, ANGLE_TOLERANCE)
            assertEquals(roll, requireNotNull(observation.roll).value, ANGLE_TOLERANCE)
            assertEquals(0.0, requireNotNull(result.diagnostics.orthogonalityError), NUMERICAL_TOLERANCE)
            assertEquals(Confidence.NONE, observation.crossCheckConsistency)
            assertTrue(GeometryCalibrationAssumption.UNCALIBRATED_ERROR in result.diagnostics.assumptions)
        }
    }

    @Test
    fun offCenterCropAndNonUniformResize_preserveCameraPitch() {
        val original = GeometryCameraIntrinsics(950.0, 870.0, 700.0, 500.0)
        val cropLeft = 175.0
        val cropTop = 265.0
        val scaleX = 0.7
        val scaleY = 0.6
        fun transform(point: GeometryPoint) = GeometryPoint(
            (point.x - cropLeft) * scaleX, (point.y - cropTop) * scaleY,
        )
        val transformedLines = projectedGroundLines(-18.0, 37.0, original).map {
            GeometryLineSegment(transform(it.start), transform(it.end))
        }
        val intrinsics = original.croppedAndScaled(cropLeft, cropTop, scaleX, scaleY)
        val result = requireNotNull(estimator().estimate(intrinsics, transformedLines).observation)
        assertEquals(-18.0, requireNotNull(result.pitch).value, ANGLE_TOLERANCE)
        assertEquals(37.0, requireNotNull(result.roll).value, ANGLE_TOLERANCE)
    }

    @Test
    fun independentProjection_exposesLegacyCombinedRotationError() {
        val pitch = 30.0
        val roll = 35.0
        val intrinsics = GeometryCameraIntrinsics(900.0, 900.0, 700.0, 500.0)
        val lines = projectedGroundLines(pitch, roll, intrinsics)
        val baseline = requireNotNull(
            VanishingPointCalibrationEstimator(config()).estimate(1400, 1000, 900.0, lines),
        )
        assertTrue(abs(requireNotNull(baseline.pitch).value - pitch) > 1.0)
        val improved = requireNotNull(estimator().estimate(intrinsics, lines).observation)
        assertEquals(pitch, requireNotNull(improved.pitch).value, ANGLE_TOLERANCE)
    }

    @Test
    fun insufficientOrParallelEvidence_returnsUnavailable() {
        val intrinsics = GeometryCameraIntrinsics(900.0, 900.0, 700.0, 500.0)
        val parallel = (1..6).map { offset ->
            GeometryLineSegment(GeometryPoint(10.0, offset * 30.0), GeometryPoint(600.0, offset * 30.0))
        }
        assertNull(estimator().estimate(intrinsics, parallel).observation)
        val short = projectedGroundLines(20.0, 15.0, intrinsics).map { segment ->
            GeometryLineSegment(segment.start, GeometryPoint(segment.start.x + 0.1, segment.start.y + 0.1))
        }
        assertEquals(
            GeometryCalibrationFailureReason.INSUFFICIENT_LINE_FAMILIES,
            estimator().estimate(intrinsics, short).diagnostics.failureReason,
        )
    }

    @Test
    fun noisySupport_stillFitsMeasuredLineFamilies() {
        val intrinsics = GeometryCameraIntrinsics(950.0, 870.0, 700.0, 500.0)
        val noisy = projectedGroundLines(24.0, -32.0, intrinsics).mapIndexed { index, line ->
            val noise = if (index % 2 == 0) 0.08 else -0.08
            GeometryLineSegment(
                GeometryPoint(line.start.x + noise, line.start.y - noise),
                GeometryPoint(line.end.x - noise, line.end.y + noise),
            )
        }
        val result = requireNotNull(estimator().estimate(intrinsics, noisy).observation)
        assertEquals(24.0, requireNotNull(result.pitch).value, NOISY_ANGLE_TOLERANCE)
        assertEquals(-32.0, requireNotNull(result.roll).value, NOISY_ANGLE_TOLERANCE)
    }

    /**
     * A 3D camera renders two sets of parallel ground-plane segments. This does not generate
     * a horizon or reuse the implementation's pitch/horizon formula.
     */
    private fun projectedGroundLines(
        pitch: Double,
        roll: Double,
        intrinsics: GeometryCameraIntrinsics,
    ): List<GeometryLineSegment> {
        fun project(point: Vector3): GeometryPoint {
            val camera = point.rotateY(YAW_RADIANS).rotateX(pitch * RADIANS_PER_DEGREE)
                .rotateZ(-roll * RADIANS_PER_DEGREE)
            require(camera.z > 0.0)
            return GeometryPoint(
                intrinsics.focalLengthXPixels * camera.x / camera.z + intrinsics.principalPointXPixels,
                intrinsics.focalLengthYPixels * camera.y / camera.z + intrinsics.principalPointYPixels,
            )
        }
        return listOf(5.0, 7.0, 9.0, 11.0).map { depth ->
            GeometryLineSegment(project(Vector3(-2.0, 2.0, depth)), project(Vector3(2.0, 2.0, depth)))
        } + listOf(-2.0, -0.6, 0.8, 2.0).map { lateral ->
            GeometryLineSegment(project(Vector3(lateral, 2.0, 5.0)), project(Vector3(lateral, 2.0, 11.0)))
        }
    }

    private data class Vector3(val x: Double, val y: Double, val z: Double) {
        fun rotateX(angle: Double) = Vector3(x, cos(angle) * y - sin(angle) * z, sin(angle) * y + cos(angle) * z)
        fun rotateY(angle: Double) = Vector3(cos(angle) * x + sin(angle) * z, y, -sin(angle) * x + cos(angle) * z)
        fun rotateZ(angle: Double) = Vector3(cos(angle) * x - sin(angle) * y, sin(angle) * x + cos(angle) * y, z)
    }

    private fun estimator() = ImprovedVanishingPointCalibrationEstimator(config())

    private fun config() = VanishingPointCalibrationConfig(
        inlierDistancePixels = 4.0,
        minimumInlierLineCount = 3,
        minimumLineLengthPixels = 24.0,
        minimumLineIntersectionDeterminant = 1e-6,
        minimumHorizonSpanPixels = 24.0,
        crossCheckConsistency = Confidence.of(0.5),
    )

    companion object {
        private const val RADIANS_PER_DEGREE = Math.PI / 180.0
        private const val YAW_RADIANS = 31.0 * RADIANS_PER_DEGREE
        private const val ANGLE_TOLERANCE = 1e-6
        private const val NUMERICAL_TOLERANCE = 1e-6
        private const val NOISY_ANGLE_TOLERANCE = 0.5
    }
}
