package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface GpsDao {
    @Query("SELECT * FROM gps_pings WHERE synced = 0 AND technicianId = :employee ORDER BY deviceTimestampMs LIMIT 100")
    suspend fun pendingFor(employee: String): List<GpsPingEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPing(ping: GpsPingEntity): Long

    @Query("SELECT * FROM gps_pings ORDER BY deviceTimestampMs DESC LIMIT 1")
    fun observeLatestPing(): Flow<GpsPingEntity?>

    @Query("SELECT * FROM gps_pings ORDER BY deviceTimestampMs DESC LIMIT 1")
    suspend fun getLatestPing(): GpsPingEntity?

    @Query("SELECT * FROM gps_pings WHERE synced = 0 ORDER BY deviceTimestampMs ASC LIMIT :limit")
    suspend fun getUnsyncedPings(limit: Int = 100): List<GpsPingEntity>

    @Query("SELECT COUNT(*) FROM gps_pings WHERE synced = 0")
    fun observeUnsyncedCount(): Flow<Int>

    @Query("UPDATE gps_pings SET synced = 1, serverSyncTimestampMs = :syncTimeMs, syncError = NULL WHERE operationId IN (:operationIds)")
    suspend fun markSynced(operationIds: List<String>, syncTimeMs: Long)

    @Query("UPDATE gps_pings SET syncError = :error WHERE operationId IN (:operationIds)")
    suspend fun markError(operationIds: List<String>, error: String)

    @Query("SELECT * FROM gps_pings ORDER BY deviceTimestampMs DESC LIMIT 20")
    fun observeRecentPings(): Flow<List<GpsPingEntity>>
}

@Dao
interface CentreDao {
    @Query("DELETE FROM centres WHERE isDemo = 0")
    suspend fun clearRemote()
    @Query("SELECT * FROM centres ORDER BY name ASC")
    fun observeAllCentres(): Flow<List<CentreEntity>>

    @Query("SELECT * FROM centres")
    suspend fun getAllCentres(): List<CentreEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(centres: List<CentreEntity>)

    @Query("DELETE FROM centres WHERE isDemo = 1")
    suspend fun clearDemo()
}

@Dao
interface TicketDao {
    @Query("DELETE FROM tickets WHERE synced = 1 AND isDemo = 0")
    suspend fun clearRemote()
    @Query("SELECT * FROM tickets WHERE synced = 0 AND isDemo = 0")
    suspend fun pendingTickets(): List<TicketEntity>

    @Query("SELECT * FROM tickets ORDER BY updatedAtMs DESC")
    fun observeAllTickets(): Flow<List<TicketEntity>>

    @Query("SELECT * FROM tickets WHERE ticketId = :ticketId")
    fun observeTicket(ticketId: String): Flow<TicketEntity?>

    @Query("SELECT * FROM tickets WHERE ticketId = :ticketId")
    suspend fun getTicket(ticketId: String): TicketEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tickets: List<TicketEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(ticket: TicketEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStatusLog(log: TicketStatusLogEntity): Long

    @Query("SELECT * FROM ticket_status_logs WHERE ticketId = :ticketId ORDER BY timestampMs DESC")
    fun observeStatusLogs(ticketId: String): Flow<List<TicketStatusLogEntity>>

    @Query("SELECT * FROM ticket_status_logs WHERE synced = 0 ORDER BY timestampMs ASC")
    suspend fun getUnsyncedLogs(): List<TicketStatusLogEntity>

    @Query("UPDATE ticket_status_logs SET synced = 1 WHERE operationId = :opId")
    suspend fun markLogSynced(opId: String)

    @Query("DELETE FROM tickets WHERE isDemo = 1")
    suspend fun clearDemo()
}

@Dao
interface AttendanceVisitDao {
    @Query("SELECT * FROM attendance_records ORDER BY dateIso DESC")
    fun observeAttendance(): Flow<List<AttendanceRecordEntity>>

    @Query("SELECT * FROM attendance_records WHERE technicianId = :techId AND dateIso = :dateIso LIMIT 1")
    suspend fun getAttendanceForDay(techId: String, dateIso: String): AttendanceRecordEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAttendance(record: AttendanceRecordEntity): Long

    @Update
    suspend fun updateAttendance(record: AttendanceRecordEntity)

    @Query("SELECT * FROM centre_visits ORDER BY entryTimestampMs DESC")
    fun observeVisits(): Flow<List<CentreVisitEntity>>

    @Query("SELECT * FROM centre_visits WHERE exitTimestampMs IS NULL ORDER BY entryTimestampMs DESC LIMIT 1")
    fun observeActiveVisit(): Flow<CentreVisitEntity?>

    @Query("SELECT * FROM centre_visits WHERE exitTimestampMs IS NULL ORDER BY entryTimestampMs DESC LIMIT 1")
    suspend fun getActiveVisit(): CentreVisitEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertVisit(visit: CentreVisitEntity): Long

    @Update
    suspend fun updateVisit(visit: CentreVisitEntity)

    @Query("DELETE FROM centre_visits WHERE isDemo = 1")
    suspend fun clearDemoVisits()

    @Query("DELETE FROM attendance_records WHERE isDemo = 1")
    suspend fun clearDemoAttendance()
}

sealed interface SpareConsumptionResult {
    data class Success(val remainingQty: Int, val operationId: String) : SpareConsumptionResult
    data object DuplicateOperation : SpareConsumptionResult
    data object ItemNotFound : SpareConsumptionResult
    data class InsufficientStock(val available: Int) : SpareConsumptionResult
}

@Dao
interface SpareBagDao {
    @Query("SELECT * FROM spare_bag_items ORDER BY name ASC")
    fun observeAllItems(): Flow<List<SpareBagItemEntity>>

    @Query("SELECT * FROM spare_bag_items WHERE sku = :sku LIMIT 1")
    suspend fun getItemBySku(sku: String): SpareBagItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<SpareBagItemEntity>)

    @Update
    suspend fun updateItem(item: SpareBagItemEntity)

    @Query("SELECT * FROM spare_transactions ORDER BY timestampMs DESC")
    fun observeTransactions(): Flow<List<SpareTransactionEntity>>

    @Query("SELECT COUNT(*) FROM spare_transactions WHERE operationId = :operationId")
    suspend fun countTransactionByOperationId(operationId: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTransaction(tx: SpareTransactionEntity): Long

    @Query("UPDATE spare_transactions SET status = :status, synced = 0 WHERE operationId = :opId")
    suspend fun updateTransactionStatus(opId: String, status: String)

    @Transaction
    suspend fun consumeSpareAtomic(
        operationId: String,
        sku: String,
        quantity: Int,
        ticketId: String,
        vehicleRegNo: String,
        centreName: String,
        remarks: String,
    ): SpareConsumptionResult {
        if (countTransactionByOperationId(operationId) > 0) {
            return SpareConsumptionResult.DuplicateOperation
        }
        val item = getItemBySku(sku) ?: return SpareConsumptionResult.ItemNotFound
        if (quantity <= 0 || item.availableQty < quantity) {
            return SpareConsumptionResult.InsufficientStock(item.availableQty)
        }
        val updated = item.copy(
            availableQty = item.availableQty - quantity,
            consumedQty = item.consumedQty + quantity,
            updatedAtMs = System.currentTimeMillis()
        )
        updateItem(updated)
        insertTransaction(
            SpareTransactionEntity(
                operationId = operationId,
                sku = sku,
                spareName = item.name,
                transactionType = "CONSUMED",
                quantity = quantity,
                ticketId = ticketId,
                vehicleRegNo = vehicleRegNo,
                centreName = centreName,
                status = "CONFIRMED",
                remarks = remarks,
                synced = false,
                isDemo = item.isDemo,
            )
        )
        return SpareConsumptionResult.Success(updated.availableQty, operationId)
    }

    @Transaction
    suspend fun recordTransferOrReturnAtomic(
        operationId: String,
        sku: String,
        transactionType: String,
        quantity: Int,
        counterpartyTechId: String?,
        status: String,
        remarks: String,
    ): SpareConsumptionResult {
        if (countTransactionByOperationId(operationId) > 0) {
            return SpareConsumptionResult.DuplicateOperation
        }
        val item = getItemBySku(sku) ?: return SpareConsumptionResult.ItemNotFound
        val updated = when (transactionType) {
            "ISSUE_RECEIVED", "TRANSFER_IN" -> item.copy(
                issuedQty = item.issuedQty + quantity,
                availableQty = item.availableQty + quantity,
                updatedAtMs = System.currentTimeMillis()
            )
            "TRANSFER_OUT" -> {
                if (item.availableQty < quantity) return SpareConsumptionResult.InsufficientStock(item.availableQty)
                item.copy(
                    availableQty = item.availableQty - quantity,
                    reservedQty = item.reservedQty + quantity,
                    updatedAtMs = System.currentTimeMillis()
                )
            }
            "RETURN_UNUSED" -> {
                if (item.availableQty < quantity) return SpareConsumptionResult.InsufficientStock(item.availableQty)
                item.copy(
                    availableQty = item.availableQty - quantity,
                    returnedQty = item.returnedQty + quantity,
                    updatedAtMs = System.currentTimeMillis()
                )
            }
            "RETURN_DEFECTIVE" -> {
                if (item.availableQty < quantity) return SpareConsumptionResult.InsufficientStock(item.availableQty)
                item.copy(
                    availableQty = item.availableQty - quantity,
                    defectiveQty = item.defectiveQty + quantity,
                    updatedAtMs = System.currentTimeMillis()
                )
            }
            else -> item
        }
        updateItem(updated)
        insertTransaction(
            SpareTransactionEntity(
                operationId = operationId,
                sku = sku,
                spareName = item.name,
                transactionType = transactionType,
                quantity = quantity,
                counterpartyTechId = counterpartyTechId,
                status = status,
                remarks = remarks,
                synced = false,
                isDemo = item.isDemo,
            )
        )
        return SpareConsumptionResult.Success(updated.availableQty, operationId)
    }

    @Query("SELECT * FROM spare_requisitions ORDER BY createdAtMs DESC")
    fun observeRequisitions(): Flow<List<SpareRequisitionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRequisition(req: SpareRequisitionEntity)

    @Query("DELETE FROM spare_bag_items WHERE isDemo = 1")
    suspend fun clearDemoItems()

    @Query("DELETE FROM spare_transactions WHERE isDemo = 1")
    suspend fun clearDemoTx()

    @Query("DELETE FROM spare_requisitions WHERE isDemo = 1")
    suspend fun clearDemoReqs()
}

@Dao
interface JobCardDao {
    @Query("SELECT * FROM job_cards ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<JobCardDraftEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(card: JobCardDraftEntity): Long

    @Query("DELETE FROM job_cards WHERE isDemo = 1")
    suspend fun clearDemo()
}

@Dao
interface RouteDao {
    @Query("SELECT * FROM route_stops ORDER BY sequenceOrder ASC")
    fun observeRoute(): Flow<List<RouteStopEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(stops: List<RouteStopEntity>)

    @Query("UPDATE route_stops SET completed = :completed WHERE stopId = :stopId")
    suspend fun setCompleted(stopId: String, completed: Boolean)

    @Query("DELETE FROM route_stops WHERE isDemo = 1")
    suspend fun clearDemo()
}

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications ORDER BY timestampMs DESC")
    fun observeAll(): Flow<List<NotificationEntity>>

    @Query("SELECT COUNT(*) FROM notifications WHERE isRead = 0")
    fun observeUnreadCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(notification: NotificationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(notifications: List<NotificationEntity>)

    @Query("UPDATE notifications SET isRead = 1 WHERE notificationId = :id")
    suspend fun markRead(id: String)

    @Query("UPDATE notifications SET isRead = 1")
    suspend fun markAllRead()

    @Query("DELETE FROM notifications WHERE isDemo = 1")
    suspend fun clearDemo()
}

@Dao
interface SyncQueueDao {
    @Query("SELECT * FROM sync_queue WHERE status != 'DONE' ORDER BY createdAtMs ASC")
    fun observePending(): Flow<List<SyncQueueEntity>>

    @Query("SELECT COUNT(*) FROM sync_queue WHERE status != 'DONE'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM sync_queue WHERE status IN ('PENDING', 'FAILED') ORDER BY createdAtMs ASC LIMIT 50")
    suspend fun getRetryable(): List<SyncQueueEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun enqueue(item: SyncQueueEntity): Long

    @Query("UPDATE sync_queue SET status = :status, lastError = :error, retryCount = retryCount + :retryInc WHERE operationId = :opId")
    suspend fun updateStatus(opId: String, status: String, error: String?, retryInc: Int = 0)
}

@Dao
interface RemoteConfigDao {
    @Query("SELECT * FROM remote_config WHERE id = 1")
    fun observeConfig(): Flow<RemoteConfigEntity?>

    @Query("SELECT * FROM remote_config WHERE id = 1")
    suspend fun getConfig(): RemoteConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(config: RemoteConfigEntity)
}
