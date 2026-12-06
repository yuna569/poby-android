package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

import com.poseby.poby.core.domain.entities.BoundingBox
import org.junit.Assert.*
import org.junit.Test

class AutoCaptureCollectionPolicyTest {
    private val policy = AutoCaptureCollectionPolicy()
    private fun candidate(evidence: AutoCaptureBlurEvidence? = null) = AutoCaptureCandidate(
        RankedCapture("frame", 1L, CaptureRank(0.0, 0.0),
            CaptureScene(BoundingBox(0f, 0f, 1f, 1f), emptyList(), emptyList(), emptyList()), 0L),
        sharpness = 0.0, blurEvidence = evidence, composition = AutoCaptureComposition(0.1, false, false))

    @Test fun lowScoreAndMismatchedCompositionAreCollectedButNotRecommended() {
        val frame = candidate()
        assertTrue(policy.accepts(frame))
        assertTrue(AutoCaptureFinalSelection().select(listOf(frame)).isEmpty())
    }

    @Test fun noEvaluableFrameCannotBeCollected() {
        assertFalse(policy.accepts(null))
    }

    @Test fun severeBlurRejectsEvenWithoutMotionWhileAmbiguousEvidenceSurvives() {
        assertFalse(policy.accepts(candidate(AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(108, 106, 108))))))
        assertTrue(policy.accepts(candidate(AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(11, 11, 11)), 10.0))))
        assertTrue(policy.accepts(candidate(null)))
    }

    @Test fun gyroAloneCannotDiscardSharpEvidence() {
        assertTrue(policy.accepts(candidate(AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(100, 0, 0)), 10.0))))
    }

    @Test fun collectionConfigDoesNotOverrideRecommendationConfig() {
        val severe = candidate(AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(100, 100, 100))))
        val permissive = AutoCaptureCollectionPolicy(AutoCaptureCollectionConfig(AutoCaptureBlurConfig(exclusionEnabled = false)))
        assertTrue(permissive.accepts(severe))
        assertTrue(AutoCaptureFinalSelection().isRejectedForBlur(severe))
    }
}
