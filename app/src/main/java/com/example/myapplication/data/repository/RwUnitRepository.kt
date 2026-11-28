package com.example.myapplication.data.repository

import com.example.myapplication.data.local.dao.RwUnitDao
import com.example.myapplication.data.local.entities.toDomainModel
import com.example.myapplication.data.local.entities.toEntity
import com.example.myapplication.data.model.RwUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RwUnitRepository(private val rwUnitDao: RwUnitDao) {

    fun getAllRwUnits(): Flow<List<RwUnit>> =
        rwUnitDao.getAllRwUnits().map { entities -> entities.map { it.toDomainModel() } }

    suspend fun getRwUnitById(id: String): RwUnit? =
        rwUnitDao.getRwUnitById(id)?.toDomainModel()

    suspend fun insertRwUnit(rwUnit: RwUnit) {
        rwUnitDao.insertRwUnit(rwUnit.toEntity())
    }

    suspend fun updateRwUnit(rwUnit: RwUnit) {
        rwUnitDao.updateRwUnit(rwUnit.toEntity())
    }

    suspend fun deleteRwUnit(id: String) {
        rwUnitDao.deleteRwUnit(id)
    }
}
