package com.poseby.poby.core.domain.livetemplate.extraction

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.tan

class ImageAxisCameraRollConverterTest {
    @Test
    fun normalizedAxis_reportsSameUserRollForPortraitAndLandscape() {
        listOf(PORTRAIT_DIMENSIONS, LANDSCAPE_DIMENSIONS).forEach { dimensions ->
            val axis = normalizedImageAxis(
                dimensions = dimensions,
                cameraRollDegrees = USER_RIGHT_ROLL_DEGREES,
            )

            val roll = ImageAxisCameraRollConverter.fromNormalizedAxis(
                firstX = axis.first.x,
                firstY = axis.first.y,
                secondX = axis.second.x,
                secondY = axis.second.y,
                dimensions = dimensions,
            )

            assertEquals(
                USER_RIGHT_ROLL_DEGREES,
                requireNotNull(roll).value,
                DOUBLE_DELTA,
            )
        }
    }

    @Test
    fun reversedEndpoints_keepSameUserRollDirection() {
        val axis = normalizedImageAxis(
            dimensions = PORTRAIT_DIMENSIONS,
            cameraRollDegrees = USER_LEFT_ROLL_DEGREES,
        )

        val forward = ImageAxisCameraRollConverter.fromNormalizedAxis(
            firstX = axis.first.x,
            firstY = axis.first.y,
            secondX = axis.second.x,
            secondY = axis.second.y,
            dimensions = PORTRAIT_DIMENSIONS,
        )
        val reversed = ImageAxisCameraRollConverter.fromNormalizedAxis(
            firstX = axis.second.x,
            firstY = axis.second.y,
            secondX = axis.first.x,
            secondY = axis.first.y,
            dimensions = PORTRAIT_DIMENSIONS,
        )

        assertEquals(
            USER_LEFT_ROLL_DEGREES,
            requireNotNull(forward).value,
            DOUBLE_DELTA,
        )
        assertEquals(
            USER_LEFT_ROLL_DEGREES,
            requireNotNull(reversed).value,
            DOUBLE_DELTA,
        )
    }

    private fun normalizedImageAxis(
        dimensions: ImageDimensions,
        cameraRollDegrees: Double,
    ): Pair<NormalizedPoint, NormalizedPoint> {
        val imageAxisRadians = Math.toRadians(-cameraRollDegrees)
        val deltaXPixels = AXIS_LENGTH_PIXELS
        val deltaYPixels = tan(imageAxisRadians) * deltaXPixels
        val centerXPixels = dimensions.widthPixels / HALF
        val centerYPixels = dimensions.heightPixels / HALF
        return NormalizedPoint(
            x = (centerXPixels - deltaXPixels / HALF) / dimensions.widthPixels,
            y = (centerYPixels - deltaYPixels / HALF) / dimensions.heightPixels,
        ) to NormalizedPoint(
            x = (centerXPixels + deltaXPixels / HALF) / dimensions.widthPixels,
            y = (centerYPixels + deltaYPixels / HALF) / dimensions.heightPixels,
        )
    }

    private data class NormalizedPoint(
        val x: Double,
        val y: Double,
    )

    companion object {
        private val PORTRAIT_DIMENSIONS = ImageDimensions(900, 1600)
        private val LANDSCAPE_DIMENSIONS = ImageDimensions(1600, 900)
        private const val USER_RIGHT_ROLL_DEGREES = 12.0
        private const val USER_LEFT_ROLL_DEGREES = -12.0
        private const val AXIS_LENGTH_PIXELS = 400.0
        private const val HALF = 2.0
        private const val DOUBLE_DELTA = 1e-9
    }
}
