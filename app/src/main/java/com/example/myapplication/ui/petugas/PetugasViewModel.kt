package com.example.myapplication.ui.petugas

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.auth.AuthManager
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.AuditLog
import com.example.myapplication.data.model.Mutation
import com.example.myapplication.data.model.MutationStatus
import com.example.myapplication.data.model.MutationType
import com.example.myapplication.data.model.PickupRequest
import com.example.myapplication.data.model.PickupStatus
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.repository.AuditRepository
import com.example.myapplication.data.repository.InventoryRepository
import com.example.myapplication.data.repository.MutationRepository
import com.example.myapplication.data.repository.PickupRepository
import com.example.myapplication.data.repository.UserRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PetugasViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val userRepository = UserRepository(db.userDao())
    private val pickupRepository = PickupRepository(db.pickupDao())
    private val mutationRepository = MutationRepository(db.mutationDao())
    private val inventoryRepository = InventoryRepository(db.inventoryDao())
    private val auditRepository = AuditRepository(db.auditLogDao())
    private val authManager = AuthManager.getInstance(application)

    val currentCourier: StateFlow<User?> = authManager.currentUser

    private val _filterTab = MutableStateFlow<String>("Tugas Saya")
    val filterTab: StateFlow<String> = _filterTab.asStateFlow()

    val allPickups: StateFlow<List<PickupRequest>> = pickupRepository.getAllPickupRequests()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredPickups: StateFlow<List<PickupRequest>> = combine(allPickups, filterTab, currentCourier) { list, tab, courier ->
        val courierId = courier?.id ?: "user_courier"
        when (tab) {
            "Tugas Saya" -> list.filter { it.assignedCourierId == courierId && it.status != PickupStatus.COMPLETED }
            "Menunggu Kurir" -> list.filter { it.status == PickupStatus.PENDING }
            "Selesai" -> list.filter { it.status == PickupStatus.COMPLETED }
            else -> list
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setFilterTab(tab: String) {
        _filterTab.value = tab
    }

    fun assignPickupToMe(pickup: PickupRequest, onSuccess: () -> Unit) {
        val courier = currentCourier.value ?: return
        viewModelScope.launch {
            pickupRepository.assignCourier(
                id = pickup.id,
                courierId = courier.id,
                courierName = courier.name
            )
            onSuccess()
        }
    }

    fun completeWeighingValidation(
        pickup: PickupRequest,
        actualWeightKg: Double,
        totalEarnings: Double,
        primaryCategoryName: String = "Plastik PET",
        onSuccess: () -> Unit
    ) {
        val courier = currentCourier.value ?: return
        viewModelScope.launch {
            // 1. Mark pickup request completed
            pickupRepository.completePickup(
                id = pickup.id,
                weightKg = actualWeightKg,
                earnings = totalEarnings
            )

            // 2. Update resident balance and total waste
            userRepository.addBalanceAndWaste(
                userId = pickup.residentId,
                amount = totalEarnings,
                wasteKg = actualWeightKg
            )

            // 3. Create completed mutation entry for resident
            val mutation = Mutation(
                id = java.util.UUID.randomUUID().toString(),
                userId = pickup.residentId,
                userName = pickup.residentName,
                type = MutationType.SETOR_SAMPAH,
                amount = totalEarnings,
                timestamp = System.currentTimeMillis(),
                status = MutationStatus.COMPLETED,
                description = "Setor Sampah ${pickup.wasteTypeSummary} ($actualWeightKg kg)",
                rwUnitId = pickup.rwUnitId
            )
            mutationRepository.insertMutation(mutation)

            // 4. Update warehouse inventory stock
            inventoryRepository.addStockByCategory(
                categoryName = primaryCategoryName,
                addedKg = actualWeightKg
            )

            // 5. Add audit log
            auditRepository.insertAuditLog(
                AuditLog(
                    id = "log_${System.currentTimeMillis()}",
                    actorName = courier.name,
                    actorRole = UserRole.PETUGAS_LAPANGAN,
                    action = "COMPLETE_PICKUP",
                    details = "Validasi timbangan penjemputan ${pickup.id} (${pickup.residentName}): $actualWeightKg kg, total Rp ${totalEarnings.toInt()}",
                    status = "SUCCESS"
                )
            )

            onSuccess()
        }
    }
}
