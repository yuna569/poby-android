package com.poseby.poby.core.domain.livetemplate.guidance

fun normalizedGuidanceScore(error: Double, tolerance: Double): Double =
    if (error == 0.0) 1.0 else if (tolerance <= 0.0) 0.0 else 1.0 / (1.0 + error / tolerance)
