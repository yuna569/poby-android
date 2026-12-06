package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

import com.poseby.poby.core.domain.entities.BoundingBox
import org.junit.Assert.*
import org.junit.Test

class AutoCaptureFinalSelectionTest {
    private fun candidate(id: Int, matching: Double, sharpness: Double, auxiliary: Double = 0.0) = AutoCaptureCandidate(
        RankedCapture("$id", id.toLong(), CaptureRank(matching, auxiliary),
            CaptureScene(BoundingBox(0f, 0f, 1f, 1f), listOf(id * 10.0), emptyList(), emptyList()), 0L), sharpness, composition = AutoCaptureComposition(1.0, true, true))

    private fun videoCandidate(id: Int, score: Double, sharpness: Double) = candidate(id, score, sharpness).copy(
        composition = AutoCaptureComposition(1.0, true, true, listOf(CaptureCheck("face_position", CaptureVerdict.PASS)),
            CaptureGeometry(face = CaptureRegion(.2, .1, .8, .8))),
        regionQuality = listOf(CaptureRegionQuality("face", 384, 384, 30.0, sharpness,
            AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(100, 0, 0))), CaptureVerdict.PASS, "test")))

    @Test fun orderAlreadySelectedRepresentativesByGuideWithoutRefiltering() {
        val low = videoCandidate(1, .70, 20.0)
        val high = videoCandidate(2, .91, 2.0)
        val sameBandHigherPose = videoCandidate(3, .90, 1.0).let {
            it.copy(capture = it.capture.copy(rank = CaptureRank(.90, .8)),
                regionQuality = it.regionQuality.map { region -> region.copy(verdict = CaptureVerdict.FAIL) })
        }
        val sameBandLowerPose = videoCandidate(4, .90, 10.0).let {
            it.copy(capture = it.capture.copy(rank = CaptureRank(.90, .3)))
        }
        val result = AutoCaptureFinalSelection().orderVideoCandidates(listOf(low, sameBandLowerPose, high, sameBandHigherPose))
        assertEquals(listOf("3", "4", "2", "1"), result.map { it.capture.id })
    }

    @Test fun shortlistKeepsEntireBoundaryBandUntilExpressionsAreKnown() {
        val first = videoCandidate(1, .9, 10.0)
        val pool = (1..75).map { first.copy(capture = first.capture.copy(id = "$it", sequence = it.toLong())) }
        val selector = AutoCaptureFinalSelection()
        assertEquals((1..75).map(Int::toString), selector.shortlistVideo(pool.reversed(), 60).map { it.id })
        assertEquals(1, selector.recommendVideo(pool).size)
        assertTrue(selector.shortlistVideo(emptyList(), 60).isEmpty())
        assertEquals(3, selector.shortlistVideo(pool.take(3), 60).size)
    }

    @Test fun videoUsesFallbackOnlyWhenNoPassingCandidateExists() {
        val good = videoCandidate(2, .1, 1.0)
        val bad = videoCandidate(1, 1.0, 100.0).let { it.copy(regionQuality = it.regionQuality.map { q -> q.copy(verdict = CaptureVerdict.FAIL) }) }
        val unknown = good.copy(capture = good.capture.copy(id = "3"), regionQuality = good.regionQuality.map { it.copy(verdict = CaptureVerdict.UNKNOWN) })
        assertEquals(listOf("2"), AutoCaptureFinalSelection().recommendVideo(listOf(bad, unknown, good)).map { it.id })
        assertEquals(listOf("1", "3"), AutoCaptureFinalSelection().recommendVideo(listOf(bad, unknown)).map { it.id })
    }

    private fun failedComposition(candidate: AutoCaptureCandidate) = candidate.copy(
        composition = candidate.composition!!.copy(checks = listOf(CaptureCheck("face_crop_top", CaptureVerdict.FAIL))))

    private fun failedQuality(candidate: AutoCaptureCandidate) = candidate.copy(
        regionQuality = candidate.regionQuality.map { it.copy(verdict = CaptureVerdict.FAIL) })

    @Test fun fallbackPrioritizesClearThenCompositionThenOtherDetectedPeople() {
        val clear = failedComposition(videoCandidate(1, .1, 1.0))
        val aligned = failedQuality(videoCandidate(2, .9, 10.0))
        val other = failedComposition(failedQuality(videoCandidate(3, 1.0, 100.0)))
        val unknown = videoCandidate(4, 0.0, 0.0).copy(regionQuality = emptyList()).let { it.copy(composition = it.composition!!.copy(checks = null)) }
        val selector = AutoCaptureFinalSelection()
        val pool = listOf(other, aligned, unknown, clear)
        assertEquals(listOf("1", "2", "3", "4"), selector.recommendVideo(pool).map { it.id })
        assertEquals(selector.recommendVideo(pool), selector.recommendVideo(pool.reversed()))
        assertFalse(selector.isVideoEligible(clear))
        assertFalse(selector.isVideoEligible(aligned))
        assertFalse(selector.isVideoEligible(unknown))
        assertEquals(listOf("4"), selector.recommendVideo(listOf(unknown)).map { it.id })
    }

    @Test fun fallbackDeduplicatesAfterPriorityAndUsesSeparateConfigurableLimit() {
        val clear = failedComposition(videoCandidate(1, .1, 1.0))
        val duplicate = failedQuality(videoCandidate(1, .9, 100.0)).let {
            it.copy(capture = it.capture.copy(id = "duplicate"))
        }
        val others = (2..12).map { failedQuality(videoCandidate(it, .8, 1.0)) }
        val pool = listOf(duplicate) + others + clear
        val default = AutoCaptureFinalSelection().recommendVideo(pool)
        assertEquals(5, default.size)
        assertEquals("1", default.first().id)
        assertFalse(default.any { it.id == "duplicate" })
        assertEquals(2, AutoCaptureFinalSelection(AutoCaptureRankingConfig(fallbackRecommendationsPerInterval = 2)).recommendVideo(pool).size)
        assertEquals(30, AutoCaptureFinalSelection().recommendVideo((1..35).map { videoCandidate(it, .9, 1.0) }).size)
        assertTrue(AutoCaptureFinalSelection().recommendVideo(emptyList()).isEmpty())
    }


    @Test fun fallbackLimitUsesActualDurationAndDoesNotFillMissingPhotos() {
        val pool = (1..25).map { failedQuality(videoCandidate(it, .8, 1.0)) }
        val selector = AutoCaptureFinalSelection()
        for ((duration, limit) in listOf(0L to 5, 10_000_000L to 5, 10_000_001L to 10,
            20_000_000L to 10, 20_000_001L to 15, 30_000_000L to 15, 31_000_000L to 15)) {
            assertEquals(limit, selector.recommendVideo(pool, duration).size)
            assertEquals(2, selector.recommendVideo(pool.take(2), duration).size)
            assertTrue(selector.recommendVideo(emptyList(), duration).isEmpty())
        }
        assertEquals(25, selector.recommendVideo((1..25).map { videoCandidate(it, .8, 1.0) }, 1L).size)
        assertEquals(1, selector.recommendVideo(pool + videoCandidate(99, .2, 1.0), 30_000_000L).size)
    }

    @Test fun missingPersonIsExcludedFromNormalFallbackAndDetailSelection() {
        val person = failedQuality(videoCandidate(1, .5, 1.0))
        val noPerson = videoCandidate(2, 1.0, 100.0).let {
            it.copy(composition = it.composition!!.copy(geometry = null))
        }
        val outside = videoCandidate(3, 1.0, 100.0).let {
            it.copy(composition = it.composition!!.copy(geometry = CaptureGeometry(face = CaptureRegion(2.0,2.0,3.0,3.0))))
        }
        val selector = AutoCaptureFinalSelection()
        assertFalse(selector.isVideoEligible(noPerson))
        assertTrue(selector.recommendVideo(listOf(noPerson, outside), 30_000_000L).isEmpty())
        assertEquals(listOf("1"), selector.recommendVideo(listOf(noPerson, outside, person), 30_000_000L).map { it.id })
        assertEquals(listOf("1"), selector.shortlistVideo(listOf(noPerson, outside, person), 60).map { it.id })
    }

    @Test fun fallbackDetailShortlistKeepsTierAndBandBoundary() {
        val clear = (1..4).map { failedComposition(videoCandidate(it, .9, 1.0)) }
        val aligned = failedQuality(videoCandidate(5, 1.0, 100.0))
        assertEquals(clear.map { it.capture.id }, AutoCaptureFinalSelection().shortlistVideo(listOf(aligned) + clear.reversed(), 2).map { it.id })
    }

    @Test fun sharpnessBreaksTiesOnlyWithinTheSameGuideScoreBand() {
        val blurry = candidate(1, 0.919, 1.0, auxiliary = 1.0)
        val sharp = candidate(2, 0.901, 10.0)
        val result = AutoCaptureFinalSelection().select(listOf(blurry, sharp))
        assertEquals(sharp.capture, result.first())
        assertEquals(listOf(sharp.capture, blurry.capture), result) // Preserve the original matching evidence.
    }

    @Test fun evenExtremeSharpnessCannotOverrideABetterGuideScoreBand() {
        val betterMatch = candidate(1, 0.921, 0.0)
        val sharp = candidate(2, 0.919, 100.0, auxiliary = 1.0)
        assertEquals(betterMatch.capture, AutoCaptureFinalSelection().select(listOf(betterMatch, sharp)).first())
    }

    @Test fun equalSharpnessUsesExactGuideScoreThenEarlierFrame() {
        val early = candidate(1, 0.903, 10.0, auxiliary = 0.7)
        val later = candidate(2, 0.903, 10.0, auxiliary = 0.7)
        val betterGuide = candidate(3, 0.919, 10.0, auxiliary = 0.7)
        val betterAuxiliary = candidate(4, 0.901, 10.0, auxiliary = 1.0)
        assertEquals(listOf(betterGuide, early, later, betterAuxiliary).map { it.capture },
            AutoCaptureFinalSelection().select(listOf(later, betterGuide, early, betterAuxiliary)))
    }

    @Test fun entirelyMismatchedSessionHasNoRecommendations() {
        val candidates = (1..12).map { candidate(it, 1.0, 100.0).copy(composition = AutoCaptureComposition(0.4, false, true)) }
        assertTrue(AutoCaptureFinalSelection().select(candidates).isEmpty())
    }

    @Test fun excludesFailuresButRetainsUnknownCandidates() {
        val accepted = candidate(1, 0.7, 10.0)
        val blurred = candidate(4, 1.0, 100.0).copy(blurEvidence = AutoCaptureBlurEvidence(
            listOf(BlurEdgeEvidence(59, 56, 58), BlurEdgeEvidence(108, 106, 108)), 0.252995571987678))
        val mismatch = candidate(5, 1.0, 100.0).copy(composition = AutoCaptureComposition(0.6, true, true))
        val legacy = candidate(6, 1.0, 100.0).copy(composition = null)
        assertEquals(listOf(legacy.capture, accepted.capture), AutoCaptureFinalSelection().select(listOf(accepted, blurred, mismatch, legacy)))
        assertEquals(listOf(legacy.capture), AutoCaptureFinalSelection().select(listOf(blurred, mismatch, legacy)))
    }

    @Test fun rawSharpnessHasNoPercentileCapAndArrivalOrderDoesNotAffectResults() {
        val candidates = (1..20).map { candidate(it, 0.9, it.toDouble()) }
        val selector = AutoCaptureFinalSelection()
        assertEquals(selector.select(candidates), selector.select(candidates.reversed()))
        assertEquals((20 downTo 16).map(Int::toString), selector.select(candidates).map { it.id })
    }

    @Test fun unrelatedWeakerCandidateCannotChangeExistingCandidatesOrder() {
        val lowerBand = candidate(1, 0.919, 100.0)
        val higherBand = candidate(2, 0.921, 2.0)
        val outlier = candidate(3, 0.501, 1_000.0)
        val selector = AutoCaptureFinalSelection()
        assertEquals(selector.select(listOf(lowerBand, higherBand)),
            selector.select(listOf(lowerBand, higherBand, outlier)).filterNot { it.id == outlier.capture.id })
    }

    @Test fun returnsZeroThroughFiveRecommendationsWithoutPadding() {
        val selector = AutoCaptureFinalSelection()
        for (count in 0..7) {
            val candidates = (1..count).map { candidate(it, 0.9, it.toDouble()) }
            assertEquals(minOf(count, 5), selector.select(candidates).size)
        }
    }

    @Test fun changedPoseDoesNotDisplaceABetterCandidateForDiversity() {
        val good = (1..5).map { candidate(it, 0.9, it.toDouble()) }
        val changedPose = candidate(6, 0.5, 100.0).let {
            it.copy(capture = it.capture.copy(scene = it.capture.scene.copy(normalizedArms = listOf(20.0))))
        }
        assertEquals(good.reversed().map { it.capture }, AutoCaptureFinalSelection().select(good + changedPose))
    }

    @Test fun duplicateScenesKeepTheSharperResultOnlyAfterCollection() {
        val old = candidate(1, 0.919, 1.0, auxiliary = 1.0)
        val sharper = old.copy(capture = old.capture.copy(id = "later", sequence = 2,
            rank = CaptureRank(0.901, 0.0)), sharpness = 10.0)
        val selector = AutoCaptureFinalSelection()
        assertEquals(listOf(sharper.capture), selector.select(listOf(old, sharper)))
        assertEquals(listOf(sharper.capture), selector.select(listOf(sharper, old)))
    }

    @Test fun duplicateScenesKeepTheBetterGuideBandEvenWhenLessSharp() {
        val betterGuide = candidate(1, 0.921, 1.0)
        val sharper = betterGuide.copy(capture = betterGuide.capture.copy(id = "later", sequence = 2,
            rank = CaptureRank(0.919, 1.0)), sharpness = 10.0)
        assertEquals(listOf(betterGuide.capture), AutoCaptureFinalSelection().select(listOf(sharper, betterGuide)))
    }
    @Test fun severeBlurIsExcludedEvenWithPerfectMatch() {
        val severe = candidate(1, 1.0, 100.0).copy(
            blurEvidence = AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(100, 100, 100))))
        val usable = candidate(2, 0.1, 1.0)
        val selector = AutoCaptureFinalSelection(blurConfig = AutoCaptureBlurConfig(exclusionEnabled = true))
        assertEquals(listOf(usable.capture), selector.select(listOf(severe, usable)))
        assertTrue(selector.select(listOf(severe)).isEmpty())
    }

    @Test fun exclusionCanBeDisabledExplicitly() {
        val severe = candidate(1, 1.0, 100.0).copy(
            blurEvidence = AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(100, 100, 100))))
        assertEquals(listOf(severe.capture), AutoCaptureFinalSelection(blurConfig = AutoCaptureBlurConfig(exclusionEnabled = false)).select(listOf(severe)))
    }
    @Test fun reportedFourthRecommendationDoesNotReachTheFinalShortlist() {
        val missed = candidate(4, 1.0, 0.018016807048414008).copy(
            blurEvidence = AutoCaptureBlurEvidence(
                listOf(BlurEdgeEvidence(88, 86, 87), BlurEdgeEvidence(79, 77, 79)), 1.1729968070486347))
        val sharp = candidate(1, 0.5, 0.0677911153842496).copy(
            blurEvidence = AutoCaptureBlurEvidence(
                listOf(BlurEdgeEvidence(43, 36, 38), BlurEdgeEvidence(37, 33, 34)), 0.009849906212146266))
        assertEquals(listOf(sharp.capture), AutoCaptureFinalSelection().select(listOf(missed, sharp)))
    }
}
