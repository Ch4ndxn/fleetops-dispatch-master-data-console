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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.LocalAppLabels
import com.example.data.local.SpareBagItemEntity
import com.example.data.local.TicketEntity
import com.example.ui.components.FleetOpsEmptyState
import com.example.ui.components.StatusPill
import com.example.ui.theme.FleetOpsThemeTokens
import com.example.ui.theme.JetBrainsMono

@Composable
fun SpareBagScreen(
    items: List<SpareBagItemEntity>,
    tickets: List<TicketEntity>,
    onConsumeSpare: (sku: String, qty: Int, ticketId: String, vehicleRegNo: String, centreName: String, remarks: String) -> Unit,
    onOpenRequisitions: () -> Unit,
    onOpenTransfers: () -> Unit,
    onLoadDemo: () -> Unit,
) {
    val labels = LocalAppLabels.current
    val colors = FleetOpsThemeTokens.colors

    var searchQuery by remember { mutableStateOf("") }
    var selectedOem by remember { mutableStateOf<String?>(null) }
    var consumingItem by remember { mutableStateOf<SpareBagItemEntity?>(null) }

    val oemOptions = remember(items) {
        items.flatMap { it.oemCompatibility.split("/").map { s -> s.trim() } }.filter { it.isNotBlank() }.distinct().sorted()
    }

    val filtered = remember(items, searchQuery, selectedOem) {
        items.filter { i ->
            val qMatch = searchQuery.isBlank() || i.name.contains(searchQuery, true) || i.sku.contains(searchQuery, true)
            val oMatch = selectedOem == null || i.oemCompatibility.contains(selectedOem!!, true)
            qMatch && oMatch
        }
    }

    consumingItem?.let { item ->
        var qtyText by remember { mutableStateOf("1") }
        var ticketId by remember { mutableStateOf(tickets.firstOrNull()?.ticketId.orEmpty()) }
        var vehicleReg by remember { mutableStateOf(tickets.firstOrNull()?.vehicleRegNo.orEmpty()) }
        var centreName by remember { mutableStateOf(tickets.firstOrNull()?.centreName.orEmpty()) }
        var remarks by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { consumingItem = null },
            title = { Text("Consume ${item.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Available: ${item.availableQty} units (atomic deduction prevents negative stock & duplicates).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it.filter(Char::isDigit) },
                        label = { Text("Consumed Quantity") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("consume_qty_input"),
                    )
                    OutlinedTextField(
                        value = ticketId,
                        onValueChange = { ticketId = it },
                        label = { Text("Ticket ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = vehicleReg,
                        onValueChange = { vehicleReg = it },
                        label = { Text("Vehicle Reg #") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = centreName,
                        onValueChange = { centreName = it },
                        label = { Text("Centre Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = remarks,
                        onValueChange = { remarks = it },
                        label = { Text("Installation Remarks") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val qty = qtyText.toIntOrNull() ?: 0
                        onConsumeSpare(item.sku, qty, ticketId.ifBlank { "ADHOC" }, vehicleReg.ifBlank { "UNKNOWN" }, centreName.ifBlank { "FIELD" }, remarks)
                        consumingItem = null
                    },
                    enabled = (qtyText.toIntOrNull() ?: 0) in 1..item.availableQty,
                    modifier = Modifier.testTag("consume_confirm_button"),
                ) { Text("Confirm Install & Deduct") }
            },
            dismissButton = {
                TextButton(onClick = { consumingItem = null }) { Text("Cancel") }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(labels.spareBag, style = MaterialTheme.typography.headlineSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onOpenRequisitions, modifier = Modifier.weight(1f).testTag("open_requisitions_button")) {
                        Text(labels.requisitions, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(onClick = onOpenTransfers, modifier = Modifier.weight(1f).testTag("open_transfers_button")) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Transfers", maxLines = 1, softWrap = false)
                    }
                }
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search spare name or SKU...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("spare_search_input"),
                )
                if (oemOptions.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(selected = selectedOem == null, onClick = { selectedOem = null }, label = { Text("All OEMs") })
                        }
                        items(oemOptions) { oem ->
                            FilterChip(selected = selectedOem == oem, onClick = { selectedOem = if (selectedOem == oem) null else oem }, label = { Text(oem) })
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            LazyColumn(contentPadding = PaddingValues(16.dp)) {
                item {
                    FleetOpsEmptyState(
                        title = "Virtual Spare Bag is Empty",
                        description = labels.emptyHint,
                        actionLabel = if (items.isEmpty()) "Load Local [DEMO] Spares" else null,
                        onAction = if (items.isEmpty()) onLoadDemo else null,
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(filtered, key = { it.sku }) { item ->
                    val isLow = item.availableQty <= item.minStockLevel
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, if (isLow) colors.warning.copy(alpha = 0.6f) else colors.cardBorder),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${item.sku} • ${item.oemCompatibility}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                StatusPill(
                                    text = "${item.availableQty} AVAIL",
                                    backgroundColor = if (isLow) colors.warningContainer else colors.successContainer,
                                    contentColor = if (isLow) colors.onWarningContainer else colors.onSuccessContainer,
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                MetricMini("Open", item.openingStock)
                                MetricMini("Issued", item.issuedQty)
                                MetricMini("Rsrvd", item.reservedQty)
                                MetricMini("Used", item.consumedQty)
                                MetricMini("Ret", item.returnedQty)
                                MetricMini("Def", item.defectiveQty)
                                MetricMini("Min", item.minStockLevel)
                            }
                            Button(
                                onClick = { consumingItem = item },
                                enabled = item.availableQty > 0,
                                modifier = Modifier.fillMaxWidth().testTag("consume_spare_${item.sku}"),
                            ) {
                                Text(if (item.availableQty > 0) labels.consumeSpare else "Out of Stock — Raise Requisition")
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun MetricMini(label: String, value: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
