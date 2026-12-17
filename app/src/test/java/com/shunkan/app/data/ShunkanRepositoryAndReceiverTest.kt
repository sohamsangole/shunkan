package com.shunkan.app.data

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.shunkan.app.data.local.KanjiDao
import com.shunkan.app.data.local.KanjiDatabase
import com.shunkan.app.data.local.entities.KanjiEntity
import com.shunkan.app.domain.KanjiSelector
import com.shunkan.app.receiver.UnlockRefreshReceiver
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
    fun refreshIfDueUpdatesCurrentKanjiAndRespects20SecondDebounce() = runTest {
        var now = 100_000L
        val repository = ShunkanRepository(
            dao = dao,
            userPrefs = userPrefs,
            seeder = seeder,
            selector = KanjiSelector(dao, userPrefs, Random(42)),
            timeProvider = { now }
        )

        assertNull(repository.getCurrentKanji())

        val first = repository.refreshIfDue()
        assertTrue(first is RefreshResult.Updated)
        val firstId = (first as RefreshResult.Updated).kanji.kanji.id
        assertEquals(firstId, userPrefs.currentKanjiId())
        assertEquals(100_000L, repository.lastFetchTimestamp())
        assertEquals(firstId, repository.getCurrentKanji()!!.kanji.id)

        // 19.999 seconds later -> debounced
        now += 19_999L
        val debounced = repository.refreshIfDue()
        assertEquals(RefreshResult.Debounced, debounced)
        assertEquals(firstId, userPrefs.currentKanjiId())
        assertEquals(100_000L, repository.lastFetchTimestamp())

        // 20.000 seconds later -> updates to a new kanji
        now += 1L
        val second = repository.refreshIfDue()
        assertTrue(second is RefreshResult.Updated)
        val secondId = (second as RefreshResult.Updated).kanji.kanji.id
        assertNotEquals(firstId, secondId)
        assertEquals(secondId, userPrefs.currentKanjiId())
        assertEquals(120_000L, repository.lastFetchTimestamp())
        assertEquals(listOf(secondId, firstId), userPrefs.recentKanjiIds())
    }

    @Test
    fun unlockReceiverHandlesScreenOnAndUserPresentAndIgnoresOtherActions() = runTest {
        var now = 500_000L
        val repository = ShunkanRepository(
            dao = dao,
            userPrefs = userPrefs,
            seeder = seeder,
            selector = KanjiSelector(dao, userPrefs, Random(9)),
            timeProvider = { now }
        )

        var updateCallbacks = 0

        val ignored = UnlockRefreshReceiver.handleRefresh(
            action = Intent.ACTION_BATTERY_LOW,
            repository = repository,
            onUpdated = { updateCallbacks++ }
        )
        assertNull(ignored)
        assertEquals(0, updateCallbacks)

        // SCREEN_ON prepares/picks on cold wake when not preceded by SCREEN_OFF
        val screenOnResult = UnlockRefreshReceiver.handleRefresh(
            action = Intent.ACTION_SCREEN_ON,
            repository = repository,
            onUpdated = { updateCallbacks++ }
        )
        assertTrue(screenOnResult is RefreshResult.Updated)
        assertEquals(1, updateCallbacks)
        val id1 = userPrefs.currentKanjiId()
        assertNotNull(id1)

        // USER_PRESENT immediately after SCREEN_ON is debounced and does not fire callback.
        now += 5_000L
        val userPresentDebounced = UnlockRefreshReceiver.handleRefresh(
            action = Intent.ACTION_USER_PRESENT,
            repository = repository,
            onUpdated = { updateCallbacks++ }
        )
        assertEquals(RefreshResult.Debounced, userPresentDebounced)
        assertEquals(1, updateCallbacks)
        assertEquals(id1, userPrefs.currentKanjiId())

        // SCREEN_OFF prepares the next kanji in the background even within 20s (after 1.5s cooldown)
        now += 2_000L
        val screenOffPrepared = UnlockRefreshReceiver.handleRefresh(
            action = Intent.ACTION_SCREEN_OFF,
            repository = repository,
            onUpdated = { updateCallbacks++ }
        )
        assertTrue(screenOffPrepared is RefreshResult.Updated)
        assertEquals(2, updateCallbacks)
        val id2 = userPrefs.currentKanjiId()
        assertNotEquals(id1, id2)

        // Subsequent SCREEN_ON consumes the prepared kanji immediately without overwriting it
        now += 1_000L
        val screenOnConsumed = UnlockRefreshReceiver.handleRefresh(
            action = Intent.ACTION_SCREEN_ON,
            repository = repository,
            onUpdated = { updateCallbacks++ }
        )
        assertEquals(RefreshResult.AlreadyPrepared, screenOnConsumed)
        assertEquals(2, updateCallbacks)
        assertEquals(id2, userPrefs.currentKanjiId())

        // After 20s without SCREEN_OFF, USER_PRESENT refreshes and triggers callback.
        now += 20_000L
        val userPresentUpdated = UnlockRefreshReceiver.handleRefresh(
            action = Intent.ACTION_USER_PRESENT,
            repository = repository,
            onUpdated = { updateCallbacks++ }
        )
        assertTrue(userPresentUpdated is RefreshResult.Updated)
        assertEquals(3, updateCallbacks)
        assertNotEquals(id2, userPrefs.currentKanjiId())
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
