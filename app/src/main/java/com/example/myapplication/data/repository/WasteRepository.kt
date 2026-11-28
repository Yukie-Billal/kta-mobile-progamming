package com.example.myapplication.data.repository

import com.example.myapplication.data.local.DatabaseInitializer
import com.example.myapplication.data.local.dao.WasteDao
import com.example.myapplication.data.local.entities.toDomainModel
import com.example.myapplication.data.local.entities.toEntity
import com.example.myapplication.data.model.WasteItem
import com.example.myapplication.data.remote.SupabaseClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class WasteRepository(private val wasteDao: WasteDao) {

    fun getAllWasteItems(): Flow<List<WasteItem>> =
        wasteDao.getAllWasteItems().map { entities -> entities.map { it.toDomainModel() } }

    suspend fun syncWithSupabase() {
        try {
            val remoteCategories = SupabaseClient.apiService.getWasteCategories()
            if (remoteCategories.isNotEmpty()) {
                val domainItems = remoteCategories.map { dto ->
                    WasteItem(
                        id = dto.id ?: dto.code,
                        name = dto.name,
                        category = dto.categoryGroup,
                        pricePerKg = dto.pricePerKg,
                        unit = dto.unit,
                        description = "Kategori: ${dto.categoryGroup} (${dto.code})"
                    )
                }
                wasteDao.insertWasteItems(domainItems.map { it.toEntity() })
            } else {
                wasteDao.insertWasteItems(DatabaseInitializer.seedWasteItems)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            wasteDao.insertWasteItems(DatabaseInitializer.seedWasteItems)
        }
    }

    suspend fun insertWasteItem(item: WasteItem) {
        wasteDao.insertWasteItem(item.toEntity())
    }

    suspend fun updateWasteItem(item: WasteItem) {
        wasteDao.updateWasteItem(item.toEntity())
    }

    suspend fun updatePrice(itemId: String, newPrice: Double) {
        wasteDao.updatePrice(itemId, newPrice)
        try {
            SupabaseClient.apiService.updateWasteCategory(
                idQuery = "eq.$itemId",
                category = mapOf("price_per_kg" to newPrice)
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun deleteWasteItem(id: String) {
        wasteDao.deleteWasteItem(id)
    }
}
