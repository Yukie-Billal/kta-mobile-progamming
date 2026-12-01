package com.example.myapplication.ui.warga

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.auth.AuthManager
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.Mutation
import com.example.myapplication.data.model.MutationStatus
import com.example.myapplication.data.model.MutationType
import com.example.myapplication.data.model.PickupRequest
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.WasteItem
import com.example.myapplication.data.remote.SupabaseErrorParser
import com.example.myapplication.data.repository.MutationRepository
import com.example.myapplication.data.repository.PickupRepository
import com.example.myapplication.data.repository.UserRepository
import com.example.myapplication.data.repository.WasteRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class WargaViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val userRepository = UserRepository(db.userDao())
    private val wasteRepository = WasteRepository(db.wasteDao())
    private val pickupRepository = PickupRepository(db.pickupDao())
    private val mutationRepository = MutationRepository(db.mutationDao())
    private val authManager = AuthManager.getInstance(application)

    val currentUser: StateFlow<User?> = authManager.currentUser.flatMapLatest { user ->
        if (user != null) {
            userRepository.getUserById(user.id).map { dbUser -> dbUser ?: user }
        } else {
            flowOf(null)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), authManager.currentUser.value)

    val wasteCatalog: StateFlow<List<WasteItem>> = wasteRepository.getAllWasteItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val myPickups: StateFlow<List<PickupRequest>> = currentUser.flatMapLatest { user ->
        if (user != null) pickupRepository.getPickupsByResident(user.id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val myMutations: StateFlow<List<Mutation>> = currentUser.flatMapLatest { user ->
        if (user != null) mutationRepository.getMutationsByUser(user.id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedCategory = MutableStateFlow("Semua")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isOffline = MutableStateFlow(false)
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    fun setSelectedCategory(category: String) {
        _selectedCategory.value = category
    }

    fun refreshData() {
        val user = authManager.currentUser.value ?: return
        viewModelScope.launch {
            _isRefreshing.value = true
            _syncError.value = null
            val results = listOf(
                userRepository.syncCurrentUserProfile(user.id, user.email),
                wasteRepository.syncWithSupabase(),
                pickupRepository.syncWithSupabase(wargaIdFilter = user.id),
                mutationRepository.syncWithSupabase(wargaIdFilter = user.id)
            )
            val firstFailure = results.firstNotNullOfOrNull { it.exceptionOrNull() }
            if (firstFailure != null) {
                _isOffline.value = SupabaseErrorParser.isNetworkError(firstFailure)
                _syncError.value = SupabaseErrorParser.parseErrorMessage(firstFailure)
            } else {
                _isOffline.value = false
                _syncError.value = null
            }
            _isRefreshing.value = false
        }
    }

    fun submitPickupRequest(
        wasteSummary: String,
        estimatedWeightKg: Double,
        scheduledAtIso: String,
        timeSlot: String,
        notes: String?,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            val result = pickupRepository.createPickupRequest(
                wargaId = user.id,
                pickupAddress = user.address,
                wasteSummary = wasteSummary,
                estimatedWeightKg = estimatedWeightKg,
                scheduledAtIso = scheduledAtIso,
                timeSlot = timeSlot,
                notes = notes
            )
            result.onSuccess {
                _isOffline.value = false
                onSuccess()
            }.onFailure { err ->
                _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal mengirim permintaan penjemputan."))
            }
        }
    }

    fun requestWithdrawal(
        amount: Double,
        accountDetails: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val user = currentUser.value ?: return
        val pendingWithdrawalTotal = myMutations.value
            .filter { it.type == MutationType.TARIK_SALDO && it.status == MutationStatus.PENDING }
            .sumOf { it.amount }
        val availableBalance = (user.balance - pendingWithdrawalTotal).coerceAtLeast(0.0)

        if (amount < 10000) {
            onError("Minimal penarikan saldo adalah Rp 10.000")
            return
        }
        if (availableBalance < amount) {
            onError("Saldo tersedia tidak mencukupi (Tersedia: Rp ${availableBalance.toInt()})")
            return
        }

        viewModelScope.launch {
            val result = mutationRepository.requestWithdrawal(
                amount = amount,
                destination = accountDetails,
                wargaId = user.id
            )
            result.onSuccess {
                _isOffline.value = false
                onSuccess()
            }.onFailure { err ->
                _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal mengajukan penarikan saldo."))
            }
        }
    }
}
