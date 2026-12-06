package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.entities.BoundingBox
import com.poseby.poby.core.domain.livetemplate.AngleDegrees
import com.poseby.poby.core.domain.livetemplate.CameraFacing
import com.poseby.poby.core.domain.livetemplate.Confidence
import com.poseby.poby.core.domain.livetemplate.GuidanceAccuracyConfig
import com.poseby.poby.core.domain.livetemplate.GuidanceAccuracyField
import com.poseby.poby.core.domain.livetemplate.GuidanceAction
import com.poseby.poby.core.domain.livetemplate.GuidanceEligibility
import com.poseby.poby.core.domain.livetemplate.GuidanceField
import com.poseby.poby.core.domain.livetemplate.GuidanceFieldAssessment
import com.poseby.poby.core.domain.livetemplate.GuidanceFieldExclusionReason
import com.poseby.poby.core.domain.livetemplate.GuidanceFieldStatus
import com.poseby.poby.core.domain.livetemplate.GuidanceInstruction
import com.poseby.poby.core.domain.livetemplate.GuidanceParticipation
import com.poseby.poby.core.domain.livetemplate.LiveTemplate
import com.poseby.poby.core.domain.livetemplate.MetadataEstimate
import com.poseby.poby.core.domain.livetemplate.SubjectOutline
import com.poseby.poby.core.domain.livetemplate.SubjectSilhouette
import com.poseby.poby.core.domain.livetemplate.TemplateMetadata
import kotlin.math.abs
import com.poseby.poby.core.domain.livetemplate.FacePose

class RealtimeGuidanceEvaluator(
    private val config: RealtimeGuidanceConfig = RealtimeGuidanceConfig.BALANCED,
    private val accuracyConfig: GuidanceAccuracyConfig = GuidanceAccuracyConfig.BALANCED,
    private val pitchEvaluator: PitchGuidanceEvaluator = PitchGuidanceEvaluator(),
) {
    fun evaluate(
        template: LiveTemplate,
        observation: RealtimeGuidanceObservation,
        rollToleranceDegrees: Double = config.rollToleranceDegrees,
        compositionOnly: Boolean = false,
    ): GuidanceEvaluation = evaluateInternal(template, observation, rollToleranceDegrees, null, null, compositionOnly)

    internal fun evaluateStabilized(
        template: LiveTemplate,
        observation: RealtimeGuidanceObservation,
        rollToleranceDegrees: Double,
        expressionMatchStabilizer: AdvisoryMatchStabilizer,
        bodyMatchStabilizer: AdvisoryMatchStabilizer,
        compositionOnly: Boolean = false,
    ): GuidanceEvaluation = evaluateInternal(template, observation, rollToleranceDegrees, expressionMatchStabilizer, bodyMatchStabilizer, compositionOnly)

    private fun evaluateInternal(
        template: LiveTemplate,
        observation: RealtimeGuidanceObservation,
        rollToleranceDegrees: Double,
        expressionMatchStabilizer: AdvisoryMatchStabilizer?,
        bodyMatchStabilizer: AdvisoryMatchStabilizer?,
        compositionOnly: Boolean,
    ): GuidanceEvaluation {
        if (observation.isAnalyzerUnavailable) {
            expressionMatchStabilizer?.reset()
            bodyMatchStabilizer?.reset()
            return unavailableEvaluation(template)
        }

        val assessments = mutableListOf<GuidanceFieldAssessment>()
        val instructions = mutableListOf<GuidanceInstruction>()
        assessSubject(
            template = template,
            observation = observation,
            assessments = assessments,
            instructions = instructions,
        )
        assessAngles(
            metadata = template.metadata,
            observation = observation,
            rollToleranceDegrees = rollToleranceDegrees,
            assessments = assessments,
            instructions = instructions,
        )
        if (!compositionOnly) {
            assessFaceJaw(
                templateOutline = template.metadata.outline,
                observation = observation,
                assessments = assessments,
                instructions = instructions,
            )
            assessFacePose(
                templateOutline = template.metadata.outline,
                observation = observation,
                assessments = assessments,
                instructions = instructions,
            )

            val rawExpressions = FaceExpressionGuidanceEvaluator.evaluate(template, observation)
            val expressions = expressionMatchStabilizer?.stabilize(rawExpressions, observation.faceCapturedAtEpochMillis)
                ?: rawExpressions
            assessments += expressions.map { it.assessment }
            instructions += expressions.mapNotNull { it.instruction }

            val rawBody = BodyPoseGuidanceEvaluator.evaluate(template, observation)
            val body = bodyMatchStabilizer?.stabilize(rawBody, observation.bodyCapturedAtEpochMillis) ?: rawBody
            assessments += body.map { it.assessment }
            instructions += body.mapNotNull { it.instruction }
        }

        val subjectFieldsMatched = assessments
            .filter { it.field == GuidanceField.OUTLINE || it.field == GuidanceField.SUBJECT_SCALE }
            .all { it.status == GuidanceFieldStatus.MATCHED }
        val comparedFieldsMatched = assessments
            .filter { it.participation == GuidanceParticipation.READY_REQUIRED }
            .filter { it.status != GuidanceFieldStatus.EXCLUDED }
            .all { it.status == GuidanceFieldStatus.MATCHED }
        val allRequiredFieldsMatched = subjectFieldsMatched && comparedFieldsMatched

        return GuidanceEvaluation(
            fieldAssessments = assessments,
            instruction = GuidanceStagePolicy.select(template, assessments, instructions),
            candidateInstructions = instructions,
            allRequiredFieldsMatched = allRequiredFieldsMatched,
            analyzerUnavailable = false,
        )
    }

    private fun assessFacePose(
        templateOutline: SubjectOutline,
        observation: RealtimeGuidanceObservation,
        assessments: MutableList<GuidanceFieldAssessment>,
        instructions: MutableList<GuidanceInstruction>,
    ) {
        val target = templateOutline.facePose
        val current = observation.facePose
        val multiple = (target?.faceCount ?: 0) > FacePose.SINGLE_FACE || (current?.faceCount ?: 0) > FacePose.SINGLE_FACE
        if (multiple) {
            listOf(GuidanceField.FACE_YAW, GuidanceField.FACE_PITCH, GuidanceField.FACE_ROLL).forEach {
                assessments += excluded(it, GuidanceParticipation.READY_REQUIRED, GuidanceFieldExclusionReason.NOT_OBSERVABLE)
            }
            return
        }
        if (target == null) {
            assessFaceYaw(templateOutline, observation, assessments, instructions)
            return
        }
        val fresh = observation.faceCapturedAtEpochMillis?.let {
            observation.observedAtEpochMillis - it in 0..FacePose.STALE_MILLIS
        } == true
        val usable = current?.takeIf { fresh && it.faceCount == FacePose.SINGLE_FACE && it.version == FacePose.VERSION }
        data class Axis(val field: GuidanceField, val target: AngleDegrees?, val actual: AngleDegrees?, val tolerance: Double, val positive: GuidanceAction, val negative: GuidanceAction)
        val axes = listOf(
            Axis(GuidanceField.FACE_YAW, target.yaw, usable?.yaw, config.faceYawToleranceDegrees, GuidanceAction.TURN_FACE_RIGHT, GuidanceAction.TURN_FACE_LEFT),
            Axis(GuidanceField.FACE_PITCH, target.pitch, usable?.pitch, config.facePitchToleranceDegrees, GuidanceAction.RAISE_FACE, GuidanceAction.LOWER_FACE),
            Axis(GuidanceField.FACE_ROLL, target.roll, usable?.roll, config.faceRollToleranceDegrees, GuidanceAction.TILT_FACE_LEFT, GuidanceAction.TILT_FACE_RIGHT),
        )
        var largestError = Double.NEGATIVE_INFINITY
        var instruction: GuidanceInstruction? = null
        axes.forEach { axis ->
            if (axis.target == null || target.version != FacePose.VERSION) {
                assessments += excluded(axis.field, GuidanceParticipation.READY_REQUIRED, GuidanceFieldExclusionReason.TEMPLATE_ESTIMATE_EXCLUDED)
            } else if (axis.actual == null) {
                assessments += pending(axis.field, GuidanceParticipation.READY_REQUIRED)
            } else {
                val error = signedAngleDifference(axis.target.value, axis.actual.value)
                val matched = abs(error) <= axis.tolerance
                assessments += compared(axis.field, GuidanceParticipation.READY_REQUIRED, matched,
                    MATCHED_SCALE_RATIO - abs(error) / HALF_TURN_DEGREES,
                    normalizedGuidanceScore(abs(error), axis.tolerance))
                val relative = if (axis.tolerance == NO_ERROR) { if (matched) NO_ERROR else Double.POSITIVE_INFINITY } else abs(error) / axis.tolerance
                if (!matched && relative > largestError) {
                    largestError = relative
                    instruction = GuidanceInstruction(axis.field, if (error > NO_ERROR) axis.positive else axis.negative)
                }
            }
        }
        instruction?.let(instructions::add)
    }

    private fun assessFaceYaw(
        templateOutline: SubjectOutline,
        observation: RealtimeGuidanceObservation,
        assessments: MutableList<GuidanceFieldAssessment>,
        instructions: MutableList<GuidanceInstruction>,
    ) {
        val templateYaw = templateOutline.faceYaw ?: return
        when (val observedYaw = observation.faceYaw) {
            is RealtimeObservation.Observed -> {
                val signedError = signedAngleDifference(
                    targetDegrees = templateYaw.value,
                    observedDegrees = observedYaw.value.value,
                )
                val absoluteError = abs(signedError)
                val matched = absoluteError <= config.faceYawToleranceDegrees
                assessments += compared(
                    field = GuidanceField.FACE_YAW,
                    participation = GuidanceParticipation.READY_REQUIRED,
                    matched = matched,
                    score = MATCHED_SCALE_RATIO - absoluteError / HALF_TURN_DEGREES,
                    captureScore = normalizedGuidanceScore(absoluteError, config.faceYawToleranceDegrees),
                )
                if (!matched) {
                    instructions += GuidanceInstruction(
                        field = GuidanceField.FACE_YAW,
                        action = if (signedError > NO_ERROR) {
                            GuidanceAction.TURN_FACE_RIGHT
                        } else {
                            GuidanceAction.TURN_FACE_LEFT
                        },
                    )
                } else if (
                    templateOutline.faceJaw != null &&
                    observation.faceJaw !is RealtimeObservation.Observed
                ) {
                    instructions += GuidanceInstruction(
                        field = GuidanceField.FACE_ALIGNMENT,
                        action = GuidanceAction.ALIGN_FACE,
                    )
                }
            }

            RealtimeObservation.NotObserved,
            RealtimeObservation.Unavailable,
            -> {
                assessments += pending(
                    field = GuidanceField.FACE_YAW,
                    participation = GuidanceParticipation.READY_REQUIRED,
                )
            }
        }
    }

    private fun assessFaceJaw(
        templateOutline: SubjectOutline,
        observation: RealtimeGuidanceObservation,
        assessments: MutableList<GuidanceFieldAssessment>,
        instructions: MutableList<GuidanceInstruction>,
    ) {
        if (templateOutline.faceJaw == null) return
        if ((templateOutline.facePose?.faceCount ?: 0) > FacePose.SINGLE_FACE || (observation.facePose?.faceCount ?: 0) > FacePose.SINGLE_FACE) {
            assessments += excluded(GuidanceField.FACE_ALIGNMENT, GuidanceParticipation.READY_REQUIRED, GuidanceFieldExclusionReason.NOT_OBSERVABLE)
            return
        }

        val projectedTemplateJaw = SubjectOutlineProjector.projectFaceJaw(
            outline = templateOutline,
            cameraAspectRatio = observation.cameraAspectRatio,
        )
        if (projectedTemplateJaw == null) {
            assessments += pending(
                field = GuidanceField.FACE_ALIGNMENT,
                participation = GuidanceParticipation.READY_REQUIRED,
            )
            instructions += GuidanceInstruction(
                field = GuidanceField.FACE_ALIGNMENT,
                action = GuidanceAction.ALIGN_FACE,
            )
            return
        }

        when (val observedJaw = observation.faceJaw) {
            is RealtimeObservation.Observed -> {
                val match = FaceJawMatcher.compare(
                    templateJaw = projectedTemplateJaw,
                    observedJaw = observedJaw.value,
                    chinDistanceToleranceRatio = config.faceJawChinDistanceToleranceRatio,
                )
                assessments += compared(
                    field = GuidanceField.FACE_ALIGNMENT,
                    participation = GuidanceParticipation.READY_REQUIRED,
                    matched = match.matched,
                    score = match.score,
                    captureScore = normalizedGuidanceScore(match.chinDistanceRatio, config.faceJawChinDistanceToleranceRatio),
                )
                if (!match.matched) {
                    instructions += GuidanceInstruction(
                        field = GuidanceField.FACE_ALIGNMENT,
                        action = GuidanceAction.ALIGN_FACE,
                    )
                }
            }

            RealtimeObservation.NotObserved,
            RealtimeObservation.Unavailable,
            -> {
                assessments += pending(
                    field = GuidanceField.FACE_ALIGNMENT,
                    participation = GuidanceParticipation.READY_REQUIRED,
                )
                if (
                    templateOutline.faceYaw == null ||
                    observation.faceYaw !is RealtimeObservation.Observed
                ) {
                    instructions += GuidanceInstruction(
                        field = GuidanceField.FACE_ALIGNMENT,
                        action = GuidanceAction.ALIGN_FACE,
                    )
                }
            }
        }
    }

    private fun assessSubject(
        template: LiveTemplate,
        observation: RealtimeGuidanceObservation,
        assessments: MutableList<GuidanceFieldAssessment>,
        instructions: MutableList<GuidanceInstruction>,
    ) {
        when (val subject = observation.subjectBoundingBox) {
            is RealtimeObservation.Observed -> {
                val target = SubjectOutlineProjector.project(
                    outline = template.metadata.outline,
                    cameraAspectRatio = observation.cameraAspectRatio,
                )
                if (
                    target.width <= MIN_PROJECTED_SUBJECT_SIZE ||
                    target.height <= MIN_PROJECTED_SUBJECT_SIZE
                ) {
                    listOf(
                        GuidanceField.SUBJECT_SCALE,
                        GuidanceField.OUTLINE,
                    ).forEach { field ->
                        assessments += excluded(
                            field = field,
                            participation = GuidanceParticipation.READY_REQUIRED,
                            reason = GuidanceFieldExclusionReason.NOT_OBSERVABLE,
                        )
                    }
                    instructions += GuidanceInstruction(
                        field = GuidanceField.OUTLINE,
                        action = GuidanceAction.ALIGN_OUTLINE,
                    )
                    return
                }
                assessScale(
                    observed = subject.value,
                    stabilizedObservedHeight = observation.subjectHeightForScale,
                    target = target,
                    assessments = assessments,
                    instructions = instructions,
                )
                assessOutline(
                    observedBoundingBox = subject.value,
                    observedSilhouette = observation.subjectSilhouette,
                    templateOutline = template.metadata.outline,
                    projectedTarget = target,
                    cameraAspectRatio = observation.cameraAspectRatio,
                    cameraFacing = observation.cameraFacing,
                    assessments = assessments,
                    instructions = instructions,
                )
            }

            RealtimeObservation.NotObserved -> {
                assessments += excluded(
                    field = GuidanceField.SUBJECT_SCALE,
                    participation = GuidanceParticipation.READY_REQUIRED,
                    reason = GuidanceFieldExclusionReason.NOT_OBSERVABLE,
                )
                assessments += excluded(
                    field = GuidanceField.OUTLINE,
                    participation = GuidanceParticipation.READY_REQUIRED,
                    reason = GuidanceFieldExclusionReason.NOT_OBSERVABLE,
                )
                instructions += GuidanceInstruction(
                    field = GuidanceField.OUTLINE,
                    action = GuidanceAction.ALIGN_OUTLINE,
                )
            }

            RealtimeObservation.Unavailable -> Unit
        }
    }

    private fun assessScale(
        observed: BoundingBox,
        stabilizedObservedHeight: Double?,
        target: BoundingBox,
        assessments: MutableList<GuidanceFieldAssessment>,
        instructions: MutableList<GuidanceInstruction>,
    ) {
        val observedHeight = stabilizedObservedHeight ?: observed.height.toDouble()
        val scaleRatio = observedHeight / target.height.toDouble()
        val scaleError = abs(scaleRatio - MATCHED_SCALE_RATIO)
        val matched = scaleError <= config.subjectScaleToleranceFraction
        assessments += compared(
            field = GuidanceField.SUBJECT_SCALE,
            matched = matched,
            score = MATCHED_SCALE_RATIO - scaleError,
            captureScore = normalizedGuidanceScore(scaleError, config.subjectScaleToleranceFraction),
        )
        if (!matched) {
            instructions += GuidanceInstruction(
                field = GuidanceField.SUBJECT_SCALE,
                action = if (scaleRatio < MATCHED_SCALE_RATIO) {
                    GuidanceAction.MOVE_CLOSER
                } else {
                    GuidanceAction.MOVE_FARTHER
                },
            )
        }
    }

    private fun assessOutline(
        observedBoundingBox: BoundingBox,
        observedSilhouette: RealtimeObservation<SubjectSilhouette>,
        templateOutline: SubjectOutline,
        projectedTarget: BoundingBox,
        cameraAspectRatio: Double,
        cameraFacing: CameraFacing,
        assessments: MutableList<GuidanceFieldAssessment>,
        instructions: MutableList<GuidanceInstruction>,
    ) {
        val iou = when {
            templateOutline.silhouette == null ->
                BoundingBox.iou(observedBoundingBox, projectedTarget).toDouble()

            observedSilhouette is RealtimeObservation.Observed ->
                SubjectSilhouetteMatcher.intersectionOverUnion(
                    templateOutline = templateOutline,
                    observedSilhouette = observedSilhouette.value,
                    cameraAspectRatio = cameraAspectRatio,
                )

            observedSilhouette == RealtimeObservation.NotObserved -> {
                assessments += excluded(
                    field = GuidanceField.OUTLINE,
                    participation = GuidanceParticipation.READY_REQUIRED,
                    reason = GuidanceFieldExclusionReason.NOT_OBSERVABLE,
                )
                instructions += GuidanceInstruction(
                    field = GuidanceField.OUTLINE,
                    action = GuidanceAction.ALIGN_OUTLINE,
                )
                return
            }

            else -> {
                assessments += excluded(
                    field = GuidanceField.OUTLINE,
                    participation = GuidanceParticipation.READY_REQUIRED,
                    reason = GuidanceFieldExclusionReason.LIVE_OBSERVATION_EXCLUDED,
                )
                return
            }
        } ?: run {
            assessments += excluded(
                field = GuidanceField.OUTLINE,
                participation = GuidanceParticipation.READY_REQUIRED,
                reason = GuidanceFieldExclusionReason.NOT_OBSERVABLE,
            )
            return
        }
        val matched = iou >= config.outlineIouThreshold
        assessments += compared(
            field = GuidanceField.OUTLINE,
            matched = matched,
            score = iou,
            captureScore = normalizedGuidanceScore(MATCHED_SCALE_RATIO - iou, MATCHED_SCALE_RATIO - config.outlineIouThreshold),
        )
        if (!matched) {
            instructions += GuidanceInstruction(
                field = GuidanceField.OUTLINE,
                action = cameraMovementAction(
                    observed = observedBoundingBox,
                    target = projectedTarget,
                    cameraFacing = cameraFacing,
                ),
            )
        }
    }

    private fun cameraMovementAction(
        observed: BoundingBox,
        target: BoundingBox,
        cameraFacing: CameraFacing,
    ): GuidanceAction {
        val horizontalError = target.centerX - observed.centerX
        val verticalError = target.centerY - observed.centerY
        return when {
            abs(horizontalError) > abs(verticalError) && horizontalError > NO_ERROR ->
                when (cameraFacing) {
                    CameraFacing.REAR -> GuidanceAction.MOVE_LEFT
                    CameraFacing.FRONT -> GuidanceAction.MOVE_RIGHT
                }

            abs(horizontalError) > abs(verticalError) ->
                when (cameraFacing) {
                    CameraFacing.REAR -> GuidanceAction.MOVE_RIGHT
                    CameraFacing.FRONT -> GuidanceAction.MOVE_LEFT
                }

            verticalError > NO_ERROR ->
                GuidanceAction.MOVE_UP

            verticalError < NO_ERROR ->
                GuidanceAction.MOVE_DOWN

            else -> GuidanceAction.ALIGN_OUTLINE
        }
    }

    private fun assessAngles(
        metadata: TemplateMetadata,
        observation: RealtimeGuidanceObservation,
        rollToleranceDegrees: Double,
        assessments: MutableList<GuidanceFieldAssessment>,
        instructions: MutableList<GuidanceInstruction>,
    ) {
        when (metadata) {
            is TemplateMetadata.FullGuidance -> {
                val pitch = pitchEvaluator.evaluate(metadata.pitch, observation)
                assessments += pitch.assessment
                pitch.instruction?.let(instructions::add)
                if (!com.poseby.poby.core.domain.livetemplate.RollEstimateReuse.canReuse(metadata.roll)) {
                    assessments += excluded(GuidanceField.ROLL, GuidanceParticipation.READY_REQUIRED,
                        GuidanceFieldExclusionReason.TEMPLATE_ESTIMATE_EXCLUDED)
                    return
                }
                if (observation.pitchSensorStatus == PitchSensorStatus.UNSUPPORTED) {
                    assessments += excluded(GuidanceField.ROLL, GuidanceParticipation.READY_REQUIRED,
                        GuidanceFieldExclusionReason.UNSUPPORTED)
                    return
                }
                if (!observation.hasFreshPitch(com.poseby.poby.core.domain.livetemplate.PitchGuidanceConfig.DEFAULT) ||
                    observation.roll !is RealtimeObservation.Observed) {
                    assessments += GuidanceFieldAssessment(GuidanceField.ROLL, GuidanceParticipation.READY_REQUIRED,
                        GuidanceFieldStatus.PENDING)
                    return
                }
                assessAngle(
                    field = GuidanceField.ROLL,
                    accuracyField = GuidanceAccuracyField.ROLL,
                    estimate = metadata.roll,
                    observation = observation.roll.presentedRoll(observation.deviceOrientation),
                    toleranceDegrees = rollToleranceDegrees,
                    lowerAction = GuidanceAction.ROTATE_COUNTER_CLOCKWISE,
                    higherAction = GuidanceAction.ROTATE_CLOCKWISE,
                    requireEligibleTemplateEstimate = false,
                    participation = GuidanceParticipation.READY_REQUIRED,
                    assessments = assessments,
                    instructions = instructions,
                )
            }

            is TemplateMetadata.OutlineOnly -> {
                assessments += excluded(
                    field = GuidanceField.PITCH,
                    participation = GuidanceParticipation.GUIDANCE_ONLY,
                    reason = GuidanceFieldExclusionReason.OUTLINE_ONLY,
                )
                assessments += excluded(
                    field = GuidanceField.ROLL,
                    participation = GuidanceParticipation.GUIDANCE_ONLY,
                    reason = GuidanceFieldExclusionReason.OUTLINE_ONLY,
                )
            }
        }
    }

    private fun assessAngle(
        field: GuidanceField,
        accuracyField: GuidanceAccuracyField,
        estimate: MetadataEstimate<AngleDegrees>,
        observation: RealtimeObservation<AngleDegrees>,
        toleranceDegrees: Double,
        lowerAction: GuidanceAction,
        higherAction: GuidanceAction,
        requireEligibleTemplateEstimate: Boolean,
        participation: GuidanceParticipation,
        assessments: MutableList<GuidanceFieldAssessment>,
        instructions: MutableList<GuidanceInstruction>,
    ) {
        if (
            requireEligibleTemplateEstimate &&
            accuracyConfig.eligibility(accuracyField, estimate) !is GuidanceEligibility.Eligible
        ) {
            assessments += excluded(
                field = field,
                participation = participation,
                reason = GuidanceFieldExclusionReason.TEMPLATE_ESTIMATE_EXCLUDED,
            )
            return
        }
        when (observation) {
            is RealtimeObservation.Observed -> {
                val signedError = signedAngleDifference(
                    targetDegrees = estimate.value.value,
                    observedDegrees = observation.value.value,
                )
                val absoluteError = abs(signedError)
                val matched = absoluteError <= toleranceDegrees
                assessments += compared(
                    field = field,
                    participation = participation,
                    matched = matched,
                    score = MATCHED_SCALE_RATIO - absoluteError / HALF_TURN_DEGREES,
                    captureScore = normalizedGuidanceScore(absoluteError, toleranceDegrees),
                )
                if (!matched) {
                    instructions += GuidanceInstruction(
                        field = field,
                        action = if (signedError > NO_ERROR) higherAction else lowerAction,
                    )
                }
            }

            RealtimeObservation.NotObserved -> {
                assessments += excluded(
                    field = field,
                    participation = participation,
                    reason = GuidanceFieldExclusionReason.NOT_OBSERVABLE,
                )
            }

            RealtimeObservation.Unavailable -> {
                assessments += excluded(
                    field = field,
                    participation = participation,
                    reason = GuidanceFieldExclusionReason.LIVE_OBSERVATION_EXCLUDED,
                )
            }
        }
    }

    private fun unavailableEvaluation(template: LiveTemplate): GuidanceEvaluation {
        val fields = buildList {
            add(GuidanceField.OUTLINE to GuidanceParticipation.READY_REQUIRED)
            add(GuidanceField.SUBJECT_SCALE to GuidanceParticipation.READY_REQUIRED)
            (FaceExpressionGuidanceEvaluator.fields + BodyPoseGuidanceEvaluator.fields).forEach {
                add(it to GuidanceParticipation.GUIDANCE_ONLY)
            }
            if (template.metadata.outline.faceJaw != null) {
                add(GuidanceField.FACE_ALIGNMENT to GuidanceParticipation.READY_REQUIRED)
            }
            template.metadata.outline.facePose?.let { pose ->
                if (pose.pitch != null) add(GuidanceField.FACE_PITCH to GuidanceParticipation.READY_REQUIRED)
                if (pose.roll != null) add(GuidanceField.FACE_ROLL to GuidanceParticipation.READY_REQUIRED)
            }
            if (template.metadata.outline.faceYaw != null || template.metadata.outline.facePose?.yaw != null) {
                add(GuidanceField.FACE_YAW to GuidanceParticipation.READY_REQUIRED)
            }
            if (template.metadata is TemplateMetadata.FullGuidance) {
                add(GuidanceField.PITCH to GuidanceParticipation.READY_REQUIRED)
                add(GuidanceField.ROLL to GuidanceParticipation.READY_REQUIRED)
            }
        }
        return GuidanceEvaluation(
            fieldAssessments = fields.map { (field, participation) ->
                excluded(
                    field = field,
                    participation = participation,
                    reason = GuidanceFieldExclusionReason.LIVE_OBSERVATION_EXCLUDED,
                )
            },
            instruction = null,
            allRequiredFieldsMatched = false,
            analyzerUnavailable = true,
        )
    }

    private fun compared(
        field: GuidanceField,
        participation: GuidanceParticipation = GuidanceParticipation.READY_REQUIRED,
        matched: Boolean,
        score: Double,
        captureScore: Double? = null,
    ): GuidanceFieldAssessment = GuidanceFieldAssessment(
        field = field,
        participation = participation,
        status = if (matched) {
            GuidanceFieldStatus.MATCHED
        } else {
            GuidanceFieldStatus.MISMATCHED
        },
        matchScore = Confidence.of(score.coerceIn(CONFIDENCE_MIN, CONFIDENCE_MAX)),
        captureScore = captureScore?.let(Confidence::of),
    )

    private fun excluded(
        field: GuidanceField,
        participation: GuidanceParticipation,
        reason: GuidanceFieldExclusionReason,
    ): GuidanceFieldAssessment = GuidanceFieldAssessment(
        field = field,
        participation = participation,
        status = GuidanceFieldStatus.EXCLUDED,
        exclusionReason = reason,
    )

    private fun pending(
        field: GuidanceField,
        participation: GuidanceParticipation,
    ): GuidanceFieldAssessment = GuidanceFieldAssessment(
        field = field,
        participation = participation,
        status = GuidanceFieldStatus.PENDING,
    )

    private fun signedAngleDifference(
        targetDegrees: Double,
        observedDegrees: Double,
    ): Double {
        var difference = (targetDegrees - observedDegrees) % FULL_TURN_DEGREES
        if (difference > HALF_TURN_DEGREES) difference -= FULL_TURN_DEGREES
        if (difference <= -HALF_TURN_DEGREES) difference += FULL_TURN_DEGREES
        return difference
    }

    companion object {
        private const val MATCHED_SCALE_RATIO = 1.0
        private const val NO_ERROR = 0.0
        private const val FULL_TURN_DEGREES = 360.0
        private const val HALF_TURN_DEGREES = 180.0
        private const val CONFIDENCE_MIN = 0.0
        private const val CONFIDENCE_MAX = 1.0
        private const val MIN_PROJECTED_SUBJECT_SIZE = 0f
    }
}

/**
 * 센서 roll은 세로 화면 축 기준(시계 방향 양수)이라 기기를 눕히면 ±90°가 된다. 분석 프레임은
 * 저장·가이드의 회전 잠금과 무관하게 실제 기기 방향을 사용한다.
 * [PhysicalDeviceOrientation.presentationDegrees]를 더해 사용자 기준의 작은 기울기로 바꾼다.
 * 잠금 방향을 대신 사용하면 가로 촬영을 약 90°의 수평 오차로 잘못 판정한다.
 */
fun RealtimeObservation<AngleDegrees>.presentedRoll(
    deviceOrientation: PhysicalDeviceOrientation,
): RealtimeObservation<AngleDegrees> {
    if (deviceOrientation == PhysicalDeviceOrientation.PORTRAIT) return this
    val observed = this as? RealtimeObservation.Observed ?: return this
    return RealtimeObservation.Observed(
        AngleDegrees(
            deviceOrientation.relativeRoll(observed.value.value),
        ),
    )
}
