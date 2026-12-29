package com.example.ui.screens

import android.content.Intent
import com.example.service.LiveShift
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.core.DeviceTelemetrySnapshot
import com.example.core.DeviceTelemetryCollector
import com.example.data.security.TechnicianSession
import com.example.service.TrackingServiceState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun displayTime(ms:Long) = SimpleDateFormat("dd MMM yyyy HH:mm:ss Z",Locale.ENGLISH).format(Date(ms))

@Composable
internal fun ShiftSharing(session: TechnicianSession, phone:DeviceTelemetrySnapshot, gps:TrackingServiceState) {
    val context=LocalContext.current
    var preview by remember(session.employeeId) { mutableStateOf<String?>(null) }
    val live by LiveShift.display.collectAsState()
    var consent by remember { mutableStateOf(false) }
    if (consent) AlertDialog(
        onDismissRequest={consent=false},
        title={Text("Share this shift live?")},
        text={Text("FleetOps will send your employee ID, phone battery, charging status and recent GPS location every 30 seconds, including in the background. Anyone with your private code can view the latest update. Send it only to your dispatcher. Stop sharing or end your shift to close access. If offline, access expires five minutes after the last update.")},
        confirmButton={ TextButton(onClick={ consent=false; LiveShift.start(context) }) {Text("Start live sharing")} },
        dismissButton={ TextButton(onClick={ consent=false }) {Text("Cancel")} }
    )
    val latitude=gps.lastLatitude
    val longitude=gps.lastLongitude
    val ready=phone.gpsEnabled && gps.isRunning && latitude!=null && longitude!=null &&
        (System.currentTimeMillis()-gps.fixTimeMs) in 0L..300000L
    ElevatedCard(Modifier.fillMaxWidth().padding(horizontal=16.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("Shift sharing",style=MaterialTheme.typography.titleMedium)
            Text(when {
                !phone.gpsEnabled -> "Turn on Location in phone settings to include a GPS fix."
                !ready -> "Waiting for a recent GPS fix. You can send battery status now."
                else -> "Last GPS fix · "+displayTime(gps.fixTimeMs)
            },style=MaterialTheme.typography.bodySmall)
            if(live.viewer.isEmpty()) {
                Button(onClick={consent=true}, enabled=gps.isRunning, modifier=Modifier.fillMaxWidth()) {
                    Text("Start live sharing")
                }
            } else {
                Text(live.message, style=MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth()) {
                    Button(onClick={
                        val send=Intent(Intent.ACTION_SEND).apply {
                            type="text/plain"
                            putExtra(Intent.EXTRA_TEXT,"FleetOps private shift · ${session.employeeId}\nCode: ${live.viewer}\nOnly for the authorized dispatcher.")
                        }
                        context.startActivity(Intent.createChooser(send,"Send private code to dispatcher"))
                    }, modifier=Modifier.weight(1f)) { Text("Send code") }
                    TextButton(onClick={LiveShift.stop()}, modifier=Modifier.weight(1f)) {Text("Stop sharing")}
                }
            }
            OutlinedButton(onClick={
                val t=DeviceTelemetryCollector(context).capture()
                val battery=if(t.batteryPercent in 0..100) "${t.batteryPercent}%" else "Unavailable"
                preview=buildString {
                    appendLine("FleetOps shift update")
                    appendLine("Employee: ${session.employeeId}")
                    appendLine("Technician: ${session.fullName}")
                    appendLine("Phone battery: $battery")
                    appendLine("Charging: "+if(t.isCharging) "Yes" else "No")
                    appendLine("Reading: "+displayTime(t.capturedAtMs))
                    if(ready && t.gpsEnabled && t.capturedAtMs-gps.fixTimeMs in 0L..300000L) {
                        appendLine("GPS fix: "+displayTime(gps.fixTimeMs))
                        gps.lastAccuracyMeters?.let { appendLine("Accuracy: ${it.toInt()} m") }
                        append("https://www.google.com/maps/search/?api=1&query=$latitude,$longitude")
                    } else append("GPS: No recent location")
                }
            }, modifier=Modifier.fillMaxWidth()) {
                Text(if(ready) "Share battery & location" else "Share battery status")
            }
        }
    }
    preview?.let { message ->
        AlertDialog(onDismissRequest={preview=null},title={Text("Share one update?")},
            text={Text(message+"\n\nOnly send this to an authorized dispatcher. This is a snapshot.")},
            confirmButton={TextButton(onClick={
                preview=null
                val send=Intent(Intent.ACTION_SEND).apply { type="text/plain";putExtra(Intent.EXTRA_TEXT,message) }
                context.startActivity(Intent.createChooser(send,"Share shift update"))
            }) {Text("Choose recipient")}},
            dismissButton={TextButton(onClick={preview=null}) { Text("Cancel") }})
    }
}
