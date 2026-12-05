package com.example.myapplication.data.repository

import com.example.myapplication.data.local.dao.WasteDao
import com.example.myapplication.data.local.entities.toDomainModel
import com.example.myapplication.data.local.entities.toEntity
import com.example.myapplication.data.model.WasteItem
import com.example.myapplication.data.remote.AdjustWasteStockRpcRequest
import com.example.myapplication.data.remote.RemoteMappers.toDomain
import com.example.myapplication.data.remote.ShipToFactoryRpcRequest
import com.example.myapplication.data.remote.SupabaseApiService
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.remote.UpdateWastePriceRpcRequest
import com.example.myapplication.data.remote.ensureSuccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class WasteRepository(
    private val wasteDao: WasteDao,
    private val api: SupabaseApiService = SupabaseClient.apiService
) {
    @Volatile
    var lastSyncStale: Boolean = false
        private set

    fun getAllWasteItems(): Flow<List<WasteItem>> =
        wasteDao.getAllWasteItems().map { entities -> entities.map { it.toDomainModel() } }

    suspend fun syncWithSupabase(): Result<List<WasteItem>> = runCatching {
        val remoteCategories = api.getWasteCategories()
        val domainItems = remoteCategories.map { it.toDomain() }
        wasteDao.replaceAll(domainItems.map { it.toEntity() })
        lastSyncStale = false
        domainItems
    }

    suspend fun updateWastePrice(
        categoryId: String,
        newPrice: Double,
        newFactoryPrice: Double
    ): Result<Unit> = runCatching {
        api.updateWastePriceRpc(
            UpdateWastePriceRpcRequest(
                categoryId = categoryId,
                price = newPrice,
                factoryPrice = newFactoryPrice
            )
        ).ensureSuccess()
        runCatching { syncWithSupabase().getOrThrow() }
            .onFailure { lastSyncStale = true }
    }

    suspend fun adjustWasteStock(
        categoryId: String,
        newStockKg: Double,
        maxCapacityKg: Double,
        notes: String? = null
    ): Result<Unit> = runCatching {
        api.adjustWasteStockRpc(
            AdjustWasteStockRpcRequest(
                categoryId = categoryId,
                newStockKg = newStockKg,
                maxCapacityKg = maxCapacityKg,
                notes = notes
            )
        ).ensureSuccess()
        runCatching { syncWithSupabase().getOrThrow() }
            .onFailure { lastSyncStale = true }
    }

    suspend fun shipToFactory(
        categoryId: String,
        weightKg: Double,
        destination: String,
        notes: String? = null
    ): Result<String> = runCatching {
        val shipmentId = api.shipToFactoryRpc(
            ShipToFactoryRpcRequest(
                categoryId = categoryId,
                weightKg = weightKg,
                destination = destination,
                notes = notes
            )
        )
        runCatching { syncWithSupabase().getOrThrow() }
            .onFailure { lastSyncStale = true }
        shipmentId
    }
}
