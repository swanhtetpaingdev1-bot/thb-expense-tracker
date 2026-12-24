package com.expensetracker.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.expensetracker.app.data.local.entity.CaptureStatus
import com.expensetracker.app.data.local.entity.PendingCaptureEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingCaptureDao {
    @Query("SELECT * FROM pending_captures WHERE status = 'PENDING' ORDER BY timestampMillis DESC, id DESC")
    fun observePending(): Flow<List<PendingCaptureEntity>>

    @Query("SELECT * FROM pending_captures ORDER BY timestampMillis DESC, id DESC")
    fun observeAll(): Flow<List<PendingCaptureEntity>>

    @Query("SELECT * FROM pending_captures ORDER BY id ASC")
    suspend fun getAllSync(): List<PendingCaptureEntity>

    @Query("SELECT * FROM pending_captures WHERE id = :id LIMIT 1")
    suspend fun getByIdSync(id: Long): PendingCaptureEntity?

    @Query("SELECT * FROM pending_captures WHERE fingerprintHash = :fingerprintHash AND timestampMillis >= :sinceMillis LIMIT 1")
    suspend fun findRecentByFingerprint(
        fingerprintHash: String,
        sinceMillis: Long,
    ): PendingCaptureEntity?

    @Query("SELECT COUNT(*) FROM pending_captures WHERE receiptImagePath = :path")
    suspend fun countByReceiptImagePath(path: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(capture: PendingCaptureEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllReplace(captures: List<PendingCaptureEntity>)

    @Update
    suspend fun update(capture: PendingCaptureEntity)

    @Query("UPDATE pending_captures SET status = :status WHERE id = :id")
    suspend fun updateStatus(
        id: Long,
        status: CaptureStatus,
    )

    @Query("DELETE FROM pending_captures WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM pending_captures")
    suspend fun deleteAll()
}
