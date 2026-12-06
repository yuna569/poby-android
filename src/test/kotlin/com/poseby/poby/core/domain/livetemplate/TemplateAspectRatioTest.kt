package com.poseby.poby.core.domain.livetemplate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TemplateAspectRatioTest {
    @Test
    fun supportedDimensions_areClassifiedByExactRatio() {
        val cases = listOf(
            Triple(1_080, 1_080, TemplateAspectRatio.RATIO_1_1),
            Triple(3_024, 4_032, TemplateAspectRatio.RATIO_3_4),
            Triple(1_080, 1_920, TemplateAspectRatio.RATIO_9_16),
            Triple(4_032, 3_024, TemplateAspectRatio.RATIO_4_3),
            Triple(1_920, 1_080, TemplateAspectRatio.RATIO_16_9),
        )

        cases.forEach { (widthPixels, heightPixels, expected) ->
            assertEquals(
                expected,
                TemplateAspectRatio.fromDimensions(widthPixels, heightPixels),
            )
        }
    }

    @Test
    fun unsupportedDimensions_areClassifiedAsOther() {
        assertEquals(
            TemplateAspectRatio.OTHER,
            TemplateAspectRatio.fromDimensions(widthPixels = 1_000, heightPixels = 1_300),
        )
    }

    @Test
    fun serializedValues_roundTrip() {
        TemplateAspectRatio.entries.forEach { aspectRatio ->
            assertEquals(
                aspectRatio,
                TemplateAspectRatio.fromSerializedValue(aspectRatio.serializedValue),
            )
        }
    }

    @Test
    fun invalidDimensions_areRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            TemplateAspectRatio.fromDimensions(widthPixels = 0, heightPixels = 1_080)
        }
    }
}
