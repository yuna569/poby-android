package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.*
import org.junit.Assert.*
import org.junit.Test

class FaceExpressionGuidanceTest {
    private val base = LiveTemplateTestFixtures.fullMetadata()
    private val neutral = FaceExpression(1, 0.95, 0.95, 0.1, 0.02)
    private val wink = neutral.copy(leftEyeOpen = 0.1)
    private val closed = neutral.copy(leftEyeOpen = 0.1, rightEyeOpen = 0.1)
    private val smile = neutral.copy(smile = 0.9)
    private val mouth = neutral.copy(mouthOpenRatio = 0.3)

    @Test fun conspicuousExpressionsBecomeSeparateOptionalTargets() {
        listOf(
            wink to GuidanceAction.WINK,
            closed to GuidanceAction.CLOSE_EYES,
            smile to GuidanceAction.SMILE,
            mouth to GuidanceAction.OPEN_MOUTH,
        ).forEach { (target, action) ->
            val result = evaluate(target, neutral)
            assertEquals(action, result.instruction?.action)
            assertTrue(result.allRequiredFieldsMatched)
            assertTrue(expressions(result).all { it.participation == GuidanceParticipation.GUIDANCE_ONLY })
        }
    }

    @Test fun combinationKeepsEachTargetAndUsesEyeThenSmileThenMouthOrder() {
        val target = wink.copy(smile = 0.9, mouthOpenRatio = 0.3)
        assertEquals(GuidanceAction.WINK, evaluate(target, neutral).instruction?.action)
        assertEquals(GuidanceAction.SMILE, evaluate(target, wink).instruction?.action)
        assertEquals(GuidanceAction.OPEN_MOUTH, evaluate(target, wink.copy(smile = 0.7)).instruction?.action)
        val result = evaluate(target, wink.copy(smile = 0.7, mouthOpenRatio = 0.2))
        assertTrue(expressions(result).all { it.status == GuidanceFieldStatus.MATCHED })
        assertNull(result.instruction)
    }

    @Test fun neutralOrAmbiguousGuideAddsNoExpressionTarget() {
        listOf(neutral, neutral.copy(leftEyeOpen = 0.5), neutral.copy(smile = 0.799, mouthOpenRatio = 0.249)).forEach { target ->
            val result = evaluate(target, null)
            assertTrue(expressions(result).all { it.status == GuidanceFieldStatus.EXCLUDED })
            assertNull(result.instruction)
        }
    }

    @Test fun guideAndLiveThresholdsAreInclusiveAndDeliberatelyDifferent() {
        val target = FaceExpression(1, 0.2, 0.8, 0.8, 0.25)
        val actual = FaceExpression(1, 0.3, 0.65, 0.65, 0.18)
        assertTrue(expressions(evaluate(target, actual)).all { it.status == GuidanceFieldStatus.MATCHED })
        val misses = actual.copy(leftEyeOpen = 0.301, smile = 0.649, mouthOpenRatio = 0.179)
        assertTrue(expressions(evaluate(target, misses)).all { it.status == GuidanceFieldStatus.MISMATCHED })
    }

    @Test fun winkAcceptsEitherEyeButNotBothClosed() {
        assertEquals(GuidanceFieldStatus.MATCHED, eyes(evaluate(wink, neutral.copy(rightEyeOpen = 0.1))).status)
        assertEquals(GuidanceFieldStatus.MISMATCHED, eyes(evaluate(wink, closed)).status)
        assertEquals(GuidanceFieldStatus.MISMATCHED, eyes(evaluate(closed, wink)).status)
    }

    @Test fun missingCurrentEvidenceIsPendingAndStillDoesNotBlockReadiness() {
        listOf(null, FaceExpression(0), FaceExpression(1), wink.copy(version = "old")).forEach { actual ->
            val result = evaluate(wink, actual)
            assertEquals(GuidanceFieldStatus.PENDING, eyes(result).status)
            assertTrue(result.allRequiredFieldsMatched)
            assertEquals(GuidanceAction.WINK, result.instruction?.action)
        }
    }

    @Test fun staleFutureOrMissingCaptureTimeCannotReuseSuccess() {
        listOf(0L, 2_001L, null).forEach { capture ->
            val result = RealtimeGuidanceEvaluator().evaluate(template(wink), observation(wink, 2_000L).copy(faceCapturedAtEpochMillis = capture))
            assertEquals(GuidanceFieldStatus.PENDING, eyes(result).status)
            assertEquals(GuidanceAction.WINK, result.instruction?.action)
        }
    }

    @Test fun multiFaceOrMultiPersonExcludesExpressionButKeepsComposition() {
        listOf(FaceExpression(2) to wink, wink to FaceExpression(2)).forEach { (target, actual) ->
            val result = evaluate(target, actual)
            assertTrue(expressions(result).all { it.status == GuidanceFieldStatus.EXCLUDED })
            assertTrue(result.fieldAssessments.any { it.field == GuidanceField.OUTLINE })
        }
        val multi = TemplateMetadata.OutlineOnly(base.outline.copy(faceExpression = wink), 2, OutlineOnlyReason.MULTIPLE_PEOPLE)
        val result = RealtimeGuidanceEvaluator().evaluate(LiveTemplateTestFixtures.template(multi), observation(wink))
        assertTrue(expressions(result).all { it.status == GuidanceFieldStatus.EXCLUDED })
    }

    @Test fun missingOrOldGuideEvidenceIsExcluded() {
        listOf(null, wink.copy(version = "old"), FaceExpression(0)).forEach { target ->
            assertTrue(expressions(evaluate(target, wink)).all { it.status == GuidanceFieldStatus.EXCLUDED })
        }
    }

    @Test fun requiredGuidanceHasPriorityOverExpression() {
        val result = RealtimeGuidanceEvaluator().evaluate(template(smile), observation(neutral).copy(roll = RealtimeObservation.Observed(AngleDegrees(30.0))))
        assertEquals(GuidanceField.ROLL, result.instruction?.field)
        assertFalse(result.allRequiredFieldsMatched)
        assertEquals(GuidanceFieldStatus.MISMATCHED, expressions(result).single { it.field == GuidanceField.EXPRESSION_SMILE }.status)
    }

    @Test fun optionalExpressionCanStayVisibleWhileMintIsReady() {
        val session = session(wink)
        session.completeAnalysis(observation(neutral))
        val result = session.completeAnalysis(observation(neutral, 2_000L))
        assertTrue(result.isCaptureReady)
        assertEquals(GuidanceAction.WINK, result.instruction?.action)
    }

    @Test fun legacyPitchCannotHideExpressionGuidance() {
        val estimatedPitch = base.pitch.copy(
            provenance = base.pitch.provenance.copy(
                primarySource = MetadataSource.CAMERA_CALIBRATION_MODEL,
                analysisVersion = AnalysisVersion("legacy-model"),
            ),
            pitchEvidence = null,
        )
        val guide = LiveTemplateTestFixtures.template(base.copy(
            outline = base.outline.copy(faceExpression = smile),
            pitch = estimatedPitch,
        ))
        val result = RealtimeGuidanceEvaluator().evaluate(guide, observation(neutral).copy(pitch = RealtimeObservation.Observed(AngleDegrees(30.0))))
        assertTrue(result.allRequiredFieldsMatched)
        assertEquals(GuidanceField.EXPRESSION_SMILE, result.instruction?.field)
    }

    @Test fun analyzerFailureAndLongGapsCannotContinueExpressionHold() {
        val session = session(wink)
        session.completeAnalysis(observation(wink))
        val unavailable = session.completeAnalysis(observation(wink, 1_300L).copy(subjectBoundingBox = RealtimeObservation.Unavailable))
        assertFalse(unavailable.isCaptureReady)
        assertNull(unavailable.instruction)
        assertEquals(GuidanceFieldStatus.MISMATCHED, eyes(session.completeAnalysis(observation(wink, 1_600L))).status)
        assertEquals(GuidanceFieldStatus.MISMATCHED, eyes(session.completeAnalysis(observation(wink, 5_000L))).status)
    }

    @Test fun singleBlinkOrDuplicateFrameNeverResolvesAdvice() {
        val session = session(wink)
        session.completeAnalysis(observation(neutral))
        assertEquals(GuidanceFieldStatus.MISMATCHED, eyes(session.completeAnalysis(observation(wink, 1_100L))).status)
        val cached = session.completeAnalysis(observation(wink, 1_600L).copy(faceCapturedAtEpochMillis = 1_100L))
        assertEquals(GuidanceFieldStatus.MISMATCHED, eyes(cached).status)
        assertEquals(GuidanceAction.WINK, cached.instruction?.action)
        assertEquals(GuidanceFieldStatus.MISMATCHED, eyes(session.completeAnalysis(observation(neutral, 1_700L))).status)
        assertEquals(0L, cached.guidanceCompletionSequence)
    }

    @Test fun matchingRequiresDistinctFramesAndMinimumDuration() {
        val session = session(wink)
        session.completeAnalysis(observation(neutral))
        assertEquals(GuidanceFieldStatus.MISMATCHED, eyes(session.completeAnalysis(observation(wink, 1_100L))).status)
        assertEquals(GuidanceFieldStatus.MISMATCHED, eyes(session.completeAnalysis(observation(wink, 1_399L))).status)
        val result = session.completeAnalysis(observation(wink, 1_400L))
        assertEquals(GuidanceFieldStatus.MATCHED, eyes(result).status)
        assertTrue(result.isCaptureReady)
    }

    @Test fun unavailableFrameResetsSuccessHistoryButKeepsKnownTargetAdvice() {
        val session = session(wink)
        session.completeAnalysis(observation(wink))
        assertEquals(GuidanceFieldStatus.MATCHED, eyes(session.completeAnalysis(observation(wink, 1_300L))).status)
        val missing = session.completeAnalysis(observation(null, 1_400L))
        assertEquals(GuidanceFieldStatus.PENDING, eyes(missing).status)
        assertEquals(GuidanceAction.WINK, missing.instruction?.action)
        assertEquals(GuidanceFieldStatus.MISMATCHED, eyes(session.completeAnalysis(observation(wink, 1_700L))).status)
    }

    @Test fun guideCameraAndOrientationChangesResetSuccessHistory() {
        val session = session(wink)
        session.completeAnalysis(observation(wink))
        assertEquals(GuidanceFieldStatus.MATCHED, eyes(session.completeAnalysis(observation(wink, 1_300L))).status)
        val switched = observation(wink, 1_600L).copy(cameraFacing = CameraFacing.FRONT)
        assertEquals(GuidanceFieldStatus.MISMATCHED, eyes(session.completeAnalysis(switched)).status)
        assertEquals(GuidanceFieldStatus.MATCHED, eyes(session.completeAnalysis(switched.copy(observedAtEpochMillis = 1_900L, faceCapturedAtEpochMillis = 1_900L))).status)
        assertEquals(GuidanceFieldStatus.MISMATCHED, eyes(session.completeAnalysis(observation(wink, 2_200L).copy(cameraFacing = CameraFacing.FRONT, deviceOrientation = PhysicalDeviceOrientation.LANDSCAPE_LEFT))).status)
        session.selectTemplate(template(wink), 2_300L)
        assertEquals(GuidanceFieldStatus.MISMATCHED, eyes(session.completeAnalysis(observation(wink, 2_600L))).status)
    }

    @Test fun pendingExpressionShowsTargetBeforeReadyTextWithoutBlockingMint() {
        val session = session(wink)
        session.completeAnalysis(observation(null))
        val pending = session.completeAnalysis(observation(null, 1_400L))
        assertTrue(pending.isCaptureReady)
        assertEquals(GuidanceFieldStatus.PENDING, eyes(pending).status)
        assertEquals(GuidanceAction.WINK, pending.instruction?.action)
        assertEquals(0L, pending.guidanceCompletionSequence)
        session.completeAnalysis(observation(wink, 1_800L))
        val firstMatch = session.completeAnalysis(observation(wink, 2_200L))
        assertEquals(GuidanceAction.WINK, firstMatch.instruction?.action)
        val ready = session.completeAnalysis(observation(wink, 2_600L))
        assertTrue(ready.isCaptureReady)
        assertNull(ready.instruction)
        assertEquals(1L, ready.guidanceCompletionSequence)
    }

    @Test fun readyTextNeverAppearsBetweenWinkAndSmileAdvice() {
        val session = session(wink.copy(smile = 0.9))
        session.completeAnalysis(observation(neutral))
        session.completeAnalysis(observation(neutral, 1_400L))
        session.completeAnalysis(observation(wink, 1_800L))
        val transition = session.completeAnalysis(observation(wink, 2_200L))
        assertTrue(transition.isCaptureReady)
        assertEquals(GuidanceAction.WINK, transition.instruction?.action)
        val next = session.completeAnalysis(observation(wink, 2_600L))
        assertEquals(GuidanceAction.SMILE, next.instruction?.action)
        assertEquals(1L, next.guidanceCompletionSequence)
        session.completeAnalysis(observation(wink.copy(smile = 0.9), 3_000L))
        assertEquals(GuidanceAction.SMILE, session.completeAnalysis(observation(wink.copy(smile = 0.9), 3_400L)).instruction?.action)
        val ready = session.completeAnalysis(observation(wink.copy(smile = 0.9), 3_800L))
        assertNull(ready.instruction)
        assertTrue(ready.isCaptureReady)
        assertEquals(2L, ready.guidanceCompletionSequence)
    }

    @Test fun malformedDetectorNumbersAreRejected() {
        listOf(-0.1, 1.1, Double.NaN, Double.POSITIVE_INFINITY).forEach { value ->
            assertThrows(IllegalArgumentException::class.java) { FaceExpression(1, smile = value) }
        }
        assertThrows(IllegalArgumentException::class.java) { FaceExpression(1, mouthOpenRatio = -0.1) }
        assertThrows(IllegalArgumentException::class.java) { FaceExpression(2, smile = 0.9) }
    }

    private fun template(expression: FaceExpression?) = LiveTemplateTestFixtures.template(base.copy(outline = base.outline.copy(faceExpression = expression)))
    private fun observation(expression: FaceExpression?, at: Long = 1_000L) = RealtimeGuidanceObservation(
        subjectBoundingBox = RealtimeObservation.Observed(base.outline.boundingBox),
        subjectSilhouette = RealtimeObservation.Observed(requireNotNull(base.outline.silhouette)),
        pitch = RealtimeObservation.Observed(base.pitch.value),
        roll = RealtimeObservation.Observed(base.roll.value),
        cameraFacing = CameraFacing.REAR,
        cameraAspectRatio = base.outline.sourceAspectRatio,
        observedAtEpochMillis = at,
        faceExpression = expression,
        faceCapturedAtEpochMillis = at,
    )
    private fun evaluate(target: FaceExpression?, current: FaceExpression?) = RealtimeGuidanceEvaluator().evaluate(template(target), observation(current))
    private fun expressions(result: GuidanceEvaluation) = result.fieldAssessments.filter { it.field in FaceExpressionGuidanceEvaluator.fields }
    private fun eyes(result: GuidanceEvaluation) = result.fieldAssessments.single { it.field == GuidanceField.EXPRESSION_EYES }
    private fun eyes(result: GuidanceSnapshot) = result.fieldAssessments.single { it.field == GuidanceField.EXPRESSION_EYES }
    private fun session(target: FaceExpression) = RealtimeGuidanceSession().also { it.selectTemplate(template(target), 0L) }
}
