package com.example.myapplication.data.repository

import com.example.myapplication.data.local.dao.InventoryDao
import com.example.myapplication.data.local.entities.toDomainModel
import com.example.myapplication.data.local.entities.toEntity
import com.example.myapplication.data.model.InventoryItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class InventoryRepository(private val inventoryDao: InventoryDao) {

    fun getAllInventoryItems(): Flow<List<InventoryItem>> =
        inventoryDao.getAllInventoryItems().map { entities -> entities.map { it.toDomainModel() } }

    suspend fun insertInventoryItem(item: InventoryItem) {
        inventoryDao.insertInventoryItem(item.toEntity())
    }

    suspend fun addStockByCategory(categoryName: String, addedKg: Double) {
        inventoryDao.addStockByCategory(categoryName, addedKg)
    }

    suspend fun updateStockAndCapacity(id: String, stockKg: Double, maxCapacityKg: Double) {
        inventoryDao.updateStockAndCapacity(id, stockKg, maxCapacityKg)
    }
}
