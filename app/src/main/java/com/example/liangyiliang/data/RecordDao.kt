package com.example.liangyiliang.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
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

    @Delete
    suspend fun delete(record: RecordEntity)

    @Query("DELETE FROM records WHERE id = :id")
    suspend fun deleteById(id: Long)
}
