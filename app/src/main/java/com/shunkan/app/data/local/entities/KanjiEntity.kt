package com.shunkan.app.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "kanji")
data class KanjiEntity(
    @PrimaryKey val id: String,
    val character: String,
    val meanings: List<String>,
    val onyomi: List<String>,
    val kunyomi: List<String>,
    val jlpt: String,
    val frequencyRank: Int?,
    val commonness: String,
    val strokeCount: Int,
    val grade: Int?,
    val tags: List<String>
)
