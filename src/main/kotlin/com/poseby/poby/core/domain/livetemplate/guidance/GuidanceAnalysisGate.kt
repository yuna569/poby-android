package com.poseby.poby.core.domain.livetemplate.guidance

class GuidanceAnalysisGate(
    private val intervalMillis: Long,
) {
    private var lastStartedAtEpochMillis: Long? = null
    private var analysisInFlight = false

    init {
        require(intervalMillis >= MIN_INTERVAL_MILLIS) {
            "Analysis interval must not be negative."
        }
    }

    @Synchronized
    fun tryStart(atEpochMillis: Long): Boolean {
        require(atEpochMillis >= MIN_EPOCH_MILLIS) {
            "Analysis timestamp must not be negative."
        }
        val lastStartedAt = lastStartedAtEpochMillis
        val intervalElapsed = lastStartedAt == null ||
            (
                atEpochMillis >= lastStartedAt &&
                    atEpochMillis - lastStartedAt >= intervalMillis
                )
        if (analysisInFlight || !intervalElapsed) return false

        analysisInFlight = true
        lastStartedAtEpochMillis = atEpochMillis
        return true
    }

    @Synchronized
    fun finish() {
        analysisInFlight = false
    }

    @Synchronized
    fun reset() {
        lastStartedAtEpochMillis = null
        analysisInFlight = false
    }

    companion object {
        private const val MIN_INTERVAL_MILLIS = 0L
        private const val MIN_EPOCH_MILLIS = 0L
    }
}
