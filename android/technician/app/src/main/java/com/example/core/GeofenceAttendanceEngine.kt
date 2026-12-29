package com.example.core

import com.example.data.local.AppDatabase
import com.example.data.local.AttendanceRecordEntity
import com.example.data.local.CentreEntity
import com.example.data.local.CentreVisitEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

sealed interface GeofenceEvent {
    data class Entered(val centre: CentreEntity, val attendanceMarked: Boolean) : GeofenceEvent
    data class Exited(val centreName: String, val durationMinutes: Int) : GeofenceEvent
    data class Approaching(val centre: CentreEntity, val distanceMeters: Double) : GeofenceEvent
    data object None : GeofenceEvent
}

/**
 * Automatic centre entry/exit & daily attendance engine using configurable geofence
 * radius (default 100m), minimum dwell duration (default 3 min), and GPS accuracy filter.
 * Prevents duplicate daily attendance and avoids fabricating exit timestamps when GPS drops.
 */
class GeofenceAttendanceEngine(private val db: AppDatabase) {
    private var candidateCentreId: String? = null
    private var candidateEnteredAtMs: Long = 0L
    private var candidateOutsideCentreId: String? = null
    private var candidateOutsideSinceMs: Long = 0L

    suspend fun evaluate(
        technicianId: String,
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float,
        timestampMs: Long,
        defaultRadiusMeters: Float = 100f,
        minDwellMinutes: Int = 3,
        maxAccuracyMeters: Float = 50f,
    ): GeofenceEvent {
        if (accuracyMeters > maxAccuracyMeters) return GeofenceEvent.None

        val centres = db.centreDao().getAllCentres()
        if (centres.isEmpty()) return GeofenceEvent.None

        val nearest = centres.minByOrNull {
            GeoMath.distanceMeters(latitude, longitude, it.latitude, it.longitude)
        } ?: return GeofenceEvent.None
        val dist = GeoMath.distanceMeters(latitude, longitude, nearest.latitude, nearest.longitude)
        val radius = if (nearest.geofenceRadiusMeters > 0f) nearest.geofenceRadiusMeters else defaultRadiusMeters
        val dwellMs = minDwellMinutes * 60_000L

        val activeVisit = db.attendanceVisitDao().getActiveVisit()
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timestampMs))

        if (activeVisit == null) {
            if (dist <= radius) {
                if (candidateCentreId != nearest.centreId) {
                    candidateCentreId = nearest.centreId
                    candidateEnteredAtMs = timestampMs
                    return GeofenceEvent.Approaching(nearest, dist)
                }
                if (timestampMs - candidateEnteredAtMs >= dwellMs) {
                    val visit = CentreVisitEntity(
                        operationId = "VISIT-${UUID.randomUUID()}",
                        technicianId = technicianId,
                        centreId = nearest.centreId,
                        centreName = nearest.name,
                        visitDateIso = todayIso,
                        entryTimestampMs = candidateEnteredAtMs,
                        synced = false,
                        isDemo = nearest.isDemo,
                    )
                    db.attendanceVisitDao().insertVisit(visit)

                    val existingAtt = db.attendanceVisitDao().getAttendanceForDay(technicianId, todayIso)
                    var marked = false
                    if (existingAtt == null) {
                        db.attendanceVisitDao().insertAttendance(
                            AttendanceRecordEntity(
                                operationId = "ATT-$technicianId-$todayIso",
                                technicianId = technicianId,
                                dateIso = todayIso,
                                shiftStartMs = candidateEnteredAtMs,
                                shiftEndMs = null,
                                autoMarkedAtCentreId = nearest.centreId,
                                autoMarkedAtCentreName = nearest.name,
                                status = "PRESENT",
                                synced = false,
                                isDemo = nearest.isDemo,
                            )
                        )
                        marked = true
                    } else if (existingAtt.autoMarkedAtCentreId == null) {
                        db.attendanceVisitDao().updateAttendance(
                            existingAtt.copy(
                                autoMarkedAtCentreId = nearest.centreId,
                                autoMarkedAtCentreName = nearest.name,
                                status = "PRESENT",
                                synced = false,
                            )
                        )
                        marked = true
                    }
                    candidateCentreId = null
                    return GeofenceEvent.Entered(nearest, marked)
                }
                return GeofenceEvent.Approaching(nearest, dist)
            } else {
                candidateCentreId = null
                if (dist <= 500.0) {
                    return GeofenceEvent.Approaching(nearest, dist)
                }
            }
        } else {
            val activeCentre = centres.firstOrNull { it.centreId == activeVisit.centreId }
            val activeDist = if (activeCentre != null) {
                GeoMath.distanceMeters(latitude, longitude, activeCentre.latitude, activeCentre.longitude)
            } else dist
            val exitThreshold = (activeCentre?.geofenceRadiusMeters ?: defaultRadiusMeters) + 40f

            if (activeDist > exitThreshold) {
                if (candidateOutsideCentreId != activeVisit.centreId) {
                    candidateOutsideCentreId = activeVisit.centreId
                    candidateOutsideSinceMs = timestampMs
                } else if (timestampMs - candidateOutsideSinceMs >= dwellMs) {
                    val durationMin = ((candidateOutsideSinceMs - activeVisit.entryTimestampMs) / 60_000L)
                        .toInt().coerceAtLeast(1)
                    db.attendanceVisitDao().updateVisit(
                        activeVisit.copy(
                            exitTimestampMs = candidateOutsideSinceMs,
                            exitConfirmed = true,
                            durationMinutes = durationMin,
                            synced = false,
                        )
                    )
                    candidateOutsideCentreId = null
                    return GeofenceEvent.Exited(activeVisit.centreName, durationMin)
                }
            } else {
                candidateOutsideCentreId = null
            }
        }
        return GeofenceEvent.None
    }

    suspend fun markUnconfirmedExitOnShiftEnd() {
        val activeVisit = db.attendanceVisitDao().getActiveVisit() ?: return
        db.attendanceVisitDao().updateVisit(
            activeVisit.copy(
                exitTimestampMs = null,
                exitConfirmed = false,
                exitUnconfirmedReason = "Shift ended before GPS exit confirmation",
                synced = false,
            )
        )
    }
}
