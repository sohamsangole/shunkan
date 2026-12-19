package com.shunkan.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shunkan.app.domain.JlptLevel
import com.shunkan.app.domain.LevelMixNormalizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.shunkanDataStore: DataStore<Preferences> by preferencesDataStore(name = "shunkan_prefs")

enum class SurfaceChoice(val prefValue: String, val label: String) {
    WALLPAPER("wallpaper", "Live Wallpaper"),
    WIDGET("widget", "Lockscreen Widget"),
    BOTH("both", "Both");

    companion object {
        fun fromString(value: String?): SurfaceChoice =
            entries.firstOrNull { it.prefValue.equals(value, ignoreCase = true) } ?: WALLPAPER
    }
}

enum class AppAccentColor(
    val prefValue: String,
    val label: String,
    val darkPrimaryHex: Long,
    val darkOnPrimaryHex: Long,
    val lightPrimaryHex: Long,
    val lightOnPrimaryHex: Long
) {
    SAGE("sage", "Matcha", 0xFF84B08C, 0xFF0E1B11, 0xFF356341, 0xFFFFFFFF),
    INDIGO("indigo", "Indigo", 0xFF869CE0, 0xFF0F1733, 0xFF384F96, 0xFFFFFFFF),
    VERMILION("vermilion", "Vermilion", 0xFFD97E6C, 0xFF2B0F0A, 0xFFA34232, 0xFFFFFFFF),
    AMBER("amber", "Amber", 0xFFD4AA63, 0xFF261A06, 0xFF8A601E, 0xFFFFFFFF),
    MONOCHROME("monochrome", "Mono", 0xFFE4E4E7, 0xFF121214, 0xFF222226, 0xFFFFFFFF);

    companion object {
        fun fromString(value: String?): AppAccentColor =
            entries.firstOrNull { it.prefValue.equals(value, ignoreCase = true) } ?: SAGE
    }
}

data class UserPreferencesState(
    val isSeeded: Boolean = false,
    val currentKanjiId: String? = null,
    val jlptLevel: JlptLevel = JlptLevel.N5,
    val levelWeights: Map<JlptLevel, Int> = mapOf(JlptLevel.N5 to 100),
    val reviewRatio: Double = UserPrefs.DEFAULT_REVIEW_RATIO,
    val surfaceChoice: SurfaceChoice = SurfaceChoice.WALLPAPER,
    val showOnHomeScreen: Boolean = false,
    val darkMode: Boolean = true,
    val primaryColor: AppAccentColor = AppAccentColor.SAGE,
    val practiceStreak: Int = 0,
    val readingStreak: Int = 0,
    val lastFetchTimestamp: Long = 0L,
    val recentKanjiIds: List<String> = emptyList(),
    val hasCompletedOnboarding: Boolean = false
)

class UserPrefs(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.applicationContext.shunkanDataStore)

    private object Keys {
        val IS_SEEDED = booleanPreferencesKey("is_seeded")
        val CURRENT_KANJI_ID = stringPreferencesKey("current_kanji_id")
        val JLPT_LEVEL = stringPreferencesKey("jlpt_level")
        val JLPT_LEVEL_WEIGHTS = stringPreferencesKey("jlpt_level_weights")
        val REVIEW_RATIO = doublePreferencesKey("review_ratio")
        val SURFACE_CHOICE = stringPreferencesKey("surface_choice")
        val SHOW_ON_HOME_SCREEN = booleanPreferencesKey("show_on_home_screen")
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val PRIMARY_COLOR = stringPreferencesKey("primary_color")
        val PRACTICE_STREAK = intPreferencesKey("practice_streak")
        val READING_STREAK = intPreferencesKey("reading_streak")
        val LAST_FETCH_TIMESTAMP = longPreferencesKey("last_fetch_timestamp")
        val PREPARED_FOR_NEXT_WAKE = booleanPreferencesKey("prepared_for_next_wake")
        val RECENT_KANJI_IDS = stringPreferencesKey("recent_kanji_ids")
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
    }

    val stateFlow: Flow<UserPreferencesState> = dataStore.data.map { prefs ->
        val legacyLevel = JlptLevel.fromString(prefs[Keys.JLPT_LEVEL] ?: JlptLevel.N5.dbValue)
        val weights = decodeLevelWeights(prefs[Keys.JLPT_LEVEL_WEIGHTS], fallback = legacyLevel)
        val primaryLevel = weights.maxByOrNull { it.value }?.key ?: legacyLevel

        UserPreferencesState(
            isSeeded = prefs[Keys.IS_SEEDED] ?: false,
            currentKanjiId = prefs[Keys.CURRENT_KANJI_ID],
            jlptLevel = primaryLevel,
            levelWeights = weights,
            reviewRatio = (prefs[Keys.REVIEW_RATIO] ?: DEFAULT_REVIEW_RATIO).coerceIn(0.10, 0.40),
            surfaceChoice = SurfaceChoice.fromString(prefs[Keys.SURFACE_CHOICE]),
            showOnHomeScreen = prefs[Keys.SHOW_ON_HOME_SCREEN] ?: false,
            darkMode = prefs[Keys.DARK_MODE] ?: true,
            primaryColor = AppAccentColor.fromString(prefs[Keys.PRIMARY_COLOR]),
            practiceStreak = (prefs[Keys.PRACTICE_STREAK] ?: 0).coerceAtLeast(0),
            readingStreak = (prefs[Keys.READING_STREAK] ?: 0).coerceAtLeast(0),
            lastFetchTimestamp = prefs[Keys.LAST_FETCH_TIMESTAMP] ?: 0L,
            recentKanjiIds = decodeRecentIds(prefs[Keys.RECENT_KANJI_IDS]),
            hasCompletedOnboarding = prefs[Keys.HAS_COMPLETED_ONBOARDING] ?: false
        )
    }

    suspend fun isSeeded(): Boolean =
        dataStore.data.map { it[Keys.IS_SEEDED] ?: false }.first()

    suspend fun setSeeded(seeded: Boolean) {
        dataStore.edit { it[Keys.IS_SEEDED] = seeded }
    }

    suspend fun currentKanjiId(): String? =
        dataStore.data.map { it[Keys.CURRENT_KANJI_ID] }.first()

    suspend fun setCurrentKanjiId(kanjiId: String) {
        dataStore.edit { it[Keys.CURRENT_KANJI_ID] = kanjiId }
    }

    suspend fun jlptLevel(): JlptLevel =
        levelWeights().maxByOrNull { it.value }?.key ?: JlptLevel.N5

    suspend fun setJlptLevel(level: JlptLevel) {
        setLevelWeights(mapOf(level to 100))
    }

    suspend fun levelWeights(): Map<JlptLevel, Int> =
        dataStore.data.map { prefs ->
            val legacy = JlptLevel.fromString(prefs[Keys.JLPT_LEVEL] ?: JlptLevel.N5.dbValue)
            decodeLevelWeights(prefs[Keys.JLPT_LEVEL_WEIGHTS], fallback = legacy)
        }.first()

    suspend fun setLevelWeights(weights: Map<JlptLevel, Int>) {
        val normalized = LevelMixNormalizer.normalize(weights)
        val primary = normalized.maxByOrNull { it.value }?.key ?: JlptLevel.N5
        val encoded = json.encodeToString(normalized.mapKeys { it.key.dbValue })
        dataStore.edit { prefs ->
            prefs[Keys.JLPT_LEVEL_WEIGHTS] = encoded
            prefs[Keys.JLPT_LEVEL] = primary.dbValue
        }
    }

    suspend fun reviewRatio(): Double =
        dataStore.data.map {
            (it[Keys.REVIEW_RATIO] ?: DEFAULT_REVIEW_RATIO).coerceIn(0.10, 0.40)
        }.first()

    suspend fun setReviewRatio(ratio: Double) {
        dataStore.edit { it[Keys.REVIEW_RATIO] = ratio.coerceIn(0.10, 0.40) }
    }

    suspend fun surfaceChoice(): SurfaceChoice =
        dataStore.data.map { SurfaceChoice.fromString(it[Keys.SURFACE_CHOICE]) }.first()

    suspend fun setSurfaceChoice(choice: SurfaceChoice) {
        dataStore.edit { it[Keys.SURFACE_CHOICE] = choice.prefValue }
    }

    suspend fun showOnHomeScreen(): Boolean =
        dataStore.data.map { it[Keys.SHOW_ON_HOME_SCREEN] ?: false }.first()

    suspend fun setShowOnHomeScreen(show: Boolean) {
        dataStore.edit { it[Keys.SHOW_ON_HOME_SCREEN] = show }
    }

    suspend fun darkMode(): Boolean =
        dataStore.data.map { it[Keys.DARK_MODE] ?: true }.first()

    suspend fun setDarkMode(enabled: Boolean) {
        dataStore.edit { it[Keys.DARK_MODE] = enabled }
    }

    suspend fun primaryColor(): AppAccentColor =
        dataStore.data.map { AppAccentColor.fromString(it[Keys.PRIMARY_COLOR]) }.first()

    suspend fun setPrimaryColor(color: AppAccentColor) {
        dataStore.edit { it[Keys.PRIMARY_COLOR] = color.prefValue }
    }

    suspend fun practiceStreak(): Int =
        dataStore.data.map { (it[Keys.PRACTICE_STREAK] ?: 0).coerceAtLeast(0) }.first()

    suspend fun setPracticeStreak(streak: Int) {
        dataStore.edit { it[Keys.PRACTICE_STREAK] = streak.coerceAtLeast(0) }
    }

    suspend fun readingStreak(): Int =
        dataStore.data.map { (it[Keys.READING_STREAK] ?: 0).coerceAtLeast(0) }.first()

    suspend fun setReadingStreak(streak: Int) {
        dataStore.edit { it[Keys.READING_STREAK] = streak.coerceAtLeast(0) }
    }

    suspend fun lastFetchTimestamp(): Long =
        dataStore.data.map { it[Keys.LAST_FETCH_TIMESTAMP] ?: 0L }.first()

    suspend fun setLastFetchTimestamp(timestampMs: Long) {
        dataStore.edit { it[Keys.LAST_FETCH_TIMESTAMP] = timestampMs }
    }

    suspend fun isPreparedForNextWake(): Boolean =
        dataStore.data.map { it[Keys.PREPARED_FOR_NEXT_WAKE] ?: false }.first()

    suspend fun setPreparedForNextWake(prepared: Boolean) {
        dataStore.edit { it[Keys.PREPARED_FOR_NEXT_WAKE] = prepared }
    }

    suspend fun recentKanjiIds(): List<String> =
        dataStore.data.map { decodeRecentIds(it[Keys.RECENT_KANJI_IDS]) }.first()

    suspend fun pushRecentKanjiId(kanjiId: String, maxHistory: Int = MAX_RECENT_HISTORY) {
        dataStore.edit { prefs ->
            val current = decodeRecentIds(prefs[Keys.RECENT_KANJI_IDS])
            val updated = (listOf(kanjiId) + current).take(maxHistory)
            prefs[Keys.RECENT_KANJI_IDS] = json.encodeToString(updated)
        }
    }

    suspend fun hasCompletedOnboarding(): Boolean =
        dataStore.data.map { it[Keys.HAS_COMPLETED_ONBOARDING] ?: false }.first()

    suspend fun setHasCompletedOnboarding(completed: Boolean) {
        dataStore.edit { it[Keys.HAS_COMPLETED_ONBOARDING] = completed }
    }

    private fun decodeLevelWeights(raw: String?, fallback: JlptLevel): Map<JlptLevel, Int> {
        if (raw.isNullOrBlank()) return mapOf(fallback to 100)
        val parsed = runCatching {
            val rawMap = json.decodeFromString<Map<String, Int>>(raw)
            rawMap.entries.associate { (k, v) -> JlptLevel.fromString(k) to v }
        }.getOrNull()
        return if (parsed.isNullOrEmpty()) mapOf(fallback to 100) else LevelMixNormalizer.normalize(parsed, fallback)
    }

    private fun decodeRecentIds(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }
            .getOrElse { raw.split(',').filter { s -> s.isNotBlank() } }
    }

    companion object {
        const val DEFAULT_REVIEW_RATIO = 0.20
        const val MAX_RECENT_HISTORY = 20
        private val json = Json { ignoreUnknownKeys = true }
    }
}
