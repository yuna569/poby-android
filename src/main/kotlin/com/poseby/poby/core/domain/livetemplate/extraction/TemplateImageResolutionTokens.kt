package com.poseby.poby.core.domain.livetemplate.extraction


import kotlin.math.sqrt

/** Shared image-size limits for custom-template normalization and analysis. */
object TemplateImageResolutionTokens {
    const val BYTES_PER_MEBIBYTE = 1_024L * 1_024L
    const val HIGH_QUALITY_MINIMUM_MEMORY_CLASS_MEGABYTES = 256
    const val MAXIMUM_EXTRACTION_LONG_EDGE_PIXELS = 2_560
    const val LOW_MEMORY_SINGLE_ARGB_FRAME_BUDGET_BYTES = 9L * BYTES_PER_MEBIBYTE
    const val LOW_MEMORY_PARALLEL_BITMAP_BUDGET_BYTES = 32L * BYTES_PER_MEBIBYTE
    const val LEGACY_LOW_MEMORY_INITIAL_DECODE_BUDGET_BYTES = 16L * BYTES_PER_MEBIBYTE
    const val LEGACY_HIGH_MEMORY_INITIAL_DECODE_BUDGET_BYTES = 32L * BYTES_PER_MEBIBYTE
    const val HOUGH_MAXIMUM_ANALYSIS_LONG_EDGE_PIXELS = 720

    /**
     * A square ARGB frame must fit the low-memory single-frame budget. Nine MiB resolves to a
     * 1,536 px edge and keeps the concurrent MediaPipe/Hough bitmap peak below 32 MiB.
     */
    val LOW_MEMORY_MAXIMUM_EXTRACTION_LONG_EDGE_PIXELS: Int =
        maximumSquareArgbEdge(LOW_MEMORY_SINGLE_ARGB_FRAME_BUDGET_BYTES)

    val LEGACY_LOW_MEMORY_INITIAL_DECODE_LONG_EDGE_PIXELS: Int =
        maximumSquareArgbEdge(LEGACY_LOW_MEMORY_INITIAL_DECODE_BUDGET_BYTES)

    val LEGACY_HIGH_MEMORY_INITIAL_DECODE_LONG_EDGE_PIXELS: Int =
        maximumSquareArgbEdge(LEGACY_HIGH_MEMORY_INITIAL_DECODE_BUDGET_BYTES)

    const val MAXIMUM_GUIDE_CAPTURE_PREVIEW_LONG_EDGE_PIXELS =
        MAXIMUM_EXTRACTION_LONG_EDGE_PIXELS
    const val MAXIMUM_CROP_EDITOR_PREVIEW_LONG_EDGE_PIXELS = 2_048

    init {
        check(
            estimatedParallelHoughAndMediaPipeBitmapBytes(
                LOW_MEMORY_MAXIMUM_EXTRACTION_LONG_EDGE_PIXELS,
            ) <= LOW_MEMORY_PARALLEL_BITMAP_BUDGET_BYTES,
        ) { "Low-memory extraction bitmap budget is internally inconsistent." }
    }

    fun squareArgbBitmapBytes(longEdgePixels: Int): Long {
        require(longEdgePixels > 0)
        return longEdgePixels.toLong() * longEdgePixels * ARGB_8888_BYTES_PER_PIXEL
    }

    /**
     * BitmapFactory can only subsample by powers of two. A larger first-decode budget preserves
     * dimensions just above the final cap for an exact second-stage scale. High-memory devices
     * receive a separate budget so their existing 2,560 px quality cap is retained.
     */
    fun legacyInitialDecodeLongEdgePixels(normalizationLongEdgePixels: Int): Int {
        require(normalizationLongEdgePixels > 0)
        return if (
            normalizationLongEdgePixels >= MAXIMUM_EXTRACTION_LONG_EDGE_PIXELS
        ) {
            LEGACY_HIGH_MEMORY_INITIAL_DECODE_LONG_EDGE_PIXELS
        } else {
            LEGACY_LOW_MEMORY_INITIAL_DECODE_LONG_EDGE_PIXELS
        }
    }

    /**
     * Worst simultaneous bitmap phase in the current parallel pipeline: MediaPipe source+copy,
     * Hough's source decode, and Hough's bounded analysis bitmap. Hough pixel arrays are bounded by
     * the same 720 px token and never add another full-resolution frame.
     */
    fun estimatedParallelHoughAndMediaPipeBitmapBytes(inputLongEdgePixels: Int): Long =
        squareArgbBitmapBytes(inputLongEdgePixels) * PARALLEL_FULL_SIZE_BITMAP_COUNT +
            squareArgbBitmapBytes(
                minOf(inputLongEdgePixels, HOUGH_MAXIMUM_ANALYSIS_LONG_EDGE_PIXELS),
            )

    private fun maximumSquareArgbEdge(frameBudgetBytes: Long): Int =
        sqrt(frameBudgetBytes.toDouble() / ARGB_8888_BYTES_PER_PIXEL.toDouble()).toInt()

    private const val ARGB_8888_BYTES_PER_PIXEL = 4L
    private const val PARALLEL_FULL_SIZE_BITMAP_COUNT = 3L
}

/** Chooses extraction quality from the app's normal heap class; unknown values fail conservatively. */
internal object TemplateAnalysisResolutionPolicy {
    fun maximumLongEdgePixels(memoryClassMegabytes: Int?): Int =
        if (
            memoryClassMegabytes != null &&
            memoryClassMegabytes >=
            TemplateImageResolutionTokens.HIGH_QUALITY_MINIMUM_MEMORY_CLASS_MEGABYTES
        ) {
            TemplateImageResolutionTokens.MAXIMUM_EXTRACTION_LONG_EDGE_PIXELS
        } else {
            TemplateImageResolutionTokens.LOW_MEMORY_MAXIMUM_EXTRACTION_LONG_EDGE_PIXELS
        }
}

/** Keeps ActivityManager lookup failures outside the pure resolution policy and testable. */
fun resolveTemplateAnalysisMaximumLongEdgePixels(
    memoryClassQuery: () -> Int?,
): Int = TemplateAnalysisResolutionPolicy.maximumLongEdgePixels(
    runCatching(memoryClassQuery).getOrNull(),
)
