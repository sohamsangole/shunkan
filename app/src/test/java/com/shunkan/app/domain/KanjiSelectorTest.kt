package com.shunkan.app.domain

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.shunkan.app.data.UserPrefs
import com.shunkan.app.data.local.KanjiDao
import com.shunkan.app.data.local.KanjiDatabase
import com.shunkan.app.data.local.entities.ExampleEntity
import com.shunkan.app.data.local.entities.KanjiEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class KanjiSelectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var db: KanjiDatabase
    private lateinit var dao: KanjiDao
    private lateinit var dataStoreScope: TestScope
    private lateinit var userPrefs: UserPrefs

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, KanjiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.kanjiDao()
        dataStoreScope = TestScope(UnconfinedTestDispatcher() + Job())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { tempFolder.newFile("selector_test.preferences_pb") }
        )
        userPrefs = UserPrefs(dataStore)
    }

    @After
    fun tearDown() {
        db.close()
        dataStoreScope.cancel()
    }

    private fun fakeKanji(
        id: String,
        jlpt: String,
        rank: Int? = 50,
        commonness: String = "common"
    ) = KanjiEntity(
        id = id,
        character = "字",
        meanings = listOf("character"),
        onyomi = listOf("じ"),
        kunyomi = listOf("あざ"),
        jlpt = jlpt,
        frequencyRank = rank,
        commonness = commonness,
        strokeCount = 6,
        grade = null,
        tags = emptyList()
    )

    private suspend fun seedLevels(vararg levels: Pair<String, Int>) {
        val kanjiList = mutableListOf<KanjiEntity>()
        val exampleList = mutableListOf<ExampleEntity>()
        for ((jlpt, count) in levels) {
            repeat(count) { i ->
                val id = "${jlpt}_$i"
                kanjiList.add(fakeKanji(id = id, jlpt = jlpt, rank = i + 1))
                exampleList.add(
                    ExampleEntity(
                        kanjiId = id,
                        word = "単語$i",
                        reading = "たんご",
                        meaning = "word $i",
                        isOnyomi = true
                    )
                )
            }
        }
        dao.replaceAll(kanjiList, exampleList)
    }

    @Test
    fun returnsNullWhenDatabaseIsEmpty() = runTest {
        val selector = KanjiSelector(dao, userPrefs, Random(42))
        assertNull(selector.pickNext())
    }

    @Test
    fun n5UserReceives100PercentN5Kanji() = runTest {
        seedLevels("n5" to 20, "n4" to 20)
        userPrefs.setJlptLevel(JlptLevel.N5)
        val selector = KanjiSelector(dao, userPrefs, Random(123))

        repeat(200) {
            val picked = selector.pickNext()
            assertNotNull(picked)
            assertEquals("n5", picked!!.kanji.jlpt)
        }
    }

    @Test
    fun n4UserReceives80PercentN4And20PercentN5AtDefaultRatio() = runTest {
        seedLevels("n5" to 20, "n4" to 20)
        userPrefs.setJlptLevel(JlptLevel.N4)
        userPrefs.setReviewRatio(0.20)
        val selector = KanjiSelector(dao, userPrefs, Random(7))

        val counts = mutableMapOf<String, Int>()
        val trials = 1000
        repeat(trials) {
            val jlpt = selector.pickNext()!!.kanji.jlpt
            counts[jlpt] = (counts[jlpt] ?: 0) + 1
        }

        val n4Ratio = (counts["n4"] ?: 0).toDouble() / trials
        val n5Ratio = (counts["n5"] ?: 0).toDouble() / trials
        assertTrue("Expected ~80% N4, got $n4Ratio", n4Ratio in 0.75..0.85)
        assertTrue("Expected ~20% N5, got $n5Ratio", n5Ratio in 0.15..0.25)
    }

    @Test
    fun reviewRatioAdjustsN4MixProportion() = runTest {
        seedLevels("n5" to 20, "n4" to 20)
        userPrefs.setJlptLevel(JlptLevel.N4)
        userPrefs.setReviewRatio(0.40)
        val selector = KanjiSelector(dao, userPrefs, Random(99))

        val counts = mutableMapOf<String, Int>()
        val trials = 1000
        repeat(trials) {
            val jlpt = selector.pickNext()!!.kanji.jlpt
            counts[jlpt] = (counts[jlpt] ?: 0) + 1
        }

        val n4Ratio = (counts["n4"] ?: 0).toDouble() / trials
        val n5Ratio = (counts["n5"] ?: 0).toDouble() / trials
        assertTrue("Expected ~60% N4, got $n4Ratio", n4Ratio in 0.54..0.66)
        assertTrue("Expected ~40% N5, got $n5Ratio", n5Ratio in 0.34..0.46)
    }

    @Test
    fun n3UserReceives80Current10Previous10RestLowerWhenAvailable() = runTest {
        seedLevels("n5" to 20, "n4" to 20, "n3" to 20)
        userPrefs.setJlptLevel(JlptLevel.N3)
        userPrefs.setReviewRatio(0.20)
        val selector = KanjiSelector(dao, userPrefs, Random(2026))

        val counts = mutableMapOf<String, Int>()
        val trials = 1500
        repeat(trials) {
            val jlpt = selector.pickNext()!!.kanji.jlpt
            counts[jlpt] = (counts[jlpt] ?: 0) + 1
        }

        val n3Ratio = (counts["n3"] ?: 0).toDouble() / trials
        val n4Ratio = (counts["n4"] ?: 0).toDouble() / trials
        val n5Ratio = (counts["n5"] ?: 0).toDouble() / trials
        assertTrue("Expected ~80% N3, got $n3Ratio", n3Ratio in 0.75..0.85)
        assertTrue("Expected ~10% N4, got $n4Ratio", n4Ratio in 0.07..0.13)
        assertTrue("Expected ~10% N5, got $n5Ratio", n5Ratio in 0.07..0.13)
    }

    @Test
    fun n3ThroughN1FallBackGracefullyWhenOnlyN5AndN4Exist() = runTest {
        seedLevels("n5" to 15, "n4" to 15)
        val selector = KanjiSelector(dao, userPrefs, Random(11))

        for (level in listOf(JlptLevel.N3, JlptLevel.N2, JlptLevel.N1)) {
            userPrefs.setJlptLevel(level)
            repeat(50) {
                val picked = selector.pickNext()
                assertNotNull(picked)
                assertTrue(picked!!.kanji.jlpt in setOf("n5", "n4"))
            }
        }
    }

    @Test
    fun recencyPenaltyBlocksImmediateRepeatAndPenalizesRecentItems() = runTest {
        val k1 = fakeKanji("k_001", "n5", rank = 10, commonness = "very_common")
        val k2 = fakeKanji("k_002", "n5", rank = 10, commonness = "very_common")
        val k3 = fakeKanji("k_003", "n5", rank = 10, commonness = "very_common")
        dao.replaceAll(listOf(k1, k2, k3), emptyList())

        userPrefs.setJlptLevel(JlptLevel.N5)
        userPrefs.pushRecentKanjiId("k_001") // index 0 when recent list = ["k_001"]

        val selector = KanjiSelector(dao, userPrefs, Random(5))
        repeat(100) {
            val picked = selector.pickNext()!!
            assertNotEquals("Most recent kanji (index 0) must not repeat immediately", "k_001", picked.kanji.id)
        }

        // Verify exact weight multipliers across recency tiers.
        val recentList = (0 until 12).map { "r_$it" }
        val base = fakeKanji("unseen", "n5", rank = 99, commonness = "common")
        val wUnseen = selector.weightFor(base, recentList)
        val wZero = selector.weightFor(base.copy(id = "r_0"), recentList)
        val wTier1 = selector.weightFor(base.copy(id = "r_3"), recentList)
        val wTier2 = selector.weightFor(base.copy(id = "r_7"), recentList)
        val wOld = selector.weightFor(base.copy(id = "r_11"), recentList)

        assertEquals(0.0, wZero, 0.0001)
        assertEquals(wUnseen * 0.15, wTier1, 0.0001)
        assertEquals(wUnseen * 0.40, wTier2, 0.0001)
        assertEquals(wUnseen, wOld, 0.0001)
    }

    @Test
    fun singleItemPoolDoesNotFailEvenWhenMarkedMostRecent() = runTest {
        val sole = fakeKanji("k_only", "n5")
        dao.replaceAll(listOf(sole), emptyList())
        userPrefs.setJlptLevel(JlptLevel.N5)
        userPrefs.pushRecentKanjiId("k_only")

        val selector = KanjiSelector(dao, userPrefs, Random(1))
        val picked = selector.pickNext()
        assertNotNull(picked)
        assertEquals("k_only", picked!!.kanji.id)
    }

    @Test
    fun frequencyAndCommonnessWeightsFavorHighFrequencyVeryCommonKanji() = runTest {
        val high = fakeKanji("high", "n5", rank = 1, commonness = "very_common")
        val low = fakeKanji("low", "n5", rank = 500, commonness = "uncommon")
        dao.replaceAll(listOf(high, low), emptyList())
        userPrefs.setJlptLevel(JlptLevel.N5)

        val selector = KanjiSelector(dao, userPrefs, Random(33))
        var highCount = 0
        repeat(200) {
            if (selector.pickNext()!!.kanji.id == "high") highCount++
        }
        assertTrue("Expected high-priority kanji to dominate selection, got $highCount/200", highCount > 175)
    }
}
