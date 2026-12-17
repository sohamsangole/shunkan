package com.shunkan.app.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingEvaluatorTest {

    @Test
    fun acceptsMatchingKunyomiAndOnyomiHiraganaAndKatakanaNormalized() {
        val kunyomi = listOf("た")
        val onyomi = listOf("しょく")

        assertTrue(ReadingEvaluator.isCorrect("た", kunyomi, onyomi))
        assertTrue(ReadingEvaluator.isCorrect("  しょく　", kunyomi, onyomi))
        // Katakana input normalized to hiragana
        assertTrue(ReadingEvaluator.isCorrect("ショク", kunyomi, onyomi))
        assertTrue(ReadingEvaluator.isCorrect("タ", kunyomi, onyomi))
    }

    @Test
    fun rejectsWrongReadingsAndBlankInput() {
        assertFalse(ReadingEvaluator.isCorrect("のみ", listOf("た"), listOf("しょく")))
        assertFalse(ReadingEvaluator.isCorrect("eat", listOf("た"), listOf("しょく")))
        assertFalse(ReadingEvaluator.isCorrect("   ", listOf("た"), listOf("しょく")))
    }
}
