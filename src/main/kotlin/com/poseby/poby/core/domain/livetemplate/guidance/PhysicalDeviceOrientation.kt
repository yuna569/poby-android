package com.poseby.poby.core.domain.livetemplate.guidance

import kotlin.math.abs

/**
 * 사용자가 세로 고정 화면을 물리적으로 어느 방향으로 들고 있는지.
 *
 * 분석 프레임은 CameraX가 기기 방향에 맞춰 이미 바로 세워 주므로 기하 비교에는 회전이 필요
 * 없다. 반면 센서 roll은 세로 화면 축 기준이라 기기를 눕히면 ±90°가 되므로, 그 값을 "사용자가
 * 든 방향에서 얼마나 기울었는지"로 되돌리는 데만 이 방향을 쓴다. 값과 경계는 iOS
 * `PhysicalDeviceOrientation`과 동일하다.
 */
enum class PhysicalDeviceOrientation(
    /** 세로 화면에 그린 콘텐츠를 사용자 눈에 바로 보이게 만드는 회전각. UI `rotationDegrees`와 같다. */
    val presentationDegrees: Int,
) {
    PORTRAIT(0),
    /** 사용자가 기기를 시계 방향으로 90° 돌린 상태. 화면의 왼쪽 변이 사용자 기준 위가 된다. */
    LANDSCAPE_LEFT(-90),
    /** 사용자가 기기를 반시계 방향으로 90° 돌린 상태. 화면의 오른쪽 변이 사용자 기준 위가 된다. */
    LANDSCAPE_RIGHT(90),
    PORTRAIT_UPSIDE_DOWN(180),
    ;

    /** Small gravity-relative tilt; independent of the guide/image rotation lock. */
    fun relativeRoll(screenRollDegrees: Double): Double =
        normalizeDegrees(screenRollDegrees + presentationDegrees)

    companion object {
        /**
         * 화면 기준 roll(시계 방향 양수)에서 물리 방향을 고른다. 경계는 UI의 방향 감지와 같은
         * 45° 간격이다. 카메라가 거의 바닥·천장을 향하면(눕혀 놓은 폰) roll이 불안정하므로
         * 직전 값을 유지한다.
         */
        fun fromScreenRoll(
            rollDegrees: Double?,
            pitchDegrees: Double?,
            previous: PhysicalDeviceOrientation,
        ): PhysicalDeviceOrientation {
            if (rollDegrees == null || !rollDegrees.isFinite()) return previous
            if (pitchDegrees != null && abs(pitchDegrees) >= FLAT_PITCH_DEGREES) return previous
            val roll = normalizeDegrees(rollDegrees)
            return when {
                abs(roll) < QUARTER_TURN_BOUNDARY_DEGREES -> PORTRAIT
                abs(roll) >= HALF_TURN_BOUNDARY_DEGREES -> PORTRAIT_UPSIDE_DOWN
                roll > 0 -> LANDSCAPE_LEFT
                else -> LANDSCAPE_RIGHT
            }
        }

        fun normalizeDegrees(degrees: Double): Double {
            var value = degrees % FULL_TURN_DEGREES
            if (value > HALF_TURN_DEGREES) value -= FULL_TURN_DEGREES
            if (value <= -HALF_TURN_DEGREES) value += FULL_TURN_DEGREES
            return value
        }

        private const val FULL_TURN_DEGREES = 360.0
        private const val HALF_TURN_DEGREES = 180.0
        private const val QUARTER_TURN_BOUNDARY_DEGREES = 45.0
        private const val HALF_TURN_BOUNDARY_DEGREES = 135.0
        /** iOS `maximumFaceUpGravityZ = 0.82`(≈55°)와 같은 기준. */
        private const val FLAT_PITCH_DEGREES = 55.0
    }
}
