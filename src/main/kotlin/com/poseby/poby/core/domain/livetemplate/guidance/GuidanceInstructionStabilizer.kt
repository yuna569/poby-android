package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.GuidanceInstruction

/**
 * Keeps the first instruction responsive while debouncing subsequent changes.
 *
 * A nullable candidate represents that no instruction is currently needed. Clearing an existing
 * instruction is therefore stabilized by the same rule as switching its field or direction.
 */
internal class GuidanceInstructionStabilizer(
    private val requiredConsecutiveSamples: Int,
    private val resolvedConsecutiveSamples: Int,
) {
    var currentInstruction: GuidanceInstruction? = null
        private set
    private var pending: GuidanceInstruction? = null
    private var hasPendingCandidate = false
    private var consecutivePendingSamples = 0

    init {
        require(requiredConsecutiveSamples >= MIN_REQUIRED_SAMPLES) {
            "Instruction stabilization requires at least one sample."
        }
        require(resolvedConsecutiveSamples >= MIN_REQUIRED_SAMPLES) {
            "Resolved instruction stabilization requires at least one sample."
        }
    }

    fun onCandidate(
        candidate: GuidanceInstruction?,
        currentInstructionResolved: Boolean = false,
    ): GuidanceInstruction? {
        if (currentInstruction == null && !hasPendingCandidate) {
            currentInstruction = candidate
            return currentInstruction
        }
        if (candidate == currentInstruction) {
            resetPending()
            return currentInstruction
        }
        if (!hasPendingCandidate || pending != candidate) {
            pending = candidate
            hasPendingCandidate = true
            consecutivePendingSamples = FIRST_PENDING_SAMPLE
        } else {
            consecutivePendingSamples += 1
        }
        val requiredSamples = if (currentInstructionResolved) {
            resolvedConsecutiveSamples
        } else {
            requiredConsecutiveSamples
        }
        if (consecutivePendingSamples >= requiredSamples) {
            currentInstruction = pending
            resetPending()
        }
        return currentInstruction
    }

    fun reset() {
        currentInstruction = null
        resetPending()
    }

    private fun resetPending() {
        pending = null
        hasPendingCandidate = false
        consecutivePendingSamples = NO_PENDING_SAMPLES
    }

    companion object {
        private const val MIN_REQUIRED_SAMPLES = 1
        private const val NO_PENDING_SAMPLES = 0
        private const val FIRST_PENDING_SAMPLE = 1
    }
}
