package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.GeoMath
import com.example.data.local.CentreEntity
import com.example.data.local.GpsPingEntity
import com.example.data.local.RouteStopEntity
import com.example.data.local.SpareBagItemEntity
import com.example.data.local.TicketEntity
import com.example.ui.components.InfoMetricRow
import com.example.ui.components.PocActionBar
import com.example.ui.components.StatusPill
import com.example.ui.components.openMapsNavigation
import com.example.ui.theme.Amber600
import com.example.ui.theme.Blue600
import com.example.ui.theme.Emerald600
import com.example.ui.theme.FleetOpsThemeTokens
import com.example.ui.theme.Navy900
import com.example.ui.theme.Purple600
import com.example.ui.theme.Red600
import com.example.ui.theme.Slate400

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    centres: List<CentreEntity>,
    tickets: List<TicketEntity>,
    routeStops: List<RouteStopEntity>,
    spareItems: List<SpareBagItemEntity>,
    latestPing: GpsPingEntity?,
    radiusKm: Int,
    onRadiusChange: (Int) -> Unit,
    onViewTickets: () -> Unit,
    onOpenWebConsole: () -> Unit,
) {
    val context = LocalContext.current
    val colors = FleetOpsThemeTokens.colors

    var selectedCentre by remember { mutableStateOf<CentreEntity?>(null) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }

    // Reference anchor (real latest GPS if available, otherwise hub centroid)
    val anchorLat = latestPing?.latitude ?: centres.map { it.latitude }.average().takeIf { !it.isNaN() } ?: 12.9716
    val anchorLng = latestPing?.longitude ?: centres.map { it.longitude }.average().takeIf { !it.isNaN() } ?: 77.5946

    fun markerColorFor(centre: CentreEntity): Color {
        val cTickets = tickets.filter { it.centreId == centre.centreId }
        return when {
            centre.isCompletedToday -> Emerald600
            cTickets.any { it.issueCategory == "BREAKDOWN" && it.status !in listOf("RESOLVED", "CLOSED") } -> Red600
            cTickets.any { it.status == "PENDING_SPARES" } -> Amber600
            cTickets.any { it.issueCategory == "PREVENTIVE_MAINTENANCE" && it.status !in listOf("RESOLVED", "CLOSED") } -> Blue600
            cTickets.any { it.status == "ASSIGNED" } -> Purple600
            else -> Slate400
        }
    }

    selectedCentre?.let { centre ->
        val cTickets = tickets.filter { it.centreId == centre.centreId }
        val activeCount = cTickets.count { it.status !in listOf("RESOLVED", "CLOSED") }
        val assignedCount = cTickets.count { it.status == "ASSIGNED" }
        val pendingSpareCount = cTickets.count { it.status == "PENDING_SPARES" }
        val distStr = GeoMath.formatDistance(GeoMath.distanceMeters(anchorLat, anchorLng, centre.latitude, centre.longitude))
        val matchingSpares = spareItems.filter { item ->
            cTickets.any { t -> t.oem.isNotBlank() && item.oemCompatibility.contains(t.oem.split(" ").first(), true) && item.availableQty > 0 }
        }

        ModalBottomSheet(onDismissRequest = { selectedCentre = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(centre.name, style = MaterialTheme.typography.titleMedium)
                        Text("${centre.city} • $distStr away", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StatusPill(
                        text = if (activeCount > 0) "$activeCount ACTIVE" else "CLEAR",
                        backgroundColor = if (activeCount > 0) colors.criticalContainer else colors.successContainer,
                        contentColor = if (activeCount > 0) colors.onCriticalContainer else colors.onSuccessContainer,
                    )
                }
                Text(centre.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                InfoMetricRow("Assigned Cases", "$assignedCount")
                InfoMetricRow("Pending Spares", "$pendingSpareCount")
                InfoMetricRow("POC", "${centre.pocName} (${centre.pocPhone})")
                InfoMetricRow(
                    "Compatible Bag Spares",
                    if (matchingSpares.isEmpty()) "None matched" else matchingSpares.joinToString { "${it.name.take(16)} (${it.availableQty})" }
                )
                PocActionBar(context, centre.pocPhone, centre.name, centre.latitude, centre.longitude)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = {
                        selectedCentre = null
                        openMapsNavigation(context, centre.latitude, centre.longitude, centre.name)
                    }, modifier = Modifier.weight(1f)) {
                        Text("Google Maps")
                    }
                    Button(onClick = {
                        selectedCentre = null
                        onViewTickets()
                    }, modifier = Modifier.weight(1f)) {
                        Text("View All Tickets")
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Interactive Tactical Geo Canvas Map
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFE9EFF6))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoomChange, _ ->
                        panOffset += pan
                        zoom = (zoom * zoomChange).coerceIn(0.6f, 4f)
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val center = Offset(w / 2f + panOffset.x, h / 2f + panOffset.y)

            // Subtle map grid lines
            val step = 64f * zoom
            if (step > 12f) {
                var x = center.x % step
                while (x < w) {
                    drawLine(Color(0xFFD5E0EC), Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                    x += step
                }
                var y = center.y % step
                while (y < h) {
                    drawLine(Color(0xFFD5E0EC), Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                    y += step
                }
            }

            // Radius rings in km
            val pxPerKm = (minOf(w, h) * 0.42f / radiusKm.coerceAtLeast(5)) * zoom
            drawCircle(
                color = Navy900.copy(alpha = 0.08f),
                radius = radiusKm * pxPerKm,
                center = center,
            )
            drawCircle(
                color = Navy900.copy(alpha = 0.35f),
                radius = radiusKm * pxPerKm,
                center = center,
                style = Stroke(width = 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
            )

            fun project(lat: Double, lng: Double): Offset {
                val dxKm = (lng - anchorLng) * 111.0 * kotlin.math.cos(Math.toRadians(anchorLat))
                val dyKm = (lat - anchorLat) * 111.0
                return Offset(center.x + (dxKm * pxPerKm).toFloat(), center.y - (dyKm * pxPerKm).toFloat())
            }

            // Planned route polyline
            val sortedStops = routeStops.sortedBy { it.sequenceOrder }
            for (i in 0 until sortedStops.size - 1) {
                val p1 = project(sortedStops[i].latitude, sortedStops[i].longitude)
                val p2 = project(sortedStops[i + 1].latitude, sortedStops[i + 1].longitude)
                drawLine(
                    color = Blue600.copy(alpha = 0.7f),
                    start = p1,
                    end = p2,
                    strokeWidth = 6f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f)),
                )
            }

            // Centre markers
            centres.forEach { c ->
                val p = project(c.latitude, c.longitude)
                val pinColor = markerColorFor(c)
                drawCircle(color = pinColor.copy(alpha = 0.22f), radius = 28f, center = p)
                drawCircle(color = pinColor, radius = 16f, center = p)
                drawCircle(color = Color.White, radius = 6f, center = p)
            }

            // Technician location marker
            drawCircle(color = Emerald600.copy(alpha = 0.22f), radius = 34f, center = center)
            drawCircle(color = Navy900, radius = 14f, center = center)
            drawCircle(color = Emerald600, radius = 7f, center = center)
        }

        // Top Radius Selector & WebView Console Toggle
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, colors.cardBorder),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(5, 10, 25, 50).forEach { km ->
                            FilterChip(
                                selected = radiusKm == km,
                                onClick = { onRadiusChange(km) },
                                label = { Text("${km}km", maxLines = 1, softWrap = false) },
                                modifier = Modifier.testTag("map_radius_${km}"),
                            )
                        }
                    }
                }
            }

            // Legend Row
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, colors.cardBorder),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LegendDot(Red600, "Brkdwn")
                    LegendDot(Blue600, "PM")
                    LegendDot(Amber600, "Spare")
                    LegendDot(Purple600, "Assgnd")
                    LegendDot(Emerald600, "Done")
                }
            }
        }

        // Centre Quick-Select Strip at bottom
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onOpenWebConsole,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.95f), RoundedCornerShape(999.dp))
                        .testTag("map_open_webview_button"),
                ) {
                    Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Live Web Map Console")
                }
                FloatingActionButton(
                    onClick = { panOffset = Offset.Zero; zoom = 1f },
                    containerColor = Navy900,
                    contentColor = Color.White,
                    modifier = Modifier.testTag("map_recenter_fab"),
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = "Recenter")
                }
            }

            if (centres.isNotEmpty()) {
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(centres.size) { i ->
                        val c = centres[i]
                        val count = tickets.count { it.centreId == c.centreId && it.status !in listOf("RESOLVED", "CLOSED") }
                        Surface(
                            modifier = Modifier
                                .clickable { selectedCentre = c }
                                .testTag("map_centre_chip_${c.centreId}"),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, markerColorFor(c).copy(alpha = 0.6f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                androidx.compose.foundation.layout.Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(markerColorFor(c))
                                )
                                Column {
                                    Text(
                                        c.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "$count active • ${GeoMath.formatDistance(GeoMath.distanceMeters(anchorLat, anchorLng, c.latitude, c.longitude))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, colors.cardBorder),
                ) {
                    Text(
                        text = if (latestPing != null) {
                            "GPS Locked: ${"%.5f".format(latestPing.latitude)}, ${"%.5f".format(latestPing.longitude)} (±${latestPing.accuracyMeters.toInt()}m). No centres cached yet."
                        } else {
                            "Start Shift to acquire live GPS or load local [DEMO] hubs in Diagnostics."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
