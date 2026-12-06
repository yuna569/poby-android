package com.poseby.poby.core.domain.livetemplate

enum class GuidanceAccuracyField {
    PITCH,
    ROLL,
    CAMERA_FACING,
}

data class AbsoluteErrorLimit(
    val value: Double,
    val unit: AbsoluteErrorUnit,
) {
    init {
        require(value.isFinite() && value >= MIN_VALUE) {
            "Absolute error limit must be finite and non-negative."
        }
    }

    companion object {
        private const val MIN_VALUE = 0.0
    }
}

enum class GuidanceExclusionReason {
    SOURCE_NOT_ALLOWED,
    UNCALIBRATED,
    NO_THRESHOLD_CONFIGURED,
    ERROR_UNIT_MISMATCH,
    EXPECTED_ERROR_TOO_HIGH,
}

sealed interface GuidanceEligibility {
    data object Eligible : GuidanceEligibility

    data class Excluded(
        val reason: GuidanceExclusionReason,
    ) : GuidanceEligibility
}

class GuidanceAccuracyConfig(
    absoluteErrorLimits: Map<GuidanceAccuracyField, AbsoluteErrorLimit>,
    relativeErrorLimits: Map<GuidanceAccuracyField, Double>,
    excludedPrimarySources: Set<MetadataSource>,
) {
    private val absoluteErrorLimits = absoluteErrorLimits.toMap()
    private val relativeErrorLimits = relativeErrorLimits.toMap()
    private val excludedPrimarySources = excludedPrimarySources.toSet()

    init {
        require(relativeErrorLimits.values.all { it.isFinite() && it >= MIN_ERROR }) {
            "Relative error limits must be finite and non-negative."
        }
    }

    fun eligibility(
        field: GuidanceAccuracyField,
        estimate: MetadataEstimate<*>,
    ): GuidanceEligibility {
        if (estimate.provenance.primarySource in excludedPrimarySources) {
            return GuidanceEligibility.Excluded(GuidanceExclusionReason.SOURCE_NOT_ALLOWED)
        }

        return when (val calibration = estimate.calibration) {
            is EstimateCalibration.AbsoluteError -> evaluateAbsolute(field, calibration)
            is EstimateCalibration.RelativeError -> evaluateRelative(field, calibration)
            is EstimateCalibration.CategoricalError ->
                GuidanceEligibility.Excluded(GuidanceExclusionReason.NO_THRESHOLD_CONFIGURED)
            EstimateCalibration.Uncalibrated ->
                GuidanceEligibility.Excluded(GuidanceExclusionReason.UNCALIBRATED)
        }
    }

    private fun evaluateAbsolute(
        field: GuidanceAccuracyField,
        error: EstimateCalibration.AbsoluteError,
    ): GuidanceEligibility {
        val limit = absoluteErrorLimits[field]
            ?: return GuidanceEligibility.Excluded(
                GuidanceExclusionReason.NO_THRESHOLD_CONFIGURED,
            )
        if (limit.unit != error.unit) {
            return GuidanceEligibility.Excluded(GuidanceExclusionReason.ERROR_UNIT_MISMATCH)
        }
        return if (error.value <= limit.value) {
            GuidanceEligibility.Eligible
        } else {
            GuidanceEligibility.Excluded(GuidanceExclusionReason.EXPECTED_ERROR_TOO_HIGH)
        }
    }

    private fun evaluateRelative(
        field: GuidanceAccuracyField,
        error: EstimateCalibration.RelativeError,
    ): GuidanceEligibility {
        val limit = relativeErrorLimits[field]
            ?: return GuidanceEligibility.Excluded(
                GuidanceExclusionReason.NO_THRESHOLD_CONFIGURED,
            )
        return if (error.fraction <= limit) {
            GuidanceEligibility.Eligible
        } else {
            GuidanceEligibility.Excluded(GuidanceExclusionReason.EXPECTED_ERROR_TOO_HIGH)
        }
    }

    companion object {
        private const val MIN_ERROR = 0.0
        private const val BALANCED_PITCH_ROLL_ERROR_DEGREES = 8.0

        val BALANCED = GuidanceAccuracyConfig(
            absoluteErrorLimits = mapOf(
                GuidanceAccuracyField.PITCH to AbsoluteErrorLimit(
                    BALANCED_PITCH_ROLL_ERROR_DEGREES,
                    AbsoluteErrorUnit.DEGREES,
                ),
                GuidanceAccuracyField.ROLL to AbsoluteErrorLimit(
                    BALANCED_PITCH_ROLL_ERROR_DEGREES,
                    AbsoluteErrorUnit.DEGREES,
                ),
            ),
            relativeErrorLimits = emptyMap(),
            excludedPrimarySources = setOf(MetadataSource.STATISTICAL_PRIOR),
        )
    }
}
