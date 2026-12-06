package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.*

/** Extracts only conspicuous targets. Neutral and uncertain guide evidence adds no obligation. */
internal object FaceExpressionGuidanceEvaluator {
    val fields = GuidanceField.entries.filterTo(linkedSetOf()) { it.isExpression }

    fun evaluate(
        template: LiveTemplate,
        observation: RealtimeGuidanceObservation,
    ): List<AdvisoryComparison> {
        val target = template.metadata.outline.faceExpression
        val current = observation.faceExpression
        val multipleFaces = listOfNotNull(
            target?.faceCount,
            current?.faceCount,
            template.metadata.outline.facePose?.faceCount,
            observation.facePose?.faceCount,
        ).any { it > FaceExpression.SINGLE_FACE }
        if (template.metadata.personCount != FaceExpression.SINGLE_FACE || multipleFaces) {
            return excluded(GuidanceFieldExclusionReason.NOT_OBSERVABLE)
        }
        if (target == null || target.faceCount != FaceExpression.SINGLE_FACE || target.version != FaceExpression.VERSION) {
            return excluded(GuidanceFieldExclusionReason.TEMPLATE_ESTIMATE_EXCLUDED)
        }
        val fresh = observation.faceCapturedAtEpochMillis?.let {
            observation.observedAtEpochMillis - it in NO_AGE..FaceExpressionTokens.MAX_OBSERVATION_AGE_MILLIS
        } == true
        val usable = current?.takeIf {
            fresh && it.faceCount == FaceExpression.SINGLE_FACE && it.version == FaceExpression.VERSION
        }
        val targets = mapOf(
            GuidanceField.EXPRESSION_EYES to target.eyeTarget(),
            GuidanceField.EXPRESSION_SMILE to GuidanceAction.SMILE.takeIf {
                target.smile?.let { it >= FaceExpressionTokens.GUIDE_SMILE_MINIMUM } == true
            },
            GuidanceField.EXPRESSION_MOUTH to GuidanceAction.OPEN_MOUTH.takeIf {
                target.mouthOpenRatio?.let { it >= FaceExpressionTokens.GUIDE_MOUTH_OPEN_MINIMUM } == true
            },
        )
        return targets.map { (field, action) ->
            if (action == null) {
                AdvisoryComparison(field, null, GuidanceFieldStatus.EXCLUDED, GuidanceFieldExclusionReason.TEMPLATE_ESTIMATE_EXCLUDED)
            } else {
                val matched = usable?.matches(action)
                AdvisoryComparison(
                    field,
                    action,
                    when (matched) {
                        null -> GuidanceFieldStatus.PENDING
                        true -> GuidanceFieldStatus.MATCHED
                        false -> GuidanceFieldStatus.MISMATCHED
                    },
                )
            }
        }
    }

    private fun excluded(reason: GuidanceFieldExclusionReason) = fields.map {
        AdvisoryComparison(it, null, GuidanceFieldStatus.EXCLUDED, reason)
    }

    private fun FaceExpression.eyeTarget(): GuidanceAction? {
        val left = leftEyeOpen ?: return null
        val right = rightEyeOpen ?: return null
        val closed = FaceExpressionTokens.GUIDE_EYE_CLOSED_MAXIMUM
        val open = FaceExpressionTokens.GUIDE_EYE_OPEN_MINIMUM
        return when {
            left <= closed && right <= closed -> GuidanceAction.CLOSE_EYES
            left <= closed && right >= open || right <= closed && left >= open -> GuidanceAction.WINK
            else -> null
        }
    }

    private fun FaceExpression.matches(action: GuidanceAction): Boolean? = when (action) {
        GuidanceAction.WINK, GuidanceAction.CLOSE_EYES -> {
            val left = leftEyeOpen
            val right = rightEyeOpen
            if (left == null || right == null) null else {
                val closed = FaceExpressionTokens.LIVE_EYE_CLOSED_MAXIMUM
                val open = FaceExpressionTokens.LIVE_EYE_OPEN_MINIMUM
                if (action == GuidanceAction.CLOSE_EYES) left <= closed && right <= closed
                else left <= closed && right >= open || right <= closed && left >= open
            }
        }
        GuidanceAction.SMILE -> smile?.let { it >= FaceExpressionTokens.LIVE_SMILE_MINIMUM }
        GuidanceAction.OPEN_MOUTH -> mouthOpenRatio?.let { it >= FaceExpressionTokens.LIVE_MOUTH_OPEN_MINIMUM }
        else -> null
    }

    private const val NO_AGE = 0L
}
