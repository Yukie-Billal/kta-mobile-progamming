package com.example.myapplication.data.remote

import com.example.myapplication.data.model.AuditLog
import com.example.myapplication.data.model.Mutation
import com.example.myapplication.data.model.MutationStatus
import com.example.myapplication.data.model.MutationType
import com.example.myapplication.data.model.PickupRequest
import com.example.myapplication.data.model.PickupStatus
import com.example.myapplication.data.model.RwUnit
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.model.WasteItem
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.logging.Logger

object RemoteMappers {

    private val FRACTION_REGEX = Regex("""\.(\d+)""")
    private val logger = Logger.getLogger("RemoteMappers")

    private fun normalizeFraction(iso: String): String =
        FRACTION_REGEX.replace(iso.trim()) { "." + it.groupValues[1].padEnd(3, '0').take(3) }

    fun parseRoleFromDb(role: String?): UserRole = when (role?.lowercase()) {
        "petugas" -> UserRole.PETUGAS_LAPANGAN
        "admin" -> UserRole.ADMIN_GUDANG
        "super_admin" -> UserRole.SUPER_ADMIN
        else -> UserRole.WARGA
    }

    fun roleToDbValue(role: UserRole): String = when (role) {
        UserRole.PETUGAS_LAPANGAN -> "petugas"
        UserRole.ADMIN_GUDANG -> "admin"
        UserRole.SUPER_ADMIN -> "super_admin"
        UserRole.WARGA -> "warga"
    }

    fun parseIsoTimestamp(iso: String?): Long =
        parseIsoTimestampOrNull(iso) ?: System.currentTimeMillis()

    fun parseIsoTimestampOrNull(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        val normalized = normalizeFraction(iso)
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss"
        )
        for (pattern in formats) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                    isLenient = false
                }
                val parsed = sdf.parse(normalized)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        logger.warning("Gagal mem-parse timestamp ISO (panjang=${iso.length})")
        return null
    }

    fun ProfileDto.toDomain(emailFallback: String = ""): User = User(
        id = id,
        name = fullName,
        email = emailFallback,
        phone = phoneNumber.orEmpty(),
        role = parseRoleFromDb(role),
        rwUnitId = rwUnitId.orEmpty(),
        rwUnitName = rwUnits?.name.orEmpty(),
        address = address.orEmpty(),
        balance = currentBalance,
        totalWasteKg = totalWasteKg
    )

    fun RwUnitDto.toDomain(): RwUnit = RwUnit(
        id = id ?: code,
        code = code,
        rwName = name,
        kelurahan = kelurahan,
        kecamatan = kecamatan,
        city = city,
        assignedCourierId = assignedCourierId,
        assignedCourier = assignedCourierName ?: "Belum Diatur",
        isActive = isActive
    )

    fun WasteCategoryDto.toDomain(): WasteItem = WasteItem(
        id = id ?: code,
        code = code,
        name = name,
        category = categoryGroup,
        pricePerKg = pricePerKg,
        factoryPricePerKg = factoryPricePerKg,
        unit = unit,
        currentStockKg = currentStockKg,
        maxCapacityKg = maxCapacityKg,
        description = "Kategori: $categoryGroup ($code)",
        isAccepting = isActive
    )

    fun PickupRequestDto.toDomain(): PickupRequest {
        val domainStatus = when (status.lowercase()) {
            "scheduled", "assigned" -> PickupStatus.ASSIGNED
            "in_progress", "picked_up" -> PickupStatus.IN_PROGRESS
            "completed" -> PickupStatus.COMPLETED
            "cancelled" -> PickupStatus.CANCELLED
            else -> PickupStatus.PENDING
        }
        return PickupRequest(
            id = id ?: UUID.randomUUID().toString(),
            residentId = wargaId,
            residentName = warga?.fullName ?: "Warga",
            residentPhone = warga?.phoneNumber.orEmpty(),
            address = pickupAddress,
            rwUnitId = warga?.rwUnitId.orEmpty(),
            rwUnitName = warga?.rwUnits?.name.orEmpty(),
            wasteTypeSummary = notes ?: "Sampah Terpilah",
            estimatedWeightKg = totalEstimatedWeightKg,
            actualWeightKg = if (totalActualWeightKg > 0) totalActualWeightKg else null,
            totalEarnings = if (totalEarnedRp > 0) totalEarnedRp else null,
            status = domainStatus,
            assignedCourierId = petugasId,
            assignedCourierName = petugas?.fullName ?: if (petugasId != null) "Kurir Ditugaskan" else null,
            scheduledAt = scheduledAt.orEmpty(),
            timeSlot = timeSlot,
            createdAt = parseIsoTimestamp(createdAt),
            completedAt = completedAt?.let { parseIsoTimestamp(it) },
            notes = notes
        )
    }

    fun SavingsLedgerDto.toDomain(): Mutation {
        val isCredit = txType.equals("credit", ignoreCase = true)
        return Mutation(
            id = id ?: UUID.randomUUID().toString(),
            userId = wargaId,
            userName = warga?.fullName ?: "Warga",
            type = if (isCredit) MutationType.SETOR_SAMPAH else MutationType.TARIK_SALDO,
            amount = amountRp,
            timestamp = parseIsoTimestamp(createdAt),
            status = if (isCredit) MutationStatus.COMPLETED else MutationStatus.APPROVED,
            description = description,
            rwUnitId = warga?.rwUnitId.orEmpty(),
            withdrawalId = null
        )
    }

    fun WithdrawalRequestDto.toDomain(): Mutation {
        val reqId = id ?: UUID.randomUUID().toString()
        val domainStatus = when (status.lowercase()) {
            "approved" -> MutationStatus.APPROVED
            "rejected" -> MutationStatus.REJECTED
            else -> MutationStatus.PENDING
        }
        val extraReason = if (domainStatus == MutationStatus.REJECTED && !rejectionReason.isNullOrBlank()) {
            " - Alasan: $rejectionReason"
        } else {
            ""
        }
        return Mutation(
            id = "wd_$reqId",
            userId = wargaId,
            userName = warga?.fullName ?: "Warga",
            type = MutationType.TARIK_SALDO,
            amount = amountRp,
            timestamp = parseIsoTimestamp(createdAt),
            status = domainStatus,
            description = "Penarikan Saldo ($destination)$extraReason",
            rwUnitId = warga?.rwUnitId.orEmpty(),
            withdrawalId = reqId
        )
    }

    fun AuditLogDto.toDomain(): AuditLog = AuditLog(
        id = id ?: UUID.randomUUID().toString(),
        timestamp = parseIsoTimestamp(createdAt),
        actorName = actorName,
        actorRole = parseRoleFromDb(actorRole),
        action = action,
        details = details,
        status = status
    )
}
