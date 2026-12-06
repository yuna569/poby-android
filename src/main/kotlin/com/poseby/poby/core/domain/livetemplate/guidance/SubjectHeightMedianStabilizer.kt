package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.entities.BoundingBox

/**
 * Reduces segmentation bbox jitter for distance guidance without changing the bbox used by
 * outline alignment.
 */
class SubjectHeightMedianStabilizer(
    private val windowSize: Int,
) {
    private val heights = ArrayDeque<Double>(windowSize)

    init {
        require(
            windowSize >= MIN_WINDOW_SIZE &&
                windowSize % WINDOW_DIVISOR == ODD_REMAINDER,
        ) {
            "Median window must be a positive odd number."
        }
    }

    fun onObservation(observation: RealtimeObservation<BoundingBox>): Double? =
        when (observation) {
            is RealtimeObservation.Observed -> {
                if (heights.size == windowSize) heights.removeFirst()
                heights.addLast(observation.value.height.toDouble())
                heights.median()
            }

            RealtimeObservation.NotObserved,
            RealtimeObservation.Unavailable,
            -> {
                reset()
                null
            }
        }

    fun reset() {
        heights.clear()
    }

    private fun Collection<Double>.median(): Double {
        val sorted = sorted()
        val middle = sorted.size / MEDIAN_DIVISOR
        return if (sorted.size % MEDIAN_DIVISOR == ODD_REMAINDER) {
            sorted[middle]
        } else {
            (sorted[middle - 1] + sorted[middle]) / MEDIAN_DIVISOR
        }
    }

    companion object {
        private const val MIN_WINDOW_SIZE = 1
        private const val WINDOW_DIVISOR = 2
        private const val MEDIAN_DIVISOR = 2
        private const val ODD_REMAINDER = 1
    }
}
