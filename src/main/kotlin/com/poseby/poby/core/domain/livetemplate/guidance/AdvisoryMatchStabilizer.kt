package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.GuidanceField
import com.poseby.poby.core.domain.livetemplate.GuidanceFieldStatus

/** Require distinct, sustained observations before resolving optional expression or body advice. */
internal class AdvisoryMatchStabilizer(
    private val maximumAgeMillis: Long,
    private val minimumDurationMillis: Long,
    private val minimumFrames: Int,
) {
    private data class MatchingFrames(val startedAt: Long, var latestAt: Long, var count: Int)
    private val frames = mutableMapOf<GuidanceField, MatchingFrames>()

    fun stabilize(
        comparisons: List<AdvisoryComparison>,
        capturedAtEpochMillis: Long?,
    ): List<AdvisoryComparison> = comparisons.map { comparison ->
        if (comparison.status != GuidanceFieldStatus.MATCHED || capturedAtEpochMillis == null) {
            frames.remove(comparison.field)
            comparison
        } else {
            val previous = frames[comparison.field]
            val state = if (previous == null || capturedAtEpochMillis < previous.latestAt ||
                capturedAtEpochMillis - previous.latestAt > maximumAgeMillis) {
                MatchingFrames(capturedAtEpochMillis, capturedAtEpochMillis, FIRST_FRAME)
                    .also { frames[comparison.field] = it }
            } else {
                if (capturedAtEpochMillis > previous.latestAt) {
                    previous.latestAt = capturedAtEpochMillis
                    previous.count = (previous.count + NEXT_FRAME)
                        .coerceAtMost(minimumFrames)
                }
                previous
            }
            if (state.count >= minimumFrames &&
                state.latestAt - state.startedAt >= minimumDurationMillis
            ) comparison else comparison.copy(status = GuidanceFieldStatus.MISMATCHED)
        }
    }

    fun reset() = frames.clear()

    private companion object {
        const val FIRST_FRAME = 1
        const val NEXT_FRAME = 1
    }
}
