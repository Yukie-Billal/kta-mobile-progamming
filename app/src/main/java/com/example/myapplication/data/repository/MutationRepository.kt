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
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

class MutationRepository(private val mutationDao: MutationDao) {

    fun getAllMutations(): Flow<List<Mutation>> =
        mutationDao.getAllMutations().map { entities -> entities.map { it.toDomainModel() } }

    fun getMutationsByUser(userId: String): Flow<List<Mutation>> =
        mutationDao.getMutationsByUser(userId).map { entities -> entities.map { it.toDomainModel() } }

    fun getMutationsByStatus(status: MutationStatus): Flow<List<Mutation>> =
        mutationDao.getMutationsByStatus(status).map { entities -> entities.map { it.toDomainModel() } }

    private fun parseIsoTimestamp(iso: String?): Long {
        if (iso.isNullOrBlank()) return System.currentTimeMillis()
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss"
        )
        for (pattern in formats) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(iso)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return System.currentTimeMillis()
    }

    private fun isValidUuid(value: String): Boolean {
        return try {
            UUID.fromString(value)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun syncWithSupabase() {
        try {
            val remoteLedger = SupabaseClient.apiService.getSavingsLedger()
            if (remoteLedger.isNotEmpty()) {
                val domainMutations = remoteLedger.map { dto ->
                    val isCredit = dto.txType.equals("credit", ignoreCase = true)
                    val domainType = if (isCredit) MutationType.SETOR_SAMPAH else MutationType.TARIK_SALDO
                    val domainStatus = if (isCredit) MutationStatus.COMPLETED else MutationStatus.APPROVED
                    Mutation(
                        id = dto.id ?: UUID.randomUUID().toString(),
                        userId = dto.wargaId,
                        userName = "Warga (Nasabah RW)",
                        type = domainType,
                        amount = dto.amountRp,
                        timestamp = parseIsoTimestamp(dto.createdAt),
                        status = domainStatus,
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
                    id = if (isValidUuid(mutation.id)) mutation.id else null,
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
