package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.FaceJawContour
import kotlin.math.hypot

internal object FaceJawMatcher {
    fun compare(
        templateJaw: FaceJawContour,
        observedJaw: FaceJawContour,
        chinDistanceToleranceRatio: Double,
    ): FaceJawMatch {
        require(chinDistanceToleranceRatio.isFinite() && chinDistanceToleranceRatio > NO_ERROR) {
            "Face chin tolerance ratio must be finite and positive."
        }
        val templateChin = templateJaw.points.maxBy { point -> point.y }
        val observedChin = observedJaw.points.maxBy { point -> point.y }
        val chinDistance = hypot(
            templateChin.x - observedChin.x,
            templateChin.y - observedChin.y,
        )
        val chinDistanceRatio = chinDistance / templateJaw.width
        return FaceJawMatch(
            matched = chinDistanceRatio <= chinDistanceToleranceRatio,
            chinDistanceRatio = chinDistanceRatio,
            score = (
                MATCHED_SCORE -
                    chinDistanceRatio / chinDistanceToleranceRatio
                ).coerceIn(MINIMUM_SCORE, MATCHED_SCORE),
        )
    }

    private const val NO_ERROR = 0.0
    private const val MINIMUM_SCORE = 0.0
    private const val MATCHED_SCORE = 1.0
}

internal data class FaceJawMatch(
    val matched: Boolean,
    val chinDistanceRatio: Double,
    val score: Double,
)
