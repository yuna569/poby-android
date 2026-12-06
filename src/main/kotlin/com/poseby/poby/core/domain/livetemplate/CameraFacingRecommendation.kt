package com.poseby.poby.core.domain.livetemplate

import com.poseby.poby.core.domain.entities.RecommendedCameraFacing

/**
 * A statistical prior is an explicit unknown, not evidence that the rear camera was used.
 *
 * Other low-confidence estimates remain actionable as requested: only a value produced with no
 * image or camera evidence is prevented from switching the active camera.
 */
fun MetadataEstimate<CameraFacing>?.toRecommendedCameraFacing():
    RecommendedCameraFacing = when {
    this == null -> RecommendedCameraFacing.UNKNOWN
    provenance.primarySource == MetadataSource.STATISTICAL_PRIOR ->
        RecommendedCameraFacing.UNKNOWN
    value == CameraFacing.FRONT -> RecommendedCameraFacing.FRONT
    else -> RecommendedCameraFacing.BACK
}
