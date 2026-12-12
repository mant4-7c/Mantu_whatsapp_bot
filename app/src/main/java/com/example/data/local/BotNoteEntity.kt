package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bot_notes")
data class BotNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val author: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis()
)
