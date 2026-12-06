package com.poseby.poby.core.domain.livetemplate

import com.poseby.poby.core.domain.entities.BoundingBox

object LiveTemplateTestFixtures {
    const val TEMPLATE_ID = "template-id"
    const val OUTLINE_ASSET_ID = "outline-asset-id"
    const val ANALYSIS_VERSION = "test-analysis-v1"
    const val CREATED_AT_EPOCH_MILLIS = 1_000L

    const val SOURCE_ASPECT_RATIO = 0.75
    const val BBOX_LEFT = 0.1f
    const val BBOX_TOP = 0.2f
    const val BBOX_RIGHT = 0.9f
    const val BBOX_BOTTOM = 0.95f

    const val PITCH_DEGREES = 4.0
    const val ROLL_DEGREES = -2.0
    const val HORIZONTAL_FOV_DEGREES = 70.0
    const val VERTICAL_FOV_DEGREES = 52.0
    const val ZOOM_RATIO = 1.0
    const val DISTANCE_METERS = 2.5

    private const val SOURCE_RELIABILITY = 0.9
    private const val ESTIMATOR_CONFIDENCE = 0.8
    private const val OBSERVABILITY = 0.7
    private const val CROSS_CHECK_CONSISTENCY = 0.6
    const val EXPECTED_COMBINED_CONFIDENCE =
        SOURCE_RELIABILITY *
            ESTIMATOR_CONFIDENCE *
            OBSERVABILITY *
            CROSS_CHECK_CONSISTENCY

    fun outline(
        boundingBox: BoundingBox = BoundingBox(
            left = BBOX_LEFT,
            top = BBOX_TOP,
            right = BBOX_RIGHT,
            bottom = BBOX_BOTTOM,
        ),
    ): SubjectOutline = SubjectOutline(
        assetId = TemplateAssetId(OUTLINE_ASSET_ID),
        sourceAspectRatio = SOURCE_ASPECT_RATIO,
        boundingBox = boundingBox,
        silhouette = silhouette(boundingBox),
    )

    fun silhouette(
        boundingBox: BoundingBox = BoundingBox(
            left = BBOX_LEFT,
            top = BBOX_TOP,
            right = BBOX_RIGHT,
            bottom = BBOX_BOTTOM,
        ),
    ): SubjectSilhouette = SubjectSilhouette.create(
        widthCells = SILHOUETTE_WIDTH_CELLS,
        heightCells = SILHOUETTE_HEIGHT_CELLS,
    ) { x, y ->
        val normalizedX = (x + CELL_CENTER_OFFSET) / SILHOUETTE_WIDTH_CELLS
        val normalizedY = (y + CELL_CENTER_OFFSET) / SILHOUETTE_HEIGHT_CELLS
        normalizedX >= boundingBox.left &&
            normalizedX <= boundingBox.right &&
            normalizedY >= boundingBox.top &&
            normalizedY <= boundingBox.bottom
    }

    fun confidence(): ConfidenceBreakdown = ConfidenceBreakdown(
        sourceReliability = Confidence.of(SOURCE_RELIABILITY),
        calibratedEstimatorConfidence = Confidence.of(ESTIMATOR_CONFIDENCE),
        observability = Confidence.of(OBSERVABILITY),
        crossCheckConsistency = Confidence.of(CROSS_CHECK_CONSISTENCY),
    )

    fun provenance(
        source: MetadataSource = MetadataSource.STANDARD_EXIF,
    ): MetadataProvenance = MetadataProvenance(
        primarySource = source,
        analysisVersion = AnalysisVersion(ANALYSIS_VERSION),
    )

    fun <T> estimate(
        value: T,
        calibration: EstimateCalibration,
        source: MetadataSource = MetadataSource.STANDARD_EXIF,
    ): MetadataEstimate<T> = MetadataEstimate(
        value = value,
        confidence = confidence(),
        provenance = provenance(source),
        calibration = calibration,
    )

    fun fullMetadata(
        horizontalFieldOfView: MetadataEstimate<FieldOfViewDegrees>? = null,
        verticalFieldOfView: MetadataEstimate<FieldOfViewDegrees>? = null,
        lensClass: MetadataEstimate<LensClass>? = null,
    ): TemplateMetadata.FullGuidance = TemplateMetadata.FullGuidance(
        outline = outline(),
        framing = SubjectFraming(croppedRegions = emptySet()),
        pitch = estimate(
            AngleDegrees(PITCH_DEGREES),
            EstimateCalibration.AbsoluteError(PITCH_DEGREES, AbsoluteErrorUnit.DEGREES),
            source = MetadataSource.ROTATION_VECTOR_SENSOR,
        ).copy(pitchEvidence = validatedPitchEvidence()),
        roll = estimate(
            AngleDegrees(ROLL_DEGREES),
            EstimateCalibration.AbsoluteError(-ROLL_DEGREES, AbsoluteErrorUnit.DEGREES),
            source = MetadataSource.ROTATION_VECTOR_SENSOR,
        ),
        zoomRatio = estimate(
            ZoomRatio(ZOOM_RATIO),
            EstimateCalibration.RelativeError(PITCH_DEGREES / HORIZONTAL_FOV_DEGREES),
        ),
        cameraFacing = estimate(
            CameraFacing.REAR,
            EstimateCalibration.CategoricalError(Confidence.of(BBOX_LEFT.toDouble())),
        ),
        subjectDistance = estimate(
            DistanceMeters(DISTANCE_METERS),
            EstimateCalibration.RelativeError(BBOX_TOP.toDouble()),
        ),
        horizontalFieldOfView = horizontalFieldOfView,
        verticalFieldOfView = verticalFieldOfView,
        lensClass = lensClass,
    )

    fun horizontalFieldOfViewEstimate(): MetadataEstimate<FieldOfViewDegrees> = estimate(
        FieldOfViewDegrees(HORIZONTAL_FOV_DEGREES),
        EstimateCalibration.Uncalibrated,
    )

    /** Synthetic held-out labels used only by tests; production estimates start uncalibrated. */
    fun validatedPitchEvidence(
        direction: PitchDirection = PitchDirection.LEVEL,
        correctSamples: Int = VALIDATED_PITCH_SAMPLES,
    ): PitchEvidence = PitchEvidence(
        direction = direction,
        calibration = PitchCalibrationEvidence(
            calibrationDatasetId = "synthetic-calibration",
            validationDatasetId = "synthetic-held-out-validation",
            validationGroupId = "synthetic-direction-group",
            methodVersion = AnalysisVersion(ANALYSIS_VERSION),
            source = MetadataSource.STANDARD_EXIF,
            correctDirectionSamples = correctSamples,
            totalSamples = VALIDATED_PITCH_SAMPLES,
        ),
    )

    fun verticalFieldOfViewEstimate(): MetadataEstimate<FieldOfViewDegrees> = estimate(
        FieldOfViewDegrees(VERTICAL_FOV_DEGREES),
        EstimateCalibration.Uncalibrated,
    )

    fun lensClassEstimate(): MetadataEstimate<LensClass> = estimate(
        LensClass.WIDE,
        EstimateCalibration.Uncalibrated,
    )

    fun template(
        metadata: TemplateMetadata = fullMetadata(),
    ): LiveTemplate = LiveTemplate(
        id = TemplateId(TEMPLATE_ID),
        createdAtEpochMillis = CREATED_AT_EPOCH_MILLIS,
        kind = TemplateKind.Custom(CustomTemplateSource.IMPORTED),
        aspectRatio = TemplateAspectRatio.RATIO_3_4,
        metadata = metadata,
    )

    private const val SILHOUETTE_WIDTH_CELLS = 20
    private const val SILHOUETTE_HEIGHT_CELLS = 20
    private const val CELL_CENTER_OFFSET = 0.5
    private const val VALIDATED_PITCH_SAMPLES = 100
}
