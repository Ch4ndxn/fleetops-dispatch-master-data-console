package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AuthTokenRequest(
    val email: String? = null,
    val phone: String? = null,
    val password: String? = null,
    @Json(name = "refresh_token") val refreshToken: String? = null,
)

@JsonClass(generateAdapter = true)
data class AuthUserDto(
    val id: String,
    val email: String? = null,
    val phone: String? = null,
)

@JsonClass(generateAdapter = true)
data class AuthTokenResponse(
    @Json(name = "access_token") val accessToken: String,
    @Json(name = "refresh_token") val refreshToken: String,
    @Json(name = "expires_in") val expiresIn: Long = 3600L,
    val user: AuthUserDto? = null,
)

@JsonClass(generateAdapter = true)
data class TechnicianProfileDto(
    @Json(name = "technician_id") val technicianId: String,
    @Json(name = "employee_id") val employeeId: String,
    @Json(name = "full_name") val fullName: String,
    val email: String? = null,
    val phone: String? = null,
    val city: String? = null,
    val region: String? = null,
    val oem: String? = null,
    val vendor: String? = null,
    @Json(name = "reporting_manager") val reportingManager: String? = null,
    val specialization: String? = null,
    @Json(name = "avatar_url") val avatarUrl: String? = null,
    @Json(name = "is_active") val isActive: Boolean = true,
)

@JsonClass(generateAdapter = true)
data class GpsLocationPayloadDto(
    @Json(name = "operation_id") val operationId: String,
    @Json(name = "technician_id") val technicianId: String,
    @Json(name = "device_id") val deviceId: String,
    val latitude: Double,
    val longitude: Double,
    @Json(name = "accuracy_meters") val accuracyMeters: Float,
    @Json(name = "speed_mps") val speedMps: Float,
    @Json(name = "bearing_deg") val bearingDeg: Float,
    @Json(name = "altitude_meters") val altitudeMeters: Double? = null,
    @Json(name = "device_timestamp_ms") val deviceTimestampMs: Long,
    @Json(name = "battery_percent") val batteryPercent: Int,
    @Json(name = "is_charging") val isCharging: Boolean,
    @Json(name = "is_battery_saver") val isBatterySaver: Boolean,
    @Json(name = "network_status") val networkStatus: String,
    @Json(name = "app_version") val appVersion: String,
    @Json(name = "duty_status") val dutyStatus: String,
    @Json(name = "tracking_mode") val trackingMode: String,
)

@JsonClass(generateAdapter = true)
data class LastKnownLocationDto(
    @Json(name = "technician_id") val technicianId: String,
    @Json(name = "device_id") val deviceId: String,
    val latitude: Double,
    val longitude: Double,
    @Json(name = "accuracy_meters") val accuracyMeters: Float,
    @Json(name = "speed_mps") val speedMps: Float,
    @Json(name = "last_gps_timestamp_ms") val lastGpsTimestampMs: Long,
    @Json(name = "battery_percent") val batteryPercent: Int,
    @Json(name = "is_charging") val isCharging: Boolean,
    @Json(name = "last_centre_name") val lastCentreName: String? = null,
    @Json(name = "network_status") val networkStatus: String,
    @Json(name = "duty_status") val dutyStatus: String,
    @Json(name = "app_version") val appVersion: String,
)

@JsonClass(generateAdapter = true)
data class DeviceTelemetryDto(
    @Json(name = "technician_id") val technicianId: String,
    @Json(name = "device_id") val deviceId: String,
    @Json(name = "battery_percent") val batteryPercent: Int,
    @Json(name = "is_charging") val isCharging: Boolean,
    @Json(name = "is_battery_saver") val isBatterySaver: Boolean,
    @Json(name = "gps_enabled") val gpsEnabled: Boolean,
    @Json(name = "location_permission") val locationPermission: String,
    @Json(name = "internet_connected") val internetConnected: Boolean,
    @Json(name = "network_type") val networkType: String,
    @Json(name = "device_model") val deviceModel: String,
    @Json(name = "android_version") val androidVersion: String,
    @Json(name = "app_version") val appVersion: String,
    @Json(name = "tracking_service_active") val trackingServiceActive: Boolean,
    @Json(name = "pending_offline_records") val pendingOfflineRecords: Int,
    @Json(name = "heartbeat_timestamp_ms") val heartbeatTimestampMs: Long,
)

@JsonClass(generateAdapter = true)
data class RemoteConfigDto(
    @Json(name = "gps_moving_interval_sec") val gpsMovingIntervalSec: Int = 30,
    @Json(name = "gps_approaching_interval_sec") val gpsApproachingIntervalSec: Int = 15,
    @Json(name = "gps_stationary_interval_sec") val gpsStationaryIntervalSec: Int = 180,
    @Json(name = "heartbeat_interval_sec") val heartbeatIntervalSec: Int = 60,
    @Json(name = "geofence_radius_meters") val geofenceRadiusMeters: Float = 100f,
    @Json(name = "min_dwell_minutes") val minDwellMinutes: Int = 3,
    @Json(name = "max_gps_accuracy_meters") val maxGpsAccuracyMeters: Float = 50f,
    @Json(name = "default_nearby_radius_km") val defaultNearbyRadiusKm: Int = 25,
    @Json(name = "low_battery_thresholds") val lowBatteryThresholds: String = "20,10,5",
    @Json(name = "allow_self_assignment") val allowSelfAssignment: Boolean = true,
    @Json(name = "min_supported_version_code") val minSupportedVersionCode: Int = 1,
    @Json(name = "latest_version_name") val latestVersionName: String = "1.0.0",
    @Json(name = "latest_version_code") val latestVersionCode: Int = 1,
    @Json(name = "latest_apk_url") val latestApkUrl: String = "",
    @Json(name = "latest_apk_sha256") val latestApkSha256: String = "",
    @Json(name = "latest_release_notes") val latestReleaseNotes: String = "",
    @Json(name = "latest_apk_size_mb") val latestApkSizeMb: Double = 0.0,
    @Json(name = "update_mandatory") val updateMandatory: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class GenericSyncPayloadDto(
    @Json(name = "operation_id") val operationId: String,
    @Json(name = "technician_id") val technicianId: String,
    @Json(name = "entity_type") val entityType: String,
    @Json(name = "payload_json") val payloadJson: String,
    @Json(name = "created_at_ms") val createdAtMs: Long,
)
