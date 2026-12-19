package com.shunkan.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.shunkan.app.data.local.entities.ExampleEntity
import com.shunkan.app.data.local.entities.KanjiEntity
import com.shunkan.app.data.local.entities.KanjiWithExamples
import com.shunkan.app.domain.JlptLevel

data class JlptCountRow(
    val jlpt: String,
    val count: Int
)

@Dao
interface KanjiDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertKanji(kanji: List<KanjiEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExamples(examples: List<ExampleEntity>)

    @Query("DELETE FROM kanji")
    suspend fun deleteAllKanji()

    @Transaction
    suspend fun replaceAll(kanji: List<KanjiEntity>, examples: List<ExampleEntity>) {
        // Clearing kanji cascades to examples so re-seeding never creates duplicate auto-generated rows.
        deleteAllKanji()
        insertKanji(kanji)
        insertExamples(examples)
    }

    @Query("SELECT * FROM kanji WHERE jlpt = :jlpt")
    suspend fun byJlpt(jlpt: String): List<KanjiEntity>

    suspend fun byJlpt(level: JlptLevel): List<KanjiEntity> = byJlpt(level.dbValue)

    @Query("SELECT * FROM kanji WHERE jlpt IN (:jlpts)")
    suspend fun byJlptIn(jlpts: List<String>): List<KanjiEntity>

    suspend fun byJlptIn(levels: Collection<JlptLevel>): List<KanjiEntity> =
        if (levels.isEmpty()) emptyList() else byJlptIn(levels.map { it.dbValue })

    @Query("SELECT * FROM kanji")
    suspend fun allKanji(): List<KanjiEntity>

    @Query("SELECT * FROM kanji WHERE id = :id LIMIT 1")
    suspend fun byId(id: String): KanjiEntity?

    @Transaction
    @Query("SELECT * FROM kanji WHERE id = :id LIMIT 1")
    suspend fun withExamples(id: String): KanjiWithExamples?

    @Transaction
    @Query("SELECT * FROM kanji")
    suspend fun allWithExamples(): List<KanjiWithExamples>

    @Query("SELECT COUNT(*) FROM kanji")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM examples")
    suspend fun exampleCount(): Int

    @Query("SELECT jlpt, COUNT(*) AS count FROM kanji GROUP BY jlpt")
    suspend fun countsByJlpt(): List<JlptCountRow>
}
