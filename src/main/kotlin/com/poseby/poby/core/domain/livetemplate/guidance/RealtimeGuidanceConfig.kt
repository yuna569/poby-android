package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.FacePose

data class RealtimeGuidanceConfig(
    val analysisIntervalMillis: Long,
    val outlineIouThreshold: Double,
    val subjectScaleToleranceFraction: Double,
    /** Legacy absolute-angle setting; directional pitch uses [com.poseby.poby.core.domain.livetemplate.PitchGuidanceConfig]. */
    val pitchToleranceDegrees: Double,
    val rollToleranceDegrees: Double,
    val readyConsecutiveMatches: Int,
    val notReadyConsecutiveMismatches: Int,
    val instructionChangeConsecutiveSamples: Int,
    val resolvedInstructionChangeConsecutiveSamples: Int,
    val instructionProgressMinimumScoreDelta: Double,
    val subjectScaleMedianWindowSize: Int,
    val faceJawChinDistanceToleranceRatio: Double,
    val faceYawToleranceDegrees: Double,
    val rollReentryMarginDegrees: Double = BALANCED_ROLL_REENTRY_MARGIN_DEGREES,
    val facePitchToleranceDegrees: Double = FacePose.PITCH_TOLERANCE_DEGREES,
    val faceRollToleranceDegrees: Double = FacePose.AXIS_TOLERANCE_DEGREES,
) {
    init {
        require(analysisIntervalMillis >= MIN_INTERVAL_MILLIS) {
            "Analysis interval must not be negative."
        }
        require(outlineIouThreshold.isFinite() && outlineIouThreshold in CONFIDENCE_RANGE) {
            "Outline IoU threshold must be between 0 and 1."
        }
        require(
            subjectScaleToleranceFraction.isFinite() &&
                subjectScaleToleranceFraction in SCALE_TOLERANCE_RANGE,
        ) {
            "Subject scale tolerance must be between 0 and 1."
        }
        require(pitchToleranceDegrees.isValidAngleTolerance()) {
            "Pitch tolerance must be between 0 and 180 degrees."
        }
        require(rollReentryMarginDegrees.isFinite() && rollReentryMarginDegrees >= 0.0)
        require((rollToleranceDegrees + rollReentryMarginDegrees).isValidAngleTolerance())
        require(rollToleranceDegrees.isValidAngleTolerance()) {
            "Roll tolerance must be between 0 and 180 degrees."
        }
        require(readyConsecutiveMatches >= MIN_CONSECUTIVE_SAMPLES) {
            "Ready transition requires at least one matching sample."
        }
        require(notReadyConsecutiveMismatches >= MIN_CONSECUTIVE_SAMPLES) {
            "Not-ready transition requires at least one mismatching sample."
        }
        require(instructionChangeConsecutiveSamples >= MIN_CONSECUTIVE_SAMPLES) {
            "Instruction changes require at least one sample."
        }
        require(resolvedInstructionChangeConsecutiveSamples >= MIN_CONSECUTIVE_SAMPLES) {
            "Resolved instruction changes require at least one sample."
        }
        require(
            instructionProgressMinimumScoreDelta.isFinite() &&
                instructionProgressMinimumScoreDelta in OPEN_CLOSED_CONFIDENCE_RANGE,
        ) {
            "Instruction progress score delta must be greater than 0 and at most 1."
        }
        require(
            subjectScaleMedianWindowSize >= MIN_MEDIAN_WINDOW_SIZE &&
                subjectScaleMedianWindowSize % MEDIAN_WINDOW_DIVISOR == ODD_REMAINDER,
        ) {
            "Subject scale median window must be a positive odd number."
        }
        require(
            faceJawChinDistanceToleranceRatio.isFinite() &&
                faceJawChinDistanceToleranceRatio > MIN_FACE_JAW_TOLERANCE_RATIO &&
                faceJawChinDistanceToleranceRatio <= MAX_FACE_JAW_TOLERANCE_RATIO,
        ) {
            "Face chin tolerance ratio must be greater than 0 and at most 1."
        }
        require(facePitchToleranceDegrees.isValidAngleTolerance())
        require(faceRollToleranceDegrees.isValidAngleTolerance())
        require(faceYawToleranceDegrees.isValidAngleTolerance()) {
            "Face yaw tolerance must be between 0 and 180 degrees."
        }
    }

    private fun Double.isValidAngleTolerance(): Boolean =
        isFinite() && this in ANGLE_TOLERANCE_RANGE

    companion object {
        private const val MIN_INTERVAL_MILLIS = 0L
        private const val MIN_CONSECUTIVE_SAMPLES = 1
        private const val MIN_MEDIAN_WINDOW_SIZE = 1
        private const val MEDIAN_WINDOW_DIVISOR = 2
        private const val ODD_REMAINDER = 1
        private val CONFIDENCE_RANGE = 0.0..1.0
        private val OPEN_CLOSED_CONFIDENCE_RANGE = Double.MIN_VALUE..1.0
        private val SCALE_TOLERANCE_RANGE = 0.0..1.0
        private val ANGLE_TOLERANCE_RANGE = 0.0..180.0
        private const val MIN_FACE_JAW_TOLERANCE_RATIO = 0.0
        private const val MAX_FACE_JAW_TOLERANCE_RATIO = 1.0

        private const val BALANCED_ANALYSIS_INTERVAL_MILLIS = 350L
        private const val BALANCED_OUTLINE_IOU_THRESHOLD = 0.55
        private const val BALANCED_SUBJECT_SCALE_TOLERANCE_FRACTION = 0.15
        private const val BALANCED_PITCH_TOLERANCE_DEGREES = 8.0
        private const val BALANCED_ROLL_TOLERANCE_DEGREES = 8.0
        private const val BALANCED_ROLL_REENTRY_MARGIN_DEGREES = 2.0
        private const val BALANCED_READY_CONSECUTIVE_MATCHES = 2
        private const val BALANCED_NOT_READY_CONSECUTIVE_MISMATCHES = 2
        private const val BALANCED_INSTRUCTION_CHANGE_CONSECUTIVE_SAMPLES = 3
        private const val BALANCED_RESOLVED_INSTRUCTION_CHANGE_CONSECUTIVE_SAMPLES = 2
        private const val BALANCED_INSTRUCTION_PROGRESS_MINIMUM_SCORE_DELTA = 0.01
        private const val BALANCED_SUBJECT_SCALE_MEDIAN_WINDOW_SIZE = 3
        private const val BALANCED_FACE_JAW_CHIN_DISTANCE_TOLERANCE_RATIO = 0.20
        private const val BALANCED_FACE_YAW_TOLERANCE_DEGREES = 8.0

        val BALANCED = RealtimeGuidanceConfig(
            analysisIntervalMillis = BALANCED_ANALYSIS_INTERVAL_MILLIS,
            outlineIouThreshold = BALANCED_OUTLINE_IOU_THRESHOLD,
            subjectScaleToleranceFraction = BALANCED_SUBJECT_SCALE_TOLERANCE_FRACTION,
            pitchToleranceDegrees = BALANCED_PITCH_TOLERANCE_DEGREES,
            rollToleranceDegrees = BALANCED_ROLL_TOLERANCE_DEGREES,
            readyConsecutiveMatches = BALANCED_READY_CONSECUTIVE_MATCHES,
            notReadyConsecutiveMismatches = BALANCED_NOT_READY_CONSECUTIVE_MISMATCHES,
            instructionChangeConsecutiveSamples =
                BALANCED_INSTRUCTION_CHANGE_CONSECUTIVE_SAMPLES,
            resolvedInstructionChangeConsecutiveSamples =
                BALANCED_RESOLVED_INSTRUCTION_CHANGE_CONSECUTIVE_SAMPLES,
            instructionProgressMinimumScoreDelta =
                BALANCED_INSTRUCTION_PROGRESS_MINIMUM_SCORE_DELTA,
            subjectScaleMedianWindowSize = BALANCED_SUBJECT_SCALE_MEDIAN_WINDOW_SIZE,
            faceJawChinDistanceToleranceRatio =
                BALANCED_FACE_JAW_CHIN_DISTANCE_TOLERANCE_RATIO,
            faceYawToleranceDegrees = BALANCED_FACE_YAW_TOLERANCE_DEGREES,
        )
    }
}
