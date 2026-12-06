package com.poseby.poby.core.domain.livetemplate.extraction

import kotlin.math.hypot

/** Diagnostic choices. Neither algorithm has a measured production error distribution. */
enum class GeometryCalibrationMode { LEGACY, IMPROVED }

enum class GeometryCalibrationFailureReason {
    NO_LINES,
    MISSING_FOCAL_LENGTH,
    INSUFFICIENT_LINE_FAMILIES,
    DEGENERATE_HORIZON,
    INVALID_RESULT,
}

enum class GeometryCalibrationAssumption {
    IMAGE_CENTER_IS_PRINCIPAL_POINT,
    EXIF_35MM_IS_DIAGONAL_EQUIVALENT,
    CROP_AND_LENS_DISTORTION_UNKNOWN,
    TWO_LINE_FAMILIES_ARE_HORIZONTAL,
    UNCALIBRATED_ERROR,
}

/** Intrinsics in the same upright, unmirrored pixel coordinates as the supplied image. */
data class GeometryCameraIntrinsics(
    val focalLengthXPixels: Double,
    val focalLengthYPixels: Double,
    val principalPointXPixels: Double,
    val principalPointYPixels: Double,
) {
    init {
        require(focalLengthXPixels.isFinite() && focalLengthXPixels > 0.0)
        require(focalLengthYPixels.isFinite() && focalLengthYPixels > 0.0)
        require(principalPointXPixels.isFinite() && principalPointYPixels.isFinite())
    }

    /** Crop before resize; the principal point need not remain inside the resulting image. */
    fun croppedAndScaled(
        cropLeftPixels: Double,
        cropTopPixels: Double,
        scaleX: Double,
        scaleY: Double,
    ): GeometryCameraIntrinsics {
        require(cropLeftPixels.isFinite() && cropTopPixels.isFinite())
        require(scaleX.isFinite() && scaleX > 0.0 && scaleY.isFinite() && scaleY > 0.0)
        return GeometryCameraIntrinsics(
            focalLengthXPixels = focalLengthXPixels * scaleX,
            focalLengthYPixels = focalLengthYPixels * scaleY,
            principalPointXPixels = (principalPointXPixels - cropLeftPixels) * scaleX,
            principalPointYPixels = (principalPointYPixels - cropTopPixels) * scaleY,
        )
    }
}

/** Undirected horizon ax + by + c = 0, with hypot(a, b) = 1 and b >= 0. */
data class GeometryHorizon(val a: Double, val b: Double, val c: Double) {
    init {
        require(a.isFinite() && b.isFinite() && c.isFinite())
        require(hypot(a, b) > 0.0)
    }
}

data class GeometryCalibrationDiagnostics(
    val mode: GeometryCalibrationMode,
    val failureReason: GeometryCalibrationFailureReason? = null,
    val detectedLineCount: Int = 0,
    val inlierLineCount: Int = 0,
    val meanResidualPixels: Double? = null,
    val inlierRatio: Double? = null,
    /** Absolute dot product of normalized camera-space vanishing directions; not confidence. */
    val orthogonalityError: Double? = null,
    val assumptions: Set<GeometryCalibrationAssumption> = emptySet(),
    val vanishingPoints: List<GeometryPoint> = emptyList(),
    val horizon: GeometryHorizon? = null,
)

data class GeometryCalibrationEstimate(
    val observation: CameraCalibrationObservation?,
    val diagnostics: GeometryCalibrationDiagnostics,
)
