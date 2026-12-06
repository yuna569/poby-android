package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

import com.poseby.poby.core.domain.entities.BoundingBox
import org.junit.Assert.*
import org.junit.Test

class AutoCaptureDiversityTest {
    private fun candidate(id: Int, quality: Double = 1.0, score: Double = .91, angle: Double = 0.0,
        verified: Boolean = true, expression: List<Double?> = listOf(.9,.9,.1,.05)): AutoCaptureCandidate = AutoCaptureCandidate(
        RankedCapture("$id", id * 100_000_000L, CaptureRank(score, 0.0),
            CaptureScene(BoundingBox(id * .03f,0f,1f,1f), listOf(angle), listOf(0.0), emptyList(), expression), id.toLong()), quality,
        composition = AutoCaptureComposition(.1, false, false, listOf(CaptureCheck("face_position", if (verified) CaptureVerdict.PASS else CaptureVerdict.UNKNOWN)),
            CaptureGeometry(face = CaptureRegion(.2,.1,.8,.8))),
        regionQuality = listOf(CaptureRegionQuality("face",200,200,30.0,quality,AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(100,0,0))),CaptureVerdict.PASS,"test")), policyVersion = 2)
    @Test fun confirmedGoodPrecedesHigherScoringUnknownButBothRemain() {
        val good = candidate(1, score = .5); val unknown = candidate(2, score = 1.0, verified = false)
        assertEquals(listOf("1","2"), AutoCaptureFinalSelection().select(listOf(unknown,good)).map { it.id })
    }
    @Test fun nearQualityVariedMoodPrecedesRepeatedMood() {
        val first = candidate(1); val repeated = candidate(2,.99); val varied = candidate(3,.95,angle = 20.0)
        assertEquals(listOf("1","3","2"), AutoCaptureFinalSelection().select(listOf(repeated,varied,first)).map { it.id })
    }
    @Test fun weakQualityOrMissingFeaturesDoNotEarnNovelty() {
        val first = candidate(1); val repeated = candidate(2,.99); val weak = candidate(3,.8,angle = 20.0)
        assertEquals(listOf("1","2","3"), AutoCaptureFinalSelection().select(listOf(weak,repeated,first)).map { it.id })
        val unknown = candidate(3,.95).let { it.copy(capture = it.capture.copy(scene = it.capture.scene.copy(faceAngles = listOf(null), normalizedArms = listOf(null), rawExpressions = emptyList()))) }
        assertEquals(listOf("1","2","3"), AutoCaptureFinalSelection().select(listOf(unknown,repeated,first)).map { it.id })
    }
    @Test fun independentFailureCannotBeRescuedByPerfectScoreOrDiversity() {
        val failed = candidate(1,score=1.0).copy(composition = AutoCaptureComposition(1.0,true,true,listOf(CaptureCheck("face_crop_top",CaptureVerdict.FAIL))))
        assertTrue(AutoCaptureFinalSelection().select(listOf(failed)).isEmpty())
        assertTrue(AutoCaptureCollectionPolicy().accepts(failed))
    }
    @Test fun sparseClosedEyesWinksAndSustainedClosureRemainButShortBlinkDoesNot() {
        val first = candidate(1); val closed = candidate(2,expression = listOf(.1,.1,.1,.05)); val after = candidate(3)
        assertFalse(AutoCaptureFinalSelection().select(listOf(first,closed,after)).any { it.id == "2" })
        val wink = candidate(2,expression = listOf(.1,.9,.1,.05))
        assertTrue(AutoCaptureFinalSelection().select(listOf(first,wink,after)).any { it.id == "2" })
        val sparse = after.copy(capture = after.capture.copy(sequence = 900_000_000L))
        assertTrue(AutoCaptureFinalSelection().select(listOf(first,closed,sparse)).any { it.id == "2" })
        assertTrue(AutoCaptureFinalSelection().select(listOf(closed)).any { it.id == "2" })
    }
    @Test fun reviewKeepsFailuresDuplicatesAndMoreThanFivePhotos() {
        val repeated = candidate(1)
        val pool = (1..9).map { id -> repeated.copy(capture = repeated.capture.copy(id = "$id", sequence = id.toLong())) }
        val failed = candidate(10).copy(composition = AutoCaptureComposition(1.0,true,true,listOf(CaptureCheck("face_crop_top",CaptureVerdict.FAIL))))
        val ranked = AutoCaptureFinalSelection().rankAll(pool + failed)
        assertEquals(10, ranked.size)
        assertEquals((pool + failed).map { it.capture.id }.toSet(), ranked.map { it.id }.toSet())
        assertEquals("10", ranked.last().id)
        assertEquals(ranked, AutoCaptureFinalSelection().rankAll(pool + failed))
    }

    @Test fun videoRecommendationsKeepAtMostThirtyAndRemoveNearDuplicates() {
        val pool=(1..45).map { candidate(it,score=1.0-it*.01,angle=it*10.0) }
        val ranked=AutoCaptureFinalSelection().recommendVideo(pool)
        assertEquals(30,ranked.size)
        assertEquals(30,ranked.map { it.id }.toSet().size)
        assertTrue(ranked.all { selected -> pool.any { it.capture.id==selected.id } })
        val first=candidate(1)
        val duplicate=first.copy(capture=first.capture.copy(id="duplicate",sequence=999L))
        assertEquals(1,AutoCaptureFinalSelection().recommendVideo(listOf(first,duplicate)).size)
        assertTrue(AutoCaptureFinalSelection().recommendVideo(emptyList()).isEmpty())
    }

    @Test fun videoRanksLayoutThenGuideMatchThenSharpnessWithoutDiversityPromotion() {
        fun matched(id:Int,score:Double,match:Double,sharpness:Double)=candidate(id,quality=sharpness,score=score,angle=id*20.0).let {
            it.copy(capture=it.capture.copy(rank=it.capture.rank.copy(auxiliary=match)))
        }
        val higherBand=matched(1,.94,0.0,.1)
        val guideMatch=matched(2,.911,.9,.1)
        val sharp=matched(3,.919,.5,1.0)
        val lowerSharp=matched(4,.918,.5,.8)
        assertEquals(listOf("1","2","3","4"),AutoCaptureFinalSelection().recommendVideo(listOf(lowerSharp,sharp,guideMatch,higherBand)).map { it.id })
    }
    @Test fun cameraUnknownRemainsEligibleWithoutPretendingOtherRequiredChecksPassed() {
        val valid=candidate(1).let { it.copy(composition=it.composition!!.copy(checks=it.composition.checks!!+CaptureCheck("camera_roll",CaptureVerdict.UNKNOWN))) }
        assertTrue(AutoCaptureFinalSelection().isVideoEligible(valid))
        assertFalse(valid.verified)
        val missing=valid.copy(composition=valid.composition!!.copy(checks=valid.composition.checks!!+CaptureCheck("visible_left_eye",CaptureVerdict.UNKNOWN)))
        assertFalse(AutoCaptureFinalSelection().isVideoEligible(missing))
    }
    @Test fun videoCompositionFailureAndUnknownAreExcludedEvenWithHigherScore() {
        val good = candidate(1, score = .4)
        val unknown = candidate(2, score = .7, verified = false)
        val failed = candidate(3, score = 1.0).copy(composition = AutoCaptureComposition(1.0, true, true,
            listOf(CaptureCheck("face_position", CaptureVerdict.FAIL))))
        assertEquals(listOf("1"), AutoCaptureFinalSelection().recommendVideo(listOf(failed, unknown, good)).map { it.id })
    }

    @Test fun confirmedBlurRanksBehindNonBlurredCropWithoutDroppingEither() {
        val clipped = candidate(1, score = 1.0).copy(composition = AutoCaptureComposition(1.0, true, true,
            listOf(CaptureCheck("visible_left_eye", CaptureVerdict.FAIL))))
        val doubtful = candidate(2, score = .5).let { it.copy(regionQuality = it.regionQuality.map { q ->
            q.copy(sharpness = .01, blur = AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(100,100,100))))
        }) }
        assertTrue(AutoCaptureFinalSelection().isRejectedForBlur(doubtful))
        assertEquals(listOf("1", "2"), AutoCaptureFinalSelection().rankAll(listOf(clipped, doubtful)).map { it.id })
    }

    @Test fun collectionRequiresSevereFaceEvidenceInBothDirections() {
        val original = candidate(1)
        fun blurred(axes: List<BlurEdgeEvidence>) = original.copy(regionQuality = original.regionQuality.map {
            it.copy(sharpness = .001, blur = AutoCaptureBlurEvidence(axes))
        })
        val severe = BlurEdgeEvidence(100,100,100)
        val clear = BlurEdgeEvidence(100,50,50)
        val policy = AutoCaptureCollectionPolicy()
        assertTrue(policy.accepts(blurred(listOf(severe,clear))))
        assertTrue(policy.accepts(blurred(listOf(severe))))
        assertEquals(listOf("severe_blur_face"), policy.rejectionReasons(blurred(listOf(severe,severe))))
    }
    @Test fun faceBlurCannotBeCompensatedBySharpBody() {
        val photo = candidate(1).let { it.copy(regionQuality = it.regionQuality.map { q -> q.copy(verdict=CaptureVerdict.FAIL, sharpness=.001, blur=AutoCaptureBlurEvidence(List(2) { BlurEdgeEvidence(100,100,100) })) } +
            it.regionQuality.map { q -> q.copy(region="body",verdict=CaptureVerdict.PASS) }) }
        assertFalse(AutoCaptureCollectionPolicy().accepts(photo))
        assertTrue(AutoCaptureFinalSelection().select(listOf(photo)).isEmpty())
    }
}
