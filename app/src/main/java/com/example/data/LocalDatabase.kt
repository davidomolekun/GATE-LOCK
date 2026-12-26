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

@Entity(tableName = "app_usage_cache")
data class AppUsageEntity(
    @PrimaryKey val packageName: String,
    val appName: String,
    val usedMinutesToday: Int,
    val dateKey: String,
    val trackingEnabled: Boolean,
    val dailyLimitMinutes: Int,
    val unlockMode: String,
    val locked: Boolean,
    val lockedUntilMillis: Long,
    val graceUntilMillis: Long,
    val lastUpdatedMillis: Long
)

@Entity(tableName = "paired_gatekeepers")
data class PairedGatekeeperEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sharedCode: String,
    val pairedAtMillis: Long
)

@Entity(tableName = "unlock_requests")
data class LocalUnlockRequestEntity(
    @PrimaryKey val id: String,
    val targetType: String,
    val appName: String,
    val packageName: String,
    val usedMinutesToday: Long,
    val reasonText: String,
    val status: String,
    val challengeCode: String,
    val approvalsCount: Long,
    val denialsCount: Long,
    val requiredApprovals: Long,
    val graceMinutes: Long,
    val reviewReadyAtMillis: Long,
    val expiresAtMillis: Long,
    val createdAtMillis: Long,
    val lastReasonChip: String
)

@Entity(tableName = "unlock_votes")
data class LocalUnlockVoteEntity(
    @PrimaryKey val id: String,
    val requestId: String,
    val decision: String,
    val reasonChip: String,
    val createdAtMillis: Long
)

@Dao
interface AppUsageDao {
    @Query("SELECT * FROM app_usage_cache ORDER BY usedMinutesToday DESC")
    fun observeAll(): Flow<List<AppUsageEntity>>

    @Query("SELECT * FROM app_usage_cache")
    suspend fun getAllOnce(): List<AppUsageEntity>

    @Query("SELECT * FROM app_usage_cache WHERE packageName = :pkg LIMIT 1")
    suspend fun getByPackage(pkg: String): AppUsageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<AppUsageEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: AppUsageEntity)

    @Query("UPDATE app_usage_cache SET graceUntilMillis = :graceUntilMillis, locked = 0, lockedUntilMillis = 0 WHERE packageName = :pkg")
    suspend fun grantGrace(pkg: String, graceUntilMillis: Long)
}

@Dao
interface GatekeeperDao {
    @Query("SELECT * FROM paired_gatekeepers ORDER BY pairedAtMillis ASC")
    fun observeAll(): Flow<List<PairedGatekeeperEntity>>

    @Query("SELECT * FROM paired_gatekeepers ORDER BY pairedAtMillis ASC")
    suspend fun getAllOnce(): List<PairedGatekeeperEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PairedGatekeeperEntity)

    @Query("DELETE FROM paired_gatekeepers WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface UnlockRequestDao {
    @Query("SELECT * FROM unlock_requests ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<LocalUnlockRequestEntity>>

    @Query("SELECT * FROM unlock_requests WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): LocalUnlockRequestEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LocalUnlockRequestEntity)

    @Query("UPDATE unlock_requests SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVote(vote: LocalUnlockVoteEntity)
}

@Database(
    entities = [
        AppUsageEntity::class,
        PairedGatekeeperEntity::class,
        LocalUnlockRequestEntity::class,
        LocalUnlockVoteEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class GateLockDatabase : RoomDatabase() {
    abstract fun appUsageDao(): AppUsageDao
    abstract fun gatekeeperDao(): GatekeeperDao
    abstract fun unlockRequestDao(): UnlockRequestDao

    companion object {
        @Volatile
        private var INSTANCE: GateLockDatabase? = null

        fun getInstance(context: Context): GateLockDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    GateLockDatabase::class.java,
                    "gatelock_cache.db"
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}
