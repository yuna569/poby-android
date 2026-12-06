package com.poseby.poby.core.domain.livetemplate.extraction

import com.poseby.poby.core.domain.livetemplate.AnalysisVersion
import com.poseby.poby.core.domain.livetemplate.AngleDegrees
import com.poseby.poby.core.domain.livetemplate.CameraFacing
import com.poseby.poby.core.domain.livetemplate.Confidence
import com.poseby.poby.core.domain.livetemplate.ConfidenceBreakdown
import com.poseby.poby.core.domain.livetemplate.DistanceMeters
import com.poseby.poby.core.domain.livetemplate.EstimateCalibration
import com.poseby.poby.core.domain.livetemplate.MetadataEstimate
import com.poseby.poby.core.domain.livetemplate.MetadataProvenance
import com.poseby.poby.core.domain.livetemplate.MetadataSource
import com.poseby.poby.core.domain.livetemplate.ZoomRatio

object TemplateExtractionTestFixtures {
    fun config(): TemplateExtractionConfig {
        val confidence = SourceConfidenceProfile(
            sourceReliability = Confidence.CERTAIN,
            calibratedEstimatorConfidence = Confidence.CERTAIN,
            crossCheckConsistency = Confidence.CERTAIN,
        )
        return TemplateExtractionConfig(
            analysisVersion = AnalysisVersion(ANALYSIS_VERSION),
            exifConfidence = confidence,
            geometryConfidence = confidence,
            poseConfidence = confidence,
            faceConfidence = confidence,
            priorConfidence = confidence,
            minimumLandmarkObservability = Confidence.of(MINIMUM_LANDMARK_OBSERVABILITY),
            priors = TemplateExtractionPriors(
                pitch = AngleDegrees(DEFAULT_PITCH_DEGREES),
                roll = AngleDegrees(DEFAULT_ROLL_DEGREES),
                zoomRatio = ZoomRatio(DEFAULT_ZOOM_RATIO),
                cameraFacing = CameraFacing.REAR,
                subjectDistance = DistanceMeters(DEFAULT_DISTANCE_METERS),
                anthropometrics = AnthropometricPriors(
                    fullBodyHeightMeters = FULL_BODY_HEIGHT_METERS,
                    shoulderWidthMeters = SHOULDER_WIDTH_METERS,
                    faceWidthMeters = FACE_WIDTH_METERS,
                ),
                referenceWideFocalLength35mm = REFERENCE_FOCAL_LENGTH_35MM,
            ),
            calibration = TemplateExtractionCalibration(
                pitchRollAbsoluteErrorDegrees = PITCH_ROLL_ERROR_DEGREES,
                distanceRelativeError = DISTANCE_RELATIVE_ERROR,
                categoricalErrorProbability = Confidence.of(CATEGORICAL_ERROR_PROBABILITY),
            ),
        )
    }

    fun <T> estimate(
        value: T,
        source: MetadataSource = MetadataSource.POBY_METADATA,
        calibration: EstimateCalibration = EstimateCalibration.Uncalibrated,
    ): MetadataEstimate<T> = MetadataEstimate(
        value = value,
        confidence = ConfidenceBreakdown(
            sourceReliability = Confidence.CERTAIN,
            calibratedEstimatorConfidence = Confidence.CERTAIN,
            observability = Confidence.CERTAIN,
            crossCheckConsistency = Confidence.CERTAIN,
        ),
        provenance = MetadataProvenance(
            primarySource = source,
            analysisVersion = AnalysisVersion(ANALYSIS_VERSION),
        ),
        calibration = calibration,
    )

    private const val ANALYSIS_VERSION = "test-v1"
    private const val MINIMUM_LANDMARK_OBSERVABILITY = 0.5
    private const val DEFAULT_PITCH_DEGREES = 0.0
    private const val DEFAULT_ROLL_DEGREES = 0.0
    private const val DEFAULT_ZOOM_RATIO = 1.0
    private const val DEFAULT_DISTANCE_METERS = 1.0
    private const val FULL_BODY_HEIGHT_METERS = 1.7
    private const val SHOULDER_WIDTH_METERS = 0.4
    private const val FACE_WIDTH_METERS = 0.15
    private const val REFERENCE_FOCAL_LENGTH_35MM = 24.0
    private const val PITCH_ROLL_ERROR_DEGREES = 8.0
    private const val DISTANCE_RELATIVE_ERROR = 0.35
    private const val CATEGORICAL_ERROR_PROBABILITY = 0.5
}
