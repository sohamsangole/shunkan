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
        val userLevel = prefs.jlptLevel()
        val reviewRatio = prefs.reviewRatio().coerceIn(0.10, 0.40)
        val pool = resolvePool(userLevel, reviewRatio)
        if (pool.isEmpty()) return null

        val recent = prefs.recentKanjiIds()
        val selected = pool
            .map { it to weightFor(it, recent) }
            .weightedRandom()

        return dao.withExamples(selected.id)
    }

    internal suspend fun resolvePool(userLevel: JlptLevel, reviewRatio: Double): List<KanjiEntity> {
        val prev = userLevel.previous()
        val restLower = userLevel.allBelow().filter { it != prev }
        val roll = random.nextDouble()

        val primaryPool = when {
            // N5 has no lower levels: 100% N5.
            prev == null -> dao.byJlpt(userLevel)
            // N4 has only N5 below: (1 - reviewRatio) N4, reviewRatio N5 (80/20 at default 0.20).
            restLower.isEmpty() -> {
                if (roll < 1.0 - reviewRatio) dao.byJlpt(userLevel)
                else dao.byJlpt(prev)
            }
            // N3 and above: (1 - reviewRatio) current, reviewRatio/2 just lower, reviewRatio/2 rest lower (80/10/10 at 0.20).
            else -> {
                val currentCutoff = 1.0 - reviewRatio
                val prevCutoff = currentCutoff + (reviewRatio / 2.0)
                when {
                    roll < currentCutoff -> dao.byJlpt(userLevel)
                    roll < prevCutoff -> dao.byJlpt(prev)
                    else -> dao.byJlptIn(restLower)
                }
            }
        }

        if (primaryPool.isNotEmpty()) return primaryPool

        // Fallback when bundled dataset does not yet contain higher levels (e.g. N3-N1).
        val currentLevelPool = dao.byJlpt(userLevel)
        if (currentLevelPool.isNotEmpty()) return currentLevelPool

        val belowPool = dao.byJlptIn(userLevel.allBelow())
        if (belowPool.isNotEmpty()) return belowPool

        return dao.allKanji()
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
