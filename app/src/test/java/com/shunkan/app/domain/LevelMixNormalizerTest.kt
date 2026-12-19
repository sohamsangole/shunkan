package com.shunkan.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class LevelMixNormalizerTest {

    @Test
    fun singleLevelAlwaysNormalizesTo100Percent() {
        assertEquals(mapOf(JlptLevel.N4 to 100), LevelMixNormalizer.normalize(mapOf(JlptLevel.N4 to 42)))
        assertEquals(mapOf(JlptLevel.N5 to 100), LevelMixNormalizer.normalize(emptyMap()))
    }

    @Test
    fun toggleLevelAddsBalancedShareAndCannotRemoveLastLevel() {
        val start = mapOf(JlptLevel.N4 to 100)
        // Cannot uncheck the sole active level
        assertEquals(start, LevelMixNormalizer.toggleLevel(start, JlptLevel.N4))

        // Adding N5 splits to 50 / 50
        val two = LevelMixNormalizer.toggleLevel(start, JlptLevel.N5)
        assertEquals(100, two.values.sum())
        assertEquals(mapOf(JlptLevel.N5 to 50, JlptLevel.N4 to 50), two)

        // Adding N3 keeps sum at 100 across 3 levels
        val three = LevelMixNormalizer.toggleLevel(two, JlptLevel.N3)
        assertEquals(3, three.size)
        assertEquals(100, three.values.sum())

        // Removing N5 rebalances remaining two to 100
        val backToTwo = LevelMixNormalizer.toggleLevel(three, JlptLevel.N5)
        assertEquals(2, backToTwo.size)
        assertEquals(100, backToTwo.values.sum())
    }

    @Test
    fun updatePercentageAlwaysSumsToExactly100AcrossTwoAndThreeLevels() {
        val two = mapOf(JlptLevel.N5 to 50, JlptLevel.N4 to 50)
        val updatedTwo = LevelMixNormalizer.updatePercentage(two, JlptLevel.N4, 75)
        assertEquals(mapOf(JlptLevel.N5 to 25, JlptLevel.N4 to 75), updatedTwo)
        assertEquals(100, updatedTwo.values.sum())

        val edgeZero = LevelMixNormalizer.updatePercentage(two, JlptLevel.N4, 100)
        assertEquals(mapOf(JlptLevel.N5 to 0, JlptLevel.N4 to 100), edgeZero)

        val three = mapOf(JlptLevel.N5 to 20, JlptLevel.N4 to 50, JlptLevel.N3 to 30)
        val updatedThree = LevelMixNormalizer.updatePercentage(three, JlptLevel.N3, 60)
        assertEquals(60, updatedThree[JlptLevel.N3])
        assertEquals(100, updatedThree.values.sum())
    }

    @Test
    fun filterToAvailableDropsUnpopulatedLevelsAndKeepsValidMix() {
        val mix = mapOf(JlptLevel.N4 to 60, JlptLevel.N3 to 40)
        val filtered = LevelMixNormalizer.filterToAvailable(mix, setOf(JlptLevel.N5, JlptLevel.N4))
        assertEquals(mapOf(JlptLevel.N4 to 100), filtered)
    }
}
