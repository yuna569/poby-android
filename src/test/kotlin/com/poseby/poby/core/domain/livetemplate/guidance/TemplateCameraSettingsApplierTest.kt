package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.CameraFacing
import com.poseby.poby.core.domain.livetemplate.TemplateCameraSettings
import com.poseby.poby.core.domain.livetemplate.ZoomRatio
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplateCameraSettingsApplierTest {
    @Test
    fun appliesFacingBeforeZoomRegardlessOfEstimateConfidence() = runBlocking {
        val cameraControl = FakeCameraControl()
        val settings = TemplateCameraSettings(
            cameraFacing = CameraFacing.FRONT,
            zoomRatio = ZoomRatio(REQUESTED_ZOOM),
        )

        val result = TemplateCameraSettingsApplier(cameraControl).apply(settings)

        assertEquals(listOf("facing:FRONT", "zoom:$REQUESTED_ZOOM"), cameraControl.calls)
        assertEquals(TemplateCameraSettingsApplyResult.Applied(settings), result)
    }

    @Test
    fun facingFailure_preventsZoomApplication() = runBlocking {
        val cameraControl = FakeCameraControl(
            facingResult = CameraSettingApplyResult.Failed(
                CameraSettingApplyFailure.CAMERA_UNAVAILABLE,
            ),
        )

        val result = TemplateCameraSettingsApplier(cameraControl).apply(
            TemplateCameraSettings(CameraFacing.REAR, ZoomRatio(REQUESTED_ZOOM)),
        )

        assertEquals(listOf("facing:REAR"), cameraControl.calls)
        assertTrue(result is TemplateCameraSettingsApplyResult.Failed)
        result as TemplateCameraSettingsApplyResult.Failed
        assertEquals(FailedCameraSetting.CAMERA_FACING, result.failedSetting)
    }

    @Test
    fun zoomFailure_reportsPartialApplication() = runBlocking {
        val cameraControl = FakeCameraControl(
            zoomResult = CameraSettingApplyResult.Failed(
                CameraSettingApplyFailure.REJECTED,
            ),
        )

        val result = TemplateCameraSettingsApplier(cameraControl).apply(
            TemplateCameraSettings(CameraFacing.REAR, ZoomRatio(REQUESTED_ZOOM)),
        )

        assertTrue(result is TemplateCameraSettingsApplyResult.Failed)
        result as TemplateCameraSettingsApplyResult.Failed
        assertEquals(FailedCameraSetting.ZOOM_RATIO, result.failedSetting)
        assertEquals(CameraSettingApplyFailure.REJECTED, result.failure)
    }

    private class FakeCameraControl(
        private val facingResult: CameraSettingApplyResult = CameraSettingApplyResult.Applied,
        private val zoomResult: CameraSettingApplyResult = CameraSettingApplyResult.Applied,
    ) : TemplateCameraControl {
        val calls = mutableListOf<String>()

        override suspend fun applyFacing(facing: CameraFacing): CameraSettingApplyResult {
            calls += "facing:$facing"
            return facingResult
        }

        override suspend fun applyZoom(zoomRatio: ZoomRatio): CameraSettingApplyResult {
            calls += "zoom:${zoomRatio.value}"
            return zoomResult
        }
    }

    companion object {
        private const val REQUESTED_ZOOM = 2.0
    }
}
