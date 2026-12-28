package com.example.liangyiliang.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * 记录类型：单表 + 类型字段，各测量模块共用一张表。
 */
enum class RecordType(val key: String, val label: String, val unit: String) {
    DECIBEL("DECIBEL", "分贝", "dB"),
    TILT("TILT", "倾角", "°"),
    AZIMUTH("AZIMUTH", "方位", "°"),
    LUX("LUX", "照度", "lx"),
    ALTITUDE("ALTITUDE", "估算海拔", "m"),
    ENV("ENV", "环境报告", "分"),
    MONITOR("MONITOR", "多仪表监测", "项"),
    UNKNOWN("UNKNOWN", "未知类型", "");

    companion object {
        fun of(key: String?): RecordType = entries.firstOrNull { it.key == key } ?: UNKNOWN
    }
}

class RecordRepository(private val dao: RecordDao) {

    val all: Flow<List<RecordEntity>> = dao.observeAll()

    val latestEnvironment = dao.observeLatest(RecordType.ENV.key)

    fun byType(type: RecordType): Flow<List<RecordEntity>> =
        if (type == RecordType.UNKNOWN) all.map { rows -> rows.filter { RecordType.of(it.type) == type } }
        else dao.observeByType(type.key)

    suspend fun insert(record: RecordEntity): Long = dao.insert(record)

    suspend fun updateNote(id: Long, note: String) = check(dao.updateNote(id, note) == 1)

    suspend fun setFavorite(id: Long, favorite: Boolean) = check(dao.setFavorite(id, favorite) == 1)

    suspend fun deleteRows(rows: List<RecordEntity>) = dao.deleteAll(rows)

    suspend fun clearSnapshot(rows: List<RecordEntity>) = dao.clearSnapshot(rows)

    suspend fun mergeBackup(rows: List<RecordEntity>) = dao.mergeBackup(rows)

    suspend fun restore(records: List<RecordEntity>) = dao.insertAll(records)

    suspend fun delete(record: RecordEntity) = dao.delete(record)

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun loadAll(): List<RecordEntity> = dao.loadAll()
}
