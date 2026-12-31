package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.local.AttendanceRecordEntity
import com.example.data.local.CentreVisitEntity
import com.example.data.local.NotificationEntity
import com.example.data.local.RouteStopEntity
import com.example.data.local.SpareBagItemEntity
import com.example.data.local.SpareRequisitionEntity
import com.example.data.local.SpareTransactionEntity
import com.example.ui.components.FleetOpsEmptyState
import com.example.ui.components.FleetOpsSubTopBar
import com.example.ui.components.InfoMetricRow
import com.example.ui.components.PocActionBar
import com.example.ui.components.StatusPill
import com.example.ui.components.formatDateTimeShort
import com.example.ui.components.formatTimeShort
import com.example.ui.theme.FleetOpsThemeTokens

@Composable
fun AttendanceHistoryScreen(
    attendanceRecords: List<AttendanceRecordEntity>,
    visits: List<CentreVisitEntity>,
    onBack: () -> Unit,
    onRequestCorrection: (AttendanceRecordEntity, String) -> Unit,
) {
    val colors = FleetOpsThemeTokens.colors
    var correcting by remember { mutableStateOf<AttendanceRecordEntity?>(null) }

    correcting?.let { rec ->
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { correcting = null },
            title = { Text("Request Correction (${rec.dateIso})") },
            text = {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Supporting remarks") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = { onRequestCorrection(rec, note); correcting = null }, enabled = note.isNotBlank()) {
                    Text("Submit")
                }
            },
            dismissButton = { TextButton(onClick = { correcting = null }) { Text("Cancel") } },
        )
    }

    Scaffold(topBar = { FleetOpsSubTopBar("Attendance & Visit History", onBack) }) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Text("Daily Attendance", style = MaterialTheme.typography.titleMedium) }
            if (attendanceRecords.isEmpty()) {
                item { FleetOpsEmptyState("No attendance records yet", "Start your shift and enter a hub geofence (100m / 3 min dwell) to mark attendance automatically.") }
            } else {
                items(attendanceRecords, key = { it.operationId }) { rec ->
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, colors.cardBorder),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Text(rec.dateIso, style = MaterialTheme.typography.titleSmall)
                                StatusPill(
                                    rec.status.replace('_', ' '),
                                    if (rec.status == "PRESENT") colors.successContainer else colors.warningContainer,
                                    if (rec.status == "PRESENT") colors.onSuccessContainer else colors.onWarningContainer,
                                )
                            }
                            InfoMetricRow("Shift Start", formatTimeShort(rec.shiftStartMs), mono = true)
                            InfoMetricRow("Shift End", formatTimeShort(rec.shiftEndMs), mono = true)
                            InfoMetricRow("First Centre", rec.autoMarkedAtCentreName ?: "Not detected")
                            InfoMetricRow("Recorded Distance", "${"%.1f".format(rec.totalDistanceKm)} km", mono = true)
                            OutlinedButton(onClick = { correcting = rec }, modifier = Modifier.fillMaxWidth()) {
                                Text("Request Attendance Correction")
                            }
                        }
                    }
                }
            }

            item { Text("Centre Visit Sessions", style = MaterialTheme.typography.titleMedium) }
            if (visits.isEmpty()) {
                item { Text("No centre visit sessions logged yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else {
                items(visits, key = { it.operationId }) { v ->
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, colors.cardBorder),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Text(v.centreName, style = MaterialTheme.typography.titleSmall)
                                StatusPill(
                                    if (v.exitConfirmed) "CONFIRMED" else if (v.exitTimestampMs == null) "IN PROGRESS / UNCONFIRMED" else "UNCONFIRMED",
                                    if (v.exitConfirmed) colors.successContainer else colors.warningContainer,
                                    if (v.exitConfirmed) colors.onSuccessContainer else colors.onWarningContainer,
                                )
                            }
                            InfoMetricRow("Entry", formatDateTimeShort(v.entryTimestampMs), mono = true)
                            InfoMetricRow("Exit", v.exitTimestampMs?.let { formatDateTimeShort(it) } ?: "Unconfirmed")
                            InfoMetricRow("Duration / Jobs / Spares", "${v.durationMinutes}m • ${v.jobsCompleted} done • ${v.sparesConsumed} spares")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RequisitionsScreen(
    requisitions: List<SpareRequisitionEntity>,
    onBack: () -> Unit,
    onCreate: (ticketId: String, vehicle: String, centre: String, name: String, sku: String, qty: Int, diagnosis: String, remarks: String) -> Unit,
) {
    val colors = FleetOpsThemeTokens.colors
    var showCreate by remember { mutableStateOf(false) }

    if (showCreate) {
        var ticketId by remember { mutableStateOf("") }
        var vehicle by remember { mutableStateOf("") }
        var centre by remember { mutableStateOf("") }
        var spareName by remember { mutableStateOf("") }
        var sku by remember { mutableStateOf("") }
        var qty by remember { mutableStateOf("1") }
        var diagnosis by remember { mutableStateOf("") }
        var remarks by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("New Spare Requisition") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(ticketId, { ticketId = it }, label = { Text("Ticket ID") }, singleLine = true)
                    OutlinedTextField(vehicle, { vehicle = it }, label = { Text("Vehicle Reg #") }, singleLine = true)
                    OutlinedTextField(centre, { centre = it }, label = { Text("Centre Name") }, singleLine = true)
                    OutlinedTextField(spareName, { spareName = it }, label = { Text("Required Spare Name") }, singleLine = true)
                    OutlinedTextField(sku, { sku = it }, label = { Text("SKU (optional)") }, singleLine = true)
                    OutlinedTextField(qty, { qty = it.filter(Char::isDigit) }, label = { Text("Quantity") }, singleLine = true)
                    OutlinedTextField(diagnosis, { diagnosis = it }, label = { Text("Diagnosis") })
                    OutlinedTextField(remarks, { remarks = it }, label = { Text("Remarks") })
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreate(ticketId, vehicle, centre, spareName, sku, qty.toIntOrNull() ?: 1, diagnosis, remarks)
                        showCreate = false
                    },
                    enabled = spareName.isNotBlank(),
                ) { Text("Raise Request") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } },
        )
    }

    Scaffold(
        topBar = { FleetOpsSubTopBar("Spare Requisitions", onBack) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreate = true }) {
                Icon(Icons.Default.Add, contentDescription = "New Requisition")
            }
        }
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (requisitions.isEmpty()) {
                item { FleetOpsEmptyState("No spare requisitions", "Raise a request when a repair is blocked waiting for a spare part.", "New Requisition", { showCreate = true }) }
            } else {
                items(requisitions, key = { it.operationId }) { r ->
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, colors.cardBorder),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Text("${r.requisitionCode} • ${r.ticketId}", style = MaterialTheme.typography.titleSmall)
                                StatusPill(r.status.replace('_', ' '), colors.infoContainer, colors.onInfoContainer)
                            }
                            Text("${r.spareName} × ${r.requiredQty} (${r.vehicleRegNo})", style = MaterialTheme.typography.bodyMedium)
                            Text(r.nearbyStockInfo.ifBlank { "Checking warehouse stock..." }, style = MaterialTheme.typography.bodySmall, color = colors.success)
                            Text("Requested: ${formatDateTimeShort(r.createdAtMs)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StockTransfersScreen(
    items: List<SpareBagItemEntity>,
    transactions: List<SpareTransactionEntity>,
    onBack: () -> Unit,
    onSubmitAction: (sku: String, type: String, qty: Int, counterparty: String?, remarks: String) -> Unit,
) {
    val colors = FleetOpsThemeTokens.colors
    var selectedType by remember { mutableStateOf("ISSUE_RECEIVED") }
    var skuInput by remember { mutableStateOf(items.firstOrNull()?.sku.orEmpty()) }
    var qtyInput by remember { mutableStateOf("1") }
    var counterparty by remember { mutableStateOf("") }
    var remarks by remember { mutableStateOf("") }

    Scaffold(topBar = { FleetOpsSubTopBar("Transfers, Issues & Returns", onBack) }) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, colors.cardBorder),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Record Inventory Action", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("ISSUE_RECEIVED" to "Receive", "TRANSFER_OUT" to "Transfer", "RETURN_UNUSED" to "Return", "RETURN_DEFECTIVE" to "Defective").forEach { (key, label) ->
                                FilterChip(selected = selectedType == key, onClick = { selectedType = key }, label = { Text(label) })
                            }
                        }
                        OutlinedTextField(skuInput, { skuInput = it }, label = { Text("Spare SKU") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(qtyInput, { qtyInput = it.filter(Char::isDigit) }, label = { Text("Quantity") }, modifier = Modifier.fillMaxWidth())
                        if (selectedType == "TRANSFER_OUT") {
                            OutlinedTextField(counterparty, { counterparty = it }, label = { Text("Recipient Technician ID") }, modifier = Modifier.fillMaxWidth())
                        }
                        OutlinedTextField(remarks, { remarks = it }, label = { Text("Remarks / Mismatch Details") }, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                onSubmitAction(skuInput, selectedType, qtyInput.toIntOrNull() ?: 1, counterparty.ifBlank { null }, remarks)
                            },
                            enabled = skuInput.isNotBlank() && (qtyInput.toIntOrNull() ?: 0) > 0,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Submit Transaction") }
                    }
                }
            }
            item { Text("Inventory Transaction Ledger (${transactions.size})", style = MaterialTheme.typography.titleMedium) }
            items(transactions, key = { it.operationId }) { tx ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, colors.cardBorder),
                ) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${tx.spareName} (${tx.sku})", style = MaterialTheme.typography.titleSmall)
                            Text("${tx.transactionType} × ${tx.quantity} • ${tx.ticketId ?: tx.counterpartyTechId ?: "Bag"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPill(tx.status, colors.infoContainer, colors.onInfoContainer)
                    }
                }
            }
        }
    }
}

@Composable
fun RoutePlanScreen(
    stops: List<RouteStopEntity>,
    onBack: () -> Unit,
    onToggleStop: (String, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val colors = FleetOpsThemeTokens.colors
    val completed = stops.count { it.completed }
    val progress = if (stops.isNotEmpty()) completed.toFloat() / stops.size else 0f
    val totalKm = stops.sumOf { it.estimatedDistanceKm }

    Scaffold(topBar = { FleetOpsSubTopBar("Today's Route Plan", onBack, subtitle = "${"%.1f".format(totalKm)} km planned") }) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (stops.isEmpty()) {
                item { FleetOpsEmptyState("No route plan synced", "Assigned routes from the FleetOps WebApp dispatch engine appear here.") }
            } else {
                item {
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, colors.cardBorder)) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Completion: ${(progress * 100).toInt()}% ($completed/${stops.size} centres)", style = MaterialTheme.typography.titleSmall)
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(8.dp))
                        }
                    }
                }
                items(stops, key = { it.stopId }) { stop ->
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, colors.cardBorder)) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = stop.completed, onCheckedChange = { onToggleStop(stop.stopId, it) })
                                    Column {
                                        Text("${stop.sequenceOrder}. ${stop.centreName}", style = MaterialTheme.typography.titleSmall)
                                        Text("${stop.assignedCaseCount} cases • ${stop.estimatedDistanceKm} km • ${stop.estimatedMinutes} min", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (stop.completed) Icon(Icons.Default.CheckCircle, contentDescription = "Done", tint = colors.success)
                            }
                            Text("Spares: ${stop.requiredSpares} (${stop.availableSparesSummary})", style = MaterialTheme.typography.bodySmall)
                            PocActionBar(context, stop.pocPhone, stop.centreName, stop.latitude, stop.longitude)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NotificationsScreen(
    notifications: List<NotificationEntity>,
    onBack: () -> Unit,
    onMarkRead: (String) -> Unit,
    onMarkAllRead: () -> Unit,
) {
    val colors = FleetOpsThemeTokens.colors
    Scaffold(
        topBar = {
            FleetOpsSubTopBar(
                title = "Notifications",
                onBack = onBack,
                trailing = {
                    IconButton(onClick = onMarkAllRead) {
                        Icon(Icons.Default.DoneAll, contentDescription = "Mark all read")
                    }
                }
            )
        }
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (notifications.isEmpty()) {
                item { FleetOpsEmptyState("All caught up", "Ticket assignments, low battery alerts, spare dispatches, and OTA updates appear here.", showIllustration = false) }
            } else {
                items(notifications, key = { it.notificationId }) { n ->
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable { onMarkRead(n.notificationId) },
                        shape = MaterialTheme.shapes.large,
                        color = if (n.isRead) MaterialTheme.colorScheme.surface else colors.infoContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, colors.cardBorder),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Text(n.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                StatusPill(
                                    n.category,
                                    when (n.severity) {
                                        "CRITICAL" -> colors.criticalContainer
                                        "WARNING" -> colors.warningContainer
                                        else -> colors.infoContainer
                                    },
                                    when (n.severity) {
                                        "CRITICAL" -> colors.onCriticalContainer
                                        "WARNING" -> colors.onWarningContainer
                                        else -> colors.onInfoContainer
                                    },
                                )
                            }
                            Text(n.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
                            Text(formatDateTimeShort(n.timestampMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
