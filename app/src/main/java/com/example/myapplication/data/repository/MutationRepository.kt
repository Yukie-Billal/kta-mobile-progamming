package com.example.myapplication.data.repository

import com.example.myapplication.data.local.DatabaseInitializer
import com.example.myapplication.data.local.dao.MutationDao
import com.example.myapplication.data.local.entities.toDomainModel
import com.example.myapplication.data.local.entities.toEntity
import com.example.myapplication.data.model.Mutation
import com.example.myapplication.data.model.MutationStatus
import com.example.myapplication.data.model.MutationType
import com.example.myapplication.data.remote.SavingsLedgerDto
import com.example.myapplication.data.remote.SupabaseClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class MutationRepository(private val mutationDao: MutationDao) {

    fun getAllMutations(): Flow<List<Mutation>> =
        mutationDao.getAllMutations().map { entities -> entities.map { it.toDomainModel() } }

    fun getMutationsByUser(userId: String): Flow<List<Mutation>> =
        mutationDao.getMutationsByUser(userId).map { entities -> entities.map { it.toDomainModel() } }

    fun getMutationsByStatus(status: MutationStatus): Flow<List<Mutation>> =
        mutationDao.getMutationsByStatus(status).map { entities -> entities.map { it.toDomainModel() } }

    suspend fun syncWithSupabase() {
        try {
            val remoteLedger = SupabaseClient.apiService.getSavingsLedger()
            if (remoteLedger.isNotEmpty()) {
                val domainMutations = remoteLedger.map { dto ->
                    val domainType = if (dto.txType.equals("credit", ignoreCase = true)) {
                        MutationType.SETOR_SAMPAH
                    } else {
                        MutationType.TARIK_SALDO
                    }
                    Mutation(
                        id = dto.id ?: "MUT-${System.currentTimeMillis()}",
                        userId = dto.wargaId,
                        userName = "Warga (Nasabah RW)",
                        type = domainType,
                        amount = dto.amountRp,
                        timestamp = System.currentTimeMillis(),
                        status = MutationStatus.APPROVED,
                        description = dto.description,
                        rwUnitId = "rw_05_sukajadi"
                    )
                }
                mutationDao.insertMutations(domainMutations.map { it.toEntity() })
            } else {
                mutationDao.insertMutations(DatabaseInitializer.seedMutations)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            mutationDao.insertMutations(DatabaseInitializer.seedMutations)
        }
    }

    suspend fun insertMutation(mutation: Mutation) {
        mutationDao.insertMutation(mutation.toEntity())
        try {
            SupabaseClient.apiService.createSavingsLedgerEntry(
                SavingsLedgerDto(
                    id = mutation.id,
                    wargaId = mutation.userId,
                    txType = if (mutation.type == MutationType.SETOR_SAMPAH) "credit" else "debit",
                    amountRp = mutation.amount,
                    balanceBeforeRp = 0.0,
                    balanceAfterRp = mutation.amount,
                    description = mutation.description
                )
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun updateMutationStatus(id: String, status: MutationStatus) {
        mutationDao.updateMutationStatus(id, status)
    }
}
