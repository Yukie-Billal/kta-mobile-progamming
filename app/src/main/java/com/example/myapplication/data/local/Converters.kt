package com.example.myapplication.data.local

import androidx.room.TypeConverter
import com.example.myapplication.data.model.MutationStatus
import com.example.myapplication.data.model.MutationType
import com.example.myapplication.data.model.PickupStatus
import com.example.myapplication.data.model.UserRole

class Converters {
    @TypeConverter
    fun fromUserRole(value: UserRole): String = value.name

    @TypeConverter
    fun toUserRole(value: String): UserRole = try {
        UserRole.valueOf(value)
    } catch (e: Exception) {
        UserRole.WARGA
    }

    @TypeConverter
    fun fromPickupStatus(value: PickupStatus): String = value.name

    @TypeConverter
    fun toPickupStatus(value: String): PickupStatus = try {
        PickupStatus.valueOf(value)
    } catch (e: Exception) {
        PickupStatus.PENDING
    }

    @TypeConverter
    fun fromMutationType(value: MutationType): String = value.name

    @TypeConverter
    fun toMutationType(value: String): MutationType = try {
        MutationType.valueOf(value)
    } catch (e: Exception) {
        MutationType.SETOR_SAMPAH
    }

    @TypeConverter
    fun fromMutationStatus(value: MutationStatus): String = value.name

    @TypeConverter
    fun toMutationStatus(value: String): MutationStatus = try {
        MutationStatus.valueOf(value)
    } catch (e: Exception) {
        MutationStatus.COMPLETED
    }
}
