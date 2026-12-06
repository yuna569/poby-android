package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.BodyPoseTokens
import com.poseby.poby.core.domain.livetemplate.GuidanceAction
import com.poseby.poby.core.domain.livetemplate.allowsOptionalInstruction
import com.poseby.poby.core.domain.livetemplate.GuidanceFieldStatus
import com.poseby.poby.core.domain.livetemplate.GuidanceField
import com.poseby.poby.core.domain.livetemplate.CameraFacing
import com.poseby.poby.core.domain.livetemplate.GuidanceInstruction
import com.poseby.poby.core.domain.livetemplate.GuidanceParticipation
import com.poseby.poby.core.domain.livetemplate.GuidanceReadiness
import com.poseby.poby.core.domain.livetemplate.GuidanceSnapshot
import com.poseby.poby.core.domain.livetemplate.LiveTemplate
import com.poseby.poby.core.domain.livetemplate.PitchGuidanceConfig

class RealtimeGuidanceSession(
    private val config: RealtimeGuidanceConfig = RealtimeGuidanceConfig.BALANCED,
    evaluator: RealtimeGuidanceEvaluator? = null,
    private val pitchConfig: PitchGuidanceConfig = PitchGuidanceConfig.DEFAULT,
) {
    private val evaluator = evaluator ?: RealtimeGuidanceEvaluator(
        config = config,
        pitchEvaluator = PitchGuidanceEvaluator(pitchConfig),
    )
    private val analysisGate = GuidanceAnalysisGate(config.analysisIntervalMillis)
    private var selectedTemplate: LiveTemplate? = null
    private var readinessStateMachine = newReadinessStateMachine()
    private var instructionStabilizer = newInstructionStabilizer()
    private var improvementTracker = newImprovementTracker()
    private var guidanceImprovementSequence = NO_GUIDANCE_IMPROVEMENT
    private var guidanceCompletionSequence = NO_GUIDANCE_COMPLETION
    private var subjectHeightStabilizer = newSubjectHeightStabilizer()
    private var lastDeviceOrientation: PhysicalDeviceOrientation? = null
    private var lastCompositionOnly = false
    private var lastCameraFacing: CameraFacing? = null
    private var rollAlignedSamples = 0
    private var rollAligned = false
    private val pitchDirectionStabilizer = PitchDirectionStabilizer(pitchConfig)
    private val expressionMatchStabilizer = AdvisoryMatchStabilizer(
        com.poseby.poby.core.domain.livetemplate.FaceExpressionTokens.MAX_OBSERVATION_AGE_MILLIS,
        com.poseby.poby.core.domain.livetemplate.FaceExpressionTokens.MINIMUM_MATCH_DURATION_MILLIS,
        com.poseby.poby.core.domain.livetemplate.FaceExpressionTokens.MINIMUM_DISTINCT_MATCH_FRAMES,
    )

    private val bodyMatchStabilizer = AdvisoryMatchStabilizer(
        BodyPoseTokens.MAX_OBSERVATION_AGE_MILLIS,
        BodyPoseTokens.MINIMUM_MATCH_DURATION_MILLIS,
        BodyPoseTokens.MINIMUM_DISTINCT_MATCH_FRAMES,
    )

    @Synchronized
    fun selectTemplate(
        template: LiveTemplate?,
        selectedAtEpochMillis: Long,
    ): GuidanceSnapshot {
        require(selectedAtEpochMillis >= MIN_EPOCH_MILLIS) {
            "Selection timestamp must not be negative."
        }
        selectedTemplate = template
        analysisGate.reset()
        readinessStateMachine = newReadinessStateMachine()
        instructionStabilizer = newInstructionStabilizer()
        improvementTracker = newImprovementTracker()
        guidanceImprovementSequence = NO_GUIDANCE_IMPROVEMENT
        guidanceCompletionSequence = NO_GUIDANCE_COMPLETION
        subjectHeightStabilizer = newSubjectHeightStabilizer()
        lastDeviceOrientation = null
        lastCameraFacing = null
        pitchDirectionStabilizer.reset()
        expressionMatchStabilizer.reset()
        bodyMatchStabilizer.reset()
        resetRollAlignment()
        return if (template == null) {
            noTemplateSnapshot(selectedAtEpochMillis)
        } else {
            GuidanceSnapshot(
                templateId = template.id,
                guidanceMode = template.guidanceMode,
                readiness = readinessStateMachine.reset(),
                instruction = null,
                fieldAssessments = emptyList(),
                observedAtEpochMillis = selectedAtEpochMillis,
            )
        }
    }

    @Synchronized
    fun needsBodyPoseAnalysis(): Boolean = selectedTemplate?.metadata?.let {
        it.personCount == com.poseby.poby.core.domain.livetemplate.BodyPose.SINGLE_PERSON &&
            it.outline.bodyPose?.hasGuidanceTarget == true
    } == true

    @Synchronized
    fun captureTemplate(): LiveTemplate? = selectedTemplate

    @Synchronized
    fun tryStartAnalysis(atEpochMillis: Long): Boolean =
        selectedTemplate != null && analysisGate.tryStart(atEpochMillis)

    @Synchronized
    fun completeAnalysis(observation: RealtimeGuidanceObservation, compositionOnly: Boolean = false): GuidanceSnapshot {
        analysisGate.finish()
        val template = selectedTemplate
            ?: return noTemplateSnapshot(observation.observedAtEpochMillis)
        // 기기를 돌리면 CameraX가 프레임 방향을 바꿔 피사체 크기·위치가 새 좌표계로 바뀐다. 이전
        // 방향에서 쌓은 이력이 섞이지 않도록 안정화 필터만 비운다. 준비 상태 머신은 평가마다 갱신된다.
        val orientationChanged = lastDeviceOrientation != null &&
            lastDeviceOrientation != observation.deviceOrientation
        val cameraChanged = lastCameraFacing != null && lastCameraFacing != observation.cameraFacing
        if (orientationChanged || cameraChanged || lastCompositionOnly != compositionOnly) {
            readinessStateMachine = newReadinessStateMachine()
            instructionStabilizer = newInstructionStabilizer()
            improvementTracker = newImprovementTracker()
            subjectHeightStabilizer = newSubjectHeightStabilizer()
            pitchDirectionStabilizer.reset()
            expressionMatchStabilizer.reset()
            bodyMatchStabilizer.reset()
            resetRollAlignment()
        }
        lastCompositionOnly = compositionOnly
        lastDeviceOrientation = observation.deviceOrientation
        lastCameraFacing = observation.cameraFacing
        val pitchDegrees = (observation.pitch as? RealtimeObservation.Observed)?.value?.value
        val pitchDirection = if (
            observation.hasFreshPitch(pitchConfig) && pitchDegrees != null &&
            pitchDegrees in -PitchGuidanceConfig.MAXIMUM_PITCH_DEGREES..PitchGuidanceConfig.MAXIMUM_PITCH_DEGREES
        ) {
            pitchDirectionStabilizer.onDegrees(pitchDegrees)
        } else {
            pitchDirectionStabilizer.reset()
            null
        }
        val stabilizedObservation = observation.copy(
            subjectHeightForScale = subjectHeightStabilizer.onObservation(
                observation.subjectBoundingBox,
            ),
            pitchDirection = pitchDirection,
        )
        val eligibleRoll = GuidanceStagePolicy.eligibleRoll(template)
        val tolerance = config.rollToleranceDegrees +
            if (eligibleRoll && rollAligned) config.rollReentryMarginDegrees else 0.0
        val evaluation = evaluator.evaluateStabilized(template, stabilizedObservation, tolerance, expressionMatchStabilizer, bodyMatchStabilizer, compositionOnly)
        val rollStatus = evaluation.fieldAssessments.singleOrNull { it.field == GuidanceField.ROLL }?.status
        if (eligibleRoll && rollStatus == GuidanceFieldStatus.MATCHED) {
            rollAlignedSamples = (rollAlignedSamples + 1).coerceAtMost(config.readyConsecutiveMatches)
            if (rollAlignedSamples >= config.readyConsecutiveMatches) rollAligned = true
        } else {
            resetRollAlignment()
        }
        val displayedFieldStatus = evaluation.fieldAssessments.singleOrNull {
            it.field == instructionStabilizer.currentInstruction?.field
        }?.status
        val displayedField = instructionStabilizer.currentInstruction?.field
        val isExpression = displayedField in FaceExpressionGuidanceEvaluator.fields
        val shouldClearInstruction = if (displayedField?.isBodyPose == true) {
            // A missing/stale joint cannot justify continuing a directional body instruction.
            displayedFieldStatus == GuidanceFieldStatus.EXCLUDED ||
                displayedFieldStatus == GuidanceFieldStatus.PENDING &&
                instructionStabilizer.currentInstruction?.action != GuidanceAction.ALIGN_BODY_POSE
        } else if (isExpression) {
            // The guide target remains known even while live expression detection is pending.
            displayedFieldStatus == GuidanceFieldStatus.EXCLUDED
        } else {
            displayedField in setOf(GuidanceField.PITCH, GuidanceField.ROLL, GuidanceField.FACE_YAW,
                GuidanceField.FACE_PITCH, GuidanceField.FACE_ROLL, GuidanceField.FACE_ALIGNMENT) &&
                (displayedFieldStatus == GuidanceFieldStatus.PENDING || displayedFieldStatus == GuidanceFieldStatus.EXCLUDED)
        }
        if (shouldClearInstruction) {
            instructionStabilizer.reset()
            improvementTracker.reset()
        }
        val readiness = readinessStateMachine.onEvaluation(evaluation)
        val candidate = instructionFor(readiness, evaluation)
        val improvementDetected = improvementTracker.onCandidate(
            candidate = candidate,
            displayedInstruction = instructionStabilizer.currentInstruction,
            assessment = candidate?.let { instruction ->
                evaluation.fieldAssessments.singleOrNull { it.field == instruction.field }
            },
        )
        if (improvementDetected) {
            guidanceImprovementSequence += IMPROVEMENT_SEQUENCE_STEP
        }
        val previousInstruction = instructionStabilizer.currentInstruction
        val currentInstructionResolved =
            previousInstruction?.let { current ->
                evaluation.fieldAssessments.singleOrNull {
                    it.field == current.field
                }?.status == GuidanceFieldStatus.MATCHED
            } == true
        val instruction = stableInstructionFor(
            readiness = readiness,
            evaluation = evaluation,
            candidate = candidate,
            currentInstructionResolved = currentInstructionResolved,
        )
        if (
            currentInstructionResolved &&
            instructionStabilizer.currentInstruction != previousInstruction
        ) {
            guidanceCompletionSequence += COMPLETION_SEQUENCE_STEP
        }
        return GuidanceSnapshot(
            templateId = template.id,
            guidanceMode = template.guidanceMode,
            readiness = readiness,
            instruction = instruction,
            candidateInstructions = evaluation.candidateInstructions,
            fieldAssessments = evaluation.fieldAssessments,
            observedAtEpochMillis = observation.observedAtEpochMillis,
            guidanceImprovementSequence = guidanceImprovementSequence,
            guidanceCompletionSequence = guidanceCompletionSequence,
        )
    }

    private fun resetRollAlignment() {
        rollAlignedSamples = 0
        rollAligned = false
    }

    fun cancelAnalysis() {
        analysisGate.finish()
    }

    private fun instructionFor(
        readiness: GuidanceReadiness,
        evaluation: GuidanceEvaluation,
    ): GuidanceInstruction? = when (readiness) {
        GuidanceReadiness.NO_TEMPLATE,
        GuidanceReadiness.UNAVAILABLE,
        -> null

        GuidanceReadiness.READY ->
            evaluation.instruction?.takeIf { instruction ->
                evaluation.fieldAssessments.singleOrNull {
                    it.field == instruction.field
                }?.participation == GuidanceParticipation.GUIDANCE_ONLY
            }

        GuidanceReadiness.ANALYZING,
        GuidanceReadiness.NOT_READY,
        -> evaluation.instruction
    }

    private fun stableInstructionFor(
        readiness: GuidanceReadiness,
        evaluation: GuidanceEvaluation,
        candidate: GuidanceInstruction?,
        currentInstructionResolved: Boolean,
    ): GuidanceInstruction? {
        return when (readiness) {
            GuidanceReadiness.NO_TEMPLATE,
            GuidanceReadiness.UNAVAILABLE,
            -> {
                instructionStabilizer.reset()
                improvementTracker.reset()
                candidate
            }

            GuidanceReadiness.READY -> {
                val current = instructionStabilizer.currentInstruction
                val currentAssessment = current?.let { instruction ->
                    evaluation.fieldAssessments.singleOrNull { it.field == instruction.field }
                }
                // Readiness controls mint, not advisory messaging. Keep optional advice
                // through pending observations and the existing resolved transition debounce,
                // so Ready text cannot flash between two advisory goals.
                if (current != null && currentAssessment?.participation != GuidanceParticipation.GUIDANCE_ONLY) {
                    instructionStabilizer.reset()
                    improvementTracker.reset()
                }
                instructionStabilizer.onCandidate(
                    candidate = candidate,
                    currentInstructionResolved = currentInstructionResolved,
                )?.takeIf { instruction ->
                    evaluation.fieldAssessments.singleOrNull {
                        it.field == instruction.field
                    }?.let { assessment ->
                        assessment.allowsOptionalInstruction(allowResolvedAdvisory = true)
                    } == true
                }
            }

            GuidanceReadiness.ANALYZING,
            GuidanceReadiness.NOT_READY,
            -> {
                instructionStabilizer.onCandidate(
                    candidate = candidate,
                    currentInstructionResolved = currentInstructionResolved,
                )
            }
        }
    }

    private fun noTemplateSnapshot(atEpochMillis: Long): GuidanceSnapshot = GuidanceSnapshot(
        templateId = null,
        guidanceMode = null,
        readiness = GuidanceReadiness.NO_TEMPLATE,
        instruction = null,
        fieldAssessments = emptyList(),
        observedAtEpochMillis = atEpochMillis,
    )

    private fun newReadinessStateMachine(): GuidanceReadinessStateMachine =
        GuidanceReadinessStateMachine(
            readyConsecutiveMatches = config.readyConsecutiveMatches,
            notReadyConsecutiveMismatches = config.notReadyConsecutiveMismatches,
        )

    private fun newInstructionStabilizer(): GuidanceInstructionStabilizer =
        GuidanceInstructionStabilizer(
            requiredConsecutiveSamples = config.instructionChangeConsecutiveSamples,
            resolvedConsecutiveSamples =
                config.resolvedInstructionChangeConsecutiveSamples,
        )

    private fun newImprovementTracker(): GuidanceImprovementTracker =
        GuidanceImprovementTracker(
            minimumScoreDelta = config.instructionProgressMinimumScoreDelta,
        )

    private fun newSubjectHeightStabilizer(): SubjectHeightMedianStabilizer =
        SubjectHeightMedianStabilizer(config.subjectScaleMedianWindowSize)

    companion object {
        private const val MIN_EPOCH_MILLIS = 0L
        private const val NO_GUIDANCE_IMPROVEMENT = 0L
        private const val IMPROVEMENT_SEQUENCE_STEP = 1L
        private const val NO_GUIDANCE_COMPLETION = 0L
        private const val COMPLETION_SEQUENCE_STEP = 1L
    }
}
