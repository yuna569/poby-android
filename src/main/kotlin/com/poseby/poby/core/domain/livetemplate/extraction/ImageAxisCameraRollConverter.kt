package com.poseby.poby.core.domain.livetemplate.extraction

import com.poseby.poby.core.domain.livetemplate.AngleDegrees
import kotlin.math.atan
import kotlin.math.atan2

/**
 * Converts an undirected axis observed in normalized image pixels into the camera-roll
 * convention used by capture sensors and realtime guidance.
 *
 * Image coordinates increase downward, so the visible image-axis angle has the opposite sign
 * from the physical camera roll. The axis is also directionless: reversing its two endpoints
 * must produce the same camera roll.
 */
object ImageAxisCameraRollConverter {
    fun fromPixelEndpoints(
        firstX: Double,
        firstY: Double,
        secondX: Double,
        secondY: Double,
    ): AngleDegrees? = fromPixelAxis(
        deltaXPixels = secondX - firstX,
        deltaYPixels = secondY - firstY,
    )

    fun fromNormalizedAxis(
        firstX: Double,
        firstY: Double,
        secondX: Double,
        secondY: Double,
        dimensions: ImageDimensions,
    ): AngleDegrees? = fromPixelAxis(
        deltaXPixels = (secondX - firstX) * dimensions.widthPixels,
        deltaYPixels = (secondY - firstY) * dimensions.heightPixels,
    )

    fun fromImageSlope(slope: Double): AngleDegrees =
        fromImageAxisDegrees(atan(slope).toDegrees())

    private fun fromPixelAxis(
        deltaXPixels: Double,
        deltaYPixels: Double,
    ): AngleDegrees? {
        if (
            deltaXPixels == NO_AXIS_DELTA_PIXELS &&
            deltaYPixels == NO_AXIS_DELTA_PIXELS
        ) {
            return null
        }
        val imageAxisDegrees = atan2(deltaYPixels, deltaXPixels).toDegrees()
        return fromImageAxisDegrees(imageAxisDegrees)
    }

    private fun fromImageAxisDegrees(imageAxisDegrees: Double): AngleDegrees {
        var undirectedAxisDegrees = imageAxisDegrees % HALF_TURN_DEGREES
        if (undirectedAxisDegrees >= QUARTER_TURN_DEGREES) {
            undirectedAxisDegrees -= HALF_TURN_DEGREES
        }
        if (undirectedAxisDegrees < -QUARTER_TURN_DEGREES) {
            undirectedAxisDegrees += HALF_TURN_DEGREES
        }
        return AngleDegrees(-undirectedAxisDegrees)
    }

    private fun Double.toDegrees(): Double = this * DEGREES_PER_RADIAN

    private const val NO_AXIS_DELTA_PIXELS = 0.0
    private const val QUARTER_TURN_DEGREES = 90.0
    private const val HALF_TURN_DEGREES = 180.0
    private const val DEGREES_PER_RADIAN = 180.0 / Math.PI
}
