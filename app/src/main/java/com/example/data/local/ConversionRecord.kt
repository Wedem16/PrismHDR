package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "conversion_records")
data class ConversionRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val sourceUri: String,
    val outputUri: String,
    val profileId: String,
    val profileTitle: String,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val outputSizeBytes: Long,
    val colorSpaceLabel: String,
    val transferLabel: String,
    val bitDepthLabel: String,
    val targetNits: Int,
    val usedTrueHdrEncoding: Boolean,
    val encoderSummary: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)
