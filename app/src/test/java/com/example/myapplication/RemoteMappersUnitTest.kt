package com.example.myapplication

import com.example.myapplication.data.model.MutationStatus
import com.example.myapplication.data.model.MutationType
import com.example.myapplication.data.model.PickupStatus
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.remote.AuditLogDto
import com.example.myapplication.data.remote.PickupRequestDto
import com.example.myapplication.data.remote.ProfileDto
import com.example.myapplication.data.remote.ProfileEmbedDto
import com.example.myapplication.data.remote.ProfileRwEmbedDto
import com.example.myapplication.data.remote.RemoteMappers
import com.example.myapplication.data.remote.RemoteMappers.toDomain
import com.example.myapplication.data.remote.RwUnitDto
import com.example.myapplication.data.remote.SavingsLedgerDto
import com.example.myapplication.data.remote.WasteCategoryDto
import com.example.myapplication.data.remote.WithdrawalRequestDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteMappersUnitTest {

    @Test
    fun profileDto_toDomain_mapsAllRolesAndRwEmbed() {
        val dto = ProfileDto(
            id = "u-1",
            fullName = "Siti Aminah",
            phoneNumber = "08123456789",
            role = "petugas",
            rwUnitId = "rw-uuid-1",
            address = "Jl. Pasteur No. 1",
            currentBalance = 125000.0,
            totalWasteKg = 34.5,
            rwUnits = ProfileRwEmbedDto(code = "rw_05_sukajadi", name = "RW 05 Sukajadi")
        )

        val user = dto.toDomain("siti@bsb.id")
        assertEquals("u-1", user.id)
        assertEquals("Siti Aminah", user.name)
        assertEquals("siti@bsb.id", user.email)
        assertEquals(UserRole.PETUGAS_LAPANGAN, user.role)
        assertEquals("rw-uuid-1", user.rwUnitId)
        assertEquals("RW 05 Sukajadi", user.rwUnitName)
        assertEquals(125000.0, user.balance, 0.001)
        assertEquals(34.5, user.totalWasteKg, 0.001)

        assertEquals(UserRole.ADMIN_GUDANG, RemoteMappers.parseRoleFromDb("admin"))
        assertEquals(UserRole.SUPER_ADMIN, RemoteMappers.parseRoleFromDb("super_admin"))
        assertEquals(UserRole.WARGA, RemoteMappers.parseRoleFromDb("unknown"))
    }

    @Test
    fun wasteCategoryDto_toDomain_mapsFactoryPriceAndStock() {
        val dto = WasteCategoryDto(
            id = "cat-1",
            code = "PLASTIK-PET",
            name = "Botol PET",
            categoryGroup = "Plastik",
            pricePerKg = 4500.0,
            factoryPricePerKg = 5800.0,
            unit = "kg",
            currentStockKg = 120.5,
            maxCapacityKg = 1000.0,
            isActive = true
        )

        val item = dto.toDomain()
        assertEquals("cat-1", item.id)
        assertEquals("PLASTIK-PET", item.code)
        assertEquals(4500.0, item.pricePerKg, 0.001)
        assertEquals(5800.0, item.factoryPricePerKg, 0.001)
        assertEquals(120.5, item.currentStockKg, 0.001)
        assertEquals(1000.0, item.maxCapacityKg, 0.001)
    }

    @Test
    fun pickupRequestDto_toDomain_usesEmbeddedProfilesAndSchedule() {
        val dto = PickupRequestDto(
            id = "p-1",
            wargaId = "w-1",
            petugasId = "c-1",
            scheduledAt = "2026-12-01T07:00:00Z",
            timeSlot = "Hari ini, 14:00 - 16:00 WIB",
            pickupAddress = "Jl. Sukajadi 10",
            notes = "PET 4 kg",
            status = "assigned",
            totalEstimatedWeightKg = 4.0,
            totalActualWeightKg = 0.0,
            totalEarnedRp = 0.0,
            createdAt = "2026-12-01T01:00:00Z",
            warga = ProfileEmbedDto(
                fullName = "Andi Pratama",
                phoneNumber = "081999888777",
                rwUnitId = "rw-1",
                rwUnits = ProfileRwEmbedDto(code = "rw_05", name = "RW 05 Sukajadi")
            ),
            petugas = ProfileEmbedDto(fullName = "Budi Kurir")
        )

        val pickup = dto.toDomain()
        assertEquals("Andi Pratama", pickup.residentName)
        assertEquals("081999888777", pickup.residentPhone)
        assertEquals("rw-1", pickup.rwUnitId)
        assertEquals("RW 05 Sukajadi", pickup.rwUnitName)
        assertEquals("Budi Kurir", pickup.assignedCourierName)
        assertEquals(PickupStatus.ASSIGNED, pickup.status)
        assertEquals("2026-12-01T07:00:00Z", pickup.scheduledAt)
        assertEquals("Hari ini, 14:00 - 16:00 WIB", pickup.timeSlot)
        assertNull(pickup.actualWeightKg)
        assertNull(pickup.totalEarnings)
    }

    @Test
    fun savingsLedgerAndWithdrawalDtos_toDomain_mapCorrectly() {
        val creditDto = SavingsLedgerDto(
            id = "led-1",
            wargaId = "w-1",
            pickupId = "p-1",
            txType = "credit",
            amountRp = 45000.0,
            balanceBeforeRp = 0.0,
            balanceAfterRp = 45000.0,
            description = "Setor Sampah (10 kg)",
            createdAt = "2026-12-01T05:00:00.123456+00:00",
            warga = ProfileEmbedDto(fullName = "Andi", rwUnitId = "rw-1")
        ).toDomain()

        assertEquals(MutationType.SETOR_SAMPAH, creditDto.type)
        assertEquals(MutationStatus.COMPLETED, creditDto.status)
        assertEquals(45000.0, creditDto.amount, 0.001)
        assertTrue(creditDto.timestamp > 0L)

        val pendingWd = WithdrawalRequestDto(
            id = "wd-1",
            wargaId = "w-1",
            amountRp = 20000.0,
            destination = "BCA: 123456",
            status = "pending",
            createdAt = "2026-12-01T06:00:00Z",
            warga = ProfileEmbedDto(fullName = "Andi", rwUnitId = "rw-1")
        ).toDomain()

        assertEquals("wd_wd-1", pendingWd.id)
        assertEquals("wd-1", pendingWd.withdrawalId)
        assertEquals(MutationType.TARIK_SALDO, pendingWd.type)
        assertEquals(MutationStatus.PENDING, pendingWd.status)
        assertTrue(pendingWd.description.contains("BCA: 123456"))
    }

    @Test
    fun rwUnitAndAuditLogDtos_toDomain_mapFields() {
        val rw = RwUnitDto(
            id = "rw-1",
            code = "rw_05_sukajadi",
            name = "RW 05 Sukajadi",
            kelurahan = "Pasteur",
            kecamatan = "Sukajadi",
            city = "Kota Bandung",
            assignedCourierName = "Budi"
        ).toDomain()
        assertEquals("rw-1", rw.id)
        assertEquals("rw_05_sukajadi", rw.code)
        assertEquals("Budi", rw.assignedCourier)

        val audit = AuditLogDto(
            id = "a-1",
            actorName = "Admin",
            actorRole = "admin",
            action = "APPROVE_WITHDRAWAL",
            details = "Disetujui",
            status = "SUCCESS",
            createdAt = "2026-12-01T07:00:00Z"
        ).toDomain()
        assertEquals(UserRole.ADMIN_GUDANG, audit.actorRole)
        assertEquals("APPROVE_WITHDRAWAL", audit.action)
    }

    @Test
    fun parseIsoTimestamp_normalizesMicrosecondsMillisecondsZAndOffsets() {
        val micro = RemoteMappers.parseIsoTimestamp("2026-11-30T06:23:24.718452+00:00")
        val milli = RemoteMappers.parseIsoTimestamp("2026-11-30T06:23:24.718+00:00")
        assertEquals(milli, micro)

        val oneDigit = RemoteMappers.parseIsoTimestamp("2026-11-30T06:23:24.7+00:00")
        val threeDigits = RemoteMappers.parseIsoTimestamp("2026-11-30T06:23:24.700+00:00")
        assertEquals(threeDigits, oneDigit)

        val noFractionOffset = RemoteMappers.parseIsoTimestamp("2026-11-30T06:23:24+00:00")
        val noFractionZ = RemoteMappers.parseIsoTimestamp("2026-11-30T06:23:24Z")
        assertEquals(noFractionZ, noFractionOffset)

        val zMicro = RemoteMappers.parseIsoTimestamp("2026-11-30T06:23:24.718452Z")
        assertEquals(milli, zMicro)

        val plusSeven = RemoteMappers.parseIsoTimestamp("2026-11-30T13:23:24.718+07:00")
        assertEquals(milli, plusSeven)
    }

    @Test
    fun parseIsoTimestamp_preservesOrderAcrossOneSecondBoundaryWithMicroseconds() {
        val older = SavingsLedgerDto(
            id = "m-1",
            wargaId = "w-1",
            txType = "credit",
            amountRp = 10000.0,
            balanceBeforeRp = 0.0,
            balanceAfterRp = 10000.0,
            description = "Mutasi 1",
            createdAt = "2026-11-30T06:23:24.990123+00:00"
        ).toDomain()

        val newer = SavingsLedgerDto(
            id = "m-2",
            wargaId = "w-1",
            txType = "debit",
            amountRp = 5000.0,
            balanceBeforeRp = 10000.0,
            balanceAfterRp = 5000.0,
            description = "Mutasi 2",
            createdAt = "2026-11-30T06:23:25.100456+00:00"
        ).toDomain()

        assertTrue(newer.timestamp > older.timestamp)
        val sorted = listOf(older, newer).sortedByDescending { it.timestamp }
        assertEquals("m-2", sorted.first().id)
        assertEquals("m-1", sorted.last().id)
    }

    @Test
    fun pickupRequestDto_toDomain_mapsAllStatuses() {
        fun dtoWithStatus(s: String) = PickupRequestDto(
            id = "p-$s",
            wargaId = "w-1",
            pickupAddress = "Jl. Test",
            status = s
        ).toDomain().status

        assertEquals(PickupStatus.ASSIGNED, dtoWithStatus("scheduled"))
        assertEquals(PickupStatus.ASSIGNED, dtoWithStatus("assigned"))
        assertEquals(PickupStatus.IN_PROGRESS, dtoWithStatus("in_progress"))
        assertEquals(PickupStatus.CANCELLED, dtoWithStatus("cancelled"))
        assertEquals(PickupStatus.COMPLETED, dtoWithStatus("completed"))
        assertEquals(PickupStatus.PENDING, dtoWithStatus("pending"))
    }
}
