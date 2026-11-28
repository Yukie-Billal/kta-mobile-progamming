package com.example.myapplication.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.myapplication.data.local.entities.WasteItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WasteDao {
    @Query("SELECT * FROM waste_catalog")
    fun getAllWasteItems(): Flow<List<WasteItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWasteItem(item: WasteItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWasteItems(items: List<WasteItemEntity>)

    @Update
    suspend fun updateWasteItem(item: WasteItemEntity)

    @Query("UPDATE waste_catalog SET pricePerKg = :newPrice WHERE id = :itemId")
    suspend fun updatePrice(itemId: String, newPrice: Double)

    @Query("DELETE FROM waste_catalog WHERE id = :id")
    suspend fun deleteWasteItem(id: String)
}
