package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

import com.poseby.poby.core.domain.entities.BoundingBox
import com.poseby.poby.core.domain.livetemplate.*
import kotlin.math.abs
import kotlin.math.floor

data class AutoCaptureRankingConfig(
    val maximumCandidates: Int = 5,
    val maximumVideoRecommendations: Int = DEFAULT_VIDEO_MAXIMUM,
    val fallbackRecommendationsPerInterval: Int = 5,
    val fallbackIntervalUs: Long = 10_000_000L,
    val maximumFallbackIntervals: Int = 3,
    val compositionWeight: Double = 0.70, // Legacy interrupted sessions.
    val layoutWeight: Double = 0.85,
    val similarQualityFraction: Double = 0.90,
    val diverseFaceDegrees: Double = 8.0,
    val diversePoseToleranceFraction: Double = 1.0,
    val faceWeight: Double = 0.15,
    val cameraWeight: Double = 0.15,
    val primaryBandWidth: Double = 0.02,
    val duplicateHashDistance: Int = 5,
    val duplicateBoxDistance: Float = 0.02f,
    val duplicateFaceDegrees: Double = 3.0,
    val duplicatePoseToleranceFraction: Double = 0.25,
    val duplicatePositionAndFaceOnly: Boolean = false,
) {
    fun fallbackLimit(recordingDurationUs: Long): Int {
        require(recordingDurationUs >= 0)
        val intervals = if (recordingDurationUs == 0L) 1L else (recordingDurationUs - 1) / fallbackIntervalUs + 1
        return (intervals.coerceAtMost(maximumFallbackIntervals.toLong()) * fallbackRecommendationsPerInterval)
            .coerceAtMost(maximumVideoRecommendations.toLong()).toInt()
    }

    companion object { const val DEFAULT_VIDEO_MAXIMUM = 30 }

    init {
        require(maximumCandidates > 0 && maximumVideoRecommendations > 0 && fallbackRecommendationsPerInterval > 0 && fallbackIntervalUs > 0 && maximumFallbackIntervals > 0)
        require(layoutWeight > 0 && similarQualityFraction in 0.0..1.0)
        require(listOf(compositionWeight, faceWeight, cameraWeight).all { it.isFinite() && it > 0 })
        require(primaryBandWidth.isFinite() && primaryBandWidth > 0 && primaryBandWidth <= 1)
        require(duplicateHashDistance in 0..Long.SIZE_BITS)
        require(duplicateBoxDistance in 0f..1f)
        require(duplicateFaceDegrees > 0 && duplicatePoseToleranceFraction > 0)
    }
}

data class CaptureRank(val primary: Double, val auxiliary: Double) {
    init { require(primary in 0.0..1.0 && auxiliary in 0.0..1.0) }
}

data class CaptureScene(
    val box: BoundingBox,
    val faceAngles: List<Double?>,
    val normalizedArms: List<Double?>,
    val expressionStates: List<GuidanceFieldStatus>,
    val rawExpressions: List<Double?> = emptyList(),
) {
    companion object {
        /** Video fallback keeps a detected face/torso even when the subject mask is unavailable.
         * Geometry remains unclamped so this cannot hide crop failures in recommendation checks.
         */
        fun fromDetectedPerson(observation: RealtimeGuidanceObservation): CaptureScene? {
            if (observation.captureGeometry?.hasDetectedPerson != true) return null
            fromObservation(observation)?.let { return it }
            val regions = listOfNotNull(observation.captureGeometry?.face, observation.captureGeometry?.torso)
            if (regions.isEmpty()) return null
            val box = BoundingBox(regions.minOf { it.left }.toFloat(), regions.minOf { it.top }.toFloat(),
                regions.maxOf { it.right }.toFloat(), regions.maxOf { it.bottom }.toFloat())
            return scene(observation, box)
        }

        fun fromObservation(observation: RealtimeGuidanceObservation): CaptureScene? {
            val box = (observation.subjectBoundingBox as? RealtimeObservation.Observed)?.value ?: return null
            return scene(observation, box)
        }
        private fun scene(observation: RealtimeGuidanceObservation, box: BoundingBox): CaptureScene {
            val pose = observation.facePose
            return CaptureScene(box, listOf(pose?.yaw?.value ?: (observation.faceYaw as? RealtimeObservation.Observed)?.value?.value,
                pose?.pitch?.value, pose?.roll?.value), armValues(observation.bodyPose?.screenLeft) + armValues(observation.bodyPose?.screenRight),
                emptyList(), observation.faceExpression?.let { listOf(it.leftEyeOpen,it.rightEyeOpen,it.smile,it.mouthOpenRatio) }.orEmpty())
        }
        private fun armValues(arm: ArmPose?): List<Double?> = listOf(arm?.height?.div(BodyPoseTokens.HEIGHT_TOLERANCE),
            arm?.spread?.div(BodyPoseTokens.SPREAD_TOLERANCE),arm?.elbowAngle?.div(BodyPoseTokens.ELBOW_TOLERANCE_DEGREES),
            arm?.faceDistance?.div(BodyPoseTokens.LIVE_PROXIMITY_MARGIN),arm?.waistDistance?.div(BodyPoseTokens.LIVE_PROXIMITY_MARGIN))
    }
}

data class CaptureMatch(val rank: CaptureRank, val scene: CaptureScene, val matched: Boolean, val composition: AutoCaptureComposition)

/** Evaluates the same image as the saved candidate, without the live UI's temporal filters. */
class AutoCaptureRanker(
    private val template: LiveTemplate,
    sensorSupported: Boolean,
    private val config: AutoCaptureRankingConfig = AutoCaptureRankingConfig(),
    private val evaluator: RealtimeGuidanceEvaluator = RealtimeGuidanceEvaluator(),
    private val guideGeometry: CaptureGeometry? = null,
) {
    private val activeFields = evaluator.evaluate(template, RealtimeGuidanceObservation(
        subjectBoundingBox = RealtimeObservation.NotObserved,
        pitch = RealtimeObservation.NotObserved,
        roll = RealtimeObservation.NotObserved,
        cameraFacing = CameraFacing.REAR,
        cameraAspectRatio = 1.0,
        observedAtEpochMillis = 0L,
        pitchSensorStatus = if (sensorSupported) PitchSensorStatus.TEMPORARILY_UNAVAILABLE else PitchSensorStatus.UNSUPPORTED,
    )).fieldAssessments.filter { it.status != GuidanceFieldStatus.EXCLUDED }.map { it.field }.toSet() + COMPOSITION_FIELDS

    fun evaluate(observation: RealtimeGuidanceObservation, frameEpochMillis: Long): CaptureMatch? {
        val box = (observation.subjectBoundingBox as? RealtimeObservation.Observed)?.value ?: return null
        // Freshness here means evidence from this frame, not how long inference took to finish.
        // Sensor evidence retains its own sample timestamp and validity checks.
        val raw = observation.copy(observedAtEpochMillis = frameEpochMillis, subjectHeightForScale = null, pitchDirection = null)
        val evaluation = evaluator.evaluate(template, raw)
        val fields = evaluation.fieldAssessments.associateBy { it.field }
        if (guideGeometry == null && COMPOSITION_FIELDS.any { fields[it]?.matchScore == null }) return null
        fun score(field: GuidanceField): Double {
            val value = fields[field] ?: return ZERO
            return value.captureScore?.value ?: if (value.status == GuidanceFieldStatus.MATCHED) ONE else ZERO
        }
        fun average(group: Set<GuidanceField>): Double? = (group intersect activeFields)
            .takeIf { it.isNotEmpty() }?.map(::score)?.average()
        val checks = guideGeometry?.let { geometry ->
            AutoCaptureLayoutEvaluator().evaluate(geometry.project(template.metadata.outline.sourceAspectRatio, raw.cameraAspectRatio), raw.captureGeometry, raw.cameraAspectRatio) +
                CAMERA_FIELDS.mapNotNull { field -> fields[field]?.takeIf { it.status != GuidanceFieldStatus.EXCLUDED }?.let { assessment ->
                    val target = (template.metadata as? TemplateMetadata.FullGuidance)?.let {
                        if (field == GuidanceField.PITCH) it.pitch.value.value else it.roll.value.value
                    }
                    val actual = (if (field == GuidanceField.PITCH) raw.pitch else raw.roll.presentedRoll(raw.deviceOrientation)) as? RealtimeObservation.Observed
                    val error = if (target != null && actual != null && raw.hasFreshPitch(PitchGuidanceConfig.DEFAULT)) {
                        val difference = abs(target - actual.value.value) % FULL_TURN
                        minOf(difference, FULL_TURN - difference)
                    } else null
                    val tolerance = AutoCaptureLayoutConfig().cameraToleranceDegrees
                    CaptureCheck("camera_${field.name.lowercase()}", when {
                        error == null -> CaptureVerdict.UNKNOWN
                        error <= tolerance -> CaptureVerdict.PASS
                        else -> CaptureVerdict.FAIL
                    }, error?.let { normalizedGuidanceScore(it, tolerance) })
                } }
        }
        val weighted = if (checks != null) listOf(
            checks.filter { it.reason.endsWith("_position") || it.reason.endsWith("_scale") }.map { it.score ?: ZERO }.let { if (it.isEmpty()) ZERO else it.average() } to config.layoutWeight,
            checks.filter { it.reason.startsWith("camera_") }.takeIf { it.isNotEmpty() }?.map { it.score ?: ZERO }?.average() to config.cameraWeight,
        ).filter { it.first != null } else listOf(
            average(COMPOSITION_FIELDS) to config.compositionWeight,
            average(FACE_FIELDS) to config.faceWeight,
            average(CAMERA_FIELDS) to config.cameraWeight,
        ).filter { it.first != null }
        val primary = weighted.sumOf { it.first!! * it.second } / weighted.sumOf { it.second }
        val auxiliary = listOfNotNull(average(EXPRESSION_FIELDS), average(BODY_FIELDS)).let {
            if (it.isEmpty()) ZERO else it.average()
        }
        return CaptureMatch(
            CaptureRank(primary.coerceIn(ZERO, ONE), auxiliary.coerceIn(ZERO, ONE)),
            requireNotNull(CaptureScene.fromObservation(raw)).copy(expressionStates = EXPRESSION_FIELDS.map { fields[it]?.status ?: GuidanceFieldStatus.EXCLUDED }),
            evaluation.allRequiredFieldsMatched,
            AutoCaptureComposition(
                boxIou = BoundingBox.iou(box, template.metadata.outline.projectedBoundingBox(raw.cameraAspectRatio)).toDouble(),
                outlineMatched = fields[GuidanceField.OUTLINE]?.status == GuidanceFieldStatus.MATCHED,
                scaleMatched = fields[GuidanceField.SUBJECT_SCALE]?.status == GuidanceFieldStatus.MATCHED,
                checks = checks, geometry = raw.captureGeometry,
            ),
        )
    }

    private companion object {
        const val FULL_TURN = 360.0
        const val ZERO = 0.0
        const val ONE = 1.0
        val COMPOSITION_FIELDS = setOf(GuidanceField.OUTLINE, GuidanceField.SUBJECT_SCALE)
        val FACE_FIELDS = setOf(GuidanceField.FACE_ALIGNMENT, GuidanceField.FACE_YAW, GuidanceField.FACE_PITCH, GuidanceField.FACE_ROLL)
        val CAMERA_FIELDS = setOf(GuidanceField.PITCH, GuidanceField.ROLL)
        val EXPRESSION_FIELDS = GuidanceField.entries.filterTo(linkedSetOf()) { it.isExpression }
        val BODY_FIELDS = GuidanceField.entries.filterTo(linkedSetOf()) { it.isBodyPose }
    }
}



data class RankedCapture(
    val id: String,
    val sequence: Long,
    val rank: CaptureRank,
    val scene: CaptureScene,
    val imageHash: Long,
)

/** Pure, stable ordering and bounded replacement policy. No pixels or Android objects retained. */
class AutoCaptureSelection(
    private val config: AutoCaptureRankingConfig = AutoCaptureRankingConfig(),
    sharpnessOf: (RankedCapture) -> Double = { 0.0 },
) {
    val comparator: Comparator<RankedCapture> = compareByDescending<RankedCapture> {
        floor(it.rank.primary / config.primaryBandWidth).toInt()
    }.thenByDescending(sharpnessOf).thenByDescending { it.rank.auxiliary }
        .thenByDescending { it.rank.primary }.thenBy { it.sequence }

    fun propose(current: List<RankedCapture>, candidate: RankedCapture): List<RankedCapture> {
        val duplicates = current.filter { similar(it, candidate) }
        if (duplicates.any { comparator.compare(it, candidate) <= 0 }) return current
        return ((current - duplicates.toSet()) + candidate).sortedWith(comparator).take(config.maximumCandidates)
    }

    fun similar(a: RankedCapture, b: RankedCapture): Boolean {
        val x = a.scene
        val y = b.scene
        if (listOf(abs(x.box.left - y.box.left), abs(x.box.top - y.box.top),
                abs(x.box.right - y.box.right), abs(x.box.bottom - y.box.bottom)).any { it > config.duplicateBoxDistance }) return false
        if (!closeValues(x.faceAngles, y.faceAngles, config.duplicateFaceDegrees)) return false
        if (config.duplicatePositionAndFaceOnly) return true
        if (java.lang.Long.bitCount(a.imageHash xor b.imageHash) > config.duplicateHashDistance) return false
        if (x.rawExpressions.isNotEmpty() || y.rawExpressions.isNotEmpty()) {
            if (expressionKinds(x).zip(expressionKinds(y)).any { (left, right) -> left != null && right != null && left != right }) return false
        } else if (x.expressionStates != y.expressionStates) return false
        return closeValues(x.normalizedArms, y.normalizedArms, config.duplicatePoseToleranceFraction)
    }

    private fun closeValues(a: List<Double?>, b: List<Double?>, tolerance: Double): Boolean =
        a.zip(b).all { (x, y) ->
            x == null || y == null || abs(x - y) <= tolerance
        }
}

/** Unknown observations never earn novelty. Detector outputs, not guide match states. */
internal fun expressionKinds(scene: CaptureScene): List<Int?> = scene.rawExpressions.mapIndexed { index, value ->
    value?.let { when (index) {
        0, 1 -> when { it <= FaceExpressionTokens.LIVE_EYE_CLOSED_MAXIMUM -> 0; it >= FaceExpressionTokens.LIVE_EYE_OPEN_MINIMUM -> 1; else -> null }
        2 -> if (it >= FaceExpressionTokens.LIVE_SMILE_MINIMUM) 1 else 0
        else -> if (it >= FaceExpressionTokens.LIVE_MOUTH_OPEN_MINIMUM) 1 else 0
    } }
}

internal fun sceneDifference(a: CaptureScene, b: CaptureScene, config: AutoCaptureRankingConfig): Int {
    fun differs(x: List<Double?>, y: List<Double?>, threshold: Double) = x.zip(y).any { (u, v) -> u != null && v != null && abs(u - v) >= threshold }
    val expression = expressionKinds(a).zip(expressionKinds(b)).any { (u, v) -> u != null && v != null && u != v }
    return listOf(expression, differs(a.faceAngles, b.faceAngles, config.diverseFaceDegrees),
        differs(a.normalizedArms, b.normalizedArms, config.diversePoseToleranceFraction)).count { it }
}
