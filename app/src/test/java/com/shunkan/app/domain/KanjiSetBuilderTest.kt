package com.shunkan.app.domain

import com.shunkan.app.data.local.entities.KanjiEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KanjiSetBuilderTest {

    private fun fakeKanji(id: String, jlpt: String, strokes: Int, freq: Int = 1) = KanjiEntity(
        id = id,
        character = id,
        meanings = listOf("m_$id"),
        onyomi = listOf("おん"),
        kunyomi = listOf("くん"),
        jlpt = jlpt,
        frequencyRank = freq,
        commonness = "common",
        strokeCount = strokes,
        grade = null,
        tags = emptyList()
    )

    @Test
    fun splitsN5Count145IntoTwelveBalancedSetsOfTwelve() {
        val list = (1..145).map { i -> fakeKanji("n5_$i", "n5", strokes = (i % 12) + 1, freq = i) }
        val sets = KanjiSetBuilder.buildSetsForLevel(JlptLevel.N5, list)

        assertEquals(12, sets.size)
        sets.forEachIndexed { idx, set ->
            assertEquals("n5_set_${idx + 1}", set.id)
            assertEquals(12, set.kanjiCount)
            assertEquals(6, set.pairs.size)
            set.pairs.forEach { pair ->
                assertTrue(
                    "Difficult (${pair.difficult.strokeCount}) should be >= Easy (${pair.easy.strokeCount})",
                    (pair.difficult.strokeCount ?: 0) >= (pair.easy.strokeCount ?: 0)
                )
            }
        }

        // All 144 included kanji are unique across all sets (exclusive coverage)
        val allIds = sets.flatMap { set -> set.allKanji.map { it.id } }
        assertEquals(144, allIds.size)
        assertEquals(144, allIds.toSet().size)
    }

    @Test
    fun splitsN4Count172IntoFourteenBalancedSetsOfTwelve() {
        val list = (1..172).map { i -> fakeKanji("n4_$i", "n4", strokes = (i % 15) + 2, freq = i) }
        val sets = KanjiSetBuilder.buildSetsForLevel(JlptLevel.N4, list)

        assertEquals(14, sets.size)
        assertTrue(sets.all { it.kanjiCount == 12 && it.pairs.size == 6 })

        val allIds = sets.flatMap { set -> set.allKanji.map { it.id } }
        assertEquals(168, allIds.size)
        assertEquals(168, allIds.toSet().size)
    }

    @Test
    fun emptyListReturnsNoSets() {
        assertTrue(KanjiSetBuilder.buildSetsForLevel(JlptLevel.N5, emptyList()).isEmpty())
    }
}
