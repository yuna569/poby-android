package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.GuidanceAction
import com.poseby.poby.core.domain.livetemplate.GuidanceField
import com.poseby.poby.core.domain.livetemplate.GuidanceInstruction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuidanceInstructionStabilizerTest {
    private val stabilizer = GuidanceInstructionStabilizer(
        requiredConsecutiveSamples = REQUIRED_CONSECUTIVE_SAMPLES,
        resolvedConsecutiveSamples = RESOLVED_CONSECUTIVE_SAMPLES,
    )
    private val closer = GuidanceInstruction(
        field = GuidanceField.SUBJECT_SCALE,
        action = GuidanceAction.MOVE_CLOSER,
    )
    private val farther = GuidanceInstruction(
        field = GuidanceField.SUBJECT_SCALE,
        action = GuidanceAction.MOVE_FARTHER,
    )
    private val rotate = GuidanceInstruction(
        field = GuidanceField.ROLL,
        action = GuidanceAction.ROTATE_CLOCKWISE,
    )

    @Test
    fun firstInstruction_isShownImmediately() {
        assertEquals(closer, stabilizer.onCandidate(closer))
    }

    @Test
    fun alternatingCandidates_doNotReplaceCurrentInstruction() {
        stabilizer.onCandidate(closer)

        assertEquals(closer, stabilizer.onCandidate(farther))
        assertEquals(closer, stabilizer.onCandidate(rotate))
        assertEquals(closer, stabilizer.onCandidate(farther))
    }

    @Test
    fun sameCandidate_replacesInstructionAfterRequiredSamples() {
        stabilizer.onCandidate(closer)

        assertEquals(closer, stabilizer.onCandidate(farther))
        assertEquals(closer, stabilizer.onCandidate(farther))
        assertEquals(farther, stabilizer.onCandidate(farther))
    }

    @Test
    fun clearingInstruction_isAlsoStabilized() {
        stabilizer.onCandidate(closer)

        assertEquals(closer, stabilizer.onCandidate(null))
        assertEquals(closer, stabilizer.onCandidate(null))
        assertNull(stabilizer.onCandidate(null))
    }

    @Test
    fun resolvedInstruction_isClearedAfterShorterStableWindow() {
        stabilizer.onCandidate(rotate)

        assertEquals(
            rotate,
            stabilizer.onCandidate(
                candidate = null,
                currentInstructionResolved = true,
            ),
        )
        assertNull(
            stabilizer.onCandidate(
                candidate = null,
                currentInstructionResolved = true,
            ),
        )
    }

    @Test
    fun reset_makesNextInstructionImmediateAgain() {
        stabilizer.onCandidate(closer)
        stabilizer.reset()

        assertEquals(farther, stabilizer.onCandidate(farther))
    }

    companion object {
        private const val REQUIRED_CONSECUTIVE_SAMPLES = 3
        private const val RESOLVED_CONSECUTIVE_SAMPLES = 2
    }
}
