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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.AppLanguage
import com.example.core.LocalAppLabels
import com.example.data.security.TechnicianSession
import com.example.ui.components.InfoMetricRow
import com.example.ui.components.StatusPill
import com.example.ui.theme.FleetOpsThemeTokens

@Composable
fun ProfileScreen(
    session: TechnicianSession,
    language: AppLanguage,
    pendingOfflineCount: Int,
    unreadNotifications: Int,
    onLanguageChange: (AppLanguage) -> Unit,
    onNavigate: (String) -> Unit,
    onLogout: () -> Unit,
    routes: ProfileRoutes,
) {
    val labels = LocalAppLabels.current
    val colors = FleetOpsThemeTokens.colors
    val avatarPreview = if (LocalInspectionMode.current) painterResource(R.drawable.img_tech_avatar) else null

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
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
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        AsyncImage(
                            model = R.drawable.img_tech_avatar,
                            contentDescription = session.fullName,
                            placeholder = avatarPreview,
                            error = avatarPreview,
                            modifier = Modifier.size(64.dp).clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(session.fullName, style = MaterialTheme.typography.headlineSmall)
                            Text("${session.employeeId} • ${session.specialization}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (session.isOfflineSandbox) {
                                StatusPill("OFFLINE FIELD MODE", colors.warningContainer, colors.onWarningContainer)
                            } else {
                                StatusPill("VERIFIED TECHNICIAN", colors.successContainer, colors.onSuccessContainer)
                            }
                        }
                    }
                    HorizontalDivider()
                    InfoMetricRow("Assigned City", session.city.ifBlank { "--" })
                    InfoMetricRow("Region", session.region.ifBlank { "--" })
                    InfoMetricRow("OEM", session.oem.ifBlank { "--" })
                    InfoMetricRow("Vendor", session.vendor.ifBlank { "--" })
                    InfoMetricRow("Reporting Manager", session.reportingManager.ifBlank { "--" })
                    InfoMetricRow("Mobile / Email", "${session.phone} ${session.email}".trim().ifBlank { "--" })
                }
            }
        }

        // Language Switcher
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, colors.cardBorder),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onLanguageChange(if (language == AppLanguage.ENGLISH) AppLanguage.HINDI else AppLanguage.ENGLISH)
                        }
                        .padding(16.dp)
                        .testTag("profile_language_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Default.Translate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("Language / भाषा", style = MaterialTheme.typography.titleSmall)
                            Text(language.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    StatusPill(if (language == AppLanguage.ENGLISH) "Switch to हिन्दी" else "Switch to EN", colors.infoContainer, colors.onInfoContainer)
                }
            }
        }

        // Secondary Operations Hub
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, colors.cardBorder),
            ) {
                Column {
                    ProfileNavRow(Icons.Default.Notifications, labels.notifications, if (unreadNotifications > 0) "$unreadNotifications unread" else null) { onNavigate(routes.notifications) }
                    HorizontalDivider()
                    ProfileNavRow(Icons.Default.History, labels.attendance, null) { onNavigate(routes.attendance) }
                    HorizontalDivider()
                    ProfileNavRow(Icons.Default.Assignment, labels.jobCard, null) { onNavigate(routes.jobCard) }
                    HorizontalDivider()
                    ProfileNavRow(Icons.Default.ShoppingCart, labels.requisitions, null) { onNavigate(routes.requisitions) }
                    HorizontalDivider()
                    ProfileNavRow(Icons.Default.SwapHoriz, labels.transfers, null) { onNavigate(routes.stockTransfers) }
                    HorizontalDivider()
                    ProfileNavRow(Icons.Default.Route, labels.todayRoute, null) { onNavigate(routes.routePlan) }
                }
            }
        }

        // System, Diagnostics, Updates & Console
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, colors.cardBorder),
            ) {
                Column {
                    ProfileNavRow(Icons.Default.Language, labels.webConsole, "Live UI") { onNavigate(routes.webConsole) }
                    HorizontalDivider()
                    ProfileNavRow(Icons.Default.MonitorHeart, labels.diagnostics, null) { onNavigate(routes.diagnostics) }
                    HorizontalDivider()
                    ProfileNavRow(Icons.Default.CloudSync, labels.syncStatus, if (pendingOfflineCount > 0) "$pendingOfflineCount pending" else "Clean") { onNavigate(routes.syncStatus) }
                    HorizontalDivider()
                    ProfileNavRow(Icons.Default.SystemUpdate, labels.appUpdates, null) { onNavigate(routes.appUpdates) }
                    HorizontalDivider()
                    ProfileNavRow(Icons.AutoMirrored.Filled.HelpOutline, labels.helpSupport, null) { onNavigate(routes.helpSupport) }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("profile_logout_button"),
            ) {
                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(labels.signOut)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

data class ProfileRoutes(
    val notifications: String,
    val attendance: String,
    val jobCard: String,
    val requisitions: String,
    val stockTransfers: String,
    val routePlan: String,
    val webConsole: String,
    val diagnostics: String,
    val syncStatus: String,
    val appUpdates: String,
    val helpSupport: String,
)

@Composable
private fun ProfileNavRow(
    icon: ImageVector,
    label: String,
    badge: String?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.titleSmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!badge.isNullOrBlank()) {
                Text(badge, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
