package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.AngleDegrees
import com.poseby.poby.core.domain.livetemplate.CameraFacing
import com.poseby.poby.core.domain.livetemplate.GuidanceAction
import com.poseby.poby.core.domain.livetemplate.GuidanceReadiness
import com.poseby.poby.core.domain.livetemplate.LiveTemplateTestFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RealtimeGuidanceSessionTest {
    private val session = RealtimeGuidanceSession()

    @Test fun recordingScopeExcludesFaceAndBodyAndRestoresFullGuidanceAfterward() {
        session.selectTemplate(LiveTemplateTestFixtures.template(), SELECTED_AT)
        session.completeAnalysis(matchingObservation(FIRST_OBSERVED_AT))
        val recording = session.completeAnalysis(matchingObservation(SECOND_OBSERVED_AT), compositionOnly = true)
        val allowed = setOf(com.poseby.poby.core.domain.livetemplate.GuidanceField.OUTLINE,
            com.poseby.poby.core.domain.livetemplate.GuidanceField.SUBJECT_SCALE,
            com.poseby.poby.core.domain.livetemplate.GuidanceField.PITCH,
            com.poseby.poby.core.domain.livetemplate.GuidanceField.ROLL)
        assertTrue(recording.fieldAssessments.isNotEmpty())
        assertTrue(recording.fieldAssessments.all { it.field in allowed })
        assertTrue(recording.instruction?.field?.let { it in allowed } ?: true)
        val standby = session.completeAnalysis(matchingObservation(THIRD_OBSERVED_AT))
        assertTrue(standby.fieldAssessments.any { it.field !in allowed })
    }

    @Test
    fun twoConsecutiveMatches_enterReady() {
        session.selectTemplate(LiveTemplateTestFixtures.template(), SELECTED_AT)

        val first = session.completeAnalysis(matchingObservation(FIRST_OBSERVED_AT))
        val second = session.completeAnalysis(matchingObservation(SECOND_OBSERVED_AT))

        assertEquals(GuidanceReadiness.ANALYZING, first.readiness)
        assertEquals(GuidanceReadiness.READY, second.readiness)
    }

    @Test
    fun readyState_requiresTwoConsecutiveMismatchesToExit() {
        session.selectTemplate(LiveTemplateTestFixtures.template(), SELECTED_AT)
        session.completeAnalysis(matchingObservation(FIRST_OBSERVED_AT))
        session.completeAnalysis(matchingObservation(SECOND_OBSERVED_AT))

        val firstMismatch = session.completeAnalysis(
            matchingObservation(THIRD_OBSERVED_AT).copy(
                subjectBoundingBox = RealtimeObservation.NotObserved,
            ),
        )
        val secondMismatch = session.completeAnalysis(
            matchingObservation(FOURTH_OBSERVED_AT).copy(
                subjectBoundingBox = RealtimeObservation.NotObserved,
            ),
        )

        assertEquals(GuidanceReadiness.READY, firstMismatch.readiness)
        assertEquals(GuidanceReadiness.NOT_READY, secondMismatch.readiness)
    }

    @Test
    fun analysisGate_blocksConcurrentAndEarlyFramesThenResetsOnSelection() {
        session.selectTemplate(LiveTemplateTestFixtures.template(), SELECTED_AT)

        assertTrue(session.tryStartAnalysis(FIRST_OBSERVED_AT))
        assertFalse(session.tryStartAnalysis(SECOND_OBSERVED_AT))
        session.cancelAnalysis()
        assertFalse(session.tryStartAnalysis(EARLY_RETRY_AT))
        assertTrue(session.tryStartAnalysis(INTERVAL_ELAPSED_AT))

        session.selectTemplate(LiveTemplateTestFixtures.template(), RESELECTED_AT)
        assertTrue(session.tryStartAnalysis(RESELECTED_AT))
    }

    @Test
    fun clearingTemplate_returnsNoTemplateAndStopsAnalysis() {
        session.selectTemplate(LiveTemplateTestFixtures.template(), SELECTED_AT)

        val snapshot = session.selectTemplate(null, SECOND_OBSERVED_AT)

        assertEquals(GuidanceReadiness.NO_TEMPLATE, snapshot.readiness)
        assertFalse(session.tryStartAnalysis(THIRD_OBSERVED_AT))
    }

    @Test
    fun analyzerFailure_reportsUnavailableImmediately() {
        session.selectTemplate(LiveTemplateTestFixtures.template(), SELECTED_AT)

        val snapshot = session.completeAnalysis(
            matchingObservation(FIRST_OBSERVED_AT).copy(
                subjectBoundingBox = RealtimeObservation.Unavailable,
            ),
        )

        assertEquals(GuidanceReadiness.UNAVAILABLE, snapshot.readiness)
    }

    @Test
    fun horizontalMismatch_blocksReadyAndKeepsGuidanceVisible() {
        session.selectTemplate(LiveTemplateTestFixtures.template(), SELECTED_AT)
        val observation = matchingObservation(FIRST_OBSERVED_AT).copy(
            roll = RealtimeObservation.Observed(
                AngleDegrees(ROLL_OUTSIDE_TOLERANCE_DEGREES),
            ),
        )

        val first = session.completeAnalysis(observation)
        val second = session.completeAnalysis(
            observation.copy(observedAtEpochMillis = SECOND_OBSERVED_AT),
        )

        assertEquals(GuidanceReadiness.ANALYZING, first.readiness)
        assertEquals(GuidanceReadiness.NOT_READY, second.readiness)
        assertEquals(
            com.poseby.poby.core.domain.livetemplate.GuidanceField.ROLL,
            second.instruction?.field,
        )
    }

    @Test
    fun repeatedRollImprovement_incrementsVisualFeedbackSequence() {
        session.selectTemplate(LiveTemplateTestFixtures.template(), SELECTED_AT)

        val initial = session.completeAnalysis(
            observationWithRollError(
                errorDegrees = INITIAL_ROLL_ERROR_DEGREES,
                observedAt = FIRST_OBSERVED_AT,
            ),
        )
        session.completeAnalysis(
            observationWithRollError(
                errorDegrees = FIRST_IMPROVED_ROLL_ERROR_DEGREES,
                observedAt = SECOND_OBSERVED_AT,
            ),
        )
        session.completeAnalysis(
            observationWithRollError(
                errorDegrees = SECOND_IMPROVED_ROLL_ERROR_DEGREES,
                observedAt = THIRD_OBSERVED_AT,
            ),
        )
        val acknowledged = session.completeAnalysis(
            observationWithRollError(
                errorDegrees = THIRD_IMPROVED_ROLL_ERROR_DEGREES,
                observedAt = FOURTH_OBSERVED_AT,
            ),
        )

        assertEquals(GuidanceAction.ROTATE_CLOCKWISE, initial.instruction?.action)
        assertEquals(NO_IMPROVEMENT_SEQUENCE, initial.guidanceImprovementSequence)
        assertEquals(
            EXPECTED_IMPROVEMENT_SEQUENCE,
            acknowledged.guidanceImprovementSequence,
        )
    }

    @Test
    fun resolvedInstruction_incrementsCompletionSequenceAfterStableMatch() {
        session.selectTemplate(LiveTemplateTestFixtures.template(), SELECTED_AT)
        session.completeAnalysis(
            observationWithRollError(
                errorDegrees = INITIAL_ROLL_ERROR_DEGREES,
                observedAt = FIRST_OBSERVED_AT,
            ),
        )

        val firstMatch = session.completeAnalysis(
            matchingObservation(SECOND_OBSERVED_AT),
        )
        val stableMatch = session.completeAnalysis(
            matchingObservation(THIRD_OBSERVED_AT),
        )

        assertEquals(NO_COMPLETION_SEQUENCE, firstMatch.guidanceCompletionSequence)
        assertEquals(
            EXPECTED_COMPLETION_SEQUENCE,
            stableMatch.guidanceCompletionSequence,
        )
        assertEquals(GuidanceReadiness.READY, stableMatch.readiness)
    }

    private fun observationWithRollError(
        errorDegrees: Double,
        observedAt: Long,
    ): RealtimeGuidanceObservation = matchingObservation(observedAt).copy(
        roll = RealtimeObservation.Observed(
            AngleDegrees(LiveTemplateTestFixtures.ROLL_DEGREES - errorDegrees),
        ),
    )

    private fun matchingObservation(observedAt: Long): RealtimeGuidanceObservation =
        RealtimeGuidanceObservation(
            subjectBoundingBox = RealtimeObservation.Observed(
                LiveTemplateTestFixtures.outline().boundingBox,
            ),
            subjectSilhouette = RealtimeObservation.Observed(
                LiveTemplateTestFixtures.silhouette(),
            ),
            pitch = RealtimeObservation.Observed(
                AngleDegrees(LiveTemplateTestFixtures.PITCH_DEGREES),
            ),
            roll = RealtimeObservation.Observed(
                AngleDegrees(LiveTemplateTestFixtures.ROLL_DEGREES),
            ),
            cameraFacing = CameraFacing.REAR,
            cameraAspectRatio = LiveTemplateTestFixtures.SOURCE_ASPECT_RATIO,
            observedAtEpochMillis = observedAt,
        )

    companion object {
        private const val SELECTED_AT = 1_000L
        private const val FIRST_OBSERVED_AT = 2_000L
        private const val SECOND_OBSERVED_AT = 2_100L
        private const val THIRD_OBSERVED_AT = 2_200L
        private const val FOURTH_OBSERVED_AT = 2_300L
        private const val EARLY_RETRY_AT = 2_349L
        private const val INTERVAL_ELAPSED_AT = 2_350L
        private const val RESELECTED_AT = 3_000L
        private const val ROLL_OUTSIDE_TOLERANCE_DEGREES = 10.0
        private const val INITIAL_ROLL_ERROR_DEGREES = 20.0
        private const val FIRST_IMPROVED_ROLL_ERROR_DEGREES = 18.0
        private const val SECOND_IMPROVED_ROLL_ERROR_DEGREES = 16.0
        private const val THIRD_IMPROVED_ROLL_ERROR_DEGREES = 14.0
        private const val NO_IMPROVEMENT_SEQUENCE = 0L
        private const val EXPECTED_IMPROVEMENT_SEQUENCE = 3L
        private const val NO_COMPLETION_SEQUENCE = 0L
        private const val EXPECTED_COMPLETION_SEQUENCE = 1L
    }
}
