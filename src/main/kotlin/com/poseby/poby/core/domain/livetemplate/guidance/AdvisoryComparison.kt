package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.*

internal data class AdvisoryComparison(
    val field: GuidanceField,
    val action: GuidanceAction?,
    val status: GuidanceFieldStatus,
    val exclusionReason: GuidanceFieldExclusionReason? = null,
) {
    val assessment: GuidanceFieldAssessment
        get() = GuidanceFieldAssessment(
            field = this.field,
            participation = GuidanceParticipation.GUIDANCE_ONLY,
            status = status,
            // Binary rule satisfaction, never an angle/expression accuracy probability.
            matchScore = when (status) {
                GuidanceFieldStatus.MATCHED -> Confidence.of(MATCH_SCORE)
                GuidanceFieldStatus.MISMATCHED -> Confidence.of(MISMATCH_SCORE)
                else -> null
            },
            exclusionReason = exclusionReason,
        )

    val instruction: GuidanceInstruction?
        get() = action?.takeIf { status == GuidanceFieldStatus.MISMATCHED || status == GuidanceFieldStatus.PENDING }
            ?.let { GuidanceInstruction(this.field, it) }

    private companion object {
        const val MATCH_SCORE = 1.0
        const val MISMATCH_SCORE = 0.0
    }
}
