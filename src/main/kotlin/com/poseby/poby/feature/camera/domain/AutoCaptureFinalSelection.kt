package com.poseby.poby.feature.camera.domain

import com.poseby.poby.core.domain.livetemplate.guidance.*

import com.poseby.poby.core.domain.livetemplate.FaceExpressionTokens
import kotlin.math.floor

data class AutoCaptureCandidate(
    val capture: RankedCapture,
    val sharpness: Double,
    val blurEvidence: AutoCaptureBlurEvidence? = null,
    val composition: AutoCaptureComposition? = null,
    val regionQuality: List<CaptureRegionQuality> = emptyList(),
    val policyVersion: Int = 1,
    val sourceFrameIndex: Int? = null,
) {
    companion object { const val CURRENT_POLICY_VERSION = 10 }
    init { require(sharpness.isFinite() && sharpness >= 0.0) }
    val hasDetectedPerson get() = composition?.geometry?.hasDetectedPerson == true
    val verified get() = composition?.checks?.let { it.isNotEmpty() && it.all { c -> c.verdict == CaptureVerdict.PASS } } == true &&
        regionQuality.isNotEmpty() && regionQuality.all { it.verdict == CaptureVerdict.PASS }
}

/** Shared ranking for legacy selection, full review, and video recommendations. */
class AutoCaptureFinalSelection(
    private val ranking: AutoCaptureRankingConfig = AutoCaptureRankingConfig(),
    private val compositionConfig: AutoCaptureCompositionConfig = AutoCaptureCompositionConfig(),
    blurConfig: AutoCaptureBlurConfig = AutoCaptureBlurConfig(),
    qualityConfig: AutoCaptureQualityConfig = AutoCaptureQualityConfig(body = blurConfig),
) {
    private val qualityClassifier = AutoCaptureQualityClassifier(qualityConfig)
    private val blurClassifier = AutoCaptureBlurClassifier(blurConfig)
    fun isRejectedForBlur(candidate: AutoCaptureCandidate): Boolean = if (candidate.regionQuality.isNotEmpty())
        candidate.regionQuality.any { qualityClassifier.assess(it) == CaptureVerdict.FAIL } else blurClassifier.shouldExclude(candidate.blurEvidence)

    fun isRejectedForComposition(candidate: AutoCaptureCandidate): Boolean = candidate.composition?.let { composition ->
        composition.checks?.any { it.verdict == CaptureVerdict.FAIL } ?: !composition.isEligible(compositionConfig)
    } ?: false

    fun select(pool: List<AutoCaptureCandidate>): List<RankedCapture> = order(pool, false)

    /** Review keeps every saved moment, including failures and near duplicates. */
    fun rankAll(pool: List<AutoCaptureCandidate>): List<RankedCapture> = order(pool, true)

    /** Keep the entire boundary band: expressions must not lose a tie before observation. */
    fun shortlistVideo(pool: List<AutoCaptureCandidate>, limit: Int): List<RankedCapture> {
        require(limit > 0)
        val eligible = eligibleVideo(pool)
        val sorted = if (eligible.isNotEmpty()) eligible.sortedWith(videoComparator) else pool.filter { it.hasDetectedPerson }.sortedWith(fallbackComparator)
        val boundary = sorted.getOrNull(limit - 1) ?: return sorted.map { it.capture }
        return sorted.takeWhile {
            if (eligible.isNotEmpty()) band(it) >= band(boundary)
            else fallbackTier(it) < fallbackTier(boundary) ||
                (fallbackTier(it) == fallbackTier(boundary) && band(it) >= band(boundary))
        }.map { it.capture }
    }

    fun isVideoEligible(candidate: AutoCaptureCandidate): Boolean =
        candidate.hasDetectedPerson && hasPassingQuality(candidate) && hasPassingComposition(candidate)

    private fun hasPassingQuality(candidate: AutoCaptureCandidate) =
        candidate.regionQuality.isNotEmpty() && candidate.regionQuality.all { it.verdict == CaptureVerdict.PASS }

    private fun hasPassingComposition(candidate: AutoCaptureCandidate): Boolean {
        val checks = candidate.composition?.checks ?: return false
        return checks.isNotEmpty() && checks.none { check ->
            check.verdict == CaptureVerdict.FAIL ||
                (check.verdict == CaptureVerdict.UNKNOWN && !check.reason.startsWith("camera_"))
        }
    }

    private fun eligibleVideo(pool: List<AutoCaptureCandidate>) = pool.filter(::isVideoEligible)
    private val videoComparator = compareByDescending<AutoCaptureCandidate> { band(it) }
        .thenByDescending { it.capture.rank.auxiliary }.thenByDescending { it.sharpness }
        .thenByDescending { it.capture.rank.primary }.thenBy { it.capture.sequence }.thenBy { it.capture.id }

    /** Order already-selected photos without applying eligibility or deduplication again. */
    fun orderVideoCandidates(candidates: List<AutoCaptureCandidate>): List<AutoCaptureCandidate> =
        candidates.sortedWith(videoComparator)

    private enum class FallbackTier { CLEAR, COMPOSITION, OTHER_PERSON }

    private fun fallbackTier(candidate: AutoCaptureCandidate): FallbackTier = when {
        hasPassingQuality(candidate) -> FallbackTier.CLEAR
        hasPassingComposition(candidate) -> FallbackTier.COMPOSITION
        else -> FallbackTier.OTHER_PERSON
    }

    // Unknown evidence is never promoted to PASS. It remains in the last applicable tier.
    private val fallbackComparator = compareBy<AutoCaptureCandidate> { fallbackTier(it) }.then(videoComparator)

    fun recommendVideo(pool: List<AutoCaptureCandidate>, recordingDurationUs: Long = 0L): List<RankedCapture> {
        val eligible = eligibleVideo(pool)
        val fallback = eligible.isEmpty()
        val ordered = if (fallback) pool.filter { it.hasDetectedPerson }.sortedWith(fallbackComparator) else eligible.sortedWith(videoComparator)
        val limit = if (fallback) ranking.fallbackLimit(recordingDurationUs) else ranking.maximumVideoRecommendations
        val duplicates = AutoCaptureSelection(ranking)
        val selected = mutableListOf<RankedCapture>()
        for (candidate in ordered) {
            if (selected.none { duplicates.similar(it, candidate.capture) }) selected += candidate.capture
            if (selected.size == limit) break
        }
        return selected
    }

    private fun order(pool: List<AutoCaptureCandidate>, keepAll: Boolean,
        limit: Int = if (keepAll) Int.MAX_VALUE else ranking.maximumCandidates, deduplicate: Boolean = !keepAll): List<RankedCapture> {
        val blinks = blinkIds(pool)
        val remaining = pool.map { it.copy(regionQuality = it.regionQuality.map { region -> region.copy(verdict = qualityClassifier.assess(region)) }) }.filterNot { !keepAll && (isRejectedForBlur(it) || isRejectedForComposition(it) || it.capture.id in blinks) }.toMutableList()
        val selected = mutableListOf<AutoCaptureCandidate>()
        val originals = remaining.associateBy { it.capture.id }
        val duplicates = AutoCaptureSelection(ranking) { originals.getValue(it.id).sharpness }
        while (remaining.isNotEmpty() && selected.size < limit) {
            fun priority(candidate: AutoCaptureCandidate): Int {
                if (!keepAll) return if (candidate.verified) 0 else 1
                val checks = candidate.composition?.checks
                val hardFailure = checks?.any { it.verdict == CaptureVerdict.FAIL && ("crop_" in it.reason || it.reason.startsWith("visible_")) } == true
                if (hardFailure) return ReviewTier.CROPPED.ordinal
                if (isRejectedForComposition(candidate) || !AutoCaptureCollectionPolicy().accepts(candidate) || candidate.capture.id in blinks) return ReviewTier.QUALITY_FAILED.ordinal
                val uncertain = checks.isNullOrEmpty() || checks.any { it.verdict == CaptureVerdict.UNKNOWN } ||
                    candidate.regionQuality.isEmpty() || candidate.regionQuality.any { it.verdict != CaptureVerdict.PASS }
                return if (uncertain) ReviewTier.UNCERTAIN.ordinal else ReviewTier.VERIFIED.ordinal
            }
            // Confirmed blur cannot outrank a frame without confirmed blur on layout alone.
            val qualityPool = if (keepAll && remaining.any { !isRejectedForBlur(it) })
                remaining.filterNot(::isRejectedForBlur) else remaining
            val priority = qualityPool.minOf(::priority)
            val tier = qualityPool.filter { priority(it) == priority }
            val band = tier.maxOf { band(it) }
            val sameBand = tier.filter { band(it) == band }
            val best = sameBand.maxOf { it.sharpness }
            val peers = sameBand.filter { it.sharpness >= best * ranking.similarQualityFraction }
            val winner = peers.sortedWith(compareByDescending<AutoCaptureCandidate> { candidate ->
                selected.minOfOrNull { sceneDifference(candidate.capture.scene, it.capture.scene, ranking) } ?: 0
            }.thenByDescending { it.sharpness }.thenByDescending { it.capture.rank.primary }.thenBy { it.capture.sequence }).first()
            selected += winner
            remaining.removeAll { it.capture.id == winner.capture.id || (deduplicate && duplicates.similar(it.capture, winner.capture)) }
        }
        return selected.map { it.capture }
    }

    private enum class ReviewTier { VERIFIED, UNCERTAIN, QUALITY_FAILED, CROPPED }

    private fun band(candidate: AutoCaptureCandidate) = floor(candidate.capture.rank.primary / ranking.primaryBandWidth).toInt()

    /** Sparse observations cannot prove a blink. Preserve winks and sustained closure. */
    private fun blinkIds(pool: List<AutoCaptureCandidate>): Set<String> {
        val ordered = pool.sortedBy { it.capture.sequence }
        fun both(candidate: AutoCaptureCandidate, open: Boolean): Boolean = candidate.capture.scene.rawExpressions.take(2).let { eyes ->
            eyes.size == 2 && eyes.all { it != null && if (open) it >= FaceExpressionTokens.LIVE_EYE_OPEN_MINIMUM else it <= FaceExpressionTokens.LIVE_EYE_CLOSED_MAXIMUM }
        }
        return ordered.indices.filter { index ->
            if (index == 0 || index == ordered.lastIndex) false else {
                val before = ordered[index - 1]; val current = ordered[index]; val after = ordered[index + 1]
                both(before, true) && both(current, false) && both(after, true) &&
                    current.capture.sequence - before.capture.sequence in 1..MAX_BLINK_GAP_NANOS &&
                    after.capture.sequence - current.capture.sequence in 1..MAX_BLINK_GAP_NANOS
            }
        }.mapTo(mutableSetOf()) { ordered[it].capture.id }
    }

    private companion object { const val MAX_BLINK_GAP_NANOS = 150_000_000L }
}

data class CaptureRegionQuality(
    val region: String, val width: Int, val height: Int, val contrast: Double,
    val sharpness: Double, val blur: AutoCaptureBlurEvidence, val verdict: CaptureVerdict,
    val profileVersion: String,
    val recommendationReason: String? = null,
    val minimumSharpnessApplied: Double? = null,
) {
    init { require(width >= 0 && height >= 0 && contrast.isFinite() && contrast >= 0 && sharpness.isFinite() && sharpness >= 0 && profileVersion.isNotBlank()) }
}
