package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CameraEntity::class,
        DetectionEventEntity::class,
        RecordingEntity::class,
        LicenseRecordEntity::class,
        OwnerSettingsEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class ParkWatchDatabase : RoomDatabase() {
    abstract fun dao(): ParkWatchDao

    companion object {
        @Volatile
        private var INSTANCE: ParkWatchDatabase? = null

        fun getInstance(context: Context): ParkWatchDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ParkWatchDatabase::class.java,
                    "parkwatch_local.db"
                ).fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
