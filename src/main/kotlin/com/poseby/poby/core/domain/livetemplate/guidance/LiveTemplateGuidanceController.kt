package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.livetemplate.GuidanceReadiness
import com.poseby.poby.core.domain.livetemplate.GuidanceSnapshot
import com.poseby.poby.core.domain.livetemplate.LiveTemplate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LiveTemplateGuidanceController(
    private val session: RealtimeGuidanceSession = RealtimeGuidanceSession(),
) {
    private val mutableSnapshot = MutableStateFlow(
        GuidanceSnapshot(
            templateId = null,
            guidanceMode = null,
            readiness = GuidanceReadiness.NO_TEMPLATE,
            instruction = null,
            fieldAssessments = emptyList(),
            observedAtEpochMillis = INITIAL_EPOCH_MILLIS,
        ),
    )

    val snapshot: StateFlow<GuidanceSnapshot> = mutableSnapshot.asStateFlow()

    fun selectTemplate(
        template: LiveTemplate?,
        selectedAtEpochMillis: Long,
    ): GuidanceSnapshot = session.selectTemplate(template, selectedAtEpochMillis).also {
        mutableSnapshot.value = it
    }

    fun needsBodyPoseAnalysis(): Boolean = session.needsBodyPoseAnalysis()

    fun captureTemplate(): LiveTemplate? = session.captureTemplate()

    fun tryStartAnalysis(atEpochMillis: Long): Boolean =
        session.tryStartAnalysis(atEpochMillis)

    fun completeAnalysis(observation: RealtimeGuidanceObservation, compositionOnly: Boolean = false): GuidanceSnapshot =
        session.completeAnalysis(observation, compositionOnly).also {
            mutableSnapshot.value = it
        }

    fun cancelAnalysis() {
        session.cancelAnalysis()
    }

    companion object {
        private const val INITIAL_EPOCH_MILLIS = 0L
    }
}
