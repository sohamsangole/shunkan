package com.shunkan.app.domain

import com.shunkan.app.data.local.entities.KanjiEntity

data class KanjiPair(
    val difficult: KanjiEntity,
    val easy: KanjiEntity
)

data class KanjiSet(
    val id: String,
    val level: JlptLevel,
    val setNumber: Int,
    val title: String,
    val pairs: List<KanjiPair>
) {
    val allKanji: List<KanjiEntity>
        get() = pairs.flatMap { listOf(it.difficult, it.easy) }

    val kanjiCount: Int
        get() = pairs.size * 2
}

object KanjiSetBuilder {
    const val SET_SIZE = 12
    const val PAIRS_PER_SET = SET_SIZE / 2

    /**
     * Deterministically partitions a level's kanji into balanced sets of 12 (6 pairs).
     * Each pair combines one Difficult kanji (top) and one Easy kanji (bottom), ranked
     * by stroke count (primary) and frequency rank (tie-breaker).
     *
     * When [kanjiList] has at least [SET_SIZE] items, trims `size % SET_SIZE` simplest
     * kanji from the front so every set has exactly 12 kanji (e.g. N5: 145 -> 144 = 12 sets,
     * N4: 172 -> 168 = 14 sets).
     */
    fun buildSetsForLevel(level: JlptLevel, kanjiList: List<KanjiEntity>): List<KanjiSet> {
        if (kanjiList.isEmpty()) return emptyList()

        val sorted = kanjiList.sortedWith(
            compareBy<KanjiEntity>(
                { it.strokeCount ?: Int.MAX_VALUE },
                { it.frequencyRank ?: Int.MAX_VALUE },
                { it.id }
            )
        )

        if (sorted.size < SET_SIZE) {
            val usable = if (sorted.size % 2 == 1 && sorted.size > 1) sorted.drop(1) else sorted
            val pairs = if (usable.size == 1) {
                listOf(KanjiPair(difficult = usable[0], easy = usable[0]))
            } else {
                val half = usable.size / 2
                val easyPool = usable.take(half)
                val difficultPool = usable.drop(half).reversed()
                easyPool.indices.map { i ->
                    KanjiPair(difficult = difficultPool[i], easy = easyPool[i])
                }
            }
            return listOf(
                KanjiSet(
                    id = "${level.dbValue}_set_1",
                    level = level,
                    setNumber = 1,
                    title = "Set 1",
                    pairs = pairs
                )
            )
        }

        val remainder = sorted.size % SET_SIZE
        val trimmed = if (remainder > 0) sorted.drop(remainder) else sorted

        val half = trimmed.size / 2
        val easyPool = trimmed.take(half)
        val difficultPool = trimmed.drop(half).reversed()

        val allPairs = easyPool.indices.map { i ->
            KanjiPair(difficult = difficultPool[i], easy = easyPool[i])
        }

        return allPairs.chunked(PAIRS_PER_SET).mapIndexed { index, chunk ->
            val setNumber = index + 1
            KanjiSet(
                id = "${level.dbValue}_set_$setNumber",
                level = level,
                setNumber = setNumber,
                title = "Set $setNumber",
                pairs = chunk
            )
        }
    }
}
