package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.*

/** Evaluate every field, but direct the user through camera orientation, composition, then face. */
internal object GuidanceStagePolicy {
    fun select(
        template: LiveTemplate,
        assessments: List<GuidanceFieldAssessment>,
        candidates: List<GuidanceInstruction>,
    ): GuidanceInstruction? = candidates.minByOrNull { instruction ->
        val participation = assessments.singleOrNull { it.field == instruction.field }?.participation
        when {
            instruction.field in BodyPoseGuidanceEvaluator.fields -> Stage.BODY_POSE
            instruction.field in FaceExpressionGuidanceEvaluator.fields -> Stage.EXPRESSION
            participation == GuidanceParticipation.GUIDANCE_ONLY -> Stage.OPTIONAL
            instruction.field == GuidanceField.PITCH -> Stage.CAMERA
            instruction.field == GuidanceField.ROLL && eligibleRoll(template) -> Stage.CAMERA
            instruction.field == GuidanceField.SUBJECT_SCALE -> Stage.SCALE
            instruction.field == GuidanceField.OUTLINE -> Stage.POSITION
            instruction.field == GuidanceField.ROLL -> Stage.LEGACY_ROLL
            instruction.field == GuidanceField.FACE_ALIGNMENT -> Stage.FACE_POSITION
            else -> Stage.FACE_ANGLE
        }
    }

    fun eligibleRoll(template: LiveTemplate): Boolean =
        RollEstimateReuse.canReuse((template.metadata as? TemplateMetadata.FullGuidance)?.roll)

    private enum class Stage { CAMERA, SCALE, POSITION, LEGACY_ROLL, FACE_POSITION, FACE_ANGLE, OPTIONAL, EXPRESSION, BODY_POSE }
}
