package com.poseby.poby.core.domain.entities


import org.json.JSONObject
import java.util.UUID

/** The group in which a template is presented. */
enum class TemplateCategory {
    FRONT,
    BACK,
    TRIPOD,
    CUSTOM,
}

/** Whether a template ships with the app or was created by the user. */
enum class TemplateOrigin {
    BUILT_IN,
    CUSTOM,
}

/** A framework-free camera-facing recommendation for a template. */
enum class RecommendedCameraFacing {
    FRONT,
    BACK,
    UNKNOWN,
}

enum class CaptureMode {
    HANDHELD,
    TRIPOD,
}

enum class TemplateAspectRatio(val sourceAspectRatio: Float) {
    RATIO_1_1(1f),
    RATIO_3_4(3f / 4f),
    RATIO_9_16(9f / 16f),
    RATIO_4_3(4f / 3f),
    RATIO_16_9(16f / 9f),
    FULL(9f / 20f),
    ;

    companion object {
        /**
         * Legacy guides only contain a source aspect ratio. Pick the nearest supported
         * template ratio so they remain usable without changing their original value.
         */
        fun inferFrom(sourceAspectRatio: Float): TemplateAspectRatio =
            entries.minByOrNull { kotlin.math.abs(it.sourceAspectRatio - sourceAspectRatio) }
                ?: RATIO_3_4
    }
}

sealed interface GuideMigrationWarning {
    data class UnknownEnum(
        val field: String,
        val value: String,
    ) : GuideMigrationWarning

    data class InvalidSourceTemplateImageId(
        val value: String,
    ) : GuideMigrationWarning
}

data class GuideJsonReadResult(
    val guide: Guide,
    val warnings: List<GuideMigrationWarning>,
)

/** Raw optional values from the persisted template metadata schema. */
internal data class GuideTemplateJsonFields(
    val category: String? = null,
    val origin: String? = null,
    val recommendedFacing: String? = null,
    val captureMode: String? = null,
    val templateAspectRatio: String? = null,
    val sortOrder: Long? = null,
    val assetVersion: Int? = null,
    val sourceTemplateImageId: String? = null,
    val gender: String? = null,
    val ageBand: String? = null,
    val shootingType: String? = null,
)

data class BoundingBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    fun toJson(): JSONObject = JSONObject().apply {
        put("left", left.toDouble())
        put("top", top.toDouble())
        put("right", right.toDouble())
        put("bottom", bottom.toDouble())
    }

    companion object {
        fun fromJson(j: JSONObject): BoundingBox = BoundingBox(
            left = j.getDouble("left").toFloat(),
            top = j.getDouble("top").toFloat(),
            right = j.getDouble("right").toFloat(),
            bottom = j.getDouble("bottom").toFloat(),
        )

        fun iou(a: BoundingBox, b: BoundingBox): Float {
            val ix = maxOf(0f, minOf(a.right, b.right) - maxOf(a.left, b.left))
            val iy = maxOf(0f, minOf(a.bottom, b.bottom) - maxOf(a.top, b.top))
            val inter = ix * iy
            val union = a.width * a.height + b.width * b.height - inter
            if (union <= 0f) return 0f
            return inter / union
        }
    }
}

data class Guide(
    val id: String,
    val createdAt: Long,
    val sourceAspectRatio: Float,
    val bbox: BoundingBox,
    val category: TemplateCategory = TemplateCategory.CUSTOM,
    val origin: TemplateOrigin = TemplateOrigin.CUSTOM,
    val recommendedFacing: RecommendedCameraFacing = RecommendedCameraFacing.UNKNOWN,
    val captureMode: CaptureMode = CaptureMode.HANDHELD,
    val templateAspectRatio: TemplateAspectRatio = TemplateAspectRatio.inferFrom(sourceAspectRatio),
    val sortOrder: Long = createdAt,
    val assetVersion: Int = 0,
    /** 탐색 템플릿에서 생성된 가이드만 원본 template_images.id를 가진다. */
    val sourceTemplateImageId: String? = null,
    /** template_images.gender. 탐색 템플릿에서 생성된 가이드만 값을 가진다. */
    val gender: String? = null,
    /** template_images.age_band. 탐색 템플릿에서 생성된 가이드만 값을 가진다. */
    val ageBand: String? = null,
    /** template_images.shooting_type. 탐색 템플릿에서 생성된 가이드만 값을 가진다. */
    val shootingType: String? = null,
) {
    val deletable: Boolean get() = origin == TemplateOrigin.CUSTOM

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("createdAt", createdAt)
        put("sourceAspectRatio", sourceAspectRatio.toDouble())
        put("bbox", bbox.toJson())
        put("category", category.name)
        put("origin", origin.name)
        put("recommendedFacing", recommendedFacing.name)
        put("captureMode", captureMode.name)
        put("templateAspectRatio", templateAspectRatio.name)
        put("sortOrder", sortOrder)
        put("assetVersion", assetVersion)
        putOpt("sourceTemplateImageId", sourceTemplateImageId)
        putOpt("gender", gender)
        putOpt("ageBand", ageBand)
        putOpt("shootingType", shootingType)
    }

    companion object {
        fun fromJson(j: JSONObject): Guide = readJson(j).guide

        /**
         * Reads both the original four-field schema and the template schema. The reader is
         * intentionally non-mutating: callers decide when a later successful write migrates
         * metadata on disk.
         */
        fun readJson(j: JSONObject): GuideJsonReadResult {
            val id = j.getString("id")
            val createdAt = j.getLong("createdAt")
            val sourceAspectRatio = j.getDouble("sourceAspectRatio").toFloat()
            return fromPersistedValues(
                id = id,
                createdAt = createdAt,
                sourceAspectRatio = sourceAspectRatio,
                bbox = BoundingBox.fromJson(j.getJSONObject("bbox")),
                fields = GuideTemplateJsonFields(
                    category = j.optionalString("category"),
                    origin = j.optionalString("origin"),
                    recommendedFacing = j.optionalString("recommendedFacing"),
                    captureMode = j.optionalString("captureMode"),
                    templateAspectRatio = j.optionalString("templateAspectRatio"),
                    sortOrder = j.optionalLong("sortOrder"),
                    assetVersion = j.optionalInt("assetVersion"),
                    sourceTemplateImageId = j.optionalString("sourceTemplateImageId"),
                    gender = j.optionalString("gender"),
                    ageBand = j.optionalString("ageBand"),
                    shootingType = j.optionalString("shootingType"),
                ),
            )
        }

        internal fun fromPersistedValues(
            id: String,
            createdAt: Long,
            sourceAspectRatio: Float,
            bbox: BoundingBox,
            fields: GuideTemplateJsonFields,
        ): GuideJsonReadResult {
            val warnings = mutableListOf<GuideMigrationWarning>()
            val category = readEnum(fields.category, "category", TemplateCategory.CUSTOM, warnings)
            val origin = readEnum(fields.origin, "origin", TemplateOrigin.CUSTOM, warnings)
            val recommendedFacing = readEnum(
                fields.recommendedFacing,
                "recommendedFacing",
                RecommendedCameraFacing.UNKNOWN,
                warnings,
            )
            val captureMode = readEnum(fields.captureMode, "captureMode", CaptureMode.HANDHELD, warnings)
            val templateAspectRatio = readEnum(
                fields.templateAspectRatio,
                "templateAspectRatio",
                TemplateAspectRatio.inferFrom(sourceAspectRatio),
                warnings,
            )
            val sourceTemplateImageId = fields.sourceTemplateImageId?.let { rawValue ->
                runCatching { UUID.fromString(rawValue).toString() }
                    .getOrElse {
                        warnings += GuideMigrationWarning.InvalidSourceTemplateImageId(rawValue)
                        null
                    }
            }
            return GuideJsonReadResult(
                guide = Guide(
                    id = id,
                    createdAt = createdAt,
                    sourceAspectRatio = sourceAspectRatio,
                    bbox = bbox,
                    category = category,
                    origin = origin,
                    recommendedFacing = recommendedFacing,
                    captureMode = captureMode,
                    templateAspectRatio = templateAspectRatio,
                    sortOrder = fields.sortOrder ?: createdAt,
                    assetVersion = (fields.assetVersion ?: 0).coerceAtLeast(0),
                    sourceTemplateImageId = sourceTemplateImageId,
                    gender = fields.gender,
                    ageBand = fields.ageBand,
                    shootingType = fields.shootingType,
                ),
                warnings = warnings,
            )
        }

        internal fun Guide.toTemplateJsonFields(): GuideTemplateJsonFields = GuideTemplateJsonFields(
            category = category.name,
            origin = origin.name,
            recommendedFacing = recommendedFacing.name,
            captureMode = captureMode.name,
            templateAspectRatio = templateAspectRatio.name,
            sortOrder = sortOrder,
            assetVersion = assetVersion,
            sourceTemplateImageId = sourceTemplateImageId,
            gender = gender,
            ageBand = ageBand,
            shootingType = shootingType,
        )

        private inline fun <reified T : Enum<T>> readEnum(
            raw: String?,
            key: String,
            default: T,
            warnings: MutableList<GuideMigrationWarning>,
        ): T {
            raw ?: return default
            return enumValues<T>().firstOrNull { it.name == raw } ?: default.also {
                warnings += GuideMigrationWarning.UnknownEnum(key, raw)
            }
        }

        private fun JSONObject.optionalString(key: String): String? =
            if (has(key) && !isNull(key)) optString(key, "") else null

        private fun JSONObject.optionalLong(key: String): Long? =
            if (has(key) && !isNull(key)) optLong(key) else null

        private fun JSONObject.optionalInt(key: String): Int? =
            if (has(key) && !isNull(key)) optInt(key) else null

    }
}
