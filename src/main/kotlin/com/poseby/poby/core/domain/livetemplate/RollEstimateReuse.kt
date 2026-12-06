package com.poseby.poby.core.domain.livetemplate

/** Camera roll comes from a capture sensor, never an image estimate or a person's pose. */
object RollEstimateReuse {
    const val MAXIMUM_ROLL_DEGREES = 180.0
    fun canReuse(estimate: MetadataEstimate<AngleDegrees>?): Boolean {
        if (estimate == null || !estimate.value.value.isFinite() ||
            estimate.value.value !in -MAXIMUM_ROLL_DEGREES..MAXIMUM_ROLL_DEGREES) return false
        return estimate.provenance.primarySource == MetadataSource.ROTATION_VECTOR_SENSOR
    }
}
