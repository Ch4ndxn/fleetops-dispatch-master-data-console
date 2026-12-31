package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.FleetOpsApp
import com.example.MainActivity
import com.example.R
import com.example.core.DeviceTelemetryCollector
import com.example.core.ActivityClock
import com.example.core.GeoMath
import com.example.core.ShiftActivity
import com.example.core.GeofenceAttendanceEngine
import com.example.core.GeofenceEvent
import com.example.data.local.GpsPingEntity
import com.example.data.local.NotificationEntity
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

data class TrackingServiceState(
    val isRunning: Boolean = false,
    val activity: ShiftActivity = ShiftActivity(),
    val trackingMode: String = "IDLE", // MOVING, APPROACHING, STATIONARY, HEARTBEAT, IDLE
    val currentIntervalSec: Int = 5,
    val lastHeartbeatMs: Long = 0L,
    val fixTimeMs: Long = 0L,
    val lastLatitude: Double? = null,
    val lastLongitude: Double? = null,
    val lastAccuracyMeters: Float? = null,
    val speedKmh: Float? = null,
    val lastError: String? = null,
)

/**
 * Native Android Foreground Location Service running independently of WebView/UI.
 * Uses adaptive intervals (5s moving, 5s approaching centre, 10s stationary, 60s heartbeat),
 * persists offline GPS records in Room with unique operation IDs, emits low-battery alerts
 * (20%, 10%, 5%), evaluates centre geofences, and syncs to Supabase when connected.
 */
class GpsTrackingService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var fusedClient: FusedLocationProviderClient
    private lateinit var locationManager: LocationManager
    private lateinit var telemetryCollector: DeviceTelemetryCollector
    private lateinit var geofenceEngine: GeofenceAttendanceEngine

    private var heartbeatJob: Job? = null
    private var currentIntervalSec: Int = 5
    private var currentMode: String = "MOVING"
    private var fusedRegistered = false
    private var fallbackRegistered = false

    private val fusedCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { handleLocationUpdate(it) }
        }
    }

    private val fallbackListener = LocationListener { location ->
        handleLocationUpdate(location)
    }

    override fun onCreate() {
        super.onCreate()
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        telemetryCollector = DeviceTelemetryCollector(this)
        val app = application as FleetOpsApp
        geofenceEngine = GeofenceAttendanceEngine(app.container.database)
        createNotificationChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SHIFT -> {
                stopTrackingAndShift()
                return START_NOT_STICKY
            }
            else -> {
                startForeground(NOTIFICATION_ID, buildTrackingNotification("Initializing GPS & telemetry..."))
                startTracking()
                return START_STICKY
            }
        }
    }

    private fun startTracking() {
        val app = application as FleetOpsApp
        if (!app.container.sessionStore.isShiftActive()) {
            stopSelf()
            return
        }
        _state.value = _state.value.copy(isRunning = true, trackingMode = currentMode, lastError = null)
        LiveShift.start(this)
        requestLocationUpdates(intervalSec = 5)
        startHeartbeatLoop()
    }

    private fun stopTrackingAndShift() {
        LiveShift.stop()
        val app = application as FleetOpsApp
        app.container.sessionStore.setShiftActive(false)
        heartbeatJob?.cancel()
        stopLocationUpdates()
        serviceScope.launch {
            runCatching { geofenceEngine.markUnconfirmedExitOnShiftEnd() }
            runCatching { app.container.repository.syncPendingData() }
        }
        _state.value = TrackingServiceState(isRunning = false, trackingMode = "IDLE")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    @SuppressLint("MissingPermission")
    private fun requestLocationUpdates(intervalSec: Int) {
        val hasFine = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            _state.value = _state.value.copy(lastError = "Location permission denied")
            updateNotification("Location permission required for shift GPS.")
            return
        }

        stopLocationUpdates()
        currentIntervalSec = intervalSec
        val intervalMs = intervalSec * 1000L

        val generation = ++requestGeneration
        fun fallback() {
            if (generation != requestGeneration || !_state.value.isRunning || fallbackRegistered) return
            runCatching {
                val provider = if (hasFine && locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER))
                    LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER
                locationManager.requestLocationUpdates(provider, intervalMs, 0f, fallbackListener, Looper.getMainLooper())
                fallbackRegistered = true
            }.onFailure { err ->
                _state.value = _state.value.copy(lastError = err.message ?: "GPS unavailable")
            }
        }
        runCatching {
            val req = LocationRequest.Builder(
                if (hasFine) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                intervalMs
            )
                .setWaitForAccurateLocation(false)
                .setMaxUpdateDelayMillis(0L)
                .setMinUpdateIntervalMillis((intervalMs / 2).coerceAtLeast(5_000L))
                .build()
            fusedClient.requestLocationUpdates(req, fusedCallback, Looper.getMainLooper())
                .addOnFailureListener { fallback() }
            fusedRegistered = true
            watchdog = serviceScope.launch(Dispatchers.Main) {
                while (generation == requestGeneration && !fallbackRegistered) {
                    delay(20_000L)
                    if (System.currentTimeMillis() - _state.value.fixTimeMs >= 20_000L) fallback()
                }
            }
        }.onFailure { fallback() }
    }

    private var requestGeneration = 0
    private var watchdog: Job? = null

    private fun stopLocationUpdates() {
        requestGeneration++
        watchdog?.cancel()
        if (fusedRegistered) {
            runCatching { fusedClient.removeLocationUpdates(fusedCallback) }
            fusedRegistered = false
        }
        if (fallbackRegistered) {
            runCatching { locationManager.removeUpdates(fallbackListener) }
            fallbackRegistered = false
        }
    }

    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = serviceScope.launch {
            while (isActive) {
                val app = application as FleetOpsApp
                val cfg = app.container.database.remoteConfigDao().getConfig()
                val heartbeatSec = cfg?.heartbeatIntervalSec ?: 60
                val telemetry = telemetryCollector.capture()

                evaluateLowBatteryAlerts(telemetry.batteryPercent, telemetry.isCharging, cfg?.lowBatteryThresholdsCsv ?: "20,10,5")

                _state.value = _state.value.copy(lastHeartbeatMs = telemetry.capturedAtMs)
                runCatching {
                    if (telemetry.internetConnected) {
                        app.container.repository.syncPendingData()
                    }
                }

                updateNotification(
                    "GPS: $currentMode (${currentIntervalSec}s) • Battery: ${if (telemetry.batteryPercent >= 0) "${telemetry.batteryPercent}%" else "--"} • ${telemetry.networkType}"
                )
                delay(heartbeatSec * 1000L)
            }
        }
    }

    private var activityStart = 0L
    private var clock = ActivityClock()

    @Synchronized private fun trackActivity(start:Long, location:Location, site:String?, hasSites:Boolean) {
        val store=(application as FleetOpsApp).container.sessionStore
        if(!store.isShiftActive() || start!=store.getShiftStartedAtMs() || !_state.value.isRunning) return
        val prefs=getSharedPreferences("shift_activity", MODE_PRIVATE)
        if(activityStart!=start){
            activityStart=start
            clock=ActivityClock(if(prefs.getLong("start",0L)==start) ShiftActivity(
                travel=prefs.getLong("travel",0L),idle=prefs.getLong("idle",0L),inside=prefs.getLong("inside",0L)
            ) else ShiftActivity())
        }
        val result=clock.sample(location.time,location.latitude,location.longitude,
            if(location.hasAccuracy() && System.currentTimeMillis()-location.time in -5000L..60000L) location.accuracy.toDouble() else Double.NaN,
            if(location.hasSpeed()) location.speed.toDouble() else null,site,hasSites)
        prefs.edit().putLong("start",start).putLong("travel",result.travel)
            .putLong("idle",result.idle).putLong("inside",result.inside).apply()
        _state.value=_state.value.copy(activity=result)
    }

    private fun handleLocationUpdate(location: Location) {
        serviceScope.launch {
            val app = application as FleetOpsApp
            val session = app.container.sessionStore.loadSession()
            if (session == null || !app.container.sessionStore.isShiftActive()) return@launch
            val techId = session.employeeId.ifBlank { session.userId }
            val shiftStart = app.container.sessionStore.getShiftStartedAtMs() ?: return@launch
            if (location.time < shiftStart || location.time <= _state.value.fixTimeMs) return@launch
            _state.value = _state.value.copy(fixTimeMs = location.time,
                lastLatitude = location.latitude, lastLongitude = location.longitude,
                lastAccuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
                speedKmh = if (location.hasSpeed()) location.speed * 3.6f else null, lastError = null)
            LiveShift.onFix()
            val deviceId = app.container.sessionStore.getOrCreateDeviceId()
            val telemetry = telemetryCollector.capture()
            val cfg = app.container.database.remoteConfigDao().getConfig()

            val sites=app.container.database.centreDao().getAllCentres()
                .filter { it.latitude!=0.0 && it.longitude!=0.0 }
            val nearby=sites.map { it.name to GeoMath.distanceMeters(location.latitude,location.longitude,it.latitude,it.longitude) }
                .minByOrNull { it.second }?.takeIf { it.second<=200.0 }?.first
            trackActivity(shiftStart,location,nearby,sites.isNotEmpty())

            val event = geofenceEngine.evaluate(
                technicianId = techId,
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyMeters = location.accuracy,
                timestampMs = location.time.takeIf { it > 0L } ?: System.currentTimeMillis(),
                defaultRadiusMeters = cfg?.geofenceRadiusMeters ?: 100f,
                minDwellMinutes = cfg?.minDwellMinutes ?: 3,
                maxAccuracyMeters = cfg?.maxGpsAccuracyMeters ?: 50f,
            )

            // Adaptive interval selection
            val (nextMode, nextIntervalSec) = when {
                event is GeofenceEvent.Approaching -> "APPROACHING" to 5
                location.hasSpeed() && location.speed >= 1.5f -> "MOVING" to 5
                else -> "STATIONARY" to 10
            }
            if (nextMode != currentMode || nextIntervalSec != currentIntervalSec) {
                currentMode = nextMode
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    if (_state.value.isRunning && nextIntervalSec != currentIntervalSec) requestLocationUpdates(nextIntervalSec)
                }
            }

            if (event is GeofenceEvent.Entered) {
                app.container.database.notificationDao().insert(
                    NotificationEntity(
                        notificationId = "GEO-IN-${UUID.randomUUID()}",
                        category = "GPS",
                        title = "Arrived at ${event.centre.name}",
                        body = if (event.attendanceMarked) "Automatic daily attendance marked." else "Visit session started.",
                        severity = "INFO",
                        deepLinkRoute = "attendance",
                    )
                )
            } else if (event is GeofenceEvent.Exited) {
                app.container.database.notificationDao().insert(
                    NotificationEntity(
                        notificationId = "GEO-OUT-${UUID.randomUUID()}",
                        category = "GPS",
                        title = "Exited ${event.centreName}",
                        body = "Visit session saved (${event.durationMinutes} min).",
                        severity = "INFO",
                        deepLinkRoute = "attendance",
                    )
                )
            }

            val ping = GpsPingEntity(
                operationId = "GPS-${UUID.randomUUID()}",
                technicianId = techId,
                deviceId = deviceId,
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyMeters = location.accuracy,
                speedMps = if (location.hasSpeed()) location.speed else 0f,
                bearingDeg = if (location.hasBearing()) location.bearing else 0f,
                altitudeMeters = if (location.hasAltitude()) location.altitude else null,
                deviceTimestampMs = location.time.takeIf { it > 0L } ?: System.currentTimeMillis(),
                batteryPercent = telemetry.batteryPercent,
                isCharging = telemetry.isCharging,
                isBatterySaver = telemetry.isBatterySaver,
                networkStatus = telemetry.networkType,
                appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                dutyStatus = "ON_DUTY",
                trackingMode = currentMode,
                synced = false,
            )

            if (!app.container.sessionStore.isShiftActive() ||
                app.container.sessionStore.getShiftStartedAtMs() != shiftStart) return@launch
            app.container.database.gpsDao().insertPing(ping.copy(technicianId = "LOCAL:$techId", synced = true))
            _state.value = _state.value.copy(
                isRunning = true,
                trackingMode = currentMode,
                currentIntervalSec = currentIntervalSec,
            )
        }
    }

    private suspend fun evaluateLowBatteryAlerts(batteryPct: Int, isCharging: Boolean, thresholdsCsv: String) {
        if (batteryPct < 0) return
        val app = application as FleetOpsApp
        val store = app.container.sessionStore
        if (isCharging || batteryPct > 25) {
            store.setLastAlertedBatteryThreshold(100)
            return
        }
        val thresholds = thresholdsCsv.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .sortedDescending()
        val lastAlerted = store.getLastAlertedBatteryThreshold()
        for (threshold in thresholds) {
            if (batteryPct <= threshold && threshold < lastAlerted) {
                store.setLastAlertedBatteryThreshold(threshold)
                val title = "Low Phone Battery ($batteryPct%)"
                val body = "Below $threshold% threshold. Connect charger soon to maintain shift GPS tracking."
                app.container.database.notificationDao().insert(
                    NotificationEntity(
                        notificationId = "BAT-$threshold-${System.currentTimeMillis() / 600_000L}",
                        category = "BATTERY",
                        title = title,
                        body = body,
                        severity = if (threshold <= 10) "CRITICAL" else "WARNING",
                        deepLinkRoute = "diagnostics",
                    )
                )
                postAlertNotification(title, body, threshold)
                break
            }
        }
    }

    private fun buildTrackingNotification(content: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, GpsTrackingService::class.java).apply { action = ACTION_STOP_SHIFT },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_TRACKING_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.notification_tracking_title))
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.action_end_shift), stopIntent)
            .build()
    }

    private fun updateNotification(content: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildTrackingNotification(content))
    }

    private fun postAlertNotification(title: String, body: String, id: Int) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notif = NotificationCompat.Builder(this, CHANNEL_ALERTS_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        nm.notify(2000 + id, notif)
    }

    override fun onDestroy() {
        LiveShift.stop()
        heartbeatJob?.cancel()
        stopLocationUpdates()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_TRACKING_ID = "fleetops_tracking_channel"
        const val CHANNEL_ALERTS_ID = "fleetops_alerts_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START_SHIFT = "com.zenfleet.dlv.START_SHIFT"
        const val ACTION_STOP_SHIFT = "com.zenfleet.dlv.STOP_SHIFT"

        private val _state = MutableStateFlow(TrackingServiceState())
        val state: StateFlow<TrackingServiceState> = _state

        fun createNotificationChannels(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_TRACKING_ID,
                        context.getString(R.string.notification_channel_tracking),
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = context.getString(R.string.notification_channel_tracking_desc)
                    }
                )
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ALERTS_ID,
                        context.getString(R.string.notification_channel_alerts),
                        NotificationManager.IMPORTANCE_HIGH
                    )
                )
            }
        }

        fun start(context: Context) {
            val intent = Intent(context, GpsTrackingService::class.java).apply { action = ACTION_START_SHIFT }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            LiveShift.stop()
            val intent = Intent(context, GpsTrackingService::class.java).apply { action = ACTION_STOP_SHIFT }
            runCatching { context.startService(intent) }
        }
    }
}
