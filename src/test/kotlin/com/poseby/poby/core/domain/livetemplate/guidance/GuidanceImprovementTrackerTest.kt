package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.Confidence
import com.poseby.poby.core.domain.livetemplate.GuidanceAction
import com.poseby.poby.core.domain.livetemplate.GuidanceField
import com.poseby.poby.core.domain.livetemplate.GuidanceFieldAssessment
import com.poseby.poby.core.domain.livetemplate.GuidanceFieldStatus
import com.poseby.poby.core.domain.livetemplate.GuidanceInstruction
import com.poseby.poby.core.domain.livetemplate.GuidanceParticipation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidanceImprovementTrackerTest {
    private val tracker = GuidanceImprovementTracker(MINIMUM_SCORE_DELTA)
    private val rotateRight = GuidanceInstruction(
        field = GuidanceField.ROLL,
        action = GuidanceAction.ROTATE_CLOCKWISE,
    )

    @Test
    fun firstContinuousAdjustment_establishesBaselineWithoutPulse() {
        assertFalse(
            tracker.onCandidate(
                candidate = rotateRight,
                displayedInstruction = null,
                assessment = assessment(GuidanceField.ROLL, BASELINE_SCORE),
            ),
        )
    }

    @Test
    fun higherScore_emitsPulseForEveryContinuousGuidanceType() {
        continuousInstructions().forEach { instruction ->
            val fieldTracker = GuidanceImprovementTracker(MINIMUM_SCORE_DELTA)
            fieldTracker.onCandidate(
                candidate = instruction,
                displayedInstruction = instruction,
                assessment = assessment(instruction.field, BASELINE_SCORE),
            )

            assertTrue(
                "${instruction.action} should emit an improvement pulse",
                fieldTracker.onCandidate(
                    candidate = instruction,
                    displayedInstruction = instruction,
                    assessment = assessment(
                        instruction.field,
                        BASELINE_SCORE + SIGNIFICANT_SCORE_CHANGE,
                    ),
                ),
            )
        }
    }

    @Test
    fun lowerScore_neverEmitsPulseOrLowersBestScore() {
        tracker.onCandidate(
            candidate = rotateRight,
            displayedInstruction = rotateRight,
            assessment = assessment(GuidanceField.ROLL, BASELINE_SCORE),
        )

        assertFalse(
            tracker.onCandidate(
                candidate = rotateRight,
                displayedInstruction = rotateRight,
                assessment = assessment(
                    GuidanceField.ROLL,
                    BASELINE_SCORE - SIGNIFICANT_SCORE_CHANGE,
                ),
            ),
        )
        assertFalse(
            tracker.onCandidate(
                candidate = rotateRight,
                displayedInstruction = rotateRight,
                assessment = assessment(GuidanceField.ROLL, BASELINE_SCORE),
            ),
        )
    }

    @Test
    fun subThresholdImprovements_accumulateUntilTheyBeatBestScore() {
        tracker.onCandidate(
            candidate = rotateRight,
            displayedInstruction = rotateRight,
            assessment = assessment(GuidanceField.ROLL, BASELINE_SCORE),
        )

        assertFalse(
            tracker.onCandidate(
                candidate = rotateRight,
                displayedInstruction = rotateRight,
                assessment = assessment(
                    GuidanceField.ROLL,
                    BASELINE_SCORE + SUB_THRESHOLD_SCORE_CHANGE,
                ),
            ),
        )
        assertTrue(
            tracker.onCandidate(
                candidate = rotateRight,
                displayedInstruction = rotateRight,
                assessment = assessment(
                    GuidanceField.ROLL,
                    BASELINE_SCORE + SIGNIFICANT_SCORE_CHANGE,
                ),
            ),
        )
    }

    @Test
    fun undisplayedDirectionAndCameraSwitch_neverEmitPulse() {
        tracker.onCandidate(
            candidate = rotateRight,
            displayedInstruction = rotateRight,
            assessment = assessment(GuidanceField.ROLL, BASELINE_SCORE),
        )
        val rotateLeft = rotateRight.copy(
            action = GuidanceAction.ROTATE_COUNTER_CLOCKWISE,
        )
        assertFalse(
            tracker.onCandidate(
                candidate = rotateLeft,
                displayedInstruction = rotateRight,
                assessment = assessment(
                    GuidanceField.ROLL,
                    BASELINE_SCORE + SIGNIFICANT_SCORE_CHANGE,
                ),
            ),
        )

        val switchCamera = GuidanceInstruction(
            field = GuidanceField.CAMERA_FACING,
            action = GuidanceAction.SWITCH_TO_FRONT_CAMERA,
        )
        assertFalse(
            tracker.onCandidate(
                candidate = switchCamera,
                displayedInstruction = switchCamera,
                assessment = assessment(GuidanceField.CAMERA_FACING, BASELINE_SCORE),
            ),
        )
    }

    private fun continuousInstructions(): List<GuidanceInstruction> = listOf(
        GuidanceInstruction(GuidanceField.SUBJECT_SCALE, GuidanceAction.MOVE_CLOSER),
        GuidanceInstruction(GuidanceField.SUBJECT_SCALE, GuidanceAction.MOVE_FARTHER),
        GuidanceInstruction(GuidanceField.OUTLINE, GuidanceAction.MOVE_LEFT),
        GuidanceInstruction(GuidanceField.OUTLINE, GuidanceAction.MOVE_RIGHT),
        GuidanceInstruction(GuidanceField.OUTLINE, GuidanceAction.MOVE_UP),
        GuidanceInstruction(GuidanceField.OUTLINE, GuidanceAction.MOVE_DOWN),
        GuidanceInstruction(GuidanceField.OUTLINE, GuidanceAction.ALIGN_OUTLINE),
        GuidanceInstruction(GuidanceField.PITCH, GuidanceAction.TILT_UP),
        GuidanceInstruction(GuidanceField.PITCH, GuidanceAction.TILT_DOWN),
        GuidanceInstruction(GuidanceField.ROLL, GuidanceAction.ROTATE_CLOCKWISE),
        GuidanceInstruction(GuidanceField.ROLL, GuidanceAction.ROTATE_COUNTER_CLOCKWISE),
        GuidanceInstruction(GuidanceField.FACE_YAW, GuidanceAction.TURN_FACE_LEFT),
        GuidanceInstruction(GuidanceField.FACE_YAW, GuidanceAction.TURN_FACE_RIGHT),
        GuidanceInstruction(GuidanceField.FACE_ALIGNMENT, GuidanceAction.ALIGN_FACE),
    )

    private fun assessment(
        field: GuidanceField,
        score: Double,
    ) = GuidanceFieldAssessment(
        field = field,
        participation = GuidanceParticipation.READY_REQUIRED,
        status = GuidanceFieldStatus.MISMATCHED,
        matchScore = Confidence.of(score),
    )

    companion object {
        private const val MINIMUM_SCORE_DELTA = 0.01
        private const val BASELINE_SCORE = 0.80
        private const val SIGNIFICANT_SCORE_CHANGE = 0.02
        private const val SUB_THRESHOLD_SCORE_CHANGE = 0.005
    }
}
