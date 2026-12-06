package com.poseby.poby.core.domain.livetemplate

/** Only captured sensor measurements can supply a camera angle. */
object PitchEstimateReuse {
    fun canReuse(estimate: MetadataEstimate<AngleDegrees>?): Boolean {
        if (estimate == null || !estimate.value.value.isFinite() ||
            estimate.value.value !in -PitchGuidanceConfig.MAXIMUM_PITCH_DEGREES..PitchGuidanceConfig.MAXIMUM_PITCH_DEGREES) return false
        return estimate.provenance.primarySource == MetadataSource.ROTATION_VECTOR_SENSOR
    }
}
