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
    val easinessFactor: Double = 2.5,
    val repetition: Int = 0,
    // 上次答错的题型（T1/T2/T3/T4），用于降级后次日复习的题型限制。null 表示正常状态
    val lapsedType: String? = null,
    // 上次回答的时间戳（毫秒），用于未来逾期处理。null 表示从未回答过
    val lastReviewTime: Long? = null
)