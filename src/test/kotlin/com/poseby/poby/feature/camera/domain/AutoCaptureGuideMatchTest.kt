package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

import com.poseby.poby.core.domain.entities.BoundingBox
import org.junit.Assert.*
import org.junit.Test

class AutoCaptureGuideMatchTest {
    private val guide = CaptureScene(BoundingBox(0f,0f,1f,1f), listOf(0.0), emptyList(), emptyList(), listOf(.9,.9,0.0))
    private val policy = AutoCaptureGuideMatch()
    @Test fun neutralExpressionCountsAndMissingObservationsEarnNoMatch() {
        assertEquals(1.0, policy.score(guide, guide), 0.0)
        assertTrue(policy.score(guide, guide.copy(rawExpressions = listOf(.9,.9,1.0))) < 1.0)
        assertEquals(0.0, policy.score(guide, guide.copy(rawExpressions = emptyList(), faceAngles = emptyList())), 0.0)
    }
    @Test fun expressionAndPoseGroupsHaveEqualWeight() {
        assertEquals(.5, policy.score(guide, guide.copy(rawExpressions = emptyList())), 0.0)
        assertEquals(.5, policy.score(guide, guide.copy(faceAngles = emptyList())), 0.0)
    }
    @Test fun absentGuideGroupIsNotRequired() {
        val expressionOnly = guide.copy(faceAngles = emptyList())
        assertEquals(1.0, policy.score(expressionOnly, expressionOnly), 0.0)
    }
}
