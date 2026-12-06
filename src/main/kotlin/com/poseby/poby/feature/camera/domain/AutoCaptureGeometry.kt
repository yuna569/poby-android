package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

import kotlin.math.abs
import kotlin.math.hypot

enum class CaptureVerdict { PASS, FAIL, UNKNOWN }
data class CaptureCheck(val reason: String, val verdict: CaptureVerdict, val score: Double? = null) {
    init { require(reason.isNotBlank() && (score == null || score.isFinite() && score in 0.0..1.0)) }
}

data class AutoCaptureLayoutConfig(
    val positionTolerance: Double = 0.20,
    val scaleTolerance: Double = 0.15,
    val cameraToleranceDegrees: Double = 8.0,
    val positionRejectionTolerance: Double = positionTolerance,
    val scaleRejectionTolerance: Double = scaleTolerance,
    val cameraRejectionDegrees: Double = cameraToleranceDegrees,
) {
    companion object {
        fun recommendation() = AutoCaptureLayoutConfig(positionRejectionTolerance = 0.40, scaleRejectionTolerance = 0.30, cameraRejectionDegrees = 16.0)
    }
    init { require(positionTolerance > 0 && scaleTolerance > 0 && cameraToleranceDegrees > 0 && positionRejectionTolerance >= positionTolerance && scaleRejectionTolerance >= scaleTolerance && cameraRejectionDegrees >= cameraToleranceDegrees) }
}

/** Arms do not change these anchors. No average can undo an individual failed check. */
class AutoCaptureLayoutEvaluator(private val config: AutoCaptureLayoutConfig = AutoCaptureLayoutConfig()) {
    fun evaluate(guide: CaptureGeometry?, frame: CaptureGeometry?, aspect: Double): List<CaptureCheck> {
        if (guide == null) return listOf(CaptureCheck("guide_geometry", CaptureVerdict.UNKNOWN))
        val checks = mutableListOf<CaptureCheck>()
        fun compare(name: String, target: CaptureRegion?, actual: CaptureRegion?) {
            if (target == null) return
            if (actual == null) {
                checks += CaptureCheck("${name}_position", CaptureVerdict.UNKNOWN)
                checks += CaptureCheck("${name}_scale", CaptureVerdict.UNKNOWN)
                return
            }
            val position = hypot((target.center.x - actual.center.x) * aspect, target.center.y - actual.center.y) / (target.width * aspect)
            val scale = maxOf(abs(actual.width / target.width - 1), abs(actual.height / target.height - 1))
            checks += assess("${name}_position", position, config.positionTolerance, config.positionRejectionTolerance)
            checks += assess("${name}_scale", scale, config.scaleTolerance, config.scaleRejectionTolerance)
            if (name == "shoulders") return
            listOf("left" to (target.left to actual.left), "top" to (target.top to actual.top),
                "right" to (target.right to actual.right), "bottom" to (target.bottom to actual.bottom)).forEach { (edge, coordinates) ->
                if (coordinates.first in 0.0..1.0) checks += CaptureCheck("${name}_crop_$edge",
                    if (coordinates.second in 0.0..1.0) CaptureVerdict.PASS else CaptureVerdict.FAIL)
            }
        }
        compare("face", guide.face, frame?.face)
        fun shoulders(geometry: CaptureGeometry?): CaptureRegion? {
            val left = geometry?.points?.get("left_shoulder") ?: return null
            val right = geometry.points["right_shoulder"] ?: return null
            val width = abs(right.x - left.x)
            if (width <= 0) return null
            val centerY = (left.y + right.y) / 2
            return CaptureRegion(minOf(left.x, right.x), centerY - width * aspect / 2,
                maxOf(left.x, right.x), centerY + width * aspect / 2)
        }
        if (listOf("left_shoulder", "right_shoulder").all { guide.points[it]?.visible == true }) {
            compare("shoulders", shoulders(guide), shoulders(frame))
        }
        if (listOf("left_shoulder", "right_shoulder", "left_hip", "right_hip").all { guide.points[it]?.visible == true }) {
            compare("torso", guide.torso, frame?.torso)
        }
        guide.points.filterValues { it.visible }.forEach { (name, _) ->
            val p = frame?.points?.get(name)
            checks += CaptureCheck("visible_$name", when { p == null -> CaptureVerdict.UNKNOWN; p.visible -> CaptureVerdict.PASS; else -> CaptureVerdict.FAIL })
        }
        return checks.ifEmpty { listOf(CaptureCheck("guide_geometry", CaptureVerdict.UNKNOWN)) }
    }

    fun cameraRoll(guideDegrees: Double?, frameDegrees: Double?): CaptureCheck? {
        if (guideDegrees == null || !guideDegrees.isFinite()) return null
        if (frameDegrees == null || !frameDegrees.isFinite()) return CaptureCheck("camera_roll", CaptureVerdict.UNKNOWN)
        val distance=abs(guideDegrees-frameDegrees) % FULL_TURN_DEGREES
        return assess("camera_roll",minOf(distance,FULL_TURN_DEGREES-distance),config.cameraToleranceDegrees,config.cameraRejectionDegrees)
    }
    private companion object { const val FULL_TURN_DEGREES=360.0 }
    private fun assess(reason: String, error: Double, tolerance: Double, rejectionTolerance: Double) = CaptureCheck(reason,
        if (error <= rejectionTolerance) CaptureVerdict.PASS else CaptureVerdict.FAIL, normalizedGuidanceScore(error, tolerance))
}
