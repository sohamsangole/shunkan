package com.shunkan.app.data

import android.content.Context
import com.shunkan.app.data.local.KanjiDao
import com.shunkan.app.data.local.entities.ExampleEntity
import com.shunkan.app.data.local.entities.KanjiEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream

@Serializable
data class KanjiJsonDto(
    val id: String,
    val character: String,
    val meanings: List<String>,
    val onyomi: List<String> = emptyList(),
    val kunyomi: List<String> = emptyList(),
    val examples: List<ExampleJsonDto> = emptyList(),
    val metadata: MetadataJsonDto
)

@Serializable
data class ExampleJsonDto(
    val word: String,
    val reading: String,
    val meaning: String,
    val isOnyomi: Boolean? = null
)

@Serializable
data class MetadataJsonDto(
    val jlpt: String,
    val frequencyRank: Int? = null,
    val commonness: String,
    val strokeCount: Int,
    val grade: Int? = null,
    val tags: List<String> = emptyList()
)

class KanjiSeeder(
    private val dao: KanjiDao,
    private val userPrefs: UserPrefs,
    private val openAssetStream: () -> InputStream
) {
    constructor(
        context: Context,
        dao: KanjiDao,
        userPrefs: UserPrefs
    ) : this(
        dao = dao,
        userPrefs = userPrefs,
        openAssetStream = { context.applicationContext.assets.open(ASSET_FILE_NAME) }
    )

    private val seedMutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Seeds Room from `kanji.json` if not yet seeded.
     *
     * @return true if seeding ran and populated the database, false if skipped because already seeded.
     */
    suspend fun seedIfNeeded(): Boolean {
        if (userPrefs.isSeeded()) return false

        return seedMutex.withLock {
            if (userPrefs.isSeeded()) return@withLock false

            val rawJson = openAssetStream().bufferedReader(Charsets.UTF_8).use { it.readText() }
            val dtos = json.decodeFromString<List<KanjiJsonDto>>(rawJson)

            val kanjiEntities = ArrayList<KanjiEntity>(dtos.size)
            val exampleEntities = ArrayList<ExampleEntity>()

            for (dto in dtos) {
                kanjiEntities.add(
                    KanjiEntity(
                        id = dto.id,
                        character = dto.character,
                        meanings = dto.meanings,
                        onyomi = dto.onyomi,
                        kunyomi = dto.kunyomi,
                        jlpt = dto.metadata.jlpt.trim().lowercase(),
                        frequencyRank = dto.metadata.frequencyRank,
                        commonness = dto.metadata.commonness,
                        strokeCount = dto.metadata.strokeCount,
                        grade = dto.metadata.grade,
                        tags = dto.metadata.tags
                    )
                )
                for (ex in dto.examples) {
                    exampleEntities.add(
                        ExampleEntity(
                            kanjiId = dto.id,
                            word = ex.word,
                            reading = ex.reading,
                            meaning = ex.meaning,
                            isOnyomi = ex.isOnyomi
                        )
                    )
                }
            }

            dao.replaceAll(kanjiEntities, exampleEntities)
            userPrefs.setSeeded(true)
            true
        }
    }

    companion object {
        const val ASSET_FILE_NAME = "kanji.json"
    }
}
