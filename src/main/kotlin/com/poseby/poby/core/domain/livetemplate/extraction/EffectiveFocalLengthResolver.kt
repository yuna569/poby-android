package com.poseby.poby.core.domain.livetemplate.extraction

object EffectiveFocalLengthResolver {
    fun resolve35mm(
        focalLength35mm: Double?,
        totalZoomRatio: Double?,
        referenceWideFocalLength35mm: Double?,
    ): Double? {
        val opticalEquivalent = focalLength35mm.validPositive()
        val zoomEquivalent = referenceWideFocalLength35mm.validPositive()?.let { reference ->
            totalZoomRatio
                ?.takeIf { it.isFinite() && it >= NO_ZOOM_RATIO }
                ?.let { zoom -> reference * zoom }
        }
        return listOfNotNull(opticalEquivalent, zoomEquivalent).maxOrNull()
    }

    private fun Double?.validPositive(): Double? =
        this?.takeIf { it.isFinite() && it > MIN_POSITIVE_VALUE }

    private const val MIN_POSITIVE_VALUE = 0.0
    private const val NO_ZOOM_RATIO = 1.0
}
