package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

/** Independent eligibility evidence: other matching scores cannot compensate for poor framing. */
data class AutoCaptureComposition(
    val boxIou: Double,
    val outlineMatched: Boolean,
    val scaleMatched: Boolean,
    val checks: List<CaptureCheck>? = null,
    val geometry: CaptureGeometry? = null,
) {
    init { require(boxIou.isFinite() && boxIou in 0.0..1.0) }

    fun isEligible(config: AutoCaptureCompositionConfig): Boolean =
        outlineMatched && scaleMatched && boxIou >= config.minimumBoxIou
}

data class AutoCaptureCompositionConfig(val minimumBoxIou: Double = 0.75) {
    init { require(minimumBoxIou.isFinite() && minimumBoxIou in 0.0..1.0) }
}
