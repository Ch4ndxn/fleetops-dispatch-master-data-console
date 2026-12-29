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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.GeoMath
import com.example.core.LocalAppLabels
import com.example.data.local.GpsPingEntity
import com.example.data.local.TicketEntity
import com.example.ui.components.FleetOpsEmptyState
import com.example.ui.components.PocActionBar
import com.example.ui.components.StatusPill
import com.example.ui.components.formatAgeing
import com.example.ui.components.formatSlaCountdown
import com.example.ui.theme.FleetOpsThemeTokens
import com.example.ui.theme.JetBrainsMono

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobsScreen(
    tickets: List<TicketEntity>,
    latestPing: GpsPingEntity?,
    selectedTab: Int,
    allowSelfAssignment: Boolean,
    onSelectTab: (Int) -> Unit,
    onOpenTicket: (String) -> Unit,
    onAcceptNearby: (TicketEntity) -> Unit,
    onLoadDemo: () -> Unit,
) {
    val labels = LocalAppLabels.current
    val colors = FleetOpsThemeTokens.colors
    val context = LocalContext.current

    var searchQuery by remember { mutableStateOf("") }
    var showFilters by remember { mutableStateOf(false) }
    var categoryFilter by remember { mutableStateOf<String?>(null) }
    var priorityFilter by remember { mutableStateOf<String?>(null) }
    var oemFilter by remember { mutableStateOf<String?>(null) }

    val tabTitles = listOf(labels.assigned, labels.nearby, labels.inProgress, labels.pendingSpares, labels.completed)
    val availableOems = remember(tickets) { tickets.map { it.oem }.distinct().sorted() }

    val filteredTickets = remember(tickets, selectedTab, searchQuery, categoryFilter, priorityFilter, oemFilter) {
        tickets.filter { t ->
            val matchesTab = when (selectedTab) {
                0 -> t.status in listOf("ASSIGNED", "ACCEPTED", "TRAVELLING", "ARRIVED", "PAUSED") && !t.selfAssignable
                1 -> t.selfAssignable || t.assignedTechId.isBlank()
                2 -> t.status in listOf("DIAGNOSIS", "IN_PROGRESS", "REPAIR_RESUMED", "SPARE_RECEIVED")
                3 -> t.status == "PENDING_SPARES"
                4 -> t.status in listOf("RESOLVED", "VERIFICATION", "CLOSED")
                else -> true
            }
            val matchesQuery = searchQuery.isBlank() ||
                t.ticketId.contains(searchQuery, true) ||
                t.vehicleRegNo.contains(searchQuery, true) ||
                t.centreName.contains(searchQuery, true) ||
                t.oem.contains(searchQuery, true) ||
                t.issueDescription.contains(searchQuery, true)
            val matchesCat = categoryFilter == null || t.issueCategory == categoryFilter
            val matchesPrio = priorityFilter == null || t.priority == priorityFilter
            val matchesOem = oemFilter == null || t.oem == oemFilter
            matchesTab && matchesQuery && matchesCat && matchesPrio && matchesOem
        }
    }

    if (showFilters) {
        ModalBottomSheet(onDismissRequest = { showFilters = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Filter Cases", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = {
                        categoryFilter = null; priorityFilter = null; oemFilter = null
                    }) { Text("Reset") }
                }
                Text("Category", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = categoryFilter == "BREAKDOWN",
                        onClick = { categoryFilter = if (categoryFilter == "BREAKDOWN") null else "BREAKDOWN" },
                        label = { Text("Breakdown") },
                    )
                    FilterChip(
                        selected = categoryFilter == "PREVENTIVE_MAINTENANCE",
                        onClick = { categoryFilter = if (categoryFilter == "PREVENTIVE_MAINTENANCE") null else "PREVENTIVE_MAINTENANCE" },
                        label = { Text("Preventive Maint.") },
                    )
                }
                Text("Priority", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("CRITICAL", "HIGH", "MEDIUM", "LOW")) { p ->
                        FilterChip(
                            selected = priorityFilter == p,
                            onClick = { priorityFilter = if (priorityFilter == p) null else p },
                            label = { Text(p) },
                        )
                    }
                }
                if (availableOems.isNotEmpty()) {
                    Text("OEM", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(availableOems) { oem ->
                            FilterChip(
                                selected = oemFilter == oem,
                                onClick = { oemFilter = if (oemFilter == oem) null else oem },
                                label = { Text(oem) },
                            )
                        }
                    }
                }
                Button(
                    onClick = { showFilters = false },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Apply Filters") }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header & Search Bar
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.padding(top = 12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(labels.jobs, style = MaterialTheme.typography.headlineSmall)
                    val activeFilterCount = listOfNotNull(categoryFilter, priorityFilter, oemFilter).size
                    IconButton(onClick = { showFilters = true }, modifier = Modifier.testTag("jobs_filter_button")) {
                        Icon(
                            Icons.Default.FilterList,
                            contentDescription = "Filters",
                            tint = if (activeFilterCount > 0) colors.success else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search Ticket ID, Reg #, Centre, OEM...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("jobs_search_input"),
                )
                androidx.compose.material3.PrimaryScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
                    tabTitles.forEachIndexed { idx, title ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = { onSelectTab(idx) },
                            text = { Text(title, maxLines = 1, softWrap = false) },
                            modifier = Modifier.testTag("jobs_tab_$idx"),
                        )
                    }
                }
            }
        }

        if (filteredTickets.isEmpty()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
            ) {
                item {
                    FleetOpsEmptyState(
                        title = "No cases in ${tabTitles.getOrElse(selectedTab) { "this view" }}",
                        description = if (tickets.isEmpty()) labels.emptyHint else "Adjust filters or search criteria to see other tickets.",
                        actionLabel = if (tickets.isEmpty()) "Load Local [DEMO] Cases" else null,
                        onAction = if (tickets.isEmpty()) onLoadDemo else null,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(filteredTickets, key = { it.ticketId }) { ticket ->
                    val distText = latestPing?.let {
                        GeoMath.formatDistance(
                            GeoMath.distanceMeters(it.latitude, it.longitude, ticket.centreLat, ticket.centreLng)
                        )
                    } ?: "GPS N/A"
                    val (prioBg, prioFg) = when (ticket.priority) {
                        "CRITICAL" -> colors.criticalContainer to colors.onCriticalContainer
                        "HIGH" -> colors.warningContainer to colors.onWarningContainer
                        "MEDIUM" -> colors.infoContainer to colors.onInfoContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenTicket(ticket.ticketId) }
                            .testTag("ticket_card_${ticket.ticketId}"),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, colors.cardBorder),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = ticket.ticketId,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StatusPill(ticket.priority, prioBg, prioFg)
                                    StatusPill(
                                        text = ticket.status.replace('_', ' '),
                                        backgroundColor = if (ticket.status == "PENDING_SPARES") colors.warningContainer else colors.assignedContainer,
                                        contentColor = if (ticket.status == "PENDING_SPARES") colors.onWarningContainer else colors.onAssignedContainer,
                                    )
                                }
                            }
                            Text(
                                text = "${ticket.vehicleRegNo} • ${ticket.oem} ${ticket.vehicleModel}",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = ticket.issueDescription,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(15.dp), tint = colors.success)
                                Text(
                                    text = "${ticket.centreName} ($distText)",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = "Age: ${formatAgeing(ticket.createdAtMs)} • ${formatSlaCountdown(ticket.slaDeadlineMs)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (ticket.slaDeadlineMs > 0L && ticket.slaDeadlineMs < System.currentTimeMillis()) colors.critical else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (ticket.requiredSpare.isNotBlank()) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(13.dp), tint = colors.warning)
                                        Text(
                                            text = ticket.requiredSpare.take(14),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.onWarningContainer,
                                        )
                                    }
                                }
                            }
                            PocActionBar(
                                context = context,
                                pocPhone = ticket.pocPhone,
                                centreName = ticket.centreName,
                                lat = ticket.centreLat,
                                lng = ticket.centreLng,
                            )
                            if (ticket.selfAssignable && allowSelfAssignment) {
                                Button(
                                    onClick = { onAcceptNearby(ticket) },
                                    modifier = Modifier.fillMaxWidth().testTag("accept_nearby_${ticket.ticketId}"),
                                ) { Text("Accept Unassigned Nearby Case") }
                            } else {
                                OutlinedButton(
                                    onClick = { onOpenTicket(ticket.ticketId) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Open Resolution Workflow") }
                            }
                        }
                    }
                }
            }
        }
    }
}
