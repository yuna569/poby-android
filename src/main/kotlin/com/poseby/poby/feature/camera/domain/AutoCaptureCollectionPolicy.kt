package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

/** Collection and recommendation may evolve independently while sharing the blur classifier. */
data class AutoCaptureCollectionConfig(val blur: AutoCaptureBlurConfig = AutoCaptureBlurConfig(),
    val quality: AutoCaptureQualityConfig = AutoCaptureQualityConfig(body = blur, face = AutoCaptureFaceQualityConfig(
        minimumSevereDirections = 2, severeBroadFraction = 0.98, version = "face-collection-two-directions-v1")))

/** Keep evaluable poses broadly. Composition, matching score and duplicates are decided at the end. */
class AutoCaptureCollectionPolicy(config: AutoCaptureCollectionConfig = AutoCaptureCollectionConfig()) {
    private val qualityClassifier = AutoCaptureQualityClassifier(config.quality)
    private val blurClassifier = AutoCaptureBlurClassifier(config.blur)

    fun rejectionReasons(candidate: AutoCaptureCandidate?): List<String> = when {
        candidate == null -> listOf("unevaluable_person")
        candidate.regionQuality.isNotEmpty() -> candidate.regionQuality.filter { qualityClassifier.assess(it) == CaptureVerdict.FAIL }
            .map { "severe_blur_${it.region}" }
        blurClassifier.shouldExclude(candidate.blurEvidence) -> listOf("severe_blur_legacy")
        else -> emptyList()
    }

    fun accepts(candidate: AutoCaptureCandidate?): Boolean = rejectionReasons(candidate).isEmpty()
}
