package com.poseby.poby.core.domain.livetemplate.extraction

import com.poseby.poby.core.domain.livetemplate.BodyPoseTokens
import com.poseby.poby.core.domain.livetemplate.guidance.*

/** Keep confidence-qualified coordinates even outside the image. Missing is not cropped. */
object CaptureBodyGeometryExtractor {
    private val joints = mapOf("nose" to 0, "left_shoulder" to 11, "right_shoulder" to 12,
        "left_hip" to 23, "right_hip" to 24, "left_ankle" to 27, "right_ankle" to 28)
    private val torsoKeys = listOf("left_shoulder", "right_shoulder", "left_hip", "right_hip")
    fun extract(poses: List<PoseObservation>): CaptureGeometry? {
        val pose = poses.singleOrNull() ?: return null
        val points = joints.mapNotNull { (name, index) -> pose.landmarks.getOrNull(index)?.takeIf {
            minOf(it.visibility.value, it.presence.value) >= BodyPoseTokens.MIN_JOINT_CONFIDENCE
        }?.let { name to CapturePoint(it.x, it.y) } }.toMap()
        val torso = torsoKeys.mapNotNull(points::get).takeIf { it.size == torsoKeys.size }?.let {
            val left = it.minOf { p -> p.x }; val right = it.maxOf { p -> p.x }
            val top = it.minOf { p -> p.y }; val bottom = it.maxOf { p -> p.y }
            if (right > left && bottom > top) CaptureRegion(left, top, right, bottom) else null
        }
        return CaptureGeometry(torso = torso, points = points)
    }
}
