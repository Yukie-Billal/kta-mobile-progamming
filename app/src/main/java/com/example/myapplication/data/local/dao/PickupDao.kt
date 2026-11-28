package com.example.myapplication.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.myapplication.data.local.entities.PickupRequestEntity
import com.example.myapplication.data.model.PickupStatus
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

    @Update
    suspend fun updatePickupRequest(request: PickupRequestEntity)

    @Query("UPDATE pickup_requests SET status = :status, assignedCourierId = :courierId, assignedCourierName = :courierName WHERE id = :id")
    suspend fun assignCourier(id: String, courierId: String, courierName: String, status: PickupStatus = PickupStatus.ASSIGNED)

    @Query("UPDATE pickup_requests SET status = :status, actualWeightKg = :weightKg, totalEarnings = :earnings, completedAt = :completedAt WHERE id = :id")
    suspend fun completePickup(id: String, weightKg: Double, earnings: Double, status: PickupStatus = PickupStatus.COMPLETED, completedAt: Long = System.currentTimeMillis())
}
