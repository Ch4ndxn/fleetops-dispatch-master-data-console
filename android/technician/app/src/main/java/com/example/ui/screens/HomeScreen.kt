package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.core.DeviceTelemetrySnapshot
import com.example.core.LocalAppLabels
import com.example.data.local.AttendanceRecordEntity
import com.example.data.local.CentreVisitEntity
import com.example.data.local.RouteStopEntity
import com.example.data.local.SpareBagItemEntity
import com.example.data.local.TicketEntity
import com.example.data.repository.SyncStatusState
import com.example.data.security.TechnicianSession
import com.example.service.TrackingServiceState
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatTimeShort
import com.example.ui.theme.Emerald500
import com.example.ui.theme.FleetOpsThemeTokens
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.Navy900
import com.example.ui.theme.Navy950
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    session: TechnicianSession,
    isShiftActive: Boolean,
    telemetry: DeviceTelemetrySnapshot,
    trackingState: TrackingServiceState,
    syncState: SyncStatusState,
    pendingOfflineCount: Int,
    activeVisit: CentreVisitEntity?,
    todayAttendance: AttendanceRecordEntity?,
    tickets: List<TicketEntity>,
    routeStops: List<RouteStopEntity>,
    spareItems: List<SpareBagItemEntity>,
    unreadNotifications: Int,
    onStartShift: () -> Unit,
    onEndShift: () -> Unit,
    onOpenJobsFiltered: (Int) -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenAttendance: () -> Unit,
    onOpenRoutePlan: () -> Unit,
    onOpenSpareBag: () -> Unit,
    onOpenSyncStatus: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenAppUpdates: () -> Unit,
) {
    val labels = LocalAppLabels.current
    val colors = FleetOpsThemeTokens.colors
    val context = LocalContext.current
    val avatarPreview = if (LocalInspectionMode.current) painterResource(R.drawable.img_tech_avatar) else null

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(30_000L)
        }
    }

    val fgPermissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val locGranted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (locGranted) onStartShift()
        else android.widget.Toast.makeText(context, "Allow location in Android settings to start a shift.", android.widget.Toast.LENGTH_LONG).show()
    }

    fun triggerStartShift() {
        if (listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                .any { androidx.core.content.ContextCompat.checkSelfPermission(context, it) == android.content.pm.PackageManager.PERMISSION_GRANTED }) {
            onStartShift()
            return
        }
        val perms = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        fgPermissionsLauncher.launch(perms)
    }

    val assignedCount = tickets.count { !it.selfAssignable && it.status in listOf("ASSIGNED", "ACCEPTED", "TRAVELLING", "ARRIVED", "PAUSED", "DIAGNOSIS", "IN_PROGRESS", "REPAIR_RESUMED", "SPARE_RECEIVED", "PENDING_SPARES") }
    val nearbyCount = tickets.count { it.selfAssignable || it.assignedTechId.isBlank() }
    val inProgressCount = tickets.count { it.status in listOf("DIAGNOSIS", "IN_PROGRESS", "REPAIR_RESUMED", "SPARE_RECEIVED") }
    val pendingSpareCount = tickets.count { it.status == "PENDING_SPARES" }
    val completedCount = tickets.count { it.status in listOf("RESOLVED", "VERIFICATION", "CLOSED") }

    var bagLabel by remember(session.employeeId) { mutableStateOf("View carried parts") }
    LaunchedEffect(session.employeeId) {
        while (true) {
            bagLabel=runCatching {
                val summary=stockCall(org.json.JSONObject().put("employee",session.employeeId).put("action","summary"))
                if(summary.has("count")) summary.getInt("count").toString()+" different parts carried" else "View carried parts"
            }.getOrDefault("View carried parts")
            delay(30000L)
        }
    }


    val completedStops = routeStops.count { it.completed }
    val routeProgress = if (routeStops.isNotEmpty()) completedStops.toFloat() / routeStops.size else 0f

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Dark Navy Hero Header
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(colors.heroStart, colors.heroEnd)))
                    .padding(horizontal = 18.dp, vertical = 16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            model = R.drawable.img_tech_avatar,
                            contentDescription = session.fullName,
                            placeholder = avatarPreview,
                            error = avatarPreview,
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = session.fullName,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${session.employeeId} • ${SimpleDateFormat("EEE, dd MMM • hh:mm a", Locale.getDefault()).format(Date(nowMs))}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = onOpenNotifications, modifier = Modifier.testTag("home_notifications_button")) {
                            BadgedBox(
                                badge = {
                                    if (unreadNotifications > 0) {
                                        Badge { Text("$unreadNotifications") }
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Notifications, contentDescription = labels.notifications, tint = Color.White)
                            }
                        }
                    }

                    // Shift & Duty Control Bar
                    Surface(
                        color = Color.White.copy(alpha = 0.1f),
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                StatusPill(
                                    text = if (isShiftActive) labels.onDuty else labels.offDuty,
                                    backgroundColor = if (isShiftActive) Emerald500.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.16f),
                                    contentColor = Color.White,
                                    dotColor = if (isShiftActive) Emerald500 else Color(0xFF94A3B8),
                                )
                                if (session.isOfflineSandbox) {
                                    Text(
                                        text = "OFFLINE LOCAL MODE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFFCD34D),
                                    )
                                } else {
                                    Text(
                                        text = if (isShiftActive) "GPS: ${trackingState.trackingMode} (${trackingState.currentIntervalSec}s)" else "Tracking paused off-duty",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.8f),
                                    )
                                }
                            }
                            Button(
                                onClick = { if (isShiftActive) onEndShift() else triggerStartShift() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isShiftActive) Color(0xFFDC2626) else Emerald500,
                                    contentColor = if (isShiftActive) Color.White else Navy950,
                                ),
                                modifier = Modifier.testTag("home_shift_toggle_button"),
                            ) {
                                Icon(
                                    if (isShiftActive) Icons.Default.Stop else Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isShiftActive) labels.endShift else labels.startShift,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    if (!isShiftActive) Text(
                        stringResource(R.string.disclosure_location_body),
                        color = Color.White, style = MaterialTheme.typography.bodySmall
                    )

                    // Live Telemetry Strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TelemetryChip(
                            icon = if (telemetry.gpsEnabled && trackingState.isRunning) Icons.Default.GpsFixed else Icons.Default.GpsOff,
                            label = when { !trackingState.isRunning -> "GPS IDLE"; !telemetry.gpsEnabled -> "GPS OFF"; trackingState.fixTimeMs == 0L -> "WAITING"; else -> "GPS ON" },
                            tint = if (trackingState.isRunning) Emerald500 else Color(0xFFFBBF24),
                            onClick = onOpenDiagnostics,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryChip(
                            icon = if (telemetry.batteryPercent in 0..20) Icons.Default.BatteryAlert else Icons.Default.BatteryChargingFull,
                            label = "${if (telemetry.batteryPercent >= 0) "${telemetry.batteryPercent}%" else "--"}${if (telemetry.isCharging) " ⚡" else ""}",
                            tint = when {
                                telemetry.batteryPercent in 0..10 -> Color(0xFFF87171)
                                telemetry.batteryPercent in 11..20 -> Color(0xFFFBBF24)
                                else -> Emerald500
                            },
                            onClick = onOpenDiagnostics,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryChip(
                            icon = if (telemetry.internetConnected) Icons.Default.Wifi else Icons.Default.CloudOff,
                            label = telemetry.networkType,
                            tint = if (telemetry.internetConnected) Color(0xFF60A5FA) else Color(0xFFF87171),
                            onClick = onOpenSyncStatus,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryChip(
                            icon = when (syncState.status) {
                                "SYNCING" -> Icons.Default.Sync
                                "ONLINE" -> Icons.Default.CloudDone
                                else -> Icons.Default.CloudOff
                            },
                            label = if (pendingOfflineCount > 0) "$pendingOfflineCount Q" else syncState.status.take(4),
                            tint = if (pendingOfflineCount > 0) Color(0xFFFBBF24) else Emerald500,
                            onClick = onOpenSyncStatus,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (isShiftActive) {
            item {
                val a = trackingState.activity
                val current = a.kind?.takeIf { trackingState.isRunning && telemetry.gpsEnabled && nowMs-a.at in -30000L..60000L }
                Surface(modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp),shape=RoundedCornerShape(16.dp),color=Color.White) {
                    Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        Text("Shift activity",style=MaterialTheme.typography.titleMedium,color=Navy950)
                        Text(current?.let { it.label + (a.dc?.let { name -> " · "+name } ?: "") }
                            ?: "Waiting for reliable GPS and DC data",style=MaterialTheme.typography.bodySmall,color=Navy950)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            com.example.core.ActivityKind.values().forEach { k ->
                                val selected=k==current
                                Surface(Modifier.weight(1f),shape=RoundedCornerShape(10.dp),color=if(selected) Navy950 else Color(0xFFF1F5F9)) {
                                    Column(Modifier.padding(vertical=10.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                                        Text(k.label,style=MaterialTheme.typography.labelMedium,color=if(selected) Color.White else Navy950)
                                        Text(a.time(k),style=MaterialTheme.typography.labelLarge,color=if(selected) Color.White else Navy950)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { ShiftSharing(session, telemetry, trackingState) }
        }

        // Current Centre & Attendance Card
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clickable { onOpenAttendance() }
                    .testTag("home_attendance_card"),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, colors.cardBorder),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.LocationOn, contentDescription = null, tint = colors.success, modifier = Modifier.size(20.dp))
                            Text(labels.currentCentre, style = MaterialTheme.typography.titleSmall)
                        }
                        StatusPill(
                            text = todayAttendance?.status ?: "NOT MARKED",
                            backgroundColor = if (todayAttendance?.status == "PRESENT") colors.successContainer else colors.warningContainer,
                            contentColor = if (todayAttendance?.status == "PRESENT") colors.onSuccessContainer else colors.onWarningContainer,
                        )
                    }
                    Text(
                        text = activeVisit?.centreName ?: todayAttendance?.autoMarkedAtCentreName ?: "No active centre detected yet",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        val dwellMin = activeVisit?.let { ((nowMs - it.entryTimestampMs) / 60_000L).coerceAtLeast(0L) }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "Entry: ${formatTimeShort(activeVisit?.entryTimestampMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = "Dwell: ${if (dwellMin != null) "${dwellMin}m" else "--"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.success,
                        )
                    }
                }
            }
        }

        // Clickable KPI Grid
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SectionHeader(title = "Field Workload", actionLabel = "View All", onAction = { onOpenJobsFiltered(0) })
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard(
                        title = labels.assigned,
                        count = assignedCount,
                        accent = colors.assigned,
                        bg = colors.assignedContainer,
                        icon = Icons.Default.Build,
                        onClick = { onOpenJobsFiltered(0) },
                        modifier = Modifier.weight(1f).testTag("kpi_assigned"),
                    )
                    KpiCard(
                        title = labels.nearby,
                        count = nearbyCount,
                        accent = colors.info,
                        bg = colors.infoContainer,
                        icon = Icons.Default.NearMe,
                        onClick = { onOpenJobsFiltered(1) },
                        modifier = Modifier.weight(1f).testTag("kpi_nearby"),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard(
                        title = labels.inProgress,
                        count = inProgressCount,
                        accent = Navy900,
                        bg = MaterialTheme.colorScheme.primaryContainer,
                        icon = Icons.Default.Sync,
                        onClick = { onOpenJobsFiltered(2) },
                        modifier = Modifier.weight(1f).testTag("kpi_in_progress"),
                    )
                    KpiCard(
                        title = labels.pendingSpares,
                        count = pendingSpareCount,
                        accent = colors.warning,
                        bg = colors.warningContainer,
                        icon = Icons.Default.Warning,
                        onClick = { onOpenJobsFiltered(3) },
                        modifier = Modifier.weight(1f).testTag("kpi_pending_spares"),
                    )
                    KpiCard(
                        title = labels.completed,
                        count = completedCount,
                        accent = colors.success,
                        bg = colors.successContainer,
                        icon = Icons.Default.CheckCircle,
                        onClick = { onOpenJobsFiltered(4) },
                        modifier = Modifier.weight(1f).testTag("kpi_completed"),
                    )
                }
            }
        }

        // Route Progress Card
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clickable { onOpenRoutePlan() }
                    .testTag("home_route_card"),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, colors.cardBorder),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Route, contentDescription = null, tint = colors.info, modifier = Modifier.size(20.dp))
                            Text(labels.todayRoute, style = MaterialTheme.typography.titleSmall)
                        }
                        Text(
                            text = if (routeStops.isEmpty()) "No route assigned" else "$completedStops / ${routeStops.size} stops",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.info,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { routeProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = colors.success,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    val nextStop = routeStops.firstOrNull { !it.completed }
                    Text(
                        text = nextStop?.let { "Next: ${it.centreName} (${it.estimatedDistanceKm} km • ${it.estimatedMinutes} min)" }
                            ?: if (routeStops.isNotEmpty()) "All planned stops completed." else "Open Route Plan to view stops when synced.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Spare Bag Summary Card
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clickable { onOpenSpareBag() }
                    .testTag("home_spare_bag_card"),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, colors.cardBorder),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.successContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.Inventory2, contentDescription = null, tint = colors.onSuccessContainer)
                        }
                        Column {
                            Text(labels.spareBagSummary, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = bagLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                }
            }
        }

        // Footer App Version & Diagnostics Strip
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "App v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable { onOpenAppUpdates() },
                )
                Text(
                    text = "Diagnostics & Sync",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.clickable { onOpenDiagnostics() },
                )
            }
        }
    }
}

@Composable
private fun TelemetryChip(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .height(48.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = 0.1f),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun KpiCard(
    title: String,
    count: Int,
    accent: Color,
    bg: Color,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clickable { onClick() },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, FleetOpsThemeTokens.colors.cardBorder),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMono),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
