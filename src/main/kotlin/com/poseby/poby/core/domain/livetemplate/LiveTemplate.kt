package com.poseby.poby.core.domain.livetemplate

import com.poseby.poby.core.domain.entities.BoundingBox

@JvmInline
value class TemplateId(val value: String) {
    init {
        require(value.isNotBlank()) { "TemplateId must not be blank." }
    }
}

@JvmInline
value class TemplateAssetId(val value: String) {
    init {
        require(value.isNotBlank()) { "TemplateAssetId must not be blank." }
    }
}

enum class BuiltInTemplateCategory {
    FRONT,
    REAR,
    TRIPOD,
}

enum class TemplateAspectRatio(
    val serializedValue: String,
    private val widthUnits: Int?,
    private val heightUnits: Int?,
) {
    RATIO_1_1("1:1", 1, 1),
    RATIO_3_4("3:4", 3, 4),
    RATIO_9_16("9:16", 9, 16),
    RATIO_4_3("4:3", 4, 3),
    RATIO_16_9("16:9", 16, 9),
    OTHER("OTHER", null, null),
    ;

    private fun matches(
        widthPixels: Int,
        heightPixels: Int,
    ): Boolean {
        val expectedWidth = widthUnits ?: return false
        val expectedHeight = heightUnits ?: return false
        return widthPixels.toLong() * expectedHeight ==
            heightPixels.toLong() * expectedWidth
    }

    companion object {
        fun fromDimensions(
            widthPixels: Int,
            heightPixels: Int,
        ): TemplateAspectRatio {
            require(widthPixels > MIN_DIMENSION_PIXELS && heightPixels > MIN_DIMENSION_PIXELS) {
                "Image dimensions must be positive."
            }
            return entries.firstOrNull { it.matches(widthPixels, heightPixels) } ?: OTHER
        }

        fun fromSerializedValue(value: String): TemplateAspectRatio =
            entries.firstOrNull { it.serializedValue == value }
                ?: throw IllegalArgumentException("Unsupported template aspect ratio: $value")

        private const val MIN_DIMENSION_PIXELS = 0
    }
}

enum class CustomTemplateSource {
    IMPORTED,
    CAPTURED_IN_APP,
}

sealed interface TemplateKind {
    data class BuiltIn(
        val category: BuiltInTemplateCategory,
    ) : TemplateKind

    data class Custom(
        val source: CustomTemplateSource,
    ) : TemplateKind
}

data class SubjectOutline(
    val assetId: TemplateAssetId,
    val sourceAspectRatio: Double,
    val boundingBox: BoundingBox,
    val silhouette: SubjectSilhouette? = null,
    val faceJaw: FaceJawContour? = null,
    val faceYaw: AngleDegrees? = null,
    val facePose: FacePose? = null,
    val faceExpression: FaceExpression? = null,
    val bodyPose: com.poseby.poby.core.domain.livetemplate.BodyPose? = null,
) {
    init {
        require(sourceAspectRatio.isFinite() && sourceAspectRatio > MIN_ASPECT_RATIO) {
            "sourceAspectRatio must be finite and positive."
        }
        require(boundingBox.left in NORMALIZED_RANGE)
        require(boundingBox.top in NORMALIZED_RANGE)
        require(boundingBox.right in NORMALIZED_RANGE)
        require(boundingBox.bottom in NORMALIZED_RANGE)
        require(boundingBox.right > boundingBox.left) {
            "Bounding box right must be greater than left."
        }
        require(boundingBox.bottom > boundingBox.top) {
            "Bounding box bottom must be greater than top."
        }
    }

    companion object {
        private const val MIN_ASPECT_RATIO = 0.0
        private val NORMALIZED_RANGE = 0f..1f
    }
}

class SubjectSilhouette(
    val widthCells: Int,
    val heightCells: Int,
    foregroundCells: BooleanArray,
) {
    private val cells = foregroundCells.copyOf()

    init {
        require(widthCells > MIN_GRID_DIMENSION && heightCells > MIN_GRID_DIMENSION) {
            "Silhouette grid dimensions must be positive."
        }
        require(cells.size == widthCells * heightCells) {
            "Silhouette cells must match its grid dimensions."
        }
        require(cells.any { it }) {
            "Silhouette must contain at least one foreground cell."
        }
    }

    fun isForeground(
        x: Int,
        y: Int,
    ): Boolean {
        require(x in 0 until widthCells && y in 0 until heightCells) {
            "Silhouette coordinates must be inside the grid."
        }
        return cells[y * widthCells + x]
    }

    fun sampleNormalized(
        x: Double,
        y: Double,
    ): Boolean {
        if (x !in NORMALIZED_RANGE || y !in NORMALIZED_RANGE) return false
        val cellX = (x * widthCells).toInt().coerceAtMost(widthCells - 1)
        val cellY = (y * heightCells).toInt().coerceAtMost(heightCells - 1)
        return isForeground(cellX, cellY)
    }

    fun mirroredHorizontally(): SubjectSilhouette = create(
        widthCells = widthCells,
        heightCells = heightCells,
    ) { x, y ->
        isForeground(widthCells - x - 1, y)
    }

    override fun equals(other: Any?): Boolean =
        other is SubjectSilhouette &&
            widthCells == other.widthCells &&
            heightCells == other.heightCells &&
            cells.contentEquals(other.cells)

    override fun hashCode(): Int {
        var result = widthCells
        result = HASH_MULTIPLIER * result + heightCells
        result = HASH_MULTIPLIER * result + cells.contentHashCode()
        return result
    }

    override fun toString(): String =
        "SubjectSilhouette(widthCells=$widthCells, heightCells=$heightCells)"

    companion object {
        fun create(
            widthCells: Int,
            heightCells: Int,
            isForeground: (x: Int, y: Int) -> Boolean,
        ): SubjectSilhouette {
            require(widthCells > MIN_GRID_DIMENSION && heightCells > MIN_GRID_DIMENSION) {
                "Silhouette grid dimensions must be positive."
            }
            return SubjectSilhouette(
                widthCells = widthCells,
                heightCells = heightCells,
                foregroundCells = BooleanArray(widthCells * heightCells) { index ->
                    isForeground(index % widthCells, index / widthCells)
                },
            )
        }

        private const val MIN_GRID_DIMENSION = 0
        private const val HASH_MULTIPLIER = 31
        private val NORMALIZED_RANGE = 0.0..1.0
    }
}

data class LiveTemplate(
    val id: TemplateId,
    val createdAtEpochMillis: Long,
    val kind: TemplateKind,
    val aspectRatio: TemplateAspectRatio,
    val metadata: TemplateMetadata,
) {
    init {
        require(createdAtEpochMillis >= MIN_EPOCH_MILLIS) {
            "createdAtEpochMillis must not be negative."
        }
    }

    val guidanceMode: TemplateGuidanceMode
        get() = metadata.guidanceMode

    companion object {
        private const val MIN_EPOCH_MILLIS = 0L
    }
}
