package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.PitchDirection
import com.poseby.poby.core.domain.livetemplate.PitchDirectionClassifier
import com.poseby.poby.core.domain.livetemplate.PitchGuidanceConfig

class PitchDirectionStabilizer(
    private val config: PitchGuidanceConfig = PitchGuidanceConfig.DEFAULT,
) {
    private var previous: PitchDirection? = null
    private val classifier = PitchDirectionClassifier(config)

    fun reset() {
        previous = null
    }

    fun onDegrees(degrees: Double): PitchDirection {
        val classified = classifier.classify(degrees)
        val outer = config.levelBoundaryDegrees + config.directionHysteresisDegrees
        val inner = config.levelBoundaryDegrees - config.directionHysteresisDegrees
        val result = when (previous) {
            null -> classified
            PitchDirection.LEVEL -> when {
                degrees < -outer -> PitchDirection.UPWARD
                degrees > outer -> PitchDirection.DOWNWARD
                else -> PitchDirection.LEVEL
            }
            PitchDirection.UPWARD -> when {
                degrees > outer -> PitchDirection.DOWNWARD
                degrees >= -inner -> PitchDirection.LEVEL
                else -> PitchDirection.UPWARD
            }
            PitchDirection.DOWNWARD -> when {
                degrees < -outer -> PitchDirection.UPWARD
                degrees <= inner -> PitchDirection.LEVEL
                else -> PitchDirection.DOWNWARD
            }
        }
        previous = result
        return result
    }
}
