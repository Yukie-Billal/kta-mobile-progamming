package com.example.myapplication.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.myapplication.data.local.entities.RwUnitEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RwUnitDao {
    @Query("SELECT * FROM rw_units")
    fun getAllRwUnits(): Flow<List<RwUnitEntity>>

    @Query("SELECT * FROM rw_units WHERE id = :id")
    suspend fun getRwUnitById(id: String): RwUnitEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRwUnit(rwUnit: RwUnitEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRwUnits(rwUnits: List<RwUnitEntity>)

    @Update
    suspend fun updateRwUnit(rwUnit: RwUnitEntity)

    @Query("DELETE FROM rw_units WHERE id = :id")
    suspend fun deleteRwUnit(id: String)
}
