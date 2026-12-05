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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone

internal class PetugasViewModelCore(
    private val userRepository: UserRepository,
    private val wasteRepository: WasteRepository,
    private val pickupRepository: PickupRepository,
    private val authManager: AuthManager,
    private val scope: CoroutineScope,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    sharingStarted: SharingStarted = SharingStarted.WhileSubscribed(5000)
) {
    val currentCourier: StateFlow<User?> = authManager.currentUser

    val wasteCatalog: StateFlow<List<WasteItem>> = wasteRepository.getAllWasteItems()
        .stateIn(scope, sharingStarted, emptyList())

    private val _filterTab = MutableStateFlow("Tugas Saya")
    val filterTab: StateFlow<String> = _filterTab.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    private val _isOffline = MutableStateFlow(false)
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    val allPickups: StateFlow<List<PickupRequest>> = pickupRepository.getAllPickupRequests()
        .stateIn(scope, sharingStarted, emptyList())

    val filteredPickups: StateFlow<List<PickupRequest>> = combine(allPickups, filterTab, currentCourier) { list, tab, courier ->
        val courierId = courier?.id.orEmpty()
        when (tab) {
            "Tugas Saya" -> list.filter { it.assignedCourierId == courierId && it.status != PickupStatus.COMPLETED && it.status != PickupStatus.CANCELLED }
            "Menunggu Kurir" -> list.filter { it.status == PickupStatus.PENDING }
            "Selesai" -> list.filter { it.status == PickupStatus.COMPLETED && (courierId.isBlank() || it.assignedCourierId == courierId) }
            else -> list
        }
    }.stateIn(scope, sharingStarted, emptyList())

    val todayLoadKg: StateFlow<Double> = combine(allPickups, currentCourier) { list, courier ->
        calculateCourierTodayLoadKg(list, courier?.id.orEmpty(), nowProvider())
    }.stateIn(scope, sharingStarted, 0.0)

    private var lastObservedUserId: String? = authManager.currentUser.value?.id

    init {
        scope.launch {
            authManager.currentUser.collect { user ->
                val newId = user?.id
                if (newId != lastObservedUserId) {
                    lastObservedUserId = newId
                    _filterTab.value = "Tugas Saya"
                    _isOffline.value = false
                    _syncError.value = null
                    _isSubmitting.value = false
                }
            }
        }
    }

    fun setFilterTab(tab: String) {
        _filterTab.value = tab
    }

    fun refreshData() {
        val courier = authManager.currentUser.value ?: return
        scope.launch {
            _isRefreshing.value = true
            _syncError.value = null
            val profileResult = userRepository.syncCurrentUserProfile(courier.id, courier.email)
            profileResult.onSuccess { syncedUser ->
                authManager.onProfileSynced(syncedUser)
            }
            val results = listOf(
                profileResult,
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
        if (_isSubmitting.value) return
        val courier = currentCourier.value ?: return
        _isSubmitting.value = true
        scope.launch {
            try {
                pickupRepository.assignCourier(
                    pickupId = pickup.id,
                    courierId = courier.id
                ).onSuccess {
                    if (pickupRepository.lastSyncStale) {
                        _isOffline.value = true
                        _syncError.value = "Tugas diambil, namun sinkronisasi tampilan tertunda."
                    } else {
                        _isOffline.value = false
                        _syncError.value = null
                    }
                    onSuccess()
                }.onFailure { err ->
                    _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                    onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal mengambil tugas penjemputan."))
                }
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    fun completeWeighingValidation(
        pickup: PickupRequest,
        items: List<CompletePickupItemParam>,
        onSuccess: (CompletePickupRpcResponse) -> Unit,
        onError: (String) -> Unit
    ) {
        if (_isSubmitting.value) return
        _isSubmitting.value = true
        scope.launch {
            try {
                pickupRepository.completePickup(
                    pickupId = pickup.id,
                    items = items
                ).onSuccess { response ->
                    val wasteSyncOk = wasteRepository.syncWithSupabase().isSuccess
                    if (pickupRepository.lastSyncStale || !wasteSyncOk) {
                        _isOffline.value = true
                        _syncError.value = "Timbangan tersimpan, namun sinkronisasi tampilan tertunda."
                    } else {
                        _isOffline.value = false
                        _syncError.value = null
                    }
                    onSuccess(response)
                }.onFailure { err ->
                    _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                    val parsed = SupabaseErrorParser.parseErrorMessage(err, "Gagal memvalidasi timbangan.")
                    onError(mapWeighingErrorMessage(parsed))
                }
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    companion object {
        const val DEFAULT_VEHICLE_CAPACITY_KG = 150.0
        private val JAKARTA_TZ = TimeZone.getTimeZone("Asia/Jakarta")
        private val WAREHOUSE_FULL_REGEX = Regex("""Kapasitas gudang(?: untuk kategori)?\s*"([^"]+)"""")

        fun calculateCourierTodayLoadKg(
            pickups: List<PickupRequest>,
            courierId: String,
            nowMs: Long = System.currentTimeMillis()
        ): Double {
            if (courierId.isBlank()) return 0.0
            val todayCal = Calendar.getInstance(JAKARTA_TZ).apply { timeInMillis = nowMs }
            val todayYear = todayCal.get(Calendar.YEAR)
            val todayDay = todayCal.get(Calendar.DAY_OF_YEAR)
            val itemCal = Calendar.getInstance(JAKARTA_TZ)

            return pickups
                .filter { pickup ->
                    val completedAt = pickup.completedAt ?: return@filter false
                    if (pickup.status != PickupStatus.COMPLETED || pickup.assignedCourierId != courierId) {
                        return@filter false
                    }
                    itemCal.timeInMillis = completedAt
                    itemCal.get(Calendar.YEAR) == todayYear && itemCal.get(Calendar.DAY_OF_YEAR) == todayDay
                }
                .sumOf { it.actualWeightKg ?: it.estimatedWeightKg }
        }

        fun mapWeighingErrorMessage(parsed: String): String {
            if (!parsed.contains("Kapasitas gudang", ignoreCase = true)) {
                return parsed
            }
            val categoryName = WAREHOUSE_FULL_REGEX.find(parsed)?.groupValues?.getOrNull(1) ?: "terpilih"
            return "Gudang kategori $categoryName sudah penuh. Hubungi Admin Gudang untuk kirim stok ke pabrik, lalu coba lagi."
        }
    }
}

class PetugasViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val core = PetugasViewModelCore(
        userRepository = UserRepository(db.userDao()),
        wasteRepository = WasteRepository(db.wasteDao()),
        pickupRepository = PickupRepository(db.pickupDao()),
        authManager = AuthManager.getInstance(application),
        scope = viewModelScope
    )

    val currentCourier: StateFlow<User?> = core.currentCourier
    val wasteCatalog: StateFlow<List<WasteItem>> = core.wasteCatalog
    val filterTab: StateFlow<String> = core.filterTab
    val isRefreshing: StateFlow<Boolean> = core.isRefreshing
    val isSubmitting: StateFlow<Boolean> = core.isSubmitting
    val isOffline: StateFlow<Boolean> = core.isOffline
    val syncError: StateFlow<String?> = core.syncError
    val allPickups: StateFlow<List<PickupRequest>> = core.allPickups
    val filteredPickups: StateFlow<List<PickupRequest>> = core.filteredPickups
    val todayLoadKg: StateFlow<Double> = core.todayLoadKg

    fun setFilterTab(tab: String) = core.setFilterTab(tab)

    fun refreshData() = core.refreshData()

    fun assignPickupToMe(
        pickup: PickupRequest,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = core.assignPickupToMe(pickup, onSuccess, onError)

    fun completeWeighingValidation(
        pickup: PickupRequest,
        items: List<CompletePickupItemParam>,
        onSuccess: (CompletePickupRpcResponse) -> Unit,
        onError: (String) -> Unit
    ) = core.completeWeighingValidation(pickup, items, onSuccess, onError)
}
