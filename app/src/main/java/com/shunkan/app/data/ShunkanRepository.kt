package com.shunkan.app.data

import android.content.Context
import com.shunkan.app.ShunkanApplication
import com.shunkan.app.data.local.KanjiDao
import com.shunkan.app.data.local.KanjiDatabase
import com.shunkan.app.data.local.entities.KanjiEntity
import com.shunkan.app.data.local.entities.KanjiWithExamples
import com.shunkan.app.domain.JlptLevel
import com.shunkan.app.domain.KanjiSelector
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface RefreshResult {
    data class Updated(val kanji: KanjiWithExamples) : RefreshResult
    data object AlreadyPrepared : RefreshResult
    data object Debounced : RefreshResult
    data object EmptyPool : RefreshResult
}

class ShunkanRepository(
    private val dao: KanjiDao,
    val userPrefs: UserPrefs,
    private val seeder: KanjiSeeder,
    private val selector: KanjiSelector = KanjiSelector(dao, userPrefs),
    private val timeProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val refreshMutex = Mutex()

    val prefsFlow: Flow<UserPreferencesState> get() = userPrefs.stateFlow

    suspend fun ensureSeeded(): Boolean = seeder.seedIfNeeded()

    suspend fun getCurrentKanji(): KanjiWithExamples? {
        val currentId = userPrefs.currentKanjiId() ?: return null
        return dao.withExamples(currentId)
    }

    suspend fun ensureCurrentKanji(): KanjiWithExamples? {
        ensureSeeded()
        val existing = getCurrentKanji()
        if (existing != null) return existing
        return pickAndStoreCurrentKanji()
    }

    suspend fun pickAndStoreCurrentKanji(): KanjiWithExamples? {
        ensureSeeded()
        val picked = selector.pickNext() ?: return null
        userPrefs.setCurrentKanjiId(picked.kanji.id)
        userPrefs.pushRecentKanjiId(picked.kanji.id)
        return picked
    }

    suspend fun lastFetchTimestamp(): Long = userPrefs.lastFetchTimestamp()

    suspend fun setLastFetchTimestamp(timestampMs: Long) {
        userPrefs.setLastFetchTimestamp(timestampMs)
    }

    suspend fun allKanjiForLevel(level: JlptLevel): List<KanjiEntity> {
        ensureSeeded()
        val pool = dao.byJlpt(level)
        if (pool.isNotEmpty()) return pool
        val below = dao.byJlptIn(level.allBelow())
        return if (below.isNotEmpty()) below else dao.allKanji()
    }

    suspend fun allKanjiWithExamples(): List<KanjiWithExamples> {
        ensureSeeded()
        return dao.allWithExamples()
    }

    /**
     * Picks and stores the next kanji in the background (e.g. on SCREEN_OFF or when closing the app)
     * so waking/opening is instantaneous.
     */
    suspend fun prepareNextKanji(
        minIntervalMs: Long = BACKGROUND_PREPARE_COOLDOWN_MS,
        markPreparedForWake: Boolean = true
    ): RefreshResult = refreshMutex.withLock {
        val now = timeProvider()
        val last = userPrefs.lastFetchTimestamp()
        if (last > 0L && now >= last && (now - last) < minIntervalMs) {
            return@withLock RefreshResult.Debounced
        }

        val picked = pickAndStoreCurrentKanji() ?: return@withLock RefreshResult.EmptyPool
        userPrefs.setLastFetchTimestamp(now)
        userPrefs.setPreparedForNextWake(markPreparedForWake)
        RefreshResult.Updated(picked)
    }

    /**
     * Handles wake/unlock events: if a card was already prepared on SCREEN_OFF or app close,
     * consumes the prepared flag without replacing the card; otherwise refreshes if due.
     */
    suspend fun consumeWakeOrRefreshIfDue(
        minIntervalMs: Long = DEBOUNCE_INTERVAL_MS
    ): RefreshResult = refreshMutex.withLock {
        if (userPrefs.isPreparedForNextWake()) {
            userPrefs.setPreparedForNextWake(false)
            return@withLock RefreshResult.AlreadyPrepared
        }

        val now = timeProvider()
        val last = userPrefs.lastFetchTimestamp()
        if (last > 0L && now >= last && (now - last) < minIntervalMs) {
            return@withLock RefreshResult.Debounced
        }

        val picked = pickAndStoreCurrentKanji() ?: return@withLock RefreshResult.EmptyPool
        userPrefs.setLastFetchTimestamp(now)
        userPrefs.setPreparedForNextWake(false)
        RefreshResult.Updated(picked)
    }

    suspend fun refreshIfDue(
        minIntervalMs: Long = DEBOUNCE_INTERVAL_MS,
        force: Boolean = false
    ): RefreshResult = refreshMutex.withLock {
        val now = timeProvider()
        val last = userPrefs.lastFetchTimestamp()
        if (!force && last > 0L && now >= last && (now - last) < minIntervalMs) {
            return@withLock RefreshResult.Debounced
        }

        val picked = pickAndStoreCurrentKanji() ?: return@withLock RefreshResult.EmptyPool
        userPrefs.setLastFetchTimestamp(now)
        userPrefs.setPreparedForNextWake(false)
        RefreshResult.Updated(picked)
    }

    suspend fun totalKanjiCount(): Int = dao.count()

    suspend fun countForLevel(level: JlptLevel): Int = dao.byJlpt(level).size

    suspend fun availableLevelCounts(): Map<JlptLevel, Int> {
        ensureSeeded()
        val rows = dao.countsByJlpt()
        return JlptLevel.entries.associateWith { level ->
            rows.firstOrNull { it.jlpt.equals(level.dbValue, ignoreCase = true) }?.count ?: 0
        }
    }

    companion object {
        const val DEBOUNCE_INTERVAL_MS = 20_000L
        const val BACKGROUND_PREPARE_COOLDOWN_MS = 1_500L

        fun from(context: Context): ShunkanRepository {
            val app = context.applicationContext as? ShunkanApplication
            if (app != null) return app.repository

            val db = KanjiDatabase.getInstance(context)
            val prefs = UserPrefs(context)
            val seeder = KanjiSeeder(context, db.kanjiDao(), prefs)
            return ShunkanRepository(db.kanjiDao(), prefs, seeder)
        }
    }
}

fun KanjiEntity.displayReadings(): String {
    val source = if (kunyomi.isNotEmpty()) kunyomi else onyomi
    return source.take(3).joinToString("・")
}

fun KanjiEntity.displayMeanings(): String = meanings.joinToString(" / ")
