package com.example.myapplication.data.model

data class AuditLog(
    val id: String,
    val timestamp: Long = System.currentTimeMillis(),
    val actorName: String,
    val actorRole: UserRole,
    val action: String,
    val details: String,
    val status: String = "SUCCESS" // SUCCESS, WARNING, INFO
)
