package com.example.myapplication.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.myapplication.data.local.entities.RwUnitEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RwUnitDao {
    @Query("SELECT * FROM rw_units ORDER BY rwName ASC")
    fun getAllRwUnits(): Flow<List<RwUnitEntity>>

    @Query("SELECT * FROM rw_units WHERE id = :id")
    suspend fun getRwUnitById(id: String): RwUnitEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRwUnits(rwUnits: List<RwUnitEntity>)

    @Query("DELETE FROM rw_units")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(rwUnits: List<RwUnitEntity>) {
        clearAll()
        if (rwUnits.isNotEmpty()) {
            insertRwUnits(rwUnits)
        }
    }
}
