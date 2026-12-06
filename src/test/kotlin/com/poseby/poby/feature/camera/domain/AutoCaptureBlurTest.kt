package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoCaptureBlurTest {
    private val classifier = AutoCaptureBlurClassifier()

    @Test fun missingOrSparseEvidenceCannotRejectEvenDuringFastMovement() {
        assertEquals(AutoCaptureBlurDecision.INCONCLUSIVE, classifier.assess(null))
        assertEquals(AutoCaptureBlurDecision.INCONCLUSIVE,
            classifier.assess(AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(11, 11, 11)), 10.0)))
    }

    @Test fun GyroAloneCannotRejectSharpImages() {
        assertEquals(AutoCaptureBlurDecision.RETAIN,
            classifier.assess(AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(100, 0, 0)), 10.0)))
    }

    @Test fun MotionCanCorroborateBroadenedEdges() {
        val evidence = AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(100, 97, 100)))
        assertEquals(AutoCaptureBlurDecision.RETAIN, classifier.assess(evidence))
        assertEquals(AutoCaptureBlurDecision.SEVERE,
            classifier.assess(evidence.copy(angularSpeedRadiansPerSecond = 1.0)))
    }

    @Test fun LabeledSharpSampleRemainsEvenWithFastGyro() {
        val evidence = AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(43, 35, 40), BlurEdgeEvidence(29, 28, 29)), 10.0)
        assertEquals(AutoCaptureBlurDecision.RETAIN, classifier.assess(evidence))
    }

    @Test fun ManyStronglyBroadEdgesNeedNoSensor() {
        assertEquals(AutoCaptureBlurDecision.SEVERE,
            classifier.assess(AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(100, 99, 100)))))
    }
    @Test fun LabeledBlurredSamplesAreRejectedWithoutGyro() {
        val samples = listOf(
            listOf(BlurEdgeEvidence(122, 122, 122), BlurEdgeEvidence(65, 62, 63)),
            listOf(BlurEdgeEvidence(131, 131, 131), BlurEdgeEvidence(55, 51, 52)),
            listOf(BlurEdgeEvidence(62, 60, 60), BlurEdgeEvidence(150, 150, 150)),
        )
        samples.forEach { assertEquals(AutoCaptureBlurDecision.SEVERE, classifier.assess(AutoCaptureBlurEvidence(it))) }
    }
    @Test fun severeShakeWithAFewNarrowEdgesStillRejectsWithMotionEvidence() {
        // Production evidence from the user-labeled fourth recommendation.
        val evidence = AutoCaptureBlurEvidence(
            listOf(BlurEdgeEvidence(88, 86, 87), BlurEdgeEvidence(79, 77, 79)),
            angularSpeedRadiansPerSecond = 1.1729968070486347,
        )
        assertEquals(AutoCaptureBlurDecision.SEVERE, classifier.assess(evidence))
        assertEquals(AutoCaptureBlurDecision.RETAIN,
            classifier.assess(evidence.copy(angularSpeedRadiansPerSecond = null)))
    }

    @Test fun motionStillRequiresBothStrongAndSupportedEdgeEvidence() {
        val mostlyBroad = AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(100, 97, 98)), 2.0)
        assertEquals(AutoCaptureBlurDecision.RETAIN, classifier.assess(mostlyBroad))
        assertEquals(AutoCaptureBlurDecision.RETAIN,
            classifier.assess(AutoCaptureBlurEvidence(listOf(BlurEdgeEvidence(100, 96, 100)), 2.0)))
    }
    @Test fun reportedBlurredFourthFrameRejectsEvenWithSmallOrMissingGyro() {
        val axes = listOf(BlurEdgeEvidence(59, 56, 58), BlurEdgeEvidence(108, 106, 108))
        for (speed in listOf(null, 0.252995571987678)) {
            assertEquals(AutoCaptureBlurDecision.SEVERE, classifier.assess(AutoCaptureBlurEvidence(axes, speed)))
        }
    }
}
