package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.core.AppLanguage
import com.example.core.DeviceTelemetrySnapshot
import com.example.data.repository.TechnicianOption
import com.example.ui.components.StatusPill
import com.example.ui.theme.Emerald500
import com.example.ui.theme.FleetOpsThemeTokens
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.Navy900
import com.example.ui.theme.Navy950

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    isSupabaseConfigured: Boolean,
    technicians: List<TechnicianOption>,
    isDirectoryLoading: Boolean,
    telemetry: DeviceTelemetrySnapshot,
    language: AppLanguage,
    isLoading: Boolean,
    errorMessage: String?,
    onLanguageChange: (AppLanguage) -> Unit,
    onRefreshDirectory: () -> Unit,
    onSignIn: (TechnicianOption?, Boolean) -> Unit,
    onEnterOfflineMode: (TechnicianOption?) -> Unit,
) {
    var selectedCity by remember(technicians) { mutableStateOf<String?>(null) }
    var citySearchText by remember { mutableStateOf("") }
    var cityDropdownExpanded by remember { mutableStateOf(false) }

    var selectedTech by remember(technicians) { mutableStateOf<TechnicianOption?>(null) }
    var techSearchText by remember { mutableStateOf("") }
    var techDropdownExpanded by remember { mutableStateOf(false) }

    var rememberMe by remember { mutableStateOf(true) }

    val availableCities = remember(technicians) {
        technicians
            .map { it.city.trim().ifBlank { "Unassigned City" } }
            .distinct()
            .sorted()
    }

    val filteredCities = remember(availableCities, citySearchText, selectedCity) {
        val query = if (selectedCity != null && citySearchText == selectedCity) "" else citySearchText.trim()
        if (query.isBlank()) availableCities
        else availableCities.filter { it.contains(query, ignoreCase = true) }
    }

    val techniciansInCity = remember(technicians, selectedCity) {
        if (selectedCity.isNullOrBlank()) emptyList()
        else technicians.filter {
            it.city.trim().ifBlank { "Unassigned City" }.equals(selectedCity, ignoreCase = true)
        }
    }

    val filteredTechnicians = remember(techniciansInCity, techSearchText, selectedTech) {
        val query = if (selectedTech != null && techSearchText == selectedTech!!.fullName) "" else techSearchText.trim()
        if (query.isBlank()) techniciansInCity
        else techniciansInCity.filter {
            it.fullName.contains(query, ignoreCase = true) ||
                it.employeeId.contains(query, ignoreCase = true)
        }
    }

    val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_login_hero) else null
    val colors = FleetOpsThemeTokens.colors

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Hero Header Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Navy950, Navy900)))
            ) {
                AsyncImage(
                    model = R.drawable.img_login_hero,
                    contentDescription = "FleetOps EV Hub",
                    placeholder = previewPainter,
                    error = previewPainter,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                    contentScale = ContentScale.Crop,
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Navy950.copy(alpha = 0.72f), Navy950.copy(alpha = 0.35f), Navy950.copy(alpha = 0.88f))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(
                            text = if (isSupabaseConfigured) "SUPABASE READY" else "OFFLINE BUILD",
                            backgroundColor = if (isSupabaseConfigured) Emerald500.copy(alpha = 0.22f) else colors.warning.copy(alpha = 0.24f),
                            contentColor = Color.White,
                            dotColor = if (isSupabaseConfigured) Emerald500 else colors.warning,
                        )
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            TextButton(
                                onClick = {
                                    onLanguageChange(if (language == AppLanguage.ENGLISH) AppLanguage.HINDI else AppLanguage.ENGLISH)
                                },
                                modifier = Modifier.testTag("language_toggle_button"),
                            ) {
                                Text(
                                    text = if (language == AppLanguage.ENGLISH) "हिन्दी" else "English",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(34.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Emerald500),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.ElectricBolt, contentDescription = null, tint = Navy950, modifier = Modifier.size(24.dp))
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.app_full_name),
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White,
                            )
                            Text(
                                text = stringResource(R.string.login_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.82f),
                            )
                        }
                    }
                }
            }

            // Login Card Content
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .padding(horizontal = 20.dp, vertical = 18.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Real live device telemetry preview strip
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, colors.cardBorder),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.BatteryChargingFull, contentDescription = null, tint = colors.success, modifier = Modifier.size(18.dp))
                            Text(
                                text = "${if (telemetry.batteryPercent >= 0) "${telemetry.batteryPercent}%" else "--"} ${if (telemetry.isCharging) "⚡" else ""}",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Wifi, contentDescription = null, tint = colors.info, modifier = Modifier.size(16.dp))
                            Text(telemetry.networkType, style = MaterialTheme.typography.labelSmall)
                        }
                        Text("v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                if (!isSupabaseConfigured) {
                    Surface(
                        color = colors.warningContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, colors.warning.copy(alpha = 0.4f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(Icons.Default.Info, contentDescription = null, tint = colors.onWarningContainer, modifier = Modifier.size(20.dp))
                            Text(
                                text = stringResource(R.string.login_backend_missing),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onWarningContainer,
                            )
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(1.dp, colors.cardBorder),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (language == AppLanguage.HINDI) "शहर और तकनीशियन चुनें" else "Technician Sign In · Read-only preview",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            IconButton(
                                onClick = onRefreshDirectory,
                                enabled = !isDirectoryLoading,
                                modifier = Modifier.testTag("refresh_technicians_button"),
                            ) {
                                if (isDirectoryLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Default.Refresh, contentDescription = "Refresh city and technician list")
                                }
                            }
                        }

                        // 1. City Dropdown
                        ExposedDropdownMenuBox(
                            expanded = cityDropdownExpanded,
                            onExpandedChange = { cityDropdownExpanded = it },
                        ) {
                            OutlinedTextField(
                                value = citySearchText,
                                onValueChange = {
                                    citySearchText = it
                                    if (selectedCity != null && it != selectedCity) {
                                        selectedCity = null
                                        selectedTech = null
                                        techSearchText = ""
                                    }
                                    cityDropdownExpanded = true
                                },
                                label = {
                                    Text(if (language == AppLanguage.HINDI) "शहर चुनें" else "Select City")
                                },
                                placeholder = {
                                    Text(if (language == AppLanguage.HINDI) "शहर खोजें या चुनें..." else "Tap to select city...")
                                },
                                leadingIcon = { Icon(Icons.Default.LocationCity, contentDescription = null) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = cityDropdownExpanded) },
                                singleLine = true,
                                modifier = Modifier
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable, enabled = true)
                                    .fillMaxWidth()
                                    .testTag("login_city_dropdown"),
                            )

                            ExposedDropdownMenu(
                                expanded = cityDropdownExpanded,
                                onDismissRequest = { cityDropdownExpanded = false },
                            ) {
                                if (filteredCities.isEmpty()) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (isDirectoryLoading) "Loading cities..." else "No matching cities",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        },
                                        onClick = { cityDropdownExpanded = false },
                                        enabled = false,
                                    )
                                } else {
                                    filteredCities.forEach { city ->
                                        val isCitySelected = selectedCity == city
                                        val countInCity = technicians.count {
                                            it.city.trim().ifBlank { "Unassigned City" } == city
                                        }
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text(
                                                        text = city,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = if (isCitySelected) FontWeight.Bold else FontWeight.Medium,
                                                    )
                                                    Text(
                                                        text = "$countInCity tech",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            },
                                            trailingIcon = if (isCitySelected) {
                                                { Icon(Icons.Default.Check, contentDescription = "Selected", tint = colors.success) }
                                            } else null,
                                            onClick = {
                                                selectedCity = city
                                                citySearchText = city
                                                selectedTech = null
                                                techSearchText = ""
                                                cityDropdownExpanded = false
                                            },
                                            modifier = Modifier.testTag("login_city_option_${city.lowercase().replace(" ", "_")}"),
                                        )
                                    }
                                }
                            }
                        }

                        // 2. Technician Name Dropdown (filtered by selected City)
                        ExposedDropdownMenuBox(
                            expanded = techDropdownExpanded && !selectedCity.isNullOrBlank(),
                            onExpandedChange = { expand ->
                                if (!selectedCity.isNullOrBlank()) {
                                    techDropdownExpanded = expand
                                } else {
                                    cityDropdownExpanded = true
                                }
                            },
                        ) {
                            OutlinedTextField(
                                value = techSearchText,
                                onValueChange = {
                                    if (!selectedCity.isNullOrBlank()) {
                                        techSearchText = it
                                        if (selectedTech != null && it != selectedTech?.fullName) {
                                            selectedTech = null
                                        }
                                        techDropdownExpanded = true
                                    }
                                },
                                enabled = !selectedCity.isNullOrBlank(),
                                label = {
                                    Text(
                                        if (language == AppLanguage.HINDI) "तकनीशियन का नाम चुनें"
                                        else "Select Technician Name"
                                    )
                                },
                                placeholder = {
                                    Text(
                                        if (selectedCity.isNullOrBlank()) {
                                            if (language == AppLanguage.HINDI) "पहले शहर चुनें"
                                            else "Select a city first"
                                        } else {
                                            if (language == AppLanguage.HINDI) "नाम या आईडी से खोजें..."
                                            else "Tap to select or search name..."
                                        }
                                    )
                                },
                                leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = techDropdownExpanded) },
                                singleLine = true,
                                modifier = Modifier
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable, enabled = !selectedCity.isNullOrBlank())
                                    .fillMaxWidth()
                                    .testTag("login_technician_dropdown"),
                            )

                            ExposedDropdownMenu(
                                expanded = techDropdownExpanded && !selectedCity.isNullOrBlank(),
                                onDismissRequest = { techDropdownExpanded = false },
                            ) {
                                if (filteredTechnicians.isEmpty()) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "No technicians found in $selectedCity",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        },
                                        onClick = { techDropdownExpanded = false },
                                        enabled = false,
                                    )
                                } else {
                                    filteredTechnicians.forEach { tech ->
                                        val isSelected = selectedTech?.technicianId == tech.technicianId
                                        DropdownMenuItem(
                                            text = {
                                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    ) {
                                                        Text(
                                                            text = tech.fullName,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        )
                                                        if (tech.isLocalDemo) {
                                                            StatusPill(
                                                                text = "DEMO",
                                                                backgroundColor = colors.warningContainer,
                                                                contentColor = colors.onWarningContainer,
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = listOfNotNull(
                                                            tech.employeeId.takeIf { it.isNotBlank() },
                                                            tech.oem.takeIf { it.isNotBlank() },
                                                        ).joinToString(" • "),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            },
                                            trailingIcon = if (isSelected) {
                                                { Icon(Icons.Default.Check, contentDescription = "Selected", tint = colors.success) }
                                            } else null,
                                            onClick = {
                                                selectedTech = tech
                                                techSearchText = tech.fullName
                                                techDropdownExpanded = false
                                            },
                                            modifier = Modifier.testTag("login_tech_option_${tech.employeeId}"),
                                        )
                                    }
                                }
                            }
                        }

                        // Linked Technician Master Preview Chip
                        selectedTech?.let { tech ->
                            Surface(
                                color = colors.successContainer.copy(alpha = 0.7f),
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(1.dp, colors.success.copy(alpha = 0.35f)),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${tech.employeeId} • ${tech.city}",
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                                            color = colors.onSuccessContainer,
                                        )
                                        Text(
                                            text = "${tech.region} • ${tech.specialization}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSuccessContainer.copy(alpha = 0.85f),
                                        )
                                    }
                                    if (tech.isLocalDemo) {
                                        StatusPill("LOCAL PREVIEW", colors.warningContainer, colors.onWarningContainer)
                                    }
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = rememberMe,
                                onCheckedChange = { rememberMe = it },
                                modifier = Modifier.testTag("login_remember_checkbox"),
                            )
                            Text(
                                text = stringResource(R.string.login_remember_me),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }

                        if (!errorMessage.isNullOrBlank()) {
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.critical,
                            )
                        }

                        Button(
                            onClick = { onSignIn(selectedTech, rememberMe) },
                            enabled = !isLoading && selectedCity != null && selectedTech != null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("login_submit_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = Navy900),
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Text(stringResource(R.string.login_sign_in), fontWeight = FontWeight.SemiBold)
                            }
                        }

                        OutlinedButton(
                            onClick = { onEnterOfflineMode(selectedTech) },
                            enabled = selectedCity != null && selectedTech != null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("login_offline_mode_button"),
                        ) {
                            Text(
                                text = if (selectedTech != null) "${stringResource(R.string.login_offline_mode)} (${selectedTech!!.fullName.substringBefore(" ")})"
                                else stringResource(R.string.login_offline_mode)
                            )
                        }
                    }
                }

                // Privacy & Telemetry Disclosure Card
                Surface(
                    color = colors.infoContainer.copy(alpha = 0.65f),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(Icons.Default.Shield, contentDescription = null, tint = colors.onInfoContainer, modifier = Modifier.size(18.dp))
                        Text(
                            text = stringResource(R.string.disclosure_location_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onInfoContainer,
                        )
                    }
                }
            }
        }
    }
}
