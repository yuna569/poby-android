package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.GuidanceReadiness

internal class GuidanceReadinessStateMachine(
    private val readyConsecutiveMatches: Int,
    private val notReadyConsecutiveMismatches: Int,
) {
    private var readiness = GuidanceReadiness.ANALYZING
    private var consecutiveMatches = 0
    private var consecutiveMismatches = 0

    fun onEvaluation(evaluation: GuidanceEvaluation): GuidanceReadiness {
        if (evaluation.analyzerUnavailable) {
            resetCounters()
            readiness = GuidanceReadiness.UNAVAILABLE
            return readiness
        }
        if (evaluation.allRequiredFieldsMatched) {
            consecutiveMatches += 1
            consecutiveMismatches = 0
            if (consecutiveMatches >= readyConsecutiveMatches) {
                readiness = GuidanceReadiness.READY
            } else if (readiness != GuidanceReadiness.READY) {
                readiness = GuidanceReadiness.ANALYZING
            }
        } else {
            consecutiveMismatches += 1
            consecutiveMatches = 0
            if (consecutiveMismatches >= notReadyConsecutiveMismatches) {
                readiness = GuidanceReadiness.NOT_READY
            } else if (readiness != GuidanceReadiness.READY) {
                readiness = GuidanceReadiness.ANALYZING
            }
        }
        return readiness
    }

    fun reset(): GuidanceReadiness {
        resetCounters()
        readiness = GuidanceReadiness.ANALYZING
        return readiness
    }

    private fun resetCounters() {
        consecutiveMatches = 0
        consecutiveMismatches = 0
    }
}
