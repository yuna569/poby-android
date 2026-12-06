package com.poseby.poby.core.domain.livetemplate

import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidanceSnapshotTest {
    @Test
    fun readySnapshot_hasNoInstructionAndReportsReady() {
        val snapshot = GuidanceSnapshot(
            templateId = TemplateId(LiveTemplateTestFixtures.TEMPLATE_ID),
            guidanceMode = TemplateGuidanceMode.FULL_GUIDANCE,
            readiness = GuidanceReadiness.READY,
            instruction = null,
            fieldAssessments = listOf(matchedAssessment(GuidanceField.OUTLINE)),
            observedAtEpochMillis = LiveTemplateTestFixtures.CREATED_AT_EPOCH_MILLIS,
        )

        assertTrue(snapshot.isReady)
        assertTrue(snapshot.isCaptureReady)
    }

    @Test
    fun notReadySnapshot_exposesOnlyOneSemanticInstruction() {
        val snapshot = GuidanceSnapshot(
            templateId = TemplateId(LiveTemplateTestFixtures.TEMPLATE_ID),
            guidanceMode = TemplateGuidanceMode.FULL_GUIDANCE,
            readiness = GuidanceReadiness.NOT_READY,
            instruction = GuidanceInstruction(
                field = GuidanceField.PITCH,
                action = GuidanceAction.TILT_UP,
            ),
            fieldAssessments = listOf(
                GuidanceFieldAssessment(
                    field = GuidanceField.PITCH,
                    participation = GuidanceParticipation.READY_REQUIRED,
                    status = GuidanceFieldStatus.MISMATCHED,
                    matchScore = Confidence.of(MISMATCH_SCORE),
                ),
            ),
            observedAtEpochMillis = LiveTemplateTestFixtures.CREATED_AT_EPOCH_MILLIS,
        )

        assertFalse(snapshot.isReady)
    }

    @Test
    fun readySnapshot_rejectsInstruction() {
        assertThrows(IllegalArgumentException::class.java) {
            GuidanceSnapshot(
                templateId = TemplateId(LiveTemplateTestFixtures.TEMPLATE_ID),
                guidanceMode = TemplateGuidanceMode.FULL_GUIDANCE,
                readiness = GuidanceReadiness.READY,
                instruction = GuidanceInstruction(
                    field = GuidanceField.OUTLINE,
                    action = GuidanceAction.ALIGN_OUTLINE,
                ),
                fieldAssessments = emptyList(),
                observedAtEpochMillis = LiveTemplateTestFixtures.CREATED_AT_EPOCH_MILLIS,
            )
        }
    }

    @Test
    fun readySnapshot_allowsMismatchedGuidanceOnlyInstruction() {
        val snapshot = GuidanceSnapshot(
            templateId = TemplateId(LiveTemplateTestFixtures.TEMPLATE_ID),
            guidanceMode = TemplateGuidanceMode.FULL_GUIDANCE,
            readiness = GuidanceReadiness.READY,
            instruction = GuidanceInstruction(
                field = GuidanceField.ROLL,
                action = GuidanceAction.ROTATE_CLOCKWISE,
            ),
            fieldAssessments = listOf(
                GuidanceFieldAssessment(
                    field = GuidanceField.ROLL,
                    participation = GuidanceParticipation.GUIDANCE_ONLY,
                    status = GuidanceFieldStatus.MISMATCHED,
                    matchScore = Confidence.of(MISMATCH_SCORE),
                ),
            ),
            observedAtEpochMillis = LiveTemplateTestFixtures.CREATED_AT_EPOCH_MILLIS,
        )

        assertTrue(snapshot.isReady)
        assertTrue(snapshot.isCaptureReady)
    }

    @Test
    fun snapshot_rejectsMissingTemplateOrDuplicateFieldAssessments() {
        assertThrows(IllegalArgumentException::class.java) {
            GuidanceSnapshot(
                templateId = null,
                guidanceMode = null,
                readiness = GuidanceReadiness.NOT_READY,
                instruction = null,
                fieldAssessments = emptyList(),
                observedAtEpochMillis = LiveTemplateTestFixtures.CREATED_AT_EPOCH_MILLIS,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            GuidanceSnapshot(
                templateId = TemplateId(LiveTemplateTestFixtures.TEMPLATE_ID),
                guidanceMode = TemplateGuidanceMode.FULL_GUIDANCE,
                readiness = GuidanceReadiness.NOT_READY,
                instruction = null,
                fieldAssessments = listOf(
                    matchedAssessment(GuidanceField.OUTLINE),
                    matchedAssessment(GuidanceField.OUTLINE),
                ),
                observedAtEpochMillis = LiveTemplateTestFixtures.CREATED_AT_EPOCH_MILLIS,
            )
        }
    }

    @Test
    fun outlineOnlySnapshot_canBecomeReady() {
        val snapshot = GuidanceSnapshot(
            templateId = TemplateId(LiveTemplateTestFixtures.TEMPLATE_ID),
            guidanceMode = TemplateGuidanceMode.OUTLINE_ONLY,
            readiness = GuidanceReadiness.READY,
            instruction = null,
            fieldAssessments = listOf(matchedAssessment(GuidanceField.OUTLINE)),
            observedAtEpochMillis = LiveTemplateTestFixtures.CREATED_AT_EPOCH_MILLIS,
        )

        assertTrue(snapshot.isReady)
    }

    @Test
    fun assessment_requiresEvidenceForComparedAndExcludedStates() {
        assertThrows(IllegalArgumentException::class.java) {
            GuidanceFieldAssessment(
                field = GuidanceField.PITCH,
                participation = GuidanceParticipation.READY_REQUIRED,
                status = GuidanceFieldStatus.MATCHED,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            GuidanceFieldAssessment(
                field = GuidanceField.PITCH,
                participation = GuidanceParticipation.READY_REQUIRED,
                status = GuidanceFieldStatus.EXCLUDED,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            GuidanceFieldAssessment(
                field = GuidanceField.PITCH,
                participation = GuidanceParticipation.READY_REQUIRED,
                status = GuidanceFieldStatus.PENDING,
                matchScore = Confidence.of(MISMATCH_SCORE),
            )
        }
    }

    @Test
    fun storedOnlyFields_cannotParticipateInMatching() {
        listOf(
            GuidanceField.HORIZONTAL_FIELD_OF_VIEW,
            GuidanceField.VERTICAL_FIELD_OF_VIEW,
            GuidanceField.SUBJECT_DISTANCE,
            GuidanceField.LENS_CLASS,
        ).forEach { field ->
            assertThrows(IllegalArgumentException::class.java) {
                GuidanceFieldAssessment(
                    field = field,
                    participation = GuidanceParticipation.READY_REQUIRED,
                    status = GuidanceFieldStatus.PENDING,
                )
            }
            assertThrows(IllegalArgumentException::class.java) {
                GuidanceFieldAssessment(
                    field = field,
                    participation = GuidanceParticipation.STORED_ONLY,
                    status = GuidanceFieldStatus.MATCHED,
                    matchScore = Confidence.of(MATCH_SCORE),
                )
            }
        }
    }

    @Test
    fun distanceMovementInstruction_usesObservedSubjectScale() {
        GuidanceInstruction(
            field = GuidanceField.SUBJECT_SCALE,
            action = GuidanceAction.MOVE_CLOSER,
        )
        GuidanceInstruction(
            field = GuidanceField.SUBJECT_SCALE,
            action = GuidanceAction.MOVE_FARTHER,
        )

        assertThrows(IllegalArgumentException::class.java) {
            GuidanceInstruction(
                field = GuidanceField.SUBJECT_DISTANCE,
                action = GuidanceAction.MOVE_CLOSER,
            )
        }
    }

    private fun matchedAssessment(field: GuidanceField): GuidanceFieldAssessment =
        GuidanceFieldAssessment(
            field = field,
            participation = GuidanceParticipation.READY_REQUIRED,
            status = GuidanceFieldStatus.MATCHED,
            matchScore = Confidence.of(MATCH_SCORE),
        )

    companion object {
        private const val MATCH_SCORE = 0.95
        private const val MISMATCH_SCORE = 0.4
    }
}
