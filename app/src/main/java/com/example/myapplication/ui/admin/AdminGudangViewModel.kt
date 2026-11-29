package com.example.myapplication.ui.admin

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.auth.AuthManager
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.AuditLog
import com.example.myapplication.data.model.InventoryItem
import com.example.myapplication.data.model.Mutation
import com.example.myapplication.data.model.MutationStatus
import com.example.myapplication.data.model.PickupRequest
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.model.WasteItem
import com.example.myapplication.data.repository.AuditRepository
import com.example.myapplication.data.repository.InventoryRepository
import com.example.myapplication.data.repository.MutationRepository
import com.example.myapplication.data.repository.PickupRepository
import com.example.myapplication.data.repository.UserRepository
import com.example.myapplication.data.repository.WasteRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AdminGudangViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val inventoryRepository = InventoryRepository(db.inventoryDao())
    private val wasteRepository = WasteRepository(db.wasteDao())
    private val mutationRepository = MutationRepository(db.mutationDao())
    private val pickupRepository = PickupRepository(db.pickupDao())
    private val userRepository = UserRepository(db.userDao())
    private val auditRepository = AuditRepository(db.auditLogDao())
    private val authManager = AuthManager.getInstance(application)

    val currentAdmin: StateFlow<User?> = authManager.currentUser

    val inventoryItems: StateFlow<List<InventoryItem>> = inventoryRepository.getAllInventoryItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val wasteItems: StateFlow<List<WasteItem>> = wasteRepository.getAllWasteItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingWithdrawals: StateFlow<List<Mutation>> = mutationRepository.getMutationsByStatus(MutationStatus.PENDING)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allPickups: StateFlow<List<PickupRequest>> = pickupRepository.getAllPickupRequests()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val couriers: StateFlow<List<User>> = userRepository.getUsersByRole(UserRole.PETUGAS_LAPANGAN)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun updatePrice(itemId: String, itemName: String, newPrice: Double, onSuccess: () -> Unit) {
        val admin = currentAdmin.value ?: return
        viewModelScope.launch {
            wasteRepository.updatePrice(itemId, newPrice)
            auditRepository.insertAuditLog(
                AuditLog(
                    id = "log_${System.currentTimeMillis()}",
                    actorName = admin.name,
                    actorRole = UserRole.ADMIN_GUDANG,
                    action = "UPDATE_PRICE",
                    details = "Memperbarui harga $itemName menjadi Rp ${newPrice.toInt()}/kg",
                    status = "SUCCESS"
                )
            )
            onSuccess()
        }
    }

    fun updateStock(id: String, categoryName: String, stockKg: Double, maxCapacityKg: Double, onSuccess: () -> Unit) {
        val admin = currentAdmin.value ?: return
        viewModelScope.launch {
            inventoryRepository.updateStockAndCapacity(id, stockKg, maxCapacityKg)
            auditRepository.insertAuditLog(
                AuditLog(
                    id = "log_${System.currentTimeMillis()}",
                    actorName = admin.name,
                    actorRole = UserRole.ADMIN_GUDANG,
                    action = "UPDATE_STOCK",
                    details = "Memperbarui stok $categoryName menjadi $stockKg / $maxCapacityKg kg",
                    status = "SUCCESS"
                )
            )
            onSuccess()
        }
    }

    fun approveWithdrawal(mutation: Mutation, onSuccess: () -> Unit) {
        val admin = currentAdmin.value ?: return
        viewModelScope.launch {
            val user = userRepository.getUserByIdSync(mutation.userId)
            if (user != null && user.balance >= mutation.amount) {
                // Deduct balance from user
                userRepository.deductBalance(mutation.userId, mutation.amount)
                // Update mutation status
                mutationRepository.updateMutationStatus(mutation.id, MutationStatus.APPROVED)
                // Audit log
                auditRepository.insertAuditLog(
                    AuditLog(
                        id = "log_${System.currentTimeMillis()}",
                        actorName = admin.name,
                        actorRole = UserRole.ADMIN_GUDANG,
                        action = "APPROVE_WITHDRAWAL",
                        details = "Menyetujui penarikan saldo Rp ${mutation.amount.toInt()} untuk ${mutation.userName}",
                        status = "SUCCESS"
                    )
                )
                onSuccess()
            } else {
                mutationRepository.updateMutationStatus(mutation.id, MutationStatus.REJECTED)
            }
        }
    }

    fun rejectWithdrawal(mutation: Mutation, onSuccess: () -> Unit) {
        val admin = currentAdmin.value ?: return
        viewModelScope.launch {
            mutationRepository.updateMutationStatus(mutation.id, MutationStatus.REJECTED)
            auditRepository.insertAuditLog(
                AuditLog(
                    id = "log_${System.currentTimeMillis()}",
                    actorName = admin.name,
                    actorRole = UserRole.ADMIN_GUDANG,
                    action = "REJECT_WITHDRAWAL",
                    details = "Menolak penarikan saldo Rp ${mutation.amount.toInt()} untuk ${mutation.userName}",
                    status = "WARNING"
                )
            )
            onSuccess()
        }
    }

    fun assignCourier(pickupId: String, courier: User, onSuccess: () -> Unit) {
        val admin = currentAdmin.value ?: return
        viewModelScope.launch {
            pickupRepository.assignCourier(pickupId, courier.id, courier.name)
            auditRepository.insertAuditLog(
                AuditLog(
                    id = "log_${System.currentTimeMillis()}",
                    actorName = admin.name,
                    actorRole = UserRole.ADMIN_GUDANG,
                    action = "ASSIGN_COURIER",
                    details = "Menugaskan kurir ${courier.name} untuk penjemputan $pickupId",
                    status = "SUCCESS"
                )
            )
            onSuccess()
        }
    }
}
