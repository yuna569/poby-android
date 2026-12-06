package com.poseby.poby.core.domain.livetemplate.extraction

import com.poseby.poby.core.domain.livetemplate.AbsoluteErrorUnit
import com.poseby.poby.core.domain.livetemplate.AngleDegrees
import com.poseby.poby.core.domain.livetemplate.BodyRegion
import com.poseby.poby.core.domain.livetemplate.CameraFacing
import com.poseby.poby.core.domain.livetemplate.Confidence
import com.poseby.poby.core.domain.livetemplate.ConfidenceBreakdown
import com.poseby.poby.core.domain.livetemplate.DistanceMeters
import com.poseby.poby.core.domain.livetemplate.EstimateCalibration
import com.poseby.poby.core.domain.livetemplate.MetadataEstimate
import com.poseby.poby.core.domain.livetemplate.MetadataProvenance
import com.poseby.poby.core.domain.livetemplate.MetadataSource
import com.poseby.poby.core.domain.livetemplate.OutlineOnlyReason
import com.poseby.poby.core.domain.livetemplate.PitchDirectionClassifier
import com.poseby.poby.core.domain.livetemplate.RollEstimateReuse
import com.poseby.poby.core.domain.livetemplate.PitchEstimateReuse
import com.poseby.poby.core.domain.livetemplate.PitchEvidence
import com.poseby.poby.core.domain.livetemplate.PitchGuidanceConfig
import com.poseby.poby.core.domain.livetemplate.SubjectFraming
import com.poseby.poby.core.domain.livetemplate.TemplateMetadata
import com.poseby.poby.core.domain.livetemplate.ZoomRatio
import kotlin.math.hypot

class TemplateMetadataEstimator(
    private val config: TemplateExtractionConfig,
) {
    fun estimate(observations: TemplateExtractionObservations): EstimatedTemplateMetadata {
        val reusablePitch = observations.pobyMetadata?.pitch?.takeIf(PitchEstimateReuse::canReuse)
            ?: observations.cameraCalibration?.pitchEstimate?.takeIf(PitchEstimateReuse::canReuse)
        val reusableRoll = observations.pobyMetadata?.roll?.takeIf(RollEstimateReuse::canReuse)
            ?: observations.cameraCalibration?.rollEstimate?.takeIf(RollEstimateReuse::canReuse)
        if (
            !observations.people.analysisSucceeded &&
            observations.people.personCount == NO_PERSON_COUNT
        ) {
            val metadata = TemplateMetadata.OutlineOnly(
                outline = observations.outline,
                personCount = observations.people.personCount,
                reason = OutlineOnlyReason.ANALYSIS_UNAVAILABLE,
            )
            return EstimatedTemplateMetadata(
                metadata = metadata,
                pobyMetadata = metadata.toPobyRecord(config.analysisVersion).copy(pitch = reusablePitch, roll = reusableRoll),
            )
        }

        val personCount = observations.people.personCount
        if (personCount != SINGLE_PERSON_COUNT) {
            val reason = if (personCount == NO_PERSON_COUNT) {
                OutlineOnlyReason.NO_PERSON
            } else {
                OutlineOnlyReason.MULTIPLE_PEOPLE
            }
            val metadata = TemplateMetadata.OutlineOnly(
                outline = observations.outline,
                personCount = personCount,
                reason = reason,
            )
            return EstimatedTemplateMetadata(
                metadata = metadata,
                pobyMetadata = metadata.toPobyRecord(config.analysisVersion).copy(pitch = reusablePitch, roll = reusableRoll),
            )
        }

        val pose = observations.people.poses.singleOrNull()
        val pitch = reusablePitch
            ?: observations.cameraCalibration?.takeIf { it.pitchEstimate == null }?.pitch?.let { angle ->
                angleEstimate(
                    value = angle,
                    source = MetadataSource.VANISHING_POINT_GEOMETRY,
                    profile = config.geometryConfidence,
                    observability = observations.cameraCalibration.observability,
                    crossCheck = observations.cameraCalibration.crossCheckConsistency,
                ).copy(
                    // Geometry support is not a measured angular error or a calibrated probability.
                    calibration = EstimateCalibration.Uncalibrated,
                    pitchEvidence = PitchEvidence(
                        direction = PitchDirectionClassifier().classify(angle.value),
                        rawScore = observations.cameraCalibration.observability.value,
                        diagnostics = observations.cameraCalibration.geometryDiagnostics?.let { diagnostic ->
                            buildMap {
                                put("mode", diagnostic.mode.name)
                                put("detectedLineCount", diagnostic.detectedLineCount.toString())
                                put("inlierLineCount", diagnostic.inlierLineCount.toString())
                                diagnostic.meanResidualPixels?.let { put("meanResidualPixels", it.toString()) }
                                diagnostic.orthogonalityError?.let { put("orthogonalityError", it.toString()) }
                                put("assumptions", diagnostic.assumptions.joinToString { it.name })
                            }
                        } ?: emptyMap(),
                    ),
                )
            }
            ?: priorEstimate(config.priors.pitch)

        val roll = reusableRoll ?: priorEstimate(config.priors.roll)

        val zoom = observations.pobyMetadata?.zoomRatio
            ?: exifZoom(observations.standardExif)
            ?: observations.captureFallbackZoomRatio?.let(::captureFallbackEstimate)
            ?: priorEstimate(config.priors.zoomRatio)

        val facing = observations.pobyMetadata?.cameraFacing
            ?: exifFacing(observations.standardExif)
            ?: observations.captureFallbackCameraFacing?.let(::captureFallbackEstimate)
            ?: priorEstimate(config.priors.cameraFacing)

        val distance = observations.pobyMetadata?.subjectDistance
            ?: exifDistance(observations.standardExif)
            ?: pose?.let { geometricDistance(observations, it) }
            ?: priorEstimate(config.priors.subjectDistance)

        val metadata = TemplateMetadata.FullGuidance(
            outline = observations.outline,
            framing = SubjectFraming(observations.croppedRegions),
            pitch = pitch,
            roll = roll,
            zoomRatio = zoom,
            cameraFacing = facing,
            subjectDistance = distance,
            horizontalFieldOfView = observations.pobyMetadata?.horizontalFieldOfView,
            verticalFieldOfView = observations.pobyMetadata?.verticalFieldOfView,
            lensClass = observations.pobyMetadata?.lensClass,
        )
        return EstimatedTemplateMetadata(
            metadata = metadata,
            pobyMetadata = metadata.toPobyRecord(config.analysisVersion),
        )
    }

    private fun exifZoom(exif: StandardExifObservation?): MetadataEstimate<ZoomRatio>? {
        val directZoom = exif?.digitalZoomRatio
            ?.takeIf { it.isFinite() && it > MIN_POSITIVE_VALUE }
        if (directZoom != null) {
            return exifEstimate(
                value = ZoomRatio(directZoom),
                calibration = EstimateCalibration.Uncalibrated,
            )
        }

        val focalLength35mm = exif?.focalLength35mm
            ?.takeIf { it.isFinite() && it > MIN_POSITIVE_VALUE }
            ?: return null
        val reference = config.priors.referenceWideFocalLength35mm ?: return null
        return exifEstimate(
            value = ZoomRatio(focalLength35mm / reference),
            calibration = EstimateCalibration.Uncalibrated,
        )
    }

    private fun exifFacing(exif: StandardExifObservation?): MetadataEstimate<CameraFacing>? {
        val searchable = listOfNotNull(exif?.lensModel, exif?.model)
            .joinToString(separator = " ")
            .lowercase()
        if (searchable.isBlank()) return null

        val facing = when {
            FRONT_CAMERA_TOKENS.any(searchable::contains) -> CameraFacing.FRONT
            REAR_CAMERA_TOKENS.any(searchable::contains) -> CameraFacing.REAR
            else -> return null
        }
        return exifEstimate(
            value = facing,
            calibration = EstimateCalibration.CategoricalError(
                config.calibration.categoricalErrorProbability,
            ),
        )
    }

    private fun exifDistance(
        exif: StandardExifObservation?,
    ): MetadataEstimate<DistanceMeters>? {
        val distance = exif?.subjectDistanceMeters
            ?.takeIf { it.isFinite() && it > MIN_POSITIVE_VALUE }
            ?: return null
        return exifEstimate(
            value = DistanceMeters(distance),
            calibration = EstimateCalibration.RelativeError(
                config.calibration.distanceRelativeError,
            ),
        )
    }

    private fun geometricDistance(
        observations: TemplateExtractionObservations,
        pose: PoseObservation,
    ): MetadataEstimate<DistanceMeters>? {
        val effectiveFocalLength35mm = EffectiveFocalLengthResolver.resolve35mm(
            focalLength35mm = observations.standardExif?.focalLength35mm,
            totalZoomRatio = observations.standardExif?.digitalZoomRatio,
            referenceWideFocalLength35mm = config.priors.referenceWideFocalLength35mm,
        ) ?: return null
        val focalPixels =
            observations.dimensions.widthPixels *
                effectiveFocalLength35mm /
                FULL_FRAME_WIDTH_MILLIMETERS

        val bodyIsUncropped = REQUIRED_FULL_BODY_REGIONS.none(observations.croppedRegions::contains)
        val observedBodyPixels =
            observations.outline.boundingBox.boundingBoxHeight() *
                observations.dimensions.heightPixels
        val distance = when {
            bodyIsUncropped && observedBodyPixels > MIN_OBSERVED_SIZE_PIXELS ->
                focalPixels * config.priors.anthropometrics.fullBodyHeightMeters /
                    observedBodyPixels

            else -> shoulderDistance(pose, focalPixels, observations.dimensions)
                ?: faceDistance(pose, focalPixels, observations.dimensions)
        } ?: return null

        return estimate(
            value = DistanceMeters(distance),
            source = MetadataSource.POSE_GEOMETRY,
            profile = config.poseConfidence,
            observability = pose.observability,
            crossCheck = config.poseConfidence.crossCheckConsistency,
            calibration = EstimateCalibration.RelativeError(
                config.calibration.distanceRelativeError,
            ),
        )
    }

    private fun shoulderDistance(
        pose: PoseObservation,
        focalPixels: Double,
        dimensions: ImageDimensions,
    ): Double? {
        val left = pose.landmarks.getOrNull(LEFT_SHOULDER_INDEX) ?: return null
        val right = pose.landmarks.getOrNull(RIGHT_SHOULDER_INDEX) ?: return null
        if (!left.isObservable() || !right.isObservable()) return null

        val deltaXPixels = (right.x - left.x) * dimensions.widthPixels
        val deltaYPixels = (right.y - left.y) * dimensions.heightPixels
        val observedShoulderPixels = hypot(deltaXPixels, deltaYPixels)
        if (observedShoulderPixels <= MIN_OBSERVED_SIZE_PIXELS) return null
        return focalPixels * config.priors.anthropometrics.shoulderWidthMeters /
            observedShoulderPixels
    }

    private fun faceDistance(
        pose: PoseObservation,
        focalPixels: Double,
        dimensions: ImageDimensions,
    ): Double? {
        val left = pose.landmarks.getOrNull(LEFT_EAR_INDEX) ?: return null
        val right = pose.landmarks.getOrNull(RIGHT_EAR_INDEX) ?: return null
        if (!left.isObservable() || !right.isObservable()) return null

        val deltaXPixels = (right.x - left.x) * dimensions.widthPixels
        val deltaYPixels = (right.y - left.y) * dimensions.heightPixels
        val observedFacePixels = hypot(deltaXPixels, deltaYPixels)
        if (observedFacePixels <= MIN_OBSERVED_SIZE_PIXELS) return null
        return focalPixels * config.priors.anthropometrics.faceWidthMeters /
            observedFacePixels
    }

    private fun angleEstimate(
        value: AngleDegrees,
        source: MetadataSource,
        profile: SourceConfidenceProfile,
        observability: Confidence,
        crossCheck: Confidence,
    ): MetadataEstimate<AngleDegrees> = estimate(
        value = value,
        source = source,
        profile = profile,
        observability = observability,
        crossCheck = crossCheck,
        calibration = EstimateCalibration.AbsoluteError(
            config.calibration.pitchRollAbsoluteErrorDegrees,
            AbsoluteErrorUnit.DEGREES,
        ),
    )

    private fun <T> exifEstimate(
        value: T,
        calibration: EstimateCalibration,
    ): MetadataEstimate<T> = estimate(
        value = value,
        source = MetadataSource.STANDARD_EXIF,
        profile = config.exifConfidence,
        observability = Confidence.CERTAIN,
        crossCheck = config.exifConfidence.crossCheckConsistency,
        calibration = calibration,
    )

    private fun <T> captureFallbackEstimate(value: T): MetadataEstimate<T> = MetadataEstimate(
        value = value,
        confidence = ConfidenceBreakdown(
            sourceReliability = Confidence.CERTAIN,
            calibratedEstimatorConfidence = Confidence.CERTAIN,
            observability = Confidence.CERTAIN,
            crossCheckConsistency = Confidence.CERTAIN,
        ),
        provenance = MetadataProvenance(
            primarySource = MetadataSource.CAMERA2_CAPTURE_RESULT,
            analysisVersion = config.analysisVersion,
        ),
        calibration = EstimateCalibration.Uncalibrated,
    )

    private fun <T> priorEstimate(value: T): MetadataEstimate<T> = estimate(
        value = value,
        source = MetadataSource.STATISTICAL_PRIOR,
        profile = config.priorConfidence,
        observability = Confidence.NONE,
        crossCheck = config.priorConfidence.crossCheckConsistency,
        calibration = EstimateCalibration.Uncalibrated,
    )

    private fun <T> estimate(
        value: T,
        source: MetadataSource,
        profile: SourceConfidenceProfile,
        observability: Confidence,
        crossCheck: Confidence,
        calibration: EstimateCalibration,
    ): MetadataEstimate<T> = MetadataEstimate(
        value = value,
        confidence = ConfidenceBreakdown(
            sourceReliability = profile.sourceReliability,
            calibratedEstimatorConfidence = profile.calibratedEstimatorConfidence,
            observability = observability,
            crossCheckConsistency = crossCheck,
        ),
        provenance = MetadataProvenance(
            primarySource = source,
            analysisVersion = config.analysisVersion,
        ),
        calibration = calibration,
    )

    private fun NormalizedLandmarkObservation.isObservable(): Boolean =
        minOf(visibility.value, presence.value) >=
            config.minimumLandmarkObservability.value

    private fun com.poseby.poby.core.domain.entities.BoundingBox.boundingBoxHeight(): Double =
        (bottom - top).toDouble()

    private fun TemplateMetadata.toPobyRecord(
        analysisVersion: com.poseby.poby.core.domain.livetemplate.AnalysisVersion,
    ): PobyMetadataRecord = when (this) {
        is TemplateMetadata.FullGuidance -> PobyMetadataRecord(
            analysisVersion = analysisVersion,
            personCount = personCount,
            subjectBoundingBox = outline.boundingBox,
            croppedRegions = framing.croppedRegions,
            pitch = pitch,
            roll = roll,
            zoomRatio = zoomRatio,
            cameraFacing = cameraFacing,
            subjectDistance = subjectDistance,
            horizontalFieldOfView = horizontalFieldOfView,
            verticalFieldOfView = verticalFieldOfView,
            lensClass = lensClass,
            faceYaw = outline.faceYaw,
            facePose = outline.facePose,
            faceExpression = outline.faceExpression,
            bodyPose = outline.bodyPose,
            faceJaw = outline.faceJaw,
        )

        is TemplateMetadata.OutlineOnly -> PobyMetadataRecord(
            analysisVersion = analysisVersion,
            personCount = personCount,
            subjectBoundingBox = outline.boundingBox,
            croppedRegions = emptySet(),
            pitch = null,
            roll = null,
            zoomRatio = null,
            cameraFacing = null,
            subjectDistance = null,
            horizontalFieldOfView = null,
            verticalFieldOfView = null,
            lensClass = null,
            faceYaw = outline.faceYaw,
            facePose = outline.facePose,
            faceExpression = outline.faceExpression,
            bodyPose = outline.bodyPose,
            faceJaw = outline.faceJaw,
        )
    }

    companion object {
        private const val NO_PERSON_COUNT = 0
        private const val SINGLE_PERSON_COUNT = 1
        private const val MIN_POSITIVE_VALUE = 0.0
        private const val FULL_FRAME_WIDTH_MILLIMETERS = 36.0
        private const val MIN_OBSERVED_SIZE_PIXELS = 1.0

        private const val LEFT_SHOULDER_INDEX = 11
        private const val RIGHT_SHOULDER_INDEX = 12
        private const val LEFT_EAR_INDEX = 7
        private const val RIGHT_EAR_INDEX = 8

        private val REQUIRED_FULL_BODY_REGIONS = setOf(
            BodyRegion.HEAD,
            BodyRegion.LEFT_FOOT,
            BodyRegion.RIGHT_FOOT,
        )
        private val FRONT_CAMERA_TOKENS = setOf("front", "selfie", "user")
        private val REAR_CAMERA_TOKENS = setOf("rear", "back", "main")
    }
}
