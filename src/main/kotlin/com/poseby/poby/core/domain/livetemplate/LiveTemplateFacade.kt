package com.poseby.poby.core.domain.livetemplate

import kotlinx.coroutines.flow.StateFlow

@JvmInline
value class ProgressFraction private constructor(val value: Double) {
    companion object {
        private const val MIN_VALUE = 0.0
        private const val MAX_VALUE = 1.0

        fun of(value: Double): ProgressFraction {
            require(value.isFinite() && value in MIN_VALUE..MAX_VALUE) {
                "Progress must be finite and between 0 and 1."
            }
            return ProgressFraction(value)
        }
    }
}

class TemplateImageData(bytes: ByteArray) {
    private val bytes = bytes.copyOf()

    val size: Int
        get() = bytes.size

    init {
        require(bytes.isNotEmpty()) { "Template image must not be empty." }
    }

    fun copyBytes(): ByteArray = bytes.copyOf()

    override fun equals(other: Any?): Boolean =
        other is TemplateImageData && bytes.contentEquals(other.bytes)

    override fun hashCode(): Int = bytes.contentHashCode()
}

data class CustomTemplateRequest(
    val image: TemplateImageData,
    val source: CustomTemplateSource,
    val displayName: String? = null,
)

enum class TemplateCreationError {
    INVALID_IMAGE,
    ANALYSIS_FAILED,
    METADATA_WRITE_FAILED,
    METADATA_VERIFICATION_FAILED,
    STORAGE_FAILED,
    CANCELLED,
}

sealed interface TemplateCreationState {
    data object Idle : TemplateCreationState

    data class ReadingMetadata(
        val progress: ProgressFraction?,
    ) : TemplateCreationState

    data class Analyzing(
        val progress: ProgressFraction?,
    ) : TemplateCreationState

    data object Saving : TemplateCreationState

    data class Completed(
        val templateId: TemplateId,
    ) : TemplateCreationState

    data class Failed(
        val error: TemplateCreationError,
        val recoverable: Boolean,
    ) : TemplateCreationState
}

sealed interface CreateTemplateResult {
    data class Created(
        val template: LiveTemplate,
    ) : CreateTemplateResult

    data class Failed(
        val error: TemplateCreationError,
    ) : CreateTemplateResult
}

sealed interface SelectTemplateResult {
    data class Selected(
        val template: LiveTemplate,
    ) : SelectTemplateResult {
        val cameraSettings: TemplateCameraSettings?
            get() = template.metadata.cameraSettings
    }

    data object Cleared : SelectTemplateResult
    data object NotFound : SelectTemplateResult
}

/** Controls whether a cache miss may start source-image analysis after immediate selection. */
enum class TemplateSelectionResolutionPolicy {
    BACKGROUND_ENRICHMENT,
    CACHED_ONLY,
}

/**
 * Whether the selected template's optional live match profile has been interpreted.
 * `UNSUPPORTED` is terminal and usable: outline-only guides must not leave Camera loading.
 */
enum class MatchProfileResolution {
    PENDING,
    SUPPORTED,
    UNSUPPORTED,
}

sealed interface DeleteTemplateResult {
    data object Deleted : DeleteTemplateResult
    data object NotFound : DeleteTemplateResult
    data object BuiltInTemplateCannotBeDeleted : DeleteTemplateResult
}

data class LiveTemplateFacadeState(
    val templates: List<LiveTemplate>,
    val selectedTemplateId: TemplateId?,
    val creationState: TemplateCreationState,
    val guidanceSnapshot: GuidanceSnapshot?,
    val matchProfileResolutions: Map<TemplateId, MatchProfileResolution> = emptyMap(),
) {
    val selectedTemplate: LiveTemplate?
        get() = templates.firstOrNull { it.id == selectedTemplateId }

    val selectedCameraSettings: TemplateCameraSettings?
        get() = selectedTemplate?.metadata?.cameraSettings

    val selectedMatchProfileResolution: MatchProfileResolution?
        get() = selectedTemplateId?.let(matchProfileResolutions::get)
}

interface LiveTemplateFacade {
    val state: StateFlow<LiveTemplateFacadeState>

    suspend fun selectTemplate(
        templateId: TemplateId?,
        resolutionPolicy: TemplateSelectionResolutionPolicy =
            TemplateSelectionResolutionPolicy.BACKGROUND_ENRICHMENT,
    ): SelectTemplateResult

    suspend fun createCustomTemplate(request: CustomTemplateRequest): CreateTemplateResult

    suspend fun deleteTemplate(templateId: TemplateId): DeleteTemplateResult

    fun clearCreationState()
}
