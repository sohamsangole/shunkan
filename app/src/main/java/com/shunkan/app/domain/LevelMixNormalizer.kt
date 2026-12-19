package com.shunkan.app.domain

import kotlin.math.floor

/**
 * Pure-Kotlin helper that keeps multi-level JLPT percentages normalized to exact integers summing to 100.
 */
object LevelMixNormalizer {

    fun normalize(
        weights: Map<JlptLevel, Int>,
        fallback: JlptLevel = JlptLevel.N5
    ): Map<JlptLevel, Int> {
        if (weights.isEmpty()) return mapOf(fallback to 100)

        val orderedKeys = JlptLevel.entries.filter { it in weights }
        if (orderedKeys.isEmpty()) return mapOf(fallback to 100)

        val sanitized = orderedKeys.associateWith { (weights[it] ?: 0).coerceAtLeast(0) }
        val total = sanitized.values.sum()
        if (total == 100) return sanitized

        if (total == 0) {
            return distributeWithRemainder(
                keys = orderedKeys,
                rawShares = orderedKeys.map { 100.0 / orderedKeys.size },
                targetSum = 100
            )
        }

        return distributeWithRemainder(
            keys = orderedKeys,
            rawShares = orderedKeys.map { sanitized.getValue(it) * 100.0 / total },
            targetSum = 100
        )
    }

    fun toggleLevel(
        current: Map<JlptLevel, Int>,
        level: JlptLevel
    ): Map<JlptLevel, Int> {
        val normalized = normalize(current)
        if (level in normalized) {
            // Keep at least one level active.
            if (normalized.size <= 1) return normalized
            return normalize(normalized - level)
        }

        val newCount = normalized.size + 1
        val newLevelShare = (100.0 / newCount).toInt().coerceIn(1, 99)
        val remainder = 100 - newLevelShare
        val existingKeys = JlptLevel.entries.filter { it in normalized }
        val existingSum = existingKeys.sumOf { normalized.getValue(it) }

        val scaledExisting = if (existingSum <= 0) {
            distributeWithRemainder(
                keys = existingKeys,
                rawShares = existingKeys.map { remainder.toDouble() / existingKeys.size },
                targetSum = remainder
            )
        } else {
            distributeWithRemainder(
                keys = existingKeys,
                rawShares = existingKeys.map { normalized.getValue(it) * remainder.toDouble() / existingSum },
                targetSum = remainder
            )
        }

        return normalize(scaledExisting + (level to newLevelShare))
    }

    fun updatePercentage(
        current: Map<JlptLevel, Int>,
        target: JlptLevel,
        newPercentage: Int
    ): Map<JlptLevel, Int> {
        val normalized = normalize(current)
        if (target !in normalized) return normalized
        if (normalized.size == 1) return mapOf(target to 100)

        val clamped = newPercentage.coerceIn(0, 100)
        val remaining = 100 - clamped
        val others = JlptLevel.entries.filter { it in normalized && it != target }

        if (others.size == 1) {
            return normalize(
                mapOf(
                    target to clamped,
                    others.first() to remaining
                )
            )
        }

        val otherSum = others.sumOf { normalized.getValue(it) }
        val distributedOthers = if (otherSum <= 0) {
            distributeWithRemainder(
                keys = others,
                rawShares = others.map { remaining.toDouble() / others.size },
                targetSum = remaining
            )
        } else {
            distributeWithRemainder(
                keys = others,
                rawShares = others.map { normalized.getValue(it) * remaining.toDouble() / otherSum },
                targetSum = remaining
            )
        }

        return normalize(distributedOthers + (target to clamped))
    }

    fun filterToAvailable(
        current: Map<JlptLevel, Int>,
        availableLevels: Set<JlptLevel>
    ): Map<JlptLevel, Int> {
        if (availableLevels.isEmpty()) return normalize(current)
        val filtered = current.filterKeys { it in availableLevels }
        if (filtered.isNotEmpty()) return normalize(filtered)
        val firstAvailable = JlptLevel.entries.first { it in availableLevels }
        return mapOf(firstAvailable to 100)
    }

    private fun distributeWithRemainder(
        keys: List<JlptLevel>,
        rawShares: List<Double>,
        targetSum: Int
    ): Map<JlptLevel, Int> {
        val floors = rawShares.map { floor(it).toInt() }.toMutableList()
        var deficit = targetSum - floors.sum()
        val remainders = rawShares.mapIndexed { idx, value ->
            idx to (value - floors[idx])
        }.sortedByDescending { it.second }

        var ptr = 0
        while (deficit > 0 && remainders.isNotEmpty()) {
            val idx = remainders[ptr % remainders.size].first
            floors[idx]++
            deficit--
            ptr++
        }

        val out = linkedMapOf<JlptLevel, Int>()
        keys.forEachIndexed { idx, level ->
            out[level] = floors[idx]
        }
        return out
    }
}
