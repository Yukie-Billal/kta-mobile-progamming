package com.example.myapplication.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.myapplication.data.local.entities.WasteItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WasteDao {
    @Query("SELECT * FROM waste_catalog ORDER BY name ASC")
    fun getAllWasteItems(): Flow<List<WasteItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWasteItems(items: List<WasteItemEntity>)

    @Query("DELETE FROM waste_catalog")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(items: List<WasteItemEntity>) {
        clearAll()
        if (items.isNotEmpty()) {
            insertWasteItems(items)
        }
    }
}
