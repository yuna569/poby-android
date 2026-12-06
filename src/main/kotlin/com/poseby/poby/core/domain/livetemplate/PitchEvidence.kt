package com.poseby.poby.core.domain.livetemplate

import kotlin.math.sqrt

/** Optical-axis elevation: negative looks upward, positive looks downward. */
enum class PitchDirection {
    UPWARD,
    LEVEL,
    DOWNWARD,
}

enum class PitchConfidence {
    HIGH,
    MEDIUM,
    LOW,
    UNCALIBRATED,
}

data class PitchEvidence(
    val direction: PitchDirection,
    val rawScore: Double? = null,
    val calibration: PitchCalibrationEvidence? = null,
    val diagnostics: Map<String, String> = emptyMap(),
    val policyVersion: String = PitchGuidanceConfig.CALIBRATION_VERSION,
) {
    init {
        require(rawScore == null || rawScore.isFinite())
        require(policyVersion.isNotBlank())
    }
}

/** Held-out, labelled group results; a per-image model score is not calibration evidence. */
data class PitchCalibrationEvidence(
    val calibrationDatasetId: String,
    val validationDatasetId: String,
    val validationGroupId: String,
    val methodVersion: AnalysisVersion,
    val source: MetadataSource,
    val correctDirectionSamples: Int,
    val totalSamples: Int,
    val calibrationVersion: String = PitchGuidanceConfig.CALIBRATION_VERSION,
) {
    init {
        require(calibrationDatasetId.isNotBlank())
        require(validationDatasetId.isNotBlank())
        require(validationGroupId.isNotBlank())
        require(calibrationVersion.isNotBlank())
        require(totalSamples >= 0 && correctDirectionSamples in 0..totalSamples)
    }
}

data class PitchGuidanceConfig(
    val levelBoundaryDegrees: Double = LEVEL_BOUNDARY_DEGREES,
    val directionHysteresisDegrees: Double = DIRECTION_HYSTERESIS_DEGREES,
    val minimumValidationSamples: Int = MINIMUM_VALIDATION_SAMPLES,
    val highValidationAccuracy: Double = HIGH_VALIDATION_ACCURACY,
    val mediumValidationAccuracy: Double = MEDIUM_VALIDATION_ACCURACY,
    val validationWilsonZ: Double = VALIDATION_WILSON_Z,
    val maximumSensorAgeMillis: Long = MAXIMUM_SENSOR_AGE_MILLIS,
    val calibrationVersion: String = CALIBRATION_VERSION,
) {
    init {
        require(
            levelBoundaryDegrees.isFinite() && levelBoundaryDegrees > ZERO &&
                levelBoundaryDegrees < MAXIMUM_PITCH_DEGREES,
        )
        require(
            directionHysteresisDegrees.isFinite() && directionHysteresisDegrees >= ZERO &&
                directionHysteresisDegrees < levelBoundaryDegrees &&
                levelBoundaryDegrees + directionHysteresisDegrees <= MAXIMUM_PITCH_DEGREES,
        )
        require(minimumValidationSamples > 0)
        require(
            mediumValidationAccuracy > ZERO && mediumValidationAccuracy < highValidationAccuracy &&
                highValidationAccuracy <= ONE,
        )
        require(validationWilsonZ.isFinite() && validationWilsonZ > ZERO)
        require(maximumSensorAgeMillis >= 0L)
        require(calibrationVersion.isNotBlank())
    }

    companion object {
        const val CALIBRATION_VERSION = "pitch-calibration-v1"
        const val MAXIMUM_PITCH_DEGREES = 90.0
        private const val LEVEL_BOUNDARY_DEGREES = 10.0
        private const val DIRECTION_HYSTERESIS_DEGREES = 2.0
        private const val MINIMUM_VALIDATION_SAMPLES = 30
        private const val HIGH_VALIDATION_ACCURACY = 0.95
        private const val MEDIUM_VALIDATION_ACCURACY = 0.80
        private const val VALIDATION_WILSON_Z = 1.96
        private const val MAXIMUM_SENSOR_AGE_MILLIS = 1_000L
        private const val ZERO = 0.0
        private const val ONE = 1.0
        val DEFAULT = PitchGuidanceConfig()
    }
}

class PitchDirectionClassifier(
    private val config: PitchGuidanceConfig = PitchGuidanceConfig.DEFAULT,
) {
    fun classify(degrees: Double): PitchDirection {
        require(
            degrees.isFinite() &&
                degrees in -PitchGuidanceConfig.MAXIMUM_PITCH_DEGREES..PitchGuidanceConfig.MAXIMUM_PITCH_DEGREES,
        )
        return when {
            degrees < -config.levelBoundaryDegrees -> PitchDirection.UPWARD
            degrees > config.levelBoundaryDegrees -> PitchDirection.DOWNWARD
            else -> PitchDirection.LEVEL
        }
    }
}

data class PitchConfidenceAssessment(
    val confidence: PitchConfidence,
    val exclusionReason: String? = null,
    val validationLowerBound: Double? = null,
)

/** Offline validation-group evaluation only. Runtime participation uses PitchSourcePolicy. */
class PitchConfidencePolicy(
    private val config: PitchGuidanceConfig = PitchGuidanceConfig.DEFAULT,
) {
    fun evaluate(estimate: MetadataEstimate<AngleDegrees>): PitchConfidenceAssessment {
        val evidence = estimate.pitchEvidence ?: return uncalibrated("MISSING_PITCH_EVIDENCE")
        if (evidence.policyVersion != config.calibrationVersion) {
            return uncalibrated("POLICY_VERSION_MISMATCH")
        }
        val calibration = evidence.calibration ?: return uncalibrated("MISSING_CALIBRATION")
        if (estimate.provenance.primarySource == MetadataSource.STATISTICAL_PRIOR) {
            return uncalibrated("STATISTICAL_PRIOR")
        }
        if (
            estimate.value.value !in
            -PitchGuidanceConfig.MAXIMUM_PITCH_DEGREES..PitchGuidanceConfig.MAXIMUM_PITCH_DEGREES
        ) {
            return uncalibrated("INVALID_ANGLE")
        }
        if (PitchDirectionClassifier(config).classify(estimate.value.value) != evidence.direction) {
            return uncalibrated("DIRECTION_MISMATCH")
        }
        if (calibration.calibrationVersion != config.calibrationVersion) {
            return uncalibrated("CALIBRATION_VERSION_MISMATCH")
        }
        if (
            calibration.methodVersion != estimate.provenance.analysisVersion ||
            calibration.source != estimate.provenance.primarySource
        ) {
            return uncalibrated("PROVENANCE_MISMATCH")
        }
        if (calibration.calibrationDatasetId == calibration.validationDatasetId) {
            return uncalibrated("VALIDATION_DATA_OVERLAP")
        }
        if (calibration.totalSamples < config.minimumValidationSamples) {
            return uncalibrated("INSUFFICIENT_VALIDATION_SAMPLES")
        }
        val lowerBound = wilsonLowerBound(calibration.correctDirectionSamples, calibration.totalSamples)
        val confidence = when {
            lowerBound >= config.highValidationAccuracy -> PitchConfidence.HIGH
            lowerBound >= config.mediumValidationAccuracy -> PitchConfidence.MEDIUM
            else -> PitchConfidence.LOW
        }
        return PitchConfidenceAssessment(
            confidence = confidence,
            exclusionReason = "LOW_VALIDATION_ACCURACY".takeIf { confidence == PitchConfidence.LOW },
            validationLowerBound = lowerBound,
        )
    }

    private fun wilsonLowerBound(correct: Int, total: Int): Double {
        val count = total.toDouble()
        val accuracy = correct / count
        val zSquared = config.validationWilsonZ * config.validationWilsonZ
        val center = accuracy + zSquared / (TWO * count)
        val radius = config.validationWilsonZ * sqrt(
            accuracy * (ONE - accuracy) / count + zSquared / (FOUR * count * count),
        )
        return ((center - radius) / (ONE + zSquared / count)).coerceIn(0.0, ONE)
    }

    private fun uncalibrated(reason: String) = PitchConfidenceAssessment(
        confidence = PitchConfidence.UNCALIBRATED,
        exclusionReason = reason,
    )

    private companion object {
        const val ONE = 1.0
        const val TWO = 2.0
        const val FOUR = 4.0
    }
}
