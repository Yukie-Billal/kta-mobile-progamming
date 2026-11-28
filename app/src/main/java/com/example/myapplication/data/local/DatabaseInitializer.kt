package com.example.myapplication.data.local

import com.example.myapplication.data.local.entities.AuditLogEntity
import com.example.myapplication.data.local.entities.InventoryEntity
import com.example.myapplication.data.local.entities.MutationEntity
import com.example.myapplication.data.local.entities.PickupRequestEntity
import com.example.myapplication.data.local.entities.RwUnitEntity
import com.example.myapplication.data.local.entities.UserEntity
import com.example.myapplication.data.local.entities.WasteItemEntity
import com.example.myapplication.data.model.MutationStatus
import com.example.myapplication.data.model.MutationType
import com.example.myapplication.data.model.PickupStatus
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.remote.PickupRequestDto
import com.example.myapplication.data.remote.ProfileDto
import com.example.myapplication.data.remote.SavingsLedgerDto
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.remote.WasteCategoryDto
import java.util.UUID

object DatabaseInitializer {

    // Valid UUID strings matching PostgreSQL UUID type requirement
    val WARGA_1_UUID = "a0eebc99-9c0b-4ef8-bb6d-6bb9bd380a11"
    val WARGA_2_UUID = "b0eebc99-9c0b-4ef8-bb6d-6bb9bd380a22"
    val COURIER_UUID = "c0eebc99-9c0b-4ef8-bb6d-6bb9bd380a33"
    val ADMIN_GUDANG_UUID = "d0eebc99-9c0b-4ef8-bb6d-6bb9bd380a44"
    val SUPER_ADMIN_UUID = "e0eebc99-9c0b-4ef8-bb6d-6bb9bd380a55"

    // Server Seeder: Pushes initial data directly to Supabase PostgreSQL Database Tables
    suspend fun seedSupabaseServer() {
        try {
            // 1. Seed waste_categories
            val categories = SupabaseClient.apiService.getWasteCategories()
            if (categories.isEmpty()) {
                val seedCategories = listOf(
                    WasteCategoryDto(code = "PLASTIK-PET", name = "Botol Plastik PET Bersih", categoryGroup = "Plastik", pricePerKg = 4500.0, factoryPricePerKg = 5500.0, currentStockKg = 450.0, maxCapacityKg = 1000.0),
                    WasteCategoryDto(code = "PLASTIK-HDPE", name = "Plastik Keras / Tutup Botol (HDPE)", categoryGroup = "Plastik", pricePerKg = 3200.0, factoryPricePerKg = 4200.0, currentStockKg = 300.0, maxCapacityKg = 800.0),
                    WasteCategoryDto(code = "KERTAS-KARDUS", name = "Kardus / Karton Cokelat", categoryGroup = "Kertas", pricePerKg = 2500.0, factoryPricePerKg = 3300.0, currentStockKg = 650.0, maxCapacityKg = 1200.0),
                    WasteCategoryDto(code = "LOGAM-ALUM", name = "Kaleng Aluminium (Minuman)", categoryGroup = "Logam", pricePerKg = 14000.0, factoryPricePerKg = 17000.0, currentStockKg = 180.0, maxCapacityKg = 500.0),
                    WasteCategoryDto(code = "KACA-BOTOL", name = "Kaca & Botol Kecap", categoryGroup = "Kaca", pricePerKg = 1200.0, factoryPricePerKg = 1800.0, currentStockKg = 220.0, maxCapacityKg = 600.0),
                    WasteCategoryDto(code = "MINYAK-JELANTAH", name = "Minyak Jelantah", categoryGroup = "Minyak", pricePerKg = 7500.0, factoryPricePerKg = 9500.0, currentStockKg = 100.0, maxCapacityKg = 500.0, unit = "L")
                )
                seedCategories.forEach { SupabaseClient.apiService.createWasteCategory(it) }
            }

            // 2. Seed profiles
            val profiles = SupabaseClient.apiService.getProfiles()
            if (profiles.isEmpty()) {
                val seedProfiles = listOf(
                    ProfileDto(id = WARGA_1_UUID, fullName = "Asep Sunandar", phoneNumber = "081234567890", role = "warga", rwUnit = "rw_05_sukajadi", address = "Jl. Sukajadi No. 123, RT 02/RW 05, Bandung", currentBalance = 383000.0),
                    ProfileDto(id = WARGA_2_UUID, fullName = "Siti Rahmawati", phoneNumber = "082198765432", role = "warga", rwUnit = "rw_01_coblong", address = "Jl. Dipatiukur No. 45, RT 01/RW 01, Coblong", currentBalance = 213000.0),
                    ProfileDto(id = COURIER_UUID, fullName = "Budi Santoso", phoneNumber = "085711223344", role = "petugas", rwUnit = "rw_05_sukajadi", address = "Jl. Pasteur No. 10, Bandung", currentBalance = 0.0),
                    ProfileDto(id = ADMIN_GUDANG_UUID, fullName = "Kang Jaka", phoneNumber = "081900112233", role = "admin", rwUnit = "rw_05_sukajadi", address = "Gudang BSB Pusat, Jl. Soekarno Hatta", currentBalance = 0.0),
                    ProfileDto(id = SUPER_ADMIN_UUID, fullName = "Ibu Ratna", phoneNumber = "081122334455", role = "super_admin", rwUnit = "rw_05_sukajadi", address = "Kantor Pusat BSB Bandung Raya", currentBalance = 0.0)
                )
                seedProfiles.forEach { SupabaseClient.apiService.createProfile(it) }
            }

            // 3. Seed pickup_requests
            val pickups = SupabaseClient.apiService.getPickupRequests()
            if (pickups.isEmpty()) {
                val seedPickups = listOf(
                    PickupRequestDto(wargaId = WARGA_1_UUID, scheduledDate = "Hari ini, 14:00", pickupAddress = "Jl. Sukajadi No. 123, RT 02/RW 05", notes = "PET Bening (4 kg), Kardus (6 kg)", status = "pending", totalEstimatedWeightKg = 10.0),
                    PickupRequestDto(wargaId = WARGA_2_UUID, petugasId = COURIER_UUID, scheduledDate = "Besok, 09:00", pickupAddress = "Jl. Dipatiukur No. 45, RT 01/RW 01", notes = "Kaleng Aluminium (2.5 kg), HDPE (3 kg)", status = "assigned", totalEstimatedWeightKg = 5.5),
                    PickupRequestDto(wargaId = WARGA_1_UUID, petugasId = COURIER_UUID, scheduledDate = "Kemarin, 10:00", pickupAddress = "Jl. Sukajadi No. 123, RT 02/RW 05", notes = "PET (8 kg), Kardus (12 kg)", status = "completed", totalEstimatedWeightKg = 20.0, totalActualWeightKg = 21.5, totalEarnedRp = 66000.0)
                )
                seedPickups.forEach { SupabaseClient.apiService.createPickupRequest(it) }
            }

            // 4. Seed savings_ledger
            val ledger = SupabaseClient.apiService.getSavingsLedger()
            if (ledger.isEmpty()) {
                val seedLedger = listOf(
                    SavingsLedgerDto(wargaId = WARGA_1_UUID, txType = "credit", amountRp = 66000.0, balanceBeforeRp = 317000.0, balanceAfterRp = 383000.0, description = "Setor Sampah (21.5 kg)"),
                    SavingsLedgerDto(wargaId = WARGA_1_UUID, txType = "credit", amountRp = 284000.0, balanceBeforeRp = 33000.0, balanceAfterRp = 317000.0, description = "Setor Sampah Akhir Bulan"),
                    SavingsLedgerDto(wargaId = WARGA_2_UUID, txType = "debit", amountRp = 50000.0, balanceBeforeRp = 263000.0, balanceAfterRp = 213000.0, description = "Penarikan Tunai ke Rekening BCA")
                )
                seedLedger.forEach { SupabaseClient.apiService.createSavingsLedgerEntry(it) }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    val seedUsers = listOf(
        UserEntity(
            id = WARGA_1_UUID,
            name = "Asep Sunandar",
            email = "asep@bsb.id",
            phone = "081234567890",
            role = UserRole.WARGA,
            rwUnitId = "rw_05_sukajadi",
            address = "Jl. Sukajadi No. 123, RT 02/RW 05, Bandung",
            balance = 383000.0,
            totalWasteKg = 52.5
        ),
        UserEntity(
            id = WARGA_2_UUID,
            name = "Siti Rahmawati",
            email = "siti@bsb.id",
            phone = "082198765432",
            role = UserRole.WARGA,
            rwUnitId = "rw_01_coblong",
            address = "Jl. Dipatiukur No. 45, RT 01/RW 01, Coblong",
            balance = 213000.0,
            totalWasteKg = 21.0
        ),
        UserEntity(
            id = COURIER_UUID,
            name = "Budi Santoso",
            email = "budi.courier@bsb.id",
            phone = "085711223344",
            role = UserRole.PETUGAS_LAPANGAN,
            rwUnitId = "rw_05_sukajadi",
            address = "Jl. Pasteur No. 10, Bandung",
            balance = 0.0,
            totalWasteKg = 0.0
        ),
        UserEntity(
            id = ADMIN_GUDANG_UUID,
            name = "Kang Jaka",
            email = "jaka.gudang@bsb.id",
            phone = "081900112233",
            role = UserRole.ADMIN_GUDANG,
            rwUnitId = "rw_05_sukajadi",
            address = "Gudang BSB Pusat, Jl. Soekarno Hatta",
            balance = 0.0,
            totalWasteKg = 0.0
        ),
        UserEntity(
            id = SUPER_ADMIN_UUID,
            name = "Ibu Ratna",
            email = "ratna.admin@bsb.id",
            phone = "081122334455",
            role = UserRole.SUPER_ADMIN,
            rwUnitId = "rw_05_sukajadi",
            address = "Kantor Pusat BSB Bandung Raya",
            balance = 0.0,
            totalWasteKg = 0.0
        )
    )

    val seedRwUnits = listOf(
        RwUnitEntity(
            id = "rw_05_sukajadi",
            rwName = "RW 05 Sukajadi",
            kelurahan = "Pasteur",
            kecamatan = "Sukajadi",
            city = "Kota Bandung",
            activeResidents = 142,
            assignedCourier = "Budi Santoso"
        ),
        RwUnitEntity(
            id = "rw_01_coblong",
            rwName = "RW 01 Coblong",
            kelurahan = "Lebak Siliwangi",
            kecamatan = "Coblong",
            city = "Kota Bandung",
            activeResidents = 98,
            assignedCourier = "Budi Santoso"
        ),
        RwUnitEntity(
            id = "rw_03_lengkong",
            rwName = "RW 03 Lengkong",
            kelurahan = "Malabar",
            kecamatan = "Lengkong",
            city = "Kota Bandung",
            activeResidents = 76,
            assignedCourier = "Deni Kurnia"
        ),
        RwUnitEntity(
            id = "rw_08_cicendo",
            rwName = "RW 08 Cicendo",
            kelurahan = "Arjuna",
            kecamatan = "Cicendo",
            city = "Kota Bandung",
            activeResidents = 110,
            assignedCourier = "Deni Kurnia"
        ),
        RwUnitEntity(
            id = "rw_12_bojonagara",
            rwName = "RW 12 Bojonagara",
            kelurahan = "Sarijadi",
            kecamatan = "Sukasari",
            city = "Kota Bandung",
            activeResidents = 85,
            assignedCourier = "Belum Diatur"
        )
    )

    val seedWasteItems = listOf(
        WasteItemEntity(
            id = "w_1",
            name = "Botol Plastik PET Bersih",
            category = "Plastik",
            pricePerKg = 4500.0,
            unit = "kg",
            description = "Botol air mineral bening (Aqua, Le Minerale) tanpa tutup.",
            isAccepting = true
        ),
        WasteItemEntity(
            id = "w_2",
            name = "Plastik HDPE / Campur",
            category = "Plastik",
            pricePerKg = 3200.0,
            unit = "kg",
            description = "Botol shampoo, jerigen, dan tutup botol plastik keras.",
            isAccepting = true
        ),
        WasteItemEntity(
            id = "w_3",
            name = "Kardus & Karton",
            category = "Kertas",
            pricePerKg = 2500.0,
            unit = "kg",
            description = "Kardus tebal, box paket ecommerce, dan duplex bersih.",
            isAccepting = true
        ),
        WasteItemEntity(
            id = "w_4",
            name = "Kaleng Aluminium",
            category = "Logam",
            pricePerKg = 14000.0,
            unit = "kg",
            description = "Kaleng minuman ringan aluminium tanpa sisa cairan.",
            isAccepting = true
        ),
        WasteItemEntity(
            id = "w_5",
            name = "Kaca & Botol Kecap",
            category = "Kaca",
            pricePerKg = 1200.0,
            unit = "kg",
            description = "Botol sirup, kecap, dan pecahan kaca bersih utuh.",
            isAccepting = true
        ),
        WasteItemEntity(
            id = "w_6",
            name = "Minyak Jelantah",
            category = "Minyak",
            pricePerKg = 7500.0,
            unit = "L",
            description = "Minyak goreng bekas pakai dalam jerigen/wadah tertutup.",
            isAccepting = true
        )
    )

    val seedPickupRequests = listOf(
        PickupRequestEntity(
            id = "p_101",
            residentId = WARGA_1_UUID,
            residentName = "Asep Sunandar",
            residentPhone = "081234567890",
            address = "Jl. Sukajadi No. 123, RT 02/RW 05",
            rwUnitId = "rw_05_sukajadi",
            wasteTypeSummary = "PET Bening (4 kg), Kardus (6 kg)",
            estimatedWeightKg = 10.0,
            actualWeightKg = null,
            totalEarnings = null,
            status = PickupStatus.PENDING,
            assignedCourierId = null,
            assignedCourierName = null,
            scheduledDate = "Hari ini, 14:00",
            createdAt = System.currentTimeMillis() - 3600000L,
            notes = "Tolong telepon sebelum sampai ke rumah."
        ),
        PickupRequestEntity(
            id = "p_102",
            residentId = WARGA_2_UUID,
            residentName = "Siti Rahmawati",
            residentPhone = "082198765432",
            address = "Jl. Dipatiukur No. 45, RT 01/RW 01",
            rwUnitId = "rw_01_coblong",
            wasteTypeSummary = "Kaleng Aluminium (2.5 kg), HDPE (3 kg)",
            estimatedWeightKg = 5.5,
            actualWeightKg = null,
            totalEarnings = null,
            status = PickupStatus.ASSIGNED,
            assignedCourierId = COURIER_UUID,
            assignedCourierName = "Budi Santoso",
            scheduledDate = "Besok, 09:00",
            createdAt = System.currentTimeMillis() - 7200000L,
            notes = "Sampah disiapkan di depan teras."
        ),
        PickupRequestEntity(
            id = "p_100",
            residentId = WARGA_1_UUID,
            residentName = "Asep Sunandar",
            residentPhone = "081234567890",
            address = "Jl. Sukajadi No. 123, RT 02/RW 05",
            rwUnitId = "rw_05_sukajadi",
            wasteTypeSummary = "PET (8 kg), Kardus (12 kg)",
            estimatedWeightKg = 20.0,
            actualWeightKg = 21.5,
            totalEarnings = 66000.0,
            status = PickupStatus.COMPLETED,
            assignedCourierId = COURIER_UUID,
            assignedCourierName = "Budi Santoso",
            scheduledDate = "Kemarin, 10:00",
            createdAt = System.currentTimeMillis() - (86400000L * 2),
            completedAt = System.currentTimeMillis() - 86400000L,
            notes = "Penjemputan lancar, timbangan valid."
        )
    )

    val seedMutations = listOf(
        MutationEntity(
            id = "m_1",
            userId = WARGA_1_UUID,
            userName = "Asep Sunandar",
            type = MutationType.SETOR_SAMPAH,
            amount = 66000.0,
            timestamp = System.currentTimeMillis() - 86400000L,
            status = MutationStatus.COMPLETED,
            description = "Setor Sampah (21.5 kg)",
            rwUnitId = "rw_05_sukajadi"
        ),
        MutationEntity(
            id = "m_2",
            userId = WARGA_1_UUID,
            userName = "Asep Sunandar",
            type = MutationType.SETOR_SAMPAH,
            amount = 284000.0,
            timestamp = System.currentTimeMillis() - (86400000L * 5),
            status = MutationStatus.COMPLETED,
            description = "Setor Sampah Akhir Bulan",
            rwUnitId = "rw_05_sukajadi"
        ),
        MutationEntity(
            id = "m_3",
            userId = WARGA_2_UUID,
            userName = "Siti Rahmawati",
            type = MutationType.TARIK_SALDO,
            amount = 50000.0,
            timestamp = System.currentTimeMillis() - 43200000L,
            status = MutationStatus.PENDING,
            description = "Penarikan Tunai ke Rekening BCA",
            rwUnitId = "rw_01_coblong"
        )
    )

    val seedInventory = listOf(
        InventoryEntity(
            id = "inv_1",
            categoryName = "Plastik PET",
            currentStockKg = 450.0,
            maxCapacityKg = 1000.0,
            unit = "kg",
            lastUpdated = System.currentTimeMillis()
        ),
        InventoryEntity(
            id = "inv_2",
            categoryName = "Plastik HDPE",
            currentStockKg = 300.0,
            maxCapacityKg = 800.0,
            unit = "kg",
            lastUpdated = System.currentTimeMillis()
        ),
        InventoryEntity(
            id = "inv_3",
            categoryName = "Kardus & Karton",
            currentStockKg = 650.0,
            maxCapacityKg = 1200.0,
            unit = "kg",
            lastUpdated = System.currentTimeMillis()
        ),
        InventoryEntity(
            id = "inv_4",
            categoryName = "Logam Aluminium",
            currentStockKg = 180.0,
            maxCapacityKg = 500.0,
            unit = "kg",
            lastUpdated = System.currentTimeMillis()
        ),
        InventoryEntity(
            id = "inv_5",
            categoryName = "Kaca & Botol",
            currentStockKg = 220.0,
            maxCapacityKg = 600.0,
            unit = "kg",
            lastUpdated = System.currentTimeMillis()
        )
    )

    val seedAuditLogs = listOf(
        AuditLogEntity(
            id = "log_1",
            timestamp = System.currentTimeMillis() - 86400000L,
            actorName = "System Init",
            actorRole = UserRole.SUPER_ADMIN,
            action = "DATABASE_INIT",
            details = "Database Bank Sampah Bersinar diinisialisasi dengan data awal Bandung Raya",
            status = "INFO"
        ),
        AuditLogEntity(
            id = "log_2",
            timestamp = System.currentTimeMillis() - 43200000L,
            actorName = "Kang Jaka",
            actorRole = UserRole.ADMIN_GUDANG,
            action = "UPDATE_PRICE",
            details = "Diperbarui harga PET Bening dari Rp 4.200 ke Rp 4.500/kg",
            status = "SUCCESS"
        ),
        AuditLogEntity(
            id = "log_3",
            timestamp = System.currentTimeMillis() - 3600000L,
            actorName = "Budi Santoso",
            actorRole = UserRole.PETUGAS_LAPANGAN,
            action = "COMPLETE_PICKUP",
            details = "Selesai penjemputan p_100 untuk Warga Asep Sunandar (21.5 kg)",
            status = "SUCCESS"
        )
    )
}
