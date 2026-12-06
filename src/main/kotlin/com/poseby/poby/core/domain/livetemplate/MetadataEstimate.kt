package com.poseby.poby.core.domain.livetemplate

@JvmInline
value class Confidence private constructor(val value: Double) {
    companion object {
        private const val MIN_VALUE = 0.0
        private const val MAX_VALUE = 1.0

        val NONE = Confidence(MIN_VALUE)
        val CERTAIN = Confidence(MAX_VALUE)

        fun of(value: Double): Confidence {
            require(value.isFinite() && value in MIN_VALUE..MAX_VALUE) {
                "Confidence must be finite and between 0 and 1."
            }
            return Confidence(value)
        }
    }
}

data class ConfidenceBreakdown(
    val sourceReliability: Confidence,
    val calibratedEstimatorConfidence: Confidence,
    val observability: Confidence,
    val crossCheckConsistency: Confidence,
) {
    val combined: Confidence = Confidence.of(
        sourceReliability.value *
            calibratedEstimatorConfidence.value *
            observability.value *
            crossCheckConsistency.value,
    )
}

enum class MetadataSource {
    POBY_METADATA,
    ROTATION_VECTOR_SENSOR,
    CAMERA2_CAPTURE_RESULT,
    STANDARD_EXIF,
    DEVICE_LENS_PROFILE,
    CAMERA_CALIBRATION_MODEL, // Decode legacy photos; camera guidance accepts sensor measurements only.
    VANISHING_POINT_GEOMETRY,
    POSE_GEOMETRY,
    FACE_GEOMETRY,
    STATISTICAL_PRIOR,
}

@JvmInline
value class AnalysisVersion(val value: String) {
    init {
        require(value.isNotBlank()) { "AnalysisVersion must not be blank." }
    }
}

data class MetadataProvenance(
    val primarySource: MetadataSource,
    val supportingSources: Set<MetadataSource> = emptySet(),
    val analysisVersion: AnalysisVersion,
) {
    init {
        require(primarySource !in supportingSources) {
            "Primary source must not be duplicated in supporting sources."
        }
    }
}

enum class AbsoluteErrorUnit {
    DEGREES,
    MILLIMETERS,
    METERS,
}

sealed interface EstimateCalibration {
    data class AbsoluteError(
        val value: Double,
        val unit: AbsoluteErrorUnit,
    ) : EstimateCalibration {
        init {
            require(value.isFinite() && value >= MIN_ERROR) {
                "Absolute error must be finite and non-negative."
            }
        }
    }

    data class RelativeError(
        val fraction: Double,
    ) : EstimateCalibration {
        init {
            require(fraction.isFinite() && fraction >= MIN_ERROR) {
                "Relative error must be finite and non-negative."
            }
        }
    }

    data class CategoricalError(
        val probability: Confidence,
    ) : EstimateCalibration

    data object Uncalibrated : EstimateCalibration

    companion object {
        private const val MIN_ERROR = 0.0
    }
}

data class MetadataEstimate<T>(
    val value: T,
    val confidence: ConfidenceBreakdown,
    val provenance: MetadataProvenance,
    val calibration: EstimateCalibration,
    val pitchEvidence: PitchEvidence? = null,
)
