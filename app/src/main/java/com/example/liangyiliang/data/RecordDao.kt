package com.example.liangyiliang.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface RecordDao {

    @Query("SELECT * FROM records ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<RecordEntity>>

    @Query("SELECT * FROM records ORDER BY createdAt DESC, id DESC")
    suspend fun loadAll(): List<RecordEntity>

    @Query("SELECT * FROM records WHERE type = :type ORDER BY createdAt DESC, id DESC")
    fun observeByType(type: String): Flow<List<RecordEntity>>

    @Query("SELECT * FROM records WHERE type = :type ORDER BY createdAt DESC, id DESC LIMIT 1")
    fun observeLatest(type: String): Flow<RecordEntity?>

    @Insert
    suspend fun insert(record: RecordEntity): Long

    @Insert
    suspend fun insertAll(records: List<RecordEntity>)

    @Query("UPDATE records SET note = :note WHERE id = :id")
    suspend fun updateNote(id: Long, note: String): Int

    @Query("UPDATE records SET favorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean): Int

    @Delete
    suspend fun deleteAll(rows: List<RecordEntity>): Int

    // 仅清理确认时显示的快照。等待确认期间有编辑或新增时中止。
    @Transaction
    suspend fun clearSnapshot(snapshot: List<RecordEntity>): Int {
        check(loadAll() == snapshot)
        return deleteAll(snapshot)
    }

    // 与现有数据逐条匹配，保留备份内合法的重复测量。主键冲突时由 Room 分配新键。
    @Transaction
    suspend fun mergeBackup(rows: List<RecordEntity>): Int {
        val existing = loadAll()
        val ids = existing.mapTo(hashSetOf()) { it.id }
        val counts = existing.groupingBy { it.copy(id = 0) }.eachCount().toMutableMap()
        val fresh = rows.filter { row ->
            val key = row.copy(id = 0)
            val left = counts[key] ?: 0
            if (left > 0) counts[key] = left - 1
            left == 0
        }
        val (collisions, free) = fresh.partition { it.id in ids }
        if (free.isNotEmpty()) insertAll(free)
        if (collisions.isNotEmpty()) insertAll(collisions.map { it.copy(id = 0) })
        return fresh.size
    }

    @Delete
    suspend fun delete(record: RecordEntity)

    @Query("DELETE FROM records WHERE id = :id")
    suspend fun deleteById(id: Long)
}
