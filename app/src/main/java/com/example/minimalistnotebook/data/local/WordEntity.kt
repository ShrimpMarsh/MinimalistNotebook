package com.example.minimalistnotebook.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "words")
data class WordEntity(
    @PrimaryKey
    val id: String,
    val word: String,
    val englishMeaning: String,
    val chineseMeaning: String,
    val sentence: String,
    val note: String,
    val audioUrl: String,
    val level: Int,
    val nextReviewTime: Long,
    // SM-2 算法参数
    val easinessFactor: Double = 2.5,
    val repetition: Int = 0
)