package com.poseby.poby.core.domain.livetemplate.extraction

import com.poseby.poby.core.domain.livetemplate.BodyRegion
import com.poseby.poby.core.domain.livetemplate.Confidence

data class BodyCropDetectionConfig(
    val borderMargin: Double,
    val minimumLandmarkObservability: Confidence,
) {
    init {
        require(borderMargin in NORMALIZED_RANGE) {
            "Crop border margin must be between 0 and 1."
        }
    }

    companion object {
        private val NORMALIZED_RANGE = 0.0..1.0
    }
}

class BodyCropDetector(
    private val config: BodyCropDetectionConfig,
) {
    fun detect(pose: PoseObservation): Set<BodyRegion> =
        REGION_LANDMARKS.mapNotNullTo(mutableSetOf()) { (region, indices) ->
            val landmarks = indices.mapNotNull(pose.landmarks::getOrNull)
            val observable = landmarks.filter { landmark ->
                minOf(landmark.visibility.value, landmark.presence.value) >=
                    config.minimumLandmarkObservability.value
            }
            if (
                observable.isEmpty() ||
                observable.any { landmark -> landmark.isAtRelevantBorder(region) }
            ) {
                region
            } else {
                null
            }
        }

    private fun NormalizedLandmarkObservation.isAtRelevantBorder(
        region: BodyRegion,
    ): Boolean = when (region) {
        BodyRegion.HEAD,
        BodyRegion.FACE,
        -> y <= config.borderMargin

        BodyRegion.LEFT_FOOT,
        BodyRegion.RIGHT_FOOT,
        -> y >= NORMALIZED_MAX - config.borderMargin

        BodyRegion.LEFT_SHOULDER,
        BodyRegion.RIGHT_SHOULDER,
        BodyRegion.LEFT_HIP,
        BodyRegion.RIGHT_HIP,
        -> x <= config.borderMargin ||
            x >= NORMALIZED_MAX - config.borderMargin
    }

    companion object {
        private const val NORMALIZED_MAX = 1.0

        private val REGION_LANDMARKS = mapOf(
            BodyRegion.HEAD to (NOSE_INDEX..RIGHT_MOUTH_INDEX).toList(),
            BodyRegion.FACE to (NOSE_INDEX..RIGHT_MOUTH_INDEX).toList(),
            BodyRegion.LEFT_SHOULDER to listOf(LEFT_SHOULDER_INDEX),
            BodyRegion.RIGHT_SHOULDER to listOf(RIGHT_SHOULDER_INDEX),
            BodyRegion.LEFT_HIP to listOf(LEFT_HIP_INDEX),
            BodyRegion.RIGHT_HIP to listOf(RIGHT_HIP_INDEX),
            BodyRegion.LEFT_FOOT to listOf(
                LEFT_ANKLE_INDEX,
                LEFT_HEEL_INDEX,
                LEFT_FOOT_INDEX,
            ),
            BodyRegion.RIGHT_FOOT to listOf(
                RIGHT_ANKLE_INDEX,
                RIGHT_HEEL_INDEX,
                RIGHT_FOOT_INDEX,
            ),
        )

        private const val NOSE_INDEX = 0
        private const val RIGHT_MOUTH_INDEX = 10
        private const val LEFT_SHOULDER_INDEX = 11
        private const val RIGHT_SHOULDER_INDEX = 12
        private const val LEFT_HIP_INDEX = 23
        private const val RIGHT_HIP_INDEX = 24
        private const val LEFT_ANKLE_INDEX = 27
        private const val RIGHT_ANKLE_INDEX = 28
        private const val LEFT_HEEL_INDEX = 29
        private const val RIGHT_HEEL_INDEX = 30
        private const val LEFT_FOOT_INDEX = 31
        private const val RIGHT_FOOT_INDEX = 32
    }
}
