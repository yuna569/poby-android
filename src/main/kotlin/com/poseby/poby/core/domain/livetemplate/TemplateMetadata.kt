package com.poseby.poby.core.domain.livetemplate

@JvmInline
value class AngleDegrees(val value: Double) {
    init {
        require(value.isFinite()) { "Angle must be finite." }
    }
}

@JvmInline
value class FieldOfViewDegrees(val value: Double) {
    init {
        require(value.isFinite() && value > MIN_VALUE && value < MAX_VALUE) {
            "Field of view must be between 0 and 180 degrees."
        }
    }

    companion object {
        private const val MIN_VALUE = 0.0
        private const val MAX_VALUE = 180.0
    }
}

@JvmInline
value class ZoomRatio(val value: Double) {
    init {
        require(value.isFinite() && value > MIN_VALUE) {
            "Zoom ratio must be finite and positive."
        }
    }

    companion object {
        private const val MIN_VALUE = 0.0
    }
}

@JvmInline
value class DistanceMeters(val value: Double) {
    init {
        require(value.isFinite() && value > MIN_VALUE) {
            "Distance must be finite and positive."
        }
    }

    companion object {
        private const val MIN_VALUE = 0.0
    }
}

enum class LensClass {
    ULTRA_WIDE,
    WIDE,
    TELEPHOTO,
}

enum class CameraFacing {
    FRONT,
    REAR,
}

enum class BodyRegion {
    HEAD,
    FACE,
    LEFT_SHOULDER,
    RIGHT_SHOULDER,
    LEFT_HIP,
    RIGHT_HIP,
    LEFT_FOOT,
    RIGHT_FOOT,
}

data class SubjectFraming(
    val croppedRegions: Set<BodyRegion>,
)

data class TemplateCameraSettings(
    val cameraFacing: CameraFacing,
    val zoomRatio: ZoomRatio,
)

enum class TemplateGuidanceMode {
    FULL_GUIDANCE,
    OUTLINE_ONLY,
}

enum class OutlineOnlyReason {
    NO_PERSON,
    MULTIPLE_PEOPLE,
    LEGACY,
    ANALYSIS_UNAVAILABLE,
}

sealed interface TemplateMetadata {
    val outline: SubjectOutline
    val personCount: Int
    val guidanceMode: TemplateGuidanceMode
    val cameraSettings: TemplateCameraSettings?

    data class FullGuidance(
        override val outline: SubjectOutline,
        val framing: SubjectFraming,
        val pitch: MetadataEstimate<AngleDegrees>,
        val roll: MetadataEstimate<AngleDegrees>,
        val zoomRatio: MetadataEstimate<ZoomRatio>,
        val cameraFacing: MetadataEstimate<CameraFacing>,
        val subjectDistance: MetadataEstimate<DistanceMeters>,
        val horizontalFieldOfView: MetadataEstimate<FieldOfViewDegrees>? = null,
        val verticalFieldOfView: MetadataEstimate<FieldOfViewDegrees>? = null,
        val lensClass: MetadataEstimate<LensClass>? = null,
    ) : TemplateMetadata {
        override val personCount: Int = SINGLE_PERSON_COUNT
        override val guidanceMode: TemplateGuidanceMode = TemplateGuidanceMode.FULL_GUIDANCE
        override val cameraSettings: TemplateCameraSettings =
            TemplateCameraSettings(
                cameraFacing = cameraFacing.value,
                zoomRatio = zoomRatio.value,
            )
    }

    data class OutlineOnly(
        override val outline: SubjectOutline,
        override val personCount: Int,
        val reason: OutlineOnlyReason,
    ) : TemplateMetadata {
        override val guidanceMode: TemplateGuidanceMode = TemplateGuidanceMode.OUTLINE_ONLY
        override val cameraSettings: TemplateCameraSettings? = null

        init {
            require(personCount >= MIN_PERSON_COUNT) {
                "personCount must not be negative."
            }
            require(reason != OutlineOnlyReason.NO_PERSON || personCount == NO_PERSON_COUNT) {
                "NO_PERSON requires personCount 0."
            }
            require(
                reason != OutlineOnlyReason.MULTIPLE_PEOPLE ||
                    personCount >= MULTIPLE_PERSON_MIN_COUNT,
            ) {
                "MULTIPLE_PEOPLE requires at least two people."
            }
        }
    }

    companion object {
        private const val NO_PERSON_COUNT = 0
        private const val SINGLE_PERSON_COUNT = 1
        private const val MULTIPLE_PERSON_MIN_COUNT = 2
        private const val MIN_PERSON_COUNT = 0
    }
}
