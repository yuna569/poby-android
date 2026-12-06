package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

/** Conservative initial profile, checked against user-labeled captures; broader validation remains. */
data class AutoCaptureBlurConfig(
    val exclusionEnabled: Boolean = true,
    val minimumEdges: Int = 32,
    val minimumBlurredEdgeFraction: Double = 0.98,
    val corroboratingAngularSpeed: Double = 1.0,
    val minimumMotionSupportedBroadFraction: Double = 0.97,
    val minimumMotionSupportedEdgeFraction: Double = 0.99,
    val broadEdgePixels: Int = 8,
    val supportedBroadEdgePixels: Int = 6,
    val profileRadius: Int = 16,
    val lineStride: Int = 8,
    val minimumContrast: Double = 24.0,
    val minimumGradient: Double = 1.5,
    val maximumOppositeGradientFraction: Double = 0.10,
) {
    init {
        require(minimumEdges > 0 && minimumBlurredEdgeFraction in 0.0..1.0)
        require(minimumMotionSupportedBroadFraction in 0.0..minimumBlurredEdgeFraction)
        require(minimumMotionSupportedEdgeFraction in minimumBlurredEdgeFraction..1.0)
        require(corroboratingAngularSpeed.isFinite() && corroboratingAngularSpeed > 0)
        require(broadEdgePixels > supportedBroadEdgePixels && supportedBroadEdgePixels > 0)
        require(profileRadius > broadEdgePixels && lineStride > 0)
        require(minimumContrast > 0 && minimumGradient > 0)
        require(maximumOppositeGradientFraction in 0.0..1.0)
    }
}

data class BlurEdgeEvidence(val count: Int, val broadCount: Int, val supportedBroadCount: Int) {
    init { require(count >= 0 && broadCount in 0..count && supportedBroadCount in broadCount..count) }
}

data class AutoCaptureBlurEvidence(
    val axes: List<BlurEdgeEvidence>,
    /** Angular speed near receipt of this frame, not a measurement integrated over exposure. */
    val angularSpeedRadiansPerSecond: Double? = null,
) {
    init { require(angularSpeedRadiansPerSecond == null || angularSpeedRadiansPerSecond.isFinite() && angularSpeedRadiansPerSecond >= 0) }
}

enum class AutoCaptureBlurDecision { INCONCLUSIVE, RETAIN, SEVERE }

class AutoCaptureBlurClassifier(private val config: AutoCaptureBlurConfig = AutoCaptureBlurConfig()) {
    fun shouldExclude(evidence: AutoCaptureBlurEvidence?): Boolean =
        config.exclusionEnabled && assess(evidence) == AutoCaptureBlurDecision.SEVERE

    fun assess(evidence: AutoCaptureBlurEvidence?): AutoCaptureBlurDecision {
        val axes = evidence?.axes?.filter { it.count >= config.minimumEdges }.orEmpty()
        if (axes.isEmpty()) return AutoCaptureBlurDecision.INCONCLUSIVE
        val motionSupportsBlur = (evidence?.angularSpeedRadiansPerSecond ?: 0.0) >= config.corroboratingAngularSpeed
        val severe = axes.any { axis ->
            axis.broadCount.toDouble() / axis.count >= config.minimumBlurredEdgeFraction ||
                (motionSupportsBlur && axis.broadCount.toDouble() / axis.count >= config.minimumMotionSupportedBroadFraction && axis.supportedBroadCount.toDouble() / axis.count >= config.minimumMotionSupportedEdgeFraction)
        }
        return if (severe) AutoCaptureBlurDecision.SEVERE else AutoCaptureBlurDecision.RETAIN
    }
}
