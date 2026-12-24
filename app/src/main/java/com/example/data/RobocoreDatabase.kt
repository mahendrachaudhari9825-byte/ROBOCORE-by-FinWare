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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "conversation_messages")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val isUser: Boolean,
    val text: String,
    val sourceLabel: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "command_history")
data class CommandHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val commandReceived: String,
    val classification: String,
    val executionDetail: String,
    val status: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "routines")
data class RoutineEntity(
    @PrimaryKey val id: String,
    val name: String,
    val triggerPhrase: String,
    val enabled: Boolean,
    val isPreset: Boolean,
    val actionsSerialized: String,
    val scheduleLabel: String = "",
    val targetDeviceId: String = ""
)

@Entity(tableName = "diagnostics")
data class DiagnosticEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String,
    val severity: String,
    val code: String,
    val message: String,
    val recoveryHint: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "device_registry")
data class RegisteredDeviceEntity(
    @PrimaryKey val deviceId: String,
    val payloadJson: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversation_messages ORDER BY timestampMs ASC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ConversationEntity)

    @Query("DELETE FROM conversation_messages")
    suspend fun clearAll()
}

@Dao
interface CommandHistoryDao {
    @Query("SELECT * FROM command_history ORDER BY timestampMs DESC LIMIT 50")
    fun observeRecent(): Flow<List<CommandHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: CommandHistoryEntity)

    @Query("DELETE FROM command_history")
    suspend fun clearAll()
}

@Dao
interface RoutineDao {
    @Query("SELECT * FROM routines ORDER BY isPreset DESC, name ASC")
    fun observeAll(): Flow<List<RoutineEntity>>

    @Query("SELECT COUNT(*) FROM routines")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: RoutineEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<RoutineEntity>)

    @Query("DELETE FROM routines WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface DiagnosticDao {
    @Query("SELECT * FROM diagnostics ORDER BY timestampMs DESC LIMIT 80")
    fun observeRecent(): Flow<List<DiagnosticEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: DiagnosticEntity)

    @Query("DELETE FROM diagnostics")
    suspend fun clearAll()
}

@Dao
interface DeviceDao {
    @Query("SELECT * FROM device_registry ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<RegisteredDeviceEntity>>

    @Query("SELECT COUNT(*) FROM device_registry")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: RegisteredDeviceEntity)

    @Query("DELETE FROM device_registry WHERE deviceId = :deviceId")
    suspend fun deleteById(deviceId: String)
}

@Database(
    entities = [
        ConversationEntity::class,
        CommandHistoryEntity::class,
        RoutineEntity::class,
        DiagnosticEntity::class,
        RegisteredDeviceEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class RobocoreDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun commandHistoryDao(): CommandHistoryDao
    abstract fun routineDao(): RoutineDao
    abstract fun diagnosticDao(): DiagnosticDao
    abstract fun deviceDao(): DeviceDao

    companion object {
        @Volatile
        private var INSTANCE: RobocoreDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `device_registry` (
                        `deviceId` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`deviceId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("ALTER TABLE `routines` ADD COLUMN `scheduleLabel` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `routines` ADD COLUMN `targetDeviceId` TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): RobocoreDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RobocoreDatabase::class.java,
                    "robocore_local.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
