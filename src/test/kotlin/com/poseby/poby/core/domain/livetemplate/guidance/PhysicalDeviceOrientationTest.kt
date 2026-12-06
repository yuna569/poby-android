package com.poseby.poby.core.domain.livetemplate.guidance

import org.junit.Assert.assertEquals
import org.junit.Test

class PhysicalDeviceOrientationTest {
    @Test
    fun screenRoll_quantizesWithTheSameQuarterTurnBoundariesAsTheUi() {
        assertEquals(PhysicalDeviceOrientation.PORTRAIT, orientationFor(roll = 0.0))
        assertEquals(PhysicalDeviceOrientation.PORTRAIT, orientationFor(roll = 44.9))
        assertEquals(PhysicalDeviceOrientation.PORTRAIT, orientationFor(roll = -44.9))
        // 시계 방향으로 돌리면 roll이 양수다. 화면 왼쪽 변이 사용자 기준 위가 된다.
        assertEquals(PhysicalDeviceOrientation.LANDSCAPE_LEFT, orientationFor(roll = 45.0))
        assertEquals(PhysicalDeviceOrientation.LANDSCAPE_LEFT, orientationFor(roll = 90.0))
        assertEquals(PhysicalDeviceOrientation.LANDSCAPE_LEFT, orientationFor(roll = 134.9))
        assertEquals(PhysicalDeviceOrientation.LANDSCAPE_RIGHT, orientationFor(roll = -45.0))
        assertEquals(PhysicalDeviceOrientation.LANDSCAPE_RIGHT, orientationFor(roll = -90.0))
        assertEquals(PhysicalDeviceOrientation.PORTRAIT_UPSIDE_DOWN, orientationFor(roll = 135.0))
        assertEquals(PhysicalDeviceOrientation.PORTRAIT_UPSIDE_DOWN, orientationFor(roll = 180.0))
        assertEquals(PhysicalDeviceOrientation.PORTRAIT_UPSIDE_DOWN, orientationFor(roll = -170.0))
    }

    @Test
    fun flatOrMissingSensorReading_keepsThePreviousOrientation() {
        val previous = PhysicalDeviceOrientation.LANDSCAPE_RIGHT
        assertEquals(previous, orientationFor(roll = 90.0, pitch = -80.0, previous = previous))
        assertEquals(previous, orientationFor(roll = 90.0, pitch = 60.0, previous = previous))
        assertEquals(previous, orientationFor(roll = null, previous = previous))
        assertEquals(previous, orientationFor(roll = Double.NaN, previous = previous))
    }

    @Test
    fun presentationDegrees_matchTheOverlayRotation() {
        assertEquals(0, PhysicalDeviceOrientation.PORTRAIT.presentationDegrees)
        assertEquals(-90, PhysicalDeviceOrientation.LANDSCAPE_LEFT.presentationDegrees)
        assertEquals(90, PhysicalDeviceOrientation.LANDSCAPE_RIGHT.presentationDegrees)
        assertEquals(180, PhysicalDeviceOrientation.PORTRAIT_UPSIDE_DOWN.presentationDegrees)
    }

    private fun orientationFor(
        roll: Double?,
        pitch: Double? = 0.0,
        previous: PhysicalDeviceOrientation = PhysicalDeviceOrientation.PORTRAIT,
    ) = PhysicalDeviceOrientation.fromScreenRoll(roll, pitch, previous)

}
