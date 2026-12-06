package com.poseby.poby.core.domain.livetemplate.extraction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.abs

class ObservedGeometryLineSupportTest {
    private val extractor = ObservedGeometryLineSupportExtractor(
        ObservedGeometryLineSupportConfig(
            maximumPerpendicularDistancePixels = 1.0,
            maximumSupportGapPixels = 5.0,
            minimumSupportPointCount = 4,
            minimumSupportLengthPixels = 12.0,
        ),
    )

    @Test
    fun realSupport_doesNotExtendToImageEdgesOrBridgeLargeGaps() {
        val points = (20..44 step 4).map { GeometryPoint(it.toDouble(), 30.0) } +
            (100..116 step 4).map { GeometryPoint(it.toDouble(), 30.0) }
        val segment = requireNotNull(extractor.extract(Math.PI / 2.0, 30.0, points))
        assertEquals(24.0, abs(segment.end.x - segment.start.x), TOLERANCE)
        assertEquals(20.0, minOf(segment.start.x, segment.end.x), TOLERANCE)
        assertEquals(44.0, maxOf(segment.start.x, segment.end.x), TOLERANCE)
    }

    @Test
    fun shortOrDistantEvidence_isRejected() {
        assertNull(extractor.extract(Math.PI / 2.0, 30.0, listOf(
            GeometryPoint(10.0, 30.0), GeometryPoint(11.0, 30.0),
            GeometryPoint(12.0, 30.0), GeometryPoint(13.0, 30.0),
        )))
        assertNull(extractor.extract(Math.PI / 2.0, 30.0,
            (10..50 step 4).map { GeometryPoint(it.toDouble(), 40.0) },
        ))
    }

    companion object { private const val TOLERANCE = 1e-9 }
}
