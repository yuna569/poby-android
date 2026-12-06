package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.entities.BoundingBox
import com.poseby.poby.core.domain.livetemplate.AngleDegrees
import com.poseby.poby.core.domain.livetemplate.CameraFacing
import com.poseby.poby.core.domain.livetemplate.FaceJawContour
import com.poseby.poby.core.domain.livetemplate.GuidanceAction
import com.poseby.poby.core.domain.livetemplate.GuidanceField
import com.poseby.poby.core.domain.livetemplate.GuidanceFieldExclusionReason
import com.poseby.poby.core.domain.livetemplate.GuidanceFieldStatus
import com.poseby.poby.core.domain.livetemplate.GuidanceParticipation
import com.poseby.poby.core.domain.livetemplate.LiveTemplateTestFixtures
import com.poseby.poby.core.domain.livetemplate.MetadataSource
import com.poseby.poby.core.domain.livetemplate.NormalizedImagePoint
import com.poseby.poby.core.domain.livetemplate.SubjectSilhouette
import com.poseby.poby.core.domain.livetemplate.TemplateMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RealtimeGuidanceEvaluatorTest {
    private val evaluator = RealtimeGuidanceEvaluator()

    @Test
    fun matchingOutlineScaleAndAngles_isReadyCandidate() {
        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(),
            observation = observation(),
        )

        assertTrue(evaluation.allRequiredFieldsMatched)
        assertNull(evaluation.instruction)
        assertEquals(
            setOf(
                GuidanceField.SUBJECT_SCALE,
                GuidanceField.OUTLINE,
                GuidanceField.PITCH,
                GuidanceField.ROLL,
            ),
            evaluation.fieldAssessments.filter {
                it.participation == GuidanceParticipation.READY_REQUIRED
            }.map { it.field }.toSet(),
        )
        assertTrue(evaluation.fieldAssessments.filter {
            it.participation == GuidanceParticipation.READY_REQUIRED
        }.all { it.status == GuidanceFieldStatus.MATCHED })
        val expressions = evaluation.fieldAssessments.filter {
            it.field in FaceExpressionGuidanceEvaluator.fields
        }
        assertEquals(FaceExpressionGuidanceEvaluator.fields, expressions.map { it.field }.toSet())
        assertTrue(expressions.all { it.status == GuidanceFieldStatus.EXCLUDED })
    }

    @Test
    fun subjectSmallerThanTemplate_requestsMoveCloserWithoutUsingDistance() {
        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(),
            observation = observation(
                boundingBox = BoundingBox(
                    left = 0.18f,
                    top = 0.275f,
                    right = 0.82f,
                    bottom = 0.875f,
                ),
            ),
        )

        assertFalse(evaluation.allRequiredFieldsMatched)
        assertEquals(GuidanceField.SUBJECT_SCALE, evaluation.instruction?.field)
        assertEquals(GuidanceAction.MOVE_CLOSER, evaluation.instruction?.action)
        assertTrue(evaluation.fieldAssessments.none {
            it.field == GuidanceField.SUBJECT_DISTANCE
        })
    }

    @Test
    fun subjectLargerThanTemplate_requestsMoveFartherWithoutUsingDistance() {
        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(),
            observation = observation(
                boundingBox = BoundingBox(
                    left = 0f,
                    top = 0f,
                    right = 1f,
                    bottom = 1f,
                ),
            ),
        )

        assertFalse(evaluation.allRequiredFieldsMatched)
        assertEquals(GuidanceField.SUBJECT_SCALE, evaluation.instruction?.field)
        assertEquals(GuidanceAction.MOVE_FARTHER, evaluation.instruction?.action)
        assertTrue(evaluation.fieldAssessments.none {
            it.field == GuidanceField.SUBJECT_DISTANCE
        })
    }

    @Test
    fun subjectWidthChange_doesNotBecomeDistanceGuidanceWhenHeightMatches() {
        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(),
            observation = observation(
                boundingBox = BoundingBox(
                    left = 0.35f,
                    top = LiveTemplateTestFixtures.BBOX_TOP,
                    right = 0.65f,
                    bottom = LiveTemplateTestFixtures.BBOX_BOTTOM,
                ),
            ),
        )

        assertEquals(
            GuidanceFieldStatus.MATCHED,
            evaluation.fieldAssessments.single {
                it.field == GuidanceField.SUBJECT_SCALE
            }.status,
        )
        assertEquals(GuidanceField.OUTLINE, evaluation.instruction?.field)
    }

    @Test
    fun stabilizedHeightInsideNeutralBand_matchesSubjectScale() {
        val targetHeight =
            (
                LiveTemplateTestFixtures.BBOX_BOTTOM -
                    LiveTemplateTestFixtures.BBOX_TOP
                ).toDouble()
        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(),
            observation = observation().copy(
                subjectHeightForScale = targetHeight * HEIGHT_RATIO_INSIDE_NEUTRAL_BAND,
            ),
        )

        assertEquals(
            GuidanceFieldStatus.MATCHED,
            evaluation.fieldAssessments.single {
                it.field == GuidanceField.SUBJECT_SCALE
            }.status,
        )
    }

    @Test
    fun rearCameraWithSubjectLeftOfGuide_requestsMoveCameraLeft() {
        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(),
            observation = observation(
                boundingBox = BoundingBox(
                    left = LEFT_SHIFTED_BOX_LEFT,
                    top = LiveTemplateTestFixtures.BBOX_TOP,
                    right = LEFT_SHIFTED_BOX_RIGHT,
                    bottom = LiveTemplateTestFixtures.BBOX_BOTTOM,
                ),
                cameraFacing = CameraFacing.REAR,
            ),
        )

        assertEquals(GuidanceField.OUTLINE, evaluation.instruction?.field)
        assertEquals(GuidanceAction.MOVE_LEFT, evaluation.instruction?.action)
    }

    @Test
    fun frontCameraWithSubjectLeftOfGuide_requestsMoveCameraRight() {
        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(),
            observation = observation(
                boundingBox = BoundingBox(
                    left = LEFT_SHIFTED_BOX_LEFT,
                    top = LiveTemplateTestFixtures.BBOX_TOP,
                    right = LEFT_SHIFTED_BOX_RIGHT,
                    bottom = LiveTemplateTestFixtures.BBOX_BOTTOM,
                ),
                cameraFacing = CameraFacing.FRONT,
            ),
        )

        assertEquals(GuidanceField.OUTLINE, evaluation.instruction?.field)
        assertEquals(GuidanceAction.MOVE_RIGHT, evaluation.instruction?.action)
    }

    @Test
    fun subjectRightOfGuide_requestsFacingSpecificCameraMovement() {
        val expectedActions = mapOf(
            CameraFacing.REAR to GuidanceAction.MOVE_RIGHT,
            CameraFacing.FRONT to GuidanceAction.MOVE_LEFT,
        )
        expectedActions.forEach { (cameraFacing, expectedAction) ->
            val evaluation = evaluator.evaluate(
                template = LiveTemplateTestFixtures.template(),
                observation = observation(
                    boundingBox = BoundingBox(
                        left = RIGHT_SHIFTED_BOX_LEFT,
                        top = LiveTemplateTestFixtures.BBOX_TOP,
                        right = RIGHT_SHIFTED_BOX_RIGHT,
                        bottom = LiveTemplateTestFixtures.BBOX_BOTTOM,
                    ),
                    cameraFacing = cameraFacing,
                ),
            )

            assertEquals(GuidanceField.OUTLINE, evaluation.instruction?.field)
            assertEquals(expectedAction, evaluation.instruction?.action)
        }
    }

    @Test
    fun subjectAboveGuide_requestsMoveCameraUpForBothFacings() {
        val template = verticallyCenteredTemplate()
        CameraFacing.entries.forEach { cameraFacing ->
            val evaluation = evaluator.evaluate(
                template = template,
                observation = observation(
                    boundingBox = BoundingBox(
                        left = LiveTemplateTestFixtures.BBOX_LEFT,
                        top = ABOVE_SHIFTED_BOX_TOP,
                        right = LiveTemplateTestFixtures.BBOX_RIGHT,
                        bottom = ABOVE_SHIFTED_BOX_BOTTOM,
                    ),
                    cameraFacing = cameraFacing,
                ),
            )

            assertEquals(GuidanceField.OUTLINE, evaluation.instruction?.field)
            assertEquals(GuidanceAction.MOVE_UP, evaluation.instruction?.action)
        }
    }

    @Test
    fun subjectBelowGuide_requestsMoveCameraDownForBothFacings() {
        val template = verticallyCenteredTemplate()
        CameraFacing.entries.forEach { cameraFacing ->
            val evaluation = evaluator.evaluate(
                template = template,
                observation = observation(
                    boundingBox = BoundingBox(
                        left = LiveTemplateTestFixtures.BBOX_LEFT,
                        top = BELOW_SHIFTED_BOX_TOP,
                        right = LiveTemplateTestFixtures.BBOX_RIGHT,
                        bottom = BELOW_SHIFTED_BOX_BOTTOM,
                    ),
                    cameraFacing = cameraFacing,
                ),
            )

            assertEquals(GuidanceField.OUTLINE, evaluation.instruction?.field)
            assertEquals(GuidanceAction.MOVE_DOWN, evaluation.instruction?.action)
        }
    }

    @Test
    fun pitchOutsideDirectionBand_requestsTiltTowardTemplateDirection() {
        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(),
            observation = observation(
                pitch = RealtimeObservation.Observed(AngleDegrees(NEGATIVE_PITCH_DEGREES)),
            ),
        )

        assertFalse(evaluation.allRequiredFieldsMatched)
        assertEquals(GuidanceField.PITCH, evaluation.instruction?.field)
        assertEquals(GuidanceAction.TILT_DOWN, evaluation.instruction?.action)
        assertEquals(
            GuidanceParticipation.READY_REQUIRED,
            evaluation.fieldAssessments.single {
                it.field == GuidanceField.PITCH
            }.participation,
        )
    }

    @Test
    fun statisticalPriorPitchAndRollAreBothExcluded() {
        val base = LiveTemplateTestFixtures.fullMetadata()
        val metadata = base.copy(
            pitch = base.pitch.copy(
                provenance = LiveTemplateTestFixtures.provenance(
                    MetadataSource.STATISTICAL_PRIOR,
                ),
            ),
            roll = base.roll.copy(
                provenance = LiveTemplateTestFixtures.provenance(
                    MetadataSource.STATISTICAL_PRIOR,
                ),
            ),
        )

        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(metadata),
            observation = observation(),
        )

        assertTrue(evaluation.allRequiredFieldsMatched)
        val pitch = evaluation.fieldAssessments.single {
            it.field == GuidanceField.PITCH
        }
        assertEquals(GuidanceFieldStatus.EXCLUDED, pitch.status)
        assertEquals(
            GuidanceFieldExclusionReason.TEMPLATE_ESTIMATE_EXCLUDED,
            pitch.exclusionReason,
        )
        val roll = evaluation.fieldAssessments.single {
            it.field == GuidanceField.ROLL
        }
        assertEquals(GuidanceFieldStatus.EXCLUDED, roll.status)
    }

    @Test
    fun statisticalPriorRollIsExcludedWithoutInventingGuidance() {
        val base = LiveTemplateTestFixtures.fullMetadata()
        val metadata = base.copy(
            roll = base.roll.copy(
                provenance = LiveTemplateTestFixtures.provenance(
                    MetadataSource.STATISTICAL_PRIOR,
                ),
            ),
        )

        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(metadata),
            observation = observation(
                roll = RealtimeObservation.Observed(
                    AngleDegrees(ROLL_OUTSIDE_TOLERANCE_DEGREES),
                ),
            ),
        )

        assertTrue(evaluation.allRequiredFieldsMatched)
        assertNull(evaluation.instruction)
        assertEquals(GuidanceFieldStatus.EXCLUDED,
            evaluation.fieldAssessments.single { it.field == GuidanceField.ROLL }.status)
    }

    @Test
    fun sameBoundingBoxWithDifferentSilhouette_doesNotMatchOutline() {
        val box = LiveTemplateTestFixtures.outline().boundingBox
        val differentSilhouette = SubjectSilhouette.create(
            widthCells = SILHOUETTE_TEST_GRID_SIZE,
            heightCells = SILHOUETTE_TEST_GRID_SIZE,
        ) { x, y ->
            val normalizedX = (x + CELL_CENTER_OFFSET) / SILHOUETTE_TEST_GRID_SIZE
            val normalizedY = (y + CELL_CENTER_OFFSET) / SILHOUETTE_TEST_GRID_SIZE
            val isInsideBox =
                normalizedX >= box.left &&
                    normalizedX <= box.right &&
                    normalizedY >= box.top &&
                    normalizedY <= box.bottom
            isInsideBox && (x + y) % CHECKER_DIVISOR == 0
        }

        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(),
            observation = observation(
                boundingBox = box,
                silhouette = RealtimeObservation.Observed(differentSilhouette),
            ),
        )

        assertFalse(evaluation.allRequiredFieldsMatched)
        assertEquals(GuidanceField.OUTLINE, evaluation.instruction?.field)
        assertEquals(
            GuidanceFieldStatus.MISMATCHED,
            evaluation.fieldAssessments.single {
                it.field == GuidanceField.OUTLINE
            }.status,
        )
    }

    @Test
    fun rollComparison_wrapsFullTurnAndIncludesToleranceBoundary() {
        val base = LiveTemplateTestFixtures.fullMetadata()
        val metadata = base.copy(
            roll = base.roll.copy(value = AngleDegrees(ALMOST_FULL_TURN_DEGREES)),
        )

        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(metadata),
            observation = observation(
                roll = RealtimeObservation.Observed(
                    AngleDegrees(NEGATIVE_TWO_DEGREES),
                ),
            ),
        )

        assertEquals(
            GuidanceFieldStatus.MATCHED,
            evaluation.fieldAssessments.single {
                it.field == GuidanceField.ROLL
            }.status,
        )
    }

    @Test
    fun outlineOnlyTemplate_comparesOutlineAndScaleWithoutAngles() {
        val metadata = TemplateMetadata.OutlineOnly(
            outline = LiveTemplateTestFixtures.outline(),
            personCount = MULTIPLE_PERSON_COUNT,
            reason = com.poseby.poby.core.domain.livetemplate.OutlineOnlyReason.MULTIPLE_PEOPLE,
        )

        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(metadata),
            observation = observation(),
        )

        assertTrue(evaluation.allRequiredFieldsMatched)
        listOf(GuidanceField.PITCH, GuidanceField.ROLL).forEach { field ->
            assertEquals(
                GuidanceFieldExclusionReason.OUTLINE_ONLY,
                evaluation.fieldAssessments.single { it.field == field }.exclusionReason,
            )
        }
    }

    @Test
    fun missingSubject_blocksReadyAndRequestsOutlineAlignment() {
        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(),
            observation = observation(
                subject = RealtimeObservation.NotObserved,
            ),
        )

        assertFalse(evaluation.allRequiredFieldsMatched)
        assertEquals(GuidanceAction.ALIGN_OUTLINE, evaluation.instruction?.action)
    }

    @Test
    fun templateWithFaceJaw_requiresMatchingLiveJawForReady() {
        val jaw = faceJaw(CHIN_Y)
        val metadata = LiveTemplateTestFixtures.fullMetadata().let { base ->
            base.copy(outline = base.outline.copy(faceJaw = jaw))
        }

        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(metadata),
            observation = observation(
                faceJaw = RealtimeObservation.Observed(jaw),
            ),
        )

        assertTrue(evaluation.allRequiredFieldsMatched)
        assertEquals(
            GuidanceFieldStatus.MATCHED,
            evaluation.fieldAssessments.single {
                it.field == GuidanceField.FACE_ALIGNMENT
            }.status,
        )
    }

    @Test
    fun mismatchingLiveJaw_blocksReadyAndRequestsFaceAlignment() {
        val metadata = LiveTemplateTestFixtures.fullMetadata().let { base ->
            base.copy(outline = base.outline.copy(faceJaw = faceJaw(CHIN_Y)))
        }

        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(metadata),
            observation = observation(
                faceJaw = RealtimeObservation.Observed(faceJaw(SHIFTED_CHIN_Y)),
            ),
        )

        assertFalse(evaluation.allRequiredFieldsMatched)
        assertEquals(GuidanceField.FACE_ALIGNMENT, evaluation.instruction?.field)
        assertEquals(GuidanceAction.ALIGN_FACE, evaluation.instruction?.action)
    }

    @Test
    fun missingLiveJaw_keepsFaceAlignmentPendingAndBlocksReady() {
        val metadata = LiveTemplateTestFixtures.fullMetadata().let { base ->
            base.copy(outline = base.outline.copy(faceJaw = faceJaw(CHIN_Y)))
        }

        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(metadata),
            observation = observation(),
        )

        assertFalse(evaluation.allRequiredFieldsMatched)
        assertEquals(
            GuidanceFieldStatus.PENDING,
            evaluation.fieldAssessments.single {
                it.field == GuidanceField.FACE_ALIGNMENT
            }.status,
        )
    }

    @Test
    fun faceAlignmentInstruction_hasLowerPriorityThanRollInstruction() {
        val metadata = LiveTemplateTestFixtures.fullMetadata().let { base ->
            base.copy(outline = base.outline.copy(faceJaw = faceJaw(CHIN_Y)))
        }

        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(metadata),
            observation = observation(
                roll = RealtimeObservation.Observed(
                    AngleDegrees(ROLL_OUTSIDE_TOLERANCE_DEGREES),
                ),
                faceJaw = RealtimeObservation.Observed(faceJaw(SHIFTED_CHIN_Y)),
            ),
        )

        assertEquals(GuidanceField.ROLL, evaluation.instruction?.field)
        assertEquals(GuidanceAction.ROTATE_COUNTER_CLOCKWISE, evaluation.instruction?.action)
        assertEquals(
            GuidanceFieldStatus.MISMATCHED,
            evaluation.fieldAssessments.single { it.field == GuidanceField.FACE_ALIGNMENT }.status,
        )
    }

    @Test
    fun faceYawOutsideTolerance_requestsTurnTowardTemplateDirection() {
        val metadata = LiveTemplateTestFixtures.fullMetadata().let { base ->
            base.copy(
                outline = base.outline.copy(
                    faceYaw = AngleDegrees(TEMPLATE_FACE_YAW_DEGREES),
                ),
            )
        }

        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(metadata),
            observation = observation(
                faceYaw = RealtimeObservation.Observed(AngleDegrees(NEUTRAL_FACE_YAW_DEGREES)),
            ),
        )

        assertFalse(evaluation.allRequiredFieldsMatched)
        assertEquals(GuidanceField.FACE_YAW, evaluation.instruction?.field)
        assertEquals(GuidanceAction.TURN_FACE_RIGHT, evaluation.instruction?.action)
    }

    @Test
    fun faceYawInsideLenientTolerance_matches() {
        val metadata = LiveTemplateTestFixtures.fullMetadata().let { base ->
            base.copy(
                outline = base.outline.copy(
                    faceYaw = AngleDegrees(TEMPLATE_FACE_YAW_DEGREES),
                ),
            )
        }

        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(metadata),
            observation = observation(
                faceYaw = RealtimeObservation.Observed(
                    AngleDegrees(FACE_YAW_INSIDE_TOLERANCE_DEGREES),
                ),
            ),
        )

        assertTrue(evaluation.allRequiredFieldsMatched)
        assertEquals(
            GuidanceFieldStatus.MATCHED,
            evaluation.fieldAssessments.single {
                it.field == GuidanceField.FACE_YAW
            }.status,
        )
    }

    @Test
    fun jawInstruction_precedesFaceYawInstruction() {
        val metadata = LiveTemplateTestFixtures.fullMetadata().let { base ->
            base.copy(
                outline = base.outline.copy(
                    faceYaw = AngleDegrees(TEMPLATE_FACE_YAW_DEGREES),
                    faceJaw = faceJaw(CHIN_Y),
                ),
            )
        }

        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(metadata),
            observation = observation(
                faceYaw = RealtimeObservation.Observed(AngleDegrees(NEUTRAL_FACE_YAW_DEGREES)),
                faceJaw = RealtimeObservation.Observed(faceJaw(SHIFTED_CHIN_Y)),
            ),
        )

        assertEquals(GuidanceField.FACE_ALIGNMENT, evaluation.instruction?.field)
        assertEquals(
            listOf(GuidanceField.FACE_ALIGNMENT, GuidanceField.FACE_YAW),
            evaluation.fieldAssessments.filter {
                it.field == GuidanceField.FACE_ALIGNMENT || it.field == GuidanceField.FACE_YAW
            }.map { it.field },
        )
    }

    @Test
    fun missingLiveFaceYaw_blocksReadyWithoutGuessingDirection() {
        val metadata = LiveTemplateTestFixtures.fullMetadata().let { base ->
            base.copy(
                outline = base.outline.copy(
                    faceYaw = AngleDegrees(TEMPLATE_FACE_YAW_DEGREES),
                ),
            )
        }

        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(metadata),
            observation = observation(),
        )

        assertFalse(evaluation.allRequiredFieldsMatched)
        assertNull(evaluation.instruction)
        assertEquals(
            GuidanceFieldStatus.PENDING,
            evaluation.fieldAssessments.single {
                it.field == GuidanceField.FACE_YAW
            }.status,
        )
    }

    @Test
    fun observedYawMismatch_isGuidedWhenTurnedFaceHidesLiveJaw() {
        val metadata = LiveTemplateTestFixtures.fullMetadata().let { base ->
            base.copy(
                outline = base.outline.copy(
                    faceYaw = AngleDegrees(TEMPLATE_FACE_YAW_DEGREES),
                    faceJaw = faceJaw(CHIN_Y),
                ),
            )
        }

        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(metadata),
            observation = observation(
                faceJaw = RealtimeObservation.NotObserved,
                faceYaw = RealtimeObservation.Observed(AngleDegrees(NEUTRAL_FACE_YAW_DEGREES)),
            ),
        )

        assertEquals(GuidanceField.FACE_YAW, evaluation.instruction?.field)
        assertEquals(GuidanceAction.TURN_FACE_RIGHT, evaluation.instruction?.action)
        assertEquals(
            GuidanceFieldStatus.PENDING,
            evaluation.fieldAssessments.single {
                it.field == GuidanceField.FACE_ALIGNMENT
            }.status,
        )
    }

    @Test
    fun matchingYawWithMissingLiveJaw_returnsToJawAlignmentGuidance() {
        val metadata = LiveTemplateTestFixtures.fullMetadata().let { base ->
            base.copy(
                outline = base.outline.copy(
                    faceYaw = AngleDegrees(TEMPLATE_FACE_YAW_DEGREES),
                    faceJaw = faceJaw(CHIN_Y),
                ),
            )
        }

        val evaluation = evaluator.evaluate(
            template = LiveTemplateTestFixtures.template(metadata),
            observation = observation(
                faceJaw = RealtimeObservation.NotObserved,
                faceYaw = RealtimeObservation.Observed(
                    AngleDegrees(FACE_YAW_INSIDE_TOLERANCE_DEGREES),
                ),
            ),
        )

        assertEquals(GuidanceField.FACE_ALIGNMENT, evaluation.instruction?.field)
        assertEquals(GuidanceAction.ALIGN_FACE, evaluation.instruction?.action)
    }

    private fun observation(
        boundingBox: BoundingBox = LiveTemplateTestFixtures.outline().boundingBox,
        subject: RealtimeObservation<BoundingBox> =
            RealtimeObservation.Observed(boundingBox),
        pitch: RealtimeObservation<AngleDegrees> = RealtimeObservation.Observed(
            AngleDegrees(LiveTemplateTestFixtures.PITCH_DEGREES),
        ),
        roll: RealtimeObservation<AngleDegrees> = RealtimeObservation.Observed(
            AngleDegrees(LiveTemplateTestFixtures.ROLL_DEGREES),
        ),
        silhouette: RealtimeObservation<SubjectSilhouette> =
            RealtimeObservation.Observed(LiveTemplateTestFixtures.silhouette(boundingBox)),
        faceJaw: RealtimeObservation<FaceJawContour> = RealtimeObservation.NotObserved,
        faceYaw: RealtimeObservation<AngleDegrees> = RealtimeObservation.NotObserved,
        cameraFacing: CameraFacing = CameraFacing.REAR,
    ): RealtimeGuidanceObservation = RealtimeGuidanceObservation(
        subjectBoundingBox = subject,
        subjectSilhouette = silhouette,
        pitch = pitch,
        roll = roll,
        cameraFacing = cameraFacing,
        cameraAspectRatio = LiveTemplateTestFixtures.SOURCE_ASPECT_RATIO,
        observedAtEpochMillis = OBSERVED_AT_EPOCH_MILLIS,
        faceJaw = faceJaw,
        faceYaw = faceYaw,
    )

    private fun faceJaw(chinY: Double): FaceJawContour = FaceJawContour(
        listOf(
            NormalizedImagePoint(FACE_LEFT_X, FACE_EDGE_Y),
            NormalizedImagePoint(FACE_CENTER_X, chinY),
            NormalizedImagePoint(FACE_RIGHT_X, FACE_EDGE_Y),
        ),
    )

    private fun verticallyCenteredTemplate() = LiveTemplateTestFixtures.fullMetadata()
        .copy(
            outline = LiveTemplateTestFixtures.outline(
                BoundingBox(
                    left = LiveTemplateTestFixtures.BBOX_LEFT,
                    top = VERTICAL_TARGET_BOX_TOP,
                    right = LiveTemplateTestFixtures.BBOX_RIGHT,
                    bottom = VERTICAL_TARGET_BOX_BOTTOM,
                ),
            ),
        )
        .let(LiveTemplateTestFixtures::template)

    companion object {
        private const val OBSERVED_AT_EPOCH_MILLIS = 2_000L
        private const val NEGATIVE_PITCH_DEGREES = -20.0
        private const val ALMOST_FULL_TURN_DEGREES = 350.0
        private const val NEGATIVE_TWO_DEGREES = -2.0
        private const val ROLL_OUTSIDE_TOLERANCE_DEGREES = 10.0
        private const val MULTIPLE_PERSON_COUNT = 2
        private const val SILHOUETTE_TEST_GRID_SIZE = 20
        private const val CELL_CENTER_OFFSET = 0.5
        private const val CHECKER_DIVISOR = 2
        private const val HEIGHT_RATIO_INSIDE_NEUTRAL_BAND = 0.86
        private const val LEFT_SHIFTED_BOX_LEFT = 0f
        private const val LEFT_SHIFTED_BOX_RIGHT = 0.55f
        private const val RIGHT_SHIFTED_BOX_LEFT = 0.45f
        private const val RIGHT_SHIFTED_BOX_RIGHT = 1f
        private const val VERTICAL_TARGET_BOX_TOP = 0.25f
        private const val VERTICAL_TARGET_BOX_BOTTOM = 0.75f
        private const val ABOVE_SHIFTED_BOX_TOP = 0f
        private const val ABOVE_SHIFTED_BOX_BOTTOM = 0.5f
        private const val BELOW_SHIFTED_BOX_TOP = 0.5f
        private const val BELOW_SHIFTED_BOX_BOTTOM = 1f
        private const val FACE_LEFT_X = 0.35
        private const val FACE_CENTER_X = 0.5
        private const val FACE_RIGHT_X = 0.65
        private const val FACE_EDGE_Y = 0.3
        private const val CHIN_Y = 0.4
        private const val SHIFTED_CHIN_Y = 0.65
        private const val TEMPLATE_FACE_YAW_DEGREES = 20.0
        private const val NEUTRAL_FACE_YAW_DEGREES = 0.0
        private const val FACE_YAW_INSIDE_TOLERANCE_DEGREES = 13.0
    }
}
