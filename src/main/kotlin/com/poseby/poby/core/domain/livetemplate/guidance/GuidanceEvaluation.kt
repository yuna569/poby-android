package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.GuidanceFieldAssessment
import com.poseby.poby.core.domain.livetemplate.allowsOptionalInstruction
import com.poseby.poby.core.domain.livetemplate.GuidanceInstruction

data class GuidanceEvaluation(
    val fieldAssessments: List<GuidanceFieldAssessment>,
    val instruction: GuidanceInstruction?,
    val allRequiredFieldsMatched: Boolean,
    val analyzerUnavailable: Boolean,
    val candidateInstructions: List<GuidanceInstruction> = emptyList(),
) {
    init {
        require(fieldAssessments.distinctBy { it.field }.size == fieldAssessments.size) {
            "Each guidance field can be evaluated only once."
        }
        val instructionAssessment = instruction?.let { currentInstruction ->
            fieldAssessments.singleOrNull { it.field == currentInstruction.field }
        }
        require(
            !allRequiredFieldsMatched ||
                instruction == null ||
                instructionAssessment?.allowsOptionalInstruction() == true,
        ) {
            "A matching evaluation can only contain eligible guidance-only advice."
        }
        require(!analyzerUnavailable || !allRequiredFieldsMatched) {
            "An unavailable analyzer cannot produce a matching evaluation."
        }
    }
}
