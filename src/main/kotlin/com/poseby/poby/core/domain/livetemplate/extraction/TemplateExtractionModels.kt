package com.poseby.poby.core.domain.livetemplate.extraction

import com.poseby.poby.core.domain.livetemplate.FaceExpression
import com.poseby.poby.core.domain.livetemplate.FacePose

import com.poseby.poby.core.domain.entities.BoundingBox
import com.poseby.poby.core.domain.livetemplate.AnalysisVersion
import com.poseby.poby.core.domain.livetemplate.AngleDegrees
import com.poseby.poby.core.domain.livetemplate.BodyRegion
import com.poseby.poby.core.domain.livetemplate.CameraFacing
import com.poseby.poby.core.domain.livetemplate.Confidence
import com.poseby.poby.core.domain.livetemplate.DistanceMeters
import com.poseby.poby.core.domain.livetemplate.FieldOfViewDegrees
import com.poseby.poby.core.domain.livetemplate.LensClass
import com.poseby.poby.core.domain.livetemplate.MetadataEstimate
import com.poseby.poby.core.domain.livetemplate.SubjectOutline
import com.poseby.poby.core.domain.livetemplate.SubjectSilhouette
import com.poseby.poby.core.domain.livetemplate.FaceJawContour
import com.poseby.poby.core.domain.livetemplate.TemplateAspectRatio
import com.poseby.poby.core.domain.livetemplate.TemplateMetadata
import com.poseby.poby.core.domain.livetemplate.ZoomRatio

data class ImageDimensions(
    val widthPixels: Int,
    val heightPixels: Int,
) {
    init {
        require(widthPixels > MIN_DIMENSION_PIXELS && heightPixels > MIN_DIMENSION_PIXELS) {
            "Image dimensions must be positive."
        }
    }

    val aspectRatio: Double
        get() = widthPixels.toDouble() / heightPixels

    companion object {
        private const val MIN_DIMENSION_PIXELS = 0
    }
}

data class StandardExifObservation(
    val orientation: Int?,
    val dimensions: ImageDimensions?,
    val make: String?,
    val model: String?,
    val lensMake: String?,
    val lensModel: String?,
    val focalLengthMillimeters: Double?,
    val focalLength35mm: Double?,
    val digitalZoomRatio: Double?,
    val subjectDistanceMeters: Double?,
    val subjectArea: BoundingBox?,
)

/**
 * Camera priors captured from the original source before resize/crop normalization removes EXIF.
 *
 * Orientation and dimensions are deliberately absent. They describe the current byte payload and
 * must be read from that payload so an already-normalized image is never rotated a second time.
 * Location and capture-time metadata are not needed for extraction and are never threaded here.
 */
data class TemplateSourceCameraMetadata(
    val make: String?,
    val model: String?,
    val focalLengthMillimeters: Double?,
    val focalLength35mm: Double?,
    val zoomRatio: Double?,
    val lensMake: String? = null,
    val lensModel: String? = null,
    /** Subject fields are stripped before this original camera record enters the pipeline. */
    val pobyCameraMetadata: PobyMetadataRecord? = null,
    /** Shutter-state values are consumed only after actual POBY and standard EXIF evidence. */
    val captureFallbackZoomRatio: ZoomRatio? = null,
    val captureFallbackCameraFacing: CameraFacing? = null,
) {
    init {
        require(make == null || make.isNotBlank()) { "Camera make must not be blank." }
        require(model == null || model.isNotBlank()) { "Camera model must not be blank." }
        require(lensMake == null || lensMake.isNotBlank()) { "Lens make must not be blank." }
        require(lensModel == null || lensModel.isNotBlank()) { "Lens model must not be blank." }
        require(focalLengthMillimeters.isPositiveFiniteOrNull()) {
            "Focal length must be positive and finite."
        }
        require(focalLength35mm.isPositiveFiniteOrNull()) {
            "35mm focal length must be positive and finite."
        }
        require(zoomRatio.isPositiveFiniteOrNull()) {
            "Zoom ratio must be positive and finite."
        }
    }
}

private fun Double?.isPositiveFiniteOrNull(): Boolean =
    this == null || (isFinite() && this > 0.0)

data class PobyMetadataRecord(
    val analysisVersion: AnalysisVersion,
    val personCount: Int?,
    val subjectBoundingBox: BoundingBox?,
    val croppedRegions: Set<BodyRegion>,
    val pitch: MetadataEstimate<AngleDegrees>?,
    val roll: MetadataEstimate<AngleDegrees>?,
    val zoomRatio: MetadataEstimate<ZoomRatio>?,
    val cameraFacing: MetadataEstimate<CameraFacing>?,
    val subjectDistance: MetadataEstimate<DistanceMeters>?,
    val horizontalFieldOfView: MetadataEstimate<FieldOfViewDegrees>?,
    val verticalFieldOfView: MetadataEstimate<FieldOfViewDegrees>?,
    val lensClass: MetadataEstimate<LensClass>?,
    val faceYaw: AngleDegrees? = null,
    val facePose: FacePose? = null,
    val faceExpression: FaceExpression? = null,
    val bodyPose: com.poseby.poby.core.domain.livetemplate.BodyPose? = null,
    val faceJaw: FaceJawContour? = null,
    val captureGuideId: String? = null,
    /** Clockwise guide rotation in the encoded photograph's coordinate system. */
    val captureGuideRotationDegrees: Int = 0,
) {
    init {
        require(personCount == null || personCount >= MIN_PERSON_COUNT) {
            "personCount must not be negative."
        }
        require(captureGuideId == null || CaptureGuideIdPolicy.isValid(captureGuideId)) {
            "captureGuideId must use the persisted guide ID format."
        }
    }

    companion object {
        private const val MIN_PERSON_COUNT = 0
    }
}

object CaptureGuideIdPolicy {
    private val persistedGuideId = Regex("[A-Za-z0-9_-]+")

    fun isValid(value: String): Boolean = persistedGuideId.matches(value)

    fun validOrNull(value: String?): String? = value?.takeIf(::isValid)
}

data class NormalizedLandmarkObservation(
    val x: Double,
    val y: Double,
    val z: Double,
    val visibility: Confidence,
    val presence: Confidence,
) {
    init {
        require(x.isFinite() && y.isFinite() && z.isFinite()) {
            "Landmark coordinates must be finite."
        }
    }
}

data class PoseObservation(
    val landmarks: List<NormalizedLandmarkObservation>,
    val worldLandmarks: List<NormalizedLandmarkObservation>,
) {
    val observability: Confidence = landmarks
        .map { landmark ->
            minOf(landmark.visibility.value, landmark.presence.value)
        }
        .average()
        .takeIf(Double::isFinite)
        ?.let(Confidence::of)
        ?: Confidence.NONE
}

data class PersonAnalysisObservation(
    val poses: List<PoseObservation>,
    val faceCount: Int = NO_DETECTED_FACE,
    val faceRoll: AngleDegrees? = null,
    val croppedRegions: Set<BodyRegion> = emptySet(),
    val analysisSucceeded: Boolean = true,
) {
    init {
        require(analysisSucceeded || poses.isEmpty()) {
            "Unavailable person analysis must not contain poses."
        }
        require(faceCount >= NO_DETECTED_FACE) {
            "Detected face count must not be negative."
        }
    }

    val poseCount: Int
        get() = poses.size

    val personCount: Int
        get() = maxOf(poseCount, faceCount)

    companion object {
        private const val NO_DETECTED_FACE = 0

        fun unavailable(): PersonAnalysisObservation = PersonAnalysisObservation(
            poses = emptyList(),
            analysisSucceeded = false,
        )
    }
}

data class CameraCalibrationObservation(
    val pitch: AngleDegrees?,
    val roll: AngleDegrees?,
    val observability: Confidence,
    val crossCheckConsistency: Confidence,
    val geometryDiagnostics: GeometryCalibrationDiagnostics? = null,
    val pitchEstimate: MetadataEstimate<AngleDegrees>? = null,
    val rollEstimate: MetadataEstimate<AngleDegrees>? = null,
)

data class TemplateExtractionObservations(
    val outline: SubjectOutline,
    val dimensions: ImageDimensions,
    val standardExif: StandardExifObservation?,
    val pobyMetadata: PobyMetadataRecord?,
    val people: PersonAnalysisObservation,
    val cameraCalibration: CameraCalibrationObservation?,
    val croppedRegions: Set<BodyRegion>,
    val captureFallbackZoomRatio: ZoomRatio? = null,
    val captureFallbackCameraFacing: CameraFacing? = null,
)

data class NormalizedTemplateImage(
    val jpegBytes: ByteArray,
    val dimensions: ImageDimensions,
) {
    init {
        require(jpegBytes.isNotEmpty()) { "Normalized image must not be empty." }
    }
}

data class ForegroundObservation(
    val outlinePngBytes: ByteArray,
    val boundingBox: BoundingBox,
    val sourceAspectRatio: Double,
    val silhouette: SubjectSilhouette,
    val detectedFaceCount: Int = NO_DETECTED_FACE,
    val detectedFaceRoll: AngleDegrees? = null,
    val faceJaw: FaceJawContour? = null,
    val faceYaw: AngleDegrees? = null,
    val facePose: FacePose? = null,
    val faceExpression: FaceExpression? = null,
) {
    init {
        require(outlinePngBytes.isNotEmpty()) { "Foreground outline must not be empty." }
        require(sourceAspectRatio.isFinite() && sourceAspectRatio > MIN_ASPECT_RATIO) {
            "Foreground aspect ratio must be finite and positive."
        }
        require(detectedFaceCount >= NO_DETECTED_FACE) {
            "Detected face count must not be negative."
        }
    }

    companion object {
        private const val MIN_ASPECT_RATIO = 0.0
        private const val NO_DETECTED_FACE = 0
    }
}

fun interface TemplateImageNormalizer {
    fun normalize(
        sourceBytes: ByteArray,
        exifOrientation: Int?,
    ): NormalizedTemplateImage
}

fun interface ForegroundAnalyzer {
    suspend fun analyze(
        image: NormalizedTemplateImage,
        detectedPoseCount: Int,
    ): ForegroundObservation?
}

fun interface PersonAnalyzer {
    suspend fun analyze(image: NormalizedTemplateImage): PersonAnalysisObservation
}

fun interface CameraCalibrationAnalyzer {
    suspend fun analyze(
        image: NormalizedTemplateImage,
        standardExif: StandardExifObservation?,
    ): CameraCalibrationObservation?
}

data class ExtractedTemplateArtifacts(
    val normalizedSourceBytes: ByteArray,
    val outlinePngBytes: ByteArray,
    val aspectRatio: TemplateAspectRatio,
    val metadata: TemplateMetadata,
    val pobyMetadata: PobyMetadataRecord,
)

sealed interface TemplatePipelineResult {
    data class Success(
        val artifacts: ExtractedTemplateArtifacts,
    ) : TemplatePipelineResult

    data object InvalidImage : TemplatePipelineResult
    data object ForegroundUnavailable : TemplatePipelineResult

    data class AnalysisFailed(
        val reason: String,
    ) : TemplatePipelineResult

    data class MetadataWriteFailed(
        val reason: String,
    ) : TemplatePipelineResult
}

data class EstimatedTemplateMetadata(
    val metadata: TemplateMetadata,
    val pobyMetadata: PobyMetadataRecord,
)

data class SourceConfidenceProfile(
    val sourceReliability: Confidence,
    val calibratedEstimatorConfidence: Confidence,
    val crossCheckConsistency: Confidence,
)

data class AnthropometricPriors(
    val fullBodyHeightMeters: Double,
    val shoulderWidthMeters: Double,
    val faceWidthMeters: Double,
) {
    init {
        require(
            fullBodyHeightMeters.isFinite() &&
                shoulderWidthMeters.isFinite() &&
                faceWidthMeters.isFinite() &&
                fullBodyHeightMeters > MIN_LENGTH_METERS &&
                shoulderWidthMeters > MIN_LENGTH_METERS &&
                faceWidthMeters > MIN_LENGTH_METERS,
        ) {
            "Anthropometric priors must be finite and positive."
        }
    }

    companion object {
        private const val MIN_LENGTH_METERS = 0.0
    }
}

data class TemplateExtractionPriors(
    val pitch: AngleDegrees,
    val roll: AngleDegrees,
    val zoomRatio: ZoomRatio,
    val cameraFacing: CameraFacing,
    val subjectDistance: DistanceMeters,
    val anthropometrics: AnthropometricPriors,
    val referenceWideFocalLength35mm: Double?,
) {
    init {
        require(
            referenceWideFocalLength35mm == null ||
                referenceWideFocalLength35mm.isFinite() &&
                referenceWideFocalLength35mm > MIN_FOCAL_LENGTH_MILLIMETERS,
        ) {
            "Reference focal length must be finite and positive."
        }
    }

    companion object {
        private const val MIN_FOCAL_LENGTH_MILLIMETERS = 0.0
    }
}

data class TemplateExtractionCalibration(
    val pitchRollAbsoluteErrorDegrees: Double,
    val distanceRelativeError: Double,
    val categoricalErrorProbability: Confidence,
) {
    init {
        require(
            pitchRollAbsoluteErrorDegrees.isFinite() &&
                pitchRollAbsoluteErrorDegrees >= MIN_ERROR &&
                distanceRelativeError.isFinite() &&
                distanceRelativeError >= MIN_ERROR,
        ) {
            "Calibration errors must be finite and non-negative."
        }
    }

    companion object {
        private const val MIN_ERROR = 0.0
    }
}

data class TemplateExtractionConfig(
    val analysisVersion: AnalysisVersion,
    val exifConfidence: SourceConfidenceProfile,
    val geometryConfidence: SourceConfidenceProfile,
    val poseConfidence: SourceConfidenceProfile,
    val faceConfidence: SourceConfidenceProfile,
    val priorConfidence: SourceConfidenceProfile,
    val minimumLandmarkObservability: Confidence,
    val priors: TemplateExtractionPriors,
    val calibration: TemplateExtractionCalibration,
)
