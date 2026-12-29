package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.BuildConfig
import com.example.core.DeviceTelemetrySnapshot
import com.example.data.local.AppDatabase
import com.example.data.local.AttendanceRecordEntity
import com.example.data.local.JobCardDraftEntity
import com.example.data.local.RemoteConfigEntity
import com.example.data.local.SpareConsumptionResult
import com.example.data.local.SpareRequisitionEntity
import com.example.data.local.SyncQueueEntity
import com.example.data.local.TicketEntity
import com.example.data.local.TicketStatusLogEntity
import com.example.data.remote.AuthTokenRequest
import com.example.data.remote.DeviceTelemetryDto
import com.example.data.remote.GenericSyncPayloadDto
import com.example.data.remote.GpsLocationPayloadDto
import com.example.data.remote.LastKnownLocationDto
import com.example.data.remote.SupabaseClientProvider
import com.example.data.security.SecureSessionStore
import com.example.data.security.TechnicianSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

sealed interface AuthResult {
    data class Success(val session: TechnicianSession) : AuthResult
    data class Error(val message: String) : AuthResult
}

data class SyncStatusState(
    val status: String = "IDLE", // IDLE, SYNCING, ONLINE, OFFLINE, ERROR
    val lastSyncMs: Long = 0L,
    val lastError: String? = null,
)

data class TechnicianOption(
    val technicianId: String,
    val employeeId: String,
    val fullName: String,
    val email: String = "",
    val phone: String = "",
    val city: String = "",
    val region: String = "",
    val oem: String = "",
    val vendor: String = "",
    val reportingManager: String = "",
    val specialization: String = "EV Field Technician",
    val avatarUrl: String = "",
)

class FleetOpsRepository(
    private val context: Context,
    val database: AppDatabase,
    val sessionStore: SecureSessionStore,
) {
    private val dispatch = DispatchSync(database, sessionStore)
    private val _syncState = MutableStateFlow(
        SyncStatusState(
            status = if (SupabaseClientProvider.isConfigured) "IDLE" else "OFFLINE",
            lastSyncMs = sessionStore.getLastSyncMs(),
        )
    )
    val syncState: StateFlow<SyncStatusState> = _syncState

    val isSupabaseConfigured: Boolean
        get() = SupabaseClientProvider.isConfigured

    suspend fun fetchTechnicianDirectory(): List<TechnicianOption> = withContext(Dispatchers.IO) {
        val api = SupabaseClientProvider.getApi()
        if (api == null) {
            return@withContext emptyList()
        }
        runCatching {
            val key = SupabaseClientProvider.supabaseAnonKey
            val resp = api.fetchActiveTechnicians(apiKey = key, bearer = "Bearer $key")
            val body = resp.body()
            if (resp.isSuccessful && !body.isNullOrEmpty()) {
                return@withContext body.map { dto ->
                    TechnicianOption(
                        technicianId = dto.technicianId,
                        employeeId = dto.employeeId,
                        fullName = dto.fullName,
                        email = dto.email.orEmpty(),
                        phone = dto.phone.orEmpty(),
                        city = dto.city.orEmpty(),
                        region = dto.region.orEmpty(),
                        oem = dto.oem.orEmpty(),
                        vendor = dto.vendor.orEmpty(),
                        reportingManager = dto.reportingManager.orEmpty(),
                        specialization = dto.specialization ?: "EV Field Technician",
                        avatarUrl = dto.avatarUrl.orEmpty(),
                    )
                }
            }
        }
        emptyList()
    }

    suspend fun signIn(
        selectedTechnician: TechnicianOption?,
        remember: Boolean,
    ): AuthResult = withContext(Dispatchers.IO) {
        if (selectedTechnician == null) {
            return@withContext AuthResult.Error("Select your city and name from the dropdowns.")
        }
        val api = SupabaseClientProvider.getApi()
            ?: return@withContext AuthResult.Error(
                "Supabase credentials are missing. Add SUPABASE_URL and SUPABASE_ANON_KEY in AI Studio Secrets."
            )

        runCatching {
            val key = SupabaseClientProvider.supabaseAnonKey
            val bearer = "Bearer $key"
            val profileResp = api.fetchActiveTechnicians(apiKey = key, bearer = bearer)
            val matched = if (profileResp.isSuccessful) {
                profileResp.body()?.firstOrNull {
                    it.technicianId == selectedTechnician.technicianId &&
                        it.employeeId.equals(selectedTechnician.employeeId, ignoreCase = true)
                }
            } else null

            if (!profileResp.isSuccessful || matched == null) {
                return@withContext AuthResult.Error("Technician account is inactive or not found in master directory.")
            }

            val session = TechnicianSession(
                userId = matched?.technicianId ?: selectedTechnician.technicianId,
                accessToken = "",
                refreshToken = "",
                expiresAtMs = 0L,
                employeeId = matched?.employeeId ?: selectedTechnician.employeeId,
                fullName = matched?.fullName ?: selectedTechnician.fullName,
                email = matched?.email ?: selectedTechnician.email,
                phone = matched?.phone ?: selectedTechnician.phone,
                city = matched?.city ?: selectedTechnician.city,
                region = matched?.region ?: selectedTechnician.region,
                oem = matched?.oem ?: selectedTechnician.oem,
                vendor = matched?.vendor ?: selectedTechnician.vendor,
                reportingManager = matched?.reportingManager ?: selectedTechnician.reportingManager,
                specialization = matched?.specialization ?: selectedTechnician.specialization,
                avatarUrl = matched?.avatarUrl ?: selectedTechnician.avatarUrl,
                isOfflineSandbox = false,
            )
            dispatch.clear()
            sessionStore.saveSession(session, remember)
            refreshRemoteConfig()
            AuthResult.Success(session)
        }.getOrElse { err ->
            AuthResult.Error(err.message ?: "Network error while signing in.")
        }
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        val session = sessionStore.loadSession()
        val api = SupabaseClientProvider.getApi()
        if (api != null && session != null && session.accessToken.isNotBlank()) {
            runCatching {
                api.logout(SupabaseClientProvider.supabaseAnonKey, "Bearer ${session.accessToken}")
            }
        }
        sessionStore.clearSession()
        dispatch.clear()
    }

    suspend fun refreshSessionIfNeeded(): TechnicianSession? = withContext(Dispatchers.IO) {
        val session = sessionStore.loadSession() ?: return@withContext null
        if (session.isOfflineSandbox || session.refreshToken.isBlank()) return@withContext session
        if (System.currentTimeMillis() + 120_000L < session.expiresAtMs) return@withContext session
        val api = SupabaseClientProvider.getApi() ?: return@withContext session
        runCatching {
            val resp = api.refreshSession(
                SupabaseClientProvider.supabaseAnonKey,
                AuthTokenRequest(refreshToken = session.refreshToken)
            )
            if (resp.isSuccessful && resp.body() != null) {
                val t = resp.body()!!
                val refreshed = session.copy(
                    accessToken = t.accessToken,
                    refreshToken = t.refreshToken,
                    expiresAtMs = System.currentTimeMillis() + (t.expiresIn * 1000L),
                )
                sessionStore.saveSession(refreshed, remember = true)
                return@withContext refreshed
            }
        }
        session
    }

    // The deployed console does not provide telemetry or remote-config endpoints.
    suspend fun refreshRemoteConfig() = Unit
    suspend fun pushDeviceHeartbeat(telemetry: DeviceTelemetrySnapshot, isTrackingActive: Boolean) = Unit

    suspend fun syncPendingData() = withContext(Dispatchers.IO) {
        val api = SupabaseClientProvider.getApi()
        val session = refreshSessionIfNeeded()
        if (api == null || session == null || session.isOfflineSandbox) {
            _syncState.value = _syncState.value.copy(
                status = "OFFLINE",
                lastError = if (api == null) "Supabase not configured in Secrets" else "Offline local session",
            )
            return@withContext
        }
        _syncState.value = _syncState.value.copy(status = "SYNCING", lastError = null)
        runCatching {
            dispatch.sync(session)
            val syncNow = System.currentTimeMillis()
            sessionStore.setLastSyncMs(syncNow)
            _syncState.value = SyncStatusState(status = "ONLINE", lastSyncMs = syncNow, lastError = null)
        }.onFailure { err ->
            _syncState.value = _syncState.value.copy(status = "ERROR", lastError = err.message ?: "Sync failed")
        }
    }

    suspend fun transitionTicketStatus(
        ticket: TicketEntity,
        nextStatus: String,
        techId: String,
        note: String = "",
        diagnosis: String? = null,
        rootCause: String? = null,
        repairAction: String? = null,
        requiredSpare: String? = null,
        remarks: String? = null,
    ) = withContext(Dispatchers.IO) {
        val opId = "TKT-${UUID.randomUUID()}"
        val now = System.currentTimeMillis()
        val updated = ticket.copy(
            status = nextStatus,
            diagnosis = diagnosis ?: ticket.diagnosis,
            rootCause = rootCause ?: ticket.rootCause,
            repairAction = repairAction ?: ticket.repairAction,
            requiredSpare = requiredSpare ?: ticket.requiredSpare,
            remarks = remarks ?: ticket.remarks,
            assignedTechId = if (ticket.assignedTechId.isBlank() && nextStatus == "ACCEPTED") techId else ticket.assignedTechId,
            assignedTechName = if (ticket.assignedTechName == "Unassigned" && nextStatus == "ACCEPTED") "Assigned to You" else ticket.assignedTechName,
            updatedAtMs = now,
            synced = false,
        )
        database.ticketDao().upsert(updated)
        database.ticketDao().insertStatusLog(
            TicketStatusLogEntity(
                operationId = opId,
                ticketId = ticket.ticketId,
                fromStatus = ticket.status,
                toStatus = nextStatus,
                note = note,
                technicianId = if (sessionStore.loadSession()?.isOfflineSandbox == false && !ticket.isDemo) techId else "DEMO:$techId",
                timestampMs = now,
                synced = false,
            )
        )
        enqueueOutbox(
            operationId = opId,
            entityType = "TICKET_STATUS",
            payload = "{\"ticket_id\":\"${ticket.ticketId}\",\"from\":\"${ticket.status}\",\"to\":\"$nextStatus\",\"note\":\"${escapeJson(note)}\"}"
        )
    }

    suspend fun consumeSpareForTicket(
        sku: String,
        qty: Int,
        ticketId: String,
        vehicleRegNo: String,
        centreName: String,
        remarks: String,
    ): SpareConsumptionResult = withContext(Dispatchers.IO) {
        val opId = "SPARE-${UUID.randomUUID()}"
        val result = database.spareBagDao().consumeSpareAtomic(
            operationId = opId,
            sku = sku,
            quantity = qty,
            ticketId = ticketId,
            vehicleRegNo = vehicleRegNo,
            centreName = centreName,
            remarks = remarks,
        )
        if (result is SpareConsumptionResult.Success) {
            enqueueOutbox(
                operationId = opId,
                entityType = "SPARE_TX",
                payload = "{\"type\":\"CONSUMED\",\"sku\":\"$sku\",\"qty\":$qty,\"ticket_id\":\"$ticketId\",\"vehicle\":\"$vehicleRegNo\"}"
            )
        }
        result
    }

    suspend fun recordStockAction(
        sku: String,
        transactionType: String,
        qty: Int,
        counterpartyTechId: String?,
        remarks: String,
    ): SpareConsumptionResult = withContext(Dispatchers.IO) {
        val opId = "STK-${UUID.randomUUID()}"
        val status = if (transactionType == "TRANSFER_OUT") "PENDING_CONFIRMATION" else "CONFIRMED"
        val result = database.spareBagDao().recordTransferOrReturnAtomic(
            operationId = opId,
            sku = sku,
            transactionType = transactionType,
            quantity = qty,
            counterpartyTechId = counterpartyTechId,
            status = status,
            remarks = remarks,
        )
        if (result is SpareConsumptionResult.Success) {
            enqueueOutbox(
                operationId = opId,
                entityType = "SPARE_TX",
                payload = "{\"type\":\"$transactionType\",\"sku\":\"$sku\",\"qty\":$qty,\"status\":\"$status\"}"
            )
        }
        result
    }

    suspend fun createSpareRequisition(
        ticketId: String,
        vehicleRegNo: String,
        centreName: String,
        spareName: String,
        spareSku: String,
        requiredQty: Int,
        diagnosis: String,
        remarks: String,
        photoUrisCsv: String = "",
    ) = withContext(Dispatchers.IO) {
        val opId = "REQ-${UUID.randomUUID()}"
        val code = "REQ-${System.currentTimeMillis().toString().takeLast(6)}"
        database.spareBagDao().insertRequisition(
            SpareRequisitionEntity(
                operationId = opId,
                requisitionCode = code,
                ticketId = ticketId,
                vehicleRegNo = vehicleRegNo,
                centreName = centreName,
                spareName = spareName,
                spareSku = spareSku,
                requiredQty = requiredQty,
                diagnosis = diagnosis,
                remarks = remarks,
                status = "REQUESTED",
                nearbyStockInfo = "Pending warehouse allocation check",
                photoUrisCsv = photoUrisCsv,
                synced = false,
            )
        )
        enqueueOutbox(
            operationId = opId,
            entityType = "REQUISITION",
            payload = "{\"code\":\"$code\",\"ticket_id\":\"$ticketId\",\"sku\":\"$spareSku\",\"qty\":$requiredQty}"
        )
    }

    suspend fun saveJobCardDraft(draft: JobCardDraftEntity) = withContext(Dispatchers.IO) {
        database.jobCardDao().upsert(draft.copy(updatedAtMs = System.currentTimeMillis(), synced = false))
        if (draft.verificationStatus == "SUBMITTED") {
            enqueueOutbox(
                operationId = draft.operationId,
                entityType = "JOB_CARD",
                payload = "{\"ticket_id\":\"${draft.ticketId}\",\"vehicle\":\"${draft.vehicleRegNo}\",\"status\":\"SUBMITTED\"}"
            )
        }
    }

    suspend fun requestAttendanceCorrection(record: AttendanceRecordEntity, note: String) = withContext(Dispatchers.IO) {
        val updated = record.copy(
            status = "PENDING_CORRECTION",
            correctionRequestNote = note,
            synced = false,
        )
        database.attendanceVisitDao().updateAttendance(updated)
        enqueueOutbox(
            operationId = "ATTCORR-${UUID.randomUUID()}",
            entityType = "ATTENDANCE",
            payload = "{\"date\":\"${record.dateIso}\",\"note\":\"${escapeJson(note)}\"}"
        )
    }

    suspend fun ensureShiftAttendanceRow(techId: String) = withContext(Dispatchers.IO) {
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val existing = database.attendanceVisitDao().getAttendanceForDay(techId, todayIso)
        if (existing == null) {
            database.attendanceVisitDao().insertAttendance(
                AttendanceRecordEntity(
                    operationId = "ATT-$techId-$todayIso",
                    technicianId = techId,
                    dateIso = todayIso,
                    shiftStartMs = System.currentTimeMillis(),
                    shiftEndMs = null,
                    autoMarkedAtCentreId = null,
                    autoMarkedAtCentreName = null,
                    status = "PARTIAL",
                    synced = false,
                )
            )
        }
    }

    /**
     * Compresses an image Uri to JPEG <= 1280px wide at 78% quality for low-bandwidth field uploads.
     */
    suspend fun compressImageToBytes(uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val input = context.contentResolver.openInputStream(uri) ?: return@withContext null
            val original = BitmapFactory.decodeStream(input)
            input.close()
            if (original == null) return@withContext null
            val maxDim = 1280
            val scaled = if (original.width > maxDim || original.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / original.width, maxDim.toFloat() / original.height)
                Bitmap.createScaledBitmap(
                    original,
                    (original.width * ratio).toInt().coerceAtLeast(1),
                    (original.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else original
            ByteArrayOutputStream().use { bos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 78, bos)
                bos.toByteArray()
            }
        }.getOrNull()
    }

    private suspend fun enqueueOutbox(operationId: String, entityType: String, payload: String) {
        database.syncQueueDao().enqueue(
            SyncQueueEntity(
                operationId = operationId,
                entityType = entityType,
                payloadJson = payload,
                status = "PENDING",
            )
        )
    }

    private fun escapeJson(raw: String): String =
        raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")

    val webAppUrl: String get() = BuildConfig.FLEETOPS_WEBAPP_URL
}
