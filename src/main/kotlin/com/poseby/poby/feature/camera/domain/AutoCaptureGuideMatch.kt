package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

import kotlin.math.abs

/** Compare observations with the guide, including neutral expressions. Missing values earn no match. */
class AutoCaptureGuideMatch(private val config: AutoCaptureGuideMatchConfig = AutoCaptureGuideMatchConfig()) {
    fun score(guide: CaptureScene?, current: CaptureScene): Double {
        if (guide == null) return 0.0
        fun compare(target: List<Double?>, actual: List<Double?>, tolerance: (Int) -> Double): Double? {
            val scores = target.mapIndexedNotNull { index, value -> value?.let {
                actual.getOrNull(index)?.let { measured -> normalizedGuidanceScore(abs(measured - value), tolerance(index)) } ?: 0.0
            } }
            return scores.takeIf { it.isNotEmpty() }?.average()
        }
        val expression = compare(guide.rawExpressions, current.rawExpressions) {
            if (it == MOUTH_INDEX) config.mouthTolerance else config.expressionTolerance
        }
        val face = compare(guide.faceAngles, current.faceAngles) { config.faceDegrees }
        val arms = compare(guide.normalizedArms, current.normalizedArms) { config.armTolerance }
        val pose = listOfNotNull(face, arms).takeIf { it.isNotEmpty() }?.average()
        return listOfNotNull(expression, pose).takeIf { it.isNotEmpty() }?.average() ?: 0.0
    }
    private companion object { const val MOUTH_INDEX = 3 }
}
data class AutoCaptureGuideMatchConfig(
    val expressionTolerance: Double = 0.3,
    val mouthTolerance: Double = 0.18,
    val faceDegrees: Double = 8.0,
    val armTolerance: Double = 1.0,
) {
    init { require(listOf(expressionTolerance, mouthTolerance, faceDegrees, armTolerance).all { it.isFinite() && it > 0 }) }
}
