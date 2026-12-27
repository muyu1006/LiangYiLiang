package com.example.liangyiliang.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 测量记录：单表设计，用 type 字段区分来源模块，避免每模块单表。
 */
@Entity(tableName = "records")
data class RecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val type: String,
    val value: Double,
    val unit: String,
    val extra: String = "",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0") val favorite: Boolean = false
)
