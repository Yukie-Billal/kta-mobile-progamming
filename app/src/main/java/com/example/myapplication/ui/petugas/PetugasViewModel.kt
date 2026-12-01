package com.example.myapplication.ui.petugas

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.auth.AuthManager
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.PickupRequest
import com.example.myapplication.data.model.PickupStatus
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.WasteItem
import com.example.myapplication.data.remote.CompletePickupItemParam
import com.example.myapplication.data.remote.CompletePickupRpcResponse
import com.example.myapplication.data.remote.SupabaseErrorParser
import com.example.myapplication.data.repository.PickupRepository
import com.example.myapplication.data.repository.UserRepository
import com.example.myapplication.data.repository.WasteRepository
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
    private val wasteRepository = WasteRepository(db.wasteDao())
    private val pickupRepository = PickupRepository(db.pickupDao())
    private val authManager = AuthManager.getInstance(application)

    val currentCourier: StateFlow<User?> = authManager.currentUser

    val wasteCatalog: StateFlow<List<WasteItem>> = wasteRepository.getAllWasteItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _filterTab = MutableStateFlow("Tugas Saya")
    val filterTab: StateFlow<String> = _filterTab.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isOffline = MutableStateFlow(false)
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    val allPickups: StateFlow<List<PickupRequest>> = pickupRepository.getAllPickupRequests()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredPickups: StateFlow<List<PickupRequest>> = combine(allPickups, filterTab, currentCourier) { list, tab, courier ->
        val courierId = courier?.id.orEmpty()
        when (tab) {
            "Tugas Saya" -> list.filter { it.assignedCourierId == courierId && it.status != PickupStatus.COMPLETED && it.status != PickupStatus.CANCELLED }
            "Menunggu Kurir" -> list.filter { it.status == PickupStatus.PENDING }
            "Selesai" -> list.filter { it.status == PickupStatus.COMPLETED && (courierId.isBlank() || it.assignedCourierId == courierId) }
            else -> list
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setFilterTab(tab: String) {
        _filterTab.value = tab
    }

    fun refreshData() {
        val courier = authManager.currentUser.value ?: return
        viewModelScope.launch {
            _isRefreshing.value = true
            _syncError.value = null
            val results = listOf(
                userRepository.syncCurrentUserProfile(courier.id, courier.email),
                wasteRepository.syncWithSupabase(),
                pickupRepository.syncWithSupabase()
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

    fun assignPickupToMe(
        pickup: PickupRequest,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val courier = currentCourier.value ?: return
        viewModelScope.launch {
            pickupRepository.assignCourier(
                pickupId = pickup.id,
                courierId = courier.id
            ).onSuccess {
                _isOffline.value = false
                onSuccess()
            }.onFailure { err ->
                _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal mengambil tugas penjemputan."))
            }
        }
    }

    fun completeWeighingValidation(
        pickup: PickupRequest,
        items: List<CompletePickupItemParam>,
        onSuccess: (CompletePickupRpcResponse) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            pickupRepository.completePickup(
                pickupId = pickup.id,
                items = items
            ).onSuccess { response ->
                wasteRepository.syncWithSupabase()
                _isOffline.value = false
                onSuccess(response)
            }.onFailure { err ->
                _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal memvalidasi timbangan."))
            }
        }
    }
}
