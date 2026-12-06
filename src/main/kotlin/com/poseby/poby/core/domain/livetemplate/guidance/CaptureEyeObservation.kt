package com.poseby.poby.core.domain.livetemplate.guidance

data class CaptureEyeObservation(
    val cameraNanos: Long,
    val trackingId: Int?,
    val leftOpen: Float?,
    val rightOpen: Float?,
    val usable: Boolean,
)
