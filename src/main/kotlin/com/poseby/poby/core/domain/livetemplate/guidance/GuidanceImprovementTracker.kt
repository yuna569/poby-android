package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.GuidanceAction
import com.poseby.poby.core.domain.livetemplate.GuidanceFieldAssessment
import com.poseby.poby.core.domain.livetemplate.GuidanceInstruction

/**
 * Emits a pulse whenever the displayed adjustment beats its last acknowledged best score.
 *
 * Worsening never emits a pulse and does not lower the best score, so returning to a previously
 * reached position is not misreported as new progress.
 */
internal class GuidanceImprovementTracker(
    private val minimumScoreDelta: Double,
) {
    private var baseline: ImprovementBaseline? = null

    init {
        require(minimumScoreDelta.isFinite() && minimumScoreDelta > 0.0) {
            "Progress score delta must be finite and positive."
        }
    }

    fun onCandidate(
        candidate: GuidanceInstruction?,
        displayedInstruction: GuidanceInstruction?,
        assessment: GuidanceFieldAssessment?,
    ): Boolean {
        if (candidate == null || !candidate.isProgressCapable()) {
            reset()
            return false
        }
        if (
            displayedInstruction != null &&
            !candidate.hasSameDirectionAs(displayedInstruction)
        ) {
            reset()
            return false
        }
        val score = assessment?.matchScore?.value ?: run {
            reset()
            return false
        }
        val currentBaseline = baseline
        if (currentBaseline == null || !currentBaseline.instruction.hasSameDirectionAs(candidate)) {
            baseline = ImprovementBaseline(candidate, score)
            return false
        }
        if (score - currentBaseline.bestScore >= minimumScoreDelta) {
            baseline = currentBaseline.copy(bestScore = score)
            return true
        }
        return false
    }

    fun reset() {
        baseline = null
    }

    private fun GuidanceInstruction.isProgressCapable(): Boolean =
        action in PROGRESS_CAPABLE_ACTIONS

    private fun GuidanceInstruction.hasSameDirectionAs(other: GuidanceInstruction): Boolean =
        field == other.field && action == other.action

    private data class ImprovementBaseline(
        val instruction: GuidanceInstruction,
        val bestScore: Double,
    )

    private companion object {
        val PROGRESS_CAPABLE_ACTIONS = setOf(
            GuidanceAction.MOVE_LEFT,
            GuidanceAction.MOVE_RIGHT,
            GuidanceAction.MOVE_UP,
            GuidanceAction.MOVE_DOWN,
            GuidanceAction.MOVE_CLOSER,
            GuidanceAction.MOVE_FARTHER,
            GuidanceAction.TILT_UP,
            GuidanceAction.TILT_DOWN,
            GuidanceAction.ROTATE_CLOCKWISE,
            GuidanceAction.ROTATE_COUNTER_CLOCKWISE,
            GuidanceAction.ALIGN_OUTLINE,
            GuidanceAction.TURN_FACE_LEFT,
            GuidanceAction.TURN_FACE_RIGHT,
            GuidanceAction.RAISE_FACE,
            GuidanceAction.LOWER_FACE,
            GuidanceAction.TILT_FACE_LEFT,
            GuidanceAction.TILT_FACE_RIGHT,
            GuidanceAction.ALIGN_FACE,
        )
    }
}
