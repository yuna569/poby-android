package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

import org.junit.Assert.*
import org.junit.Test

class AutoCaptureQualityTest {
    private val evidence=CaptureRegionQuality("face",200,300,30.0,.01,
        AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(20,20,20))),CaptureVerdict.UNKNOWN,"test")
    @Test fun faceNeedsBothBroadEdgesAndLowSharpness() {
        val classifier=AutoCaptureQualityClassifier()
        assertEquals(CaptureVerdict.FAIL,classifier.assess(evidence))
        assertEquals(CaptureVerdict.PASS,classifier.assess(evidence.copy(sharpness=.2)))
        assertEquals(CaptureVerdict.PASS,classifier.assess(evidence.copy(blur=AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(20,10,10))))))
    }
    @Test fun insufficientPixelsContrastOrEdgesRemainUnknown() {
        val classifier=AutoCaptureQualityClassifier()
        listOf(evidence.copy(width=20),evidence.copy(contrast=1.0),evidence.copy(blur=AutoCaptureBlurEvidence(emptyList()))).forEach {
            assertEquals(CaptureVerdict.UNKNOWN,classifier.assess(it))
        }
    }
    @Test fun collectionAndRecommendationCanUseIndependentProfilesOnSameEvidence() {
        val conservative=AutoCaptureQualityClassifier(AutoCaptureQualityConfig(face=AutoCaptureFaceQualityConfig(minimumEdges=40)))
        assertEquals(CaptureVerdict.UNKNOWN,conservative.assess(evidence))
        assertEquals(CaptureVerdict.FAIL,AutoCaptureQualityClassifier().assess(evidence))
    }
}
