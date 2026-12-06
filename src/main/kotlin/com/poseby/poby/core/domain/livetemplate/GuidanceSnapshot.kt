package com.poseby.poby.core.domain.livetemplate

enum class GuidanceField {
    OUTLINE,
    FACE_YAW,
    FACE_PITCH,
    FACE_ROLL,
    FACE_ALIGNMENT,
    EXPRESSION_EYES,
    EXPRESSION_SMILE,
    EXPRESSION_MOUTH,
    BODY_LEFT_HEIGHT,
    BODY_LEFT_SPREAD,
    BODY_LEFT_ELBOW,
    BODY_LEFT_HAND,
    BODY_RIGHT_HEIGHT,
    BODY_RIGHT_SPREAD,
    BODY_RIGHT_ELBOW,
    BODY_RIGHT_HAND,

    PITCH,
    ROLL,
    HORIZONTAL_FIELD_OF_VIEW,
    VERTICAL_FIELD_OF_VIEW,
    SUBJECT_SCALE,
    SUBJECT_DISTANCE,
    CAMERA_FACING,
    LENS_CLASS;

    val isBodyPose: Boolean
        get() = name.startsWith("BODY_")

    val isExpression: Boolean
        get() = this == EXPRESSION_EYES || this == EXPRESSION_SMILE || this == EXPRESSION_MOUTH
}

enum class GuidanceReadiness {
    NO_TEMPLATE,
    ANALYZING,
    NOT_READY,
    READY,
    UNAVAILABLE,
}

enum class GuidanceParticipation {
    READY_REQUIRED,
    GUIDANCE_ONLY,
    STORED_ONLY,
}

enum class GuidanceFieldStatus {
    PENDING,
    MATCHED,
    MISMATCHED,
    EXCLUDED,
}

enum class GuidanceFieldExclusionReason {
    TEMPLATE_ESTIMATE_EXCLUDED,
    LIVE_OBSERVATION_EXCLUDED,
    NOT_OBSERVABLE,
    NO_POLICY,
    OUTLINE_ONLY,
    UNSUPPORTED,
}

data class GuidanceFieldAssessment(
    val field: GuidanceField,
    val participation: GuidanceParticipation,
    val status: GuidanceFieldStatus,
    val matchScore: Confidence? = null,
    val exclusionReason: GuidanceFieldExclusionReason? = null,
    /** Instantaneous similarity normalized by this field's tolerance; separate from feedback. */
    val captureScore: Confidence? = null,
) {
    init {
        val isStoredOnlyField = field in STORED_ONLY_FIELDS
        require(!isStoredOnlyField || participation == GuidanceParticipation.STORED_ONLY) {
            "Stored-only fields must not participate in guidance or readiness."
        }
        val isCompared =
            status == GuidanceFieldStatus.MATCHED || status == GuidanceFieldStatus.MISMATCHED
        require(!isStoredOnlyField || !isCompared) {
            "Stored-only fields must not be compared."
        }
        require(!isCompared || matchScore != null) {
            "Compared fields require a match score."
        }
        require(isCompared || matchScore == null) {
            "Only compared fields can have a match score."
        }
        require(status != GuidanceFieldStatus.EXCLUDED || exclusionReason != null) {
            "Excluded fields require an exclusion reason."
        }
        require(status == GuidanceFieldStatus.EXCLUDED || exclusionReason == null) {
            "Only excluded fields can have an exclusion reason."
        }
    }

    companion object {
        private val STORED_ONLY_FIELDS = setOf(
            GuidanceField.HORIZONTAL_FIELD_OF_VIEW,
            GuidanceField.VERTICAL_FIELD_OF_VIEW,
            GuidanceField.SUBJECT_DISTANCE,
            GuidanceField.LENS_CLASS,
        )
    }
}

enum class GuidanceAction {
    MOVE_LEFT,
    MOVE_RIGHT,
    MOVE_UP,
    MOVE_DOWN,
    MOVE_CLOSER,
    MOVE_FARTHER,
    TILT_UP,
    TILT_DOWN,
    ROTATE_CLOCKWISE,
    ROTATE_COUNTER_CLOCKWISE,
    SWITCH_TO_FRONT_CAMERA,
    SWITCH_TO_REAR_CAMERA,
    ALIGN_OUTLINE,
    TURN_FACE_LEFT,
    TURN_FACE_RIGHT,
    RAISE_FACE,
    LOWER_FACE,
    TILT_FACE_LEFT,
    TILT_FACE_RIGHT,
    ALIGN_FACE,
    WINK,
    CLOSE_EYES,
    SMILE,
    OPEN_MOUTH,
    ALIGN_BODY_POSE,
    RAISE_LEFT_ARM,
    LOWER_LEFT_ARM,
    SPREAD_LEFT_ARM,
    BRING_IN_LEFT_ARM,
    BEND_LEFT_ARM,
    STRAIGHTEN_LEFT_ARM,
    HAND_TO_FACE_LEFT_ARM,
    HAND_TO_WAIST_LEFT_ARM,
    RAISE_RIGHT_ARM,
    LOWER_RIGHT_ARM,
    SPREAD_RIGHT_ARM,
    BRING_IN_RIGHT_ARM,
    BEND_RIGHT_ARM,
    STRAIGHTEN_RIGHT_ARM,
    HAND_TO_FACE_RIGHT_ARM,
    HAND_TO_WAIST_RIGHT_ARM,

}

data class GuidanceInstruction(
    val field: GuidanceField,
    val action: GuidanceAction,
) {
    init {
        require(
            action !in SUBJECT_SCALE_ACTIONS ||
                field == GuidanceField.SUBJECT_SCALE,
        ) {
            "Move-closer and move-farther instructions must use subject scale."
        }
    }

    companion object {
        private val SUBJECT_SCALE_ACTIONS = setOf(
            GuidanceAction.MOVE_CLOSER,
            GuidanceAction.MOVE_FARTHER,
        )
    }
}

data class GuidanceSnapshot(
    val templateId: TemplateId?,
    val guidanceMode: TemplateGuidanceMode?,
    val readiness: GuidanceReadiness,
    val instruction: GuidanceInstruction?,
    val fieldAssessments: List<GuidanceFieldAssessment>,
    val observedAtEpochMillis: Long,
    /** Increments only when the currently displayed continuous adjustment measurably improves. */
    val guidanceImprovementSequence: Long = NO_GUIDANCE_IMPROVEMENT,
    /** Increments when a satisfied instruction is replaced by its next instruction or Ready. */
    val guidanceCompletionSequence: Long = NO_GUIDANCE_COMPLETION,
    val candidateInstructions: List<GuidanceInstruction> = emptyList(),
) {
    val isReady: Boolean
        get() = readiness == GuidanceReadiness.READY

    val isCaptureReady: Boolean
        get() = isReady &&
            (instruction == null || fieldAssessments.singleOrNull {
                it.field == instruction.field
            }?.participation == GuidanceParticipation.GUIDANCE_ONLY) &&
            fieldAssessments
                .filter { it.participation == GuidanceParticipation.READY_REQUIRED }
                .filter { it.status != GuidanceFieldStatus.EXCLUDED }
                .all { it.status == GuidanceFieldStatus.MATCHED }

    init {
        require(observedAtEpochMillis >= MIN_EPOCH_MILLIS) {
            "observedAtEpochMillis must not be negative."
        }
        require(guidanceImprovementSequence >= NO_GUIDANCE_IMPROVEMENT) {
            "Guidance improvement sequence must not be negative."
        }
        require(guidanceCompletionSequence >= NO_GUIDANCE_COMPLETION) {
            "Guidance completion sequence must not be negative."
        }
        require(templateId != null || readiness == GuidanceReadiness.NO_TEMPLATE) {
            "A snapshot without a template must use NO_TEMPLATE readiness."
        }
        require(templateId == null || readiness != GuidanceReadiness.NO_TEMPLATE) {
            "NO_TEMPLATE readiness must not reference a template."
        }
        require(templateId != null || guidanceMode == null) {
            "A snapshot without a template must not have a guidance mode."
        }
        require(templateId == null || guidanceMode != null) {
            "A snapshot with a template requires a guidance mode."
        }
        require(templateId != null || instruction == null) {
            "A snapshot without a template must not contain an instruction."
        }
        val instructionAssessment = instruction?.let { currentInstruction ->
            fieldAssessments.singleOrNull { it.field == currentInstruction.field }
        }
        require(
            readiness != GuidanceReadiness.READY ||
                instruction == null ||
                instructionAssessment?.allowsOptionalInstruction(allowResolvedAdvisory = true) == true,
        ) {
            "A ready snapshot can only contain eligible guidance-only advice."
        }
        require(fieldAssessments.distinctBy { it.field }.size == fieldAssessments.size) {
            "Each guidance field can be assessed only once."
        }
    }

    companion object {
        private const val MIN_EPOCH_MILLIS = 0L
        private const val NO_GUIDANCE_IMPROVEMENT = 0L
        private const val NO_GUIDANCE_COMPLETION = 0L
    }
}

/** A known expression/body target stays actionable while live measurement or transition is pending. */
internal fun GuidanceFieldAssessment.allowsOptionalInstruction(
    allowResolvedAdvisory: Boolean = false,
): Boolean = participation == GuidanceParticipation.GUIDANCE_ONLY &&
    (status == GuidanceFieldStatus.MISMATCHED ||
        (field.isExpression || field.isBodyPose) && (status == GuidanceFieldStatus.PENDING ||
            allowResolvedAdvisory && status == GuidanceFieldStatus.MATCHED))
