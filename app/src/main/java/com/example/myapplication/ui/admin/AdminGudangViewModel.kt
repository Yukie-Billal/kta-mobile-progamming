package com.example.myapplication.ui.admin

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.auth.AuthManager
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.Mutation
import com.example.myapplication.data.model.MutationStatus
import com.example.myapplication.data.model.PickupRequest
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.model.WasteItem
import com.example.myapplication.data.remote.SupabaseErrorParser
import com.example.myapplication.data.repository.MutationRepository
import com.example.myapplication.data.repository.PickupRepository
import com.example.myapplication.data.repository.UserRepository
import com.example.myapplication.data.repository.WasteRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AdminGudangViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val wasteRepository = WasteRepository(db.wasteDao())
    private val mutationRepository = MutationRepository(db.mutationDao())
    private val pickupRepository = PickupRepository(db.pickupDao())
    private val userRepository = UserRepository(db.userDao())
    private val authManager = AuthManager.getInstance(application)

    val currentAdmin: StateFlow<User?> = authManager.currentUser

    val wasteItems: StateFlow<List<WasteItem>> = wasteRepository.getAllWasteItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingWithdrawals: StateFlow<List<Mutation>> = mutationRepository.getMutationsByStatus(MutationStatus.PENDING)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allPickups: StateFlow<List<PickupRequest>> = pickupRepository.getAllPickupRequests()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val couriers: StateFlow<List<User>> = userRepository.getUsersByRole(UserRole.PETUGAS_LAPANGAN)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isOffline = MutableStateFlow(false)
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    fun refreshData() {
        val admin = authManager.currentUser.value ?: return
        viewModelScope.launch {
            _isRefreshing.value = true
            _syncError.value = null
            val results = listOf(
                userRepository.syncProfiles(),
                wasteRepository.syncWithSupabase(),
                pickupRepository.syncWithSupabase(),
                mutationRepository.syncWithSupabase()
            )
            val firstFailure = results.firstNotNullOfOrNull { it.exceptionOrNull() }
            if (firstFailure != null) {
                _isOffline.value = SupabaseErrorParser.isNetworkError(firstFailure)
                _syncError.value = SupabaseErrorParser.parseErrorMessage(firstFailure)
            } else {
                _isOffline.value = false
                _syncError.value = null
            }
            // Keep currentAdmin reference fresh if updated on server
            userRepository.syncCurrentUserProfile(admin.id, admin.email)
            _isRefreshing.value = false
        }
    }

    fun updatePrice(
        categoryId: String,
        newPrice: Double,
        newFactoryPrice: Double,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            wasteRepository.updateWastePrice(categoryId, newPrice, newFactoryPrice)
                .onSuccess {
                    _isOffline.value = false
                    onSuccess()
                }
                .onFailure { err ->
                    _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                    onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal memperbarui harga sampah."))
                }
        }
    }

    fun adjustStock(
        categoryId: String,
        stockKg: Double,
        maxCapacityKg: Double,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            wasteRepository.adjustWasteStock(categoryId, stockKg, maxCapacityKg)
                .onSuccess {
                    _isOffline.value = false
                    onSuccess()
                }
                .onFailure { err ->
                    _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                    onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal menyesuaikan stok gudang."))
                }
        }
    }

    fun shipToFactory(
        categoryId: String,
        weightKg: Double,
        destination: String,
        notes: String?,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            wasteRepository.shipToFactory(categoryId, weightKg, destination, notes)
                .onSuccess {
                    _isOffline.value = false
                    onSuccess()
                }
                .onFailure { err ->
                    _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                    onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal mencatat pengiriman ke pabrik."))
                }
        }
    }

    fun approveWithdrawal(
        mutation: Mutation,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val withdrawalId = mutation.withdrawalId ?: mutation.id
        viewModelScope.launch {
            mutationRepository.decideWithdrawal(withdrawalId, approve = true)
                .onSuccess {
                    userRepository.syncProfiles()
                    _isOffline.value = false
                    onSuccess()
                }
                .onFailure { err ->
                    _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                    onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal menyetujui penarikan saldo."))
                }
        }
    }

    fun rejectWithdrawal(
        mutation: Mutation,
        reason: String? = null,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val withdrawalId = mutation.withdrawalId ?: mutation.id
        viewModelScope.launch {
            mutationRepository.decideWithdrawal(withdrawalId, approve = false, reason = reason)
                .onSuccess {
                    _isOffline.value = false
                    onSuccess()
                }
                .onFailure { err ->
                    _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                    onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal menolak penarikan saldo."))
                }
        }
    }

    fun assignCourier(
        pickupId: String,
        courier: User,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            pickupRepository.assignCourier(pickupId, courier.id)
                .onSuccess {
                    _isOffline.value = false
                    onSuccess()
                }
                .onFailure { err ->
                    _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                    onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal menugaskan kurir."))
                }
        }
    }
}
