package com.example.myapplication.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.myapplication.data.local.entities.PickupRequestEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PickupDao {
    @Query("SELECT * FROM pickup_requests ORDER BY createdAt DESC")
    fun getAllPickupRequests(): Flow<List<PickupRequestEntity>>

    @Query("SELECT * FROM pickup_requests WHERE residentId = :residentId ORDER BY createdAt DESC")
    fun getPickupsByResident(residentId: String): Flow<List<PickupRequestEntity>>

    @Query("SELECT * FROM pickup_requests WHERE assignedCourierId = :courierId ORDER BY createdAt DESC")
    fun getPickupsByCourier(courierId: String): Flow<List<PickupRequestEntity>>

    @Query("SELECT * FROM pickup_requests WHERE id = :id")
    suspend fun getPickupById(id: String): PickupRequestEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPickupRequest(request: PickupRequestEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPickupRequests(requests: List<PickupRequestEntity>)

    @Query("DELETE FROM pickup_requests")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(requests: List<PickupRequestEntity>) {
        clearAll()
        if (requests.isNotEmpty()) {
            insertPickupRequests(requests)
        }
    }
}
