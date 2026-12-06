package com.poseby.poby.core.domain.livetemplate.extraction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplateAnalysisResolutionPolicyTest {
    @Test
    fun `memory classes at or above 256 MiB retain the full quality cap`() {
        assertEquals(
            TemplateImageResolutionTokens.MAXIMUM_EXTRACTION_LONG_EDGE_PIXELS,
            TemplateAnalysisResolutionPolicy.maximumLongEdgePixels(256),
        )
        assertEquals(
            TemplateImageResolutionTokens.MAXIMUM_EXTRACTION_LONG_EDGE_PIXELS,
            TemplateAnalysisResolutionPolicy.maximumLongEdgePixels(512),
        )
    }

    @Test
    fun `128 and 192 MiB classes use the low memory cap`() {
        assertEquals(
            TemplateImageResolutionTokens.LOW_MEMORY_MAXIMUM_EXTRACTION_LONG_EDGE_PIXELS,
            TemplateAnalysisResolutionPolicy.maximumLongEdgePixels(128),
        )
        assertEquals(
            TemplateImageResolutionTokens.LOW_MEMORY_MAXIMUM_EXTRACTION_LONG_EDGE_PIXELS,
            TemplateAnalysisResolutionPolicy.maximumLongEdgePixels(192),
        )
    }

    @Test
    fun `missing or failed memory lookup falls back to the low memory cap`() {
        val expected = TemplateImageResolutionTokens.LOW_MEMORY_MAXIMUM_EXTRACTION_LONG_EDGE_PIXELS

        assertEquals(expected, TemplateAnalysisResolutionPolicy.maximumLongEdgePixels(null))
        assertEquals(
            expected,
            resolveTemplateAnalysisMaximumLongEdgePixels {
                error("ActivityManager unavailable")
            },
        )
    }

    @Test
    fun `low memory edge is derived from one nine MiB ARGB frame`() {
        val edge = TemplateImageResolutionTokens.LOW_MEMORY_MAXIMUM_EXTRACTION_LONG_EDGE_PIXELS

        assertEquals(1_536, edge)
        assertEquals(
            TemplateImageResolutionTokens.LOW_MEMORY_SINGLE_ARGB_FRAME_BUDGET_BYTES,
            TemplateImageResolutionTokens.squareArgbBitmapBytes(edge),
        )
    }

    @Test
    fun `low memory cap bounds the parallel MediaPipe and Hough bitmap phase`() {
        val lowMemoryPeak =
            TemplateImageResolutionTokens.estimatedParallelHoughAndMediaPipeBitmapBytes(
                TemplateImageResolutionTokens.LOW_MEMORY_MAXIMUM_EXTRACTION_LONG_EDGE_PIXELS,
            )
        val fullQualityPeak =
            TemplateImageResolutionTokens.estimatedParallelHoughAndMediaPipeBitmapBytes(
                TemplateImageResolutionTokens.MAXIMUM_EXTRACTION_LONG_EDGE_PIXELS,
            )

        assertTrue(
            lowMemoryPeak <= TemplateImageResolutionTokens.LOW_MEMORY_PARALLEL_BITMAP_BUDGET_BYTES,
        )
        assertTrue(
            fullQualityPeak > TemplateImageResolutionTokens.LOW_MEMORY_PARALLEL_BITMAP_BUDGET_BYTES,
        )
    }

}
