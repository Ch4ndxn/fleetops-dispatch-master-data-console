package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.FleetOpsApp
import com.example.core.AppLanguage
import com.example.core.DeviceTelemetrySnapshot
import com.example.data.local.AttendanceRecordEntity
import com.example.data.local.CentreEntity
import com.example.data.local.CentreVisitEntity
import com.example.data.local.GpsPingEntity
import com.example.data.local.JobCardDraftEntity
import com.example.data.local.NotificationEntity
import com.example.data.local.RemoteConfigEntity
import com.example.data.local.RouteStopEntity
import com.example.data.local.SpareBagItemEntity
import com.example.data.local.SpareConsumptionResult
import com.example.data.local.SpareRequisitionEntity
import com.example.data.local.SpareTransactionEntity
import com.example.data.local.SyncQueueEntity
import com.example.data.local.TicketEntity
import com.example.data.local.TicketStatusLogEntity
import com.example.data.repository.AuthResult
import com.example.data.repository.SyncStatusState
import com.example.data.security.TechnicianSession
import com.example.service.GpsTrackingService
import com.example.service.TrackingServiceState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class FleetOpsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as FleetOpsApp).container
    private val db = container.database
    private val repo = container.repository
    private val sessionStore = container.sessionStore
    private val telemetryCollector = container.telemetryCollector

    private val _session = MutableStateFlow(sessionStore.loadSession())
    val session: StateFlow<TechnicianSession?> = _session.asStateFlow()

    private val _authLoading = MutableStateFlow(false)
    val authLoading: StateFlow<Boolean> = _authLoading.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _technicianDirectory = MutableStateFlow<List<com.example.data.repository.TechnicianOption>>(emptyList())
    val technicianDirectory: StateFlow<List<com.example.data.repository.TechnicianOption>> = _technicianDirectory.asStateFlow()

    private val _directoryLoading = MutableStateFlow(false)
    val directoryLoading: StateFlow<Boolean> = _directoryLoading.asStateFlow()

    private val _language = MutableStateFlow(
        if (sessionStore.getLanguageCode() == "hi") AppLanguage.HINDI else AppLanguage.ENGLISH
    )
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _isShiftActive = MutableStateFlow(sessionStore.isShiftActive())
    val isShiftActive: StateFlow<Boolean> = _isShiftActive.asStateFlow()

    private val _telemetry = MutableStateFlow(telemetryCollector.capture())
    val telemetry: StateFlow<DeviceTelemetrySnapshot> = _telemetry.asStateFlow()

    private val _selectedJobsTab = MutableStateFlow(0)
    val selectedJobsTab: StateFlow<Int> = _selectedJobsTab.asStateFlow()

    private val _nearbyRadiusKm = MutableStateFlow(25)
    val nearbyRadiusKm: StateFlow<Int> = _nearbyRadiusKm.asStateFlow()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    val isSupabaseConfigured: Boolean get() = repo.isSupabaseConfigured
    val webAppUrl: String get() = repo.webAppUrl
    val deviceId: String get() = sessionStore.getOrCreateDeviceId()

    val trackingState: StateFlow<TrackingServiceState> = GpsTrackingService.state
    val syncState: StateFlow<SyncStatusState> = repo.syncState

    val centres: StateFlow<List<CentreEntity>> = db.centreDao().observeAllCentres()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tickets: StateFlow<List<TicketEntity>> = db.ticketDao().observeAllTickets()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val latestPing: StateFlow<GpsPingEntity?> = db.gpsDao().observeLatestPing()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val recentPings: StateFlow<List<GpsPingEntity>> = db.gpsDao().observeRecentPings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeVisit: StateFlow<CentreVisitEntity?> = db.attendanceVisitDao().observeActiveVisit()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val visits: StateFlow<List<CentreVisitEntity>> = db.attendanceVisitDao().observeVisits()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val attendanceRecords: StateFlow<List<AttendanceRecordEntity>> = db.attendanceVisitDao().observeAttendance()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val spareItems: StateFlow<List<SpareBagItemEntity>> = db.spareBagDao().observeAllItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val spareTransactions: StateFlow<List<SpareTransactionEntity>> = db.spareBagDao().observeTransactions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val spareRequisitions: StateFlow<List<SpareRequisitionEntity>> = db.spareBagDao().observeRequisitions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val jobCards: StateFlow<List<JobCardDraftEntity>> = db.jobCardDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val routeStops: StateFlow<List<RouteStopEntity>> = db.routeDao().observeRoute()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notifications: StateFlow<List<NotificationEntity>> = db.notificationDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unreadNotifications: StateFlow<Int> = db.notificationDao().observeUnreadCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val syncQueue: StateFlow<List<SyncQueueEntity>> = db.syncQueueDao().observePending()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingOfflineCount: StateFlow<Int> = combine(
        db.gpsDao().observeUnsyncedCount(),
        db.syncQueueDao().observePendingCount(),
    ) { gpsCount, queueCount -> gpsCount + queueCount }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val remoteConfig: StateFlow<RemoteConfigEntity> = combine(
        db.remoteConfigDao().observeConfig(),
        _session,
    ) { cfg, _ -> cfg ?: RemoteConfigEntity() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RemoteConfigEntity())

    init {
        refreshTechnicianDirectory()
        viewModelScope.launch {
            while (isActive) {
                if (_session.value?.isOfflineSandbox == false) repo.syncPendingData()
                delay(120_000L)
            }
        }
        viewModelScope.launch {
            while (isActive) {
                _telemetry.value = telemetryCollector.capture()
                _isShiftActive.value = sessionStore.isShiftActive() || GpsTrackingService.state.value.isRunning
                delay(15_000L)
            }
        }
    }

    fun refreshTechnicianDirectory() {
        viewModelScope.launch {
            _directoryLoading.value = true
            _technicianDirectory.value = repo.fetchTechnicianDirectory()
            _directoryLoading.value = false
        }
    }

    fun refreshTelemetry() {
        _telemetry.value = telemetryCollector.capture()
    }

    fun setLanguage(lang: AppLanguage) {
        _language.value = lang
        sessionStore.setLanguageCode(lang.code)
    }

    fun setJobsTab(index: Int) {
        _selectedJobsTab.value = index
    }

    fun setNearbyRadiusKm(km: Int) {
        _nearbyRadiusKm.value = km
    }

    fun signIn(
        selectedTech: com.example.data.repository.TechnicianOption?,
        remember: Boolean,
    ) {
        viewModelScope.launch {
            _authLoading.value = true
            _authError.value = null
            when (val res = repo.signIn(selectedTech, remember)) {
                is AuthResult.Success -> {
                    _session.value = res.session
                    syncNow()
                    _toastMessage.tryEmit("Signed in as ${res.session.fullName}")
                }
                is AuthResult.Error -> _authError.value = res.message
            }
            _authLoading.value = false
        }
    }

    fun enterOfflineFieldMode(selectedTech: com.example.data.repository.TechnicianOption?) {
        val sess = repo.startOfflineFieldMode(selectedTech?.fullName.orEmpty(), selectedTech)
        _session.value = sess
        _authError.value = null
        _toastMessage.tryEmit("Offline Field Mode active as ${sess.fullName}.")
    }

    fun logout(context: Context) {
        viewModelScope.launch {
            if (_isShiftActive.value) {
                GpsTrackingService.stop(context)
                sessionStore.setShiftActive(false)
                _isShiftActive.value = false
            }
            repo.logout()
            _session.value = null
        }
    }

    fun isDisclosureAccepted(): Boolean = sessionStore.isLocationDisclosureAccepted()
    fun acceptLocationDisclosure() = sessionStore.setLocationDisclosureAccepted(true)

    fun startShift(context: Context) {
        val sess = _session.value ?: return
        val techId = sess.employeeId.ifBlank { sess.userId }
        sessionStore.setShiftActive(true, System.currentTimeMillis())
        _isShiftActive.value = true
        GpsTrackingService.start(context)
        viewModelScope.launch {
            repo.ensureShiftAttendanceRow(techId)
        }
        refreshTelemetry()
        _toastMessage.tryEmit("Shift started — native background GPS tracking active.")
    }

    fun endShift(context: Context) {
        GpsTrackingService.stop(context)
        sessionStore.setShiftActive(false)
        _isShiftActive.value = false
        refreshTelemetry()
        _toastMessage.tryEmit("Shift ended — routine background GPS tracking stopped.")
    }

    fun syncNow() {
        viewModelScope.launch {
            repo.syncPendingData()
            repo.refreshRemoteConfig()
            val st = syncState.value
            _toastMessage.tryEmit(
                when (st.status) {
                    "ONLINE" -> "Live tickets refreshed. GPS and changes stay on this device."
                    "OFFLINE" -> st.lastError ?: "Offline — records remain queued safely."
                    "ERROR" -> "Sync error: ${st.lastError ?: "Unknown"}"
                    else -> "Sync completed."
                }
            )
        }
    }

    fun observeTicketLogs(ticketId: String): Flow<List<TicketStatusLogEntity>> =
        db.ticketDao().observeStatusLogs(ticketId)

    fun updateTicketStatus(
        ticket: TicketEntity,
        nextStatus: String,
        note: String = "",
        diagnosis: String? = null,
        rootCause: String? = null,
        repairAction: String? = null,
        requiredSpare: String? = null,
        remarks: String? = null,
    ) {
        val techId = _session.value?.employeeId?.ifBlank { _session.value?.userId ?: "TECH" } ?: "TECH"
        viewModelScope.launch {
            if (_session.value?.isOfflineSandbox != true) {
                _toastMessage.tryEmit("Preview only. Update this ticket in the dispatch console.")
                return@launch
            }
            repo.transitionTicketStatus(ticket, nextStatus, techId, note, diagnosis, rootCause, repairAction, requiredSpare, remarks)
            syncNow()
            _toastMessage.tryEmit("Ticket ${ticket.ticketId} updated to ${nextStatus.replace('_', ' ')}")
        }
    }

    fun consumeSpare(
        sku: String,
        qty: Int,
        ticketId: String,
        vehicleRegNo: String,
        centreName: String,
        remarks: String,
    ) {
        viewModelScope.launch {
            when (val res = repo.consumeSpareForTicket(sku, qty, ticketId, vehicleRegNo, centreName, remarks)) {
                is SpareConsumptionResult.Success ->
                    _toastMessage.tryEmit("Deducted $qty unit(s). Remaining bag stock: ${res.remainingQty}")
                is SpareConsumptionResult.InsufficientStock ->
                    _toastMessage.tryEmit("Cannot deduct: only ${res.available} unit(s) available.")
                SpareConsumptionResult.DuplicateOperation ->
                    _toastMessage.tryEmit("Duplicate transaction prevented.")
                SpareConsumptionResult.ItemNotFound ->
                    _toastMessage.tryEmit("Spare SKU not found in bag.")
            }
        }
    }

    fun submitStockAction(
        sku: String,
        transactionType: String,
        qty: Int,
        counterpartyTechId: String?,
        remarks: String,
    ) {
        viewModelScope.launch {
            when (val res = repo.recordStockAction(sku, transactionType, qty, counterpartyTechId, remarks)) {
                is SpareConsumptionResult.Success ->
                    _toastMessage.tryEmit("Recorded $transactionType ($qty). New available: ${res.remainingQty}")
                is SpareConsumptionResult.InsufficientStock ->
                    _toastMessage.tryEmit("Insufficient available stock (${res.available}).")
                SpareConsumptionResult.DuplicateOperation ->
                    _toastMessage.tryEmit("Duplicate action prevented.")
                SpareConsumptionResult.ItemNotFound ->
                    _toastMessage.tryEmit("Spare SKU not found.")
            }
        }
    }

    fun createRequisition(
        ticketId: String,
        vehicleRegNo: String,
        centreName: String,
        spareName: String,
        spareSku: String,
        requiredQty: Int,
        diagnosis: String,
        remarks: String,
        photoUrisCsv: String = "",
    ) {
        viewModelScope.launch {
            repo.createSpareRequisition(ticketId, vehicleRegNo, centreName, spareName, spareSku, requiredQty, diagnosis, remarks, photoUrisCsv)
            _toastMessage.tryEmit("Spare requisition queued for $spareName ($requiredQty).")
        }
    }

    fun saveJobCard(draft: JobCardDraftEntity) {
        viewModelScope.launch {
            repo.saveJobCardDraft(draft)
            _toastMessage.tryEmit(
                if (draft.verificationStatus == "SUBMITTED") "Job card saved locally. Upload is unavailable."
                else "Job card draft saved offline."
            )
        }
    }

    fun toggleRouteStopCompleted(stopId: String, completed: Boolean) {
        viewModelScope.launch {
            db.routeDao().setCompleted(stopId, completed)
        }
    }

    fun markNotificationRead(id: String) {
        viewModelScope.launch { db.notificationDao().markRead(id) }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch { db.notificationDao().markAllRead() }
    }

    fun requestAttendanceCorrection(record: AttendanceRecordEntity, note: String) {
        viewModelScope.launch {
            repo.requestAttendanceCorrection(record, note)
            _toastMessage.tryEmit("Correction request queued for ${record.dateIso}.")
        }
    }

    fun loadDemoSandbox() {
        val techId = _session.value?.employeeId?.ifBlank { "LOCAL-TECH" } ?: "LOCAL-TECH"
        viewModelScope.launch {
            repo.loadDemoSandbox(techId)
            _toastMessage.tryEmit("Loaded clearly badged [DEMO] local records for offline preview.")
        }
    }

    fun clearDemoSandbox() {
        viewModelScope.launch {
            repo.clearDemoSandbox()
            _toastMessage.tryEmit("Cleared all local [DEMO] sandbox records.")
        }
    }
}
