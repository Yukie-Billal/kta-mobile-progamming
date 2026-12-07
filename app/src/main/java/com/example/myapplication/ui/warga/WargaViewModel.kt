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
import com.example.myapplication.data.model.RwUnit
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.WasteItem
import com.example.myapplication.data.remote.SupabaseErrorParser
import com.example.myapplication.data.repository.MutationRepository
import com.example.myapplication.data.repository.PickupRepository
import com.example.myapplication.data.repository.RwUnitRepository
import com.example.myapplication.data.repository.UserRepository
import com.example.myapplication.data.repository.WasteRepository
import kotlinx.coroutines.CoroutineScope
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
internal class WargaViewModelCore(
    private val userRepository: UserRepository,
    private val wasteRepository: WasteRepository,
    private val pickupRepository: PickupRepository,
    private val mutationRepository: MutationRepository,
    private val rwUnitRepository: RwUnitRepository,
    private val authManager: AuthManager,
    private val scope: CoroutineScope,
    sharingStarted: SharingStarted = SharingStarted.WhileSubscribed(5000)
) {
    val currentUser: StateFlow<User?> = authManager.currentUser.flatMapLatest { user ->
        if (user != null) {
            userRepository.getUserById(user.id).map { dbUser -> dbUser ?: user }
        } else {
            flowOf(null)
        }
    }.stateIn(scope, sharingStarted, authManager.currentUser.value)

    val wasteCatalog: StateFlow<List<WasteItem>> = wasteRepository.getAllWasteItems()
        .stateIn(scope, sharingStarted, emptyList())

    val rwUnits: StateFlow<List<RwUnit>> = rwUnitRepository.getAllRwUnits()
        .stateIn(scope, sharingStarted, emptyList())

    val myPickups: StateFlow<List<PickupRequest>> = currentUser.flatMapLatest { user ->
        if (user != null) pickupRepository.getPickupsByResident(user.id) else flowOf(emptyList())
    }.stateIn(scope, sharingStarted, emptyList())

    val myMutations: StateFlow<List<Mutation>> = currentUser.flatMapLatest { user ->
        if (user != null) mutationRepository.getMutationsByUser(user.id) else flowOf(emptyList())
    }.stateIn(scope, sharingStarted, emptyList())

    private val _selectedCategory = MutableStateFlow("Semua")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    private val _mutationPage = MutableStateFlow(0)
    private val _hasMoreMutations = MutableStateFlow(false)
    val hasMoreMutations: StateFlow<Boolean> = _hasMoreMutations.asStateFlow()

    private val _isLoadingMoreMutations = MutableStateFlow(false)
    val isLoadingMoreMutations: StateFlow<Boolean> = _isLoadingMoreMutations.asStateFlow()

    private val _isOffline = MutableStateFlow(false)
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    private var lastObservedUserId: String? = authManager.currentUser.value?.id

    init {
        scope.launch {
            authManager.currentUser.collect { user ->
                val newId = user?.id
                if (newId != lastObservedUserId) {
                    lastObservedUserId = newId
                    _selectedCategory.value = "Semua"
                    _isOffline.value = false
                    _syncError.value = null
                    _isSubmitting.value = false
                    _mutationPage.value = 0
                    _hasMoreMutations.value = false
                    _isLoadingMoreMutations.value = false
                }
            }
        }
    }

    fun setSelectedCategory(category: String) {
        _selectedCategory.value = category
    }

    fun refreshData() {
        val user = authManager.currentUser.value ?: return
        scope.launch {
            _isRefreshing.value = true
            _syncError.value = null
            _mutationPage.value = 0
            val profileResult = userRepository.syncCurrentUserProfile(user.id, user.email)
            profileResult.onSuccess { syncedUser ->
                authManager.onProfileSynced(syncedUser)
            }
            val mutationResult = mutationRepository.syncWithSupabase(
                wargaIdFilter = user.id,
                limit = MUTATION_PAGE_SIZE,
                offset = 0,
                append = false
            )
            mutationResult.onSuccess {
                _hasMoreMutations.value = mutationRepository.lastSyncHasMore
            }
            val results = listOf(
                profileResult,
                rwUnitRepository.syncWithSupabase(),
                wasteRepository.syncWithSupabase(),
                pickupRepository.syncWithSupabase(wargaIdFilter = user.id),
                mutationResult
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

    fun loadMoreMutations() {
        if (_isLoadingMoreMutations.value || !_hasMoreMutations.value) return
        val user = authManager.currentUser.value ?: return
        _isLoadingMoreMutations.value = true
        scope.launch {
            try {
                val nextPage = _mutationPage.value + 1
                mutationRepository.loadMoreMutations(
                    wargaId = user.id,
                    page = nextPage,
                    pageSize = MUTATION_PAGE_SIZE
                ).onSuccess { hasMore ->
                    _mutationPage.value = nextPage
                    _hasMoreMutations.value = hasMore
                    _isOffline.value = false
                    _syncError.value = null
                }.onFailure { err ->
                    _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                    _syncError.value = SupabaseErrorParser.parseErrorMessage(err)
                }
            } finally {
                _isLoadingMoreMutations.value = false
            }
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
        if (_isSubmitting.value) return
        val user = currentUser.value ?: authManager.currentUser.value ?: return
        if (user.rwUnitId.isBlank()) {
            onError("Pilih Unit RW Anda terlebih dahulu sebelum mengajukan penjemputan.")
            return
        }
        _isSubmitting.value = true
        scope.launch {
            try {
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
                    if (pickupRepository.lastSyncStale) {
                        _isOffline.value = true
                        _syncError.value = "Data tersimpan, namun sinkronisasi tampilan tertunda."
                    } else {
                        _isOffline.value = false
                        _syncError.value = null
                    }
                    onSuccess()
                }.onFailure { err ->
                    _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                    onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal mengirim permintaan penjemputan."))
                }
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    fun cancelPickup(
        pickupId: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (_isSubmitting.value) return
        val user = currentUser.value ?: authManager.currentUser.value ?: return
        _isSubmitting.value = true
        scope.launch {
            try {
                pickupRepository.cancelPickup(pickupId = pickupId, wargaId = user.id)
                    .onSuccess {
                        if (pickupRepository.lastSyncStale) {
                            _isOffline.value = true
                            _syncError.value = "Penjemputan dibatalkan, namun sinkronisasi tampilan tertunda."
                        } else {
                            _isOffline.value = false
                            _syncError.value = null
                        }
                        onSuccess()
                    }
                    .onFailure { err ->
                        _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                        onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal membatalkan penjemputan."))
                    }
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    fun selectRwUnit(
        rwUnitId: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (_isSubmitting.value) return
        val user = currentUser.value ?: authManager.currentUser.value ?: return
        if (rwUnitId.isBlank()) {
            onError("Silakan pilih Unit RW terlebih dahulu.")
            return
        }
        _isSubmitting.value = true
        scope.launch {
            try {
                userRepository.setMyRwUnit(user.id, user.email, rwUnitId)
                    .onSuccess { updatedUser ->
                        authManager.onProfileSynced(updatedUser)
                        _isOffline.value = false
                        _syncError.value = null
                        onSuccess()
                    }
                    .onFailure { err ->
                        _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                        onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal menyimpan Unit RW."))
                    }
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    fun requestWithdrawal(
        amount: Double,
        accountDetails: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (_isSubmitting.value) return
        val user = currentUser.value ?: authManager.currentUser.value ?: return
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

        _isSubmitting.value = true
        scope.launch {
            try {
                val result = mutationRepository.requestWithdrawal(
                    amount = amount,
                    destination = accountDetails,
                    wargaId = user.id
                )
                result.onSuccess {
                    if (mutationRepository.lastSyncStale) {
                        _isOffline.value = true
                        _syncError.value = "Penarikan diajukan, namun sinkronisasi tampilan tertunda."
                    } else {
                        _mutationPage.value = 0
                        _hasMoreMutations.value = mutationRepository.lastSyncHasMore
                        _isOffline.value = false
                        _syncError.value = null
                    }
                    onSuccess()
                }.onFailure { err ->
                    _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                    onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal mengajukan penarikan saldo."))
                }
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    companion object {
        const val MUTATION_PAGE_SIZE = 50
    }
}

class WargaViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val core = WargaViewModelCore(
        userRepository = UserRepository(db.userDao()),
        wasteRepository = WasteRepository(db.wasteDao()),
        pickupRepository = PickupRepository(db.pickupDao()),
        mutationRepository = MutationRepository(db.mutationDao()),
        rwUnitRepository = RwUnitRepository(db.rwUnitDao()),
        authManager = AuthManager.getInstance(application),
        scope = viewModelScope
    )

    val currentUser: StateFlow<User?> = core.currentUser
    val wasteCatalog: StateFlow<List<WasteItem>> = core.wasteCatalog
    val rwUnits: StateFlow<List<RwUnit>> = core.rwUnits
    val myPickups: StateFlow<List<PickupRequest>> = core.myPickups
    val myMutations: StateFlow<List<Mutation>> = core.myMutations
    val selectedCategory: StateFlow<String> = core.selectedCategory
    val isRefreshing: StateFlow<Boolean> = core.isRefreshing
    val isSubmitting: StateFlow<Boolean> = core.isSubmitting
    val hasMoreMutations: StateFlow<Boolean> = core.hasMoreMutations
    val isLoadingMoreMutations: StateFlow<Boolean> = core.isLoadingMoreMutations
    val isOffline: StateFlow<Boolean> = core.isOffline
    val syncError: StateFlow<String?> = core.syncError

    fun setSelectedCategory(category: String) = core.setSelectedCategory(category)

    fun refreshData() = core.refreshData()

    fun loadMoreMutations() = core.loadMoreMutations()

    fun submitPickupRequest(
        wasteSummary: String,
        estimatedWeightKg: Double,
        scheduledAtIso: String,
        timeSlot: String,
        notes: String?,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = core.submitPickupRequest(wasteSummary, estimatedWeightKg, scheduledAtIso, timeSlot, notes, onSuccess, onError)

    fun cancelPickup(
        pickupId: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = core.cancelPickup(pickupId, onSuccess, onError)

    fun selectRwUnit(
        rwUnitId: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = core.selectRwUnit(rwUnitId, onSuccess, onError)

    fun requestWithdrawal(
        amount: Double,
        accountDetails: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = core.requestWithdrawal(amount, accountDetails, onSuccess, onError)
}
