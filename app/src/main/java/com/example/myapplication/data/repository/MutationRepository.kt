package com.example.myapplication.data.repository

import com.example.myapplication.data.local.dao.MutationDao
import com.example.myapplication.data.local.entities.toDomainModel
import com.example.myapplication.data.local.entities.toEntity
import com.example.myapplication.data.model.Mutation
import com.example.myapplication.data.model.MutationStatus
import com.example.myapplication.data.remote.DecideWithdrawalRpcRequest
import com.example.myapplication.data.remote.RemoteMappers.toDomain
import com.example.myapplication.data.remote.RequestWithdrawalRpcRequest
import com.example.myapplication.data.remote.SavingsLedgerDto
import com.example.myapplication.data.remote.SupabaseApiService
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.remote.WithdrawalRequestDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class MutationRepository(
    private val mutationDao: MutationDao,
    private val api: SupabaseApiService = SupabaseClient.apiService
) {
    @Volatile
    var lastSyncStale: Boolean = false
        private set

    @Volatile
    var lastSyncHasMore: Boolean = false
        private set

    fun getAllMutations(): Flow<List<Mutation>> =
        mutationDao.getAllMutations().map { entities -> entities.map { it.toDomainModel() } }

    fun getMutationsByUser(userId: String): Flow<List<Mutation>> =
        mutationDao.getMutationsByUser(userId).map { entities -> entities.map { it.toDomainModel() } }

    fun getMutationsByStatus(status: MutationStatus): Flow<List<Mutation>> =
        mutationDao.getMutationsByStatus(status).map { entities -> entities.map { it.toDomainModel() } }

    private fun mergeMutations(
        ledgerDtos: List<SavingsLedgerDto>,
        withdrawalDtos: List<WithdrawalRequestDto>
    ): List<Mutation> {
        val ledgerMutations = ledgerDtos.map { it.toDomain() }
        // Approved withdrawals already appear as 'debit' rows in savings_ledger
        val pendingOrRejectedWithdrawals = withdrawalDtos
            .filter { !it.status.equals("approved", ignoreCase = true) }
            .map { it.toDomain() }
        return (ledgerMutations + pendingOrRejectedWithdrawals)
            .sortedByDescending { it.timestamp }
    }

    suspend fun syncWithSupabase(
        wargaIdFilter: String? = null,
        limit: Int = 50,
        offset: Int = 0,
        append: Boolean = false
    ): Result<List<Mutation>> = runCatching {
        val ledgerDtos = if (!wargaIdFilter.isNullOrBlank()) {
            api.getSavingsLedgerByWarga("eq.$wargaIdFilter", limit = limit, offset = offset)
        } else {
            api.getSavingsLedger(limit = limit, offset = offset)
        }
        val pagedWithdrawalDtos = if (!wargaIdFilter.isNullOrBlank()) {
            api.getWithdrawalRequestsByWarga("eq.$wargaIdFilter", limit = limit, offset = offset)
        } else {
            api.getWithdrawalRequests(limit = limit, offset = offset)
        }
        val withdrawalDtos = if (!append) {
            val pendingDtos = if (!wargaIdFilter.isNullOrBlank()) {
                api.getPendingWithdrawalsByWarga("eq.$wargaIdFilter")
            } else {
                api.getPendingWithdrawals()
            }
            (pagedWithdrawalDtos + pendingDtos).distinctBy { it.id }
        } else {
            pagedWithdrawalDtos
        }

        val merged = mergeMutations(ledgerDtos, withdrawalDtos)
        val entities = merged.map { it.toEntity() }
        if (append) {
            mutationDao.insertMutations(entities)
        } else {
            mutationDao.replaceAll(entities)
            lastSyncHasMore = ledgerDtos.size >= limit || pagedWithdrawalDtos.size >= limit
        }
        lastSyncStale = false
        merged
    }

    /** Muat halaman berikutnya riwayat mutasi. Return: apakah masih ada halaman lagi. */
    suspend fun loadMoreMutations(
        wargaId: String,
        page: Int,
        pageSize: Int = 50
    ): Result<Boolean> = runCatching {
        val offset = page * pageSize
        val ledgerDtos = api.getSavingsLedgerByWarga("eq.$wargaId", limit = pageSize, offset = offset)
        val withdrawalDtos = api.getWithdrawalRequestsByWarga("eq.$wargaId", limit = pageSize, offset = offset)

        val merged = mergeMutations(ledgerDtos, withdrawalDtos)
        if (merged.isNotEmpty()) {
            mutationDao.insertMutations(merged.map { it.toEntity() })
        }
        lastSyncStale = false
        ledgerDtos.size == pageSize || withdrawalDtos.size == pageSize
    }

    suspend fun requestWithdrawal(
        amount: Double,
        destination: String,
        wargaId: String
    ): Result<String> = runCatching {
        val withdrawalId = api.requestWithdrawalRpc(
            RequestWithdrawalRpcRequest(
                amount = amount,
                destination = destination
            )
        )
        runCatching { syncWithSupabase(wargaIdFilter = wargaId).getOrThrow() }
            .onFailure { lastSyncStale = true }
        withdrawalId
    }

    suspend fun decideWithdrawal(
        withdrawalId: String,
        approve: Boolean,
        reason: String? = null
    ): Result<Unit> = runCatching {
        api.decideWithdrawalRpc(
            DecideWithdrawalRpcRequest(
                withdrawalId = withdrawalId,
                approve = approve,
                reason = reason
            )
        )
        runCatching { syncWithSupabase().getOrThrow() }
            .onFailure { lastSyncStale = true }
    }
}
