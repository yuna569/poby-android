package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

/** A fitted profile is accepted only with independent session validation and matching measurements. */
data class CaptureQualityProfile(
    val region: String,
    val measurementVersion: String,
    val minimumSharpness: Double,
    val maximumBroadFraction: Double,
    val minimumContrast: Double,
    val minimumShortEdge: Int,
    val minimumEdges: Int,
    val calibrationSessions: Set<String>,
    val validationSessions: Set<String>,
) {
    companion object { const val NATIVE_SUFFIX = "-native-v1" }
    init {
        require(region in setOf("face", "body") && measurementVersion.isNotBlank())
        require(minimumSharpness.isFinite() && minimumSharpness >= 0 && maximumBroadFraction in 0.0..1.0)
        require(minimumContrast.isFinite() && minimumContrast > 0 && minimumShortEdge > 0 && minimumEdges > 0)
        require(calibrationSessions.isNotEmpty() && validationSessions.isNotEmpty() && calibrationSessions.intersect(validationSessions).isEmpty())
    }
}

/** Not being severely blurred is insufficient positive evidence for a recommendation. */
class AutoCaptureRecommendationQuality(private val profiles: List<CaptureQualityProfile>) {
    fun assess(region: CaptureRegionQuality): CaptureVerdict = evaluate(region).first

    fun evaluate(region: CaptureRegionQuality, minimumSharpnessOverride: Double? = null): Pair<CaptureVerdict, String> {
        val profile = profiles.singleOrNull { it.region == region.region && it.measurementVersion == region.profileVersion } ?: return CaptureVerdict.UNKNOWN to "calibration_unavailable"
        val axes = region.blur.axes.filter { it.count >= profile.minimumEdges }
        if (minOf(region.width, region.height) < profile.minimumShortEdge || region.contrast < profile.minimumContrast || axes.isEmpty()) return CaptureVerdict.UNKNOWN to "insufficient_region_evidence"
        return if (region.sharpness >= (minimumSharpnessOverride ?: profile.minimumSharpness) && axes.all { it.broadCount.toDouble() / it.count <= profile.maximumBroadFraction }) CaptureVerdict.PASS to "quality_pass" else CaptureVerdict.FAIL to "below_recommendation_quality"
    }
}
