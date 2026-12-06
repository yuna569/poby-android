package com.poseby.poby.core.domain.livetemplate.guidance

/** Image evidence required to report usable eye observations; no blink decision policy. */
data class CaptureEyeAnalysisConfig(
    val minimumFacePixels: Int = 80,
    val maximumFaceAngleDegrees: Float = 20f,
) {
    init { require(minimumFacePixels > 0 && maximumFaceAngleDegrees > 0) }
}
