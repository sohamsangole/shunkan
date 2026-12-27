package com.shunkan.app.data

import android.content.Context
import com.shunkan.app.ShunkanApplication
import com.shunkan.app.data.local.KanjiDao
import com.shunkan.app.data.local.KanjiDatabase
import com.shunkan.app.data.local.entities.KanjiEntity
import com.shunkan.app.data.local.entities.KanjiWithExamples
import com.shunkan.app.domain.JlptLevel
import com.shunkan.app.domain.KanjiPair
import com.shunkan.app.domain.KanjiSelector
import com.shunkan.app.domain.KanjiSet
import com.shunkan.app.domain.KanjiSetBuilder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface RefreshResult {
    data class Updated(val kanji: KanjiWithExamples) : RefreshResult
    data object AlreadyPrepared : RefreshResult
    data object Debounced : RefreshResult
    data object EmptyPool : RefreshResult
}

data class ActiveSetState(
    val set: KanjiSet,
    val pairIndex: Int,
    val pair: KanjiPair
)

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

    suspend fun selectedLevels(): List<JlptLevel> {
        val weights = userPrefs.levelWeights()
        val active = weights.filterValues { it > 0 }.keys
        return (if (active.isNotEmpty()) active else weights.keys)
            .sortedBy { it.ordinal }
    }

    suspend fun setsForLevel(level: JlptLevel): List<KanjiSet> {
        ensureSeeded()
        val pool = dao.byJlpt(level)
        return KanjiSetBuilder.buildSetsForLevel(level, pool)
    }

    suspend fun setsForSelectedLevels(levels: List<JlptLevel>? = null): Map<JlptLevel, List<KanjiSet>> {
        ensureSeeded()
        val targetLevels = (levels ?: selectedLevels()).sortedBy { it.ordinal }
        val result = LinkedHashMap<JlptLevel, List<KanjiSet>>()
        for (level in targetLevels) {
            val sets = KanjiSetBuilder.buildSetsForLevel(level, dao.byJlpt(level))
            if (sets.isNotEmpty()) {
                result[level] = sets
            }
        }
        return result
    }

    suspend fun ensureActiveSetState(levels: List<JlptLevel>? = null): ActiveSetState? {
        val grouped = setsForSelectedLevels(levels)
        val allSets = grouped.values.flatten()
        if (allSets.isEmpty()) return null

        val savedSetId = userPrefs.activeSetId()
        val activeSet = allSets.firstOrNull { it.id == savedSetId } ?: allSets.first()
        val savedIndex = userPrefs.activePairIndex()
        val pairIndex = if (activeSet.id == savedSetId && activeSet.pairs.isNotEmpty()) {
            savedIndex.coerceIn(0, activeSet.pairs.lastIndex)
        } else {
            0
        }
        val pair = activeSet.pairs[pairIndex]

        if (savedSetId != activeSet.id || savedIndex != pairIndex || userPrefs.currentKanjiId() != pair.difficult.id) {
            userPrefs.setActiveSetAndPair(activeSet.id, pairIndex, pair.difficult.id)
        }

        return ActiveSetState(set = activeSet, pairIndex = pairIndex, pair = pair)
    }

    suspend fun selectSet(setId: String): ActiveSetState? = refreshMutex.withLock {
        val grouped = setsForSelectedLevels()
        val targetSet = grouped.values.flatten().firstOrNull { it.id == setId } ?: return@withLock null
        val firstPair = targetSet.pairs.firstOrNull() ?: return@withLock null
        val now = timeProvider()
        userPrefs.setActiveSetAndPair(targetSet.id, 0, firstPair.difficult.id)
        userPrefs.setLastFetchTimestamp(now)
        userPrefs.setPreparedForNextWake(false)
        ActiveSetState(set = targetSet, pairIndex = 0, pair = firstPair)
    }

    suspend fun getCurrentKanji(): KanjiWithExamples? {
        val currentId = userPrefs.currentKanjiId() ?: return null
        return dao.withExamples(currentId)
    }

    suspend fun ensureCurrentKanji(): KanjiWithExamples? {
        ensureSeeded()
        val state = ensureActiveSetState() ?: return null
        return dao.withExamples(state.pair.difficult.id)
    }

    suspend fun pickAndStoreCurrentKanji(): KanjiWithExamples? {
        ensureSeeded()
        val state = ensureActiveSetState()
        if (state != null && state.set.pairs.isNotEmpty()) {
            val nextIndex = (state.pairIndex + 1) % state.set.pairs.size
            val nextPair = state.set.pairs[nextIndex]
            userPrefs.setActiveSetAndPair(state.set.id, nextIndex, nextPair.difficult.id)
            return dao.withExamples(nextPair.difficult.id)
        }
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
     * Advances to the next (Difficult, Easy) pair inside the active set if the configured
     * time-based rotation interval has elapsed.
     */
    suspend fun prepareNextKanji(
        minIntervalMs: Long? = null,
        markPreparedForWake: Boolean = true
    ): RefreshResult = refreshMutex.withLock {
        val intervalMs = minIntervalMs ?: userPrefs.rotationInterval().durationMs
        val now = timeProvider()
        val last = userPrefs.lastFetchTimestamp()
        if (last > 0L && now >= last && (now - last) < intervalMs) {
            return@withLock RefreshResult.Debounced
        }

        val state = ensureActiveSetState() ?: return@withLock RefreshResult.EmptyPool
        val nextIndex = if (last == 0L) state.pairIndex else (state.pairIndex + 1) % state.set.pairs.size
        val nextPair = state.set.pairs[nextIndex]
        userPrefs.setActiveSetAndPair(state.set.id, nextIndex, nextPair.difficult.id)
        userPrefs.setLastFetchTimestamp(now)
        userPrefs.setPreparedForNextWake(markPreparedForWake)
        val withExamples = dao.withExamples(nextPair.difficult.id)
            ?: return@withLock RefreshResult.EmptyPool
        RefreshResult.Updated(withExamples)
    }

    /**
     * Handles wake/unlock events: if a pair was already prepared, consumes the flag;
     * otherwise advances only if the configured rotation interval has elapsed.
     */
    suspend fun consumeWakeOrRefreshIfDue(
        minIntervalMs: Long? = null
    ): RefreshResult = refreshMutex.withLock {
        if (userPrefs.isPreparedForNextWake()) {
            userPrefs.setPreparedForNextWake(false)
            return@withLock RefreshResult.AlreadyPrepared
        }

        val intervalMs = minIntervalMs ?: userPrefs.rotationInterval().durationMs
        val now = timeProvider()
        val last = userPrefs.lastFetchTimestamp()
        if (last > 0L && now >= last && (now - last) < intervalMs) {
            return@withLock RefreshResult.Debounced
        }

        val state = ensureActiveSetState() ?: return@withLock RefreshResult.EmptyPool
        val nextIndex = if (last == 0L) state.pairIndex else (state.pairIndex + 1) % state.set.pairs.size
        val nextPair = state.set.pairs[nextIndex]
        userPrefs.setActiveSetAndPair(state.set.id, nextIndex, nextPair.difficult.id)
        userPrefs.setLastFetchTimestamp(now)
        userPrefs.setPreparedForNextWake(false)
        val withExamples = dao.withExamples(nextPair.difficult.id)
            ?: return@withLock RefreshResult.EmptyPool
        RefreshResult.Updated(withExamples)
    }

    suspend fun refreshIfDue(
        minIntervalMs: Long? = null,
        force: Boolean = false
    ): RefreshResult = refreshMutex.withLock {
        val intervalMs = minIntervalMs ?: userPrefs.rotationInterval().durationMs
        val now = timeProvider()
        val last = userPrefs.lastFetchTimestamp()
        if (!force && last > 0L && now >= last && (now - last) < intervalMs) {
            return@withLock RefreshResult.Debounced
        }

        val state = ensureActiveSetState() ?: return@withLock RefreshResult.EmptyPool
        val nextIndex = if (last == 0L) state.pairIndex else (state.pairIndex + 1) % state.set.pairs.size
        val nextPair = state.set.pairs[nextIndex]
        userPrefs.setActiveSetAndPair(state.set.id, nextIndex, nextPair.difficult.id)
        userPrefs.setLastFetchTimestamp(now)
        userPrefs.setPreparedForNextWake(false)
        val withExamples = dao.withExamples(nextPair.difficult.id)
            ?: return@withLock RefreshResult.EmptyPool
        RefreshResult.Updated(withExamples)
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
