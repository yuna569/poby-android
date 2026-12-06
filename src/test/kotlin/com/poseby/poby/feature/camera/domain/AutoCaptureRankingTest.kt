package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

import com.poseby.poby.core.domain.entities.BoundingBox
import com.poseby.poby.core.domain.livetemplate.*
import org.junit.Assert.*
import org.junit.Test

class AutoCaptureRankingTest {
    private val fixture = LiveTemplateTestFixtures
    private val metadata = fixture.fullMetadata()
    private val box = metadata.outline.boundingBox
    private val template = fixture.template(metadata)

    private fun observation() = RealtimeGuidanceObservation(
        subjectBoundingBox = RealtimeObservation.Observed(box),
        subjectSilhouette = RealtimeObservation.Observed(fixture.silhouette()),
        pitch = RealtimeObservation.Observed(AngleDegrees(fixture.PITCH_DEGREES)),
        roll = RealtimeObservation.Observed(AngleDegrees(fixture.ROLL_DEGREES)),
        pitchMeasuredAtEpochMillis = FRAME_TIME,
        cameraFacing = CameraFacing.REAR,
        cameraAspectRatio = fixture.SOURCE_ASPECT_RATIO,
        observedAtEpochMillis = FRAME_TIME,
    )

    @Test fun videoKeepsDetectedFaceOrTorsoWithoutSubjectMask() {
        val missing = observation().copy(subjectBoundingBox = RealtimeObservation.NotObserved)
        val face = CaptureRegion(-0.1, -0.2, 0.6, 0.5)
        val torso = CaptureRegion(0.2, 0.3, 0.8, 0.9)
        assertNull(CaptureScene.fromDetectedPerson(missing))
        assertNull(CaptureScene.fromDetectedPerson(observation())) // Generic subject mask alone is not a person.
        assertEquals(BoundingBox(-0.1f, -0.2f, 0.6f, 0.5f),
            CaptureScene.fromDetectedPerson(missing.copy(captureGeometry = CaptureGeometry(face = face)))!!.box)
        assertEquals(BoundingBox(0.2f, 0.3f, 0.8f, 0.9f),
            CaptureScene.fromDetectedPerson(missing.copy(captureGeometry = CaptureGeometry(torso = torso)))!!.box)
        assertEquals(box, CaptureScene.fromDetectedPerson(observation().copy(captureGeometry = CaptureGeometry(face = face)))!!.box)
    }

    @Test fun tolerancesHaveComparableMeaningAndErrorsBeyondToleranceStillImprove() {
        assertEquals(0.5, normalizedGuidanceScore(8.0, 8.0), EPSILON)
        assertEquals(0.5, normalizedGuidanceScore(0.15, 0.15), EPSILON)
        assertTrue(normalizedGuidanceScore(0.4, 0.2) > normalizedGuidanceScore(0.8, 0.2))
        assertEquals(1.0, normalizedGuidanceScore(0.0, 0.0), EPSILON)
        assertEquals(0.0, normalizedGuidanceScore(1.0, 0.0), EPSILON)
    }

    @Test fun perfectGeometryRanksAboveMismatchWithoutRequiringReady() {
        val ranker = AutoCaptureRanker(template, true)
        val perfect = ranker.evaluate(observation(), FRAME_TIME)!!
        val worse = ranker.evaluate(observation().copy(
            roll = RealtimeObservation.Observed(AngleDegrees(45.0)),
        ), FRAME_TIME)!!
        assertEquals(1.0, perfect.rank.primary, EPSILON)
        assertTrue(perfect.rank.primary > worse.rank.primary)
        assertFalse(worse.matched)
    }

    @Test fun reportedShiftedFifthFrameFailsCompositionIndependentlyOfOtherScores() {
        val outline = metadata.outline.copy(
            sourceAspectRatio = 1.0,
            boundingBox = BoundingBox(0.05103668f, 0.031897925f, 0.90430623f, 1f),
            silhouette = null,
        )
        val ranker = AutoCaptureRanker(fixture.template(metadata.copy(outline = outline)), true)
        val aligned = ranker.evaluate(observation().copy(
            subjectBoundingBox = RealtimeObservation.Observed(BoundingBox(0.038425926f, 0.038194444f, 0.96666664f, 1f)),
        ), FRAME_TIME)!!
        val shifted = ranker.evaluate(observation().copy(
            subjectBoundingBox = RealtimeObservation.Observed(BoundingBox(0.34305555f, 0.071875f, 0.93333334f, 1f)),
        ), FRAME_TIME)!!
        assertTrue(aligned.composition.isEligible(AutoCaptureCompositionConfig()))
        assertFalse(shifted.composition.isEligible(AutoCaptureCompositionConfig()))
    }

    @Test fun compositionRequiresOutlineAndScaleAsWellAsBoxOverlap() {
        val config = AutoCaptureCompositionConfig()
        assertTrue(AutoCaptureComposition(config.minimumBoxIou, true, true).isEligible(config))
        assertFalse(AutoCaptureComposition(1.0, false, true).isEligible(config))
        assertFalse(AutoCaptureComposition(1.0, true, false).isEligible(config))
    }

    @Test fun missingSensorDoesNotShrinkTheDenominator() {
        val ranker = AutoCaptureRanker(template, true)
        val good = ranker.evaluate(observation(), FRAME_TIME)!!
        val missing = ranker.evaluate(observation().copy(pitch = RealtimeObservation.NotObserved,
            roll = RealtimeObservation.NotObserved, pitchSensorStatus = PitchSensorStatus.STALE), FRAME_TIME)!!
        assertTrue(missing.rank.primary < good.rank.primary)
    }

    @Test fun absentSubjectOrRequiredSilhouetteCannotBecomeACandidate() {
        val ranker = AutoCaptureRanker(template, true)
        assertNull(ranker.evaluate(observation().copy(subjectBoundingBox = RealtimeObservation.NotObserved), FRAME_TIME))
        assertNull(ranker.evaluate(observation().copy(subjectSilhouette = RealtimeObservation.NotObserved), FRAME_TIME))
    }

    @Test fun historicalMedianCannotChangeTheScoreOfTheSameImage() {
        val ranker = AutoCaptureRanker(template, true)
        assertEquals(ranker.evaluate(observation(), FRAME_TIME),
            ranker.evaluate(observation().copy(subjectHeightForScale = 0.01), FRAME_TIME))
    }

    @Test fun slowInferenceDoesNotExpireEvidenceFromTheSamePhoto() {
        val face = FacePose(1, AngleDegrees(0.0), AngleDegrees(0.0), AngleDegrees(0.0))
        val faceTemplate = fixture.template(metadata.copy(outline = metadata.outline.copy(facePose = face)))
        val ranker = AutoCaptureRanker(faceTemplate, true)
        val frame = observation().copy(facePose = face, faceCapturedAtEpochMillis = FRAME_TIME)
        assertEquals(ranker.evaluate(frame, FRAME_TIME),
            ranker.evaluate(frame.copy(observedAtEpochMillis = FRAME_TIME + 10_000), FRAME_TIME))
        assertTrue(ranker.evaluate(frame.copy(facePose = null), FRAME_TIME)!!.rank.primary <
            ranker.evaluate(frame, FRAME_TIME)!!.rank.primary)
    }

    @Test fun singleImageExpressionUsesRawEvidenceAndDoesNotChangeReadiness() {
        val smile = FaceExpression(faceCount = 1, smile = 0.99)
        val smileTemplate = fixture.template(metadata.copy(outline = metadata.outline.copy(faceExpression = smile)))
        val ranker = AutoCaptureRanker(smileTemplate, true)
        val smiling = ranker.evaluate(observation().copy(faceExpression = smile, faceCapturedAtEpochMillis = FRAME_TIME), FRAME_TIME)!!
        val missing = ranker.evaluate(observation(), FRAME_TIME)!!
        assertEquals(smiling.rank.primary, missing.rank.primary, EPSILON)
        assertTrue(smiling.rank.auxiliary > missing.rank.auxiliary)
        assertEquals(smiling.matched, missing.matched)
    }

    @Test fun nearDuplicatesAreReplacedButChangedExpressionIsRetained() {
        val policy = AutoCaptureSelection()
        val old = candidate("old", 0.81, 0.0)
        val improved = candidate("improved", 0.815, 1.0)
        assertEquals(listOf(improved), policy.propose(listOf(old), improved))
        val differentExpression = improved.copy(id = "smile", scene = improved.scene.copy(expressionStates = listOf(GuidanceFieldStatus.MATCHED)))
        assertEquals(2, policy.propose(listOf(old), differentExpression).size)
    }

    @Test fun auxiliaryCannotOverrideAnotherPrimaryBandAndTieKeepsEarlierFrame() {
        val policy = AutoCaptureSelection()
        val high = candidate("high", 0.85, 0.0)
        val low = candidate("low", 0.81, 1.0)
        assertTrue(policy.comparator.compare(high, low) < 0)
        val early = candidate("early", 0.81, 0.0).copy(sequence = 1)
        assertEquals(listOf(early), policy.propose(listOf(early), early.copy(id = "later", sequence = 2)))
    }

    @Test fun injectedSharpnessOrdersAndReplacesDuplicatesUsingTheConfiguredGuideBand() {
        val sharper = candidate("sharp", 0.91, 0.0)
        val betterScore = candidate("guide", 0.99, 1.0)
        val sharpness = mapOf(sharper.id to 10.0, betterScore.id to 1.0)
        val policy = AutoCaptureSelection(AutoCaptureRankingConfig(primaryBandWidth = 0.1)) { sharpness.getValue(it.id) }
        assertTrue(policy.comparator.compare(sharper, betterScore) < 0)
        assertEquals(listOf(sharper), policy.propose(listOf(betterScore), sharper))
        assertEquals(listOf(sharper), policy.propose(listOf(sharper), betterScore))
    }

    @Test fun selectionIsBoundedAndOrderingIsTransitive() {
        val policy = AutoCaptureSelection(AutoCaptureRankingConfig(maximumCandidates = 5))
        val photos = (1..50).map { index -> candidate("$index", index / 50.0, (index % 3) / 2.0)
            .copy(sequence = index.toLong(), scene = candidate("", 0.0, 0.0).scene.copy(faceAngles = listOf(index.toDouble() * 4))) }
        val selected = photos.fold(emptyList<RankedCapture>()) { acc, photo -> policy.propose(acc, photo) }
        assertEquals(5, selected.size)
        assertEquals(photos.sortedWith(policy.comparator).take(5), selected)
        for (a in photos) for (b in photos) for (c in photos) {
            if (policy.comparator.compare(a, b) < 0 && policy.comparator.compare(b, c) < 0) {
                assertTrue(policy.comparator.compare(a, c) < 0)
            }
        }
    }

    @Test fun modernScoreUsesLayoutEightyFiveAndCameraFifteenWithPoseVariationAllowed() {
        val geometry = CaptureGeometry(face=CaptureRegion(.25,.15,.75,.65))
        val ranker = AutoCaptureRanker(template,true,guideGeometry=geometry)
        val frame = observation().copy(captureGeometry=geometry)
        assertEquals(1.0,ranker.evaluate(frame,FRAME_TIME)!!.rank.primary,EPSILON)
        val shifted=frame.copy(captureGeometry=geometry.copy(face=CaptureRegion(.30,.15,.80,.65)))
        assertEquals(.85 * ((1.0 / 1.5 + 1.0) / 2) + .15,ranker.evaluate(shifted,FRAME_TIME)!!.rank.primary,EPSILON)
        val poseChanged=frame.copy(facePose=FacePose(1,AngleDegrees(45.0),AngleDegrees(20.0),AngleDegrees(15.0)),
            faceExpression=FaceExpression(1,smile=.99),bodyPose=BodyPose(1,ArmPose(height=2.0)),
            subjectBoundingBox=RealtimeObservation.Observed(BoundingBox(0f,0f,1f,1f)))
        assertEquals(ranker.evaluate(frame,FRAME_TIME)!!.rank.primary,ranker.evaluate(poseChanged,FRAME_TIME)!!.rank.primary,EPSILON)
    }
    @Test fun modernCameraFailureAndMissingFaceAreSeparateFromAggregateScore() {
        val geometry=CaptureGeometry(face=CaptureRegion(.25,.15,.75,.65))
        val ranker=AutoCaptureRanker(template,true,guideGeometry=geometry)
        val frame=observation().copy(captureGeometry=geometry,roll=RealtimeObservation.Observed(AngleDegrees(fixture.ROLL_DEGREES+8.1)))
        assertTrue(ranker.evaluate(frame,FRAME_TIME)!!.composition.checks!!.any { it.reason=="camera_roll" && it.verdict==CaptureVerdict.FAIL })
        val unknown=ranker.evaluate(observation(),FRAME_TIME)!!
        assertTrue(unknown.composition.checks!!.any { it.reason=="face_position" && it.verdict==CaptureVerdict.UNKNOWN })
    }

    private fun candidate(id: String, primary: Double, auxiliary: Double) = RankedCapture(id, 1L,
        CaptureRank(primary, auxiliary), CaptureScene(box, emptyList(), emptyList(), emptyList()), 0L)

    companion object { const val FRAME_TIME = 1_000L; const val EPSILON = 0.000001 }
}
