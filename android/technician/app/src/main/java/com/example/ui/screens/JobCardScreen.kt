package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.JobCardDraftEntity
import com.example.data.local.TicketEntity
import com.example.data.security.TechnicianSession
import com.example.ui.components.FleetOpsSubTopBar
import com.example.ui.components.StatusPill
import com.example.ui.components.formatDateTimeShort
import com.example.ui.theme.FleetOpsThemeTokens
import java.util.UUID

@Composable
fun JobCardScreen(
    session: TechnicianSession,
    tickets: List<TicketEntity>,
    drafts: List<JobCardDraftEntity>,
    onBack: () -> Unit,
    onSaveDraft: (JobCardDraftEntity) -> Unit,
) {
    val colors = FleetOpsThemeTokens.colors
    val firstTicket = tickets.firstOrNull()

    var ticketId by remember { mutableStateOf(firstTicket?.ticketId.orEmpty()) }
    var vehicleRegNo by remember { mutableStateOf(firstTicket?.vehicleRegNo.orEmpty()) }
    var centreName by remember { mutableStateOf(firstTicket?.centreName.orEmpty()) }
    var oem by remember { mutableStateOf(firstTicket?.oem.orEmpty()) }
    var reportedIssue by remember { mutableStateOf(firstTicket?.issueDescription.orEmpty()) }
    var actualDiagnosis by remember { mutableStateOf("") }
    var rootCause by remember { mutableStateOf("") }
    var repairPerformed by remember { mutableStateOf("") }
    var requiredSpares by remember { mutableStateOf(firstTicket?.requiredSpare.orEmpty()) }
    var consumedSpares by remember { mutableStateOf("") }
    var remarks by remember { mutableStateOf("") }
    var operationalStatus by remember { mutableStateOf("OPERATIONAL") }
    var pocAck by remember { mutableStateOf(false) }

    var beforePhotoUris by remember { mutableStateOf<List<String>>(emptyList()) }
    var afterPhotoUris by remember { mutableStateOf<List<String>>(emptyList()) }
    var pdfDocUri by remember { mutableStateOf("") }

    // Zero-permission Android Photo Picker (Play Policy compliant)
    val beforePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4)
    ) { uris -> beforePhotoUris = uris.map { it.toString() } }

    val afterPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4)
    ) { uris -> afterPhotoUris = uris.map { it.toString() } }

    // Zero-permission SAF PDF picker
    val pdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) pdfDocUri = uri.toString() }

    fun buildEntity(status: String): JobCardDraftEntity = JobCardDraftEntity(
        operationId = "JC-${UUID.randomUUID()}",
        ticketId = ticketId.ifBlank { "ADHOC-${System.currentTimeMillis().toString().takeLast(4)}" },
        vehicleRegNo = vehicleRegNo.ifBlank { "UNSPECIFIED" },
        technicianName = session.fullName,
        centreName = centreName.ifBlank { "FIELD" },
        oem = oem.ifBlank { "EV" },
        reportedIssue = reportedIssue,
        actualDiagnosis = actualDiagnosis,
        rootCause = rootCause,
        repairPerformed = repairPerformed,
        requiredSpares = requiredSpares,
        consumedSpares = consumedSpares,
        beforePhotoUrisCsv = beforePhotoUris.joinToString(","),
        afterPhotoUrisCsv = afterPhotoUris.joinToString(","),
        jobCardDocUri = pdfDocUri,
        remarks = remarks,
        vehicleOperationalStatus = operationalStatus,
        pocAcknowledged = pocAck,
        verificationStatus = status,
        uploadProgressPercent = 0,
    )

    Scaffold(
        topBar = { FleetOpsSubTopBar("Digital Job Card", onBack, subtitle = "Offline drafts & Supabase Storage sync") }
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
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("New Job Card Entry", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(ticketId, { ticketId = it }, label = { Text("Ticket ID") }, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(vehicleRegNo, { vehicleRegNo = it }, label = { Text("Vehicle Reg #") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(oem, { oem = it }, label = { Text("OEM") }, modifier = Modifier.weight(1f))
                        }
                        OutlinedTextField(centreName, { centreName = it }, label = { Text("Centre") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(reportedIssue, { reportedIssue = it }, label = { Text("Reported Issue") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(actualDiagnosis, { actualDiagnosis = it }, label = { Text("Actual Diagnosis *") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(rootCause, { rootCause = it }, label = { Text("Root Cause *") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(repairPerformed, { repairPerformed = it }, label = { Text("Repair Performed *") }, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(requiredSpares, { requiredSpares = it }, label = { Text("Required Spares") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(consumedSpares, { consumedSpares = it }, label = { Text("Consumed Spares") }, modifier = Modifier.weight(1f))
                        }
                        OutlinedTextField(remarks, { remarks = it }, label = { Text("Repair Remarks") }, modifier = Modifier.fillMaxWidth())

                        Text("Vehicle Operational Status", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("OPERATIONAL", "RESTRICTED", "OFF_ROAD").forEach { st ->
                                FilterChip(
                                    selected = operationalStatus == st,
                                    onClick = { operationalStatus = st },
                                    label = { Text(st.replace('_', ' ')) },
                                )
                            }
                        }

                        // Attachments (Photo Picker & PDF SAF)
                        Text("Evidence & Job Card Attachments", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { beforePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                modifier = Modifier.weight(1f).testTag("jobcard_before_photo_button"),
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Before (${beforePhotoUris.size})", maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = { afterPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                modifier = Modifier.weight(1f).testTag("jobcard_after_photo_button"),
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("After (${afterPhotoUris.size})", maxLines = 1, softWrap = false)
                            }
                        }
                        OutlinedButton(
                            onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                            modifier = Modifier.fillMaxWidth().testTag("jobcard_pdf_button"),
                        ) {
                            Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (pdfDocUri.isBlank()) "Attach Signed Job Card PDF" else "PDF Attached (Tap to replace)")
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = pocAck, onCheckedChange = { pocAck = it })
                            Text("Centre POC acknowledgement obtained", style = MaterialTheme.typography.bodySmall)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { onSaveDraft(buildEntity("DRAFT")) },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("jobcard_save_draft_button"),
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Save Draft")
                            }
                            Button(
                                onClick = { onSaveDraft(buildEntity("SUBMITTED")) },
                                enabled = actualDiagnosis.isNotBlank() && repairPerformed.isNotBlank(),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("jobcard_submit_button"),
                            ) {
                                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Submit")
                            }
                        }
                    }
                }
            }

            if (drafts.isNotEmpty()) {
                item { Text("Saved & Submitted Job Cards (${drafts.size})", style = MaterialTheme.typography.titleMedium) }
                items(drafts, key = { it.operationId }) { card ->
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, colors.cardBorder),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${card.ticketId} • ${card.vehicleRegNo}", style = MaterialTheme.typography.titleSmall)
                                StatusPill(
                                    text = card.verificationStatus.replace('_', ' '),
                                    backgroundColor = when (card.verificationStatus) {
                                        "APPROVED" -> colors.successContainer
                                        "REJECTED", "CORRECTION_REQUIRED" -> colors.criticalContainer
                                        "SUBMITTED", "PENDING_VERIFICATION" -> colors.infoContainer
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    contentColor = when (card.verificationStatus) {
                                        "APPROVED" -> colors.onSuccessContainer
                                        "REJECTED", "CORRECTION_REQUIRED" -> colors.onCriticalContainer
                                        "SUBMITTED", "PENDING_VERIFICATION" -> colors.onInfoContainer
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            Text(card.actualDiagnosis.ifBlank { card.reportedIssue }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Updated: ${formatDateTimeShort(card.updatedAtMs)} • Status: ${card.vehicleOperationalStatus}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
