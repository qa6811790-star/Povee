package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "telemetry_samples")
data class TelemetrySampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val availableRamBytes: Long,
    val totalRamBytes: Long,
    val appHeapUsedBytes: Long,
    val batteryPercent: Int,
    val batteryTempC: Float,
    val isCharging: Boolean,
    val thermalStatus: Int,
    val appCpuPercent: Float?,
    val systemCpuPercent: Float?,
    val polyforgeConnected: Boolean,
    val polyforgeFps: Float?,
    val polyforgeMemMb: Float?,
    val activeProfile: String
)

@Entity(tableName = "diagnostic_events")
data class DiagnosticEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val severity: String,
    val category: String,
    val source: String,
    val title: String,
    val details: String,
    val stackSummary: String
)

@Entity(tableName = "optimization_logs")
data class OptimizationLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val profileName: String,
    val action: String,
    val outcome: String,
    val appliedBy: String
)

@Dao
interface TelemetryDao {
    @Query("SELECT * FROM telemetry_samples ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecentSamples(limit: Int = 60): Flow<List<TelemetrySampleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSample(sample: TelemetrySampleEntity)

    @Query("DELETE FROM telemetry_samples WHERE id NOT IN (SELECT id FROM telemetry_samples ORDER BY timestampMs DESC LIMIT :keep)")
    suspend fun pruneSamples(keep: Int = 240)

    @Query("DELETE FROM telemetry_samples")
    suspend fun clearSamples()
}

@Dao
interface DiagnosticDao {
    @Query("SELECT * FROM diagnostic_events ORDER BY timestampMs DESC LIMIT 200")
    fun observeEvents(): Flow<List<DiagnosticEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: DiagnosticEventEntity)

    @Query("DELETE FROM diagnostic_events")
    suspend fun clearEvents()
}

@Dao
interface OptimizationLogDao {
    @Query("SELECT * FROM optimization_logs ORDER BY timestampMs DESC LIMIT 100")
    fun observeLogs(): Flow<List<OptimizationLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: OptimizationLogEntity)

    @Query("DELETE FROM optimization_logs")
    suspend fun clearLogs()
}

@Database(
    entities = [
        TelemetrySampleEntity::class,
        DiagnosticEventEntity::class,
        OptimizationLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun telemetryDao(): TelemetryDao
    abstract fun diagnosticDao(): DiagnosticDao
    abstract fun optimizationLogDao(): OptimizationLogDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "polyforge_power_engine.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

class TelemetryRepository(private val database: AppDatabase) {
    val recentSamples: Flow<List<TelemetrySampleEntity>> = database.telemetryDao().observeRecentSamples(60)
    val diagnosticEvents: Flow<List<DiagnosticEventEntity>> = database.diagnosticDao().observeEvents()
    val optimizationLogs: Flow<List<OptimizationLogEntity>> = database.optimizationLogDao().observeLogs()

    suspend fun recordSample(sample: TelemetrySampleEntity) {
        database.telemetryDao().insertSample(sample)
        database.telemetryDao().pruneSamples(240)
    }

    suspend fun recordEvent(event: DiagnosticEventEntity) {
        database.diagnosticDao().insertEvent(event)
    }

    suspend fun recordOptimizationLog(log: OptimizationLogEntity) {
        database.optimizationLogDao().insertLog(log)
    }

    suspend fun clearDiagnostics() {
        database.diagnosticDao().clearEvents()
    }

    suspend fun clearAllHistory() {
        database.telemetryDao().clearSamples()
        database.diagnosticDao().clearEvents()
        database.optimizationLogDao().clearLogs()
    }
}
