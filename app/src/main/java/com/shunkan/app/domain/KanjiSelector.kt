package com.shunkan.app.domain

import com.shunkan.app.data.UserPrefs
import com.shunkan.app.data.local.KanjiDao
import com.shunkan.app.data.local.entities.KanjiEntity
import com.shunkan.app.data.local.entities.KanjiWithExamples
import kotlin.math.sqrt
import kotlin.random.Random

class KanjiSelector(
    private val dao: KanjiDao,
    private val prefs: UserPrefs,
    private val random: Random = Random.Default
) {

    suspend fun pickNext(): KanjiWithExamples? {
        val levelWeights = prefs.levelWeights()
        val pool = resolvePool(levelWeights)
        if (pool.isEmpty()) return null

        val recent = prefs.recentKanjiIds()
        val selected = pool
            .map { it to weightFor(it, recent) }
            .weightedRandom()

        return dao.withExamples(selected.id)
    }

    /**
     * Strictly picks from the levels present in [levelWeights] according to their percentage shares
     * (which sum to 100). Never pulls from unselected levels.
     */
    internal suspend fun resolvePool(levelWeights: Map<JlptLevel, Int>): List<KanjiEntity> {
        val normalized = LevelMixNormalizer.normalize(levelWeights)
        val positiveEntries = normalized.entries.filter { it.value > 0 }
        val activeEntries = if (positiveEntries.isNotEmpty()) positiveEntries else normalized.entries.toList()

        val totalShare = activeEntries.sumOf { it.value }.coerceAtLeast(1)
        var target = random.nextDouble() * totalShare
        var chosenLevel = activeEntries.last().key
        for ((level, pct) in activeEntries) {
            target -= pct
            if (target <= 0.0) {
                chosenLevel = level
                break
            }
        }

        val primaryPool = dao.byJlpt(chosenLevel)
        if (primaryPool.isNotEmpty()) return primaryPool

        // Fallback only within the user's other active selected levels (never unselected levels).
        val otherSelected = activeEntries.map { it.key }.filter { it != chosenLevel }
        if (otherSelected.isNotEmpty()) {
            val selectedPool = dao.byJlptIn(otherSelected)
            if (selectedPool.isNotEmpty()) return selectedPool
        }

        return emptyList()
    }

    internal fun weightFor(kanji: KanjiEntity, recent: List<String>): Double {
        val freqWeight = kanji.frequencyRank?.let { 1.0 / sqrt(it.toDouble() + 1.0) } ?: 0.5
        val commonWeight = when (kanji.commonness) {
            "very_common" -> 1.5
            "common" -> 1.2
            "uncommon" -> 0.6
            else -> 1.0
        }
        val recentPenalty = when (recent.indexOf(kanji.id)) {
            0 -> 0.0
            in 1..4 -> 0.15
            in 5..9 -> 0.4
            else -> 1.0
        }
        return freqWeight * commonWeight * recentPenalty
    }

    private fun List<Pair<KanjiEntity, Double>>.weightedRandom(): KanjiEntity {
        val totalWeight = sumOf { (_, weight) -> if (weight > 0.0) weight else 0.0 }
        if (totalWeight <= 0.0) {
            return this[random.nextInt(size)].first
        }

        var remaining = random.nextDouble() * totalWeight
        var lastPositive: KanjiEntity? = null
        for ((entity, weight) in this) {
            if (weight <= 0.0) continue
            lastPositive = entity
            remaining -= weight
            if (remaining <= 0.0) return entity
        }
        return lastPositive ?: first().first
    }
}
