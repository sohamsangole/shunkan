package com.shunkan.app.domain

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.shunkan.app.data.KanjiJsonDto
import com.shunkan.app.data.StrokeRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class StrokeEngineTest {

    @Test
    fun bundledKanjiStrokesCoversAll317KanjiFromKanjiJson() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val strokeRepo = StrokeRepository(context)
        val strokeMap = strokeRepo.ensureLoaded()

        val kanjiJsonRaw = context.assets.open("kanji.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val kanjiDtos = Json { ignoreUnknownKeys = true }.decodeFromString<List<KanjiJsonDto>>(kanjiJsonRaw)

        assertEquals(317, kanjiDtos.size)
        for (dto in kanjiDtos) {
            val strokes = strokeMap[dto.character]
            assertTrue("Missing strokes for ${dto.character}", !strokes.isNullOrEmpty())
        }

        assertEquals(1, strokeRepo.strokesFor("一").size)
        assertEquals(9, strokeRepo.strokesFor("食").size)
    }

    @Test
    fun strokeEvaluatorAcceptsCorrectStrokeAndRejectsReversedShortOrMisplacedStrokes() {
        // KanjiVG path for "一" (left-to-right horizontal stroke around y=52)
        val onePath = "M11,54.25c3.19,0.62,6.25,0.75,9.73,0.5c20.64-1.5,50.39-5.12,68.58-5.24c3.6-0.02,5.77,0.24,7.57,0.49"
        val sampled = SvgPathSampler.resample(SvgPathSampler.sample(onePath), targetCount = 24)
        assertEquals(24, sampled.size)

        // Slight finger wobble (+3 units vertically) should pass cleanly
        val validUserStroke = sampled.map { StrokePoint(it.x, it.y + 3f) }
        val validEval = StrokeEvaluator.evaluate(validUserStroke, onePath)
        assertTrue("Expected valid stroke to pass: ${validEval.feedback}", validEval.accepted)
        assertTrue(validEval.score >= 80)

        // Reversed direction (right-to-left) must be rejected
        val reversedEval = StrokeEvaluator.evaluate(sampled.reversed(), onePath)
        assertFalse(reversedEval.accepted)
        assertTrue(reversedEval.feedback.contains("direction", ignoreCase = true))

        // Tiny accidental tap must be rejected
        val tinyTap = listOf(StrokePoint(12f, 54f), StrokePoint(15f, 54f))
        val tinyEval = StrokeEvaluator.evaluate(tinyTap, onePath)
        assertFalse(tinyEval.accepted)

        // Misplaced stroke at bottom of canvas must be rejected
        val misplaced = sampled.map { StrokePoint(it.x, it.y + 42f) }
        val misplacedEval = StrokeEvaluator.evaluate(misplaced, onePath)
        assertFalse(misplacedEval.accepted)
    }
}
