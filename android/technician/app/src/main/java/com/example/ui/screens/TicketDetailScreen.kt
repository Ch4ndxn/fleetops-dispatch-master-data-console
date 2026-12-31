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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.TicketEntity
import com.example.data.local.TicketStatusLogEntity
import com.example.ui.components.FleetOpsSubTopBar
import com.example.ui.components.InfoMetricRow
import com.example.ui.components.PocActionBar
import com.example.ui.components.StatusPill
import com.example.ui.components.formatDateTimeShort
import com.example.ui.components.formatSlaCountdown
import com.example.ui.theme.FleetOpsThemeTokens

private val WORKFLOW_NEXT = mapOf(
    "ASSIGNED" to ("ACCEPTED" to "Accept Ticket"),
    "ACCEPTED" to ("TRAVELLING" to "Start Travelling"),
    "TRAVELLING" to ("ARRIVED" to "Confirm Arrival"),
    "ARRIVED" to ("DIAGNOSIS" to "Start Diagnosis"),
    "DIAGNOSIS" to ("IN_PROGRESS" to "Start Repair"),
    "PENDING_SPARES" to ("SPARE_RECEIVED" to "Confirm Spare Received"),
    "SPARE_RECEIVED" to ("REPAIR_RESUMED" to "Resume Repair"),
    "IN_PROGRESS" to ("RESOLVED" to "Mark Resolved"),
    "REPAIR_RESUMED" to ("RESOLVED" to "Mark Resolved"),
    "RESOLVED" to ("VERIFICATION" to "Submit for Verification"),
    "VERIFICATION" to ("CLOSED" to "Confirm Closed"),
)

@Composable
fun TicketDetailScreen(
    ticket: TicketEntity?,
    logs: List<TicketStatusLogEntity>,
    onBack: () -> Unit,
    onTransition: (TicketEntity, String, String, String?, String?, String?, String?, String?) -> Unit,
    onOpenJobCard: () -> Unit,
    onOpenSpareBag: () -> Unit,
    onMarkPendingSpare: (TicketEntity, String, String) -> Unit,
) {
    val context = LocalContext.current
    val colors = FleetOpsThemeTokens.colors

    if (ticket == null) {
        Scaffold(topBar = { FleetOpsSubTopBar("Ticket Detail", onBack) }) { inner ->
            Column(modifier = Modifier.padding(inner).padding(20.dp)) {
                Text("Ticket not found locally.")
            }
        }
        return
    }

    var diagnosis by remember(ticket.ticketId, ticket.diagnosis) { mutableStateOf(ticket.diagnosis) }
    var rootCause by remember(ticket.ticketId, ticket.rootCause) { mutableStateOf(ticket.rootCause) }
    var repairAction by remember(ticket.ticketId, ticket.repairAction) { mutableStateOf(ticket.repairAction) }
    var requiredSpare by remember(ticket.ticketId, ticket.requiredSpare) { mutableStateOf(ticket.requiredSpare) }
    var remarks by remember(ticket.ticketId, ticket.remarks) { mutableStateOf(ticket.remarks) }

    val nextPair = WORKFLOW_NEXT[ticket.status]

    Scaffold(
        topBar = {
            FleetOpsSubTopBar(
                title = ticket.ticketId,
                subtitle = "${ticket.vehicleRegNo} • ${ticket.oem}",
                onBack = onBack,
            )
        }
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, colors.cardBorder),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StatusPill(ticket.priority, colors.criticalContainer, colors.onCriticalContainer)
                            StatusPill(ticket.status.replace('_', ' '), colors.assignedContainer, colors.onAssignedContainer)
                        }
                        Text(ticket.issueDescription, style = MaterialTheme.typography.titleMedium)
                        InfoMetricRow("Vehicle", "${ticket.vehicleRegNo} (${ticket.vehicleModel})")
                        InfoMetricRow("Category", ticket.issueCategory.replace('_', ' '))
                        InfoMetricRow("SLA", formatSlaCountdown(ticket.slaDeadlineMs), mono = true)
                        InfoMetricRow("Centre", ticket.centreName)
                        InfoMetricRow("POC", "${ticket.pocName} (${ticket.pocPhone})")
                        Spacer(Modifier.height(4.dp))
                        PocActionBar(context, ticket.pocPhone, ticket.centreName, ticket.centreLat, ticket.centreLng)
                    }
                }
            }

            // Repair Notes & Transition Form
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, colors.cardBorder),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Diagnosis & Repair Log", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = diagnosis,
                            onValueChange = { diagnosis = it },
                            label = { Text("Actual Diagnosis") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = rootCause,
                            onValueChange = { rootCause = it },
                            label = { Text("Root Cause") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = requiredSpare,
                            onValueChange = { requiredSpare = it },
                            label = { Text("Required Spare Part") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = repairAction,
                            onValueChange = { repairAction = it },
                            label = { Text("Repair Performed") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = remarks,
                            onValueChange = { remarks = it },
                            label = { Text("Remarks") },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (nextPair != null) {
                            Button(
                                onClick = {
                                    onTransition(ticket, nextPair.first, nextPair.second, diagnosis, rootCause, repairAction, requiredSpare, remarks)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("ticket_next_status_button"),
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(nextPair.second)
                            }
                        }

                        if (ticket.status in listOf("DIAGNOSIS", "IN_PROGRESS", "ARRIVED")) {
                            OutlinedButton(
                                onClick = { onMarkPendingSpare(ticket, requiredSpare.ifBlank { "Spare Part Needed" }, diagnosis) },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.warning),
                                modifier = Modifier.fillMaxWidth().testTag("ticket_pending_spare_button"),
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Mark Pending Spares & Request")
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onOpenSpareBag, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Inventory2, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Spare Bag")
                            }
                            OutlinedButton(onClick = onOpenJobCard, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Assignment, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Job Card")
                            }
                        }
                    }
                }
            }

            // Immutable Transition Audit Trail
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, colors.cardBorder),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Status Transition Audit Trail", style = MaterialTheme.typography.titleMedium)
                        if (logs.isEmpty()) {
                            Text(
                                "Status changes recorded offline or online appear here with timestamps.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            logs.forEachIndexed { i, log ->
                                if (i > 0) HorizontalDivider()
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${log.fromStatus} → ${log.toStatus}", style = MaterialTheme.typography.titleSmall)
                                        if (log.note.isNotBlank()) {
                                            Text(log.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Text(
                                        formatDateTimeShort(log.timestampMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
