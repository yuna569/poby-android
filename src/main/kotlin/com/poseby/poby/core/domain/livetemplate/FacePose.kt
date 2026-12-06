package com.poseby.poby.core.domain.livetemplate

/** ML Kit Euler in upright image coordinates: right/up/counter-clockwise positive. */
data class FacePose(
    val faceCount: Int,
    val yaw: AngleDegrees? = null,
    val pitch: AngleDegrees? = null,
    val roll: AngleDegrees? = null,
    val version: String = VERSION,
) {
    init {
        require(faceCount >= NO_FACES)
        require(version.isNotBlank())
        require(faceCount == SINGLE_FACE || (yaw == null && pitch == null && roll == null))
    }
    fun forPreview(facing: CameraFacing): FacePose = if (facing == CameraFacing.REAR) this else copy(
        yaw = yaw?.let { AngleDegrees(-it.value) },
        roll = roll?.let { AngleDegrees(-it.value) },
    )
    companion object {
        const val VERSION = "mlkit-euler-accurate-display-v1"
        const val SINGLE_FACE = 1
        const val NO_FACES = 0
        const val STALE_MILLIS = 1_500L
        const val AXIS_TOLERANCE_DEGREES = 8.0
        const val PITCH_TOLERANCE_DEGREES = 12.0
    }
}
