package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.CameraFacing
import com.poseby.poby.core.domain.livetemplate.TemplateCameraSettings
import com.poseby.poby.core.domain.livetemplate.ZoomRatio

enum class CameraSettingApplyFailure {
    CAMERA_UNAVAILABLE,
    ZOOM_UNAVAILABLE,
    REJECTED,
}

sealed interface CameraSettingApplyResult {
    data object Applied : CameraSettingApplyResult

    data class Failed(
        val failure: CameraSettingApplyFailure,
    ) : CameraSettingApplyResult
}

interface TemplateCameraControl {
    suspend fun applyFacing(facing: CameraFacing): CameraSettingApplyResult

    suspend fun applyZoom(zoomRatio: ZoomRatio): CameraSettingApplyResult
}

sealed interface TemplateCameraSettingsApplyResult {
    data class Applied(
        val settings: TemplateCameraSettings,
    ) : TemplateCameraSettingsApplyResult

    data class Failed(
        val failedSetting: FailedCameraSetting,
        val failure: CameraSettingApplyFailure,
    ) : TemplateCameraSettingsApplyResult
}

enum class FailedCameraSetting {
    CAMERA_FACING,
    ZOOM_RATIO,
}

class TemplateCameraSettingsApplier(
    private val cameraControl: TemplateCameraControl,
) {
    suspend fun apply(settings: TemplateCameraSettings): TemplateCameraSettingsApplyResult {
        when (val facingResult = cameraControl.applyFacing(settings.cameraFacing)) {
            CameraSettingApplyResult.Applied -> Unit
            is CameraSettingApplyResult.Failed -> {
                return TemplateCameraSettingsApplyResult.Failed(
                    failedSetting = FailedCameraSetting.CAMERA_FACING,
                    failure = facingResult.failure,
                )
            }
        }
        return when (val zoomResult = cameraControl.applyZoom(settings.zoomRatio)) {
            CameraSettingApplyResult.Applied ->
                TemplateCameraSettingsApplyResult.Applied(settings)

            is CameraSettingApplyResult.Failed ->
                TemplateCameraSettingsApplyResult.Failed(
                    failedSetting = FailedCameraSetting.ZOOM_RATIO,
                    failure = zoomResult.failure,
                )
        }
    }
}
