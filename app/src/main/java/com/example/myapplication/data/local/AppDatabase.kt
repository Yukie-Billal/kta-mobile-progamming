package com.example.myapplication.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.myapplication.data.local.dao.AuditLogDao
import com.example.myapplication.data.local.dao.InventoryDao
import com.example.myapplication.data.local.dao.MutationDao
import com.example.myapplication.data.local.dao.PickupDao
import com.example.myapplication.data.local.dao.RwUnitDao
import com.example.myapplication.data.local.dao.UserDao
import com.example.myapplication.data.local.dao.WasteDao
import com.example.myapplication.data.local.entities.AuditLogEntity
import com.example.myapplication.data.local.entities.InventoryEntity
import com.example.myapplication.data.local.entities.MutationEntity
import com.example.myapplication.data.local.entities.PickupRequestEntity
import com.example.myapplication.data.local.entities.RwUnitEntity
import com.example.myapplication.data.local.entities.UserEntity
import com.example.myapplication.data.local.entities.WasteItemEntity
import com.example.myapplication.data.repository.UserRepository
import com.example.myapplication.data.repository.WasteRepository
import com.example.myapplication.data.repository.PickupRepository
import com.example.myapplication.data.repository.MutationRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        UserEntity::class,
        RwUnitEntity::class,
        WasteItemEntity::class,
        PickupRequestEntity::class,
        MutationEntity::class,
        InventoryEntity::class,
        AuditLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun userDao(): UserDao
    abstract fun rwUnitDao(): RwUnitDao
    abstract fun wasteDao(): WasteDao
    abstract fun pickupDao(): PickupDao
    abstract fun mutationDao(): MutationDao
    abstract fun inventoryDao(): InventoryDao
    abstract fun auditLogDao(): AuditLogDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "bank_sampah_db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            CoroutineScope(Dispatchers.IO).launch {
                                syncSupabaseData(getInstance(context))
                            }
                        }
                    })
                    .build()
                INSTANCE = instance
                CoroutineScope(Dispatchers.IO).launch {
                    syncSupabaseData(instance)
                }
                instance
            }
        }

        private suspend fun syncSupabaseData(db: AppDatabase) {
            try {
                // 1. Seed Supabase PostgreSQL server database tables if empty
                DatabaseInitializer.seedSupabaseServer()

                // 2. Sync dynamic data from Supabase server into local Room cache
                WasteRepository(db.wasteDao()).syncWithSupabase()
                UserRepository(db.userDao()).syncWithSupabase()
                PickupRepository(db.pickupDao()).syncWithSupabase()
                MutationRepository(db.mutationDao()).syncWithSupabase()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
