package com.poseby.poby.core.domain.entities

/** The deterministic UI order for the local guide repository snapshot. */
fun orderGuideSnapshot(guides: List<Guide>): List<Guide> =
    guides.sortedWith(
        compareBy<Guide> { it.category.ordinal }
            .thenBy { it.sortOrder }
            .thenBy { it.createdAt }
            .thenBy { it.id },
    )

/**
 * Resolves the metadata portion of a pending custom registration before any files are written.
 * The repository invokes it inside its mutex-protected write path.
 */
fun existingCustomGuideForIdempotencyKey(
    customGuides: List<Guide>,
    idempotencyKey: String,
): Guide? = customGuides.firstOrNull { it.id == idempotencyKey }
