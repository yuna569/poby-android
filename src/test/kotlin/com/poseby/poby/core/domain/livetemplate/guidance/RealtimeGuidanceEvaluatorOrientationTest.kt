package com.poseby.poby.core.domain.livetemplate.guidance

import com.poseby.poby.core.domain.entities.BoundingBox
import com.poseby.poby.core.domain.livetemplate.AngleDegrees
import com.poseby.poby.core.domain.livetemplate.CameraFacing
import com.poseby.poby.core.domain.livetemplate.GuidanceAction
import com.poseby.poby.core.domain.livetemplate.GuidanceField
import com.poseby.poby.core.domain.livetemplate.GuidanceFieldStatus
import com.poseby.poby.core.domain.livetemplate.LiveTemplate
import com.poseby.poby.core.domain.livetemplate.LiveTemplateTestFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 가로(4:3) 가이드를 고르고 기기를 반시계 방향으로 눕혀 찍는 상황. CameraX가 프레임을 기기
 * 방향대로 세워 주므로 분석 프레임은 4:3 가로이고 사람은 바로 서 있다. 센서 roll만 화면 축
 * 기준이라 -90° 근처가 된다.
 */
class RealtimeGuidanceEvaluatorOrientationTest {
    private val evaluator = RealtimeGuidanceEvaluator()
    private val template: LiveTemplate = landscapeTemplate()

    @Test
    fun sidewaysDeviceWithLevelCamera_matchesEveryRequiredField() {
        val evaluation = evaluator.evaluate(
            template = template,
            observation = sidewaysObservation(subject = template.metadata.outline.boundingBox),
        )

        assertTrue(evaluation.fieldAssessments.joinToString(), evaluation.allRequiredFieldsMatched)
        assertNull(evaluation.instruction)
        assertEquals(
            GuidanceFieldStatus.MATCHED,
            evaluation.fieldAssessments.single { it.field == GuidanceField.ROLL }.status,
        )
    }

    @Test
    fun portraitLockedImageWithSidewaysPhone_doesNotRequestReturnToPortrait() {
        val lockedTemplate = LiveTemplateTestFixtures.template()
        val observation = sidewaysObservation(lockedTemplate.metadata.outline.boundingBox)
            .copy(cameraAspectRatio = lockedTemplate.metadata.outline.sourceAspectRatio)
        val evaluation = evaluator.evaluate(lockedTemplate, observation)
        assertEquals(GuidanceFieldStatus.MATCHED,
            evaluation.fieldAssessments.single { it.field == GuidanceField.ROLL }.status)
        assertFalse(evaluation.instruction?.field == GuidanceField.ROLL)
    }

    @Test
    fun ignoringDeviceOrientation_failsRollForTheSameFrame() {
        // 수정 전 엔진: 화면 기준 roll -92°를 그대로 8° 허용치와 비교해 "기울이라"고 안내했다.
        val evaluation = evaluator.evaluate(
            template = template,
            observation = sidewaysObservation(subject = template.metadata.outline.boundingBox)
                .copy(deviceOrientation = PhysicalDeviceOrientation.PORTRAIT),
        )

        assertFalse(evaluation.allRequiredFieldsMatched)
        assertEquals(
            GuidanceFieldStatus.MISMATCHED,
            evaluation.fieldAssessments.single { it.field == GuidanceField.ROLL }.status,
        )
        assertEquals(GuidanceField.ROLL, evaluation.instruction?.field)
    }

    @Test
    fun sidewaysSubjectLeftOfGuide_stillRequestsMoveCameraLeft() {
        // 프레임이 이미 사용자 기준으로 서 있으므로 이동 안내는 세로일 때와 같은 규칙을 따른다.
        val box = template.metadata.outline.boundingBox
        val shifted = BoundingBox(
            left = box.left - SHIFT,
            top = box.top,
            right = box.right - SHIFT,
            bottom = box.bottom,
        )

        val evaluation = evaluator.evaluate(
            template = template,
            observation = sidewaysObservation(subject = shifted),
        )

        assertEquals(GuidanceField.OUTLINE, evaluation.instruction?.field)
        assertEquals(GuidanceAction.MOVE_LEFT, evaluation.instruction?.action)
    }

    private fun sidewaysObservation(subject: BoundingBox) = RealtimeGuidanceObservation(
        subjectBoundingBox = RealtimeObservation.Observed(subject),
        subjectSilhouette = RealtimeObservation.Observed(LiveTemplateTestFixtures.silhouette(subject)),
        pitch = RealtimeObservation.Observed(AngleDegrees(LiveTemplateTestFixtures.PITCH_DEGREES)),
        // 반시계로 90° 돌린 기기의 화면 기준 roll. 사용자 기준으로는 템플릿과 같은 -2°다.
        roll = RealtimeObservation.Observed(
            AngleDegrees(LiveTemplateTestFixtures.ROLL_DEGREES - SIDEWAYS.presentationDegrees),
        ),
        cameraFacing = CameraFacing.REAR,
        cameraAspectRatio = LANDSCAPE_ASPECT_RATIO,
        observedAtEpochMillis = OBSERVED_AT_EPOCH_MILLIS,
        deviceOrientation = SIDEWAYS,
    )

    private fun landscapeTemplate(): LiveTemplate {
        val outline = LiveTemplateTestFixtures.outline(
            BoundingBox(PERSON_LEFT, PERSON_TOP, PERSON_RIGHT, PERSON_BOTTOM),
        ).copy(sourceAspectRatio = LANDSCAPE_ASPECT_RATIO)
        return LiveTemplateTestFixtures.template(
            LiveTemplateTestFixtures.fullMetadata().copy(outline = outline),
        )
    }

    private companion object {
        val SIDEWAYS = PhysicalDeviceOrientation.LANDSCAPE_RIGHT
        const val LANDSCAPE_ASPECT_RATIO = 4.0 / 3.0
        const val PERSON_LEFT = 0.35f
        const val PERSON_TOP = 0.1f
        const val PERSON_RIGHT = 0.65f
        const val PERSON_BOTTOM = 0.9f
        const val SHIFT = 0.2f
        const val OBSERVED_AT_EPOCH_MILLIS = 2_000L
    }
}
