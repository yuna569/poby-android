package com.poseby.poby.core.domain.livetemplate

/** Detector scores, not probabilities that the guide and current expression match. */
data class FaceExpression(
    val faceCount: Int,
    val leftEyeOpen: Double? = null,
    val rightEyeOpen: Double? = null,
    val smile: Double? = null,
    val mouthOpenRatio: Double? = null,
    val version: String = VERSION,
) {
    init {
        require(faceCount >= NO_FACES)
        require(version.isNotBlank())
        require(listOf(leftEyeOpen, rightEyeOpen, smile).all {
            it == null || it.isFinite() && it in SCORE_RANGE
        })
        require(mouthOpenRatio == null || mouthOpenRatio.isFinite() && mouthOpenRatio >= MIN_RATIO)
        require(faceCount == SINGLE_FACE ||
            listOf(leftEyeOpen, rightEyeOpen, smile, mouthOpenRatio).all { it == null })
    }

    companion object {
        const val VERSION = "mlkit-expression-classification-mouth-v1"
        const val NO_FACES = 0
        const val SINGLE_FACE = 1
        private const val MIN_RATIO = 0.0
        private val SCORE_RANGE = 0.0..1.0
    }
}

/** Conservative guide selection and more forgiving live matching; initial product tuning. */
object FaceExpressionTokens {
    const val GUIDE_SMILE_MINIMUM = 0.8
    const val GUIDE_EYE_CLOSED_MAXIMUM = 0.2
    const val GUIDE_EYE_OPEN_MINIMUM = 0.8
    const val GUIDE_MOUTH_OPEN_MINIMUM = 0.25
    const val LIVE_SMILE_MINIMUM = 0.65
    const val LIVE_EYE_CLOSED_MAXIMUM = 0.3
    const val LIVE_EYE_OPEN_MINIMUM = 0.65
    const val LIVE_MOUTH_OPEN_MINIMUM = 0.18
    const val MAX_OBSERVATION_AGE_MILLIS = 1_500L
    const val MINIMUM_MATCH_DURATION_MILLIS = 300L
    const val MINIMUM_DISTINCT_MATCH_FRAMES = 2
}
