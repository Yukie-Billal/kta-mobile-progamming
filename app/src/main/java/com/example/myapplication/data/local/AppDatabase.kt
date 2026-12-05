package com.example.myapplication.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.myapplication.data.local.dao.AuditLogDao
import com.example.myapplication.data.local.dao.MutationDao
import com.example.myapplication.data.local.dao.PickupDao
import com.example.myapplication.data.local.dao.RwUnitDao
import com.example.myapplication.data.local.dao.UserDao
import com.example.myapplication.data.local.dao.WasteDao
import com.example.myapplication.data.local.entities.AuditLogEntity
import com.example.myapplication.data.local.entities.MutationEntity
import com.example.myapplication.data.local.entities.PickupRequestEntity
import com.example.myapplication.data.local.entities.RwUnitEntity
import com.example.myapplication.data.local.entities.UserEntity
import com.example.myapplication.data.local.entities.WasteItemEntity

@Database(
    entities = [
        UserEntity::class,
        RwUnitEntity::class,
        WasteItemEntity::class,
        PickupRequestEntity::class,
        MutationEntity::class,
        AuditLogEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun userDao(): UserDao
    abstract fun rwUnitDao(): RwUnitDao
    abstract fun wasteDao(): WasteDao
    abstract fun pickupDao(): PickupDao
    abstract fun mutationDao(): MutationDao
    abstract fun auditLogDao(): AuditLogDao

    suspend fun clearUserCache() {
        userDao().clearAll()
        pickupDao().clearAll()
        mutationDao().clearAll()
        auditLogDao().clearAll()
    }

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS inventory")

                db.execSQL("ALTER TABLE users ADD COLUMN rwUnitName TEXT NOT NULL DEFAULT ''")

                db.execSQL("ALTER TABLE waste_catalog ADD COLUMN code TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE waste_catalog ADD COLUMN factoryPricePerKg REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE waste_catalog ADD COLUMN currentStockKg REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE waste_catalog ADD COLUMN maxCapacityKg REAL NOT NULL DEFAULT 1000.0")

                db.execSQL("ALTER TABLE mutations ADD COLUMN withdrawalId TEXT")

                // Recreate cache tables whose columns changed structure cleanly
                db.execSQL("DROP TABLE IF EXISTS rw_units")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS rw_units (
                        id TEXT NOT NULL PRIMARY KEY,
                        code TEXT NOT NULL,
                        rwName TEXT NOT NULL,
                        kelurahan TEXT NOT NULL,
                        kecamatan TEXT NOT NULL,
                        city TEXT NOT NULL,
                        assignedCourierId TEXT,
                        assignedCourier TEXT NOT NULL,
                        isActive INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL("DROP TABLE IF EXISTS pickup_requests")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS pickup_requests (
                        id TEXT NOT NULL PRIMARY KEY,
                        residentId TEXT NOT NULL,
                        residentName TEXT NOT NULL,
                        residentPhone TEXT NOT NULL,
                        address TEXT NOT NULL,
                        rwUnitId TEXT NOT NULL,
                        rwUnitName TEXT NOT NULL,
                        wasteTypeSummary TEXT NOT NULL,
                        estimatedWeightKg REAL NOT NULL,
                        actualWeightKg REAL,
                        totalEarnings REAL,
                        status TEXT NOT NULL,
                        assignedCourierId TEXT,
                        assignedCourierName TEXT,
                        scheduledAt TEXT NOT NULL,
                        timeSlot TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        completedAt INTEGER,
                        notes TEXT
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "bank_sampah_db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
