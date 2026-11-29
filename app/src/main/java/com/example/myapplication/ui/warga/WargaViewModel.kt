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
import com.example.myapplication.data.model.PickupStatus
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.WasteItem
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
import java.util.UUID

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

    fun setSelectedCategory(category: String) {
        _selectedCategory.value = category
    }

    fun submitPickupRequest(
        wasteSummary: String,
        estimatedWeightKg: Double,
        scheduledDate: String,
        notes: String?,
        onSuccess: () -> Unit
    ) {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            val request = PickupRequest(
                id = UUID.randomUUID().toString(),
                residentId = user.id,
                residentName = user.name,
                residentPhone = user.phone,
                address = user.address,
                rwUnitId = user.rwUnitId,
                wasteTypeSummary = wasteSummary,
                estimatedWeightKg = estimatedWeightKg,
                scheduledDate = scheduledDate,
                notes = notes,
                status = PickupStatus.PENDING
            )
            pickupRepository.insertPickupRequest(request)
            onSuccess()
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
            val mutation = Mutation(
                id = UUID.randomUUID().toString(),
                userId = user.id,
                userName = user.name,
                type = MutationType.TARIK_SALDO,
                amount = amount,
                timestamp = System.currentTimeMillis(),
                status = MutationStatus.PENDING,
                description = "Penarikan Saldo ($accountDetails)",
                rwUnitId = user.rwUnitId
            )
            mutationRepository.insertMutation(mutation)
            onSuccess()
        }
    }
}
