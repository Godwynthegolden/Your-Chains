package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        AppLimitRuleEntity::class,
        ChainBundleEntity::class,
        ChainBundleMemberEntity::class,
        EmergencyPassEntity::class,
        DisciplineOverrideEntity::class,
        UsageSessionEntity::class,
        BlockAttemptEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class CadenceDatabase : RoomDatabase() {
    abstract fun cadenceDao(): CadenceDao

    companion object {
        @Volatile
        private var INSTANCE: CadenceDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE app_limit_rules ADD COLUMN whyNote TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS chain_bundles (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        limitMinutes INTEGER NOT NULL,
                        windowHours INTEGER NOT NULL,
                        isEnabled INTEGER NOT NULL,
                        windowStartEpochMs INTEGER,
                        usedSecondsInWindow INTEGER NOT NULL,
                        firedAlertsMask INTEGER NOT NULL,
                        customAlertsEnabled INTEGER NOT NULL,
                        customAlert1Minutes INTEGER NOT NULL,
                        customAlert2Minutes INTEGER NOT NULL,
                        customAlert3Minutes INTEGER NOT NULL,
                        whyNote TEXT NOT NULL,
                        createdAtEpochMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS chain_bundle_members (
                        packageName TEXT NOT NULL PRIMARY KEY,
                        bundleId INTEGER NOT NULL,
                        appName TEXT NOT NULL,
                        FOREIGN KEY(bundleId) REFERENCES chain_bundles(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_chain_bundle_members_bundleId ON chain_bundle_members(bundleId)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS emergency_passes (
                        packageName TEXT NOT NULL PRIMARY KEY,
                        activeUntilEpochMs INTEGER NOT NULL,
                        cooldownUntilEpochMs INTEGER NOT NULL,
                        lastGrantedEpochMs INTEGER NOT NULL,
                        lastDurationMinutes INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS discipline_overrides (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        packageName TEXT NOT NULL,
                        appName TEXT NOT NULL,
                        bundleName TEXT,
                        dateKey TEXT NOT NULL,
                        timestampEpochMs INTEGER NOT NULL,
                        durationMinutes INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_discipline_overrides_dateKey ON discipline_overrides(dateKey)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_discipline_overrides_timestampEpochMs ON discipline_overrides(timestampEpochMs)"
                )
            }
        }

        fun getInstance(context: Context): CadenceDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CadenceDatabase::class.java,
                    "cadence_screentime.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
