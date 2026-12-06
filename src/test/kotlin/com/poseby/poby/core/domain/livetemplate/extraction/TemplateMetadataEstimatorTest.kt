package com.poseby.poby.core.domain.livetemplate.extraction

import com.poseby.poby.core.domain.entities.BoundingBox
import com.poseby.poby.core.domain.livetemplate.AngleDegrees
import com.poseby.poby.core.domain.livetemplate.EstimateCalibration
import com.poseby.poby.core.domain.livetemplate.BodyRegion
import com.poseby.poby.core.domain.livetemplate.CameraFacing
import com.poseby.poby.core.domain.livetemplate.Confidence
import com.poseby.poby.core.domain.livetemplate.DistanceMeters
import com.poseby.poby.core.domain.livetemplate.FaceJawContour
import com.poseby.poby.core.domain.livetemplate.MetadataSource
import com.poseby.poby.core.domain.livetemplate.NormalizedImagePoint
import com.poseby.poby.core.domain.livetemplate.OutlineOnlyReason
import com.poseby.poby.core.domain.livetemplate.SubjectOutline
import com.poseby.poby.core.domain.livetemplate.TemplateAssetId
import com.poseby.poby.core.domain.livetemplate.TemplateMetadata
import com.poseby.poby.core.domain.livetemplate.ZoomRatio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import kotlin.math.tan

class TemplateMetadataEstimatorTest {
    private val estimator = TemplateMetadataEstimator(TemplateExtractionTestFixtures.config())

    @Test
    fun expressionEvidenceIsPreservedForFullAndOutlineOnlyGuideMetadata() {
        val expression = com.poseby.poby.core.domain.livetemplate.FaceExpression(1, smile = 0.9)
        for (count in listOf(NO_PERSON_COUNT, SINGLE_PERSON_COUNT, MULTIPLE_PERSON_COUNT)) {
            val input = observations(outline().copy(faceExpression = expression), poseCount = count)
            val result = estimator.estimate(input)
            assertEquals(expression, result.metadata.outline.faceExpression)
            assertEquals(expression, result.pobyMetadata.faceExpression)
        }
    }

    @Test
    fun modelCameraAnglesAreNotReusedOrRelabelledAsGeometry() {
        val measured = com.poseby.poby.core.domain.livetemplate.LiveTemplateTestFixtures.fullMetadata().pitch
        val estimate = measured.copy(provenance = measured.provenance.copy(
            primarySource = MetadataSource.CAMERA_CALIBRATION_MODEL,
            analysisVersion = com.poseby.poby.core.domain.livetemplate.AnalysisVersion(
                "geocalib-pinhole-onnx-fp16-weights-fp32-compute-v1+pinhole-rp-lm-v1")))
        for (count in listOf(NO_PERSON_COUNT, SINGLE_PERSON_COUNT)) {
            val result = estimator.estimate(observations(outline(), poseCount = count).copy(
                cameraCalibration = CameraCalibrationObservation(estimate.value, null,
                    Confidence.CERTAIN, Confidence.NONE, pitchEstimate = estimate, rollEstimate = estimate)))
            assertEquals(null, result.pobyMetadata.pitch?.takeIf { it.provenance.primarySource != MetadataSource.STATISTICAL_PRIOR })
            assertEquals(null, result.pobyMetadata.roll?.takeIf { it.provenance.primarySource != MetadataSource.STATISTICAL_PRIOR })
            if (count == SINGLE_PERSON_COUNT) {
                assertEquals(MetadataSource.STATISTICAL_PRIOR, (result.metadata as TemplateMetadata.FullGuidance).pitch.provenance.primarySource)
            }
        }
    }

    @Test
    fun zeroPosePeople_preservesForegroundAsOutlineOnlyTemplate() {
        val outline = outline()

        val result = estimator.estimate(observations(outline, poseCount = NO_PERSON_COUNT))
        val metadata = result.metadata as TemplateMetadata.OutlineOnly

        assertSame(outline, metadata.outline)
        assertEquals(NO_PERSON_COUNT, metadata.personCount)
        assertEquals(OutlineOnlyReason.NO_PERSON, metadata.reason)
        assertEquals(outline.boundingBox, result.pobyMetadata.subjectBoundingBox)
    }

    @Test
    fun multiplePosePeople_preservesForegroundAsOutlineOnlyTemplate() {
        val outline = outline()

        val result = estimator.estimate(observations(outline, poseCount = MULTIPLE_PERSON_COUNT))
        val metadata = result.metadata as TemplateMetadata.OutlineOnly

        assertSame(outline, metadata.outline)
        assertEquals(MULTIPLE_PERSON_COUNT, metadata.personCount)
        assertEquals(OutlineOnlyReason.MULTIPLE_PEOPLE, metadata.reason)
        assertEquals(outline.boundingBox, result.pobyMetadata.subjectBoundingBox)
    }

    @Test
    fun unavailablePoseAnalysis_preservesForegroundAsOutlineOnlyTemplate() {
        val outline = outline()
        val input = observations(outline, poseCount = NO_PERSON_COUNT).copy(
            people = PersonAnalysisObservation.unavailable(),
        )

        val result = estimator.estimate(input)
        val metadata = result.metadata as TemplateMetadata.OutlineOnly

        assertSame(outline, metadata.outline)
        assertEquals(OutlineOnlyReason.ANALYSIS_UNAVAILABLE, metadata.reason)
    }

    @Test
    fun faceWithoutPoseOrEyeAxis_usesRollPriorInsteadOfDroppingMetadata() {
        val outline = outline()
        val input = observations(outline, poseCount = NO_PERSON_COUNT).copy(
            people = PersonAnalysisObservation(
                poses = emptyList(),
                faceCount = SINGLE_PERSON_COUNT,
            ),
        )

        val result = estimator.estimate(input)
        val metadata = result.metadata as TemplateMetadata.FullGuidance

        assertEquals(SINGLE_PERSON_COUNT, metadata.personCount)
        assertEquals(
            MetadataSource.STATISTICAL_PRIOR,
            metadata.roll.provenance.primarySource,
        )
        assertEquals(
            TemplateExtractionTestFixtures.config().priors.roll,
            metadata.roll.value,
        )
        assertEquals(metadata.roll, result.pobyMetadata.roll)
    }

    @Test
    fun faceGuidance_isCopiedIntoPobyMetadataRecord() {
        val faceYaw = AngleDegrees(FACE_YAW_DEGREES)
        val faceJaw = faceJaw()
        val outline = outline(
            faceYaw = faceYaw,
            faceJaw = faceJaw,
        )
        val input = observations(outline, poseCount = NO_PERSON_COUNT).copy(
            people = PersonAnalysisObservation(
                poses = emptyList(),
                faceCount = SINGLE_PERSON_COUNT,
            ),
        )

        val result = estimator.estimate(input)

        assertEquals(faceYaw, result.pobyMetadata.faceYaw)
        assertEquals(faceJaw, result.pobyMetadata.faceJaw)
    }

    @Test
    fun faceEyeAxisIsNotUsedForCameraRoll() {
        val input = observations(outline(), poseCount = NO_PERSON_COUNT).copy(
            people = PersonAnalysisObservation(
                poses = emptyList(),
                faceCount = SINGLE_PERSON_COUNT,
                faceRoll = AngleDegrees(FACE_ROLL_DEGREES),
            ),
        )

        val metadata = estimator.estimate(input).metadata as TemplateMetadata.FullGuidance

        assertEquals(TemplateExtractionTestFixtures.config().priors.roll.value, metadata.roll.value.value, DOUBLE_DELTA)
        assertEquals(
            MetadataSource.STATISTICAL_PRIOR,
            metadata.roll.provenance.primarySource,
        )
    }

    @Test
    fun measuredSensorPitch_hasPriorityOverExifGeometryAndPriors() {
        val poby = PobyMetadataRecord(
            analysisVersion = TemplateExtractionTestFixtures.config().analysisVersion,
            personCount = SINGLE_PERSON_COUNT,
            subjectBoundingBox = outline().boundingBox,
            croppedRegions = setOf(BodyRegion.LEFT_FOOT),
            pitch = TemplateExtractionTestFixtures.estimate(
                AngleDegrees(POBY_PITCH_DEGREES),
                source = MetadataSource.ROTATION_VECTOR_SENSOR,
            ),
            roll = TemplateExtractionTestFixtures.estimate(AngleDegrees(POBY_ROLL_DEGREES), source = MetadataSource.ROTATION_VECTOR_SENSOR),
            zoomRatio = TemplateExtractionTestFixtures.estimate(ZoomRatio(POBY_ZOOM_RATIO)),
            cameraFacing = TemplateExtractionTestFixtures.estimate(CameraFacing.FRONT),
            subjectDistance = TemplateExtractionTestFixtures.estimate(
                DistanceMeters(POBY_DISTANCE_METERS),
            ),
            horizontalFieldOfView = null,
            verticalFieldOfView = null,
            lensClass = null,
        )
        val input = observations(outline(), poseCount = SINGLE_PERSON_COUNT).copy(
            pobyMetadata = poby,
            standardExif = standardExif(),
            cameraCalibration = CameraCalibrationObservation(
                pitch = AngleDegrees(GEOMETRY_PITCH_DEGREES),
                roll = AngleDegrees(GEOMETRY_ROLL_DEGREES),
                observability = Confidence.CERTAIN,
                crossCheckConsistency = Confidence.CERTAIN,
            ),
            croppedRegions = poby.croppedRegions,
        )

        val metadata = estimator.estimate(input).metadata as TemplateMetadata.FullGuidance

        assertEquals(POBY_PITCH_DEGREES, metadata.pitch.value.value, DOUBLE_DELTA)
        assertEquals(POBY_ROLL_DEGREES, metadata.roll.value.value, DOUBLE_DELTA)
        assertEquals(POBY_ZOOM_RATIO, metadata.zoomRatio.value.value, DOUBLE_DELTA)
        assertEquals(CameraFacing.FRONT, metadata.cameraFacing.value)
        assertEquals(POBY_DISTANCE_METERS, metadata.subjectDistance.value.value, DOUBLE_DELTA)
        assertEquals(setOf(BodyRegion.LEFT_FOOT), metadata.framing.croppedRegions)
    }

    @Test
    fun persistedPriorAndLegacyPitch_doNotShadowNewGeometry() {
        listOf(MetadataSource.STATISTICAL_PRIOR, MetadataSource.POBY_METADATA,
            MetadataSource.VANISHING_POINT_GEOMETRY).forEach { source ->
            val input = observations(outline(), poseCount = SINGLE_PERSON_COUNT)
            val saved = estimator.estimate(input).pobyMetadata.copy(
                pitch = TemplateExtractionTestFixtures.estimate(AngleDegrees(POBY_PITCH_DEGREES), source),
            )
            val refreshed = estimator.estimate(input.copy(
                pobyMetadata = saved,
                cameraCalibration = CameraCalibrationObservation(
                    pitch = AngleDegrees(GEOMETRY_PITCH_DEGREES),
                    roll = null,
                    observability = Confidence.CERTAIN,
                    crossCheckConsistency = Confidence.CERTAIN,
                ),
            )).metadata as TemplateMetadata.FullGuidance
            assertEquals(GEOMETRY_PITCH_DEGREES, refreshed.pitch.value.value, DOUBLE_DELTA)
            assertEquals(EstimateCalibration.Uncalibrated, refreshed.pitch.calibration)
            assertEquals(null, refreshed.pitch.pitchEvidence?.calibration)
        }
    }

    @Test
    fun uncalibratedEmbeddedPitchFromOldPolicy_isReanalyzed() {
        val input = observations(outline(), poseCount = SINGLE_PERSON_COUNT).copy(
            cameraCalibration = CameraCalibrationObservation(
                pitch = AngleDegrees(POBY_PITCH_DEGREES),
                roll = null,
                observability = Confidence.CERTAIN,
                crossCheckConsistency = Confidence.CERTAIN,
            ),
        )
        val saved = estimator.estimate(input).pobyMetadata
        val savedPitch = requireNotNull(saved.pitch)
        val stale = saved.copy(pitch = savedPitch.copy(
            pitchEvidence = requireNotNull(savedPitch.pitchEvidence).copy(policyVersion = "older-policy"),
        ))
        val refreshed = estimator.estimate(input.copy(
            pobyMetadata = stale,
            cameraCalibration = requireNotNull(input.cameraCalibration).copy(pitch = AngleDegrees(GEOMETRY_PITCH_DEGREES)),
        )).metadata as TemplateMetadata.FullGuidance
        assertEquals(GEOMETRY_PITCH_DEGREES, refreshed.pitch.value.value, DOUBLE_DELTA)
    }

    @Test
    fun standardExifAndGeometry_areUsedBeforeStatisticalPriors() {
        val input = observations(outline(), poseCount = SINGLE_PERSON_COUNT).copy(
            standardExif = standardExif(),
            cameraCalibration = CameraCalibrationObservation(
                pitch = AngleDegrees(GEOMETRY_PITCH_DEGREES),
                roll = AngleDegrees(GEOMETRY_ROLL_DEGREES),
                observability = Confidence.CERTAIN,
                crossCheckConsistency = Confidence.CERTAIN,
            ),
        )

        val metadata = estimator.estimate(input).metadata as TemplateMetadata.FullGuidance

        assertEquals(GEOMETRY_PITCH_DEGREES, metadata.pitch.value.value, DOUBLE_DELTA)
        assertEquals(TemplateExtractionTestFixtures.config().priors.roll.value, metadata.roll.value.value, DOUBLE_DELTA)
        assertEquals(EXIF_ZOOM_RATIO, metadata.zoomRatio.value.value, DOUBLE_DELTA)
        assertEquals(CameraFacing.FRONT, metadata.cameraFacing.value)
        assertEquals(EXIF_DISTANCE_METERS, metadata.subjectDistance.value.value, DOUBLE_DELTA)
        assertEquals(MetadataSource.STANDARD_EXIF, metadata.zoomRatio.provenance.primarySource)
        assertEquals(
            MetadataSource.VANISHING_POINT_GEOMETRY,
            metadata.pitch.provenance.primarySource,
        )
    }

    @Test
    fun bodyPoseDoesNotDefineCameraRollInEitherOrientation() {
        listOf(PORTRAIT_DIMENSIONS, LANDSCAPE_DIMENSIONS).forEach { dimensions ->
            val input = observations(outline(), poseCount = NO_PERSON_COUNT).copy(
                dimensions = dimensions,
                people = PersonAnalysisObservation(
                    poses = listOf(poseForUserRoll(dimensions, USER_RIGHT_ROLL_DEGREES)),
                ),
            )

            val metadata = estimator.estimate(input).metadata as TemplateMetadata.FullGuidance

            assertEquals(
                TemplateExtractionTestFixtures.config().priors.roll.value,
                metadata.roll.value.value,
                ROLL_DOUBLE_DELTA,
            )
            assertEquals(
                MetadataSource.STATISTICAL_PRIOR,
                metadata.roll.provenance.primarySource,
            )
        }
    }

    @Test
    fun geometricDistance_usesLargerOfOpticalEquivalentAndTotalZoom() {
        val wideCamera = observations(outline(), poseCount = SINGLE_PERSON_COUNT).copy(
            standardExif = standardExif().copy(
                focalLength35mm = REFERENCE_WIDE_FOCAL_LENGTH_35MM,
                digitalZoomRatio = NO_DIGITAL_ZOOM_RATIO,
                subjectDistanceMeters = null,
            ),
        )
        val digitalZoom = wideCamera.copy(
            standardExif = requireNotNull(wideCamera.standardExif).copy(
                focalLength35mm = REFERENCE_WIDE_FOCAL_LENGTH_35MM,
                digitalZoomRatio = TOTAL_DIGITAL_ZOOM_RATIO,
            ),
        )
        val telephotoWithTotalZoom = wideCamera.copy(
            standardExif = requireNotNull(wideCamera.standardExif).copy(
                focalLength35mm = TELEPHOTO_FOCAL_LENGTH_35MM,
                digitalZoomRatio = TOTAL_DIGITAL_ZOOM_RATIO,
            ),
        )

        val baseDistance = fullGuidanceDistance(wideCamera)
        val digitalZoomDistance = fullGuidanceDistance(digitalZoom)
        val telephotoWithTotalZoomDistance = fullGuidanceDistance(telephotoWithTotalZoom)

        assertEquals(
            baseDistance * TOTAL_DIGITAL_ZOOM_RATIO,
            digitalZoomDistance,
            DOUBLE_DELTA,
        )
        assertEquals(
            digitalZoomDistance,
            telephotoWithTotalZoomDistance,
            DOUBLE_DELTA,
        )
    }

    @Test
    fun geometricDistance_doesNotShrinkOpticalEquivalentToSmallerDigitalZoom() {
        val opticalEquivalent = observations(outline(), poseCount = SINGLE_PERSON_COUNT).copy(
            standardExif = standardExif().copy(
                focalLength35mm = IPHONE_FOCAL_LENGTH_35MM,
                digitalZoomRatio = IPHONE_DIGITAL_ZOOM_RATIO,
                subjectDistanceMeters = null,
            ),
        )
        val opticalOnly = opticalEquivalent.copy(
            standardExif = requireNotNull(opticalEquivalent.standardExif).copy(
                digitalZoomRatio = NO_DIGITAL_ZOOM_RATIO,
            ),
        )

        assertEquals(
            fullGuidanceDistance(opticalOnly),
            fullGuidanceDistance(opticalEquivalent),
            DOUBLE_DELTA,
        )
    }

    private fun fullGuidanceDistance(
        observations: TemplateExtractionObservations,
    ): Double = (
        estimator.estimate(observations).metadata as TemplateMetadata.FullGuidance
        ).subjectDistance.value.value

    private fun standardExif(): StandardExifObservation = StandardExifObservation(
        orientation = null,
        dimensions = ImageDimensions(IMAGE_WIDTH_PIXELS, IMAGE_HEIGHT_PIXELS),
        make = null,
        model = "front camera",
        lensMake = null,
        lensModel = "selfie lens",
        focalLengthMillimeters = null,
        focalLength35mm = EXIF_FOCAL_LENGTH_35MM,
        digitalZoomRatio = EXIF_ZOOM_RATIO,
        subjectDistanceMeters = EXIF_DISTANCE_METERS,
        subjectArea = outline().boundingBox,
    )

    private fun observations(
        outline: SubjectOutline,
        poseCount: Int,
    ): TemplateExtractionObservations = TemplateExtractionObservations(
        outline = outline,
        dimensions = ImageDimensions(IMAGE_WIDTH_PIXELS, IMAGE_HEIGHT_PIXELS),
        standardExif = null,
        pobyMetadata = null,
        people = PersonAnalysisObservation(
            poses = List(poseCount) {
                PoseObservation(landmarks = emptyList(), worldLandmarks = emptyList())
            },
        ),
        cameraCalibration = null,
        croppedRegions = emptySet(),
    )

    private fun poseForUserRoll(
        dimensions: ImageDimensions,
        cameraRollDegrees: Double,
    ): PoseObservation {
        val imageAxisRadians = Math.toRadians(-cameraRollDegrees)
        val deltaXPixels = ROLL_AXIS_LENGTH_PIXELS
        val deltaYPixels = tan(imageAxisRadians) * deltaXPixels
        val centerXPixels = dimensions.widthPixels / HALF
        val centerYPixels = dimensions.heightPixels / HALF
        val imageLeft = observableLandmark(
            x = (centerXPixels - deltaXPixels / HALF) / dimensions.widthPixels,
            y = (centerYPixels - deltaYPixels / HALF) / dimensions.heightPixels,
        )
        val imageRight = observableLandmark(
            x = (centerXPixels + deltaXPixels / HALF) / dimensions.widthPixels,
            y = (centerYPixels + deltaYPixels / HALF) / dimensions.heightPixels,
        )
        val landmarks = MutableList(REQUIRED_POSE_LANDMARK_COUNT) {
            NormalizedLandmarkObservation(
                x = DEFAULT_LANDMARK_COORDINATE,
                y = DEFAULT_LANDMARK_COORDINATE,
                z = DEFAULT_LANDMARK_COORDINATE,
                visibility = Confidence.NONE,
                presence = Confidence.NONE,
            )
        }
        listOf(LEFT_SHOULDER_INDEX, LEFT_HIP_INDEX).forEach { index ->
            landmarks[index] = imageRight
        }
        listOf(RIGHT_SHOULDER_INDEX, RIGHT_HIP_INDEX).forEach { index ->
            landmarks[index] = imageLeft
        }
        return PoseObservation(
            landmarks = landmarks,
            worldLandmarks = emptyList(),
        )
    }

    private fun observableLandmark(
        x: Double,
        y: Double,
    ): NormalizedLandmarkObservation = NormalizedLandmarkObservation(
        x = x,
        y = y,
        z = DEFAULT_LANDMARK_COORDINATE,
        visibility = Confidence.CERTAIN,
        presence = Confidence.CERTAIN,
    )

    private fun outline(
        faceYaw: AngleDegrees? = null,
        faceJaw: FaceJawContour? = null,
    ): SubjectOutline = SubjectOutline(
        assetId = TemplateAssetId(OUTLINE_ASSET_ID),
        sourceAspectRatio = SOURCE_ASPECT_RATIO,
        boundingBox = BoundingBox(
            left = BOUNDING_BOX_LEFT,
            top = BOUNDING_BOX_TOP,
            right = BOUNDING_BOX_RIGHT,
            bottom = BOUNDING_BOX_BOTTOM,
        ),
        faceYaw = faceYaw,
        faceJaw = faceJaw,
    )

    private fun faceJaw(): FaceJawContour = FaceJawContour(
        listOf(
            NormalizedImagePoint(FACE_JAW_LEFT_X, FACE_JAW_EDGE_Y),
            NormalizedImagePoint(FACE_JAW_CENTER_X, FACE_JAW_CHIN_Y),
            NormalizedImagePoint(FACE_JAW_RIGHT_X, FACE_JAW_EDGE_Y),
        ),
    )

    companion object {
        private const val NO_PERSON_COUNT = 0
        private const val MULTIPLE_PERSON_COUNT = 2
        private const val SINGLE_PERSON_COUNT = 1
        private const val IMAGE_WIDTH_PIXELS = 1080
        private const val IMAGE_HEIGHT_PIXELS = 1440
        private val PORTRAIT_DIMENSIONS = ImageDimensions(900, 1600)
        private val LANDSCAPE_DIMENSIONS = ImageDimensions(1600, 900)
        private const val OUTLINE_ASSET_ID = "outline"
        private const val SOURCE_ASPECT_RATIO = 0.75
        private const val BOUNDING_BOX_LEFT = 0.1f
        private const val BOUNDING_BOX_TOP = 0.1f
        private const val FACE_YAW_DEGREES = -10.0
        private const val FACE_JAW_LEFT_X = 0.35
        private const val FACE_JAW_CENTER_X = 0.5
        private const val FACE_JAW_RIGHT_X = 0.65
        private const val FACE_JAW_EDGE_Y = 0.35
        private const val FACE_JAW_CHIN_Y = 0.45
        private const val BOUNDING_BOX_RIGHT = 0.9f
        private const val BOUNDING_BOX_BOTTOM = 0.9f
        private const val POBY_PITCH_DEGREES = 12.0
        private const val POBY_ROLL_DEGREES = -3.0
        private const val POBY_ZOOM_RATIO = 2.5
        private const val POBY_DISTANCE_METERS = 4.0
        private const val GEOMETRY_PITCH_DEGREES = 5.0
        private const val GEOMETRY_ROLL_DEGREES = 2.0
        private const val FACE_ROLL_DEGREES = -7.0
        private const val USER_RIGHT_ROLL_DEGREES = 12.0
        private const val ROLL_AXIS_LENGTH_PIXELS = 400.0
        private const val HALF = 2.0
        private const val DEFAULT_LANDMARK_COORDINATE = 0.0
        private const val REQUIRED_POSE_LANDMARK_COUNT = 25
        private const val LEFT_SHOULDER_INDEX = 11
        private const val RIGHT_SHOULDER_INDEX = 12
        private const val LEFT_HIP_INDEX = 23
        private const val RIGHT_HIP_INDEX = 24
        private const val EXIF_ZOOM_RATIO = 1.5
        private const val EXIF_DISTANCE_METERS = 3.0
        private const val EXIF_FOCAL_LENGTH_35MM = 36.0
        private const val NO_DIGITAL_ZOOM_RATIO = 1.0
        private const val REFERENCE_WIDE_FOCAL_LENGTH_35MM = 24.0
        private const val TELEPHOTO_FOCAL_LENGTH_35MM = 69.0
        private const val TOTAL_DIGITAL_ZOOM_RATIO = 10.0
        private const val IPHONE_FOCAL_LENGTH_35MM = 49.0
        private const val IPHONE_DIGITAL_ZOOM_RATIO = 1.9236641221374047
        private const val DOUBLE_DELTA = 0.0
        private const val ROLL_DOUBLE_DELTA = 1e-9
    }
}
