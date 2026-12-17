package com.shunkan.app.data.local.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "examples",
    foreignKeys = [
        ForeignKey(
            entity = KanjiEntity::class,
            parentColumns = ["id"],
            childColumns = ["kanjiId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("kanjiId")]
)
data class ExampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kanjiId: String,
    val word: String,
    val reading: String,
    val meaning: String,
    val isOnyomi: Boolean?
)
