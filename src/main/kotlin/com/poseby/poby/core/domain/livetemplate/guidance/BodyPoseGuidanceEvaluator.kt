package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.*
import kotlin.math.abs

internal object BodyPoseGuidanceEvaluator {
    val fields = GuidanceField.entries.filterTo(linkedSetOf()) { it.isBodyPose }

    fun evaluate(template: LiveTemplate, observation: RealtimeGuidanceObservation): List<AdvisoryComparison> {
        val target = template.metadata.outline.bodyPose
        val live = observation.bodyPose
        val multiple = listOfNotNull(target?.personCount, live?.personCount,
            observation.facePose?.faceCount, template.metadata.outline.facePose?.faceCount).any { it > BodyPose.SINGLE_PERSON }
        if (template.metadata.personCount != BodyPose.SINGLE_PERSON || multiple) {
            return excluded(GuidanceFieldExclusionReason.NOT_OBSERVABLE)
        }
        if (target == null || target.version != BodyPose.VERSION || target.personCount != BodyPose.SINGLE_PERSON) {
            return excluded(GuidanceFieldExclusionReason.TEMPLATE_ESTIMATE_EXCLUDED)
        }
        val fresh = observation.bodyCapturedAtEpochMillis?.let {
            observation.observedAtEpochMillis - it in 0..BodyPoseTokens.MAX_OBSERVATION_AGE_MILLIS
        } == true
        val current = live?.takeIf { fresh && it.version == BodyPose.VERSION && it.personCount == BodyPose.SINGLE_PERSON }
        // Both images are already in display coordinates. Never accept the opposite arm.
        return compare(target, current)
    }

    private fun compare(target: BodyPose, current: BodyPose?): List<AdvisoryComparison> =
        arm(target.screenLeft, current?.screenLeft, left = true) +
            arm(target.screenRight, current?.screenRight, left = false)

    private fun arm(target: ArmPose?, current: ArmPose?, left: Boolean): List<AdvisoryComparison> {
        val side = if (left) "LEFT" else "RIGHT"
        fun action(name: String) = GuidanceAction.valueOf("${name}_${side}_ARM")
        fun compare(kind: String, goal: Double?, value: Double?, tolerance: Double,
                    increase: String, decrease: String, maximumOnly: Boolean = false): AdvisoryComparison {
            val field = GuidanceField.valueOf("BODY_${side}_$kind")
            if (goal == null) return AdvisoryComparison(field, null, GuidanceFieldStatus.EXCLUDED,
                GuidanceFieldExclusionReason.TEMPLATE_ESTIMATE_EXCLUDED)
            if (value == null) return AdvisoryComparison(field, GuidanceAction.ALIGN_BODY_POSE, GuidanceFieldStatus.PENDING)
            val delta = goal - value
            val matched = if (maximumOnly) value <= goal + tolerance else abs(delta) <= tolerance
            return AdvisoryComparison(field,
                if (matched) GuidanceAction.ALIGN_BODY_POSE else action(if (delta > 0) increase else decrease),
                if (matched) GuidanceFieldStatus.MATCHED else GuidanceFieldStatus.MISMATCHED)
        }
        val faceTarget = target?.faceDistance?.takeIf { it <= BodyPoseTokens.GUIDE_FACE_DISTANCE }
        val waistTarget = target?.waistDistance?.takeIf { it <= BodyPoseTokens.GUIDE_WAIST_DISTANCE }
        return listOf(
            compare("HEIGHT", target?.height, current?.height, BodyPoseTokens.HEIGHT_TOLERANCE, "RAISE", "LOWER"),
            compare("SPREAD", target?.spread, current?.spread, BodyPoseTokens.SPREAD_TOLERANCE, "SPREAD", "BRING_IN"),
            compare("ELBOW", target?.elbowAngle, current?.elbowAngle, BodyPoseTokens.ELBOW_TOLERANCE_DEGREES, "STRAIGHTEN", "BEND"),
            when {
                faceTarget != null -> compare("HAND", faceTarget, current?.faceDistance,
                    BodyPoseTokens.LIVE_PROXIMITY_MARGIN, "HAND_TO_FACE", "HAND_TO_FACE", maximumOnly = true)
                else -> compare("HAND", waistTarget, current?.waistDistance,
                    BodyPoseTokens.LIVE_PROXIMITY_MARGIN, "HAND_TO_WAIST", "HAND_TO_WAIST", maximumOnly = true)
            },
        )
    }
    private fun excluded(reason: GuidanceFieldExclusionReason) = fields.map {
        AdvisoryComparison(it, null, GuidanceFieldStatus.EXCLUDED, reason)
    }
}
