package com.shunkan.app.data

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.shunkan.app.data.local.KanjiDao
import com.shunkan.app.data.local.KanjiDatabase
import com.shunkan.app.data.local.entities.KanjiEntity
import com.shunkan.app.domain.JlptLevel
import com.shunkan.app.domain.KanjiSelector
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
class ShunkanRepositoryAndReceiverTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var db: KanjiDatabase
    private lateinit var dao: KanjiDao
    private lateinit var dataStoreScope: TestScope
    private lateinit var userPrefs: UserPrefs
    private lateinit var seeder: KanjiSeeder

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
            produceFile = { tempFolder.newFile("repo_test.preferences_pb") }
        )
        userPrefs = UserPrefs(dataStore)
        seeder = KanjiSeeder(context, dao, userPrefs)
    }

    @After
    fun tearDown() {
        db.close()
        dataStoreScope.cancel()
    }

    @Test
    fun rotationRespectsConfiguredIntervalAndLoopsStrictlyInsideActiveSet() = runTest {
        var now = 1_000_000L
        userPrefs.setRotationInterval(RotationInterval.EVERY_30_MIN)
        val repository = ShunkanRepository(
            dao = dao,
            userPrefs = userPrefs,
            seeder = seeder,
            selector = KanjiSelector(dao, userPrefs, Random(42)),
            timeProvider = { now }
        )

        val initial = repository.ensureActiveSetState()!!
        val initialSetId = initial.set.id
        val pairCount = initial.set.pairs.size
        assertEquals(6, pairCount)

        // First call records timestamp and stays at index 0
        val first = repository.refreshIfDue()
        assertTrue(first is RefreshResult.Updated)
        assertEquals(0, userPrefs.activePairIndex())
        assertEquals(initialSetId, userPrefs.activeSetId())

        // 29m59s later -> still debounced (does NOT rotate)
        now += RotationInterval.EVERY_30_MIN.durationMs - 1_000L
        assertEquals(RefreshResult.Debounced, repository.prepareNextKanji())
        assertEquals(0, userPrefs.activePairIndex())

        // Exactly 30m later -> advances to pair 1 inside the SAME set
        now += 1_000L
        val second = repository.prepareNextKanji()
        assertTrue(second is RefreshResult.Updated)
        assertEquals(1, userPrefs.activePairIndex())
        assertEquals(initialSetId, userPrefs.activeSetId())

        // Advance through all remaining pairs -> loops back to pair 0 inside SAME set
        repeat(pairCount - 1) {
            now += RotationInterval.EVERY_30_MIN.durationMs
            val next = repository.consumeWakeOrRefreshIfDue()
            // First wake consumes prepared flag; trigger refreshIfDue to step explicitly.
            if (next is RefreshResult.AlreadyPrepared) {
                repository.refreshIfDue(force = true)
            }
        }
        assertEquals(initialSetId, userPrefs.activeSetId())
        assertEquals(0, userPrefs.activePairIndex())
    }

    @Test
    fun selectSetSwitchesActiveSetImmediatelyAndResetsPairIndexToZero() = runTest {
        var now = 2_000_000L
        val repository = ShunkanRepository(
            dao = dao,
            userPrefs = userPrefs,
            seeder = seeder,
            selector = KanjiSelector(dao, userPrefs, Random(7)),
            timeProvider = { now }
        )

        val sets = repository.setsForLevel(JlptLevel.N5)
        assertTrue(sets.size >= 2)

        val first = repository.selectSet(sets[0].id)!!
        assertEquals(sets[0].id, first.set.id)
        assertEquals(0, first.pairIndex)

        // Advance within set 1
        now += RotationInterval.EVERY_1_HOUR.durationMs
        repository.refreshIfDue()
        assertEquals(1, userPrefs.activePairIndex())

        // Manually switch to set 2 -> resets index to 0 and changes set ID
        val second = repository.selectSet(sets[1].id)!!
        assertEquals(sets[1].id, second.set.id)
        assertNotEquals(first.set.id, second.set.id)
        assertEquals(0, userPrefs.activePairIndex())
    }

    @Test
    fun displayReadingsUsesUpToThreeKunyomiAndFallsBackToOnyomiWhenEmpty() {
        val withKunyomi = KanjiEntity(
            id = "k_test_1",
            character = "生",
            meanings = listOf("life", "birth"),
            onyomi = listOf("せい", "しょう"),
            kunyomi = listOf("い", "う", "なま", "は"),
            jlpt = "n5",
            frequencyRank = 10,
            commonness = "very_common",
            strokeCount = 5,
            grade = null,
            tags = emptyList()
        )
        assertEquals("い・う・なま", withKunyomi.displayReadings())
        assertEquals("life / birth", withKunyomi.displayMeanings())

        val noKunyomi = withKunyomi.copy(
            id = "k_test_2",
            character = "気",
            onyomi = listOf("き", "け"),
            kunyomi = emptyList()
        )
        assertEquals("き・け", noKunyomi.displayReadings())
    }
}
