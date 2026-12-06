package com.poseby.poby.core.domain.livetemplate

/** Origin is an authority policy, not a calibrated probability of correctness. */
enum class PitchInformationSource { MEASURED, ESTIMATED, UNAVAILABLE }

class PitchSourcePolicy {
    fun evaluate(estimate: MetadataEstimate<AngleDegrees>): PitchConfidenceAssessment {
        val angle = estimate.value.value
        if (!angle.isFinite() || angle !in -PitchGuidanceConfig.MAXIMUM_PITCH_DEGREES..PitchGuidanceConfig.MAXIMUM_PITCH_DEGREES) {
            return unavailable("INVALID_ANGLE")
        }
        // HIGH/MEDIUM are retained as internal compatibility values for participation and old reports.
        // Runtime does not use validation sample counts or model confidence scores.
        return when (estimate.provenance.primarySource) {
            MetadataSource.ROTATION_VECTOR_SENSOR -> PitchConfidenceAssessment(PitchConfidence.HIGH)
            else -> unavailable("NO_SUPPORTED_PITCH_SOURCE")
        }
    }

    private fun unavailable(reason: String) = PitchConfidenceAssessment(PitchConfidence.UNCALIBRATED, reason)

    companion object {
        const val VERSION = "pitch-source-policy-v2-sensor-only"
    }
}

val PitchConfidenceAssessment.informationSource: PitchInformationSource
    get() = when (confidence) {
        PitchConfidence.HIGH -> PitchInformationSource.MEASURED
        PitchConfidence.MEDIUM -> PitchInformationSource.ESTIMATED
        else -> PitchInformationSource.UNAVAILABLE
    }
