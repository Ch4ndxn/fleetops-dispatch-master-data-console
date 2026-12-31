package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "gps_pings",
    indices = [
        Index(value = ["operationId"], unique = true),
        Index(value = ["synced", "deviceTimestampMs"]),
    ]
)
data class GpsPingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val operationId: String,
    val technicianId: String,
    val deviceId: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val speedMps: Float,
    val bearingDeg: Float,
    val altitudeMeters: Double?,
    val deviceTimestampMs: Long,
    val serverSyncTimestampMs: Long? = null,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val isBatterySaver: Boolean,
    val networkStatus: String,
    val appVersion: String,
    val dutyStatus: String,
    val trackingMode: String, // MOVING, APPROACHING, STATIONARY, HEARTBEAT
    val synced: Boolean = false,
    val syncError: String? = null,
)

@Entity(tableName = "centres")
data class CentreEntity(
    @PrimaryKey val centreId: String,
    val name: String,
    val code: String,
    val city: String,
    val region: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val geofenceRadiusMeters: Float = 100f,
    val pocName: String,
    val pocPhone: String,
    val pocAltPhone: String = "",
    val regionalSpocName: String = "",
    val regionalSpocPhone: String = "",
    val oemContactName: String = "",
    val oemContactPhone: String = "",
    val isCompletedToday: Boolean = false,
    val isDemo: Boolean = false,
)

@Entity(
    tableName = "tickets",
    indices = [Index(value = ["status"]), Index(value = ["centreId"])]
)
data class TicketEntity(
    @PrimaryKey val ticketId: String,
    val vehicleRegNo: String,
    val oem: String,
    val vehicleModel: String,
    val centreId: String,
    val centreName: String,
    val centreAddress: String,
    val centreLat: Double,
    val centreLng: Double,
    val issueDescription: String,
    val issueCategory: String, // BREAKDOWN, PREVENTIVE_MAINTENANCE
    val priority: String, // CRITICAL, HIGH, MEDIUM, LOW
    val createdAtMs: Long,
    val slaDeadlineMs: Long,
    val requiredSpare: String = "",
    val assignedTechId: String = "",
    val assignedTechName: String = "",
    val status: String, // ASSIGNED, ACCEPTED, TRAVELLING, ARRIVED, DIAGNOSIS, IN_PROGRESS, PENDING_SPARES, SPARE_RECEIVED, REPAIR_RESUMED, RESOLVED, VERIFICATION, CLOSED
    val pocName: String = "",
    val pocPhone: String = "",
    val diagnosis: String = "",
    val rootCause: String = "",
    val repairAction: String = "",
    val remarks: String = "",
    val selfAssignable: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val synced: Boolean = true,
    val isDemo: Boolean = false,
)

@Entity(
    tableName = "ticket_status_logs",
    indices = [Index(value = ["operationId"], unique = true), Index(value = ["ticketId"])]
)
data class TicketStatusLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val operationId: String,
    val ticketId: String,
    val fromStatus: String,
    val toStatus: String,
    val note: String = "",
    val technicianId: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val synced: Boolean = false,
)

@Entity(
    tableName = "centre_visits",
    indices = [Index(value = ["operationId"], unique = true), Index(value = ["visitDateIso"])]
)
data class CentreVisitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val operationId: String,
    val technicianId: String,
    val centreId: String,
    val centreName: String,
    val visitDateIso: String, // yyyy-MM-dd
    val entryTimestampMs: Long,
    val exitTimestampMs: Long? = null,
    val exitConfirmed: Boolean = false,
    val exitUnconfirmedReason: String? = null,
    val durationMinutes: Int = 0,
    val jobsCompleted: Int = 0,
    val jobsPending: Int = 0,
    val sparesConsumed: Int = 0,
    val jobCardsUploaded: Int = 0,
    val synced: Boolean = false,
    val isDemo: Boolean = false,
)

@Entity(
    tableName = "attendance_records",
    indices = [Index(value = ["technicianId", "dateIso"], unique = true)]
)
data class AttendanceRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val operationId: String,
    val technicianId: String,
    val dateIso: String, // yyyy-MM-dd unique per technician
    val shiftStartMs: Long?,
    val shiftEndMs: Long?,
    val autoMarkedAtCentreId: String?,
    val autoMarkedAtCentreName: String?,
    val status: String, // PRESENT, PARTIAL, PENDING_CORRECTION, OFF_DUTY
    val totalDistanceKm: Double = 0.0,
    val correctionRequestNote: String? = null,
    val synced: Boolean = false,
    val isDemo: Boolean = false,
)

@Entity(tableName = "spare_bag_items")
data class SpareBagItemEntity(
    @PrimaryKey val sku: String,
    val name: String,
    val oemCompatibility: String,
    val openingStock: Int,
    val issuedQty: Int,
    val availableQty: Int,
    val reservedQty: Int,
    val consumedQty: Int,
    val returnedQty: Int,
    val defectiveQty: Int,
    val minStockLevel: Int,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val isDemo: Boolean = false,
)

@Entity(
    tableName = "spare_transactions",
    indices = [Index(value = ["operationId"], unique = true), Index(value = ["sku"])]
)
data class SpareTransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val operationId: String,
    val sku: String,
    val spareName: String,
    val transactionType: String, // ISSUE_RECEIVED, CONSUMED, TRANSFER_OUT, TRANSFER_IN, RETURN_UNUSED, RETURN_DEFECTIVE, MISMATCH_REPORTED, RECONCILIATION
    val quantity: Int,
    val ticketId: String? = null,
    val vehicleRegNo: String? = null,
    val centreName: String? = null,
    val counterpartyTechId: String? = null,
    val status: String = "CONFIRMED", // PENDING_CONFIRMATION, CONFIRMED, REJECTED
    val remarks: String = "",
    val timestampMs: Long = System.currentTimeMillis(),
    val synced: Boolean = false,
    val isDemo: Boolean = false,
)

@Entity(
    tableName = "spare_requisitions",
    indices = [Index(value = ["operationId"], unique = true)]
)
data class SpareRequisitionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val operationId: String,
    val requisitionCode: String,
    val ticketId: String,
    val vehicleRegNo: String,
    val centreName: String,
    val spareName: String,
    val spareSku: String,
    val requiredQty: Int,
    val diagnosis: String,
    val remarks: String,
    val status: String, // REQUESTED, APPROVED, ALLOCATED, DISPATCHED, IN_TRANSIT, RECEIVED, INSTALLED, COMPLETED
    val nearbyStockInfo: String = "",
    val photoUrisCsv: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val synced: Boolean = false,
    val isDemo: Boolean = false,
)

@Entity(
    tableName = "job_cards",
    indices = [Index(value = ["operationId"], unique = true), Index(value = ["ticketId"])]
)
data class JobCardDraftEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val operationId: String,
    val ticketId: String,
    val vehicleRegNo: String,
    val technicianName: String,
    val centreName: String,
    val oem: String,
    val reportedIssue: String,
    val actualDiagnosis: String,
    val rootCause: String,
    val repairPerformed: String,
    val requiredSpares: String,
    val consumedSpares: String,
    val beforePhotoUrisCsv: String = "",
    val afterPhotoUrisCsv: String = "",
    val jobCardDocUri: String = "",
    val remarks: String = "",
    val vehicleOperationalStatus: String = "OPERATIONAL", // OPERATIONAL, RESTRICTED, OFF_ROAD
    val pocAcknowledged: Boolean = false,
    val verificationStatus: String = "DRAFT", // DRAFT, SUBMITTED, PENDING_VERIFICATION, APPROVED, REJECTED, CORRECTION_REQUIRED
    val uploadProgressPercent: Int = 0,
    val uploadError: String? = null,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val synced: Boolean = false,
    val isDemo: Boolean = false,
)

@Entity(tableName = "route_stops")
data class RouteStopEntity(
    @PrimaryKey val stopId: String,
    val sequenceOrder: Int,
    val centreId: String,
    val centreName: String,
    val city: String,
    val latitude: Double,
    val longitude: Double,
    val assignedCaseCount: Int,
    val estimatedDistanceKm: Double,
    val estimatedMinutes: Int,
    val pocName: String,
    val pocPhone: String,
    val requiredSpares: String,
    val availableSparesSummary: String,
    val completed: Boolean = false,
    val isDemo: Boolean = false,
)

@Entity(tableName = "notifications")
data class NotificationEntity(
    @PrimaryKey val notificationId: String,
    val category: String, // TICKET, ROUTE, SPARE, JOB_CARD, BATTERY, GPS, SYNC, UPDATE
    val title: String,
    val body: String,
    val severity: String, // INFO, WARNING, CRITICAL
    val isRead: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis(),
    val deepLinkRoute: String? = null,
    val isDemo: Boolean = false,
)

@Entity(
    tableName = "sync_queue",
    indices = [Index(value = ["operationId"], unique = true), Index(value = ["status"])]
)
data class SyncQueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val operationId: String,
    val entityType: String, // GPS_PING, TICKET_STATUS, VISIT, ATTENDANCE, SPARE_TX, REQUISITION, JOB_CARD, TELEMETRY
    val payloadJson: String,
    val status: String = "PENDING", // PENDING, SYNCING, FAILED, DONE
    val retryCount: Int = 0,
    val lastError: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "remote_config")
data class RemoteConfigEntity(
    @PrimaryKey val id: Int = 1,
    val gpsMovingIntervalSec: Int = 30,
    val gpsApproachingIntervalSec: Int = 15,
    val gpsStationaryIntervalSec: Int = 180,
    val heartbeatIntervalSec: Int = 60,
    val geofenceRadiusMeters: Float = 100f,
    val minDwellMinutes: Int = 3,
    val maxGpsAccuracyMeters: Float = 50f,
    val defaultNearbyRadiusKm: Int = 25,
    val lowBatteryThresholdsCsv: String = "20,10,5",
    val allowSelfAssignment: Boolean = true,
    val mandatoryJobCardFieldsCsv: String = "actualDiagnosis,rootCause,repairPerformed,beforePhoto",
    val shiftStartWindow: String = "08:00",
    val shiftEndWindow: String = "20:00",
    val minSupportedAppVersionCode: Int = 1,
    val latestAppVersionName: String = "1.0.0",
    val latestAppVersionCode: Int = 1,
    val latestApkUrl: String = "",
    val latestApkSha256: String = "",
    val latestReleaseNotes: String = "",
    val latestApkSizeMb: Double = 0.0,
    val updateMandatory: Boolean = false,
    val fetchedAtMs: Long = 0L,
)
