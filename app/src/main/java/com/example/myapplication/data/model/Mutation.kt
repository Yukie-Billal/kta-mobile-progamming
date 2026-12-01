package com.example.myapplication.data.model

enum class MutationType(val label: String) {
    SETOR_SAMPAH("Setor Sampah"),
    TARIK_SALDO("Penarikan Saldo")
}

enum class MutationStatus(val label: String) {
    PENDING("Menunggu Persetujuan"),
    APPROVED("Disetujui"),
    REJECTED("Ditolak"),
    COMPLETED("Selesai")
}

data class Mutation(
    val id: String,
    val userId: String,
    val userName: String,
    val type: MutationType,
    val amount: Double,
    val timestamp: Long = System.currentTimeMillis(),
    val status: MutationStatus = MutationStatus.COMPLETED,
    val description: String,
    val rwUnitId: String,
    val withdrawalId: String? = null
)
