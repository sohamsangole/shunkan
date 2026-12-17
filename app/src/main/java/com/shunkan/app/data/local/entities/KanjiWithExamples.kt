package com.shunkan.app.data.local.entities

import androidx.room.Embedded
import androidx.room.Relation

data class KanjiWithExamples(
    @Embedded val kanji: KanjiEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "kanjiId"
    )
    val examples: List<ExampleEntity>
)
