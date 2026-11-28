package com.example.myapplication.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.myapplication.data.local.entities.InventoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface InventoryDao {
    @Query("SELECT * FROM inventory")
    fun getAllInventoryItems(): Flow<List<InventoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInventoryItem(item: InventoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInventoryItems(items: List<InventoryEntity>)

    @Update
    suspend fun updateInventoryItem(item: InventoryEntity)

    @Query("UPDATE inventory SET currentStockKg = currentStockKg + :addedKg, lastUpdated = :timestamp WHERE categoryName = :categoryName")
    suspend fun addStockByCategory(categoryName: String, addedKg: Double, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE inventory SET currentStockKg = :stockKg, maxCapacityKg = :maxCapacityKg, lastUpdated = :timestamp WHERE id = :id")
    suspend fun updateStockAndCapacity(id: String, stockKg: Double, maxCapacityKg: Double, timestamp: Long = System.currentTimeMillis())
}
