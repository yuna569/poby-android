package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.FaceExpression
import com.poseby.poby.core.domain.livetemplate.FacePose

import com.poseby.poby.core.domain.entities.BoundingBox
import com.poseby.poby.core.domain.livetemplate.AngleDegrees
import com.poseby.poby.core.domain.livetemplate.CameraFacing
import com.poseby.poby.core.domain.livetemplate.FaceJawContour
import com.poseby.poby.core.domain.livetemplate.SubjectSilhouette
import com.poseby.poby.core.domain.livetemplate.PitchDirection

enum class PitchSensorStatus {
    VALID,
    TEMPORARILY_UNAVAILABLE,
    UNSUPPORTED,
    STALE,
}

sealed interface RealtimeObservation<out T> {
    data class Observed<T>(
        val value: T,
    ) : RealtimeObservation<T>

    data object NotObserved : RealtimeObservation<Nothing>

    data object Unavailable : RealtimeObservation<Nothing>
}

data class RealtimeGuidanceObservation(
    val subjectBoundingBox: RealtimeObservation<BoundingBox>,
    val pitch: RealtimeObservation<AngleDegrees>,
    val roll: RealtimeObservation<AngleDegrees>,
    val cameraFacing: CameraFacing,
    val cameraAspectRatio: Double,
    val observedAtEpochMillis: Long,
    val subjectSilhouette: RealtimeObservation<SubjectSilhouette> =
        RealtimeObservation.NotObserved,
    val subjectHeightForScale: Double? = null,
    val faceJaw: RealtimeObservation<FaceJawContour> = RealtimeObservation.NotObserved,
    val faceYaw: RealtimeObservation<AngleDegrees> = RealtimeObservation.NotObserved,
    val facePose: FacePose? = null,
    val faceExpression: FaceExpression? = null,
    val bodyPose: com.poseby.poby.core.domain.livetemplate.BodyPose? = null,
    val faceCapturedAtEpochMillis: Long? = null,
    val bodyCapturedAtEpochMillis: Long? = null,
    /** 프레임을 찍을 때 사용자가 기기를 들고 있던 물리 방향. 센서 roll을 사용자 기준으로 되돌리는 데 쓴다. */
    val deviceOrientation: PhysicalDeviceOrientation = PhysicalDeviceOrientation.PORTRAIT,
    val pitchSensorStatus: PitchSensorStatus = when (pitch) {
        is RealtimeObservation.Observed -> PitchSensorStatus.VALID
        RealtimeObservation.NotObserved -> PitchSensorStatus.TEMPORARILY_UNAVAILABLE
        RealtimeObservation.Unavailable -> PitchSensorStatus.UNSUPPORTED
    },
    val pitchMeasuredAtEpochMillis: Long? = null,
    val pitchDirection: PitchDirection? = null,
    val angularSpeedRadiansPerSecond: Double? = null,
    val captureGeometry: CaptureGeometry? = null,
) {
    init {
        require(angularSpeedRadiansPerSecond == null || angularSpeedRadiansPerSecond.isFinite() && angularSpeedRadiansPerSecond >= 0.0)
        require(cameraAspectRatio.isFinite() && cameraAspectRatio > MIN_ASPECT_RATIO) {
            "Camera aspect ratio must be finite and positive."
        }
        require(observedAtEpochMillis >= MIN_EPOCH_MILLIS) {
            "Observation timestamp must not be negative."
        }
        require(bodyCapturedAtEpochMillis == null || bodyCapturedAtEpochMillis >= MIN_EPOCH_MILLIS)
        require(faceCapturedAtEpochMillis == null || faceCapturedAtEpochMillis >= MIN_EPOCH_MILLIS)
        require(pitchMeasuredAtEpochMillis == null || pitchMeasuredAtEpochMillis >= MIN_EPOCH_MILLIS)
        require(
            subjectHeightForScale == null ||
                subjectHeightForScale.isFinite() &&
                subjectHeightForScale > MIN_SCALE_HEIGHT,
        ) {
            "Stabilized subject height must be finite and positive."
        }
        (subjectBoundingBox as? RealtimeObservation.Observed)?.value?.let { box ->
            require(box.left in NORMALIZED_RANGE)
            require(box.top in NORMALIZED_RANGE)
            require(box.right in NORMALIZED_RANGE)
            require(box.bottom in NORMALIZED_RANGE)
            require(box.width > MIN_BOX_SIZE && box.height > MIN_BOX_SIZE) {
                "Observed subject bounding box must have a positive size."
            }
        }
    }

    val isAnalyzerUnavailable: Boolean
        get() = subjectBoundingBox == RealtimeObservation.Unavailable

    companion object {
        private const val MIN_ASPECT_RATIO = 0.0
        private const val MIN_EPOCH_MILLIS = 0L
        private const val MIN_BOX_SIZE = 0f
        private const val MIN_SCALE_HEIGHT = 0.0
        private val NORMALIZED_RANGE = 0f..1f
    }
}
