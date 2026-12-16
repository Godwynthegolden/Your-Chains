package com.example.data.local

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DatabaseHealthStatus(val displayLabel: String) {
    HEALTHY("Healthy · Auto-backup active"),
    RECOVERED("Auto-healed · Chains restored"),
    REBUILT_EMPTY("Auto-healed · Clean database")
}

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
        const val DB_NAME = "cadence_screentime.db"

        @Volatile
        private var INSTANCE: CadenceDatabase? = null

        private val _healthStatus = MutableStateFlow(DatabaseHealthStatus.HEALTHY)
        val healthStatus: StateFlow<DatabaseHealthStatus> = _healthStatus.asStateFlow()

        internal fun readTableColumnNames(db: SupportSQLiteDatabase, tableName: String): Set<String> {
            val columns = mutableSetOf<String>()
            db.query("PRAGMA table_info(`$tableName`)").use { cursor ->
                val nameIndex = cursor.getColumnIndex("name")
                if (nameIndex >= 0) {
                    while (cursor.moveToNext()) {
                        columns += cursor.getString(nameIndex)
                    }
                }
            }
            return columns
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val existingColumns = readTableColumnNames(db, "app_limit_rules")
                if ("customAlertsEnabled" !in existingColumns) {
                    db.execSQL(
                        "ALTER TABLE app_limit_rules ADD COLUMN customAlertsEnabled INTEGER NOT NULL DEFAULT 0"
                    )
                }
                if ("customAlert1Minutes" !in existingColumns) {
                    db.execSQL(
                        "ALTER TABLE app_limit_rules ADD COLUMN customAlert1Minutes INTEGER NOT NULL DEFAULT 5"
                    )
                }
                if ("customAlert2Minutes" !in existingColumns) {
                    db.execSQL(
                        "ALTER TABLE app_limit_rules ADD COLUMN customAlert2Minutes INTEGER NOT NULL DEFAULT 2"
                    )
                }
                if ("customAlert3Minutes" !in existingColumns) {
                    db.execSQL(
                        "ALTER TABLE app_limit_rules ADD COLUMN customAlert3Minutes INTEGER NOT NULL DEFAULT 1"
                    )
                }
                if ("whyNote" !in existingColumns) {
                    db.execSQL(
                        "ALTER TABLE app_limit_rules ADD COLUMN whyNote TEXT NOT NULL DEFAULT ''"
                    )
                }
                if ("createdAtEpochMs" !in existingColumns) {
                    db.execSQL(
                        "ALTER TABLE app_limit_rules ADD COLUMN createdAtEpochMs INTEGER NOT NULL DEFAULT 0"
                    )
                }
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

        private fun buildDatabase(context: Context): CadenceDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                CadenceDatabase::class.java,
                DB_NAME
            )
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
        }

        fun getInstance(context: Context): CadenceDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context).also { INSTANCE = it }
            }
        }

        /**
         * Verifies that the Room database opens and passes schema integrity checks cleanly.
         * If an interrupted APK update left a corrupted WAL/DB file or a same-version schema mismatch,
         * rebuilds the SQLite file cleanly and returns true so the caller can restore saved chains
         * from RulesBackupSnapshotStore without ever forcing Clear All Data.
         */
        fun verifyOrSelfHeal(context: Context): Boolean = synchronized(this) {
            val db = getInstance(context)
            val openError = runCatching {
                val sqliteDb = db.openHelper.writableDatabase
                sqliteDb.query("SELECT COUNT(*) FROM app_limit_rules").use { cursor ->
                    cursor.moveToFirst()
                }
            }.exceptionOrNull()

            if (openError == null) {
                return false
            }

            if (openError is IllegalStateException || openError is SQLiteException) {
                runCatching { db.close() }
                INSTANCE = null
                deleteDatabaseFiles(context.applicationContext)
                INSTANCE = buildDatabase(context.applicationContext)
                _healthStatus.value = DatabaseHealthStatus.REBUILT_EMPTY
                return true
            }
            return false
        }

        internal fun markRecoveredFromBackup() {
            _healthStatus.value = DatabaseHealthStatus.RECOVERED
        }

        internal fun markHealthy() {
            if (_healthStatus.value != DatabaseHealthStatus.RECOVERED) {
                _healthStatus.value = DatabaseHealthStatus.HEALTHY
            }
        }

        private fun deleteDatabaseFiles(context: Context) {
            val dbFile = context.getDatabasePath(DB_NAME)
            runCatching { context.deleteDatabase(DB_NAME) }
            listOf(
                dbFile,
                java.io.File("${dbFile.path}-wal"),
                java.io.File("${dbFile.path}-shm"),
                java.io.File("${dbFile.path}-journal")
            ).forEach { file ->
                runCatching { if (file.exists()) file.delete() }
            }
        }
    }
}
