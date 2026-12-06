package com.poseby.poby.core.domain.livetemplate.extraction

import com.poseby.poby.core.domain.livetemplate.*
import kotlin.math.*

/** Shared still/live geometry. Aspect ratio correction precedes every angle and distance. */
object BodyPoseFeatureExtractor {
    fun extract(poses: List<PoseObservation>, faceCount: Int, aspectRatio: Double): BodyPose {
        require(aspectRatio.isFinite() && aspectRatio > 0)
        val count = maxOf(poses.size, faceCount)
        if (count != BodyPose.SINGLE_PERSON) return BodyPose(count)
        val landmarks = poses.singleOrNull()?.landmarks ?: return BodyPose(count)
        fun point(index: Int): Point? = landmarks.getOrNull(index)?.takeIf {
            minOf(it.visibility.value, it.presence.value) >= BodyPoseTokens.MIN_JOINT_CONFIDENCE &&
                it.x in BodyPoseTokens.BORDER_MARGIN..(1 - BodyPoseTokens.BORDER_MARGIN) &&
                it.y in BodyPoseTokens.BORDER_MARGIN..(1 - BodyPoseTokens.BORDER_MARGIN)
        }?.let { Point(it.x * aspectRatio, it.y) }
        val leftShoulder = point(LEFT_SHOULDER) ?: return BodyPose(count)
        val rightShoulder = point(RIGHT_SHOULDER) ?: return BodyPose(count)
        val width = (leftShoulder - rightShoulder).length
        if (width < BodyPoseTokens.MIN_SHOULDER_WIDTH) return BodyPose(count)
        val nose = point(NOSE)
        fun arm(shoulder: Point, other: Point, elbowIndex: Int, wristIndex: Int, hipIndex: Int): ArmPose {
            val outward = (shoulder - other) / width
            // Consistent image-up perpendicular, independent of the detector's anatomical side.
            val upward = Point(outward.y, -outward.x).let { if (it.y > 0) it * -1.0 else it }
            val elbow = point(elbowIndex)
            val wrist = point(wristIndex)
            val bend = if (elbow != null && wrist != null) {
                val upper = shoulder - elbow
                val lower = wrist - elbow
                if (minOf(upper.length, lower.length) / width < BodyPoseTokens.MIN_SEGMENT_TO_SHOULDER_RATIO) null
                else Math.toDegrees(acos((upper.dot(lower) / (upper.length * lower.length)).coerceIn(-1.0, 1.0)))
            } else null
            return ArmPose(
                height = wrist?.let { (it - shoulder).dot(upward) / width },
                spread = elbow?.let { (it - shoulder).dot(outward) / width },
                elbowAngle = bend,
                faceDistance = wrist?.let { w -> nose?.let { (w - it).length / width } },
                waistDistance = wrist?.let { w -> point(hipIndex)?.let { (w - it).length / width } },
            )
        }
        val left = arm(leftShoulder, rightShoulder, LEFT_ELBOW, LEFT_WRIST, LEFT_HIP)
        val right = arm(rightShoulder, leftShoulder, RIGHT_ELBOW, RIGHT_WRIST, RIGHT_HIP)
        return if (leftShoulder.x < rightShoulder.x) BodyPose(count, left, right) else BodyPose(count, right, left)
    }
    private data class Point(val x: Double, val y: Double) {
        val length get() = hypot(x, y)
        operator fun minus(other: Point) = Point(x - other.x, y - other.y)
        operator fun div(scale: Double) = Point(x / scale, y / scale)
        operator fun times(scale: Double) = Point(x * scale, y * scale)
        fun dot(other: Point) = x * other.x + y * other.y
    }
    private const val NOSE = 0
    private const val LEFT_SHOULDER = 11
    private const val RIGHT_SHOULDER = 12
    private const val LEFT_ELBOW = 13
    private const val RIGHT_ELBOW = 14
    private const val LEFT_WRIST = 15
    private const val RIGHT_WRIST = 16
    private const val LEFT_HIP = 23
    private const val RIGHT_HIP = 24
}
