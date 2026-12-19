package com.shunkan.app.data

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.shunkan.app.data.local.KanjiDao
import com.shunkan.app.data.local.KanjiDatabase
import com.shunkan.app.domain.JlptLevel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class KanjiSeederAndDaoTest {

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
            produceFile = { tempFolder.newFile("shunkan_test.preferences_pb") }
        )
        userPrefs = UserPrefs(dataStore)
    }

    @After
    fun tearDown() {
        db.close()
        dataStoreScope.cancel()
    }

    @Test
    fun seedsBundledKanjiJsonIntoRoomAndSkipsSubsequentRuns() = runTest {
        val seeder = KanjiSeeder(context = context, dao = dao, userPrefs = userPrefs)

        assertFalse(userPrefs.isSeeded())
        assertEquals(0, dao.count())

        val firstRun = seeder.seedIfNeeded()
        assertTrue(firstRun)
        assertTrue(userPrefs.isSeeded())
        assertEquals(317, dao.count())

        val n5Kanji = dao.byJlpt(JlptLevel.N5)
        val n4Kanji = dao.byJlpt(JlptLevel.N4)
        assertEquals(145, n5Kanji.size)
        assertEquals(172, n4Kanji.size)
        assertEquals(317, dao.byJlptIn(listOf(JlptLevel.N5, JlptLevel.N4)).size)
        assertEquals(0, dao.byJlptIn(emptyList<JlptLevel>()).size)

        val countsByLevel = dao.countsByJlpt().associate { it.jlpt to it.count }
        assertEquals(145, countsByLevel["n5"])
        assertEquals(172, countsByLevel["n4"])

        val firstKanji = dao.withExamples("k_001")
        assertNotNull(firstKanji)
        assertEquals("一", firstKanji!!.kanji.character)
        assertEquals(listOf("one"), firstKanji.kanji.meanings)
        assertEquals(listOf("いち", "いっ"), firstKanji.kanji.onyomi)
        assertEquals(listOf("ひと"), firstKanji.kanji.kunyomi)
        assertEquals("n5", firstKanji.kanji.jlpt)
        assertEquals(5, firstKanji.examples.size)

        val sevenKanji = dao.withExamples("k_007")
        assertNotNull(sevenKanji)
        assertEquals("七", sevenKanji!!.kanji.character)
        assertEquals(listOf(null, true, true, false, null), sevenKanji.examples.map { it.isOnyomi })

        val exampleCountAfterFirst = dao.exampleCount()
        assertTrue(exampleCountAfterFirst > 0)

        // Second call must short-circuit via DataStore flag without modifying or duplicating rows.
        val secondRun = seeder.seedIfNeeded()
        assertFalse(secondRun)
        assertEquals(317, dao.count())
        assertEquals(exampleCountAfterFirst, dao.exampleCount())
    }

    @Test
    fun userPrefsPersistsAndTruncatesRecentKanjiHistoryTo20() = runTest {
        repeat(25) { index ->
            userPrefs.pushRecentKanjiId("k_${index.toString().padStart(3, '0')}")
        }

        val recent = userPrefs.recentKanjiIds()
        assertEquals(20, recent.size)
        assertEquals("k_024", recent.first())
        assertEquals("k_005", recent.last())

        userPrefs.setCurrentKanjiId("k_042")
        assertEquals("k_042", userPrefs.currentKanjiId())

        userPrefs.setReviewRatio(0.99)
        assertEquals(0.40, userPrefs.reviewRatio(), 0.0001)

        userPrefs.setPrimaryColor(AppAccentColor.INDIGO)
        assertEquals(AppAccentColor.INDIGO, userPrefs.primaryColor())

        userPrefs.setPracticeStreak(7)
        assertEquals(7, userPrefs.practiceStreak())
        userPrefs.setPracticeStreak(-3)
        assertEquals(0, userPrefs.practiceStreak())

        userPrefs.setLevelWeights(mapOf(JlptLevel.N4 to 70, JlptLevel.N5 to 30))
        assertEquals(mapOf(JlptLevel.N5 to 30, JlptLevel.N4 to 70), userPrefs.levelWeights())
        assertEquals(JlptLevel.N4, userPrefs.jlptLevel())
    }
}
