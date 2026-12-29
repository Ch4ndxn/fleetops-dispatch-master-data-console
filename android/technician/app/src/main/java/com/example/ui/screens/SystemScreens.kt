package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.core.DeviceTelemetrySnapshot
import com.example.data.local.GpsPingEntity
import com.example.data.local.RemoteConfigEntity
import com.example.data.local.SyncQueueEntity
import com.example.data.repository.SyncStatusState
import com.example.service.TrackingServiceState
import com.example.ui.components.FleetOpsSubTopBar
import com.example.ui.components.InfoMetricRow
import com.example.ui.components.StatusPill
import com.example.ui.components.formatDateTimeShort
import com.example.ui.components.openExternalUrl
import com.example.ui.theme.FleetOpsThemeTokens

@Composable
fun DiagnosticsScreen(
    deviceId: String,
    isSupabaseConfigured: Boolean,
    telemetry: DeviceTelemetrySnapshot,
    trackingState: TrackingServiceState,
    latestPing: GpsPingEntity?,
    pendingOfflineCount: Int,
    remoteConfig: RemoteConfigEntity,
    lastSyncMs: Long,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onLoadDemo: () -> Unit,
    onClearDemo: () -> Unit,
) {
    val colors = FleetOpsThemeTokens.colors
    Scaffold(topBar = { FleetOpsSubTopBar("Device Diagnostics", onBack) }) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, colors.cardBorder)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text("Live Device Telemetry", style = MaterialTheme.typography.titleMedium)
                            OutlinedButton(onClick = onRefresh) {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Refresh")
                            }
                        }
                        InfoMetricRow("Device ID", deviceId, mono = true)
                        InfoMetricRow("Device Model", telemetry.deviceModel)
                        InfoMetricRow("Android Version", telemetry.androidVersion)
                        InfoMetricRow("App Version", telemetry.appVersion, mono = true)
                        InfoMetricRow("Battery", "${if (telemetry.batteryPercent >= 0) "${telemetry.batteryPercent}%" else "--"} (${if (telemetry.isCharging) "Charging" else "Discharging"})", mono = true)
                        InfoMetricRow("Battery Saver", if (telemetry.isBatterySaver) "ON (May throttle GPS)" else "OFF")
                        InfoMetricRow("GPS Provider", if (telemetry.gpsEnabled) "ENABLED" else "DISABLED")
                        InfoMetricRow("Location Permission", telemetry.locationPermissionSummary, mono = true)
                        InfoMetricRow("Connectivity", "${if (telemetry.internetConnected) "CONNECTED" else "DISCONNECTED"} (${telemetry.networkType})")
                        InfoMetricRow("Tracking Service", if (trackingState.isRunning) "ACTIVE (${trackingState.trackingMode})" else "STOPPED")
                        InfoMetricRow("Last Heartbeat", formatDateTimeShort(trackingState.lastHeartbeatMs), mono = true)
                        InfoMetricRow("Last Successful Sync", formatDateTimeShort(lastSyncMs), mono = true)
                        InfoMetricRow("Pending Offline Queue", "$pendingOfflineCount record(s)", mono = true)
                        InfoMetricRow("Supabase Backend", if (isSupabaseConfigured) "CONFIGURED" else "MISSING SECRETS")
                    }
                }
            }
            item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, colors.cardBorder)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Last Known Location (Persistent)", style = MaterialTheme.typography.titleMedium)
                        if (latestPing == null) {
                            Text("No GPS coordinates recorded yet. Start Shift with location permission granted.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            InfoMetricRow("Coordinates", "${"%.5f".format(latestPing.latitude)}, ${"%.5f".format(latestPing.longitude)}", mono = true)
                            InfoMetricRow("Accuracy", "±${latestPing.accuracyMeters.toInt()} m", mono = true)
                            InfoMetricRow("Speed", "${"%.1f".format(latestPing.speedMps * 3.6f)} km/h", mono = true)
                            InfoMetricRow("Recorded At", formatDateTimeShort(latestPing.deviceTimestampMs), mono = true)
                            InfoMetricRow("Synced", if (latestPing.synced) "YES" else "BUFFERED OFFLINE")
                        }
                    }
                }
            }
            item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, colors.cardBorder)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Remote Configuration (Cached)", style = MaterialTheme.typography.titleMedium)
                        InfoMetricRow("Moving / Approaching / Stationary", "${remoteConfig.gpsMovingIntervalSec}s / ${remoteConfig.gpsApproachingIntervalSec}s / ${remoteConfig.gpsStationaryIntervalSec}s", mono = true)
                        InfoMetricRow("Heartbeat Interval", "${remoteConfig.heartbeatIntervalSec}s", mono = true)
                        InfoMetricRow("Geofence Radius / Dwell", "${remoteConfig.geofenceRadiusMeters.toInt()}m / ${remoteConfig.minDwellMinutes} min", mono = true)
                        InfoMetricRow("Low Battery Thresholds", "${remoteConfig.lowBatteryThresholdsCsv}%", mono = true)
                        InfoMetricRow("Self Assignment", if (remoteConfig.allowSelfAssignment) "ALLOWED" else "DISABLED")
                    }
                }
            }
            item {
                Surface(shape = MaterialTheme.shapes.large, color = colors.warningContainer.copy(alpha = 0.6f), border = BorderStroke(1.dp, colors.warning.copy(alpha = 0.4f))) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Offline Sandbox Controls (Local Only)", style = MaterialTheme.typography.titleSmall)
                        Text("Load clearly badged [DEMO] local records to preview all KPI cards, map markers, spare bag deductions, and route screens without touching production Supabase.", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(onClick = onLoadDemo, modifier = Modifier.weight(1f).testTag("diagnostics_load_demo")) {
                                Text("Load [DEMO]")
                            }
                            OutlinedButton(onClick = onClearDemo, modifier = Modifier.weight(1f).testTag("diagnostics_clear_demo")) {
                                Text("Clear [DEMO]")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SyncStatusScreen(
    syncState: SyncStatusState,
    pendingQueue: List<SyncQueueEntity>,
    recentPings: List<GpsPingEntity>,
    onBack: () -> Unit,
    onSyncNow: () -> Unit,
) {
    val colors = FleetOpsThemeTokens.colors
    Scaffold(topBar = { FleetOpsSubTopBar("Synchronization Status", onBack) }) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, colors.cardBorder)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text("Sync Engine", style = MaterialTheme.typography.titleMedium)
                            StatusPill(
                                syncState.status,
                                if (syncState.status == "ONLINE") colors.successContainer else colors.warningContainer,
                                if (syncState.status == "ONLINE") colors.onSuccessContainer else colors.onWarningContainer,
                            )
                        }
                        InfoMetricRow("Last Successful Sync", formatDateTimeShort(syncState.lastSyncMs), mono = true)
                        InfoMetricRow("Queued Operations", "${pendingQueue.size}", mono = true)
                        InfoMetricRow("Buffered GPS Pings", "${recentPings.count { !it.synced }}", mono = true)
                        if (!syncState.lastError.isNullOrBlank()) {
                            Text("Last Error: ${syncState.lastError}", style = MaterialTheme.typography.bodySmall, color = colors.critical)
                        }
                        Button(onClick = onSyncNow, modifier = Modifier.fillMaxWidth().testTag("sync_now_button")) {
                            Icon(Icons.Default.Sync, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Sync Now")
                        }
                    }
                }
            }
            item { Text("Pending Outbox Queue (${pendingQueue.size})", style = MaterialTheme.typography.titleMedium) }
            items(pendingQueue, key = { it.operationId }) { q ->
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, colors.cardBorder)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text(q.entityType, style = MaterialTheme.typography.titleSmall)
                            StatusPill("${q.status} (${q.retryCount})", colors.warningContainer, colors.onWarningContainer)
                        }
                        Text("opId: ${q.operationId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!q.lastError.isNullOrBlank()) Text(q.lastError, style = MaterialTheme.typography.bodySmall, color = colors.critical)
                    }
                }
            }
        }
    }
}

@Composable
fun AppUpdatesScreen(
    remoteConfig: RemoteConfigEntity,
    pendingOfflineCount: Int,
    onBack: () -> Unit,
    onCheckUpdates: () -> Unit,
    onOpenWebConsole: () -> Unit,
) {
    val context = LocalContext.current
    val colors = FleetOpsThemeTokens.colors
    val hasUpdate = remoteConfig.latestAppVersionCode > BuildConfig.VERSION_CODE

    Scaffold(topBar = { FleetOpsSubTopBar("App Updates (OTA)", onBack) }) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, colors.cardBorder)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text("Native APK Updates", style = MaterialTheme.typography.titleMedium)
                            StatusPill(
                                if (hasUpdate) "UPDATE AVAILABLE" else "UP TO DATE",
                                if (hasUpdate) colors.warningContainer else colors.successContainer,
                                if (hasUpdate) colors.onWarningContainer else colors.onSuccessContainer,
                            )
                        }
                        InfoMetricRow("Installed Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", mono = true)
                        InfoMetricRow("Latest Version", "${remoteConfig.latestAppVersionName} (${remoteConfig.latestAppVersionCode})", mono = true)
                        InfoMetricRow("Min Supported Code", "${remoteConfig.minSupportedAppVersionCode}", mono = true)
                        InfoMetricRow("APK Size", if (remoteConfig.latestApkSizeMb > 0) "${remoteConfig.latestApkSizeMb} MB" else "--", mono = true)
                        InfoMetricRow("SHA-256 Checksum", remoteConfig.latestApkSha256.ifBlank { "Awaiting release metadata" }, mono = true)
                        if (pendingOfflineCount > 0) {
                            Text("Safe guard: sync $pendingOfflineCount pending offline record(s) before upgrading APK.", style = MaterialTheme.typography.bodySmall, color = colors.warning)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onCheckUpdates, modifier = Modifier.weight(1f)) {
                                Text("Check Now")
                            }
                            Button(
                                onClick = { openExternalUrl(context, remoteConfig.latestApkUrl) },
                                enabled = hasUpdate && remoteConfig.latestApkUrl.startsWith("https://"),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Default.SystemUpdate, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Download")
                            }
                        }
                    }
                }
            }
            item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, colors.cardBorder)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("WebView Remote UI Updates", style = MaterialTheme.typography.titleMedium)
                        Text("The embedded FleetOps WebApp loads updates directly from the hosted console without reinstalling the native APK.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = onOpenWebConsole, modifier = Modifier.fillMaxWidth()) {
                            Text("Open Hosted WebApp Console")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HelpSupportScreen(onBack: () -> Unit) {
    val colors = FleetOpsThemeTokens.colors
    Scaffold(topBar = { FleetOpsSubTopBar("Help & Support", onBack) }) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, colors.cardBorder)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Android Tracking Restrictions & Safety", style = MaterialTheme.typography.titleMedium)
                        Text("• Routine GPS tracking only runs during an authorized active shift with a persistent notification.", style = MaterialTheme.typography.bodySmall)
                        Text("• Tracking cannot operate if the phone is powered off, force-stopped in Settings, or restricted by OEM aggressive battery killers.", style = MaterialTheme.typography.bodySmall)
                        Text("• Always disable battery optimization for FleetOps Tech on Xiaomi/Vivo/Oppo/Realme devices for reliable locked-screen tracking.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, colors.cardBorder)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("EV High-Voltage Repair Safety", style = MaterialTheme.typography.titleMedium)
                        Text("1. Power down ignition and isolate HV service disconnect before servicing motor controllers or DC-DC converters.", style = MaterialTheme.typography.bodySmall)
                        Text("2. Wear insulated gloves (Class 0) and verify zero voltage before touching orange HV cables.", style = MaterialTheme.typography.bodySmall)
                        Text("3. Capture clear before/after photos and upload signed Job Cards for admin verification.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, colors.cardBorder)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Privacy & Supabase Setup", style = MaterialTheme.typography.titleMedium)
                        Text("Only public anon keys are referenced via BuildConfig. Service-role keys and signing keystores are never shipped in the APK.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        InfoMetricRow("Package ID", "com.zenfleet.dlv", mono = true)
                        InfoMetricRow("Console URL", "fleetops-dispatch-master-data-console.onrender.com", mono = true)
                    }
                }
            }
        }
    }
}
