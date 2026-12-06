package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

/** Initial ROI-specific thresholds. Recorded versions distinguish tuning from validated accuracy. */
data class AutoCaptureFaceQualityConfig(
    val minimumShortEdge: Int = 96,
    val minimumEdges: Int = 12,
    val minimumSevereDirections: Int = 1,
    val minimumContrast: Double = 12.0,
    val severeBroadFraction: Double = 0.95,
    val severeSharpnessMaximum: Double = 0.025,
    val sampleLongEdge: Int = 384,
    val version: String = "face-edge-focus-v1-initial",
) {
    init {
        require(minimumSevereDirections > 0)
        require(minimumShortEdge > 0 && minimumEdges > 0 && minimumContrast > 0)
        require(severeBroadFraction in 0.0..1.0 && severeSharpnessMaximum >= 0 && sampleLongEdge >= minimumShortEdge)
    }
}

data class AutoCaptureQualityConfig(
    val face: AutoCaptureFaceQualityConfig = AutoCaptureFaceQualityConfig(),
    val body: AutoCaptureBlurConfig = AutoCaptureBlurConfig(),
)

class AutoCaptureQualityClassifier(private val config: AutoCaptureQualityConfig = AutoCaptureQualityConfig()) {
    fun assess(region: CaptureRegionQuality): CaptureVerdict {
        if (region.region != "face") return when (AutoCaptureBlurClassifier(config.body).assess(region.blur)) {
            AutoCaptureBlurDecision.SEVERE -> if (config.body.exclusionEnabled) CaptureVerdict.FAIL else CaptureVerdict.PASS
            AutoCaptureBlurDecision.RETAIN -> CaptureVerdict.PASS
            AutoCaptureBlurDecision.INCONCLUSIVE -> CaptureVerdict.UNKNOWN
        }
        val face = config.face
        val axes = region.blur.axes.filter { it.count >= face.minimumEdges }
        return when {
            minOf(region.width, region.height) < face.minimumShortEdge || region.contrast < face.minimumContrast || axes.isEmpty() -> CaptureVerdict.UNKNOWN
            axes.count { it.broadCount.toDouble() / it.count >= face.severeBroadFraction } >= face.minimumSevereDirections && region.sharpness <= face.severeSharpnessMaximum -> CaptureVerdict.FAIL
            else -> CaptureVerdict.PASS
        }
    }
}
