package com.poseby.poby.core.domain.livetemplate

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class LiveTemplateFacadeContractTest {
    @Test
    fun imageData_defensivelyCopiesInputAndOutput() {
        val original = byteArrayOf(FIRST_BYTE, SECOND_BYTE)
        val image = TemplateImageData(original)
        original[FIRST_INDEX] = MUTATED_BYTE

        val firstRead = image.copyBytes()
        firstRead[SECOND_INDEX] = MUTATED_BYTE

        assertArrayEquals(
            byteArrayOf(FIRST_BYTE, SECOND_BYTE),
            image.copyBytes(),
        )
    }

    @Test
    fun imageData_rejectsEmptyBytes() {
        assertThrows(IllegalArgumentException::class.java) {
            TemplateImageData(byteArrayOf())
        }
    }

    @Test
    fun progress_rejectsValuesOutsideUnitInterval() {
        INVALID_PROGRESS_VALUES.forEach { progress ->
            assertThrows(IllegalArgumentException::class.java) {
                ProgressFraction.of(progress)
            }
        }
    }

    @Test
    fun facadeState_resolvesSelectedTemplateWithoutUiTypes() {
        val template = LiveTemplateTestFixtures.template()
        val selected = LiveTemplateFacadeState(
            templates = listOf(template),
            selectedTemplateId = template.id,
            creationState = TemplateCreationState.Idle,
            guidanceSnapshot = null,
        )
        val missing = selected.copy(selectedTemplateId = TemplateId(MISSING_TEMPLATE_ID))
        val result = SelectTemplateResult.Selected(template)

        assertEquals(template, selected.selectedTemplate)
        assertEquals(
            CameraFacing.REAR,
            requireNotNull(selected.selectedCameraSettings).cameraFacing,
        )
        assertEquals(
            LiveTemplateTestFixtures.ZOOM_RATIO,
            requireNotNull(selected.selectedCameraSettings).zoomRatio.value,
            DOUBLE_DELTA,
        )
        assertEquals(
            selected.selectedCameraSettings,
            result.cameraSettings,
        )
        assertNull(missing.selectedTemplate)
        assertNull(missing.selectedCameraSettings)
    }

    companion object {
        private const val FIRST_INDEX = 0
        private const val SECOND_INDEX = 1
        private const val FIRST_BYTE: Byte = 1
        private const val SECOND_BYTE: Byte = 2
        private const val MUTATED_BYTE: Byte = 9
        private const val MISSING_TEMPLATE_ID = "missing-template"
        private const val DOUBLE_DELTA = 0.0
        private val INVALID_PROGRESS_VALUES = listOf(
            -0.01,
            1.01,
            Double.NaN,
            Double.POSITIVE_INFINITY,
        )
    }
}
