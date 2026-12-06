package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.AngleDegrees
import com.poseby.poby.core.domain.livetemplate.Confidence
import com.poseby.poby.core.domain.livetemplate.GuidanceAction
import com.poseby.poby.core.domain.livetemplate.GuidanceField
import com.poseby.poby.core.domain.livetemplate.GuidanceFieldAssessment
import com.poseby.poby.core.domain.livetemplate.GuidanceFieldExclusionReason
import com.poseby.poby.core.domain.livetemplate.GuidanceFieldStatus
import com.poseby.poby.core.domain.livetemplate.GuidanceInstruction
import com.poseby.poby.core.domain.livetemplate.GuidanceParticipation
import com.poseby.poby.core.domain.livetemplate.MetadataEstimate
import com.poseby.poby.core.domain.livetemplate.PitchConfidence
import com.poseby.poby.core.domain.livetemplate.PitchConfidenceAssessment
import com.poseby.poby.core.domain.livetemplate.PitchSourcePolicy
import com.poseby.poby.core.domain.livetemplate.PitchDirection
import com.poseby.poby.core.domain.livetemplate.PitchDirectionClassifier
import com.poseby.poby.core.domain.livetemplate.PitchGuidanceConfig
import kotlin.math.abs

data class PitchGuidanceResult(
    val confidence: PitchConfidenceAssessment,
    val targetDirection: PitchDirection?,
    val currentDirection: PitchDirection?,
    val assessment: GuidanceFieldAssessment,
    val instruction: GuidanceInstruction?,
)

/** Shared product/lab comparison; callers may inject a lab policy without mutating stored evidence. */
class PitchGuidanceEvaluator(
    private val config: PitchGuidanceConfig = PitchGuidanceConfig.DEFAULT,
    private val confidenceResolver: (MetadataEstimate<AngleDegrees>) -> PitchConfidenceAssessment =
        PitchSourcePolicy()::evaluate,
) {
    private val classifier = PitchDirectionClassifier(config)

    fun evaluate(
        estimate: MetadataEstimate<AngleDegrees>,
        observation: RealtimeGuidanceObservation,
    ): PitchGuidanceResult {
        val confidence = confidenceResolver(estimate)
        val target = estimate.value.value.takeIf(::validDegrees)?.let(classifier::classify)
        val participation = if (confidence.confidence == PitchConfidence.HIGH) {
            GuidanceParticipation.READY_REQUIRED
        } else {
            GuidanceParticipation.GUIDANCE_ONLY
        }
        fun excluded(reason: GuidanceFieldExclusionReason) = PitchGuidanceResult(
            confidence = confidence,
            targetDirection = target,
            currentDirection = null,
            assessment = GuidanceFieldAssessment(
                field = GuidanceField.PITCH,
                participation = participation,
                status = GuidanceFieldStatus.EXCLUDED,
                exclusionReason = reason,
            ),
            instruction = null,
        )
        if (target == null || confidence.confidence in EXCLUDED_CONFIDENCE) {
            return excluded(GuidanceFieldExclusionReason.TEMPLATE_ESTIMATE_EXCLUDED)
        }
        if (observation.pitchSensorStatus == PitchSensorStatus.UNSUPPORTED) {
            return excluded(GuidanceFieldExclusionReason.UNSUPPORTED)
        }
        val degrees = (observation.pitch as? RealtimeObservation.Observed)?.value?.value
        if (!observation.hasFreshPitch(config) || degrees == null || !validDegrees(degrees)) {
            return PitchGuidanceResult(
                confidence = confidence,
                targetDirection = target,
                currentDirection = null,
                assessment = GuidanceFieldAssessment(
                    field = GuidanceField.PITCH,
                    participation = participation,
                    status = GuidanceFieldStatus.PENDING,
                ),
                instruction = null,
            )
        }
        val current = observation.pitchDirection ?: classifier.classify(degrees)
        val matched = current == target
        return PitchGuidanceResult(
            confidence = confidence,
            targetDirection = target,
            currentDirection = current,
            assessment = GuidanceFieldAssessment(
                field = GuidanceField.PITCH,
                participation = participation,
                status = if (matched) GuidanceFieldStatus.MATCHED else GuidanceFieldStatus.MISMATCHED,
                matchScore = Confidence.of(
                    if (matched) MAX_SCORE else
                        (MAX_SCORE - abs(estimate.value.value - degrees) / HALF_TURN_DEGREES)
                            .coerceIn(MIN_SCORE, MAX_SCORE),
                ),
            ),
            instruction = if (matched) {
                null
            } else {
                GuidanceInstruction(
                    field = GuidanceField.PITCH,
                    action = if (current.ordinal > target.ordinal) {
                        GuidanceAction.TILT_UP
                    } else {
                        GuidanceAction.TILT_DOWN
                    },
                )
            },
        )
    }

    private fun validDegrees(value: Double): Boolean = value.isFinite() &&
        value in -PitchGuidanceConfig.MAXIMUM_PITCH_DEGREES..PitchGuidanceConfig.MAXIMUM_PITCH_DEGREES

    private companion object {
        val EXCLUDED_CONFIDENCE = setOf(PitchConfidence.LOW, PitchConfidence.UNCALIBRATED)
        const val MAX_SCORE = 1.0
        const val MIN_SCORE = 0.0
        const val HALF_TURN_DEGREES = 180.0
    }
}

fun RealtimeGuidanceObservation.hasFreshPitch(config: PitchGuidanceConfig): Boolean {
    if (pitchSensorStatus != PitchSensorStatus.VALID) return false
    val measuredAt = pitchMeasuredAtEpochMillis ?: return true
    val age = observedAtEpochMillis - measuredAt
    return age in MIN_SENSOR_AGE_MILLIS..config.maximumSensorAgeMillis
}

private const val MIN_SENSOR_AGE_MILLIS = 0L
