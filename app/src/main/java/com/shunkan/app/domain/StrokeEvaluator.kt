package com.shunkan.app.domain

import kotlin.math.hypot

data class StrokeEvaluation(
    val accepted: Boolean,
    val score: Int,
    val feedback: String
)

/**
 * Evaluates a user-drawn stroke (normalized to KanjiVG's 0..109 coordinate space) against
 * the expected reference stroke.
 */
object StrokeEvaluator {

    const val VIEWBOX_SIZE = 109f

    fun evaluate(
        userStroke: List<StrokePoint>,
        targetSvgPath: String,
        relaxedForMemoryTest: Boolean = false
    ): StrokeEvaluation {
        val targetRaw = SvgPathSampler.sample(targetSvgPath)
        if (targetRaw.isEmpty() || userStroke.isEmpty()) {
            return StrokeEvaluation(accepted = false, score = 0, feedback = "Draw the stroke across the box")
        }

        val targetResampled = SvgPathSampler.resample(targetRaw, targetCount = 24)
        val userResampled = SvgPathSampler.resample(userStroke, targetCount = 24)

        val targetLen = SvgPathSampler.pathLength(targetResampled)
        val userLen = SvgPathSampler.pathLength(userResampled)

        // Short dot strokes (e.g., 丶) can have small length; full strokes shouldn't be accidental taps.
        val minUserLen = (targetLen * 0.25f).coerceIn(4f, 10f)
        if (userLen < minUserLen && targetLen > 12f) {
            return StrokeEvaluation(
                accepted = false,
                score = 20,
                feedback = "Stroke is too short — draw the full line"
            )
        }

        val startDist = dist(userResampled.first(), targetResampled.first())
        val endDist = dist(userResampled.last(), targetResampled.last())

        val forwardError = meanPointDistance(userResampled, targetResampled)
        val reversedError = meanPointDistance(userResampled, targetResampled.reversed())

        val endpointLimit = if (relaxedForMemoryTest) 34f else 28f
        val meanErrorLimit = if (relaxedForMemoryTest) 28f else 22f

        // Detect strokes drawn in the opposite direction when target isn't tiny.
        if (targetLen > 18f && reversedError + 4f < forwardError && startDist > endpointLimit) {
            return StrokeEvaluation(
                accepted = false,
                score = 35,
                feedback = "Wrong stroke direction — start from the highlighted dot"
            )
        }

        if (startDist > endpointLimit || endDist > endpointLimit || forwardError > meanErrorLimit) {
            return StrokeEvaluation(
                accepted = false,
                score = ((1f - (forwardError / 55f)).coerceIn(0f, 0.7f) * 100f).toInt(),
                feedback = "Not quite — match the stroke position and shape"
            )
        }

        val combinedError = (forwardError * 0.6f) + ((startDist + endDist) * 0.2f)
        val score = (100f - (combinedError * 2.2f)).toInt().coerceIn(65, 100)
        return StrokeEvaluation(
            accepted = true,
            score = score,
            feedback = if (score >= 88) "Clean stroke!" else "Good!"
        )
    }

    private fun meanPointDistance(a: List<StrokePoint>, b: List<StrokePoint>): Float {
        val count = minOf(a.size, b.size)
        if (count == 0) return Float.MAX_VALUE
        var sum = 0f
        for (i in 0 until count) {
            sum += dist(a[i], b[i])
        }
        return sum / count.toFloat()
    }

    private fun dist(a: StrokePoint, b: StrokePoint): Float = hypot(a.x - b.x, a.y - b.y)
}
