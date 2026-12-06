package com.poseby.poby.core.domain.livetemplate

/** Body-relative features in upright image coordinates. Sides refer to the displayed image. */
data class BodyPose(
    val personCount: Int,
    val screenLeft: ArmPose? = null,
    val screenRight: ArmPose? = null,
    val version: String = VERSION,
) {
    init {
        require(personCount >= 0 && version.isNotBlank())
        require(personCount == SINGLE_PERSON || screenLeft == null && screenRight == null)
    }
    val hasGuidanceTarget: Boolean
        get() = personCount == SINGLE_PERSON && version == VERSION &&
            listOfNotNull(screenLeft, screenRight).any { it.hasGuidanceTarget }

    fun mirrored() = copy(screenLeft = screenRight, screenRight = screenLeft)
    companion object {
        const val SINGLE_PERSON = 1
        const val VERSION = "mediapipe-lite-upper-body-v1"
    }
}

/** Distances are in shoulder widths; bend is the projected elbow angle, not a 3D measurement. */
data class ArmPose(
    val height: Double? = null,
    val spread: Double? = null,
    val elbowAngle: Double? = null,
    val faceDistance: Double? = null,
    val waistDistance: Double? = null,
) {
    internal val hasGuidanceTarget: Boolean
        get() = height != null || spread != null || elbowAngle != null ||
            faceDistance?.let { it <= BodyPoseTokens.GUIDE_FACE_DISTANCE } == true ||
            waistDistance?.let { it <= BodyPoseTokens.GUIDE_WAIST_DISTANCE } == true

    init {
        require(listOf(height, spread, elbowAngle, faceDistance, waistDistance).all { it == null || it.isFinite() })
        require(elbowAngle == null || elbowAngle in 0.0..180.0)
        require(listOf(faceDistance, waistDistance).all { it == null || it >= 0.0 })
    }
}

/** Initial conservative tuning, not validated accuracy guarantees. */
object BodyPoseTokens {
    const val MIN_JOINT_CONFIDENCE = 0.65
    const val BORDER_MARGIN = 0.015
    const val MIN_SHOULDER_WIDTH = 0.07
    const val MIN_SEGMENT_TO_SHOULDER_RATIO = 0.2
    const val HEIGHT_TOLERANCE = 0.35
    const val SPREAD_TOLERANCE = 0.3
    const val ELBOW_TOLERANCE_DEGREES = 20.0
    const val GUIDE_FACE_DISTANCE = 0.8
    const val GUIDE_WAIST_DISTANCE = 0.65
    const val LIVE_PROXIMITY_MARGIN = 0.25
    const val MAX_OBSERVATION_AGE_MILLIS = 1_500L
    const val MINIMUM_MATCH_DURATION_MILLIS = 300L
    const val MINIMUM_DISTINCT_MATCH_FRAMES = 2
}
