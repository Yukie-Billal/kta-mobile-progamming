package com.example.myapplication.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.myapplication.data.local.entities.MutationEntity
import com.example.myapplication.data.model.MutationStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface MutationDao {
    @Query("SELECT * FROM mutations ORDER BY timestamp DESC")
    fun getAllMutations(): Flow<List<MutationEntity>>

    @Query("SELECT * FROM mutations WHERE userId = :userId ORDER BY timestamp DESC")
    fun getMutationsByUser(userId: String): Flow<List<MutationEntity>>

    @Query("SELECT * FROM mutations WHERE status = :status ORDER BY timestamp DESC")
    fun getMutationsByStatus(status: MutationStatus): Flow<List<MutationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMutation(mutation: MutationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMutations(mutations: List<MutationEntity>)

    @Update
    suspend fun updateMutation(mutation: MutationEntity)

    @Query("UPDATE mutations SET status = :status WHERE id = :id")
    suspend fun updateMutationStatus(id: String, status: MutationStatus)
}
